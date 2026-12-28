//! Tools made for giants, which it takes four to carry.
use clay_core::city::gear::{CREW, Gear};
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const DAY: u64 = 24_000;
const ALL: [Gear; 3] = [Gear::Shovel, Gear::Axe, Gear::Pickaxe];

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

fn world(change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.world.camp_soldiers = 12;
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    change(&mut cfg);
    let mut w = World::new(cfg, 5, 1);
    w.news = Some(Vec::new());
    w
}

struct Person {
    who: (u32, u32),
    job: u64,
    tool: u64,
    times: (u64, u64),
}

fn people(w: &mut World, city: u32) -> Vec<Person> {
    // Looking takes the news away.
    let news = w.news.replace(Vec::new());
    let v = serde_json::to_value(w.view(&Ask { cities: vec![city], spots: vec![], range: 0 })).unwrap();
    w.news = news;
    let n = |v: &Value, i: usize| v[i].as_u64().unwrap();
    v["cities"][0]["soldiers"].as_array().unwrap().iter()
        .map(|s| Person { who: (n(s, 0) as u32, n(s, 1) as u32), job: n(s, 2), tool: n(s, 7), times: (n(s, 5), n(s, 6)) }).collect()
}

/// Everyone who has hold of this one, after checking that the city knows.
fn crew(w: &mut World, city: u32, g: Gear) -> Vec<Person> {
    let first = 4 + g as u64 * CREW as u64;
    let all: Vec<_> = people(w, city).into_iter().filter(|p| (first..first + CREW as u64).contains(&p.tool)).collect();
    let known = w.cities[city as usize].gear().0[g as usize].map_or(0, |l| l.crew);
    assert_eq!(all.len() as i64, known, "{g:?} at {}", w.now);
    all
}

fn until_out(w: &mut World, g: Gear) -> Vec<Person> {
    for _ in 0..3000 {
        w.run_until(w.now + 100);
        let c = crew(w, 0, g);
        if c.len() == CREW {
            return c;
        }
    }
    panic!("nobody ever lifted the {g:?}");
}

#[test]
fn four_carry_a_shovel_until_it_breaks() {
    let mut w = world(|_| {});
    w.act(Act::Lend { city: 0, gear: Gear::Shovel, left: 20 });
    let c = until_out(&mut w, Gear::Shovel);
    // In step, each at a place of their own.
    assert!(c.iter().all(|p| p.times == c[0].times && p.job == 4));
    let mut places: Vec<_> = c.iter().map(|p| p.tool).collect();
    places.sort();
    assert_eq!(places, [4, 5, 6, 7]);
    let mut left = 20;
    for _ in 0..3000 {
        w.run_until(w.now + 100);
        crew(&mut w, 0, Gear::Shovel);
        assert!(balanced(&w));
        let Some(l) = w.cities[0].gear().0[0] else { break };
        assert!(l.left <= left && (left - l.left) % 8 == 0);
        left = l.left;
    }
    assert!(left == 4 && w.cities[0].gear().0[0].is_none(), "{left} left");
    assert!(w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::GearWorn { city: 0, gear: Gear::Shovel })));
}

#[test]
fn a_shovel_brings_clay_home_faster() {
    let dug = |lend: bool| -> i64 {
        (0..10).map(|seed| {
            let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
            cfg.strays.packs_per_day = 0;
            cfg.world.camp_soldiers = 12;
            let mut w = World::new(cfg, seed, 1);
            for city in 0..w.cities.len() as u32 {
                w.act(Act::Lend { city, gear: Gear::Shovel, left: if lend { 1561 } else { 0 } });
            }
            w.run_until(10 * DAY);
            assert!(balanced(&w));
            w.starting_clay() - w.ledger().ground - w.ledger().held
        }).sum()
    };
    let (with, without) = (dug(true), dug(false));
    println!("{with} pieces with a shovel and {without} without");
    assert!(with * 100 > without * 105, "{with} pieces with a shovel and {without} without");
}

