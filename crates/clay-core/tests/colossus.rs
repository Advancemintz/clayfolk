//! The colossus: an empire's capital makes one in a pit, from the clay of its members.
use clay_core::city::campaign::Goal;
use clay_core::city::golems::{AVATAR, COLOSSUS};
use clay_core::city::hearts::Heart;
use clay_core::city::siege::Way;
use clay_core::city::wonder::Marvel;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// A great city and three others of their own colours, with nothing else going on.
fn four(edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 4;
    cfg.world.camp_soldiers = 40;
    cfg.world.starter_pieces = 80 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.colossus.think_days = 1;
    let e = &mut cfg.empires;
    (e.strain, e.hunger, e.defeat, e.no_avatar, e.neglect) = (0, 0, 0, 0, 0);
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 0, 100);
    }
    edit(&mut cfg);
    let mut w = (3000..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| {
        let mut f: Vec<usize> = w.cities.iter().map(|c| c.faction).collect();
        f.sort();
        f.dedup();
        f.len() == 4
    }).unwrap();
    w.news = Some(Vec::new());
    w.act(Act::Expand { city: 0, districts: 3 });
    w
}

/// The same with all that it takes: subjects, a wonder and an avatar.
fn empire(kind: Marvel, edit: impl Fn(&mut Config)) -> World {
    let mut w = four(edit);
    w.act(Act::Wonder { city: 0, whole: true, kind: Some(kind) });
    w.act(Act::Mould { city: 0, kind: AVATAR });
    rule(&mut w);
    w
}

fn rule(w: &mut World) {
    for city in 1..4 {
        w.act(Act::Swear { city, to: 0, unrest: 0 });
    }
}

/// Runs for some days with clay for these to spare.
fn days(w: &mut World, n: u64, rich: std::ops::Range<u32>) {
    for _ in 0..n {
        for city in rich.clone() {
            w.act(Act::Give { city, pieces: 30 * BLOCK });
        }
        w.run_until(w.now + DAY);
        assert!(balanced(w), "clay went missing at {}", w.now);
    }
}

/// Until it lies there, and has this much clay.
fn begun(w: &mut World, clay: i64) {
    for _ in 0..60 {
        if w.cities[0].pit().is_some_and(|p| p.clay >= clay) {
            return;
        }
        days(w, 1, 0..4);
    }
    panic!("no pit with {clay} pieces");
}

fn told(w: &World, what: fn(&News) -> bool) -> usize {
    w.news.as_ref().unwrap().iter().filter(|n| what(n)).count()
}

#[test]
fn an_empire_makes_one_from_the_clay_of_its_members() {
    for (kind, heart) in [(Marvel::Bell, Heart::Echo), (Marvel::Lighthouse, Heart::Sea), (Marvel::Colosseum, Heart::Fire)] {
        let mut w = empire(kind, |_| ());
        begun(&mut w, 0);
        let from = w.now;
        while !w.cities[0].has_colossus() {
            assert!(w.now < from + 90 * DAY, "it is not getting on: {:?}", w.cities[0].pit());
            days(&mut w, 1, 0..4);
        }
        let took = (w.now - from) / DAY;
        assert!(took >= 19, "it took only {took} days");
        let c = &w.cities[0];
        let g = c.golems().iter().find(|g| g.kind == COLOSSUS).unwrap();
        assert_eq!((g.clay, g.heart), (150 * BLOCK, Some(heart)), "{kind:?}");
        assert!(c.totals.levied > 50 * BLOCK, "members brought only {} blocks", c.totals.levied / BLOCK);
        assert!(c.pit().is_none());
        assert_eq!(told(&w, |n| matches!(n, News::Pit { city: 0, begun: true })), 1);
        assert_eq!(told(&w, |n| matches!(n, News::Golem { city: 0, golem: COLOSSUS })), 1);
        // One is enough.
        days(&mut w, 40, 0..4);
        assert!(w.cities.iter().all(|c| c.pit().is_none()) && w.cities[0].totals.colossi == 1);
    }
}

