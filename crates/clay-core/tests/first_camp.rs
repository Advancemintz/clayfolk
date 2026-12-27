//! The camp a new player finds should usually live long enough to matter.
use clay_core::world::Land;
use clay_core::{Config, World};

#[test]
fn the_first_camp_usually_grows() {
    let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    cfg.world.window_ticks = 100;
    let n = 60;
    let mut stages = [[0; 6]; 4];
    for seed in 0..n {
        let mut w = World::on_land(cfg.clone(), seed, 1, Some(Land { side: 1, dry: vec![true] }));
        for (k, day) in [3, 6, 12, 25].into_iter().enumerate() {
            w.run_until(day * 24_000);
            let c = &w.cities[0];
            stages[k][if c.collapsed_at.is_some() { 5 } else { c.stage }] += 1;
        }
    }
    println!("day 3, 6, 12, 25: camp, settlement, village, town, city, gone: {stages:?}");
    assert!(stages[2][5] * 4 < n, "too many first camps die: {stages:?}");
    assert!(stages[3][2..5].iter().sum::<u64>() * 2 > n, "too few become villages: {stages:?}");
}
