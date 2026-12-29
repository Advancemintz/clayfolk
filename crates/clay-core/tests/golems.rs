//! Clay giants: who makes them, what they cost and how they fight and die.
use clay_core::city::siege::Way;
use clay_core::city::golems::{AVATAR, BRUTE, COLOSSUS, GOLEM};
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn world(seed: u64) -> World {
    let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, 1);
    w.news = Some(Vec::new());
    w
}
fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}
/// Two cities of 30 who have found clay, with nothing else going on.
fn rivals(seed: u64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 20 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    // Same skill on both sides, and no quarrels of their own.
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    let mut w = World::new(cfg, seed, 1);
    w.news = Some(Vec::new());
    w.run_until(3 * DAY);
    w.news = Some(Vec::new());
    w
}
/// Sends city 0 against city 1 and waits. True if it won, None if it never came to blows.
fn raid(w: &mut World) -> Option<bool> {
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    assert!(balanced(w), "while they march");
    w.run_until(w.now + 3 * DAY);
    assert!(balanced(w), "after the fight");
    w.news.replace(Vec::new()).unwrap().iter().find_map(|n| match n {
        News::Raid { won, from: Some(0), .. } => Some(*won),
        _ => None,
    })
}
fn wins(attacker: Option<usize>, defender: Option<usize>) -> (i32, i32) {
    let (mut won, mut all) = (0, 0);
    for seed in 0..60 {
        let mut w = rivals(seed);
        for (city, kind) in [(0, attacker), (1, defender)] {
            if let Some(kind) = kind {
                w.act(Act::Mould { city, kind });
            }
        }
        if let Some(r) = raid(&mut w) {
            all += 1;
            won += r as i32;
        }
    }
    assert!(all >= 20, "only {all} raids happened");
    (won * 100 / all, all)
}

#[test]
fn only_advanced_cities_make_them_and_they_go_to_war() {
    let (mut made, mut marched, mut met, mut fell) = ([0; 3], 0, 0, 0);
    let mut took_in = std::collections::HashSet::new();
    for seed in 500..506 {
        let mut w = world(seed);
        let cfg = w.map.cfg.golems.clone();
        for day in 1..=200 {
            w.run_until(day * DAY);
            assert!(balanced(&w), "clay changed on day {day}, seed {seed}");
            for n in w.news.as_ref().unwrap() {
                if let News::Joined { city, .. } = n {
                    took_in.insert((seed, *city));
                }
            }
            for c in &w.cities {
                for kind in [BRUTE, GOLEM, AVATAR] {
                    let n = c.golems().iter().filter(|g| g.kind == kind).count();
                    // People who move in bring their giants along, on top of what a city makes.
                    assert!(n <= cfg.most[kind] || took_in.contains(&(seed, c.id)), "city {} has {n} of kind {kind}", c.id);
                }
                if c.collapsed_at.is_some() {
                    assert!(c.golems().is_empty() && c.moulding().is_none(), "ruins with a golem in them");
                }
            }
            for n in w.news.replace(Vec::new()).unwrap() {
                match n {
                    News::Golem { city, golem } => {
                        made[golem] += 1;
                        assert!(w.cities[city as usize].peak_stage >= cfg.stage[golem], "city {city} was not advanced enough");
                    }
                    News::Raid { attacking_golems: a, defending_golems: d, .. } => {
                        marched += !a.is_empty() as i32;
                        met += (!a.is_empty() && !d.is_empty()) as i32;
                    }
                    _ => {}
                }
            }
        }
        fell += w.cities.iter().map(|c| c.totals.golems_fallen).sum::<u32>();
    }
    println!("made {made:?}, went to war {marched} times, met another golem {met} times, {fell} fell");
    assert!(made[BRUTE] > 0 && made[GOLEM] > 0 && marched > 0 && met > 0 && fell > 0);
}

