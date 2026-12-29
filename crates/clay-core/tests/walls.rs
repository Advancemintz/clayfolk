//! City walls: how they grow, what they are made of, and what they are good for.
use clay_core::city::siege::Way;
use clay_core::city::golems::GOLEM;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn world(seed: u64) -> World {
    let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, 1);
    w.news = Some(Vec::new());
    w
}
fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}
/// Two cities of 30 with a good store of clay, and nothing else going on.
fn rivals(seed: u64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 20 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.tools.per_100_people = [0; 3];
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    let mut w = World::new(cfg, seed, 1);
    w.run_until(3 * DAY);
    w.news = Some(Vec::new());
    w
}

#[test]
fn walls_grow_with_the_city_and_reach_for_friends() {
    // Not every world has one that is finished before a war gets in the way.
    let whole = (500..506).map(grown).filter(|w| *w).count();
    assert!(whole > 0, "no long wall finished");
}

/// Whether a long wall was finished within 300 days.
fn grown(seed: u64) -> bool {
    let mut w = world(seed);
    w.map.cfg.trade.reach = 0; // clay only
    w.map.cfg.tools.per_100_people = [0; 3]; // and all of it for homes and walls
    w.map.cfg.posts.least_pieces = i64::MAX;
    w.map.cfg.avatar.work_ticks = 0; // they would bring stone and wood
    let (mut news, mut whole) = (Vec::new(), false);
    for day in 1..=300 {
        w.run_until(day * DAY);
        news.append(w.news.as_mut().unwrap());
        assert!(balanced(&w), "day {day}");
        for c in w.cities.iter() {
            let v = c.wall();
            assert!(v.tier <= c.peak_stage && v.pieces <= v.ring(&w.map.cfg.walls), "{v:?}");
            assert!(v.stone == 0 && v.wood == 0 && v.clay >= 0);
            assert!(c.collapsed_at.is_none() || v.tier == 0, "a dead city keeps no wall");
            // Either end may fall in a war later on.
            whole |= v.links.iter().any(|l| l.pieces >= l.total);
        }
    }
    for t in 1..5 {
        assert!(news.iter().any(|n| matches!(n, News::Wall { tier, .. } if *tier == t)), "no wall of kind {t}");
    }
    // One that leads to where a city used to be is given up later.
    let long: Vec<_> = w.cities.iter().flat_map(|c| c.wall().links.iter().filter(|l| w.cities[l.to as usize].pos == l.end).map(move |l| (c.id, l.to))).collect();
    assert!(!long.is_empty(), "no long walls");
    for (a, b) in &long {
        // Cities of one ruler build to each other too, whatever their faction.
        let (x, y) = (&w.cities[*a as usize], &w.cities[*b as usize]);
        assert!(x.faction == y.faction || x.totals.bowed + y.totals.bowed > 0);
        assert!(a != b && !long.contains(&(*b, *a)), "built twice");
    }
    whole
}

/// Whatever the state of the old wall, and even with little clay to spare.
#[test]
fn every_city_starts_on_a_great_wall() {
    let mut cities = 0;
    for seed in 500..506 {
        let mut w = world(seed);
        let mut days = Vec::new();
        for day in 1..=200 {
            w.run_until(day * DAY);
            days.resize(w.cities.len(), 0);
            for c in &w.cities {
                // In a row, since a city can shrink and grow back.
                let n = &mut days[c.id as usize];
                *n = if c.stage == 4 { *n + 1 } else { 0 };
                if *n < 6 {
                    continue;
                }
                assert!(c.wall().tier == 4 && c.wall().pieces > 0, "seed {seed}, city {} after {n} days: {:?}", c.id, c.wall());
                cities += (*n == 6) as u32;
            }
        }
    }
    assert!(cities > 20, "only {cities} cities");
}

#[test]
fn donated_stone_and_wood_go_into_the_wall() {
    let built = |stone, wood, days| {
        let mut w = rivals(4);
        w.act(Act::Donate { city: 0, stone, wood });
        w.act(Act::Donate { city: 0, stone: -500, wood: -500 });
        w.act(Act::Donate { city: 999, stone, wood });
        w.run_until(w.now + days * DAY);
        assert!(balanced(&w), "donations are not clay");
        let v = w.cities[0].wall();
        (v.pieces, v.clay, v.stone + v.wood)
    };
    // Sooner,
    let (plain, gifts) = (built(0, 0, 5), built(1000, 1000, 5));
    assert!(gifts.0 > plain.0, "{gifts:?} against {plain:?}");
    // and for less clay: 4 pieces of wall to each piece of it.
    let (plain, gifts) = (built(0, 0, 30), built(1000, 1000, 30));
    assert_eq!((gifts.0, gifts.2), (plain.0, 0));
    assert_eq!(gifts.1, plain.1 - 2000 / 4);
}

