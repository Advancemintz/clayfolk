use clay_core::{Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");

fn run(seed: u64, threads: usize, days: u64) -> World {
    let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, threads);
    w.parallel_events = 0; // always split work, so threading is really tested
    for day in 1..=days {
        w.run_until(day * 24_000);
        assert_eq!(w.ledger().implied_start(), w.starting_clay(), "clay changed on day {day}, seed {seed}");
    }
    w
}

#[test]
fn threads_do_not_change_results() {
    for seed in [1, 2] {
        let one = run(seed, 1, 200).fingerprint();
        assert_eq!(one, run(seed, 4, 200).fingerprint());
        assert_eq!(one, run(seed, 8, 200).fingerprint());
    }
}

#[test]
fn seeds_change_results() {
    assert_ne!(run(1, 1, 20).fingerprint(), run(2, 1, 20).fingerprint());
}

/// Clay is checked daily in `run`. This covers many worlds, and makes sure the
/// risky paths (raids, moves, renewables, collapse) really happened.
#[test]
fn clay_is_conserved_a() {
    many_worlds(10..16);
}
#[test]
fn clay_is_conserved_b() {
    many_worlds(16..22);
}
fn many_worlds(seeds: std::ops::Range<u64>) {
    let mut seen = [0u64; 5];
    for seed in seeds {
        let w = run(seed, 1, 200);
        for c in &w.cities {
            seen[0] += c.totals.raids_won as u64;
            seen[1] += c.totals.moves as u64;
            seen[2] += c.totals.made as u64;
            seen[3] += c.collapsed_at.is_some() as u64;
            seen[4] += c.totals.eaten as u64;
        }
    }
    println!("raids won, moves, made, collapsed, eaten: {seen:?}");
    assert!(seen.iter().all(|&n| n > 0), "a path was never exercised: {seen:?}");
}

/// A harsh world, so starvation and collapse are exercised whatever the tuning.
#[test]
fn clay_is_conserved_when_starving() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.deposits = 150;
    cfg.world.starting_camps = 60;
    cfg.clay.upkeep_days = 1;
    for f in &mut cfg.factions {
        f.raid_percent = 100;
    }
    let mut w = World::new(cfg, 5, 4);
    for day in 1..=200 {
        w.run_until(day * 24_000);
        assert_eq!(w.ledger().implied_start(), w.starting_clay(), "day {day}");
    }
    assert!(w.cities.iter().any(|c| c.collapsed_at.is_some()));
}

#[test]
fn stress_world_threads_match() {
    let go = |threads| {
        let mut w = World::stress(Config::parse(BALANCE).unwrap(), 1, 5_000, threads);
        w.parallel_events = 0;
        w.run_until(40_000);
        assert_eq!(w.population(), 5_000);
        assert_eq!(w.ledger().implied_start(), w.starting_clay());
        w.fingerprint()
    };
    assert_eq!(go(1), go(4));
}

#[test]
fn camps_appear_while_the_world_runs() {
    let w = run(3, 1, 60);
    let first = w.cities.iter().filter(|c| c.founded_at == 0).count();
    assert_eq!(first, 3);
    let t = w.strays.totals;
    assert!(w.cities.iter().any(|c| c.founded_at > 40 * 24_000), "camps stopped arriving");
    let joined: u32 = w.cities.iter().map(|c| c.totals.joined).sum();
    assert!(t.camps > 0 && joined > 0 && t.fights > 0 && t.attacks > 0 && t.died > 0, "{t:?}, joined {joined}");
}

#[test]
fn living_camps_never_pass_the_limit() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.max_camps = 5;
    let mut w = World::new(cfg, 1, 1);
    for day in 1..=60 {
        w.run_until(day * 24_000);
        assert!(w.cities.iter().filter(|c| c.collapsed_at.is_none()).count() <= 5);
    }
}

#[test]
fn bad_config_is_refused() {
    assert!(Config::parse(&BALANCE.replace("window_ticks = 100", "window_ticks = 7")).is_err());
    assert!(Config::parse(&BALANCE.replace("haul_pieces", "haul_peices")).is_err());
}
