//! How cities judge themselves, and moving in with friends when all else fails.
use clay_core::city::siege::Way;
use clay_core::city::golems::BRUTE;
use clay_core::city::status::Plan;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two poor camps on a map with next to no clay. The second is given plenty.
fn pair(factions: usize) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 8;
    cfg.world.starter_pieces = 100;
    cfg.world.deposits = 40;
    cfg.world.deposit_max_blocks = 10;
    cfg.world.camp_clay_max = 10_000;
    cfg.world.explored_start = 600;
    cfg.scouting.vision = 1; // so there is nowhere better to go
    cfg.scouting.max_distance = 101;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.factions.truncate(factions);
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    let mut w = World::new(cfg, 3, 1);
    w.news = Some(Vec::new());
    w.act(Act::Give { city: 1, pieces: 60 * BLOCK });
    w.act(Act::Join { city: 1, count: 4 });
    w
}

/// Runs until the first city sets out, or gives up waiting.
fn until_leaving(w: &mut World, days: u64) -> bool {
    for _ in 0..days * 240 {
        w.run_until(w.now + 100);
        if w.cities[0].bound_for().is_some() {
            return true;
        }
    }
    false
}

#[test]
fn a_failing_camp_moves_in_with_a_friend() {
    let mut w = pair(1);
    w.act(Act::Mould { city: 0, kind: BRUTE });
    let was = w.cities[0].pos;
    assert!(until_leaving(&mut w, 30), "stayed with {:?}", w.cities[0].status(&w.map.cfg));
    assert_eq!((w.cities[0].bound_for(), w.cities[0].status(&w.map.cfg).plan), (Some(1), Plan::Join));
    assert_ne!(was, w.cities[0].pos);
    let (guests, hosts, giants) = (w.cities[0].population(), w.cities[1].population(), w.cities[1].golems().len());
    assert!(guests >= 3 && balanced(&w));
    while w.cities[0].collapsed_at.is_none() && w.now < 60 * DAY {
        w.run_until(w.now + 100);
        assert!(balanced(&w), "tick {}", w.now);
    }
    w.run_until(w.now + 200);
    assert_eq!(w.cities[0].population(), 0);
    let host = &w.cities[1];
    assert!(host.population() >= hosts + guests && host.totals.sheltered as i64 == guests, "{hosts} + {guests} made {}", host.population());
    assert_eq!(host.golems().len(), giants + 1, "their giant was left behind");
    let news = w.news.as_ref().unwrap();
    assert!(news.iter().any(|n| matches!(n, News::Leaving { city: 0, to: 1 })));
    assert!(news.iter().any(|n| matches!(n, News::Joined { city: 1, from: 0, people } if *people == guests)));
    assert!(!news.iter().any(|n| matches!(n, News::Fell { city: 0 })), "nobody died");
    // And it stays that way.
    w.run_until(w.now + 10 * DAY);
    assert!(balanced(&w) && w.cities[0].population() == 0 && w.cities[0].totals.merged == 1);
}

#[test]
fn rivals_are_not_asked() {
    let mut w = pair(4);
    assert_ne!(w.cities[0].faction, w.cities[1].faction);
    assert!(!until_leaving(&mut w, 40));
    assert!(balanced(&w));
}

#[test]
fn with_no_room_left_they_camp_nearby() {
    let mut w = pair(1);
    assert!(until_leaving(&mut w, 30));
    let people = w.cities[0].population();
    while w.cities[0].bound_for().is_some() {
        // Every bed is taken as soon as there is one.
        let free = w.map.cfg.population_cap(w.cities[1].stage) - w.cities[1].population();
        w.act(Act::Join { city: 1, count: free });
        w.run_until(w.now + 100);
    }
    w.run_until(w.now + 100);
    let (a, b) = (&w.cities[0], &w.cities[1]);
    assert!(a.collapsed_at.is_none() && a.population() == people, "{} of {people} left", a.population());
    assert!(clay_core::world::distance(a.pos, b.pos) >= 80, "camped on top of their friends");
    assert!(balanced(&w));
}

