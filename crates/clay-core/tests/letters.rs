//! Runners, and letters that players carry.
use clay_core::city::letters::{Letter, Topic};
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::opinion::Deed;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;
const ME: &str = "steve";

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two cities of the same faction or not, left in peace, who only write when told to.
fn two(friends: bool, change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.trade.reach = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.letters.run_percent = 0;
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    change(&mut cfg);
    let mut w = (3..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| (w.cities[0].faction == w.cities[1].faction) == friends).unwrap();
    w.news = Some(Vec::new());
    for city in 0..2 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w
}

fn on(w: &mut World, ticks: u64) -> Vec<News> {
    w.run_until(w.now + ticks);
    assert!(balanced(w));
    w.news.replace(Vec::new()).unwrap()
}

fn runner(w: &mut World) -> Option<Value> {
    let spots = w.cities.iter().map(|c| c.pos).collect();
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots, range: 20_000 })).unwrap();
    v["envoys"].as_array().unwrap().iter().find(|t| t["what"] == "runner").cloned()
}

fn trust(w: &World, city: usize) -> i64 {
    w.cities[city].relations.iter().find(|r| r.player == ME).map_or(0, |r| r.trust)
}

fn befriend(w: &mut World, city: u32) {
    for _ in 0..4 {
        w.act(Act::Deed { city, player: ME.into(), deed: Deed::Gift, weight: 10 });
    }
    w.run_until(w.now + DAY);
}

fn given(news: &[News]) -> Option<Letter> {
    news.iter().find_map(|n| match n {
        News::Entrusted { player, letter, .. } if player == ME => Some(*letter),
        _ => None,
    })
}

/// The first city gives the player a letter.
fn entrusted(w: &mut World) -> Letter {
    w.act(Act::Entrust { city: 0, player: ME.into(), force: true });
    given(&on(w, 100)).expect("no letter")
}

fn deliver(w: &mut World, l: &Letter, city: u32, opened: bool) -> Vec<News> {
    w.act(Act::Deliver { city, from: l.from, id: l.id, player: ME.into(), opened });
    on(w, 200)
}

fn read(news: &[News], by: u32) -> bool {
    news.iter().any(|n| matches!(n, News::Letter { city, .. } if *city == by))
}

#[test]
fn a_runner_takes_a_letter_there_and_comes_home() {
    let mut w = two(true, |_| {});
    let people = w.cities[0].population();
    w.act(Act::Write { from: 0, to: 1 });
    on(&mut w, 200);
    let r = runner(&mut w).expect("nobody went");
    let (left, walk, stay) = (r["left"].as_u64().unwrap(), r["walk"].as_u64().unwrap(), r["stay"].as_u64().unwrap());
    assert!(r["letter"]["to"] == 1 && r["party"].as_array().unwrap().len() == 1, "{r}");
    let there = left + walk + 150 - w.now;
    assert!(read(&on(&mut w, there), 1));
    assert!(runner(&mut w).unwrap()["letter"].is_null(), "still has it");
    let home = left + 2 * walk + stay + 100 - w.now;
    on(&mut w, home);
    assert!(runner(&mut w).is_none() && w.cities[0].population() >= people && w.cities[1].totals.letters_read == 1);
}

#[test]
fn friends_learn_of_clay() {
    let mut w = two(true, |c| c.letters.clay_reach = 1 << 20);
    // One camp knows of clay that the other does not.
    let mut told = false;
    for _ in 0..60 {
        w.act(Act::Write { from: 0, to: 1 });
        let news = on(&mut w, DAY);
        for n in &news {
            if let News::Letter { city: 1, letter: Letter { topic: Topic::Clay { dep, x, z }, .. }, .. } = n {
                assert_eq!(w.map.deposits[*dep as usize].pos, (*x, *z));
                told = true;
            }
        }
        if told {
            break;
        }
    }
    assert!(told, "never wrote about clay");
}

#[test]
fn a_letter_taken_from_a_runner_can_still_be_delivered_once() {
    let mut w = two(true, |_| {});
    w.act(Act::Write { from: 0, to: 1 });
    on(&mut w, 200);
    let r = runner(&mut w).unwrap();
    let l: Letter = serde_json::from_value(r["letter"].clone()).unwrap();
    // Nobody can deliver what the runner still has.
    assert!(!read(&deliver(&mut w, &l, 1, false), 1));
    let who: (u32, u32) = serde_json::from_value(r["party"][0].clone()).unwrap();
    w.act(Act::Slay { city: 0, soldier: who.0, generation: who.1 });
    assert!(runner(&mut w).is_none());
    assert!(read(&deliver(&mut w, &l, 1, false), 1));
    let again = deliver(&mut w, &l, 1, false);
    assert!(!read(&again, 1) && again.iter().any(|n| matches!(n, News::OldLetter { city: 1, .. })), "read twice");
    let mut fake = l;
    fake.id += 1;
    assert!(!read(&deliver(&mut w, &fake, 1, false), 1), "read a forgery");
}

#[test]
fn only_those_they_trust_are_given_letters() {
    let ask = Act::Entrust { city: 0, player: ME.into(), force: false };
    // Anything there is to say will do: rivals who have quarrelled want peace.
    let start = || {
        let mut w = two(false, |_| {});
        w.act(Act::Truce { a: 0, b: 1 });
        let until = w.truces()[0].2;
        w.run_until(until - DAY);
        w.news = Some(Vec::new());
        w
    };
    let mut w = start();
    w.act(Act::Deed { city: 0, player: ME.into(), deed: Deed::Seen, weight: 1 });
    w.act(ask);
    assert!(given(&on(&mut w, 100)).is_none(), "trusts a stranger");
    let mut w = start();
    befriend(&mut w, 0);
    let mut letters = 0;
    for _ in 0..10 {
        w.act(Act::Entrust { city: 0, player: ME.into(), force: false });
        letters += given(&on(&mut w, 100)).is_some() as i32;
    }
    assert_eq!(letters, 1, "one at a time");
}

