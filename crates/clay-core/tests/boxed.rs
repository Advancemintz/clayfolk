//! People shut in behind a rival's wall: they wait, and then join or die.
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two rival cities, 0 with 12 people and 1 with room for more, and no other trouble. `stubborn` is for both.
fn rivals(stubborn: i64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 12;
    cfg.world.starter_pieces = 40 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.stages.max_population = 1000;
    cfg.diplomacy.ask_percent = 0;
    for f in &mut cfg.factions {
        (f.raid_percent, f.stubborn) = (0, stubborn);
    }
    let mut w = (1..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
    w.act(Act::Expand { city: 1, districts: 2 });
    w.run_until(DAY + 1000);
    // They have clay, and people on the way to it.
    for t in 1.. {
        assert!(t < 400, "nobody ever went for clay");
        w.run_until(w.now + 100);
        if !out(&mut w).1.is_empty() {
            break;
        }
    }
    w.news = Some(Vec::new());
    w
}

fn see(w: &mut World) -> serde_json::Value {
    let news = w.news.take();
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0, 1], spots: vec![], range: 0 })).unwrap();
    w.news = news;
    v
}

/// A deposit that city 0 is working, and who is on the way there or back.
fn out(w: &mut World) -> (u32, Vec<(u32, u32)>) {
    let v = see(w);
    let c = &v["cities"][0];
    for h in c["holdings"].as_array().unwrap() {
        let who: Vec<_> = c["soldiers"].as_array().unwrap().iter()
            .filter(|s| (s[2] == 4 || s[2] == 5) && s[3] == h[0]).map(|s| (s[0].as_u64().unwrap() as u32, s[1].as_u64().unwrap() as u32)).collect();
        if !who.is_empty() {
            return (h[1].as_u64().unwrap() as u32, who);
        }
    }
    (0, Vec::new())
}

fn waiting(w: &mut World) -> usize {
    see(w)["cities"][0]["soldiers"].as_array().unwrap().iter().filter(|s| s[2] == 9).count()
}

fn news(w: &World) -> String {
    format!("{:?}", w.news.as_ref().unwrap())
}

#[test]
fn workers_join_or_die() {
    for (stubborn, joins) in [(0, true), (100, false)] {
        let mut w = rivals(stubborn);
        let (dep, all) = out(&mut w);
        let (people, host) = (w.cities[0].population(), w.cities[1].population());
        let n = all.len();
        w.act(Act::CutOff { city: 0, by: 1, deposit: dep, home: false, caught: all });
        assert!(balanced(&w));
        assert_eq!(waiting(&mut w), n);
        w.run_until(w.now + 11_000);
        assert_eq!(waiting(&mut w), n, "they gave up early");
        assert_eq!(w.cities[0].totals.gave_up + w.cities[0].totals.shut_in, 0);
        w.run_until(w.now + 2000);
        assert_eq!(waiting(&mut w), 0);
        assert!(balanced(&w), "clay went missing");
        let t = w.cities[0].totals;
        assert_eq!((t.gave_up, t.shut_in), if joins { (n as u32, 0) } else { (0, n as u32) }, "{}", news(&w));
        assert_eq!(w.cities[1].totals.sheltered, if joins { n as u32 } else { 0 });
        assert!(w.cities[1].population() >= host + if joins { n as i64 } else { 0 });
        assert!(w.cities[0].population() <= people - n as i64 + 1 && w.cities[0].collapsed_at.is_none());
        let told = w.news.as_ref().unwrap().iter().any(|e| match e {
            News::GaveUp { city: 1, from: 0, people, camp: false } => joins && *people == n as i64,
            News::Perished { city: 0, by: 1, people, camp: false } => !joins && *people == n as i64,
            _ => false,
        });
        assert!(told, "{}", news(&w));
        assert!(!see(&mut w)["cities"][0]["holdings"].as_array().unwrap().iter().any(|h| h[1] == dep), "they still work there");
        w.run_until(w.now + 3 * DAY);
        assert!(balanced(&w));
    }
}

/// Somebody opens the wall before it is too late.
#[test]
fn they_can_be_let_out() {
    let mut w = rivals(100);
    let (dep, all) = out(&mut w);
    let people = w.cities[0].population();
    w.act(Act::CutOff { city: 0, by: 1, deposit: dep, home: true, caught: all });
    w.run_until(w.now + 5000);
    assert!(waiting(&mut w) > 0);
    w.act(Act::LetOut { city: 0, deposit: Some(dep), away: Some(20) });
    assert_eq!(waiting(&mut w), 0);
    w.run_until(w.now + 2 * DAY);
    assert!(balanced(&w));
    assert!(w.cities[0].population() >= people && w.cities[0].totals.shut_in == 0);
}

