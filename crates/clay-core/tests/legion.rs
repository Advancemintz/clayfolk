//! Kiln parties: the Legion of the land below comes up at a seep, once a player has beaten a boss down there, to
//! take a town and bake its people.
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::settings::Settings;
use clay_core::world::distance;
use clay_core::{BLOCK, Config, World};

const DAY: u64 = 24_000;
const BALANCE: &str = include_str!("../../../config/balance.toml");

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// A world with a few camps and nothing else to disturb them, in which this many bosses have fallen.
fn world(seed: u64, threads: usize, acts: i64, change: impl Fn(&mut Config)) -> World {
    let mut c = Config::parse(BALANCE).unwrap();
    c.strays.packs_per_day = 0;
    c.predators.night_percent = [0; 5];
    c.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    change(&mut c);
    let mut w = World::new(c, seed, threads);
    w.news = Some(Vec::new());
    w.act(Act::Settings(Settings { acts, ..Settings::default() }));
    w
}

fn parties(w: &mut World) -> Vec<(u32, i64, i64, i64, u32)> {
    let spots = w.cities.iter().map(|c| c.pos).collect();
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots, range: 100_000 })).unwrap();
    serde_json::from_value(v["parties"].clone()).unwrap()
}

fn news(w: &mut World) -> Vec<News> {
    std::mem::take(w.news.as_mut().unwrap())
}

/// Before the first boss has fallen there is no Legion above. Nor with the rule that says none, nor in a peaceful world.
#[test]
fn nothing_comes_up_until_a_boss_has_fallen() {
    let quiet = [Settings::default(), Settings { acts: 3, kiln_parties: 0, ..Settings::default() }, Settings { acts: 3, wars: 0, ..Settings::default() }];
    for s in quiet {
        let mut w = world(3, 1, 0, |_| {});
        w.act(Act::Settings(s.clone()));
        w.run_until(60 * DAY);
        let l = &w.strays.legion;
        assert!(l.totals.parties == 0 && l.parties.is_empty() && l.next_at.is_none(), "{s:?}: {:?}", l.totals);
        assert!(!news(&mut w).iter().any(|n| matches!(n, News::KilnParty { .. } | News::Baked { .. } | News::KilnBroken { .. })) && balanced(&w));
    }
    // And a world in which none has fallen is the same world as one that was never told about bosses.
    let (mut a, mut b) = (world(3, 1, 0, |_| {}), world(3, 1, 0, |_| {}));
    b.act(Act::Settings(Settings { kiln_parties: 50, ..Settings::default() }));
    a.run_until(40 * DAY);
    b.run_until(40 * DAY);
    assert_eq!(a.fingerprint(), b.fingerprint());
}

/// After the first, one comes up at an open seep every so often, makes for the town nearest to it, gets nearer each
/// time strays move, and fights when it is there. No clay is lost track of on the way.
#[test]
fn a_party_comes_up_at_a_seep_and_walks_to_the_nearest_town() {
    // One party, so that what is counted at the end is its own.
    let mut w = world(3, 1, 1, |c| c.legion.range = 100_000);
    let (every, soldiers) = (w.map.cfg.legion.every_days, w.map.cfg.legion.soldiers);
    let mut came = None;
    while came.is_none() && w.now < (every + 2) * DAY {
        w.run_until(w.now + 200);
        came = news(&mut w).into_iter().find_map(|n| match n {
            News::KilnParty { party, from, city, soldiers } => Some((party, from, city, soldiers)),
            _ => None,
        });
        assert!(balanced(&w));
    }
    let (party, from, to, n) = came.expect("no kiln party came up");
    w.map.cfg.legion.every_days = 100_000;
    w.strays.legion.next_at = Some(u64::MAX);
    assert!(w.now >= every * DAY && n == soldiers, "it came on day {} with {n}", w.now / DAY);
    assert!(w.map.open_seeps().any(|s| s.1 == from), "it did not come up at a seep");
    let nearest = w.cities.iter().filter(|c| c.collapsed_at.is_none()).map(|c| (distance(c.pos, from), c.id)).min().unwrap();
    assert_eq!(to, nearest.1);
    let home = w.cities[to as usize].pos;
    let mut far = distance(from, home);
    let mut seen = 0;
    let mut end = None;
    for _ in 0..4000 {
        w.run_until(w.now + w.map.cfg.strays.step_ticks);
        assert!(balanced(&w));
        // Not through the game's eyes here: whoever looks takes the news with them.
        match w.strays.legion.parties.iter().find(|p| p.id == party) {
            Some(p) => {
                let now = distance(p.pos, home);
                assert!(now < far && p.soldiers == soldiers && p.to == to, "it was {far} away and is {now} away now");
                far = now;
                seen += 1;
            }
            None => {
                end = news(&mut w).into_iter().find(|n| matches!(n, News::Baked { city, .. } | News::KilnBroken { city } if *city == to));
                break;
            }
        }
    }
    assert!(seen > 0 || distance(from, home) <= w.map.cfg.legion.walk, "nobody saw it on the way");
    w.run_until(w.now + 200);
    let end = end.or_else(|| news(&mut w).into_iter().find(|n| matches!(n, News::Baked { city, .. } | News::KilnBroken { city } if *city == to)));
    let end = end.unwrap_or_else(|| panic!("it never got there: seen {seen} times, last {far} away, {:?}, the city has {} and fell {:?}", w.strays.legion.totals, w.cities[to as usize].population(), w.cities[to as usize].collapsed_at));
    let t = w.strays.legion.totals;
    match end {
        News::Baked { city, people } => assert!(city == to && people > 0 && t.baked == people && t.broken == 0),
        News::KilnBroken { city } => assert!(city == to && t.baked == 0 && t.broken == 1),
        _ => unreachable!(),
    }
    assert!(t.parties == 1 && t.soldiers == soldiers && w.cities[to as usize].kiln_seen.is_some() && balanced(&w));
}

