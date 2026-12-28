//! What cities hear about giants and rivals, and what they make of it.
use clay_core::city::letters::Topic;
use clay_core::city::rumors::Tale;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::opinion::{Deed, Theory};
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;
const ME: &str = "steve";

/// Some cities left in peace, who only travel when told to.
fn cities(n: usize, change: impl Fn(&mut Config)) -> World {
    cities_from(5, n, change)
}

/// The same in another world.
fn cities_from(seed: u64, n: usize, change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = n;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.trade.reach = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.letters.run_percent = 0;
    cfg.rumors.twist_percent = 0;
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    change(&mut cfg);
    // All of them rivals, so that they can fight.
    let mut w = (seed..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| (1..n).all(|i| w.cities[..i].iter().all(|c| c.faction != w.cities[i].faction))).unwrap();
    w.news = Some(Vec::new());
    for city in 0..n as u32 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w
}

fn deed(w: &mut World, city: u32, deed: Deed, weight: i64) {
    w.act(Act::Deed { city, player: ME.into(), deed, weight });
}

fn news(w: &mut World) -> Vec<News> {
    w.news.replace(Vec::new()).unwrap()
}

/// Sends a runner, and waits until they are there and back.
fn run(w: &mut World, from: u32, to: u32) -> Vec<News> {
    news(w);
    w.act(Act::Write { from, to });
    w.run_until(w.now + 100);
    let trip = w.cities[from as usize].post().runner.as_ref().expect("nobody ran").trip.clone();
    w.run_until(trip.home_at() + 100);
    assert_eq!(w.ledger().implied_start(), w.starting_clay());
    news(w)
}

fn heard(w: &World, city: usize) -> Vec<(Tale, i64, u32)> {
    w.cities[city].rumors().iter().map(|r| (r.tale, r.size, r.hops)).collect()
}

fn told(news: &[News]) -> usize {
    news.iter().filter(|n| matches!(n, News::Rumor { .. })).count()
}

fn trust(w: &World, city: usize) -> i64 {
    w.cities[city].relations.iter().find(|r| r.player == ME).expect("never met").trust
}

#[test]
fn a_story_grows_on_its_way() {
    let mut w = cities(3, |_| {});
    deed(&mut w, 0, Deed::Gift, 3);
    assert_eq!(heard(&w, 0), [(Tale::Giver, 3, 0)]);
    let n = run(&mut w, 0, 1);
    assert_eq!(heard(&w, 1), [(Tale::Giver, 5, 1)]);
    assert!(n.iter().any(|n| matches!(n, News::Rumor { city: 1, by: 0, tale: Tale::Giver, level: 2, .. })), "{n:?}");
    run(&mut w, 1, 2);
    assert_eq!(heard(&w, 2), [(Tale::Giver, 8, 2)]);
    // Those it happened to know better, and nobody is told twice.
    assert_eq!(told(&run(&mut w, 2, 0)) + told(&run(&mut w, 2, 1)), 0);
    assert_eq!((heard(&w, 0), heard(&w, 1)), (vec![(Tale::Giver, 3, 0)], vec![(Tale::Giver, 5, 1)]));
}

#[test]
fn only_so_many_pass_it_on() {
    let mut w = cities(3, |c| c.rumors.hops = 1);
    deed(&mut w, 0, Deed::Kill, 1);
    run(&mut w, 0, 1);
    run(&mut w, 1, 2);
    assert!(heard(&w, 1).len() == 1 && heard(&w, 2).is_empty());
}

#[test]
fn some_get_it_the_wrong_way_round() {
    let mut w = cities(3, |c| c.rumors.twist_percent = 100);
    deed(&mut w, 0, Deed::Gift, 5);
    run(&mut w, 0, 1);
    assert_eq!(heard(&w, 1)[0].0, Tale::Giver, "those who were there know who gave what to whom");
    run(&mut w, 1, 2);
    assert_eq!(heard(&w, 2)[0].0, Tale::Thief);
    // Still the same story to them, so it is not told again.
    run(&mut w, 1, 2);
    assert_eq!(heard(&w, 2).len(), 1);
}

#[test]
fn a_name_gets_there_first() {
    for (d, good) in [(Deed::Gift, true), (Deed::Kill, false)] {
        let mut w = cities(2, |_| {});
        for _ in 0..3 {
            deed(&mut w, 0, d, 5);
        }
        run(&mut w, 0, 1);
        assert_eq!((heard(&w, 1)[0].0, w.cities[1].rumors()[0].level()), (if good { Tale::Giver } else { Tale::Killer }, 3));
        deed(&mut w, 1, Deed::Seen, 1);
        assert_eq!(trust(&w, 1), if good { 25 } else { -25 });
        let r = &w.cities[1].relations[0];
        assert_eq!(r.alarm_until > w.now, !good, "they hide from the wrong ones");
        w.run_until(w.now + 8000); // until someone has something to do
        assert!(news(&mut w).iter().any(|n| matches!(n, News::Known { city: 1, level: 3, .. })));
        // It is also what they go by once they make up their minds.
        w.run_until(w.now + w.map.cfg.giants.study_ticks);
        deed(&mut w, 1, Deed::Seen, 1);
        assert_eq!(w.cities[1].relations[0].theory, if good { Theory::Feeder } else { Theory::Disaster });
    }
}

#[test]
fn strangers_are_met_as_before() {
    let mut w = cities(2, |_| {});
    deed(&mut w, 1, Deed::Seen, 1);
    assert_eq!(trust(&w, 1), 0);
    assert!(w.cities[1].relations[0].alarm_until > w.now && w.cities[1].rumors().is_empty());
    w.run_until(w.now + 8000);
    assert!(!news(&mut w).iter().any(|n| matches!(n, News::Known { .. })));
}

