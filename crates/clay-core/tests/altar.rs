//! Avatars, ears, champions and tablets, made at the altars of wonders.
use clay_core::city::golems::AVATAR;
use clay_core::city::siege::Way;
use clay_core::city::wonder::Marvel;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const DAY: u64 = 24_000;
const BALANCE: &str = include_str!("../../../config/balance.toml");
const THINGS: [Marvel; 3] = [Marvel::Bell, Marvel::Colosseum, Marvel::Library];

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// A great city that nobody bothers.
fn city(seed: u64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    let mut w = World::new(cfg, seed, 1);
    w.news = Some(Vec::new());
    w.act(Act::Expand { city: 0, districts: 3 });
    w
}

fn raise(w: &mut World, kind: Marvel) {
    w.act(Act::Wonder { city: 0, whole: true, kind: Some(kind) });
}

/// Runs for some days with clay to spare.
fn days(w: &mut World, n: u64) {
    for _ in 0..n {
        w.act(Act::Give { city: 0, pieces: 20 * BLOCK });
        w.run_until(w.now + DAY);
        assert!(balanced(w), "clay went missing at {}", w.now);
    }
}

#[test]
fn each_wonder_has_its_own_thing_made_at_its_altar() {
    for (i, kind) in THINGS.into_iter().enumerate() {
        let mut w = city(5 + i as u64);
        raise(&mut w, kind);
        days(&mut w, 60);
        let c = &w.cities[0];
        assert!(c.has_thing(kind), "{kind:?} made nothing");
        let made: Vec<Marvel> = w.news.as_ref().unwrap().iter()
            .filter_map(|n| if let News::Crafted { city: 0, thing } = n { Some(*thing) } else { None }).collect();
        // Its next wonder may be done by now too, but nothing is made twice.
        assert_eq!(made.iter().filter(|k| **k == kind).count(), 1, "{made:?}");
        assert!(made.iter().all(|k| c.wonders().iter().any(|w| w.kind == *k && w.finished.is_some())), "{made:?}");
    }
}

#[test]
fn nothing_is_made_without_a_finished_wonder() {
    let mut w = city(5);
    w.map.cfg.wonders.blocks = 100_000;
    w.act(Act::Gems { city: 0, count: 64 });
    days(&mut w, 40);
    let c = &w.cities[0];
    assert!(THINGS.into_iter().all(|k| !c.has_thing(k)) && c.avatar().is_none() && c.moulding().is_none_or(|m| m.kind != AVATAR));
    // The altar is all that it takes.
    w.map.cfg.wonders.blocks = 160;
    raise(&mut w, Marvel::Library);
    days(&mut w, 30);
    assert!(w.cities[0].avatar().is_some());
}

/// Knocked down before it is done: the clay is not lost.
#[test]
fn a_broken_wonder_makes_nothing() {
    let mut w = city(6);
    raise(&mut w, Marvel::Bell);
    while w.cities[0].altar().making.is_none() {
        days(&mut w, 1);
        assert!(w.now < 60 * DAY, "never began");
    }
    w.map.cfg.wonders.days = 100_000; // no mending
    w.act(Act::Chip { city: 0, pieces: 150 * BLOCK, kind: Some(Marvel::Bell) });
    days(&mut w, 10);
    let c = &w.cities[0];
    assert!(c.altar().making.is_none() && !c.has_thing(Marvel::Bell));
}

/// Raids on a city that has them fail more often, and what the winners find goes home with them.
#[test]
fn an_ear_and_a_champion_help_at_home_until_they_are_looted() {
    let run = |things: bool, foes: u32| {
        let (mut held, mut lost) = (0, 0);
        for seed in 100..180 {
            let mut cfg = Config::parse(BALANCE).unwrap();
            (cfg.world.starting_camps, cfg.world.camp_soldiers, cfg.strays.packs_per_day) = (2, 30, 0);
            let mut w = World::new(cfg, seed, 1);
            w.news = Some(Vec::new());
            (w.cities[0].faction, w.cities[1].faction) = (0, 2);
            w.run_until(2 * DAY);
            w.act(Act::Expand { city: 0, districts: 3 });
            w.act(Act::Expand { city: 1, districts: foes });
            w.act(Act::Wall { city: 0, tier: 1, to: None });
            if things {
                w.act(Act::Craft { city: 0, kind: Marvel::Bell });
                w.act(Act::Craft { city: 0, kind: Marvel::Colosseum });
            }
            if w.cities[0].has_thing(Marvel::Bell) != things {
                continue; // just then on the move
            }
            let mut won = None;
            while won.is_none() && w.now < 30 * DAY {
                w.act(Act::Raid { from: 1, to: 0, way: Some(Way::Gate), goal: None });
                w.run_until(w.now + 1000);
                won = w.news.as_ref().unwrap().iter().find_map(|n| match n {
                    News::Raid { city: 0, won, .. } => Some(*won),
                    _ => None,
                });
            }
            assert!(balanced(&w));
            match won {
                Some(false) => held += 1,
                Some(true) => {
                    lost += 1;
                    assert!(!w.cities[0].has_thing(Marvel::Bell));
                    w.run_until(w.now + 5 * DAY);
                    let told = w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Looted { city: 0, by: 1, things } if things.len() == 2));
                    assert!(told == things && w.cities[1].has_thing(Marvel::Bell) == things && balanced(&w));
                }
                None => {}
            }
        }
        (held, lost)
    };
    let (with, without, many) = (run(true, 3), run(false, 3), run(true, 8));
    println!("held and lost: {with:?} with them, {without:?} without, {many:?} with them against many");
    assert!(with.0 > without.0 + 4 && many.1 > 4);
}

