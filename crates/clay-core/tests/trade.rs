//! Caravans, and those who rob them.
use clay_core::city::{goods::Good, status::Plan, trade::Ware};
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two cities of the same faction or not, with nothing to disturb them.
fn two(friends: bool, change: impl Fn(&mut Config)) -> World {
    two_from(3, friends, change)
}

/// The first such world from this seed on.
fn two_from(seed: u64, friends: bool, change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.trade.rob_gap = 20;
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    change(&mut cfg);
    let mut w = (seed..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| (w.cities[0].faction == w.cities[1].faction) == friends).unwrap();
    w.news = Some(Vec::new());
    for city in 0..2 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w
}

fn quiet(cfg: &mut Config) {
    cfg.trade.reach = 0;
}

fn trips(w: &mut World) -> Vec<Value> {
    let spots = w.cities.iter().map(|c| c.pos).collect();
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots, range: 20_000 })).unwrap();
    v["envoys"].as_array().unwrap().clone()
}

fn number(v: &Value, at: &str) -> u64 {
    v[at].as_u64().unwrap()
}

fn party(v: &Value) -> Vec<(u32, u32)> {
    serde_json::from_value(v["party"].clone()).unwrap()
}

#[test]
fn a_caravan_swaps_clay_for_stone_or_wood() {
    let mut w = two(true, quiet);
    w.act(Act::Trade { from: 0, to: 1 });
    w.run_until(w.now + 100);
    let t = trips(&mut w);
    assert!(t.len() == 1 && t[0]["what"] == "caravan" && t[0]["load"]["good"] == "clay" && number(&t[0]["load"], "n") == 192, "{t:?}");
    assert_eq!(party(&t[0]).len(), 3);
    let (good, _) = w.cities[1].plenty();
    let had = w.cities[1].ware(good);
    let (walk, stay, left) = (number(&t[0], "walk"), number(&t[0], "stay"), number(&t[0], "left"));
    while w.now < left + walk + stay {
        assert!(balanced(&w));
        w.run_until(w.now + 100);
    }
    let t = trips(&mut w);
    assert!(t[0]["agreed"] == true && number(&t[0]["load"], "n") == 1536 && t[0]["load"]["good"] == serde_json::to_value(good).unwrap(), "{t:?}");
    assert!(had - w.cities[1].ware(good) > 1300, "it was not paid for");
    let wall = |w: &World| w.cities[0].wall().stone + w.cities[0].wall().wood + w.cities[0].wall().pieces;
    let before = wall(&w);
    w.run_until(left + 2 * walk + stay + 100);
    assert!(w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Traded { city: 0, with: 1, .. })));
    assert!(trips(&mut w).is_empty() && wall(&w) >= before + 1536 && w.cities[0].totals.trades == 1 && balanced(&w));
}

#[test]
fn friends_find_each_other_and_rivals_need_a_truce() {
    let went = |w: &World| w.cities.iter().map(|c| c.totals.caravans).sum::<u32>();
    // Some live too far apart, or have nothing the other wants.
    let (mut done, mut helped) = (0, 0);
    for seed in 0..12 {
        let mut friends = two_from(seed * 50, true, |_| {});
        friends.run_until(40 * DAY);
        assert!(balanced(&friends));
        done += friends.cities.iter().map(|c| c.totals.trades).sum::<u32>();

        let mut rivals = two_from(seed * 50, false, |c| c.diplomacy.ask_percent = 0);
        rivals.run_until(40 * DAY);
        assert_eq!(went(&rivals), 0, "traded with a rival");
        // The same rivals, at peace from the start.
        let mut calm = two_from(seed * 50, false, |c| c.diplomacy.ask_percent = 0);
        for _ in 0..4 {
            calm.act(Act::Truce { a: 0, b: 1 });
            calm.run_until(calm.now + 10 * DAY);
        }
        assert!(balanced(&calm));
        helped += went(&calm);
    }
    assert!(done >= 4, "{done} caravans came home with something");
    assert!(helped >= 4, "only {helped} caravans under a truce");
}

