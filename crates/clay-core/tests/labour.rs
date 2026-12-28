//! What an avatar digs, fells and carries home.
use clay_core::city::avatar::{Dig, Want, block_ticks};
use clay_core::city::golems::AVATAR;
use clay_core::game::{Act, Ask};
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// One city with an avatar, all the clay it can store, and nobody to bother it.
fn city(set: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 1;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.mines.people_per_miner = 0;
    set(&mut cfg);
    let mut w = World::new(cfg, 5, 1);
    w.act(Act::Expand { city: 0, districts: 3 });
    w.act(Act::Give { city: 0, pieces: 2000 * BLOCK });
    w.act(Act::Mould { city: 0, kind: AVATAR });
    w.run_until(100); // so that each day here has a midnight in it
    w
}

fn day(w: &mut World) {
    w.run_until(w.now + DAY);
    assert_eq!(w.ledger().implied_start(), w.starting_clay(), "clay went missing");
}

fn wants(w: &mut World) -> serde_json::Value {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    v["cities"][0]["labour"][0].clone()
}

/// The same as Minecraft: a stone pickaxe takes 0.6 seconds for stone, and an iron one 0.4.
#[test]
fn as_fast_as_a_player() {
    assert_eq!([(150, 4), (150, 6), (300, 6), (200, 6)].map(|(h, s)| block_ticks(h, s) - 6), [12, 8, 15, 10]);
}

#[test]
fn a_wall_gets_stone_and_some_wood() {
    let mut w = city(|_| {});
    w.act(Act::Wall { city: 0, tier: 4, to: None });
    // Raiders have been.
    w.map.cfg.walls.pieces[4] += 60_000;
    assert_eq!(wants(&mut w)[0], "stone");
    day(&mut w);
    let owed = w.cities[0].labour().owed;
    let (stone, wood) = (owed[Dig::Quarry as usize], owed[Dig::Trees as usize]);
    assert!(stone > 0 && stone + wood <= 10_000 / block_ticks(150, 4), "dug {stone} and felled {wood} in one day");
    for _ in 0..3 {
        day(&mut w);
    }
    assert!(w.cities[0].labour().owed[Dig::Trees as usize] > 0, "no wood");
}

/// The way down comes first, and then only as much as they need.
#[test]
fn ore_takes_stairs() {
    let mut w = city(|c| c.avatar.work_ticks = 3000);
    assert_eq!(wants(&mut w)[0], "iron");
    day(&mut w);
    let l = *w.cities[0].labour();
    assert!(l.stairs > 0 && l.stairs < 170 && w.cities[0].mine().ore[2] == 0, "{l:?}");
    for _ in 0..30 {
        w.act(Act::Give { city: 0, pieces: 100 * BLOCK }); // or it would go for clay first
        day(&mut w);
    }
    let keep = w.map.cfg.mines.keep;
    assert!((keep..keep + 8).contains(&w.cities[0].mine().ore[2]), "{:?}", w.cities[0].mine());
    assert!(w.cities[0].labour().stairs == 170 && wants(&mut w)[0] != "gems", "gems without a pick of iron");
    w.act(Act::Give { city: 0, pieces: 1000 * BLOCK });
    w.act(Act::Sink { city: 0, depth: 10_000 });
    for want in [Want::Stone, Want::Wood] {
        w.act(Act::Nowhere { city: 0, want }); // they have begun on a wall
    }
    assert_eq!(wants(&mut w)[0], "gems");
}

/// What the game has shown is not counted twice.
#[test]
fn work_that_was_seen_counts_once() {
    let mut w = city(|_| {});
    day(&mut w);
    let before = *w.cities[0].labour();
    w.act(Act::Toil { city: 0, ticks: 24_000 });
    w.act(Act::Haul { city: 0, want: Want::Iron, count: 3 });
    let ore = w.cities[0].mine().ore[2];
    day(&mut w);
    assert_eq!((w.cities[0].labour().owed, w.cities[0].mine().ore[2]), (before.owed, ore));
    w.act(Act::Dug { city: 0, dig: Dig::Mine, blocks: 50 });
    assert_eq!(w.cities[0].labour().owed[2], before.owed[2] - 50);
}

#[test]
fn none_nearby_means_something_else() {
    let mut w = city(|_| {});
    assert_eq!(wants(&mut w)[0], "iron");
    w.act(Act::Nowhere { city: 0, want: Want::Iron });
    assert_ne!(wants(&mut w)[0], "iron");
    for _ in 0..4 {
        day(&mut w);
    }
    assert_eq!(wants(&mut w)[0], "iron");
}

/// A city that is short of clay, with none to be had, still puts it to work.
#[test]
fn no_clay_means_something_else() {
    let mut w = city(|c| (c.golems.avatar_haul_blocks, c.avatar.clay_reach) = (0, 0));
    w.map.cfg.stages.storage_blocks = [100_000; 5]; // the same clay is little in a bigger store
    assert_eq!(wants(&mut w)[0], "clay");
    let before = w.cities[0].labour().stairs;
    day(&mut w);
    assert!(w.cities[0].labour().stairs > before && wants(&mut w)[0] != "clay", "{:?}", w.cities[0].labour());
}
