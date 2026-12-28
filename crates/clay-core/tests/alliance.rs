//! Allies: how rivals become some, and what they do for each other.
use clay_core::city::campaign::Goal;
use clay_core::city::siege::Way;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::world::distance;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Three rivals of 40 with nothing else going on. The second and third live near enough to help each other.
fn three(seed: u64, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 3;
    cfg.world.camp_soldiers = 40;
    cfg.world.starter_pieces = 80 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.letters.run_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 0, 1_000_000);
    }
    edit(&mut cfg);
    let mut w = (seed * 1000..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| {
        let c = &w.cities;
        let far = |a: usize, b: usize| distance(c[a].pos, c[b].pos);
        c[0].faction != c[1].faction && c[1].faction != c[2].faction && c[0].faction != c[2].faction && far(1, 2) < far(0, 1).min(1400)
    }).unwrap();
    w.news = Some(Vec::new());
    w.run_until(3 * DAY);
    for city in 0..3 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w
}

fn count(w: &World, f: impl Fn(&News) -> bool) -> usize {
    w.news.as_ref().unwrap().iter().filter(|n| f(n)).count()
}

/// Runs until something happened, and checks the clay all the way.
fn until(w: &mut World, days: u64, f: impl Fn(&World) -> bool) -> bool {
    for _ in 0..days * 48 {
        if f(w) {
            return true;
        }
        w.run_until(w.now + DAY / 48);
        assert!(balanced(w));
    }
    f(w)
}

fn attack(w: &mut World, goal: Option<Goal>) {
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal });
}

fn helping(w: &World) -> bool {
    w.cities[2].aid().sent.as_ref().is_some_and(|s| s.there)
}

fn fought(w: &World) -> bool {
    w.cities[1].totals.raids_suffered > 0
}

#[test]
fn a_truce_kept_long_enough_becomes_an_alliance() {
    let mut w = three(1, |c| c.diplomacy.least_percent = 100);
    w.act(Act::Truce { a: 1, b: 2 });
    let renewals = w.map.cfg.alliances.renewals;
    for i in 1..=renewals {
        assert!(!w.allied(1, 2), "allies after {} renewals", i - 1);
        w.act(Act::Envoys { from: 1, to: 2 });
        assert!(until(&mut w, 1, |w| w.cities[1].mission().is_some()));
        assert!(until(&mut w, 4, |w| w.cities[1].mission().is_none()));
    }
    assert!(w.allied(1, 2) && w.truces().len() == 1);
    assert!(w.truces()[0].2 > w.now + (w.map.cfg.alliances.days - 4) * DAY, "it does not last longer");
    for c in [1, 2] {
        assert_eq!(count(&w, |n| matches!(n, News::Allied { city, .. } if *city == c)), 1);
        assert_eq!((w.cities[c as usize].totals.truces, w.cities[c as usize].totals.alliances), (1, 1));
    }
    // Nobody renews it, so it ends like a truce, and what comes after starts from the beginning.
    let end = w.truces()[0].2;
    w.run_until(end + 2 * DAY);
    assert!(!w.allied(1, 2) && w.truces().is_empty());
    assert_eq!(count(&w, |n| matches!(n, News::AllianceOver { .. })), 2);
    assert_eq!(count(&w, |n| matches!(n, News::TruceOver { .. })), 0);
    w.act(Act::Truce { a: 1, b: 2 });
    assert!(!w.allied(1, 2) && w.truces().len() == 1);
}

#[test]
fn an_alliance_nobody_heard_of_is_still_a_truce() {
    let mut w = three(1, |c| {
        c.diplomacy.least_percent = 100;
        c.alliances.renewals = 1;
    });
    w.act(Act::Truce { a: 1, b: 2 });
    let old = w.truces()[0].2;
    w.act(Act::Envoys { from: 1, to: 2 });
    assert!(until(&mut w, 1, |w| w.cities[1].mission().is_some()));
    let m = w.cities[1].mission().unwrap().clone();
    w.run_until(m.left + m.walk + m.stay);
    assert!(w.cities[2].allied_with(1, w.now) && !w.allied(1, 2));
    for (soldier, generation) in m.party {
        w.act(Act::Slay { city: 1, soldier, generation });
    }
    w.run_until(m.left + 2 * m.walk + m.stay + 1000);
    assert!(!w.cities[2].allied_with(1, w.now), "one side still counts on it");
    assert_eq!(w.truces(), [(1, 2, old)]);
}

