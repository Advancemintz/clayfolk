//! A day without work after a loss.
use clay_core::game::{Act, Ask};
use clay_core::{BLOCK, Config, World};

const DAY: u64 = 24_000;

fn city() -> World {
    let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    cfg.world.starting_camps = 1;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    let mut w = World::new(cfg, 5, 1);
    w.act(Act::Expand { city: 0, districts: 1 });
    w.act(Act::Give { city: 0, pieces: 300 * BLOCK });
    w.run_until(3 * DAY);
    w
}

/// How many are out working at this moment, building or anything else.
fn busy(w: &mut World) -> (usize, usize) {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    let jobs: Vec<u64> = v["cities"][0]["soldiers"].as_array().unwrap().iter().map(|s| s[2].as_u64().unwrap()).collect();
    let build = jobs.iter().filter(|&&j| j == BUILD).count();
    (build, jobs.iter().filter(|&&j| j != REST && j != BUILD).count())
}

const REST: u64 = clay_core::city::Job::Rest as u64;
const BUILD: u64 = clay_core::city::Job::Build as u64;

#[test]
fn nobody_starts_on_anything_on_a_quiet_day() {
    let (mut usual, mut quiet) = (city(), city());
    quiet.act(Act::Quiet { city: 0, day: 3 });
    let noon = 3 * DAY + 9000;
    usual.run_until(noon);
    quiet.run_until(noon);
    let (a, b) = (busy(&mut usual), busy(&mut quiet));
    println!("out at work: {a:?} on a usual day and {b:?} on a quiet one");
    assert!(a.0 + a.1 > 20, "nobody works anyway: {a:?}");
    assert_eq!(b, (0, 0), "they work on a quiet day");
    // The next day is like any other.
    quiet.run_until(noon + DAY);
    let c = busy(&mut quiet);
    assert!(c.0 + c.1 > 20, "they never began again: {c:?}");
    assert_eq!(quiet.ledger().implied_start(), quiet.starting_clay(), "clay went missing");
}

#[test]
fn broken_houses_are_mended_all_the_same() {
    let mut w = city();
    w.act(Act::Quiet { city: 0, day: 3 });
    w.act(Act::Damage { city: 0, pieces: 40 * 64 });
    w.run_until(3 * DAY + 1500);
    let early = busy(&mut w);
    // By now everyone is home from what they began the day before.
    w.run_until(3 * DAY + 9000);
    let late = busy(&mut w);
    assert!(early.0 > 0 && late == (0, 0), "building and other work: {early:?}, and {late:?} later");
    assert_eq!(w.ledger().implied_start(), w.starting_clay(), "clay went missing");
}
