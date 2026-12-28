//! What players do to cities, through the same calls the game makes.
use clay_core::city::siege::Way;
use clay_core::game::{Act, Ask};
use clay_core::opinion::{Approach, Deed, Theory};
use clay_core::world::Land;
use clay_core::{Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn world(seed: u64) -> World {
    World::new(Config::parse(BALANCE).unwrap(), seed, 1)
}
fn deed(w: &mut World, city: u32, deed: Deed) {
    w.act(Act::Deed { city, player: "p".into(), deed, weight: 1 });
}
/// A world where city 0 belongs to the given faction.
fn with_faction(name: &str) -> World {
    let f = Config::parse(BALANCE).unwrap().factions.iter().position(|f| f.name == name).unwrap();
    (0..200).map(world).find(|w| w.cities[0].faction == f).unwrap()
}
fn approach(w: &World) -> Approach {
    w.cities[0].relations[0].approach
}
fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

#[test]
fn every_act_keeps_the_clay_books_straight() {
    let mut w = world(3);
    w.run_until(4 * DAY);
    let ask = Ask { cities: vec![0], spots: vec![w.cities[0].pos], range: 500 };
    let v = serde_json::to_value(w.view(&ask)).unwrap();
    let s = &v["cities"][0]["soldiers"][0];
    let (soldier, generation) = (s[0].as_u64().unwrap() as u32, s[1].as_u64().unwrap() as u32);
    let dep = v["deposits"][0][0].as_u64().unwrap() as u32;
    let pop = w.cities[0].population();
    let acts = [
        Act::Slay { city: 0, soldier, generation },
        Act::Slay { city: 0, soldier, generation }, // already gone
        Act::Give { city: 0, pieces: 700 },
        Act::Borrow { city: 0, count: 2 },
        Act::Join { city: 0, count: 3 },
        Act::Mine { deposit: dep, pieces: 64, player: Some("p".into()) },
        Act::Mine { deposit: 1_000_000, pieces: 64, player: None },
        Act::Found { x: 5000, z: 5000, count: 4, made: true, faction: None },
        Act::Found { x: 0, z: 9_999, count: 4, made: true, faction: None }, // a corner of the map
        Act::Raid { from: 1, to: 2, way: Some(Way::Gate), goal: None },
        Act::Rain { cities: vec![0, 1, 999], raining: true },
        Act::Give { city: 999, pieces: 64 },
        Act::Mould { city: 0, kind: 1 },
        Act::Mould { city: 0, kind: 9 },
        Act::Engage { city: 0, golem: 0, ticks: u64::MAX },
        Act::Wound { city: 0, golem: 0, health: -5 },
        Act::Fell { city: 0, golem: 0 },
        Act::Fell { city: 999, golem: 0 },
        Act::Donate { city: 0, stone: 640, wood: i64::MAX },
        Act::Wall { city: 0, tier: 2, to: None },
        Act::Wall { city: 0, tier: 4, to: Some(1) },
        Act::Wall { city: 0, tier: 4, to: Some(0) },
        Act::Wall { city: 0, tier: 9, to: Some(999) },
    ];
    for a in acts {
        let name = format!("{a:?}");
        w.act(a);
        assert!(balanced(&w), "{name}");
    }
    assert_eq!(w.cities[0].population(), pop - 1 - 2 + 3);
    w.run_until(30 * DAY);
    assert!(balanced(&w));
}

#[test]
fn saving_changes_nothing() {
    let mut a = world(9);
    a.run_until(12 * DAY + 77);
    let mut b = World::load(Config::parse(BALANCE).unwrap(), &a.save().unwrap(), 1).unwrap();
    a.run_until(40 * DAY);
    b.run_until(40 * DAY);
    assert_eq!(a.fingerprint(), b.fingerprint());
    assert!(balanced(&b));
}

#[test]
fn a_camp_can_be_given_its_colour() {
    let mut w = world(4);
    for (n, f) in [(0, Some(11)), (1, Some(3)), (2, Some(99))] {
        w.act(Act::Found { x: 1000 + n * 300, z: 900, count: 4, made: true, faction: f });
        let got = w.cities.last().unwrap().faction;
        assert!(if f == Some(99) { got < 16 } else { Some(got) == f }, "{f:?} became {got}");
    }
}

#[test]
fn camps_often_take_after_their_neighbors() {
    let (mut kin, mut all, mut seen) = (0, 0, [false; 16]);
    for seed in 0..40 {
        let w = world(seed);
        for (i, c) in w.cities.iter().enumerate().skip(1) {
            let near = w.cities[..i].iter().min_by_key(|o| (clay_core::world::distance(o.pos, c.pos), o.id)).unwrap();
            kin += (near.faction == c.faction) as usize;
            all += 1;
            seen[c.faction] = true;
        }
    }
    // A quarter of them, and one in sixteen of the rest by chance.
    assert!((20..40).contains(&(kin * 100 / all)), "{kin} of {all}");
    assert_eq!(seen, [true; 16]);
}

#[test]
fn factions_start_differently() {
    for (name, first) in [("Brown", Approach::Kill), ("Orange", Approach::Trade), ("Red", Approach::Avoid), ("White", Approach::Study)] {
        let mut w = with_faction(name);
        deed(&mut w, 0, Deed::Seen);
        assert_eq!(approach(&w), first, "{name}");
    }
}

#[test]
fn mud_gives_up_a_futile_fight() {
    let mut w = with_faction("Brown");
    deed(&mut w, 0, Deed::Seen);
    for _ in 0..3 {
        deed(&mut w, 0, Deed::Failure);
    }
    assert_eq!(approach(&w), Approach::Kill, "they are stubborn");
    for _ in 0..6 {
        deed(&mut w, 0, Deed::Failure);
    }
    assert_eq!(approach(&w), Approach::Appease);
}

#[test]
fn success_makes_them_bolder() {
    let mut w = with_faction("Brown");
    deed(&mut w, 0, Deed::Success);
    for _ in 0..4 {
        deed(&mut w, 0, Deed::Failure);
    }
    assert_eq!(approach(&w), Approach::Kill, "one win should buy one more try");
}

#[test]
fn harm_ends_trade_and_kindness_ends_war() {
    let mut w = with_faction("Orange");
    for _ in 0..3 {
        deed(&mut w, 0, Deed::Kill);
    }
    assert_ne!(approach(&w), Approach::Trade);
    assert_ne!(approach(&w), Approach::Study);
    let mut w = with_faction("Brown");
    for _ in 0..6 {
        deed(&mut w, 0, Deed::Gift);
    }
    assert_eq!(approach(&w), Approach::Appease);
}

#[test]
fn theories_follow_what_they_saw() {
    for (d, theory) in [(Deed::Gift, Theory::Feeder), (Deed::Stomp, Theory::Disaster), (Deed::Guard, Theory::Guardian), (Deed::Steal, Theory::Thief), (Deed::Seen, Theory::Weather)] {
        let mut w = world(1);
        deed(&mut w, 0, d);
        assert_eq!(w.cities[0].relations[0].theory, Theory::Unknown, "too soon to say");
        w.run_until(2000);
        deed(&mut w, 0, Deed::Seen);
        assert_eq!(w.cities[0].relations[0].theory, theory);
    }
}

#[test]
fn grudges_fade() {
    let mut w = world(1);
    deed(&mut w, 0, Deed::Kill);
    w.cities[0].collapsed_at = None;
    w.run_until(20 * DAY);
    if w.cities[0].collapsed_at.is_none() {
        deed(&mut w, 0, Deed::Seen);
        assert_eq!(w.cities[0].relations[0].trust, -15);
    }
}

#[test]
fn camps_and_clay_stay_out_of_the_sea() {
    // A checkerboard of land and water.
    let side = 100;
    let dry: Vec<bool> = (0..side * side).map(|i| (i % side / 4 + i / side / 4) % 2 == 0).collect();
    let mut w = World::on_land(Config::parse(BALANCE).unwrap(), 4, 1, Some(Land { side, dry }));
    let mid = (5000, 5000);
    let first = w.cities[0].pos;
    assert!(clay_core::world::distance(first, mid) < 600, "the first camp should be near players");
    for d in &w.map.deposits {
        assert!(w.map.is_land(d.pos));
    }
    let founded: Vec<_> = w.cities.iter().map(|c| c.pos).collect();
    assert!(founded.iter().all(|p| w.map.is_land(*p)));
    w.run_until(3 * DAY);
    assert!(w.cities[0].working() > 0 || w.cities[0].population() > 0);
}