/// If the wall went up while nobody was out there, they only lose the clay.
#[test]
fn nobody_dies_on_the_right_side_of_the_wall() {
    let mut w = rivals(100);
    let (dep, _) = out(&mut w);
    let people = w.cities[0].population();
    w.act(Act::CutOff { city: 0, by: 1, deposit: dep, home: false, caught: vec![(0, 999), (9999, 0)] });
    assert_eq!(waiting(&mut w), 0);
    w.run_until(w.now + DAY);
    assert!(balanced(&w));
    assert!(w.cities[0].population() >= people && w.cities[0].totals.shut_in == 0);
    let owner = see(&mut w)["cities"][0]["holdings"].as_array().unwrap().iter().any(|h| h[1] == dep);
    assert!(!owner && w.deposit_left(dep).1 != Some(0), "they hold on to clay they cannot get to");
}

/// A small camp walled in with no clay left inside goes as a whole.
#[test]
fn a_walled_in_camp_joins_or_dies() {
    for (stubborn, joins) in [(0, true), (100, false)] {
        let mut w = rivals(stubborn);
        let people = w.cities[0].population();
        let all: Vec<u32> = see(&mut w)["cities"][0]["holdings"].as_array().unwrap().iter().map(|h| h[1].as_u64().unwrap() as u32).collect();
        for dep in all {
            w.act(Act::CutOff { city: 0, by: 1, deposit: dep, home: true, caught: vec![] });
        }
        w.run_until(w.now + 13_000);
        assert!(w.cities[0].collapsed_at.is_some(), "{}", news(&w));
        assert!(balanced(&w));
        let t = w.cities[0].totals;
        let (n, other) = if joins { (t.gave_up, t.shut_in) } else { (t.shut_in, t.gave_up) };
        assert!(n as i64 >= people && other == 0, "{n} of {people}: {}", news(&w));
        w.run_until(w.now + 3 * DAY);
        assert!(balanced(&w) && w.cities[0].population() == 0);
    }
}

/// With a truce they are always taken in, however proud they are, but only if there is room.
#[test]
fn a_truce_opens_the_door_but_only_if_there_is_room() {
    for room in [true, false] {
        let mut w = rivals(100);
        w.act(Act::Truce { a: 0, b: 1 });
        if !room {
            // Not a bed to spare anywhere.
            w.map.cfg.stages.max_population = 0;
            w.map.cfg.districts.people = 0;
        }
        let (dep, all) = out(&mut w);
        let n = all.len() as u32;
        w.act(Act::CutOff { city: 0, by: 1, deposit: dep, home: false, caught: all });
        w.run_until(w.now + 12_500);
        let t = w.cities[0].totals;
        assert_eq!((t.gave_up, t.shut_in), if room { (n, 0) } else { (0, n) });
        assert!(balanced(&w));
    }
}

/// Saved half way through, it goes on in the same way.
#[test]
fn waiting_survives_a_save() {
    let mut w = rivals(4);
    let (dep, all) = out(&mut w);
    w.act(Act::CutOff { city: 0, by: 1, deposit: dep, home: true, caught: all });
    w.run_until(w.now + 3000);
    let mut again = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
    assert_eq!(waiting(&mut w), waiting(&mut again));
    for x in [&mut w, &mut again] {
        x.run_until(x.now + 2 * DAY);
    }
    assert_eq!(w.fingerprint(), again.fingerprint());
}

/// Rivals only: friends' gates are open.
#[test]
fn friends_are_never_shut_out() {
    let mut w = rivals(100);
    let (dep, all) = out(&mut w);
    w.act(Act::CutOff { city: 0, by: 0, deposit: dep, home: true, caught: all.clone() });
    w.act(Act::CutOff { city: 0, by: 77, deposit: dep, home: true, caught: all });
    w.act(Act::Blocked { city: 0, by: 1, stop: Some((-5, 3)) });
    w.act(Act::LetOut { city: 0, deposit: None, away: None });
    assert_eq!(waiting(&mut w), 0);
}

