//! Rivals who talk instead of fighting, for a while.
use clay_core::city::siege::Way;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two well fed rivals, each with clay of its own, who only fight when told to.
fn rivals(raid_percent: i64) -> World {
    rivals_from(raid_percent, 3)
}

/// The same, in the first world from this seed on that has two factions.
fn rivals_from(raid_percent: i64, seed: u64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    for f in &mut cfg.factions {
        f.raid_percent = raid_percent;
    }
    let mut w = (seed..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
    w.news = Some(Vec::new());
    for city in 0..2 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    while !(0..2).all(|c| digging(&mut w, c)) {
        w.run_until(w.now + DAY);
        assert!(w.now < 40 * DAY, "they never found clay");
    }

    w
}

fn digging(w: &mut World, city: u32) -> bool {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![city], spots: vec![], range: 0 })).unwrap();
    !v["cities"][0]["holdings"].as_array().unwrap().is_empty()
}

fn raids(w: &World) -> u32 {
    w.cities.iter().map(|c| c.totals.raids_suffered).sum()
}

#[test]
fn most_quarrels_end_in_a_truce() {
    // Whether they talk is partly luck, so one world proves little.
    let (mut quiet, mut made) = (0, 0);
    for k in 0..30 {
        let mut w = rivals_from(0, 3 + k * 10);
        w.run_until(w.now + 10 * DAY);
        if !w.truces().is_empty() {
            continue; // they wanted the same clay, which is a quarrel as well
        }
        quiet += 1;
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate) });
        let end = w.now + 40 * DAY;
        while w.truces().is_empty() && w.now < end {
            w.run_until(w.now + 1000);
            assert!(balanced(&w));
        }
        let t = w.truces();
        if t.is_empty() {
            continue;
        }
        made += 1;
        assert!(matches!(t[..], [(0, 1, until)] if until > w.now), "{t:?}");
        assert!(raids(&w) <= 1 && w.cities[0].truce_with(1, w.now) && w.cities[1].truce_with(0, w.now));
        for c in 0..2 {
            let told = w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::Truce { city, .. } if *city == c)).count();
            assert_eq!(told, 1, "city {c} told of it {told} times");
        }
    }
    assert!(quiet >= 20, "only {quiet} of 30 worlds were at peace to begin with");
    assert!(made * 2 > quiet, "{made} of {quiet} quarrels ended in a truce");
}

#[test]
fn it_runs_out_when_nobody_renews_it() {
    let mut w = rivals(0);
    w.map.cfg.diplomacy.ask_percent = 0;
    w.act(Act::Truce { a: 1, b: 0 });
    let until = w.truces()[0].2;
    w.run_until(until - DAY);
    assert_eq!(w.truces().len(), 1);
    w.run_until(until + 2 * DAY);
    assert!(w.truces().is_empty());
    assert_eq!(w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::TruceOver { .. })).count(), 2);
}

#[test]
fn renewed_truces_last() {
    let mut w = rivals(0);
    w.map.cfg.diplomacy.ask_percent = 100;
    w.act(Act::Truce { a: 0, b: 1 });
    let first = w.truces()[0].2;
    w.run_until(first + 5 * DAY);
    assert!(w.truces().first().is_some_and(|t| t.2 > first + 5 * DAY), "{:?}", w.truces());
    assert_eq!(w.cities[0].totals.truces, 1, "a renewal is not a new truce");
}

#[test]
fn whoever_breaks_one_is_not_believed_again() {
    let mut w = rivals(0);
    w.map.cfg.diplomacy.ask_percent = 100;
    w.act(Act::Truce { a: 0, b: 1 });
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate) });
    assert!(w.truces().is_empty() && w.cities[0].totals.truces_broken == 1);
    let wary = w.map.cfg.diplomacy.wary_days;
    w.run_until(w.now + DAY * (wary - 1));
    assert!(raids(&w) == 1 && w.truces().is_empty() && balanced(&w));
    let news = w.news.as_ref().unwrap();
    assert!(news.iter().any(|n| matches!(n, News::Betrayed { city: 0, with: 1 })));
    assert!(news.iter().any(|n| matches!(n, News::Refused { city: 1, from: 0 })), "envoys were never turned away");
}

/// The raiders left before the envoys got there. They go home unhurt.
#[test]
fn raiders_on_their_way_turn_back() {
    let mut w = rivals(0);
    let people = w.cities[0].population();
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate) });
    w.act(Act::Truce { a: 0, b: 1 });
    w.run_until(w.now + 2 * DAY);
    assert_eq!((raids(&w), w.truces().len()), (0, 1));
    assert!(w.cities[0].population() >= people && balanced(&w));
}

#[test]
fn friends_and_the_dead_make_no_truces() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.factions.truncate(1);
    let mut w = World::new(cfg, 3, 1);
    w.act(Act::Truce { a: 0, b: 1 });
    w.act(Act::Truce { a: 0, b: 9999 });
    assert!(w.truces().is_empty());
}

/// Whole worlds: truces happen, some are broken, there is still war, and
/// nobody raids a city it has a truce with.
#[test]
fn worlds_have_both_war_and_peace() {
    let (mut made, mut broken, mut sent) = (0, 0, 0);
    for seed in 500..506 {
        let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, 4);
        w.news = Some(Vec::new());
        for day in 1..=200 {
            let held = w.truces();
            w.run_until(day * DAY);
            let news = w.news.replace(Vec::new()).unwrap();
            for n in &news {
                let News::Raid { city, from: Some(from), .. } = n else { continue };
                let pair = (*city.min(from), *city.max(from));
                let ended = news.iter().any(|n| matches!(n, News::Betrayed { city: a, with: b } | News::TruceOver { city: a, with: b }
                    if (*a.min(b), *a.max(b)) == pair));
                assert!(ended || !held.iter().any(|t| (t.0, t.1) == pair), "seed {seed}, day {day}: {pair:?} fought during a truce");
            }
        }
        assert!(balanced(&w), "seed {seed}");
        for c in &w.cities {
            (made, broken, sent) = (made + c.totals.truces, broken + c.totals.truces_broken, sent + c.totals.raids_sent);
        }
    }
    println!("{} truces, {broken} broken, {sent} raids", made / 2);
    assert!(made / 2 > 20 && broken > 0 && sent > 100, "{made} {broken} {sent}");
}

#[test]
fn truces_survive_saving_and_old_saves_still_load() {
    let mut w = rivals(0);
    w.act(Act::Truce { a: 0, b: 1 });
    let bytes = w.save().unwrap();
    let mut again = World::load(w.map.cfg.clone(), &bytes, 1).unwrap();
    assert_eq!(again.truces(), w.truces());
    let end = w.now + 30 * DAY;
    w.run_until(end);
    again.run_until(end);
    assert_eq!(w.fingerprint(), again.fingerprint());

    let mut old: serde_json::Value = serde_json::from_slice(&bytes).unwrap();
    for c in old["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("dealings").unwrap();
        for k in ["truces", "truces_broken"] {
            c["totals"].as_object_mut().unwrap().remove(k).unwrap();
        }
    }
    let mut old = World::load(w.map.cfg.clone(), &serde_json::to_vec(&old).unwrap(), 1).unwrap();
    assert!(old.truces().is_empty());
    old.run_until(old.now + 5 * DAY);
    assert!(balanced(&old));
}
