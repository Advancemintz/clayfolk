//! A great city's own giant, the size of a player.
use clay_core::city::golems::AVATAR;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::opinion::Deed;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// One well fed city, with nobody to bother it.
fn city(districts: u32) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 1;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    let mut w = World::new(cfg, 5, 1);
    w.news = Some(Vec::new());
    w.act(Act::Expand { city: 0, districts });
    w
}

/// They are made at the altar of a finished wonder.
fn altar(w: &mut World) {
    w.act(Act::Wonder { city: 0, whole: true, kind: None });
}

fn told(w: &World, what: fn(&News) -> bool) -> usize {
    w.news.as_ref().unwrap().iter().filter(|n| what(n)).count()
}

#[test]
fn a_great_city_makes_one_in_time() {
    let mut w = city(3);
    altar(&mut w);
    w.act(Act::Give { city: 0, pieces: 400 * BLOCK });
    let mut began = None;
    while w.cities[0].avatar().is_none() {
        w.run_until(w.now + DAY);
        w.act(Act::Give { city: 0, pieces: 30 * BLOCK });
        if began.is_none() && told(&w, |n| matches!(n, News::Shaping { like: None, .. })) > 0 {
            began = Some(w.now);
        }
        assert!(balanced(&w));
        assert!(w.now < 90 * DAY, "still no avatar");
    }
    let took = w.now - began.unwrap();
    assert!((11 * DAY..=13 * DAY).contains(&took), "made in {} days", took / DAY);
}

#[test]
fn an_ordinary_city_never_does() {
    let mut w = city(1);
    w.map.cfg.districts.great = 99;
    w.act(Act::Gems { city: 0, count: 64 });
    while w.now < 20 * DAY {
        w.run_until(w.now + DAY);
        assert!(w.cities[0].avatar().is_none() && w.cities[0].moulding().is_none_or(|m| m.kind != AVATAR));
    }
}

#[test]
fn diamonds_and_a_friend_shape_it() {
    let mut w = city(3);
    altar(&mut w);
    for _ in 0..5 {
        w.act(Act::Deed { city: 0, player: "ana".into(), deed: Deed::Guard, weight: 1 });
    }
    w.act(Act::Deed { city: 0, player: "bo".into(), deed: Deed::Punch, weight: 1 });
    w.act(Act::Gems { city: 0, count: 8 });
    w.run_until(3 * DAY);
    w.act(Act::Give { city: 0, pieces: 200 * BLOCK });
    w.run_until(8 * DAY);
    assert_eq!(told(&w, |n| matches!(n, News::Shaping { like: Some(p), .. } if p == "ana")), 1);
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    assert_eq!(v["cities"][0]["likeness"], "ana");
    assert!(balanced(&w));
}

#[test]
fn losing_one_takes_long_to_make_up() {
    let mut w = city(3);
    altar(&mut w);
    w.act(Act::Mould { city: 0, kind: AVATAR });
    w.act(Act::Gems { city: 0, count: 64 });
    w.run_until(DAY);
    let id = w.cities[0].avatar().unwrap().id;
    w.act(Act::Fell { city: 0, golem: id });
    w.run_until(w.now + 10);
    assert_eq!(told(&w, |n| matches!(n, News::AvatarFell { .. })), 1);
    assert!(balanced(&w));
    for _ in 0..29 {
        w.act(Act::Give { city: 0, pieces: 20 * BLOCK });
        w.run_until(w.now + DAY);
        assert!(w.cities[0].moulding().is_none_or(|m| m.kind != AVATAR), "too soon");
    }
}

#[test]
fn it_brings_clay_home() {
    // The camps that have found a clay pit after six days.
    let dug = |seed: u64, avatar: bool| {
        let mut cfg = Config::parse(BALANCE).unwrap();
        cfg.world.starting_camps = 1;
        cfg.strays.packs_per_day = 0;
        let mut w = World::new(cfg, seed, 1);
        w.run_until(6 * DAY);
        if w.ledger().held < 100 * BLOCK {
            return None;
        }
        if avatar {
            w.act(Act::Mould { city: 0, kind: AVATAR });
        }
        // Seen before the diggers have much time to make up the difference.
        w.run_until(9 * DAY);
        assert!(balanced(&w));
        Some(w.starting_clay() - w.ledger().ground - w.ledger().held)
    };
    let (with, without) = (1..40).find_map(|s| Some((dug(s, true)?, dug(s, false)?))).expect("no camp found clay");
    assert!(with > without + 2 * BLOCK, "{with} pieces dug with one, {without} without");
}

#[test]
fn saved_and_loaded_it_goes_on_the_same() {
    let mut w = city(3);
    w.act(Act::Shape { city: 0 });
    w.run_until(4 * DAY);
    let mut again = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
    for w in [&mut w, &mut again] {
        w.run_until(14 * DAY);
        assert!(w.cities[0].avatar().is_some());
    }
    assert_eq!(w.fingerprint(), again.fingerprint());
}
