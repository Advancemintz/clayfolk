//! Tiny mines, and tools of flint, copper and iron that nobody had to give them.
use clay_core::city::{mine::Ore, tools::Tool};
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const DAY: u64 = 24_000;
const BALANCE: &str = include_str!("../../../config/balance.toml");

fn world(threads: usize, change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    // Faster than usual, so that one city gets to the bottom.
    let m = &mut cfg.mines;
    (m.people_per_miner, m.trip_ticks, m.find, m.layers, m.keep) = (25, 1600, 2, [0, 30, 90], 24);
    change(&mut cfg);
    let mut w = World::new(cfg, 5, threads);
    w.news = Some(Vec::new());
    w
}

/// With enough clay for a village.
fn village(threads: usize, change: impl Fn(&mut Config)) -> World {
    let mut w = world(threads, change);
    w.act(Act::Give { city: 0, pieces: 60 * BLOCK });
    w
}

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// What each holds
fn held(w: &mut World) -> Vec<(u32, u32, u64)> {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    let n = |v: &Value, i: usize| v[i].as_u64().unwrap();
    v["cities"][0]["soldiers"].as_array().unwrap().iter().map(|s| (n(s, 0) as u32, n(s, 1) as u32, n(s, 7))).collect()
}

#[test]
fn each_layer_needs_a_pick_from_the_one_above() {
    let mut w = village(1, |_| {});
    let layers = w.map.cfg.mines.layers;
    let (mut struck, mut picks) = (Vec::new(), [0; 4]);
    while w.now < 200 * DAY {
        w.run_until(w.now + 500);
        for n in w.news.as_mut().unwrap().drain(..) {
            if let News::Struck { city: 0, ore } = n {
                struck.push(ore);
            }
        }
        let m = *w.cities[0].mine();
        assert!(m.pick >= 1 || m.depth < layers[1], "copper with bare hands: {m:?}");
        assert!(m.pick >= 2 || m.depth < layers[2], "iron without copper: {m:?}");
        assert!(m.ore.iter().all(|n| *n >= 0) && balanced(&w), "{m:?}");
        if picks[m.pick] == 0 {
            picks[m.pick] = w.now / DAY;
        }
        // Counted right, whoever holds them.
        let hands = held(&mut w);
        for (g, f) in w.cities[0].tools().fine.iter().enumerate() {
            for k in 0..3 {
                let out = hands.iter().filter(|h| h.2 == (16 + g * 3 + k) as u64).count() as i64;
                assert_eq!(f.whole[k] - f.idle[k], out, "lost count of {k} of grade {} at {}", g + 1, w.now);
            }
        }
    }
    println!("picks of each grade on day {picks:?}");
    assert_eq!(struck, [Ore::Copper, Ore::Iron]);
    let c = &w.cities[0];
    assert!(c.mine().pick == 3 && c.totals.fine > 10, "{:?}, {} made", c.mine(), c.totals.fine);
    assert!(c.tools().fine[0].whole[Tool::Pot as usize] == 0, "a pot of flint");
    assert!(c.tools().fine[2].whole.iter().all(|n| *n > 0), "{:?}", c.tools());
}

/// They stop when they have plenty, and camps do not begin.
#[test]
fn they_only_mine_what_they_need() {
    let mut w = village(1, |c| c.tools.per_100_people = [0; 3]);
    w.run_until(150 * DAY);
    let (m, c) = (*w.cities[0].mine(), w.map.cfg.mines.clone());
    assert!(m.depth == c.layers[2] && m.ore.iter().all(|n| *n <= 2 * c.keep), "{m:?}");
    let mut w = village(1, |c| c.mines.people_per_miner = 0);
    w.run_until(100 * DAY);
    assert!(w.cities[0].mine().depth == 0 && w.cities[0].totals.fine == 0);
}

