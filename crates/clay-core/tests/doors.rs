//! Seeps, where strays come up, and the breach at the bottom of a city's mine.
use clay_core::city::goods::Good;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::settings::Settings;
use clay_core::world::{Land, distance};
use clay_core::{BLOCK, Config, World};

const DAY: u64 = 24_000;
const BALANCE: &str = include_str!("../../../config/balance.toml");

fn cfg() -> Config {
    Config::parse(BALANCE).unwrap()
}

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

fn seeps_seen(w: &mut World) -> Vec<(u32, i64, i64)> {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots: vec![], range: 0 })).unwrap();
    v["seeps"].as_array().unwrap().iter().map(|s| (s[0].as_u64().unwrap() as u32, s[1].as_i64().unwrap(), s[2].as_i64().unwrap())).collect()
}

/// One near the middle, about one to a square, none close together, and the same for the same seed.
#[test]
fn every_map_has_seeps_and_one_is_near_the_start() {
    for seed in 0..40 {
        let w = World::new(cfg(), seed, 1);
        let (d, size) = (w.map.cfg.doors.clone(), w.map.cfg.world.size);
        let (s, mid) = (&w.map.seeps, (size / 2, size / 2));
        let first = distance(s[0], mid);
        assert!(first <= d.first_within && first >= d.first_within / 4, "seed {seed}: the first is {first} from the middle");
        let squares = (size / d.spacing).pow(2) as usize;
        assert!(s.len() > squares * 9 / 10 && s.len() <= squares + 1, "seed {seed}: {} seeps for {squares} squares", s.len());
        for (i, a) in s.iter().enumerate() {
            assert!((0..size).contains(&a.0) && (0..size).contains(&a.1));
            for b in &s[..i] {
                assert!(distance(*a, *b) >= d.spacing / 4, "seed {seed}: {a:?} and {b:?}");
            }
        }
        assert_eq!(*s, World::new(cfg(), seed, 4).map.seeps);
    }
    assert_ne!(World::new(cfg(), 1, 1).map.seeps, World::new(cfg(), 2, 1).map.seeps);
    let mut none = cfg();
    none.doors.spacing = 0;
    assert!(World::new(none, 1, 1).map.seeps.is_empty());
}

/// Never in the sea.
#[test]
fn seeps_are_on_land() {
    // The western half is water, and a strip through the middle.
    let side = 40;
    let dry = (0..side * side).map(|i| i % side >= side / 2 && i / side != side / 2).collect::<Vec<_>>();
    for seed in 0..10 {
        let w = World::on_land(cfg(), seed, 1, Some(Land { side, dry: dry.clone() }));
        assert!(w.map.seeps.len() > 10 && w.map.seeps.iter().all(|p| w.map.is_land(*p)), "seed {seed}: {:?}", w.map.seeps);
    }
}

/// Most new strays near a seep start at it. With no seeps open they turn up anywhere, as they used to.
#[test]
fn strays_come_up_at_seeps() {
    let quiet = |seeps: i64| {
        let mut c = cfg();
        // Nobody moves, joins or dies, so they are still where they came up.
        (c.strays.walk, c.strays.notice, c.strays.hunted_percent, c.strays.patience_steps, c.strays.found_percent) = (0, -1, 0, 1000, 0);
        c.strays.packs_per_day = 40;
        let mut w = World::new(c, 7, 1);
        w.act(Act::Settings(Settings { seeps, ..Settings::default() }));
        w
    };
    let mut w = quiet(100);
    w.run_until(4 * DAY);
    let (d, seeps) = (w.map.cfg.doors.clone(), w.map.seeps.clone());
    let at = w.strays.bands.iter().filter(|b| seeps.contains(&b.pos)).count();
    let all = w.strays.bands.len();
    println!("{at} of {all} bands came up at a seep");
    assert!(all >= 100 && at * 100 >= all * 50 && at < all, "{at} of {all}");
    // Only seeps near explored land, and the one near the start is among them.
    let (mid, far) = (w.map.cfg.world.size / 2, w.map.cfg.world.explored_start * 3 / 2 + d.stray_range);
    assert!(w.strays.bands.iter().all(|b| distance(b.pos, (mid, mid)) <= far));
    assert!(w.strays.bands.iter().any(|b| b.pos == seeps[0]) && balanced(&w));

    let mut w = quiet(0);
    w.run_until(4 * DAY);
    assert!(seeps_seen(&mut w).is_empty());
    assert!(w.strays.bands.len() >= 100 && w.strays.bands.iter().all(|b| !seeps.contains(&b.pos)));
}

