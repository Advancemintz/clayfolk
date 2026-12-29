//! An avatar that goes out alone.
use clay_core::city::golems::AVATAR;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// Two rivals who would leave each other alone. The second has this many people, more or less.
fn rivals(seed: u64, people: i64, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 10;
    cfg.world.starter_pieces = 60 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    edit(&mut cfg);
    // One where the second has a pit, as without any there is nothing to go for.
    let mut w = (seed * 100..).map(|s| World::new(cfg.clone(), s, 1)).filter(|w| w.cities[0].faction != w.cities[1].faction)
        .map(|mut w| {
            w.run_until(3 * DAY);
            w
        })
        .find_map(|mut w| pits(&mut w).then_some(w)).unwrap();
    for city in [0, 1] {
        w.act(Act::Give { city, pieces: 100 * BLOCK });
    }
    while w.cities[1].population() < people {
        w.act(Act::Join { city: 1, count: 10 });
    }
    w.news = Some(Vec::new());
    w
}

fn pits(w: &mut World) -> bool {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![1], spots: vec![], range: 0 })).unwrap();
    w.cities.iter().all(|c| c.collapsed_at.is_none()) && !v["cities"][0]["holdings"].as_array().unwrap().is_empty()
}

fn news(w: &World, f: impl Fn(&News) -> bool) -> bool {
    w.news.as_ref().unwrap().iter().any(f)
}

/// Until it is over. The clay has to add up all the way.
fn play(w: &mut World) {
    for _ in 0..8 * 24 {
        w.run_until(w.now + DAY / 24);
        assert_eq!(w.ledger().implied_start(), w.starting_clay());
        if w.cities[0].lone().is_none() {
            return;
        }
    }
    panic!("still out");
}

#[test]
fn it_ends_a_small_place_by_itself() {
    let mut won = 0;
    for seed in 0..10 {
        let mut w = rivals(seed, 12, |_| {});
        let people = w.cities[0].population();
        w.act(Act::Lone { from: 0, to: 1 });
        assert!(w.cities[0].lone() == Some(1) && w.cities[0].avatar().is_none());
        assert!(news(&w, |n| matches!(n, News::Lone { city: 0, to: 1 })));
        play(&mut w);
        // Nobody went along, so nobody is missing.
        assert!(w.cities[0].population() >= people && w.cities[0].totals.raids_sent == 0);
        if w.cities[1].collapsed_at.is_some() {
            won += 1;
            assert!(w.cities[0].avatar().is_some() && w.cities[0].totals.lone_won == 1);
            assert!(news(&w, |n| matches!(n, News::Destroyed { city: 1, from: 0 })));
        }
    }
    assert!(won >= 9, "won {won} of 10");
}

#[test]
fn a_strong_city_beats_it_and_may_keep_what_is_left() {
    let (mut won, mut fell) = (0, 0);
    for seed in 0..16 {
        let mut w = rivals(seed, 150, |_| {});
        w.act(Act::Mould { city: 1, kind: 1 });
        w.act(Act::Lone { from: 0, to: 1 });
        play(&mut w);
        won += w.cities[1].collapsed_at.is_some() as u32;
        if w.cities[0].avatar().is_none() {
            fell += 1;
            assert!(news(&w, |n| matches!(n, News::AvatarFell { city: 0 })));
            let v = serde_json::to_value(w.view(&Ask { cities: vec![1], spots: vec![], range: 0 })).unwrap();
            assert_eq!(v["cities"][0]["gems"][0].as_i64(), Some(w.map.cfg.golems.gems / 2));
        }
    }
    assert!(won <= 1 && (3..=13).contains(&fell), "it won {won} and fell {fell} times of 16");
}

/// An army that leaves while the avatar is out counts its own people only.
#[test]
fn an_army_can_leave_meanwhile() {
    let mut w = rivals(4, 12, |_| {});
    w.act(Act::Join { city: 0, count: 40 });
    w.run_until(w.now + DAY / 2);
    w.act(Act::Lone { from: 0, to: 1 });
    w.act(Act::Raid { from: 0, to: 1, way: None, goal: None });
    assert!(w.cities[0].totals.raids_sent == 1);
    play(&mut w);
    w.run_until(w.now + 5 * DAY);
    assert_eq!(w.ledger().implied_start(), w.starting_clay());
    assert!(w.cities[0].golems().iter().filter(|g| g.kind == AVATAR).count() <= 1);
}

#[test]
fn the_warlike_go_by_themselves_and_then_rest() {
    let left = |raid_percent: i64| {
        let mut w = rivals(2, 12, |c| {
            c.lone.day_percent = 40;
            c.lone.reach = 20_000;
            c.war.quarrel_percent = 0;
            c.factions.iter_mut().for_each(|f| f.raid_percent = raid_percent);
        });
        w.act(Act::Give { city: 1, pieces: 100 * BLOCK });
        w.act(Act::Mould { city: 0, kind: AVATAR });
        w.run_until(w.now + 10 * DAY);
        assert!(w.cities[0].totals.lone_raids <= 1, "no rest");
        w.cities[0].totals.lone_raids
    };
    assert_eq!((left(100), left(0)), (1, 0));
}
