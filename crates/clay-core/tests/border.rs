//! The wall along the border of an empire: where it goes, who builds it, and what becomes of it.
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::world::distance;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// Some rivals with nothing going on, all answering to the first.
fn empire(seed: u64, cities: usize, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = cities;
    cfg.world.camp_soldiers = 40;
    cfg.world.starter_pieces = 80 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.letters.run_percent = 0;
    cfg.walls.link_reach = 100_000;
    let e = &mut cfg.empires;
    (e.strain, e.hunger, e.defeat, e.no_avatar, e.neglect, e.ambition_percent) = (0, 0, 0, 0, 0, 0);
    for f in &mut cfg.factions {
        f.raid_percent = 0;
    }
    edit(&mut cfg);
    let mut w = World::new(cfg, seed, 1);
    w.news = Some(Vec::new());
    w.run_until(3 * DAY);
    for city in 0..cities as u32 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w.run_until(5 * DAY);
    for city in 1..cities as u32 {
        w.act(Act::Swear { city, to: 0, unrest: 0 });
    }
    w
}

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

fn days(w: &mut World, n: u64) {
    for _ in 0..n * 4 {
        w.run_until(w.now + DAY / 4);
        assert!(balanced(w));
    }
}

fn stretch(w: &mut World, from: u32, to: u32) {
    w.act(Act::Wall { city: from, tier: 4, to: Some(to) });
}

#[test]
fn it_runs_around_the_outside() {
    for seed in 0..12 {
        let w = empire(seed, 6, |_| {});
        let all = w.border(0);
        assert!(all.len() >= 3 && all.iter().all(|p| p.0 < p.1), "{all:?}");
        let at = |c: u32| w.cities[c as usize].pos;
        for &(a, b) in &all {
            // Everyone else is on one side of it.
            let (a, b) = (at(a), at(b));
            let side = |p: (i64, i64)| ((b.0 - a.0) * (p.1 - a.1) - (b.1 - a.1) * (p.0 - a.0)).signum();
            let sides: Vec<i64> = w.cities.iter().map(|c| side(c.pos)).filter(|s| *s != 0).collect();
            assert!(sides.iter().all(|s| *s == sides[0]), "seed {seed}");
        }
        // One closed line: it comes to every city on it and leaves again.
        for c in 0..6 {
            let n = all.iter().filter(|p| p.0 == c || p.1 == c).count();
            assert!(n == 0 || n == 2, "seed {seed}: {n} at {c}");
        }
        // Nobody walks that far.
        let mut near = w.map.cfg.clone();
        near.walls.link_reach = all.iter().map(|p| distance(at(p.0), at(p.1))).max().unwrap() - 1;
        let near = World::load(near, &w.save().unwrap(), 1).unwrap();
        assert!(near.border(0).len() < all.len());
    }
    // Two are no empire.
    assert!(empire(1, 2, |_| {}).border(0).is_empty());
    assert!(empire(1, 4, |_| {}).border(1).is_empty(), "a subject has no border of its own");
}

/// Whoever is big enough builds on along the border, whatever its colours.
#[test]
fn members_join_their_pieces_into_one() {
    let mut w = empire(3, 4, |c| { c.walls.link_pieces = 1; c.walls.links = 0; });
    let all = w.border(0);
    for city in 0..4 {
        w.act(Act::Expand { city, districts: 1 });
        w.act(Act::Wall { city, tier: 4, to: None });
    }
    let mut seen = 0;
    for _ in 0..120 {
        for city in 0..4 {
            w.act(Act::Give { city, pieces: 20 * BLOCK });
            w.act(Act::Donate { city, stone: 2000, wood: 0 });
        }
        days(&mut w, 1);
        assert_eq!(w.border(0), all);
        let links: Vec<(u32, u32)> = w.cities.iter().flat_map(|c| c.wall().links.iter().map(move |l| (c.id.min(l.to), c.id.max(l.to)))).collect();
        assert!(links.iter().all(|l| all.contains(l)), "{links:?} not all along {all:?}");
        let mut once = links.clone();
        once.sort();
        once.dedup();
        assert_eq!(once.len(), links.len(), "built twice");
        let b = w.border_wall(0);
        assert!(b.done >= seen && b.all == all.len());
        seen = b.done;
        if b.done == b.all {
            break;
        }
    }
    days(&mut w, 2);
    let b = w.border_wall(0);
    assert_eq!(b.done, b.all, "never finished");
    let told = w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::GreatWall { city: 0, cities, blocks } if *cities == b.all && *blocks == b.blocks)).count();
    assert_eq!((told, w.cities[0].totals.great_walls), (1, 1), "told once");
    assert!(w.cities.iter().any(|c| c.faction != w.cities[0].faction), "all of one colour");
}

#[test]
fn nobody_goes_on_building_towards_an_enemy() {
    let mut w = empire(3, 4, |_| {});
    let (a, b) = w.border(0).into_iter().find(|p| p.0 != 0 && w.cities[p.0 as usize].faction != w.cities[p.1 as usize].faction).expect("no such pair");
    w.act(Act::Wall { city: a, tier: 4, to: None });
    w.act(Act::Expand { city: a, districts: 1 });
    // Half a wall, from a save.
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    let end = w.cities[b as usize].pos;
    v["cities"][a as usize]["wall"]["links"] = serde_json::json!([{ "to": b, "end": [end.0, end.1], "pieces": 5, "total": 1_000_000 }]);
    let half = |v: &Value, free: bool| {
        let mut v = v.clone();
        if free {
            v["cities"][b as usize]["overlord"] = Value::Null;
        }
        // And one from before there were borders.
        v["cities"][0].as_object_mut().unwrap().remove("walled_in");
        let mut w = World::load(w.map.cfg.clone(), v.to_string().as_bytes(), 1).unwrap();
        days(&mut w, 2);
        w.cities[a as usize].wall().links.iter().any(|l| l.to == b)
    };
    assert!(half(&v, false), "they gave up on a friend");
    assert!(!half(&v, true), "they build on towards someone who left");
}

#[test]
fn everyone_hears_how_far_it_is() {
    let mut w = empire(5, 4, |_| {});
    let all = w.border(0);
    stretch(&mut w, all[0].0, all[0].1);
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots: vec![], range: 100 })).unwrap();
    let b = &v["borders"][0];
    assert_eq!((b[0].as_u64(), b[1]["done"].as_u64(), b[1]["all"].as_u64()), (Some(0), Some(1), Some(all.len() as u64)));
    let long = distance(w.cities[all[0].0 as usize].pos, w.cities[all[0].1 as usize].pos);
    assert_eq!(b[1]["blocks"].as_i64(), Some(long));
}

#[test]
fn it_is_the_same_on_any_number_of_threads() {
    let run = |threads| {
        let mut w = World::new(Config::parse(BALANCE).unwrap(), 77, threads);
        w.run_until(150 * DAY);
        (w.fingerprint(), w.cities.iter().map(|c| c.wall().links.len()).sum::<usize>())
    };
    let one = run(1);
    assert!(one.1 > 0);
    assert_eq!(one, run(4));
    assert_eq!(one, run(8));
}