#[test]
fn a_golem_turns_a_battle() {
    let even = wins(None, None).0;
    let attack = wins(Some(GOLEM), None).0;
    let defend = wins(None, Some(GOLEM)).0;
    println!("attackers win {even}% without, {attack}% with a golem, {defend}% against one");
    assert!(attack >= even && defend + 30 < even, "{even} {attack} {defend}");
}

#[test]
fn it_simply_dies() {
    let mut w = rivals(1);
    w.act(Act::Mould { city: 0, kind: GOLEM });
    let g = w.cities[0].golems()[0];
    assert_eq!(g.clay, 40 * BLOCK);
    let (people, arrived) = (w.cities[0].population(), w.ledger().arrived);
    w.act(Act::Fell { city: 0, golem: g.id });
    // Gone in one go. Half its clay lies in the world, and nobody climbs out.
    assert!(w.cities[0].golems().is_empty());
    assert_eq!(w.cities[0].population(), people);
    assert_eq!(arrived - w.ledger().arrived, 20 * BLOCK);
    assert!(balanced(&w));
    w.act(Act::Fell { city: 0, golem: g.id }); // already gone
    assert_eq!(arrived - w.ledger().arrived, 20 * BLOCK);
    assert!(balanced(&w));
}

#[test]
fn wounds_stay_until_mended_with_clay() {
    let mut w = rivals(1);
    w.act(Act::Mould { city: 0, kind: BRUTE });
    w.act(Act::Give { city: 0, pieces: 50 * BLOCK });
    let id = w.cities[0].golems()[0].id;
    w.act(Act::Wound { city: 0, golem: id, health: 5 });
    w.act(Act::Wound { city: 0, golem: id, health: 30 }); // old news
    assert_eq!(w.cities[0].golems()[0].health, 5);
    let used = w.ledger().used_upkeep;
    let people = w.cities[0].population();
    w.run_until(w.now + 100); // the morning of day 3
    assert_eq!(w.cities[0].golems()[0].health, 5 + 40 / 5);
    assert!(w.ledger().used_upkeep - used > people * 2, "mending was free");
    w.run_until(w.now + 8 * DAY);
    assert_eq!(w.cities[0].golems()[0].health, 40);
    assert!(balanced(&w));
}

#[test]
fn one_busy_with_a_player_stays_off_raids() {
    for busy in [false, true] {
        let mut w = rivals(1);
        w.act(Act::Mould { city: 0, kind: BRUTE });
        let id = w.cities[0].golems()[0].id;
        if busy {
            w.act(Act::Engage { city: 0, golem: id, ticks: 2 * DAY });
        }
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
        assert_eq!(w.cities[0].golems().len(), busy as usize);
        assert!(balanced(&w));
    }
}

#[test]
fn raids_with_golems_survive_saving() {
    let mut a = rivals(1);
    a.act(Act::Mould { city: 0, kind: GOLEM });
    a.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    let mut b = World::load(a.map.cfg.clone(), &a.save().unwrap(), 1).unwrap();
    a.run_until(20 * DAY);
    b.run_until(20 * DAY);
    assert_eq!(a.fingerprint(), b.fingerprint());
    assert!(balanced(&b));
}

/// Worlds saved before there were golems.
#[test]
fn older_saves_still_open() {
    fn strip(v: &mut serde_json::Value) {
        match v {
            serde_json::Value::Object(o) => {
                for k in ["golems", "golems_fallen", "next_golem", "moulding"] {
                    o.remove(k);
                }
                o.values_mut().for_each(strip);
            }
            serde_json::Value::Array(a) => a.iter_mut().for_each(strip),
            _ => {}
        }
    }
    let mut w = world(3);
    w.run_until(8 * DAY);
    let mut v = serde_json::from_slice(&w.save().unwrap()).unwrap();
    strip(&mut v);
    let mut old = World::load(Config::parse(BALANCE).unwrap(), v.to_string().as_bytes(), 1).unwrap();
    old.run_until(60 * DAY);
    assert!(balanced(&old));
}

