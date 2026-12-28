//! Clay a weak city offers to avoid a war.
use clay_core::city::campaign::Goal;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// Two rivals of 30 and nothing else going on. The first gets `more` people.
/// Nobody makes peace for any other reason than clay.
fn rivals(seed: u64, more: i64, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 60 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    (cfg.diplomacy.ask_percent, cfg.diplomacy.least_percent, cfg.diplomacy.worn_percent) = (0, 0, 0);
    cfg.letters.run_percent = 0;
    cfg.tribute.offer_percent = 100;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 100, 100);
    }
    edit(&mut cfg);
    let mut w = (seed * 100..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
    w.run_until(3 * DAY);
    for city in [0, 1] {
        w.act(Act::Give { city, pieces: 200 * BLOCK });
    }
    for _ in 0..more / 50 {
        w.act(Act::Join { city: 0, count: 50 });
    }
    w.news = Some(Vec::new());
    w
}

fn news(w: &World, f: impl Fn(&News) -> bool) -> bool {
    w.news.as_ref().unwrap().iter().any(f)
}

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Runs until something happened, and checks the clay all the way.
fn until(w: &mut World, days: u64, f: impl Fn(&World) -> bool) -> bool {
    for _ in 0..days * 96 {
        w.run_until(w.now + DAY / 96);
        assert!(balanced(w), "clay went missing at {}", w.now);
        if f(w) {
            return true;
        }
    }
    false
}

fn offered(w: &World) -> bool {
    news(w, |n| matches!(n, News::Offer { city: 1, to: 0, .. }))
}

#[test]
fn a_weak_city_buys_peace_before_the_army_leaves() {
    let mut w = rivals(1, 250, |_| {});
    let sent = w.cities[0].totals.raids_sent;
    w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 6 });
    assert!(until(&mut w, 6, offered), "nobody was sent with clay");
    assert!(w.cities[1].mission().unwrap().gift > 0);
    assert!(until(&mut w, 6, |w| news(w, |n| matches!(n, News::Paid { city: 0, from: 1, .. }))), "not taken");
    assert!(until(&mut w, 6, |w| w.truces().len() == 1), "no truce");
    assert!(w.cities[0].campaign().is_none() && w.cities[0].totals.raids_sent == sent);
    let pieces = |n: &News| match n { News::Offer { pieces, .. } | News::Paid { pieces, .. } => Some(*pieces), _ => None };
    let all: Vec<i64> = w.news.as_ref().unwrap().iter().filter_map(pieces).collect();
    assert!(all.len() == 2 && all[0] == all[1], "{all:?}");
    assert_eq!((w.cities[1].totals.offers, w.cities[0].totals.bought_off), (1, 1));
}

/// Not between rivals of the same size, nor when there is no time, nor if the clay would not impress them.
#[test]
fn only_the_weak_offer_and_only_if_it_can_help() {
    for (more, days, price) in [(0, 6, 12), (250, 0, 12), (250, 6, 4000)] {
        let mut w = rivals(2, more, |c| c.tribute.raider_pieces = price);
        if more == 0 {
            // One of them may have grown faster until now.
            let count = w.cities[0].population() - w.cities[1].population();
            w.act(Act::Join { city: 1, count: count.max(0) as _ });
        }
        w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days });
        until(&mut w, 5, |_| false);
        assert!(!offered(&w), "{more} more people, {days} days, {price} pieces");
    }
}

/// With a price nobody can reach it depends on luck, and then the clay goes home.
#[test]
fn what_is_not_taken_comes_home() {
    let (mut taken, mut refused) = (0, 0);
    for seed in 0..12 {
        let mut w = rivals(seed, 250, |c| c.tribute.stock_percent = 20);
        w.act(Act::War { from: 0, to: 1, goal: Goal::Destroy, days: 6 });
        if !until(&mut w, 5, |w| w.cities[1].mission().is_some_and(|m| m.answer.is_some())) {
            continue;
        }
        let m = w.cities[1].mission().unwrap();
        if m.answer == Some(0) {
            refused += 1;
            assert!(m.gift > 0 && w.cities[0].totals.bought_off == 0 && w.cities[0].campaign().is_some());
        } else {
            taken += 1;
            assert!(m.gift == 0 && w.cities[0].totals.bought_off == 1 && w.cities[0].campaign().is_none());
        }
        assert!(until(&mut w, 6, |w| w.cities[1].mission().is_none()));
    }
    assert!(taken > 0 && refused > 0, "{taken} taken, {refused} refused");
}

/// Players can stop them on the way, and get what they carry.
#[test]
fn clay_is_never_lost_on_the_way() {
    let mut w = rivals(3, 0, |_| {});
    w.act(Act::Offer { from: 1, to: 0 });
    assert!(until(&mut w, 1, offered));
    let m = w.cities[1].mission().unwrap().clone();
    let ask = Ask { cities: vec![], spots: vec![w.cities[1].pos], range: 5000 };
    let v: Value = serde_json::to_value(w.view(&ask)).unwrap();
    let trip = v["envoys"].as_array().unwrap().iter().find(|t| t["what"] == "envoys" && t["city"] == 1).unwrap(); // the other city may have sent some too
    assert_eq!(trip["load"]["n"].as_i64(), Some(m.gift));
    let mut got = 0;
    for (left, &(index, generation)) in m.party.iter().enumerate().map(|(i, p)| (m.party.len() - i, p)) {
        let had = w.cities[1].mission().unwrap().gift;
        w.act(Act::Slay { city: 1, soldier: index, generation });
        assert_eq!(w.cities[1].mission().unwrap().gift, had - (had + left as i64 - 1) / left as i64);
        got += (had + left as i64 - 1) / left as i64;
        assert!(balanced(&w));
    }
    assert_eq!(got, m.gift);
    assert!(until(&mut w, 4, |w| w.cities[1].mission().is_none()) && w.truces().is_empty());
}

#[test]
fn offers_survive_saving() {
    let mut w = rivals(4, 0, |_| {});
    w.act(Act::Offer { from: 1, to: 0 });
    assert!(until(&mut w, 1, offered));
    let mut again: World = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
    for w in [&mut w, &mut again] {
        w.run_until(w.now + 6 * DAY);
    }
    assert_eq!(w.fingerprint(), again.fingerprint());
}

#[test]
fn the_same_on_any_number_of_threads() {
    let run = |threads| {
        let mut cfg = Config::parse(BALANCE).unwrap();
        (cfg.tribute.offer_percent, cfg.tribute.fear_percent) = (100, 110);
        let mut w = World::new(cfg, 5, threads);
        w.run_until(90 * DAY);
        assert!(balanced(&w));
        (w.fingerprint(), w.cities.iter().map(|c| c.totals.offers).sum::<u32>())
    };
    let one = run(1);
    assert!(one.1 > 0 && one == run(4), "{one:?}");
}