#[test]
fn a_second_one_is_only_clay() {
    let mut w = city(6);
    raise(&mut w, Marvel::Bell);
    while w.cities[0].altar().making.is_none() {
        days(&mut w, 1);
    }
    w.act(Act::Craft { city: 0, kind: Marvel::Bell });
    while w.cities[0].altar().making.is_some_and(|m| m.kind == Marvel::Bell) {
        days(&mut w, 1); // which looks at the ledger
    }
    assert!(w.cities[0].has_thing(Marvel::Bell));
}

/// Whole worlds, with many altars: made, looted, carried along and lost.
#[test]
fn altars_are_the_same_on_any_number_of_threads() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    (cfg.wonders.blocks, cfg.altars.find_days, cfg.wonders.find_days, cfg.districts.great) = (20, 1, 1, 1);
    let run = |seed, threads| {
        let mut w = World::new(cfg.clone(), seed, threads);
        w.news = Some(Vec::new());
        while w.now < 300 * DAY {
            w.run_until(w.now + DAY / 2);
            assert!(balanced(&w), "clay went missing at {}", w.now);
            // Every now and then somebody has something worth taking.
            let (n, k) = (w.cities.len() as u64, w.now / DAY);
            w.act(Act::Craft { city: (k * 7 % n) as u32, kind: Marvel::ALL[k as usize % 4] });
        }
        w
    };
    let (mut made, mut looted) = (0, 0);
    for seed in 78..82 {
        let (a, b) = (run(seed, 1), run(seed, 4));
        assert_eq!(a.fingerprint(), b.fingerprint());
        made += a.cities.iter().map(|c| c.totals.things).sum::<u32>();
        looted += a.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::Looted { .. })).count();
        assert!(a.cities.iter().all(|c| c.collapsed_at.is_none() || THINGS.into_iter().all(|k| !c.has_thing(k))));
    }
    println!("{made} made and {looted} times looted");
    assert!(made > 0 && looted > 5);
}

#[test]
fn altars_survive_saving_and_old_saves_still_load() {
    let mut w = city(6);
    raise(&mut w, Marvel::Bell);
    w.act(Act::Craft { city: 0, kind: Marvel::Library });
    while w.cities[0].altar().making.is_none() {
        days(&mut w, 1);
        assert!(w.now < 60 * DAY, "never began");
    }
    let cfg = w.map.cfg.clone();
    let mut b = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    let until = w.now + 10 * DAY;
    w.run_until(until);
    b.run_until(until);
    assert_eq!(w.fingerprint(), b.fingerprint());
    assert!(b.cities[0].has_thing(Marvel::Bell) && b.cities[0].has_thing(Marvel::Library));
    // Before there were altars.
    let w = city(6);
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("altar").unwrap();
        c["totals"].as_object_mut().unwrap().remove("things").unwrap();
    }
    let mut old = World::load(cfg, v.to_string().as_bytes(), 1).unwrap();
    old.run_until(12 * DAY);
    assert!(balanced(&old));
}

#[test]
fn an_altar_goes_on_without_avatars() {
    let mut w = city(5);
    raise(&mut w, Marvel::Bell);
    w.act(Act::Shape { city: 0 });
    assert_eq!(w.cities[0].moulding().map(|m| m.kind), Some(AVATAR));
    w.act(serde_json::from_str(r#"{"act":"settings","avatars":false}"#).unwrap());
    days(&mut w, 60);
    let c = &w.cities[0];
    assert!(c.moulding().is_none_or(|m| m.kind != AVATAR) && c.avatar().is_none() && c.totals.avatars == 0, "they shaped one all the same");
    assert!(c.has_thing(Marvel::Bell), "nothing was made there");
    // And when they may again, they do. The diamonds were not lost.
    w.act(serde_json::from_str(r#"{"act":"settings"}"#).unwrap());
    days(&mut w, 30);
    assert_eq!(w.cities[0].totals.avatars, 1);
}