/// How often city 0 beats city 1, which may have a wall.
fn raids(wall: Option<usize>, golem: bool) -> (i32, i32) {
    let (mut won, mut all) = (0, 0);
    for seed in 0..60 {
        let mut w = rivals(seed);
        if let Some(tier) = wall {
            w.act(Act::Wall { city: 1, tier, to: None });
        }
        if golem {
            w.act(Act::Mould { city: 0, kind: GOLEM });
        }
        w.news = Some(Vec::new());
        let whole = w.cities[1].wall().clone();
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
        for _ in 0..30 {
            w.run_until(w.now + DAY / 10);
            assert!(balanced(&w));
            let Some(r) = w.news.replace(Vec::new()).unwrap().iter().find_map(|n| match n {
                News::Raid { won, from: Some(0), .. } => Some(*won),
                _ => None,
            }) else { continue };
            all += 1;
            won += r as i32;
            let now = w.cities[1].wall();
            if wall.is_some() {
                assert_eq!(now.pieces < whole.pieces, r, "a hole only when they lose");
                assert_eq!(now.clay < whole.clay, r, "its clay is rubble now");
            }
            break;
        }
    }
    (won, all)
}

#[test]
fn walls_hold_back_soldiers_but_not_golems() {
    let (open, walled) = (raids(None, false), raids(Some(4), false));
    let (open_golem, walled_golem) = (raids(None, true), raids(Some(4), true));
    println!("open {open:?}, walled {walled:?}, with a golem {open_golem:?} and {walled_golem:?}");
    let share = |r: (i32, i32)| r.0 * 100 / r.1.max(1);
    assert!(open.1 > 20 && walled.1 > 20);
    assert!(share(walled) + 20 < share(open));
    assert!(share(walled_golem) > share(walled) + 20);
}

#[test]
fn a_hole_is_mended() {
    for seed in 0..60 {
        let mut w = rivals(seed);
        w.act(Act::Wall { city: 1, tier: 1, to: None });
        w.act(Act::Mould { city: 0, kind: GOLEM });
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
        let full = w.cities[1].wall().pieces;
        w.run_until(w.now + 3 * DAY);
        let low = w.cities[1].wall().pieces;
        if low == full || w.cities[1].wall().tier != 1 {
            continue;
        }
        w.act(Act::Donate { city: 1, stone: 0, wood: 600 });
        w.run_until(w.now + 5 * DAY);
        assert!(w.cities[1].wall().pieces > low);
        return;
    }
    panic!("nobody ever broke through");
}

#[test]
fn walls_survive_saving_and_old_saves_still_load() {
    let cfg = || Config::parse(BALANCE).unwrap();
    let mut a = rivals(2);
    a.act(Act::Donate { city: 0, stone: 5000, wood: 5000 });
    a.act(Act::Wall { city: 1, tier: 4, to: Some(0) });
    a.run_until(a.now + DAY / 3); // builders are on their way
    let saved = a.save().unwrap();
    let mut b = World::load(a.map.cfg.clone(), &saved, 1).unwrap();
    a.run_until(20 * DAY);
    b.run_until(20 * DAY);
    assert_eq!(a.fingerprint(), b.fingerprint());

    let mut w = world(9);
    w.run_until(2 * DAY);
    let mut old: serde_json::Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in old["cities"].as_array_mut().unwrap() {
        assert!(c.as_object_mut().unwrap().remove("wall").is_some());
    }
    let mut w = World::load(cfg(), old.to_string().as_bytes(), 1).unwrap();
    w.run_until(60 * DAY);
    assert!(balanced(&w));
    assert!(w.cities.iter().any(|c| c.wall().tier > 0));
}