#[test]
fn nobody_else_starts_on_one() {
    let never = |mut w: World, why: &str| {
        days(&mut w, 40, 0..4);
        assert!(w.cities.iter().all(|c| c.pit().is_none() && !c.has_colossus()), "{why}");
    };
    // Great and with a wonder, but it rules nobody.
    let mut w = four(|_| ());
    w.act(Act::Wonder { city: 0, whole: true, kind: Some(Marvel::Bell) });
    w.act(Act::Mould { city: 0, kind: AVATAR });
    never(w, "without an empire");
    let mut w = four(|c| c.wonders.find_days = i64::MAX / 2);
    w.act(Act::Mould { city: 0, kind: AVATAR });
    rule(&mut w);
    never(w, "without a wonder");
    let mut w = four(|c| c.golems.stage[AVATAR] = 9);
    w.act(Act::Wonder { city: 0, whole: true, kind: Some(Marvel::Bell) });
    rule(&mut w);
    never(w, "without an avatar");
    // A member has one, so the empire has one.
    let mut w = empire(Marvel::Bell, |_| ());
    w.act(Act::Mould { city: 2, kind: COLOSSUS });
    for _ in 0..40 {
        days(&mut w, 1, 0..4);
        assert!(w.cities[0].pit().is_none(), "a second one");
    }
}

#[test]
fn it_waits_for_clay_and_for_hands() {
    // Too few people at home to work on it. It lies there and only the clay gathers.
    let mut w = empire(Marvel::Bell, |_| ());
    begun(&mut w, 1);
    w.map.cfg.colossus.crew = 100_000;
    let work = w.cities[0].pit().unwrap().work;
    days(&mut w, 20, 0..4);
    let p = *w.cities[0].pit().unwrap();
    assert!(p.work == work && p.clay > 100 * BLOCK, "{p:?}");
    // No more than there is clay for.
    w.map.cfg.colossus.crew = 1;
    w.act(Act::Spoil { city: 0, pieces: p.clay });
    w.map.cfg.colossus.give_blocks = 0;
    days(&mut w, 5, 0..4);
    let p = w.cities[0].pit().unwrap();
    assert!(p.work * 150 * BLOCK <= p.clay * 20, "{p:?}");
}