#[test]
fn allies_come_and_go_home_again() {
    let mut w = three(2, |_| {});
    w.act(Act::Ally { a: 1, b: 2 });
    let people = w.cities[2].population();
    attack(&mut w, Some(Goal::Rule));
    assert!(until(&mut w, 1, |w| w.cities[2].aid().sent.is_some()), "nobody sets out");
    let sent = w.cities[2].aid().sent.clone().unwrap();
    assert!(sent.trip.to == 1 && sent.against == 0 && sent.trip.party.len() > 1);
    assert_eq!(w.cities[2].population(), people, "they still belong to their own city");
    // They can be seen on the way.
    let (a, b) = (w.cities[2].pos, w.cities[1].pos);
    w.run_until(sent.trip.left + sent.trip.walk / 2);
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots: vec![((a.0 + b.0) / 2, (a.1 + b.1) / 2)], range: 60 })).unwrap();
    assert!(v["envoys"].as_array().unwrap().iter().any(|t| t["what"] == "aid" && t["city"] == 2 && t["to"] == 1), "{}", v["envoys"]);
    assert_eq!(v["truces"][0][3], true);
    w.news = Some(Vec::new()); // the view took it
    assert!(until(&mut w, 2, helping), "they never got there");
    w.run_until(w.now + 200);
    assert_eq!(count(&w, |n| matches!(n, News::Helped { city: 1, from: 2, people } if *people == sent.trip.party.len() as i64)), 1);
    w.run_until(sent.trip.home_at() + 1000);
    assert!(w.cities[2].aid().sent.is_none() && balanced(&w));
    // Together they are too many for so few, who leave again.
    assert!(fought(&w) || w.cities[1].totals.faced_down == 1);
    assert!(w.cities[2].population() >= people - w.cities[2].totals.rescuers_fallen as i64, "some got lost");
}

/// Of many fights, allies win more, some of them fall, and they hold it against whoever did it.
#[test]
fn it_is_worth_having_allies() {
    let (mut held, mut fell, mut came) = ([0, 0], 0, 0);
    for seed in 0..60 {
        for (i, ally) in [false, true].into_iter().enumerate() {
            let mut w = three(seed, |c| c.alliances.aid_percent = 30);
            w.act(Act::Join { city: 0, count: 10 });
            if ally {
                w.act(Act::Ally { a: 1, b: 2 });
            }
            attack(&mut w, Some(Goal::Rule));
            until(&mut w, 4, |w| fought(w) || w.cities[1].totals.faced_down > 0);
            w.run_until(w.now + 300);
            held[i] += (count(&w, |n| matches!(n, News::Raid { city: 1, won: false, .. } | News::Withdrew { city: 1, .. })) > 0) as i32;
            came += w.cities[2].totals.rescues;
            let lost = w.cities[2].totals.rescuers_fallen;
            fell += lost;
            assert!(ally || lost == 0 && w.cities[2].totals.rescues == 0);
            assert!(balanced(&w));
        }
    }
    println!("held {held:?}, {came} came, {fell} fell");
    assert!(came > 40 && fell > 20 && held[1] > held[0] + 5, "held {held:?}, {came} came, {fell} fell");
}

#[test]
fn nobody_comes_against_a_trick_or_a_friend() {
    // Some look at the city and go home again.
    let came = |w: &World| fought(w) || w.cities[1].totals.faced_down > 0;
    // Nobody saw them coming.
    let mut w = three(2, |_| {});
    w.act(Act::Ally { a: 1, b: 2 });
    attack(&mut w, None);
    until(&mut w, 3, came);
    assert!(came(&w) && w.cities[2].totals.rescues == 0);
    // They have a truce with the attackers.
    let mut w = three(2, |_| {});
    w.act(Act::Ally { a: 1, b: 2 });
    w.act(Act::Truce { a: 0, b: 2 });
    attack(&mut w, Some(Goal::Rule));
    until(&mut w, 3, came);
    assert!(came(&w) && w.cities[2].totals.rescues == 0);
    // Or only a truce with those who need help.
    let mut w = three(2, |_| {});
    w.act(Act::Truce { a: 1, b: 2 });
    attack(&mut w, Some(Goal::Rule));
    until(&mut w, 3, came);
    assert!(came(&w) && w.cities[2].totals.rescues == 0);
}