#[test]
fn long_walls_are_shown_to_whoever_is_near_them() {
    let mut w = rivals(1);
    let (a, b) = (w.cities[0].pos, w.cities[1].pos);
    w.act(Act::Wall { city: 0, tier: 4, to: Some(1) });
    w.act(Act::Wall { city: 0, tier: 4, to: Some(1) }); // no second one
    assert!(balanced(&w));
    let mut near = |spot| {
        let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots: vec![spot], range: 100 })).unwrap();
        v["long_walls"].as_array().unwrap().clone()
    };
    let half = near(((a.0 + b.0) / 2, (a.1 + b.1) / 2));
    assert_eq!(half.len(), 1);
    assert_eq!(half[0][7], half[0][8], "it is finished");
    let (dx, dz) = (b.0 - a.0, b.1 - a.1);
    let len = ((dx * dx + dz * dz) as f64).sqrt();
    let aside = ((a.0 + b.0) / 2 + (-dz as f64 / len * 150.0) as i64, (a.1 + b.1) / 2 + (dx as f64 / len * 150.0) as i64);
    assert!(near(aside).is_empty());
}

#[test]
fn walls_can_be_left_out() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.walls.pieces = [0; 5];
    let mut w = World::new(cfg.clone(), 500, 1);
    w.run_until(100 * DAY);
    assert!(w.cities.iter().all(|c| c.wall().tier == 0 && c.wall().clay == 0));
    cfg.walls.pieces = [5, 0, 0, 0, 0];
    assert!(cfg.check().is_err());
}

/// Raiders who win wreck homes too, and the city pays clay to put them back.
#[test]
fn wrecked_homes_are_rebuilt() {
    let mut w = rivals(1);
    w.run_until(3 * DAY);
    let homes = |w: &World, c: usize| w.cities[c].homes();
    let mut lost = None;
    for _ in 0..40 {
        w.act(Act::Give { city: 0, pieces: 40 * BLOCK });
        w.act(Act::Give { city: 1, pieces: 40 * BLOCK });
        let mut before = homes(&w, 1);
        w.news = Some(Vec::new());
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
        // They build on while the others are on their way.
        while !w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Raid { .. })) && !w.cities[0].at_home() {
            before = homes(&w, 1);
            w.run_until(w.now + 100);
        }
        assert!(balanced(&w));
        let razed = w.news.as_ref().unwrap().iter().find_map(|n| match n {
            News::Raid { city: 1, won: true, razed, .. } if *razed > 0 => Some(*razed),
            _ => None,
        });
        if razed.is_some() {
            lost = razed.map(|r| (r, before));
            break;
        }
        w.run_until(w.now + 4 * DAY);
    }
    let (razed, before) = lost.expect("no raid was ever won");
    assert!(razed <= before / 4, "{razed} of {before}");
    w.act(Act::Give { city: 1, pieces: 100 * BLOCK });
    w.run_until(w.now + 2 * DAY);
    assert!(homes(&w, 1) >= before, "{} of {before} after two days", homes(&w, 1));
    // What players break is gone from the world, and is rebuilt the same way.
    let whole = homes(&w, 1);
    w.act(Act::Damage { city: 1, pieces: 100 });
    assert!(homes(&w, 1) == whole - 100 && balanced(&w));
    w.act(Act::Give { city: 1, pieces: 40 * BLOCK });
    w.run_until(w.now + 2 * DAY);
    assert!(homes(&w, 1) >= whole && balanced(&w));
    w.act(Act::Damage { city: 1, pieces: 1 << 40 });
    assert!(homes(&w, 1) == 0 && balanced(&w));
}

