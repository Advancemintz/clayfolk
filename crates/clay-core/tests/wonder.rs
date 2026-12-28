//! The one great building of a great city.
use clay_core::city::goods::Good;
use clay_core::city::wonder::Marvel;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// One well fed city of this faction, with nobody to bother it.
fn city(faction: usize, districts: u32) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 1;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    let mut w = World::new(cfg, 5, 1);
    w.news = Some(Vec::new());
    w.cities[0].faction = faction;
    w.act(Act::Expand { city: 0, districts });
    w
}

/// A day with plenty of clay.
fn live(w: &mut World) {
    w.act(Act::Give { city: 0, pieces: 30 * BLOCK });
    w.run_until(w.now + DAY);
    assert!(balanced(w));
}

#[test]
fn each_faction_builds_its_own() {
    for (f, kind) in [Marvel::Bell, Marvel::Lighthouse, Marvel::Colosseum, Marvel::Library].into_iter().enumerate() {
        let mut w = city(f, 3);
        while w.cities[0].wonder().is_none_or(|x| x.finished.is_none()) {
            live(&mut w);
            assert!(w.now < 150 * DAY, "{kind:?} was never finished");
        }
        let x = w.cities[0].wonder().unwrap();
        assert_eq!(x.kind, kind);
        assert!(x.finished.unwrap() - x.since >= 19 * DAY, "finished in {} days", (x.finished.unwrap() - x.since) / DAY);
        let told = w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::Wonder { .. })).count();
        assert_eq!(told, 2);
    }
}

#[test]
fn gifts_bring_it_sooner() {
    let mut w = city(1, 3);
    w.act(Act::Goods { city: 0, good: Good::Copper, count: 64 });
    w.act(Act::Goods { city: 0, good: Good::Glowstone, count: 16 });
    for _ in 0..3 {
        live(&mut w);
    }
    assert!(w.cities[0].wonder().is_some());
    assert_eq!((w.cities[0].goods.count(Good::Glowstone), w.cities[0].goods.count(Good::Copper)), (0, 64));
}

#[test]
fn an_ordinary_city_never_does() {
    let mut w = city(1, 1);
    w.map.cfg.districts.great = 99;
    w.act(Act::Goods { city: 0, good: Good::Glowstone, count: 64 });
    for _ in 0..20 {
        live(&mut w);
    }
    assert!(w.cities[0].wonder().is_none());
}

#[test]
fn never_an_avatar_at_the_same_time() {
    let mut w = city(1, 3);
    w.act(Act::Wonder { city: 0, whole: false });
    w.act(Act::Gems { city: 0, count: 64 });
    let mut both = 0;
    while w.cities[0].wonder().unwrap().finished.is_none() {
        live(&mut w);
        both += (w.cities[0].moulding().is_some_and(|m| m.kind == 2) && w.cities[0].wonder().unwrap().finished.is_none()) as u32;
        assert!(w.now < 100 * DAY);
    }
    assert_eq!(both, 0);
    while w.cities[0].avatar().is_none() {
        live(&mut w);
        assert!(w.now < 150 * DAY, "nor afterwards");
    }
}

#[test]
fn damage_is_mended() {
    let mut w = city(0, 3);
    w.act(Act::Wonder { city: 0, whole: true });
    assert!(balanced(&w));
    let whole = w.cities[0].wonder().unwrap().clay;
    w.act(Act::Chip { city: 0, pieces: 1000 });
    w.act(Act::Chip { city: 0, pieces: -5 });
    assert_eq!(w.cities[0].wonder().unwrap().clay, whole - 1000);
    assert!(balanced(&w));
    for _ in 0..4 {
        live(&mut w);
    }
    assert_eq!(w.cities[0].wonder().unwrap().clay, whole);
}

#[test]
fn a_bell_brings_more_defenders() {
    // How many of a hundred turned out in the first raid.
    let share = |bell: bool, seed: u64| {
        let mut cfg = Config::parse(BALANCE).unwrap();
        cfg.world.starting_camps = 2;
        cfg.world.camp_soldiers = 30;
        cfg.strays.packs_per_day = 0;
        let mut w = World::new(cfg, seed, 1);
        w.news = Some(Vec::new());
        (w.cities[0].faction, w.cities[1].faction) = (0, 2);
        w.run_until(2 * DAY); // time to find clay worth fighting over
        w.act(Act::Expand { city: 0, districts: 3 });
        w.act(Act::Expand { city: 1, districts: 0 });
        if bell {
            w.act(Act::Wonder { city: 0, whole: true });
        }
        w.run_until(DAY);
        let mut n = None;
        while n.is_none() && w.now < 30 * DAY {
            // As soon as there is an outpost to march on.
            w.act(Act::Raid { from: 1, to: 0, way: None, goal: None });
            let people = w.cities[0].population();
            w.run_until(w.now + 1000);
            n = w.news.as_ref().unwrap().iter().find_map(|n| match n {
                News::Raid { city: 0, defenders, .. } => Some(*defenders * 100 / people),
                _ => None,
            });
        }
        assert!(balanced(&w));
        n
    };
    // Not every city opens an outpost in time, and raiders who come for one
    // quarter meet only those who live there. So look for the most in a few worlds.
    let most = |bell| (5..15).filter_map(|seed| share(bell, seed)).max().expect("no raid");
    let (with, without) = (most(true), most(false));
    assert!(with * 10 > without * 13, "{with} against {without}");
}

#[test]
fn it_survives_a_save_and_the_game_can_see_it() {
    let mut w = city(3, 3);
    w.act(Act::Wonder { city: 0, whole: true });
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    assert_eq!(v["cities"][0]["wonder"], serde_json::json!(["library", 10240, 10240, true]));
    assert_eq!(v["cities"][0]["treasure"][0], "books");
    let saved = serde_json::to_string(&w.cities[0]).unwrap();
    let c: clay_core::city::City = serde_json::from_str(&saved).unwrap();
    assert_eq!(c.wonder().unwrap().clay, 10240);
}

#[test]
fn cities_under_one_ruler_are_friends() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    let mut w = World::new(cfg, 5, 1);
    (w.cities[0].faction, w.cities[1].faction) = (0, 2);
    assert!(!w.cities[0].friends_with(&w.cities[1]));
    w.cities[1].overlord = Some(0);
    assert!(w.cities[0].friends_with(&w.cities[1]) && w.cities[1].friends_with(&w.cities[0]));
}