/// Whoever plans a war hears of the allies first.
#[test]
fn scouts_count_the_allies_too() {
    let seen = |ally: bool| {
        let mut w = three(2, |_| {});
        if ally {
            w.act(Act::Ally { a: 1, b: 2 });
        }
        w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 5 });
        w.run_until(w.now + 200);
        w.cities[0].campaign().unwrap().seen
    };
    assert!(seen(true) >= seen(false) + 5, "{} and {}", seen(false), seen(true));
}

/// Players may stop those who come to help, and a city may lose its home while they are out.
#[test]
fn helpers_can_be_stopped() {
    let mut w = three(2, |_| {});
    w.act(Act::Ally { a: 1, b: 2 });
    attack(&mut w, Some(Goal::Rule));
    until(&mut w, 1, |w| w.cities[2].aid().sent.is_some());
    let sent = w.cities[2].aid().sent.clone().unwrap();
    for &(soldier, generation) in &sent.trip.party {
        w.act(Act::Slay { city: 2, soldier, generation });
    }
    w.run_until(sent.trip.home_at() + 1000);
    assert_eq!(count(&w, |n| matches!(n, News::Helped { .. })), 0);
    assert!(w.cities[2].aid().sent.is_none() && balanced(&w));
}

/// What the command to try it out does, even with too few people.
#[test]
fn help_can_be_sent_for() {
    let mut w = three(2, |c| c.world.camp_soldiers = 8);
    w.act(Act::Rescue { from: 2, to: 1 });
    assert!(w.allied(1, 2) && until(&mut w, 2, helping));
    w.run_until(w.now + 200);
    assert!(count(&w, |n| matches!(n, News::Helped { city: 1, from: 2, .. })) == 1 && balanced(&w));
}

#[test]
fn it_all_survives_saving_and_old_saves_still_load() {
    for there in [false, true] {
        let mut w = three(2, |_| {});
        w.act(Act::Ally { a: 1, b: 2 });
        attack(&mut w, Some(Goal::Rule));
        assert!(until(&mut w, 3, |w| if there { helping(w) } else { w.cities[2].aid().sent.is_some() }));
        let mut again = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
        assert!(again.allied(1, 2));
        let end = w.now + 5 * DAY;
        w.run_until(end);
        again.run_until(end);
        assert!(w.fingerprint() == again.fingerprint() && balanced(&w));
    }
    let mut w = three(2, |_| {});
    w.act(Act::Truce { a: 1, b: 2 });
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("aid").unwrap();
        c["jobs"].as_array_mut().unwrap().truncate(13);
        for d in c["dealings"].as_array_mut().unwrap() {
            d.as_object_mut().unwrap().remove("ally").unwrap();
            d.as_object_mut().unwrap().remove("renewals").unwrap();
        }
    }
    let mut old = World::load(w.map.cfg.clone(), v.to_string().as_bytes(), 1).unwrap();
    assert!(old.truces().len() == 1 && !old.allied(1, 2));
    old.run_until(old.now + 5 * DAY);
    assert!(balanced(&old));
}

/// Whole worlds, left alone.
#[test]
fn worlds_have_alliances_and_the_same_ones_on_any_number_of_threads() {
    let run = |seed, threads| {
        let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, threads);
        w.parallel_events = 1;
        w.run_until(250 * DAY);
        assert!(balanced(&w), "seed {seed}");
        w
    };
    let worlds: Vec<World> = std::thread::scope(|s| (600..606).map(|seed| s.spawn(move || run(seed, 1))).collect::<Vec<_>>().into_iter().map(|h| h.join().unwrap()).collect());
    let sum = |f: fn(&clay_core::city::Totals) -> u32| worlds.iter().flat_map(|w| &w.cities).map(|c| f(&c.totals)).sum::<u32>();
    // How often they need help is up to luck.
    assert!(sum(|t| t.alliances) / 2 >= 12, "{}", sum(|t| t.alliances) / 2);
    assert_eq!(run(600, 4).fingerprint(), worlds[0].fingerprint());
}