/// Sends a caravan and robbers after it, and waits until they have met.
fn robbery(seed_attack: i64) -> (World, Vec<News>) {
    let mut w = two(false, |c| {
        quiet(c);
        c.diplomacy.ask_percent = 0;
        c.trade.rob_reach = 5000;
        c.factions.iter_mut().for_each(|f| (f.attack, f.defense) = (seed_attack, 100));
    });
    w.act(Act::Trade { from: 0, to: 1 });
    w.run_until(w.now + 100);
    w.act(Act::Rob { from: 1, to: 0 });
    w.run_until(w.now + 100);
    let t = trips(&mut w);
    assert!(t.iter().any(|t| t["what"] == "robbers"), "nobody went: {t:?}");
    let end = t.iter().map(|t| number(t, "left") + 2 * number(t, "walk") + number(t, "stay") + 200).max().unwrap();
    let mut news = Vec::new();
    while w.now < end {
        w.run_until(w.now + 100);
        assert!(balanced(&w), "clay went missing at {}", w.now);
        news.append(w.news.as_mut().unwrap());
    }
    (w, news)
}

#[test]
fn robbers_take_the_load_home() {
    let (w, news) = robbery(1_000_000);
    let Some(News::Robbed { city: 0, by: 1, won: true, load, .. }) = news.iter().find(|n| matches!(n, News::Robbed { .. })) else { panic!("{news:?}") };
    assert!(load.n > 0 && w.cities[0].totals.robbed == 1 && w.cities[0].totals.trades == 0);
    let kept = if load.good == Ware::Clay { load.n } else { w.cities[1].ware(load.good) };
    assert!(kept >= load.n && w.cities[1].trade().ambush.is_none());
}

#[test]
fn guards_can_win() {
    let (w, news) = robbery(1);
    assert!(news.iter().any(|n| matches!(n, News::Robbed { won: false, .. })), "{news:?}");
    assert!(w.cities[0].totals.robbed == 0 && w.cities[0].totals.trades == 1, "the caravan did not get through");
}

#[test]
fn whoever_kills_a_caravan_gets_what_it_carried() {
    for robbers in [false, true] {
        let mut w = two(true, quiet);
        w.act(Act::Trade { from: 0, to: 1 });
        w.run_until(w.now + 200);
        let t = trips(&mut w);
        let (arrived, who) = (w.ledger().arrived, party(&t[0]));
        for (i, &(soldier, generation)) in who.iter().enumerate() {
            let left = number(&trips(&mut w)[0]["load"], "n");
            let part = left.div_ceil((who.len() - i) as u64);
            let before = w.ledger().arrived;
            w.act(if robbers { Act::Grab { city: 0, soldier, generation } } else { Act::Slay { city: 0, soldier, generation } });
            let body = if robbers { 64 } else { 32 };
            assert_eq!(before - w.ledger().arrived, part as i64 + body);
        }
        assert_eq!(arrived - w.ledger().arrived, 192 + 3 * if robbers { 64 } else { 32 });
        assert!(trips(&mut w).is_empty() && balanced(&w));
        w.run_until(w.now + 3 * DAY);
        assert!(w.cities[0].trade().caravan.is_none() && balanced(&w));
    }
}

#[test]
fn caravans_survive_saving_and_old_saves_still_load() {
    let mut w = two(true, quiet);
    w.act(Act::Trade { from: 0, to: 1 });
    w.run_until(w.now + 300);
    let cfg = w.map.cfg.clone();
    let mut b = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    let end = w.now + 5 * DAY;
    w.run_until(end);
    b.run_until(end);
    assert_eq!(w.fingerprint(), b.fingerprint());

    // Before there was trade.
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("trade");
        c["jobs"].as_array_mut().unwrap().truncate(9);
    }
    let mut old = World::load(cfg, v.to_string().as_bytes(), 1).unwrap();
    old.run_until(old.now + 5 * DAY);
    assert!(balanced(&old));
}

