//! Rivals who talk instead of fighting, for a while.
use clay_core::city::siege::Way;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two well fed rivals, each with clay of its own, who only fight when told to.
fn rivals(raid_percent: i64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    for f in &mut cfg.factions {
        f.raid_percent = raid_percent;
    }
    let mut w = (9..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
    w.news = Some(Vec::new());
    for city in 0..2 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    while !(0..2).all(|c| digging(&mut w, c)) {
        w.run_until(w.now + DAY);
        assert!(w.now < 40 * DAY, "they never found clay");
    }

    w
}

fn digging(w: &mut World, city: u32) -> bool {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![city], spots: vec![], range: 0 })).unwrap();
    !v["cities"][0]["holdings"].as_array().unwrap().is_empty()
}

fn raids(w: &World) -> u32 {
    w.cities.iter().map(|c| c.totals.raids_suffered).sum()
}

#[test]
fn a_quarrel_ends_in_a_truce() {
    let mut w = rivals(0);
    w.run_until(w.now + 10 * DAY);
    assert!(w.truces().is_empty(), "nothing to make peace about");
    w.map.cfg.diplomacy.ask_percent = 100; // no waiting for a lucky day
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    let end = w.now + 40 * DAY;
    while w.truces().is_empty() && w.now < end {
        w.run_until(w.now + 1000);
        assert!(balanced(&w));
    }
    let t = w.truces();
    assert!(matches!(t[..], [(0, 1, until)] if until > w.now), "{t:?}");
    assert!(raids(&w) == 1 && w.cities[0].truce_with(1, w.now) && w.cities[1].truce_with(0, w.now));
    for c in 0..2 {
        let told = w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::Truce { city, .. } if *city == c)).count();
        assert_eq!(told, 1, "city {c} told of it {told} times");
    }
}

#[test]
fn it_runs_out_when_nobody_renews_it() {
    let mut w = rivals(0);
    w.map.cfg.diplomacy.ask_percent = 0;
    w.act(Act::Truce { a: 1, b: 0 });
    let until = w.truces()[0].2;
    w.run_until(until - DAY);
    assert_eq!(w.truces().len(), 1);
    w.run_until(until + 2 * DAY);
    assert!(w.truces().is_empty());
    assert_eq!(w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::TruceOver { .. })).count(), 2);
}

#[test]
fn renewed_truces_last() {
    let mut w = rivals(0);
    w.map.cfg.diplomacy.ask_percent = 100;
    w.act(Act::Truce { a: 0, b: 1 });
    let first = w.truces()[0].2;
    w.run_until(first + 5 * DAY);
    assert!(w.truces().first().is_some_and(|t| t.2 > first + 5 * DAY), "{:?}", w.truces());
    assert_eq!(w.cities[0].totals.truces, 1, "a renewal is not a new truce");
}

#[test]
fn whoever_breaks_one_is_not_believed_again() {
    let mut w = rivals(0);
    w.map.cfg.diplomacy.ask_percent = 100;
    w.act(Act::Truce { a: 0, b: 1 });
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    assert!(w.truces().is_empty() && w.cities[0].totals.truces_broken == 1);
    let wary = w.map.cfg.diplomacy.wary_days;
    w.run_until(w.now + DAY * (wary - 1));
    assert!(raids(&w) == 1 && w.truces().is_empty() && balanced(&w));
    let news = w.news.as_ref().unwrap();
    assert!(news.iter().any(|n| matches!(n, News::Betrayed { city: 0, with: 1 })));
    assert!(news.iter().any(|n| matches!(n, News::Refused { city: 1, from: 0 })), "envoys were never turned away");
}

/// The raiders left before the envoys got there. They go home unhurt.
#[test]
fn raiders_on_their_way_turn_back() {
    let mut w = rivals(0);
    let people = w.cities[0].population();
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    w.act(Act::Truce { a: 0, b: 1 });
    w.run_until(w.now + 2 * DAY);
    assert_eq!((raids(&w), w.truces().len()), (0, 1));
    assert!(w.cities[0].population() >= people && balanced(&w));
}

#[test]
fn friends_and_the_dead_make_no_truces() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.factions.truncate(1);
    let mut w = World::new(cfg, 3, 1);
    w.act(Act::Truce { a: 0, b: 1 });
    w.act(Act::Truce { a: 0, b: 9999 });
    assert!(w.truces().is_empty());
}

/// Sends envoys from the first city and returns when they left, who went, and how long they walk.
fn send(w: &mut World) -> (u64, Vec<(u32, u32)>, u64) {
    w.act(Act::Envoys { from: 0, to: 1 });
    w.run_until(w.now + 200);
    let m = w.cities[0].mission().expect("nobody went");
    (m.left, m.party.clone(), m.walk)
}