#[test]
fn eyes_count_more_than_stories() {
    let mut w = cities(2, |_| {});
    deed(&mut w, 1, Deed::Gift, 5);
    let before = trust(&w, 1);
    for _ in 0..3 {
        deed(&mut w, 0, Deed::Kill, 1);
    }
    run(&mut w, 0, 1);
    assert!(heard(&w, 1).iter().any(|r| r.0 == Tale::Killer));
    assert!(trust(&w, 1) >= before - 1, "it fades, but no more than that");
}

#[test]
fn they_forget_in_time_and_remember_only_so_much() {
    let mut w = cities(2, |_| {});
    for i in 0..20 {
        w.act(Act::Deed { city: 0, player: format!("p{i}"), deed: Deed::Gift, weight: 1 });
    }
    assert_eq!(heard(&w, 0).len(), w.map.cfg.rumors.most);
    w.run_until(w.now + (w.map.cfg.rumors.forget_days + 2) * DAY);
    assert!(heard(&w, 0).is_empty());
}

/// The second was attacked by the first, and tells the third, who is its ally or has only a truce.
fn warned(ally: bool) -> World {
    // Not every city has something to fight over yet.
    (0..20).find_map(|i| attacked(100 * i, ally)).expect("no war in any of them")
}

fn attacked(seed: u64, ally: bool) -> Option<World> {
    let mut w = cities_from(seed, 3, |c| {
        c.letters.clay_reach = -1;
        c.alliances.reach = 0;
    });
    w.run_until(3 * DAY);
    w.act(if ally { Act::Ally { a: 1, b: 2 } } else { Act::Truce { a: 1, b: 2 } });
    w.act(Act::Raid { from: 0, to: 1, way: None, goal: None });
    w.run_until(w.now + 4 * DAY);
    if w.cities[1].totals.raids_suffered == 0 {
        return None;
    }
    let n = run(&mut w, 1, 2);
    assert!(n.iter().any(|n| matches!(n, News::Letter { city: 2, letter, .. } if letter.topic == Topic::Rival { with: 0 })), "{n:?}");
    Some(w)
}

#[test]
fn only_allies_take_over_a_quarrel() {
    for ally in [true, false] {
        let w = warned(ally);
        let v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
        let c = &v["cities"][2];
        let grudge = c["dealings"].as_array().unwrap().iter().any(|d| d["with"] == 0 && d["quarrel"] != 0);
        assert_eq!((grudge, c["rumors"]["warned"].as_array().unwrap().len()), (ally, !ally as usize));
    }
}

/// Whoever was warned about a city turns its envoys away more often.
#[test]
fn a_warning_makes_peace_harder() {
    let mut w = warned(false);
    w.map.cfg.diplomacy.least_percent = 100;
    w.map.cfg.rumors.warned_percent = 0;
    w.act(Act::Envoys { from: 0, to: 2 });
    w.run_until(w.now + 3 * DAY);
    assert!(news(&mut w).iter().any(|n| matches!(n, News::Refused { city: 2, from: 0 })), "they believed them");
    // It does not last.
    w.run_until(w.now + w.map.cfg.rumors.forget_days * DAY);
    w.act(Act::Envoys { from: 0, to: 2 });
    w.run_until(w.now + 3 * DAY);
    assert!(w.cities[2].truce_with(0, w.now));
}

#[test]
fn rumors_survive_saving_and_old_saves_still_load() {
    let mut w = cities(2, |_| {});
    deed(&mut w, 0, Deed::Gift, 5);
    run(&mut w, 0, 1);
    let cfg = w.map.cfg.clone();
    let again = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    assert_eq!((heard(&again, 1), again.fingerprint()), (heard(&w, 1), w.fingerprint()));
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("rumors").expect("not saved");
    }
    let mut old = World::load(cfg, v.to_string().as_bytes(), 1).unwrap();
    old.run_until(old.now + DAY);
    assert!(old.cities.iter().all(|c| c.rumors().is_empty()));
}

/// A busy world with a player in it, who is kind one day and hits someone the next.
fn busy(seed: u64, threads: usize) -> World {
    let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, threads);
    w.run_until(20 * DAY);
    for day in 20..40 {
        if let Some(c) = w.cities.iter().find(|c| c.collapsed_at.is_none()).map(|c| c.id) {
            deed(&mut w, c, if day % 2 == 0 { Deed::Gift } else { Deed::Punch }, 2);
        }
        w.run_until((day + 1) * DAY);
    }
    w
}

/// It depends on who their friends are, so this looks at some worlds together.
#[test]
fn word_gets_around() {
    let worlds: Vec<World> = std::thread::scope(|s| (5..13).map(|seed| s.spawn(move || busy(seed, 1))).collect::<Vec<_>>().into_iter().map(|t| t.join().unwrap()).collect());
    let cities = || worlds.iter().flat_map(|w| &w.cities);
    let far = cities().filter(|c| c.rumors().iter().any(|r| r.hops > 1)).count();
    let heard: u32 = cities().map(|c| c.totals.rumors).sum();
    assert!(far > 0 && heard > 40, "{heard} heard something, and {far} of them from someone who was not there");
}

#[test]
fn it_is_the_same_on_any_number_of_threads() {
    assert_eq!(busy(11, 1).fingerprint(), busy(11, 3).fingerprint());
}