/// The game rule for giants holds for the largest too, also for one that is only half made.
#[test]
fn a_world_without_giants_has_none() {
    let giants = |w: &mut World, on: bool| w.act(serde_json::from_str(&format!(r#"{{"act":"settings","camps":100,"wars":100,"giants":{on},"avatars":true,"most_camps":100,"reach":5000}}"#)).unwrap());
    let mut w = empire(Marvel::Bell, |_| ());
    giants(&mut w, false);
    days(&mut w, 40, 0..4);
    assert!(w.cities[0].pit().is_none(), "they began one");
    giants(&mut w, true);
    begun(&mut w, 30 * BLOCK);
    giants(&mut w, false);
    days(&mut w, 3, 0..4);
    assert!(w.cities[0].pit().is_none() && !w.cities[0].has_colossus(), "they went on with it");
}

/// They come in the day while there is clay to shape, and are missed elsewhere.
#[test]
fn people_go_there_to_work() {
    let mut w = empire(Marvel::Bell, |_| ());
    begun(&mut w, 60 * BLOCK);
    let (mut most, before) = (0, w.cities[0].pit().unwrap().work);
    for _ in 0..3 * 24 {
        w.run_until(w.now + 1000);
        most = most.max(w.cities[0].at_pit());
    }
    assert!((10..=20).contains(&most), "{most} at the pit");
    assert!(w.cities[0].pit().unwrap().work > before);
    // With nothing left to shape they do something else.
    w.map.cfg.colossus.give_blocks = 0;
    w.act(Act::Spoil { city: 0, pieces: i64::MAX });
    w.run_until(w.now + DAY);
    assert!(w.cities[0].at_pit() == 0 && balanced(&w));
}

#[test]
fn it_can_be_spoiled() {
    let mut w = empire(Marvel::Bell, |_| ());
    begun(&mut w, 100 * BLOCK);
    days(&mut w, 12, 0..4);
    let before = *w.cities[0].pit().unwrap();
    // A player breaks half of it out.
    w.act(Act::Spoil { city: 0, pieces: before.clay / 2 });
    let after = *w.cities[0].pit().unwrap();
    assert!(balanced(&w) && after.clay == before.clay - before.clay / 2 && after.work < before.work, "{before:?} {after:?}");
    // There is no more to be had than what lies there.
    w.act(Act::Spoil { city: 0, pieces: i64::MAX });
    assert!(balanced(&w) && w.cities[0].pit().unwrap().clay == 0);
}

#[test]
fn raiders_who_win_spoil_it() {
    let mut won = 0;
    for seed in 100..120 {
        let mut cfg = Config::parse(BALANCE).unwrap();
        (cfg.world.starting_camps, cfg.world.camp_soldiers, cfg.strays.packs_per_day) = (2, 30, 0);
        let mut w = World::new(cfg, seed, 1);
        w.news = Some(Vec::new());
        (w.cities[0].faction, w.cities[1].faction) = (0, 2);
        // Nobody goes to war with a city that has no deposit, so let them find one first.
        w.run_until(2 * DAY);
        w.act(Act::Expand { city: 1, districts: 8 });
        w.act(Act::Pit { city: 0, percent: 90 });
        let Some(before) = w.cities[0].pit().copied() else { continue }; // just then on the move
        while w.now < 30 * DAY {
            w.act(Act::Raid { from: 1, to: 0, way: Some(Way::Gate), goal: None });
            w.run_until(w.now + 1000);
            assert!(balanced(&w));
            if !w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Raid { city: 0, won: true, .. })) {
                continue;
            }
            if let Some(after) = w.cities[0].pit() {
                assert!(after.clay < before.clay && after.work < before.work, "{before:?} {after:?}");
                won += 1;
            }
            break;
        }
    }
    assert!(won > 3, "only {won} raids were won");
}

#[test]
fn without_its_empire_the_clay_is_only_clay() {
    let mut w = empire(Marvel::Bell, |_| ());
    begun(&mut w, 30 * BLOCK);
    for city in 1..4 {
        w.act(Act::Swear { city, to: 0, unrest: 100 });
        w.act(Act::Rebel { city });
    }
    days(&mut w, 3, 0..0);
    assert!(!w.capital(0) && w.cities[0].pit().is_none());
    assert_eq!(told(&w, |n| matches!(n, News::Pit { city: 0, begun: false })), 1);
}

#[test]
fn it_takes_long_to_start_on_another() {
    let mut w = empire(Marvel::Bell, |_| ());
    w.act(Act::Mould { city: 0, kind: COLOSSUS });
    let id = w.cities[0].golems().iter().find(|g| g.kind == COLOSSUS).unwrap().id;
    w.act(Act::Fell { city: 0, golem: id });
    let fell = w.now;
    begun_after(&mut w, fell);
    assert!(w.now >= fell + 60 * DAY, "after {} days", (w.now - fell) / DAY);
}

fn begun_after(w: &mut World, from: u64) {
    while w.cities[0].pit().is_none() {
        assert!(w.now < from + 100 * DAY, "never again");
        days(w, 1, 0..4);
    }
}

/// Saved in the middle, with porters on the road.
#[test]
fn it_goes_on_after_a_save_and_on_any_number_of_threads() {
    let mut w = empire(Marvel::Bell, |_| ());
    begun(&mut w, 40 * BLOCK);
    let bytes = w.save().unwrap();
    days(&mut w, 40, 0..4);
    assert!(w.cities[0].has_colossus());
    for threads in [1, 4, 8] {
        let mut again = World::load(w.map.cfg.clone(), &bytes, threads).unwrap();
        days(&mut again, 40, 0..4);
        assert_eq!(again.fingerprint(), w.fingerprint(), "{threads} threads");
    }
}

/// Two rivals of 30, and the first has a colossus and more people.
fn rivals(seed: u64, more: i64, pride: i64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    (cfg.world.starting_camps, cfg.world.camp_soldiers, cfg.world.starter_pieces) = (2, 30, 60 * BLOCK);
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 0, pride);
    }
    let mut w = (seed * 100..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
    w.run_until(3 * DAY);
    w.act(Act::Give { city: 0, pieces: 100 * BLOCK });
    for _ in 0..more / 50 {
        w.act(Act::Join { city: 0, count: 50 });
    }
    w.act(Act::Mould { city: 0, kind: COLOSSUS });
    w.news = Some(Vec::new());
    w
}