fn slay(w: &mut World, who: (u32, u32)) {
    w.act(Act::Slay { city: 0, soldier: who.0, generation: who.1 });
}

fn trips(w: &mut World, near: (i64, i64)) -> Vec<serde_json::Value> {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots: vec![near], range: 100 })).unwrap();
    v["envoys"].as_array().unwrap().clone()
}

#[test]
fn envoys_walk_there_and_back() {
    let mut w = rivals(0);
    let people = w.cities[0].population();
    let (left, party, walk) = send(&mut w);
    let (home, end) = (w.cities[0].pos, w.cities[1].pos);
    assert_eq!((party.len(), w.cities[0].population()), (2, people), "they still belong to the city");
    assert!(walk > 2000, "too near to tell");
    assert!(trips(&mut w, home).len() == 1 && trips(&mut w, end).is_empty());
    // They can be seen on the way, where neither city is near.
    w.run_until(left + walk / 2);
    let half = ((home.0 + end.0) / 2, (home.1 + end.1) / 2);
    assert_eq!(trips(&mut w, half)[0]["party"].as_array().unwrap().len(), 2);
    w.run_until(left + walk + 200);
    let there = trips(&mut w, end);
    assert_eq!(there[0]["agreed"], true);
    assert!(w.cities[1].truce_with(0, w.now) && w.truces().is_empty(), "nobody at home knows yet");
    w.run_until(left + 2 * walk + 1000);
    assert!(w.truces().len() == 1 && w.cities[0].mission().is_none() && balanced(&w));
}

#[test]
fn one_survivor_is_enough_but_none_is_not() {
    let mut w = rivals(0);
    let (left, party, walk) = send(&mut w);
    slay(&mut w, party[0]);
    w.run_until(left + 2 * walk + 1000);
    assert!(w.truces().len() == 1 && balanced(&w));

    // Killed on the way there: the other side never hears of it.
    let mut w = rivals(0);
    let (left, party, walk) = send(&mut w);
    party.iter().for_each(|p| slay(&mut w, *p));
    w.run_until(left + 2 * walk + 1000);
    assert!(!w.cities[1].truce_with(0, w.now) && w.cities[0].mission().is_none() && balanced(&w));

    // Killed on the way home: their own side never does.
    let mut w = rivals(0);
    let (left, party, walk) = send(&mut w);
    w.run_until(left + walk + 700);
    party.iter().for_each(|p| slay(&mut w, *p));
    w.run_until(left + 2 * walk + 1000);
    assert!(!w.cities[0].truce_with(1, w.now) && w.truces().is_empty() && balanced(&w));
}

#[test]
fn a_truce_nobody_heard_of_does_not_last() {
    let mut w = rivals(0);
    let (left, party, walk) = send(&mut w);
    w.run_until(left + walk + 700);
    assert!(w.cities[1].truce_with(0, w.now), "they were turned away");
    party.iter().for_each(|p| slay(&mut w, *p));
    w.run_until(left + 2 * walk + 1000);
    assert!(!w.cities[1].truce_with(0, w.now) && !w.cities[0].truce_with(1, w.now), "one side still believes in it");
    // So raiders do not turn round at the gate.
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    w.run_until(w.now + 2 * DAY);
    assert!(raids(&w) == 1 && balanced(&w));
}

#[test]
fn losing_the_news_of_a_renewal_leaves_the_old_truce() {
    let mut w = rivals(0);
    w.act(Act::Truce { a: 0, b: 1 });
    let old = w.truces()[0].2;
    let (left, party, walk) = send(&mut w);
    w.run_until(left + walk + 700);
    let until = |w: &World, c: usize| w.cities[c].truces(w.now).next().map(|d| d.until);
    assert!(until(&w, 1) > Some(old), "it was not renewed");
    party.iter().for_each(|p| slay(&mut w, *p));
    w.run_until(left + 2 * walk + 1000);
    assert!(w.now < old);
    assert_eq!((until(&w, 0), until(&w, 1)), (Some(old), Some(old)));
}

#[test]
fn losses_at_home_do_not_reach_the_envoys() {
    let mut w = rivals(0);
    let (_, party, _) = send(&mut w);
    let people = w.cities[0].population();
    w.act(Act::Borrow { city: 0, count: people - 4 });
    assert_eq!(w.cities[0].population(), 4);
    let home = w.cities[0].pos;
    assert_eq!(trips(&mut w, home)[0]["party"].as_array().unwrap().len(), party.len());
}