/// Whoever runs the world may have fewer. The one near the start stays, unless there are to be none.
#[test]
fn the_world_can_have_fewer_seeps() {
    let mut w = World::new(cfg(), 3, 1);
    let all = seeps_seen(&mut w);
    assert_eq!(all.len(), w.map.seeps.len());
    assert!(all.iter().enumerate().all(|(i, s)| s.0 == i as u32 && (s.1, s.2) == w.map.seeps[i]));
    w.act(Act::Settings(Settings { seeps: 40, ..Settings::default() }));
    let few = seeps_seen(&mut w);
    assert!(few.len() * 4 < all.len() * 3 && few.len() * 5 > all.len() && few[0] == all[0], "{} of {}", few.len(), all.len());
    assert!(few.iter().all(|s| all.contains(s)));
    w.act(Act::Settings(Settings { seeps: 0, ..Settings::default() }));
    assert!(seeps_seen(&mut w).is_empty());
}

/// A world saved before there were seeps gets the ones its seed would have given it, and keeps them.
#[test]
fn old_worlds_get_their_seeps() {
    let mut w = World::new(cfg(), 11, 1);
    w.run_until(3 * DAY);
    let saved = w.save().unwrap();
    let mut old: serde_json::Value = serde_json::from_slice(&saved).unwrap();
    assert!(old.as_object_mut().unwrap().remove("seeps").is_some());
    for c in old["cities"].as_array_mut().unwrap() {
        let m = c["mine"].as_object_mut().unwrap();
        assert!(m.remove("below").is_some() && m.remove("breach").is_some());
    }
    let mut again = World::load(cfg(), &serde_json::to_vec(&old).unwrap(), 1).unwrap();
    assert_eq!(again.map.seeps, w.map.seeps);
    // Other numbers for seeps later do not move those that a world has.
    let mut other = cfg();
    other.doors.spacing = 700;
    assert_eq!(World::load(other, &saved, 1).unwrap().map.seeps, w.map.seeps);
    w.run_until(8 * DAY);
    again.run_until(8 * DAY);
    assert!(w.fingerprint() == again.fingerprint() && balanced(&again));
}

fn city(threads: usize, change: impl Fn(&mut Config)) -> World {
    let mut c = cfg();
    c.strays.packs_per_day = 0;
    c.predators.night_percent = [0; 5];
    c.predators.trip_ppm = 0;
    c.predators.per_100_blocks_ppm = 0;
    c.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    // Faster than usual, so that one gets there.
    let m = &mut c.mines;
    (m.people_per_miner, m.trip_ticks, m.find, m.layers) = (25, 1600, 2, [0, 30, 90]);
    (c.doors.breach_trips, c.doors.breach_stage) = (60, 1);
    change(&mut c);
    let mut w = World::new(c, 5, threads);
    w.news = Some(Vec::new());
    w.act(Act::Give { city: 0, pieces: 60 * BLOCK });
    w
}

/// Below iron they dig on, break through once, and bring up a little umber from then on. None of it is clay.
#[test]
fn a_mine_breaks_through_below_iron() {
    let mut w = city(1, |_| {});
    let (mut breaches, mut day, mut below_before_iron) = (0, 0, false);
    while w.now < 300 * DAY {
        w.run_until(w.now + 1000);
        for n in w.news.as_mut().unwrap().drain(..) {
            if let News::Breach { city: 0 } = n {
                (breaches, day) = (breaches + 1, w.now / DAY);
            }
        }
        let m = *w.cities[0].mine();
        below_before_iron |= m.below > 0 && (m.pick < 3 || m.depth < w.map.cfg.mines.layers[2]);
        assert!(m.breach == (m.below >= 60) && m.below <= 60 && balanced(&w), "{m:?}");
        assert!(m.breach || w.cities[0].goods.count(Good::Umber) == 0);
    }
    println!("broke through on day {day}");
    let (c, keep) = (&w.cities[0], w.map.cfg.doors.umber_keep);
    assert!(breaches == 1 && !below_before_iron, "{breaches} breaches");
    // It built a kiln with some of it, and the mine made up for that. Whoever was on the way down when there was enough still brings theirs.
    let umber = c.goods.count(Good::Umber);
    assert!(umber >= keep && umber <= keep + 2 && c.kiln.is_some(), "{umber} umber");
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    assert!(v["cities"][0]["mine"]["breach"] == true && v["cities"][0]["goods"][Good::Umber as usize] == umber);
}

