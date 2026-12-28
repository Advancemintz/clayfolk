//! Lumps of clay that get up and dig, and lie down again.
use clay_core::city::wonder::Marvel;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const DAY: u64 = 24_000;
const BALANCE: &str = include_str!("../../../config/balance.toml");

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Quiet, with mines that are quick to dig.
fn world(threads: usize) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    let m = &mut cfg.mines;
    (m.people_per_miner, m.trip_ticks, m.find, m.layers) = (25, 1600, 2, [0, 30, 90]);
    let mut w = World::new(cfg, 5, threads);
    w.news = Some(Vec::new());
    w
}

/// From the crystals to the fire without anyone's help, and only once they have iron picks.
#[test]
fn a_village_wakes_one_by_itself() {
    let mut w = world(1);
    w.act(Act::Give { city: 0, pieces: 60 * BLOCK });
    w.act(Act::Wonder { city: 0, whole: true, kind: Some(Marvel::Lighthouse) }); // for its altar
    let (mut woke, mut slept) = (0, 0);
    while w.now < 200 * DAY {
        w.run_until(w.now + 500);
        assert!(balanced(&w), "clay went missing at {}", w.now);
        let l = *w.cities[0].lump();
        assert!(l.crystals == 0 || w.cities[0].mine().pick == 3, "crystals without iron");
        assert!(l.until == 0 || l.clay == BLOCK, "{l:?}");
        for n in w.news.as_mut().unwrap().drain(..) {
            match n {
                News::Woke { city: 0 } => woke += 1,
                News::Slept { city: 0 } => slept += 1,
                _ => {}
            }
        }
        assert!(woke == slept || woke == slept + 1);
    }
    println!("{woke} woke and {slept} slept");
    assert!(slept > 1);
}

/// What it brings up is new, and all that it was made of comes back.
#[test]
fn it_finds_clay_and_costs_none() {
    let mut w = world(1);
    w.run_until(3 * DAY + 100);
    let made = w.cities[0].totals.made;
    w.act(Act::Wake { city: 0 });
    w.act(Act::Wake { city: 0 }); // one at a time
    assert_eq!(w.ledger().golems, BLOCK);
    w.run_until(9 * DAY);
    let c = &w.cities[0];
    assert!(balanced(&w) && c.lump().clay == 0 && w.ledger().golems == 0);
    let c = &w.map.cfg.waking;
    assert_eq!(w.cities[0].totals.made - made, c.days as i64 * c.find_pieces);
}

/// Wars, moves and falls find them asleep, awake and in the fire.
#[test]
fn lumps_are_the_same_on_any_number_of_threads() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.mines.layers = [0, 10, 20];
    cfg.waking.crystals = 3;
    let run = |threads| {
        let mut w = World::new(cfg.clone(), 78, threads);
        while w.now < 200 * DAY {
            w.run_until(w.now + DAY / 2);
            assert!(balanced(&w), "clay went missing at {}", w.now);
            // Few have a lighthouse, so some get theirs from us.
            w.act(Act::Wake { city: (w.now / DAY * 7 % w.cities.len() as u64) as u32 });
        }
        w
    };
    let (a, b, c) = (run(1), run(4), run(8));
    assert!(a.fingerprint() == b.fingerprint() && a.fingerprint() == c.fingerprint());
    assert!(a.cities.iter().map(|c| c.totals.woken).sum::<u32>() > 20);
    assert!(a.cities.iter().all(|c| c.collapsed_at.is_none() || c.lump().clay == 0));
}

#[test]
fn lumps_survive_saving_and_old_saves_still_load() {
    let mut w = world(1);
    w.run_until(3 * DAY);
    w.act(Act::Wake { city: 0 });
    let cfg = w.map.cfg.clone();
    let mut b = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    w.run_until(10 * DAY);
    b.run_until(10 * DAY);
    assert_eq!(w.fingerprint(), b.fingerprint());
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("lump");
        c["totals"].as_object_mut().unwrap().remove("woken");
    }
    let mut old = World::load(cfg, v.to_string().as_bytes(), 1).unwrap();
    old.run_until(12 * DAY);
    assert!(balanced(&old));
}