/// Whoever knocks a hole in a wall costs its city stone, wood or clay.
#[test]
fn holes_are_paid_for() {
    let holed = |give: i64, stone: i64, days: u64| {
        let mut w = rivals(4);
        w.act(Act::Wall { city: 0, tier: 3, to: None });
        let (whole, clay) = (w.cities[0].wall().pieces, w.cities[0].wall().clay);
        w.act(Act::Hole { city: 0, pieces: -5 });
        assert_eq!(w.cities[0].wall().broken, 0);
        w.act(Act::Hole { city: 0, pieces: 80 });
        w.act(Act::Hole { city: 999, pieces: 80 });
        let v = w.cities[0].wall();
        assert_eq!((v.pieces, v.broken), (whole, 80));
        assert!(v.clay < clay && balanced(&w), "the clay in them is gone");
        w.act(Act::Give { city: 0, pieces: give });
        w.act(Act::Donate { city: 0, stone, wood: 0 });
        w.run_until(w.now + days * DAY);
        assert!(balanced(&w));
        let v = w.cities[0].wall();
        (v.broken, v.stone, v.clay)
    };
    // Gifts first, and no more of them than it takes.
    let (broken, stone, less) = holed(0, 80, 4);
    assert_eq!((broken, stone), (0, 0));
    // Without any it takes clay.
    let (broken, _, clay) = holed(400 * BLOCK, 0, 4);
    assert_eq!(broken, 0);
    assert!(clay >= less + 80 / 4, "{clay} against {less}");
    // There is no more to break than there is.
    let mut w = rivals(4);
    w.act(Act::Wall { city: 0, tier: 3, to: None });
    w.act(Act::Hole { city: 0, pieces: 1 << 40 });
    w.act(Act::Hole { city: 0, pieces: 1 << 40 });
    let v = w.cities[0].wall();
    assert!(v.broken == v.pieces && v.clay == 0 && balanced(&w), "{v:?}");
    let saved = w.save().unwrap();
    let mut b = World::load(w.map.cfg.clone(), &saved, 1).unwrap();
    w.run_until(w.now + 6 * DAY);
    b.run_until(b.now + 6 * DAY);
    assert_eq!(w.fingerprint(), b.fingerprint());
}

/// A wall full of holes holds nobody back.
#[test]
fn holes_make_a_wall_weaker() {
    let wins = |hole: i64| {
        (0..100)
            .filter(|seed| {
                let mut w = rivals(*seed);
                w.act(Act::Wall { city: 1, tier: 4, to: None });
                w.act(Act::Hole { city: 1, pieces: hole });
                w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
                w.run_until(w.now + 3 * DAY);
                w.news.unwrap().iter().any(|n| matches!(n, News::Raid { city: 1, won: true, .. }))
            })
            .count()
    };
    let (whole, holed) = (wins(0), wins(1 << 40));
    println!("raiders won {whole} against a whole wall, {holed} against rubble");
    assert!(holed > whole + 15, "{holed} against {whole}");
}

/// Holes in a long wall are paid for like others, after those around the city.
#[test]
fn holes_in_long_walls_are_paid_for() {
    let mut w = rivals(1);
    w.act(Act::Wall { city: 0, tier: 4, to: Some(1) });
    let clay = w.cities[0].wall().clay;
    let before = w.fingerprint();
    w.act(Act::LongHole { city: 0, to: 1, pieces: -5 });
    w.act(Act::LongHole { city: 0, to: 2, pieces: 50 });
    w.act(Act::LongHole { city: 1, to: 0, pieces: 50 });
    w.act(Act::LongHole { city: 999, to: 1, pieces: 50 });
    assert_eq!(w.fingerprint(), before, "a hole in a wall that is not there");

    w.act(Act::LongHole { city: 0, to: 1, pieces: 90 });
    w.act(Act::Hole { city: 0, pieces: 30 });
    let holes = |w: &World| (w.cities[0].wall().broken, w.cities[0].wall().links[0].broken);
    assert_eq!(holes(&w), (30, 90));
    assert!(w.cities[0].wall().clay < clay && balanced(&w), "no clay was lost");
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots: vec![w.cities[0].pos], range: 100 })).unwrap();
    assert_eq!(v["long_walls"][0][9].as_i64(), Some(90));

    // With stone for less than all of it, the ring comes first.
    let saved = w.save().unwrap();
    let mut b = World::load(w.map.cfg.clone(), &saved, 1).unwrap();
    assert_eq!(b.fingerprint(), w.fingerprint());
    b.act(Act::Donate { city: 0, stone: 120, wood: 0 });
    let (mut ring, mut all) = (false, false);
    for _ in 0..48 {
        b.run_until(b.now + DAY / 8);
        let (r, l) = holes(&b);
        assert!(r == 0 || l == 90, "the long wall came first");
        ring |= r == 0;
        all |= (r, l) == (0, 0);
        assert!(balanced(&b));
    }
    assert!(ring && all, "never mended: {:?}", holes(&b));

    // More than there is.
    w.act(Act::LongHole { city: 0, to: 1, pieces: 1 << 40 });
    let l = &w.cities[0].wall().links[0];
    assert!(l.broken == l.pieces && balanced(&w));
}