/// Small places stop at iron, and so does everybody in a world without seeps.
#[test]
fn only_those_big_enough_dig_on() {
    for (what, change) in [("stage", (|c: &mut Config| c.doors.breach_stage = 5) as fn(&mut Config)), ("no seeps", |c: &mut Config| c.doors.spacing = 0)] {
        let mut w = city(1, change);
        w.run_until(200 * DAY);
        let m = *w.cities[0].mine();
        assert!(m.pick == 3 && m.below == 0 && !m.breach, "{what}: {m:?}");
        assert!(w.news.as_ref().unwrap().iter().all(|n| !matches!(n, News::Breach { .. })));
    }
}

/// For trying things out, and the same on any number of threads and after a save.
#[test]
fn a_breach_can_be_granted_and_saved() {
    let run = |threads: usize| {
        let mut w = city(threads, |c| c.doors.breach_trips = 100_000);
        w.run_until(5 * DAY);
        w.act(Act::Breach { city: 0 });
        w.act(Act::Breach { city: 0 });
        let news = w.news.as_mut().unwrap().drain(..).filter(|n| matches!(n, News::Breach { city: 0 })).count();
        assert!(news == 1 && w.cities[0].mine().breach && w.cities[0].mine().pick == 3);
        w.run_until(40 * DAY);
        w
    };
    let w = run(1);
    assert!(w.cities[0].goods.count(Good::Umber) > 2 && balanced(&w));
    assert_eq!(w.fingerprint(), run(4).fingerprint());
    let mut a = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
    let mut b = run(1);
    a.run_until(60 * DAY);
    b.run_until(60 * DAY);
    assert!(a.cities[0].mine().breach && a.fingerprint() == b.fingerprint());
}

/// The world below is the same game with other numbers: a smaller map, no seeps and no mines that break through.
#[test]
fn the_world_below_has_numbers_of_its_own() {
    let (above, below) = (Config::parse(BALANCE).unwrap(), Config::parse_below(BALANCE).unwrap());
    assert_eq!((above.world.size, below.world.size), (10000, 2500));
    assert!(above.doors.spacing > 0 && below.doors.spacing == 0 && below.doors.breach_stage == 5);
    // What it does not mention stays as it is above.
    assert_eq!((above.world.day_ticks, above.stages.soldiers, above.factions.len()), (below.world.day_ticks, below.stages.soldiers, below.factions.len()));
    assert!(Config::parse_below(&format!("below = 3\n{BALANCE}")).is_err() && Config::parse(&format!("below = 3\n{BALANCE}")).is_err());
    // A file without the section is the same above and below.
    let plain = BALANCE.split_once("[below.world]").unwrap().0;
    assert_eq!(Config::parse_below(plain).unwrap().world.size, 10000);
    // Something it does not know is still a mistake.
    assert!(Config::parse_below(&format!("{BALANCE}\n[below.clay]\nno_such_thing = 1\n")).is_err());

    let run = |threads| {
        let mut w = World::new(Config::parse_below(BALANCE).unwrap(), 11, threads);
        w.run_until(30 * 24_000);
        assert!(balanced(&w), "clay was lost below");
        assert!(seeps_seen(&mut w).is_empty(), "there are seeps below");
        assert!(w.cities.iter().filter(|c| c.collapsed_at.is_none()).count() >= 3, "nobody lives below");
        w.save().unwrap()
    };
    assert!(run(1) == run(4), "the world below is not the same on 1 and 4 threads");
}

#[test]
fn a_town_takes_its_sisters_word_for_a_giant() {
    let mut w = World::new(Config::parse_below(BALANCE).unwrap(), 5, 1);
    w.act(Act::Heard { city: 0, player: "p".into(), trust: 55 });
    let r = &w.cities[0].relations[0];
    assert_eq!((r.player.as_str(), r.trust), ("p", 55));
    assert!(r.alarm_until <= w.now, "someone they were told about caused a panic");
    // Later word replaces earlier word, and it is kept within what trust can be.
    w.act(Act::Heard { city: 0, player: "p".into(), trust: -400 });
    assert_eq!((w.cities[0].relations.len(), w.cities[0].relations[0].trust), (1, -100));
    // A town that is gone hears nothing, and nothing breaks.
    w.act(Act::Heard { city: 999, player: "p".into(), trust: 5 });
    assert_eq!(w.ledger().implied_start(), w.starting_clay());
}