#[test]
fn a_lost_raid_is_felt() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 20 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 1, 0);
    }
    let mut w = World::new(cfg, 4, 1);
    w.run_until(3 * DAY);
    let before = w.cities[1].status(&w.map.cfg);
    assert_eq!(before.safety, 100);
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    while w.cities[1].totals.raids_suffered == 0 {
        w.run_until(w.now + 100);
        assert!(w.now < 10 * DAY, "the raid never came");
    }
    let after = w.cities[1].status(&w.map.cfg);
    assert!(after.safety == 0 && after.health < before.health, "{before:?} then {after:?}");
    w.act(Act::Give { city: 1, pieces: 20 * BLOCK }); // so it can afford to stay
    w.run_until(w.now + DAY + 100);
    assert_eq!(w.cities[1].status(&w.map.cfg).plan, Plan::Recover);
    w.act(Act::Give { city: 1, pieces: 20 * BLOCK });
    w.run_until(w.now + 11 * DAY);
    let later = w.cities[1].status(&w.map.cfg);
    assert!(later.safety == 100 && later.plan != Plan::Recover, "{later:?}");
}

/// Ordinary worlds: every plan is used, and joining keeps to the rules.
#[test]
fn plans_are_made_everywhere() {
    let (mut plans, mut joined) = ([0; 5], 0);
    for seed in [500, 501] {
        let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, 1);
        w.news = Some(Vec::new());
        for day in 1..=150 {
            w.run_until(day * DAY);
            assert!(balanced(&w), "day {day}");
            for c in w.cities.iter().filter(|c| c.collapsed_at.is_none()) {
                let s = c.status(&w.map.cfg);
                assert!([s.health, s.people, s.food, s.supply, s.homes, s.safety].iter().all(|v| (0..=100).contains(v)), "{s:?}");
                plans[s.plan as usize] += 1;
            }
            for n in w.news.as_mut().unwrap().drain(..) {
                if let News::Joined { city, from, .. } = n {
                    joined += 1;
                    let (a, b) = (&w.cities[from as usize], &w.cities[city as usize]);
                    // Cities of one ruler are friends too, whatever their faction.
                    let friends = a.faction == b.faction || a.totals.bowed + b.totals.bowed > 0;
                    assert!(friends && a.collapsed_at.is_some() && a.population() == 0, "{} joined {}", a.id, b.id);
                }
            }
        }
    }
    println!("grow, hold, gather, recover, join: {plans:?}, {joined} joined");
    assert!(plans.iter().all(|n| *n > 0) && joined > 10, "{plans:?}, {joined} joined");
}

#[test]
fn saves_carry_on_even_on_the_road() {
    let mut w = pair(1);
    assert!(until_leaving(&mut w, 30));
    w.news = None;
    let bytes = w.save().unwrap();
    let mut again = World::load(w.map.cfg.clone(), &bytes, 1).unwrap();
    for x in [&mut w, &mut again] {
        x.run_until(40 * DAY);
    }
    assert_eq!(w.fingerprint(), again.fingerprint());
    assert_eq!(w.cities[0].totals.merged, 1);

    // Worlds saved before any of this existed still open.
    let mut old: serde_json::Value = serde_json::from_slice(&bytes).unwrap();
    for c in old["cities"].as_array_mut().unwrap() {
        for k in ["plan", "failing_days", "beaten_at", "seeking", "bound_for"] {
            assert!(c.as_object_mut().unwrap().remove(k).is_some(), "{k}");
        }
        for k in ["merged", "sheltered"] {
            c["totals"].as_object_mut().unwrap().remove(k);
        }
    }
    let mut old = World::load(w.map.cfg.clone(), &serde_json::to_vec(&old).unwrap(), 1).unwrap();
    old.run_until(40 * DAY);
    assert!(balanced(&old));
}

#[test]
fn the_game_can_read_it() {
    let mut w = pair(1);
    let v = serde_json::to_value(w.view(&Ask { cities: vec![1], spots: vec![], range: 0 })).unwrap();
    let s = &v["cities"][0]["status"];
    assert!(s["health"].as_i64().unwrap() > 0 && s["plan"] == "hold", "{s}");
}