/// A camp that loses to them loses half its people, who are gone. One that wins loses nobody to the kiln. Either way
/// the town is readier to talk to its rivals for a while.
#[test]
fn a_camp_that_loses_is_baked_and_one_that_wins_is_not() {
    for (attack, lost) in [(100_000, true), (1, false)] {
        let mut w = world(4, 1, 1, |c| {
            c.legion.attack = attack;
            c.legion.every_days = 1000;
        });
        w.run_until(2 * DAY);
        news(&mut w);
        let (people, willing) = (w.cities[0].population(), w.cities[0].willing(&w.map.cfg));
        w.act(Act::KilnParty { to: 0 });
        let p = parties(&mut w);
        assert!(p.len() == 1 && p[0].4 == 0 && balanced(&w), "{p:?}");
        let mut end = None;
        while end.is_none() && w.now < 40 * DAY {
            w.run_until(w.now + 200);
            end = news(&mut w).into_iter().find(|n| matches!(n, News::Baked { .. } | News::KilnBroken { .. }));
        }
        let t = w.strays.legion.totals;
        match end.expect("the party never got there") {
            News::Baked { city: 0, people: baked } => {
                // Half of those who were left after the fight.
                let left = w.cities[0].population();
                assert!(lost && baked >= 1 && t.baked == baked && left + 1 >= baked && left <= baked + 3, "{baked} were baked and {left} are left, of {people} two days before");
            }
            News::KilnBroken { city: 0 } => assert!(!lost && t.baked == 0 && t.fell > 0 && t.broken == 1),
            n => panic!("{n:?}"),
        }
        assert!(parties(&mut w).is_empty() && balanced(&w));
        let now = w.cities[0].willing(&w.map.cfg);
        assert!(now == (willing + w.map.cfg.legion.truce_percent).min(100) || now == 100, "it was {willing}% ready to talk and is {now}% now");
        // Which wears off.
        w.run_until(w.now + (w.map.cfg.legion.truce_days + 1) * DAY);
        assert!(w.cities[0].willing(&w.map.cfg) <= now && balanced(&w));
    }
}

/// With each boss that falls the parties are bigger. With the rule on few, they are rarer.
#[test]
fn parties_grow_with_each_boss() {
    for acts in 1..=4 {
        let mut w = world(4, 1, acts, |c| c.legion.every_days = 1000);
        w.act(Act::KilnParty { to: 0 });
        let l = w.map.cfg.legion.clone();
        assert_eq!(parties(&mut w)[0].3, l.soldiers + l.more_soldiers * (acts - 1));
    }
    let count = |percent: i64| {
        let mut w = world(4, 1, 1, |c| (c.legion.range, c.legion.attack) = (100_000, 1));
        w.act(Act::Settings(Settings { acts: 1, kiln_parties: percent, ..Settings::default() }));
        w.run_until(100 * DAY);
        assert!(balanced(&w));
        w.strays.legion.totals.parties
    };
    let (usual, few) = (count(100), count(50));
    assert!(usual >= 10 && few >= 4 && few * 2 <= usual + 2, "usual {usual}, few {few}");
}