#[test]
fn delivering_a_letter_pleases_both() {
    let mut w = two(true, |_| {});
    let l = entrusted(&mut w);
    let news = deliver(&mut w, &l, 1, false);
    assert!(read(&news, 1) && trust(&w, 0) > 0 && trust(&w, 1) > trust(&w, 0));
}

#[test]
fn an_opened_letter_is_read_but_not_welcome() {
    let mut w = two(true, |_| {});
    let l = entrusted(&mut w);
    assert!(read(&deliver(&mut w, &l, 1, true), 1) && trust(&w, 1) < 0 && trust(&w, 0) == 0);
}

#[test]
fn a_lost_letter_is_held_against_the_player_but_a_returned_one_is_not() {
    for back in [true, false] {
        let mut w = two(true, |_| {});
        let l = entrusted(&mut w);
        if back {
            assert!(!read(&deliver(&mut w, &l, 0, false), 0));
        }
        let news = on(&mut w, 6 * DAY);
        let lost = news.iter().any(|n| matches!(n, News::Lost { city: 0, .. }));
        assert!(lost != back && (trust(&w, 0) < 0) != back);
        assert!(!read(&deliver(&mut w, &l, 1, false), 1), "too late");
    }
}

/// Peace offered through the player, and what the rival gave them to take back.
fn offered(opened: bool) -> (World, Option<Letter>) {
    let mut w = two(false, |_| {});
    let l = entrusted(&mut w);
    assert_eq!((l.topic, l.to), (Topic::Peace, 1));
    let news = deliver(&mut w, &l, 1, opened);
    let answer = given(&news);
    assert_eq!(answer.is_none(), news.iter().any(|n| matches!(n, News::Refused { city: 1, from: 0 })));
    (w, answer)
}

#[test]
fn a_player_can_make_peace() {
    let (mut w, answer) = offered(false);
    let answer = answer.expect("they are as calm as can be, and said no");
    assert!(w.cities[1].truce_with(0, w.now) && !w.cities[0].truce_with(1, w.now) && w.truces().is_empty());
    deliver(&mut w, &answer, 0, false);
    assert_eq!(w.truces().len(), 1);
    // And it holds, though the letter is no longer waited for.
    on(&mut w, 6 * DAY);
    assert_eq!(w.truces().len(), 1);
}

#[test]
fn peace_comes_to_nothing_if_the_answer_is_lost() {
    for back in [true, false] {
        let (mut w, answer) = offered(false);
        if back {
            deliver(&mut w, &answer.unwrap(), 1, false);
        } else {
            on(&mut w, 6 * DAY);
        }
        assert!(!w.cities[1].truce_with(0, w.now) && w.truces().is_empty());
    }
}

#[test]
fn a_broken_seal_makes_them_doubt() {
    let mut w = two(false, |c| c.letters.hand_days = 0);
    let mut yes = [0; 2];
    for i in 0..200 {
        let opened = i % 2 == 1;
        let l = entrusted(&mut w);
        if let Some(a) = given(&deliver(&mut w, &l, 1, opened)) {
            yes[opened as usize] += 1;
            deliver(&mut w, &a, 1, false); // called off again
        }
    }
    assert!(yes[0] >= 95 && (25..75).contains(&yes[1]), "{yes:?}");
}

#[test]
fn letters_survive_saving_and_old_saves_still_load() {
    let mut w = two(true, |_| {});
    let l = entrusted(&mut w);
    w.act(Act::Write { from: 0, to: 1 });
    w.run_until(w.now + 300);
    let cfg = w.map.cfg.clone();
    let mut b = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    b.news = Some(Vec::new());
    for w in [&mut w, &mut b] {
        deliver(w, &l, 1, false);
        on(w, 5 * DAY);
    }
    assert!(w.fingerprint() == b.fingerprint() && w.cities[1].totals.letters_read == 2);

    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in v["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("post");
        c["jobs"].as_array_mut().unwrap().truncate(9);
    }
    let mut old = World::load(cfg, v.to_string().as_bytes(), 1).unwrap();
    old.run_until(old.now + 5 * DAY);
    assert!(balanced(&old));
}

#[test]
fn a_busy_world_is_the_same_on_any_number_of_threads() {
    let run = |threads| {
        let mut cfg = Config::parse(BALANCE).unwrap();
        cfg.world.starting_camps = 30;
        cfg.letters.wait_days = 0;
        cfg.letters.run_percent = 100;
        let mut w = World::new(cfg, 7, threads);
        w.parallel_events = 0;
        w.news = Some(Vec::new());
        for d in 1..=100 {
            w.run_until(d * DAY);
            assert!(balanced(&w), "clay went missing on day {d}");
        }
        let (sent, read) = w.cities.iter().fold((0, 0), |s, c| (s.0 + c.totals.letters, s.1 + c.totals.letters_read));
        assert!(sent > 20 && read * 10 > sent * 7 && read <= sent, "{sent} sent, {read} read");
        let said = |f: fn(&Topic) -> bool| w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Letter { letter, .. } if f(&letter.topic)));
        assert!(said(|t| matches!(t, Topic::Clay { .. })) && said(|t| matches!(t, Topic::Rival { .. })), "never spoke of one thing");
        w.fingerprint()
    };
    let one = run(1);
    assert!(one == run(4) && one == run(8));
}
