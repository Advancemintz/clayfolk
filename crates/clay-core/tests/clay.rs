//! Clay is what growth is made of, and running out of it has to show.
use clay_core::game::Act;
use clay_core::world::Land;
use clay_core::{Config, World};

const DAY: u64 = 24_000;

fn world(seed: u64, quiet: bool) -> World {
    let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    cfg.world.window_ticks = 100;
    if quiet {
        // Only clay should decide this one.
        cfg.strays.packs_per_day = 0;
        cfg.war.min_population = 1_000_000;
    }
    World::on_land(cfg, seed, 1, Some(Land { side: 1, dry: vec![true] }))
}

fn size(w: &World) -> i64 {
    w.cities[0].population()
}

#[test]
fn growth_stalls_when_the_clay_runs_out() {
    let (mut fed, mut starved, mut worlds) = (0, 0, 0);
    for seed in 0..40 {
        let run = |drain: bool| {
            let mut w = world(seed, true);
            w.run_until(5 * DAY);
            let before = size(&w);
            if drain {
                for deposit in 0..w.deposit_count() as u32 {
                    let pieces = w.deposit_left(deposit).0;
                    w.act(Act::Mine { deposit, pieces, player: None });
                }
            }
            w.run_until(15 * DAY);
            (before, size(&w), w.cities[0].collapsed_at.is_some())
        };
        let (a, b) = (run(false), run(true));
        assert_eq!(a.0, b.0);
        if a.2 {
            continue; // lost to hunters either way
        }
        worlds += 1;
        fed += a.1 - a.0;
        starved += b.1 - b.0;
    }
    println!("{worlds} worlds: gained {fed} people with clay and {starved} without");
    assert!(worlds > 20 && fed > 0);
    assert!(starved * 4 < fed, "grew {starved} without clay and {fed} with it");
}

#[test]
fn a_camp_made_by_a_player_has_a_fair_start() {
    let (mut grew, mut gone, n) = (0, 0, 60);
    for seed in 0..n {
        let mut w = world(seed, false);
        let id = w.cities.len();
        w.act(Act::Found { x: 5150, z: 5150, count: 4, made: true, faction: None });
        w.run_until(12 * DAY);
        let c = &w.cities[id];
        grew += (c.collapsed_at.is_none() && c.stage >= 1) as u64;
        gone += c.collapsed_at.is_some() as u64;
    }
    println!("of {n} camps of four, {grew} became settlements and {gone} died out by day 12");
    assert!(grew * 2 > n, "only {grew} of {n} grew, {gone} died");
}