/// A player can strike a party down where it walks. And when the Legion stands still, whoever is on the way goes back.
#[test]
fn a_party_can_be_struck_down_on_the_way() {
    let mut w = world(4, 1, 2, |c| c.legion.every_days = 1000);
    w.act(Act::KilnParty { to: 0 });
    let p = parties(&mut w)[0];
    w.act(Act::Strike { party: p.0, n: 5 });
    assert!(parties(&mut w)[0].3 == p.3 - 5 && balanced(&w));
    w.act(Act::Strike { party: p.0 + 7, n: 5 });
    w.act(Act::Strike { party: p.0, n: 500 });
    let t = w.strays.legion.totals;
    assert!(parties(&mut w).is_empty() && t.fell == p.3 && t.broken == 1 && balanced(&w));
    w.run_until(w.now + 5 * DAY);
    assert!(!news(&mut w).iter().any(|n| matches!(n, News::Baked { .. } | News::KilnBroken { .. })));

    w.act(Act::KilnParty { to: 0 });
    assert_eq!(parties(&mut w).len(), 1);
    w.act(Act::Settings(Settings { acts: 2, kiln_parties: 0, ..Settings::default() }));
    w.run_until(w.now + DAY);
    assert!(parties(&mut w).is_empty() && balanced(&w));
    // A party for a city that is not there is no party.
    w.act(Act::Settings(Settings { acts: 2, ..Settings::default() }));
    w.act(Act::KilnParty { to: 999 });
    assert!(parties(&mut w).is_empty());
    // One that was called up before any boss has fallen walks on, and arrives.
    w.act(Act::Settings(Settings::default()));
    w.act(Act::KilnParty { to: 0 });
    let from = parties(&mut w)[0];
    news(&mut w);
    let mut end = false;
    while !end && w.now < 400 * DAY {
        w.run_until(w.now + DAY / 4);
        end = news(&mut w).iter().any(|n| matches!(n, News::Baked { city: 0, .. } | News::KilnBroken { city: 0 }));
        assert!(balanced(&w));
    }
    assert!(end && w.strays.legion.totals.parties == 3 && w.strays.legion.parties.is_empty(), "a party called up at {from:?} never arrived");
}

/// The same on any number of threads, and after saving. What the game has chosen is not saved: it says so again.
#[test]
fn the_same_on_any_number_of_threads_and_after_saving() {
    let run = |threads: usize, days: u64| {
        let mut w = world(9, threads, 2, |c| (c.legion.range, c.legion.every_days) = (100_000, 3));
        w.act(Act::Give { city: 0, pieces: 40 * BLOCK });
        w.run_until(days * DAY);
        w
    };
    let w = run(1, 30);
    assert!(w.strays.legion.totals.parties >= 8 && balanced(&w), "{:?}", w.strays.legion.totals);
    assert_eq!(w.fingerprint(), run(4, 30).fingerprint());
    assert_eq!(w.fingerprint(), run(8, 30).fingerprint());
    let half = run(1, 16);
    let mut again = World::load(half.map.cfg.clone(), &half.save().unwrap(), 1).unwrap();
    again.act(Act::Settings(Settings { acts: 2, ..Settings::default() }));
    assert_eq!(again.strays.legion.parties.len(), half.strays.legion.parties.len());
    again.run_until(30 * DAY);
    assert!(again.fingerprint() == w.fingerprint() && balanced(&again));
    // A world from before there was a Legion has none, and goes on.
    let mut before = world(9, 1, 0, |c| (c.legion.range, c.legion.every_days) = (100_000, 3));
    before.run_until(10 * DAY);
    let mut old: serde_json::Value = serde_json::from_slice(&before.save().unwrap()).unwrap();
    assert!(old["strays"].as_object_mut().unwrap().remove("legion").is_some());
    for c in old["cities"].as_array_mut().unwrap() {
        let c = c.as_object_mut().unwrap();
        c.remove("kiln");
        c.remove("kiln_seen");
    }
    let mut old = World::load(half.map.cfg.clone(), &serde_json::to_vec(&old).unwrap(), 1).unwrap();
    assert!(old.strays.legion.parties.is_empty() && old.strays.legion.totals.parties == 0 && old.cities[0].kiln.is_none());
    old.act(Act::Settings(Settings { acts: 2, ..Settings::default() }));
    old.run_until(30 * DAY);
    assert!(old.strays.legion.totals.parties >= 5 && balanced(&old), "{:?}", old.strays.legion.totals);
}