fn walks(w: &World) -> bool {
    !w.cities[0].golems().iter().any(|g| g.kind == COLOSSUS)
}

/// Runs until something is so, and counts the clay all the way.
fn until(w: &mut World, days: u64, f: impl Fn(&World) -> bool) -> bool {
    for _ in 0..days * 24 {
        w.run_until(w.now + DAY / 24);
        assert!(balanced(w), "clay went missing at {}", w.now);
        if f(w) {
            return true;
        }
    }
    false
}

#[test]
fn it_leads_an_army_that_wants_another_city_to_bow() {
    let (mut asked, mut bowed, mut home) = (0, 0, 0);
    for seed in 0..20 {
        let mut w = rivals(seed, 100, 100);
        w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 3 });
        if !until(&mut w, 8, |w| w.cities[1].demand().is_some()) {
            continue;
        }
        asked += 1;
        assert!(walks(&w) && w.cities[0].has_colossus(), "it is at the gates, and still theirs");
        assert!(w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Demand { city: 1, from: 0, golems, .. } if golems.contains(&COLOSSUS))));
        until(&mut w, 2, |w| w.cities[1].demand().is_none());
        bowed += w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Yielded { city: 1, to: 0, fought: false, .. })) as usize;
        home += until(&mut w, 8, |w| !walks(w)) as usize;
    }
    assert!(asked >= 15 && bowed * 2 > asked && home * 10 >= asked * 8, "{asked} asked, {bowed} bowed, {home} home again");
}

#[test]
fn it_never_goes_to_rob_or_destroy() {
    for goal in [Goal::Deposit, Goal::Destroy] {
        let mut w = rivals(3, 150, 100);
        w.act(Act::War { from: 0, to: 1, goal, days: 3 });
        let sent = w.cities[0].totals.raids_sent;
        assert!(until(&mut w, 10, |w| w.cities[0].totals.raids_sent > sent), "nobody left");
        assert!(!walks(&w), "{goal:?}");
    }
    // Nor in a hurry, nor in secret.
    for way in [Way::Gate, Way::Gift] {
        let mut w = rivals(3, 150, 100);
        w.act(Act::Raid { from: 0, to: 1, way: Some(way), goal: None });
        assert!(!walks(&w), "{way:?}");
    }
}

/// Then it is their loss, and not that of the city where it fell.
#[test]
fn it_can_fall_far_from_home() {
    let mut fell = 0;
    for seed in 0..40 {
        let mut w = rivals(seed, 0, 1_000_000);
        w.act(Act::Join { city: 1, count: 60 });
        w.act(Act::Mould { city: 1, kind: COLOSSUS });
        w.map.cfg.campaigns.courage_percent = 0;
        w.map.cfg.campaigns.turn_percent = 0;
        w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 1 });
        // Armies turn back long before one in good health is down, so these fight to the last.
        w.map.cfg.war.retreat_percent = 0;
        let id = w.cities[0].golems().iter().find(|g| g.kind == COLOSSUS).unwrap().id;
        for _ in 0..200 {
            if walks(&w) {
                break;
            }
            w.act(Act::Wound { city: 0, golem: id, health: 200 });
            w.run_until(w.now + 1000);
        }
        until(&mut w, 6, |w| w.cities[0].at_home());
        if w.cities[1].totals.colossi_fallen != 1 || !walks(&w) {
            continue; // none, or both
        }
        fell += 1;
        assert!(!w.cities[0].has_colossus() && w.cities[1].has_colossus(), "somebody has the wrong one");
        assert!(w.cities[0].colossus_fell().is_some() && w.cities[1].colossus_fell().is_none());
    }
    assert!(fell > 5, "only {fell} fell");
}
