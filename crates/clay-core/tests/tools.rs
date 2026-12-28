//! Tiny tools: making them, using them up, and what becomes of them.
use clay_core::city::tools::{COST, Tool};
use clay_core::game::{Act, Ask};
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// A young world where nothing else goes on.
fn world(threads: usize, change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    cfg.mines.people_per_miner = 0; // better tools have their own tests
    change(&mut cfg);
    let mut w = World::new(cfg, 5, threads);
    w.news = Some(Vec::new());
    w
}

fn all(w: &World) -> i64 {
    w.cities[0].tools().whole.iter().sum()
}

/// job and tool of each
fn people(w: &mut World) -> Vec<(u32, u32, u64, u64)> {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    let n = |v: &Value, i: usize| v[i].as_u64().unwrap();
    v["cities"][0]["soldiers"].as_array().unwrap().iter().map(|s| (n(s, 0) as u32, n(s, 1) as u32, n(s, 2), n(s, 7))).collect()
}

/// Runs until someone holds a tool.
fn until_held(w: &mut World) -> (u32, u32, u64) {
    for _ in 0..4000 {
        w.run_until(w.now + 100);
        if let Some(p) = people(w).into_iter().find(|p| p.3 > 0) {
            return (p.0, p.1, p.3);
        }
    }
    panic!("nobody ever used a tool");
}

#[test]
fn they_make_tools_and_wear_them_out() {
    let mut w = world(1, |_| {});
    let mut seen = [false; 4];
    while w.now < 80 * DAY {
        w.run_until(w.now + 500);
        assert!(balanced(&w), "clay went missing at {}", w.now);
        let hold = people(&mut w);
        for t in 0..3 {
            let c = w.cities[0].tools();
            let out = hold.iter().filter(|p| p.3 == t as u64 + 1).count() as i64;
            assert_eq!(c.whole[t] - c.idle[t], out, "lost count of {t} at {}", w.now);
        }
        for p in hold {
            seen[p.3 as usize] = true;
            // Shovels dig, pots haul and trowels build.
            assert!(p.3 == 0 || p.2 == p.3 + 3 || (p.2, p.3) == (7, 2), "job {} with tool {}", p.2, p.3);
        }
    }
    let t = &w.cities[0].totals;
    // Later on they use better ones from their mine.
    assert!(seen == [true; 4] && t.tools > 10 && t.worn >= 3 * COST, "{seen:?}, {} made, {} worn", t.tools, t.worn);
    assert!(w.cities[0].tools().idle.iter().all(|n| *n >= 0));
}

/// The same worlds, where someone gives every camp tools or nobody does.
#[test]
fn tools_get_more_done() {
    let dug = |gift: i64| -> i64 {
        (0..12).map(|seed| {
            let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
            cfg.tools.per_100_people = [0; 3];
            cfg.tools.uses = [10_000; 3];
            cfg.strays.packs_per_day = 0;
            let mut w = World::new(cfg, seed, 1);
            for city in 0..w.cities.len() as u32 {
                [Tool::Shovel, Tool::Pot, Tool::Trowel].into_iter().for_each(|tool| w.act(Act::Tools { city, tool, count: gift, grade: 0 }));
            }
            w.run_until(12 * DAY);
            assert!(balanced(&w));
            w.starting_clay() - w.ledger().ground - w.ledger().held
        }).sum()
    };
    let (with, without) = (dug(20), dug(0));
    println!("{with} pieces brought home with tools and {without} without");
    assert!(with * 100 > without * 105, "{with} pieces with tools and {without} without");
}

#[test]
fn a_tool_can_be_taken_and_given_back() {
    for slay in [true, false] {
        let mut w = world(1, |_| {});
        let (soldier, generation, kind) = until_held(&mut w);
        let (had, arrived, k) = (all(&w), w.ledger().arrived, kind as usize - 1);
        w.act(if slay { Act::Slay { city: 0, soldier, generation } } else { Act::Grab { city: 0, soldier, generation } });
        assert_eq!(arrived - w.ledger().arrived, COST + if slay { 32 } else { 64 });
        assert!(all(&w) == had - 1 && balanced(&w));
        let tool = [Tool::Shovel, Tool::Pot, Tool::Trowel][k];
        let idle = w.cities[0].tools().idle[k];
        w.act(Act::Tools { city: 0, tool, count: 2, grade: 0 });
        assert!(w.cities[0].tools().idle[k] == idle + 2 && balanced(&w));
        w.run_until(w.now + 20 * DAY);
        assert!(balanced(&w));
    }
}

/// Raids, moves and hungry people walking out all call people away from their work.
#[test]
fn no_tool_is_forgotten_whatever_happens() {
    let cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    let run = |threads| {
        let mut w = World::new(cfg.clone(), 77, threads);
        while w.now < 150 * DAY {
            w.run_until(w.now + DAY / 2);
            assert!(balanced(&w), "clay went missing at {}", w.now);
        }
        w
    };
    let (a, b, c) = (run(1), run(4), run(8));
    assert!(a.fingerprint() == b.fingerprint() && a.fingerprint() == c.fingerprint());
    for c in a.cities.iter().filter(|c| c.collapsed_at.is_some()) {
        assert!(c.tools().whole == [0; 3] && c.tools().idle == [0; 3], "a fallen city still has tools: {:?}", c.tools());
    }
    assert!(a.ledger().tools > 0 && a.ledger().used_worn > 0);
}

#[test]
fn tools_survive_saving_and_old_saves_still_load() {
    let mut w = world(1, |_| {});
    w.act(Act::Give { city: 0, pieces: 10 * BLOCK });
    until_held(&mut w);
    let cfg = w.map.cfg.clone();
    let mut b = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    let end = w.now + 5 * DAY;
    w.run_until(end);
    b.run_until(end);
    assert_eq!(w.fingerprint(), b.fingerprint());

    // Before there were any.
    let mut w = world(1, |c| c.tools.per_100_people = [0; 3]);
    w.run_until(10 * DAY + 3000);
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("tools");
        c["soldiers"].as_object_mut().unwrap().remove("tool");
        ["tools", "worn"].iter().for_each(|k| { c["totals"].as_object_mut().unwrap().remove(*k); });
    }
    let mut old = World::load(cfg, v.to_string().as_bytes(), 1).unwrap();
    assert!(balanced(&old));
    until_held(&mut old);
    assert!(balanced(&old));
}
