//! People who are called away from their work for a moment.
use clay_core::game::{Act, Ask};
use clay_core::{Config, World};

const DAY: u64 = 24_000;
/// As the game is told.
const CALLED: u64 = u32::MAX as u64 - 9;

fn world(threads: usize) -> World {
    let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    cfg.world.camp_soldiers = 14;
    World::new(cfg, 5, threads)
}

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Who was called, and until when.
fn called(w: &mut World) -> Vec<(u64, u64, u64)> {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    v["cities"][0]["soldiers"].as_array().unwrap().iter().map(|s| (0..8).map(|k| s[k].as_u64().unwrap()).collect::<Vec<_>>())
        .filter(|s| s[2] == 1 && s[3] == CALLED).map(|s| (s[0], s[1], s[6])).collect()
}

#[test]
fn they_come_stay_and_go_back_to_work() {
    let mut w = world(1);
    w.run_until(3 * DAY + 13_000); // all at home
    w.act(Act::Call { city: 0, count: 5, ticks: 100 });
    let first = called(&mut w);
    assert!(first.len() == 5 && first.iter().all(|c| c.2 == w.now + 100), "{first:?}");
    // Called again, the same ones stay for longer.
    w.run_until(w.now + 60);
    w.act(Act::Call { city: 0, count: 5, ticks: 100 });
    w.run_until(w.now + 90);
    let same = |w: &mut World| called(w).iter().zip(&first).filter(|(a, b)| (a.0, a.1) == (b.0, b.1)).count();
    assert_eq!(same(&mut w), 5);
    // One dies, and somebody takes their place.
    w.act(Act::Slay { city: 0, soldier: first[2].0 as u32, generation: first[2].1 as u32 });
    assert_eq!(called(&mut w).len(), 4);
    w.act(Act::Call { city: 0, count: 5, ticks: 100 });
    assert_eq!(called(&mut w).len(), 5);
    assert!(balanced(&w));
    w.run_until(w.now + 101);
    assert!(called(&mut w).is_empty(), "nobody called again, and they are still there");
    w.run_until(5 * DAY + 6_000);
    assert!(called(&mut w).is_empty() && balanced(&w));
}

/// Whoever is interrupted hands back their clay, and nothing depends on threads.
#[test]
fn nothing_is_lost_on_a_working_day() {
    let run = |threads| {
        let mut w = world(threads);
        for day in 2..12 {
            for t in (0..12_000).step_by(400) {
                w.run_until(day * DAY + t);
                w.act(Act::Call { city: 0, count: 8, ticks: 300 });
                assert!(called(&mut w).len() <= 8 && balanced(&w), "day {day}, {t}");
                if t == 4000 {
                    let bytes = w.save().unwrap();
                    w = World::load(Config::parse(include_str!("../../../config/balance.toml")).unwrap(), &bytes, threads).unwrap();
                }
            }
        }
        w.act(Act::Call { city: 99, count: 8, ticks: 300 });
        w.run_until(30 * DAY);
        w.save().unwrap()
    };
    let one = run(1);
    assert!(one == run(4) && one == run(8), "threads matter");
}