#[test]
fn axes_and_pickaxes_feed_the_wall() {
    for (g, wood) in [(Gear::Axe, true), (Gear::Pickaxe, false)] {
        let mut w = world(|c| c.trade.reach = 0);
        w.act(Act::Give { city: 0, pieces: 60 * BLOCK });
        w.act(Act::Lend { city: 0, gear: g, left: 1000 });
        let got = |w: &World| {
            let v = w.cities[0].wall();
            v.wood + v.stone + v.pieces
        };
        let c = until_out(&mut w, g);
        assert!(c.iter().all(|p| p.job == 6));
        let (mut most, mut store) = (got(&w), 0);
        while w.now < c[0].times.1 + 200 {
            w.run_until(w.now + 100);
            most = most.max(got(&w));
            store = store.max(if wood { w.cities[0].wall().wood } else { w.cities[0].wall().stone });
        }
        assert!(store > 0 && most >= 4 * BLOCK && balanced(&w), "{g:?} brought {store}, {most} in all");
        assert!(w.cities[0].gear().0[g as usize].unwrap().left <= 996);
    }
}

#[test]
fn the_last_of_the_crew_drops_it() {
    let mut w = world(|_| {});
    w.act(Act::Lend { city: 0, gear: Gear::Shovel, left: 50 });
    let c = until_out(&mut w, Gear::Shovel);
    // Not while they are using it.
    w.act(Act::TakeBack { city: 0, gear: Gear::Shovel, player: "me".into() });
    assert!(w.cities[0].gear().0[0].is_some());
    for (i, p) in c.iter().enumerate() {
        assert!(!w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::GearDropped { .. })));
        let (soldier, generation) = p.who;
        w.act(if i % 2 == 0 { Act::Slay { city: 0, soldier, generation } } else { Act::Grab { city: 0, soldier, generation } });
        crew(&mut w, 0, Gear::Shovel);
        assert!(balanced(&w));
    }
    assert!(w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::GearDropped { city: 0, gear: Gear::Shovel, left: 50 })));
    assert!(w.cities[0].gear().0[0].is_none());

    w.act(Act::Lend { city: 0, gear: Gear::Axe, left: 7 });
    w.act(Act::TakeBack { city: 0, gear: Gear::Axe, player: "me".into() });
    assert!(w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::GearBack { gear: Gear::Axe, left: 7, player, .. } if player == "me")));
    assert!(w.cities[0].gear().0[1].is_none());
}

/// Wars, moves, walls and hunger, with one of everything in every city.
#[test]
fn nobody_loses_count_whatever_happens() {
    let run = |threads| {
        let mut w = World::new(Config::parse(include_str!("../../../config/balance.toml")).unwrap(), 78, threads);
        while w.now < 120 * DAY {
            for city in 0..w.cities.len() {
                for g in ALL {
                    if w.cities[city].gear().0[g as usize].is_none() {
                        w.act(Act::Lend { city: city as u32, gear: g, left: 250 });
                    }
                }
            }
            w.run_until(w.now + 2500);
            assert!(balanced(&w), "clay went missing at {}", w.now);
            for city in (0..w.cities.len() as u32).filter(|c| w.cities[*c as usize].collapsed_at.is_none()).collect::<Vec<_>>() {
                ALL.into_iter().for_each(|g| { crew(&mut w, city, g); });
            }
        }
        w
    };
    let (a, b) = (run(1), run(4));
    assert_eq!(a.fingerprint(), b.fingerprint());
    assert!(a.cities.iter().filter(|c| c.collapsed_at.is_some()).all(|c| c.gear().0 == [None; 3]));
}

#[test]
fn a_crew_survives_saving_and_old_saves_still_load() {
    let mut w = world(|_| {});
    ALL.into_iter().for_each(|gear| w.act(Act::Lend { city: 0, gear, left: 250 }));
    until_out(&mut w, Gear::Shovel);
    let cfg = w.map.cfg.clone();
    let mut b = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    let end = w.now + 5 * DAY;
    w.run_until(end);
    b.run_until(end);
    assert_eq!(w.fingerprint(), b.fingerprint());

    let mut v: Value = serde_json::from_slice(&world(|_| {}).save().unwrap()).unwrap();
    v["cities"].as_array_mut().unwrap().iter_mut().for_each(|c| { c.as_object_mut().unwrap().remove("gear"); });
    assert!(balanced(&World::load(cfg, v.to_string().as_bytes(), 1).unwrap()));
}
