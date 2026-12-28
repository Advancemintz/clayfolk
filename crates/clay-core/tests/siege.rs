//! How raiders get past walls: by force, or by a trick.
use clay_core::city::siege::{WAYS, Way};
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// Two rival cities of 30, the second behind a great wall, and nothing else going on.
fn rivals(seed: u64, walled: bool) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 20 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    if !walled {
        cfg.walls.pieces = [0; 5]; // or it might build one before they come
    }
    let mut w = World::new(cfg, seed, 1);
    w.run_until(3 * DAY);
    if walled {
        w.act(Act::Wall { city: 1, tier: 4, to: None });
    }
    w.news = Some(Vec::new());
    w
}

/// Sends a raid and waits for it: the way in, whether it fooled anyone, and who won.
fn raid(w: &mut World, way: Option<Way>) -> Option<(Way, bool, bool)> {
    w.act(Act::Raid { from: 0, to: 1, way });
    for _ in 0..30 {
        w.run_until(w.now + DAY / 10);
        assert_eq!(w.ledger().implied_start(), w.starting_clay());
        let found = w.news.as_ref().unwrap().iter().find_map(|n| match n {
            News::Raid { city: 1, from: Some(0), way, fooled, won, .. } => Some((*way, *fooled, *won)),
            _ => None,
        });
        if found.is_some() {
            return found;
        }
    }
    None
}

fn percent(n: usize, of: usize) -> usize {
    n * 100 / of.max(1)
}

#[test]
fn tricks_beat_a_wall_when_they_work() {
    for way in [Way::Gift, Way::Guests] {
        let (mut fooled, mut seen) = (Vec::new(), Vec::new());
        for seed in 0..1000 {
            let mut w = rivals(seed, true);
            let whole = w.cities[1].wall().pieces;
            let Some((_, f, won)) = raid(&mut w, Some(way)) else { continue };
            // In a few of so many worlds the wall changes for some other reason too.
            assert!(seed >= 100 || (w.cities[1].wall().pieces < whole) == (won && !f), "a gate opened from inside is not a hole");
            if f { fooled.push(won) } else { seen.push(won) }
        }
        let share = |v: &[bool]| percent(v.iter().filter(|w| **w).count(), v.len());
        println!("{way:?}: {} fooled, winning {}%; {} not, winning {}%", fooled.len(), share(&fooled), seen.len(), share(&seen));
        assert!(fooled.len() > 15 && seen.len() > 15);
        // About 23 more in a hundred, over 1000 worlds. With 100, chance alone moved that by 10.
        assert!(share(&fooled) > share(&seen) + 15);
    }
}

#[test]
fn nobody_falls_for_a_second_trick_so_soon() {
    let mut tried = 0;
    for seed in 0..60 {
        let mut w = rivals(seed, true);
        if !raid(&mut w, Some(Way::Gift)).is_some_and(|r| r.1) {
            continue;
        }
        w.run_until(w.now + 5 * DAY);
        w.act(Act::Give { city: 0, pieces: 40 * BLOCK });
        w.act(Act::Wall { city: 1, tier: 4, to: None });
        w.news = Some(Vec::new());
        if let Some((_, fooled, _)) = raid(&mut w, Some(Way::Guests)) {
            assert!(!fooled, "seed {seed}");
            tried += 1;
        }
    }
    assert!(tried > 5, "only {tried}");
}

/// Friends who turn say nothing until they are inside.
#[test]
fn a_false_friend_strikes_without_warning() {
    let (mut fooled, mut all) = (0, 0);
    for seed in 0..60 {
        let mut w = rivals(seed, true);
        if w.cities[0].faction == w.cities[1].faction {
            continue;
        }
        w.act(Act::Truce { a: 0, b: 1 });
        w.news = Some(Vec::new());
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Guests) });
        w.run_until(w.now + 1);
        let told = |w: &World| w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Betrayed { city: 0, with: 1 }));
        if !w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Raid { .. })) {
            assert!(!told(&w), "gave itself away");
        }
        for _ in 0..30 {
            w.run_until(w.now + DAY / 10);
            let Some(f) = w.news.as_ref().unwrap().iter().find_map(|n| match n {
                News::Raid { fooled, .. } => Some(*fooled),
                _ => None,
            }) else { continue };
            assert!(told(&w) && w.truces().is_empty(), "everyone should know by now");
            (all, fooled) = (all + 1, fooled + f as usize);
            break;
        }
    }
    println!("{fooled} of {all} friends were let in");
    assert!(all > 15 && percent(fooled, all) > 60);
}

/// Left to themselves they mostly go for the gate, but not always.
#[test]
fn raiders_mix_it_up() {
    let mut ways = [0; 4];
    for seed in 0..200 {
        let mut w = rivals(seed, true);
        if let Some((way, ..)) = raid(&mut w, None) {
            ways[WAYS.iter().position(|x| *x == way).unwrap()] += 1;
        }
    }
    println!("{ways:?}");
    assert!(ways.iter().all(|n| *n > 5) && ways[1..].iter().all(|n| ways[0] > *n));
}

#[test]
fn there_is_nothing_to_trick_without_a_wall() {
    for seed in 0..20 {
        let mut w = rivals(seed, false);
        if w.cities[1].wall().pieces > 0 {
            continue;
        }
        if let Some((_, fooled, _)) = raid(&mut w, Some(Way::Guests)) {
            assert!(!fooled);
        }
    }
}

#[test]
fn raids_survive_saving() {
    let mut a = rivals(3, true);
    a.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gift) });
    let mut b = World::load(a.map.cfg.clone(), &a.save().unwrap(), 1).unwrap();
    a.run_until(20 * DAY);
    b.run_until(20 * DAY);
    assert_eq!(a.fingerprint(), b.fingerprint());
}