/// Whatever happens and in whatever order, no clay is lost and nobody is left waiting for ever.
#[test]
fn anything_may_happen_to_them() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 12;
    for seed in 0..6 {
        let mut w = World::new(cfg.clone(), seed, 1);
        let mut roll = seed;
        let mut next = |n: u64| {
            roll = roll.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
            (roll >> 33) % n
        };
        for turn in 0..1200 {
            w.run_until(w.now + 1700);
            let n = w.cities.len() as u64;
            let city = next(n) as u32;
            let by = next(n) as u32;
            let v = serde_json::to_value(w.view(&Ask { cities: vec![city], spots: vec![], range: 0 })).unwrap();
            let c = &v["cities"][0];
            let holdings = c["holdings"].as_array().cloned().unwrap_or_default();
            if let Some(h) = holdings.get(next(holdings.len().max(1) as u64) as usize) {
                let caught = c["soldiers"].as_array().unwrap().iter().filter(|s| s[3] == h[0])
                    .map(|s| (s[0].as_u64().unwrap() as u32, s[1].as_u64().unwrap() as u32)).collect();
                let deposit = h[1].as_u64().unwrap() as u32;
                if next(4) > 0 {
                    w.act(Act::CutOff { city, by, deposit, home: next(2) == 0, caught });
                } else {
                    w.act(Act::LetOut { city, deposit: Some(deposit), away: None });
                }
            }
            if !c["march"].is_null() {
                w.act(Act::Blocked { city, by, stop: (next(2) == 0).then_some((500, 500)) });
            }
            if turn % 40 == 0 {
                assert!(balanced(&w), "seed {seed}, turn {turn}");
            }
        }
        w.run_until(w.now + DAY);
        let all = (0..w.cities.len() as u32).collect();
        let v = serde_json::to_value(w.view(&Ask { cities: all, spots: vec![], range: 0 })).unwrap();
        for c in v["cities"].as_array().unwrap() {
            assert!(!c["soldiers"].as_array().unwrap().iter().any(|s| s[2] == 9), "still waiting in {}", c["id"]);
        }
        assert!(balanced(&w));
        let (joined, died): (u32, u32) = w.cities.iter().map(|c| (c.totals.gave_up, c.totals.shut_in)).fold((0, 0), |a, b| (a.0 + b.0, a.1 + b.1));
        assert!(joined > 0 && died > 0, "seed {seed}: {joined} joined and {died} died");
    }
}

/// A camp on the move that runs into walls settles in front of them, or gives up if there is no way out at all.
#[test]
fn a_moving_camp_stops_or_gives_up() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 12;
    let (mut stopped, mut gone) = (0, 0);
    for seed in 0..60 {
        let mut w = World::new(cfg.clone(), seed, 1);
        let mut found = None;
        for _ in 0..300 {
            w.run_until(w.now + 200);
            let all = (0..w.cities.len() as u32).collect();
            let v = serde_json::to_value(w.view(&Ask { cities: all, spots: vec![], range: 0 })).unwrap();
            found = v["cities"].as_array().unwrap().iter().find(|c| !c["march"].is_null() && c["march"][2].as_u64().unwrap() > w.now + 100)
                .map(|c| (c["id"].as_u64().unwrap() as u32, c["march"][2].as_u64().unwrap()));
            if found.is_some() {
                break;
            }
        }
        let Some((city, arrive)) = found else { continue };
        let me = w.cities[city as usize].faction;
        let Some(by) = w.cities.iter().find(|c| c.faction != me && c.collapsed_at.is_none()).map(|c| c.id) else { continue };
        let stop = (seed % 2 == 0).then_some((700, 800));
        w.act(Act::Blocked { city, by, stop });
        w.run_until(arrive - 100);
        // Time goes in steps, so this may be too far already.
        let t = w.cities[city as usize].totals;
        assert!(t.gave_up + t.shut_in == 0 || w.now >= arrive, "they gave up on the way");
        if w.cities[city as usize].collapsed_at.is_some() && t.gave_up + t.shut_in == 0 {
            continue; // something else got them
        }
        w.run_until(arrive + 1);
        let c = &w.cities[city as usize];
        if stop.is_some() {
            assert!(c.collapsed_at.is_none() && c.pos == (700, 800), "they are at {:?}", c.pos);
            stopped += 1;
        } else {
            if w.cities[by as usize].collapsed_at.is_some() {
                continue; // whose wall it was is gone too, so the gates are open
            }
            assert!(c.collapsed_at.is_some() && c.totals.gave_up + c.totals.shut_in > 0, "seed {seed}: city {city} is still there");
            gone += 1;
        }
        assert!(balanced(&w));
    }
    assert!(stopped > 2 && gone > 2, "{stopped} stopped and {gone} gone");
}