/// Cities that fall, move, fight and trade all at once, on any number of threads.
#[test]
fn clay_balances_in_a_busy_world() {
    let run = |seed, threads| {
        let mut cfg = Config::parse(BALANCE).unwrap();
        cfg.world.starting_camps = 30;
        cfg.trade.wait_days = 0;
        cfg.trade.rob_percent = 100;
        cfg.trade.rob_wait_days = 0;
        let mut w = World::new(cfg, seed, threads);
        w.parallel_events = 0;
        for d in 1..=120 {
            w.run_until(d * DAY / 2);
            assert!(balanced(&w), "clay went missing on day {}", d / 2);
        }
        let t = |f: fn(&clay_core::city::Totals) -> u32| w.cities.iter().map(|c| f(&c.totals)).sum::<u32>();
        assert!(w.cities.iter().any(|c| c.status(&w.map.cfg).plan != Plan::Join));
        (w.fingerprint(), t(|t| t.trades), t(|t| t.robbed))
    };
    // One world alone may be unlucky.
    let (mut trades, mut robbed) = (0, 0);
    for seed in 7..10 {
        let one = run(seed, 1);
        assert!(one == run(seed, 4) && one == run(seed, 8));
        trades += one.1;
        robbed += one.2;
    }
    assert!(trades >= 15 && robbed > 2, "{trades} trades, {robbed} robbed");
}

/// A city about to build its wonder buys the rare thing it takes, and does not sell its own.
#[test]
fn a_city_buys_what_its_wonder_needs() {
    // So that the other one always has a use for clay.
    let mut w = two(false, |cfg| cfg.trade.want_percent = 500);
    // Not friends, but one serves the other.
    w.cities[1].overlord = Some(0);
    w.act(Act::Expand { city: 0, districts: 0 });
    w.act(Act::Give { city: 0, pieces: 100 * BLOCK });
    w.run_until(w.now + 2 * DAY);
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    let needs: Good = serde_json::from_value(v["cities"][0]["treasure"][1].clone()).unwrap();
    w.act(Act::Give { city: 0, pieces: 2000 * BLOCK });
    w.act(Act::Goods { city: 0, good: needs, count: 5 });
    w.act(Act::Goods { city: 1, good: needs, count: 60 });
    let mut had = 5;
    for _ in 0..12 * DAY / 100 {
        w.run_until(w.now + 100);
        let has = w.cities[0].goods.count(needs);
        assert!(!w.cities[0].wonders().is_empty() || has >= had, "it sold what it needs");
        had = has;
        assert!(balanced(&w));
    }
    assert!(w.cities[1].goods.count(needs) < 60 && (had > 8 || !w.cities[0].wonders().is_empty()), "it has {had}");
}

/// Those who wait behind a rival's wall do not go trading. And if a walled in
/// village gives up while its caravan is out, none of the clay is lost track of.
#[test]
fn a_walled_in_village_loses_its_caravan() {
    let mut w = two(false, |cfg| {
        quiet(cfg);
        cfg.factions.iter_mut().for_each(|f| f.stubborn = 0);
    });
    w.act(Act::Expand { city: 1, districts: 2 });
    let see = |w: &mut World| serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap()["cities"][0].clone();
    let doing = |c: &Value, job: u64| -> Vec<(u32, u32)> {
        c["soldiers"].as_array().unwrap().iter().filter(|s| s[2] == job).map(|s| (s[0].as_u64().unwrap() as u32, s[1].as_u64().unwrap() as u32)).collect()
    };
    while doing(&see(&mut w), 4).is_empty() {
        assert!(w.now < 5 * DAY, "nobody dug for clay");
        w.run_until(w.now + 100);
    }
    let c = see(&mut w);
    let caught = doing(&c, 4);
    // From every pit they have, or open later.
    let wall_in = |w: &mut World, caught: &[(u32, u32)]| {
        for h in see(w)["holdings"].as_array().unwrap() {
            w.act(Act::CutOff { city: 0, by: 1, deposit: h[1].as_u64().unwrap() as u32, home: true, caught: caught.to_vec() });
        }
    };
    wall_in(&mut w, &caught);
    let shut = doing(&see(&mut w), 9);
    assert!(!shut.is_empty());
    for _ in 0..110 {
        w.run_until(w.now + 100);
        wall_in(&mut w, &[]);
    }
    w.act(Act::Trade { from: 0, to: 1 });
    w.run_until(w.now + 100);
    let t = trips(&mut w);
    assert!(t.len() == 1 && party(&t[0]).iter().all(|p| !shut.contains(p)), "{t:?}");
    for _ in 0..40 {
        w.run_until(w.now + 100);
        wall_in(&mut w, &[]);
        assert!(balanced(&w));
    }
    assert!(w.cities[0].collapsed_at.is_some() && trips(&mut w).is_empty(), "stage {}, {} people", w.cities[0].stage, w.cities[0].population());
    w.run_until(w.now + 3 * DAY);
    assert!(balanced(&w));
}