#[test]
fn envoys_who_are_turned_away_come_home() {
    let mut w = rivals(100);
    w.map.cfg.diplomacy.least_percent = 0;
    w.map.cfg.diplomacy.worn_percent = 0;
    let people = w.cities[0].population();
    let (left, _, walk) = send(&mut w);
    let end = w.cities[1].pos;
    w.run_until(left + walk + 200);
    assert_eq!(trips(&mut w, end)[0]["agreed"], false);
    w.run_until(left + 2 * walk + 1000);
    assert!(w.truces().is_empty() && w.cities[0].mission().is_none() && w.cities[0].population() >= people - 2);
}

#[test]
fn missions_survive_saving() {
    let mut w = rivals(0);
    let (left, _, walk) = send(&mut w);
    let bytes = w.save().unwrap();
    let mut again = World::load(w.map.cfg.clone(), &bytes, 1).unwrap();
    for w in [&mut w, &mut again] {
        w.run_until(left + 2 * walk + 1000);
    }
    assert!(w.truces().len() == 1 && w.fingerprint() == again.fingerprint());
}

/// Whole worlds: truces happen, some are broken, there is still war, and
/// nobody raids a city it has a truce with.
#[test]
fn worlds_have_both_war_and_peace() {
    let (mut made, mut broken, mut sent) = (0, 0, 0);
    for seed in 500..512 {
        let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, 4);
        w.news = Some(Vec::new());
        for day in 1..=200 {
            let held = w.truces();
            w.run_until(day * DAY);
            let news = w.news.replace(Vec::new()).unwrap();
            for n in &news {
                let News::Raid { city, from: Some(from), .. } = n else { continue };
                let pair = (*city.min(from), *city.max(from));
                let ended = news.iter().any(|n| matches!(n, News::Betrayed { city: a, with: b } | News::TruceOver { city: a, with: b }
                    if (*a.min(b), *a.max(b)) == pair));
                assert!(ended || !held.iter().any(|t| (t.0, t.1) == pair), "seed {seed}, day {day}: {pair:?} fought during a truce");
            }
        }
        assert!(balanced(&w), "seed {seed}");
        for c in &w.cities {
            (made, broken, sent) = (made + c.totals.truces, broken + c.totals.truces_broken, sent + c.totals.raids_sent);
        }
    }
    println!("{} truces, {broken} broken, {sent} raids", made / 2);
    assert!(made / 2 > 20 && broken > 0 && sent > 100, "{made} {broken} {sent}");
}

#[test]
fn truces_survive_saving_and_old_saves_still_load() {
    let mut w = rivals(0);
    w.act(Act::Truce { a: 0, b: 1 });
    let bytes = w.save().unwrap();
    let mut again = World::load(w.map.cfg.clone(), &bytes, 1).unwrap();
    assert_eq!(again.truces(), w.truces());
    let end = w.now + 30 * DAY;
    w.run_until(end);
    again.run_until(end);
    assert_eq!(w.fingerprint(), again.fingerprint());

    let mut old: serde_json::Value = serde_json::from_slice(&bytes).unwrap();
    for c in old["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("dealings").unwrap();
        c.as_object_mut().unwrap().remove("mission").unwrap();
        c["jobs"].as_array_mut().unwrap().pop();
        for k in ["truces", "truces_broken"] {
            c["totals"].as_object_mut().unwrap().remove(k).unwrap();
        }
    }
    let mut old = World::load(w.map.cfg.clone(), &serde_json::to_vec(&old).unwrap(), 1).unwrap();
    assert!(old.truces().is_empty());
    old.run_until(old.now + 5 * DAY);
    assert!(balanced(&old));
}

/// Raiders whose city never heard of a truce do not turn back. In older saves
/// the other side may still believe in one.
#[test]
fn a_truce_only_one_side_knows_of_stops_nobody() {
    let mut w = rivals(0);
    let (left, _, walk) = send(&mut w);
    w.run_until(left + walk + 700);
    let mut old: serde_json::Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    old["cities"][0]["mission"] = serde_json::Value::Null;
    let mut w = World::load(w.map.cfg.clone(), &serde_json::to_vec(&old).unwrap(), 1).unwrap();
    w.map.cfg.diplomacy.ask_percent = 0; // no new peace right after the raid
    w.run_until(left + 2 * walk + 1000);
    assert!(w.cities[1].truce_with(0, w.now) && !w.cities[0].truce_with(1, w.now));
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    w.run_until(w.now + 2 * DAY);
    assert!(raids(&w) == 1 && !w.cities[1].truce_with(0, w.now) && balanced(&w));
}