#[test]
fn a_better_tool_does_more_and_costs_no_clay() {
    let home = |grade: usize| -> i64 {
        (0..12).map(|seed| {
            let mut cfg = Config::parse(BALANCE).unwrap();
            cfg.tools.per_100_people = [0; 3];
            cfg.tools.uses = [10_000; 3];
            cfg.strays.packs_per_day = 0;
            let mut w = World::new(cfg, seed, 1);
            let had = w.ledger().arrived;
            for city in 0..w.cities.len() as u32 {
                [Tool::Shovel, Tool::Pot, Tool::Trowel].into_iter().for_each(|tool| w.act(Act::Tools { city, tool, count: 20, grade }));
            }
            assert!((w.ledger().arrived > had) == (grade == 0));
            w.run_until(12 * DAY);
            assert!(balanced(&w));
            w.starting_clay() - w.ledger().ground - w.ledger().held - w.ledger().arrived
        }).sum()
    };
    let (clay, iron) = (home(0), home(3));
    println!("{iron} pieces brought home with iron tools and {clay} with clay ones");
    assert!(iron > clay);
}

/// Hit someone with an iron tool and it is gone from the city, with nothing owed.
#[test]
fn a_fine_tool_can_be_taken() {
    for slay in [true, false] {
        let mut w = world(1, |c| c.tools.per_100_people = [0; 3]);
        w.act(Act::Tools { city: 0, tool: Tool::Shovel, count: 5, grade: 3 });
        let who = (0..2000).find_map(|_| {
            w.run_until(w.now + 100);
            held(&mut w).into_iter().find(|h| h.2 == 22)
        }).expect("nobody used one");
        let (soldier, generation) = (who.0, who.1);
        let arrived = w.ledger().arrived;
        w.act(if slay { Act::Slay { city: 0, soldier, generation } } else { Act::Grab { city: 0, soldier, generation } });
        assert_eq!(arrived - w.ledger().arrived, if slay { 32 } else { 64 });
        assert!(w.cities[0].tools().fine[2].whole[0] == 4 && balanced(&w));
        w.run_until(w.now + 10 * DAY);
        assert!(balanced(&w));
    }
}

/// Wars, moves and hunger call people away from the mine and the anvil.
#[test]
fn mines_are_the_same_on_any_number_of_threads() {
    let cfg = Config::parse(BALANCE).unwrap();
    let run = |threads| {
        let mut w = World::new(cfg.clone(), 78, threads);
        while w.now < 150 * DAY {
            w.run_until(w.now + DAY / 2);
            assert!(balanced(&w), "clay went missing at {}", w.now);
        }
        w
    };
    let (a, b, c) = (run(1), run(4), run(8));
    assert!(a.fingerprint() == b.fingerprint() && a.fingerprint() == c.fingerprint());
    assert!(a.cities.iter().map(|c| c.totals.fine).sum::<u32>() > 0);
    for c in &a.cities {
        let (m, t) = (c.mine(), c.tools());
        assert!(t.fine.iter().flat_map(|f| f.idle).all(|n| n >= 0) && m.ore.iter().all(|n| *n >= 0), "{m:?} {t:?}");
        assert!(!format!("{m:?}").contains('-'), "ended something twice: {m:?}");
        assert!(c.collapsed_at.is_none() || (m.depth == 0 && t.at_least(1, 0) == 0), "a fallen city still mines");
    }
}

#[test]
fn mines_survive_saving_and_old_saves_still_load() {
    let mut w = village(1, |_| {});
    w.run_until(60 * DAY + 5000);
    assert!(w.cities[0].mine().depth > 0);
    let cfg = w.map.cfg.clone();
    let mut b = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    w.run_until(70 * DAY);
    b.run_until(70 * DAY);
    assert_eq!(w.fingerprint(), b.fingerprint());

    let mut w = village(1, |c| c.mines.people_per_miner = 0);
    w.run_until(60 * DAY + 5000);
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("mine");
        c["tools"].as_object_mut().unwrap().remove("fine");
        c["totals"].as_object_mut().unwrap().remove("fine");
    }
    let mut old = World::load(cfg, v.to_string().as_bytes(), 1).unwrap();
    old.run_until(70 * DAY);
    assert!(balanced(&old) && old.cities[0].mine().depth > 0);
}