#[test]
fn the_game_can_see_them() {
    let mut w = rivals(1);
    w.act(Act::Mould { city: 0, kind: BRUTE });
    w.run_until(w.now + DAY);
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
    assert_eq!(v["cities"][0]["golems"], serde_json::json!([[0, 0, 40, 40, 4 * BLOCK, null]]));
    let news = v["news"].as_array().unwrap();
    assert!(news.contains(&serde_json::json!({"kind": "golem", "city": 0, "golem": 0})), "{news:?}");
}

/// The newer sections of the balance file say what already applies without them, so nobody tunes a number that is not used.
#[test]
fn the_balance_file_matches_the_defaults() {
    let mut old: toml::Table = toml::from_str(BALANCE).unwrap();
    for section in ["golems", "walls", "siege", "status", "diplomacy", "wonders", "boxed", "trade", "letters", "campaigns", "arms", "posts", "tools", "gear", "mines", "supply", "animals", "alliances", "tribute", "living", "rumors", "lone", "avatar", "hearts", "empires", "waking", "altars", "sides"] {
        assert!(old.remove(section).is_some(), "no [{section}]");
    }
    let old = Config::parse(&toml::to_string(&old).unwrap()).unwrap();
    assert_eq!(format!("{old:?}"), format!("{:?}", Config::parse(BALANCE).unwrap()));
}

/// The balance file may set these numbers, or leave the section out.
#[test]
fn the_balance_section_is_optional() {
    let (before, rest) = BALANCE.split_once("[golems]").unwrap();
    let after = &rest[rest.find("\n[").unwrap()..];
    let plain = &format!("{before}{after}");
    assert_eq!(Config::parse(plain).unwrap().golems.cost_blocks, [8, 40, 100]);
    let section = |health: &str| {
        format!("{plain}\n[golems]\ncost_blocks = [9, 41, 100]\nhealth = {health}\nstrength = [6, 25, 35]\nstage = [3, 4, 4]\nmost = [2, 1, 1]\ndays = [1, 3, 12]\nmend_percent = 20\nwar_percent = 8\ngems = 8\ngem_days = 4\navatar_rest_days = 30\navatar_haul_blocks = 4\navatar_known_trust = 30\n")
    };
    assert_eq!(Config::parse(&section("[40, 150, 160]")).unwrap().golems.cost_blocks, [9, 41, 100]);
    assert!(Config::parse(&section("[0, 150, 160]")).is_err());
}

/// It is worth more than any other, is mended with clay, and stays at home.
#[test]
fn a_colossus_guards_its_city() {
    let mut w = rivals(1);
    w.act(Act::Mould { city: 0, kind: COLOSSUS });
    assert!(balanced(&w));
    let g = w.cities[0].golems()[0];
    assert_eq!((g.kind, g.health, g.clay, g.remains()), (COLOSSUS, 400, 150 * BLOCK, 75 * BLOCK));
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    w.run_until(w.now + 100);
    assert_eq!(w.cities[0].golems().len(), 1, "it went along");
    w.act(Act::Wound { city: 0, golem: 0, health: 100 });
    w.run_until(w.now + 2 * DAY);
    assert!(w.cities[0].golems()[0].health > 100 && balanced(&w));
    w.act(Act::Fell { city: 0, golem: 0 });
    assert!(w.cities[0].golems().is_empty() && balanced(&w));
    // Harder to beat than a city with a golem.
    let (golem, colossus) = (wins(Some(GOLEM), Some(GOLEM)), wins(Some(GOLEM), Some(COLOSSUS)));
    assert!(colossus.0 < golem.0, "raiders beat {golem:?} with a golem and {colossus:?} with a colossus");
    // None makes one alone.
    let mut w = world(4);
    w.run_until(200 * DAY);
    assert!(w.cities.iter().all(|c| c.golems().iter().all(|g| g.kind != COLOSSUS)));
}
