//! The great buildings of a great city.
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
fn it_takes_a_while_and_people_hear_of_it() {
    for (f, kind) in [(1, Marvel::Bell), (0, Marvel::Lighthouse), (3, Marvel::Colosseum), (2, Marvel::Library)] {
        let mut w = city(f, 3);
        w.act(Act::Wonder { city: 0, whole: false, kind: Some(kind) });
        while w.cities[0].wonders()[0].finished.is_none() {
            live(&mut w);
            assert!(w.now < 150 * DAY, "{kind:?} was never finished");
        }
        let x = w.cities[0].wonders()[0];
        assert_eq!(x.kind, kind);
        assert!(x.finished.unwrap() - x.since >= 19 * DAY, "finished in {} days", (x.finished.unwrap() - x.since) / DAY);
        let told = w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::Wonder { .. })).count();
        assert_eq!(told, 2);
    }
}

/// The one it builds or would like most, after two days.
fn dream(faction: usize, more: impl Fn(&mut World)) -> Option<Marvel> {
    let mut w = city(faction, 3);
    more(&mut w);
    w.act(Act::Give { city: 0, pieces: 30 * BLOCK });
    w.run_until(w.now + 2 * DAY);
    let c = &w.cities[0];
    c.wonders().first().map(|x| x.kind).or(c.dream())
}

#[test]
fn it_picks_the_one_it_needs() {
    // Only gunpowder is found around here, which no wonder takes.
    let gunpowder = |w: &mut World| {
        w.cities[0].pos = (0..).map(|x| (x, w.cities[0].pos.1)).find(|p| ((p.0 * 7919 + p.1 * 104_729).rem_euclid(9973) / 2) % 5 == 0).unwrap();
        w.map.cfg.wonders.find_days = 1 << 40;
    };
    assert_eq!(dream(2, gunpowder), Some(Marvel::Colosseum), "warlike");
    assert_eq!(dream(9, gunpowder), Some(Marvel::Library), "peaceful");
    // Those who were beaten want a bell.
    let beaten = |w: &mut World| {
        gunpowder(w);
        let mut c = serde_json::to_value(&w.cities[0]).unwrap();
        c["beaten_at"] = 0.into();
        w.cities[0] = serde_json::from_value(c).unwrap();
    };
    assert_eq!((dream(2, beaten), dream(9, beaten)), (Some(Marvel::Bell), Some(Marvel::Bell)));
    // Whatever they are like, they go with what they have.
    let books = |w: &mut World| w.act(Act::Goods { city: 0, good: Good::Books, count: 16 });
    assert_eq!(dream(1, books), Some(Marvel::Library));
}

#[test]
fn gifts_bring_it_sooner() {
    let mut w = city(1, 3);
    assert!(w.cities[0].dream().is_some(), "nobody knows yet what to give them");
    w.act(Act::Goods { city: 0, good: Good::Copper, count: 16 });
    for _ in 0..3 {
        live(&mut w);
    }
    assert_eq!(w.cities[0].wonders().len(), 1);
    assert_eq!((w.cities[0].wonders()[0].kind, w.cities[0].dream()), (Marvel::Bell, None));
    assert!(w.cities[0].goods.count(Good::Copper) < 3);
}

#[test]
fn the_greatest_have_all_four() {
    let mut w = city(1, 3);
    while w.cities[0].wonders().iter().filter(|x| x.finished.is_some()).count() < 4 {
        live(&mut w);
        let c = &w.cities[0];
        assert!(c.wonders().iter().filter(|x| x.finished.is_none()).count() < 2, "two at once");
        let room = 1 + [5, 8, 11].iter().filter(|n| c.districts >= **n).count();
        assert!(c.wonders().len() <= room, "{} with {} districts", c.wonders().len(), c.districts);
        assert!(w.now < 900 * DAY, "{:?} with {} districts", c.wonders(), c.districts);
        if w.now.is_multiple_of(100 * DAY) {
            w.act(Act::Expand { city: 0, districts: w.now as u32 / DAY as u32 / 100 * 3 + 3 });
        }
    }
    let mut kinds: Vec<u8> = w.cities[0].wonders().iter().map(|x| x.kind as u8).collect();
    kinds.sort();
    assert_eq!((kinds, w.cities[0].dream()), (vec![0, 1, 2, 3], None));
    // Damage to one is damage to that one.
    w.act(Act::Chip { city: 0, pieces: 500, kind: Some(Marvel::Library) });
    for x in w.cities[0].wonders() {
        assert_eq!(x.clay, if x.kind == Marvel::Library { 10240 - 500 } else { 10240 });
    }
    assert!(balanced(&w));
}

#[test]
fn an_ordinary_city_never_does() {
    let mut w = city(1, 1);
    w.map.cfg.districts.great = 99;
    w.act(Act::Goods { city: 0, good: Good::Glowstone, count: 64 });
    for _ in 0..20 {
        live(&mut w);
    }
    assert!(w.cities[0].wonders().is_empty());
}

#[test]
fn never_an_avatar_at_the_same_time() {
    let mut w = city(1, 3);
    w.act(Act::Wonder { city: 0, whole: false, kind: None });
    w.act(Act::Gems { city: 0, count: 64 });
    let mut both = 0;
    while w.cities[0].wonders()[0].finished.is_none() {
        live(&mut w);
        both += (w.cities[0].moulding().is_some_and(|m| m.kind == 2) && w.cities[0].wonders()[0].finished.is_none()) as u32;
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
    w.act(Act::Wonder { city: 0, whole: true, kind: None });
    assert!(balanced(&w));
    let whole = w.cities[0].wonders()[0].clay;
    w.act(Act::Chip { city: 0, pieces: 1000, kind: None });
    w.act(Act::Chip { city: 0, pieces: -5, kind: None });
    assert_eq!(w.cities[0].wonders()[0].clay, whole - 1000);
    assert!(balanced(&w));
    for _ in 0..4 {
        live(&mut w);
    }
    assert_eq!(w.cities[0].wonders()[0].clay, whole);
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
            w.act(Act::Wonder { city: 0, whole: true, kind: Some(Marvel::Bell) });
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
    w.act(Act::Wonder { city: 0, whole: true, kind: None });
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    let kind = v["cities"][0]["wonders"][0][0].clone();
    assert_eq!(v["cities"][0]["wonders"], serde_json::json!([[kind, 10240, 10240, true]]));
    assert!(v["cities"][0]["treasure"].is_null(), "it has the one it has room for");
    let saved = serde_json::to_string(&w.cities[0]).unwrap();
    let c: clay_core::city::City = serde_json::from_str(&saved).unwrap();
    assert_eq!(c.wonders()[0].clay, 10240);
    // From before there could be more than one.
    let mut old: serde_json::Value = serde_json::from_str(&saved).unwrap();
    let o = old.as_object_mut().unwrap();
    o.remove("dream");
    let one = o.remove("wonders").unwrap()[0].clone();
    for (had, n) in [(one, 1), (serde_json::Value::Null, 0)] {
        old["wonder"] = had;
        let c: clay_core::city::City = serde_json::from_value(old.clone()).unwrap();
        assert_eq!(c.wonders().len(), n);
        old.as_object_mut().unwrap().remove("wonder");
    }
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
