//! Outposts, the people who live there, and those who plunder them.
use clay_core::city::trade::Ware;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};
use serde_json::Value;

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two cities of the same faction or not, with nothing to disturb them.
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
    cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
    change(&mut cfg);
    let mut w = (3..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| (w.cities[0].faction == w.cities[1].faction) == friends).unwrap();
    w.news = Some(Vec::new());
    for city in 0..2 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w
}

fn look(w: &mut World) -> Value {
    let spots = w.cities.iter().map(|c| c.pos).collect();
    serde_json::to_value(w.view(&Ask { cities: vec![0, 1], spots, range: 20_000 })).unwrap()
}

/// This city's outposts that people live in.
fn posts(w: &mut World, city: u32) -> Vec<Value> {
    look(w)["outposts"].as_array().unwrap().iter().filter(|p| p["city"] == city && p["open"] == true).cloned().collect()
}

fn trips(w: &mut World, what: &str) -> Vec<Value> {
    look(w)["envoys"].as_array().unwrap().iter().filter(|t| t["what"] == what).cloned().collect()
}

fn people(v: &Value) -> Vec<(u32, u32)> {
    serde_json::from_value(v.clone()).unwrap()
}

/// Lets time pass, and checks on the way that no clay goes missing. Returns the news.
fn pass(w: &mut World, ticks: u64) -> Vec<News> {
    let end = w.now + ticks;
    let mut news = Vec::new();
    while w.now < end {
        w.run_until((w.now + 500).min(end));
        assert!(balanced(w), "clay went missing at {}", w.now);
        news.append(w.news.as_mut().unwrap());
    }
    news
}

#[test]
fn people_live_at_the_pit_and_dig() {
    let mut w = two(true, |_| {});
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    assert!(balanced(&w));
    let p = &posts(&mut w, 0)[0];
    assert!(p["ware"] == "clay" && p["clay"] == p["most"] && p["deposit"].as_i64().unwrap() >= 0, "{p}");
    let crew = people(&p["crew"]);
    assert!(!crew.is_empty());
    let dep = p["deposit"].as_u64().unwrap() as u32;
    let ground = w.deposit_left(dep).0;
    let news = pass(&mut w, DAY);
    let dug = ground - w.deposit_left(dep).0;
    // Someone may have been on the way there with a shovel already.
    assert!(dug >= 100 * crew.len() as i64, "only {dug} dug by {}", crew.len());
    assert!(news.iter().any(|n| matches!(n, News::Outpost { city: 0, ware: Ware::Clay, .. })));
    // Until nothing is left.
    let mut days = 0;
    while w.deposit_left(dep).1 == Some(0) {
        pass(&mut w, DAY);
        days += 1;
        assert!(days < 400, "still at it: {:?}", w.deposit_left(dep));
        w.act(Act::Mine { deposit: dep, pieces: 20 * BLOCK, player: None });
    }
    pass(&mut w, 2 * DAY);
    let left = posts(&mut w, 0);
    assert!(left.iter().all(|p| p["deposit"] != dep), "{left:?}");
}

#[test]
fn far_clay_gets_an_outpost_by_itself() {
    let mut w = two(true, |c| c.outposts.distance = 30);
    // After about 20 days the clay near them runs out, and outposts close again.
    let news = pass(&mut w, 15 * DAY);
    let homes: Vec<Value> = (0..2).flat_map(|c| posts(&mut w, c)).collect();
    assert!(!homes.is_empty() && homes.iter().all(|p| p["clay"] == 128), "{homes:?}");
    assert!(news.iter().any(|n| matches!(n, News::Outpost { .. })));
}

#[test]
fn stone_and_wood_go_home_to_the_wall() {
    for ware in [Ware::Stone, Ware::Wood] {
        let mut w = two(true, |c| c.posts.crew = [2; 5]);
        w.act(Act::Wall { city: 0, tier: 3, to: None });
        w.act(Act::Outpost { city: 0, ware });
        assert!(balanced(&w));
        let p = &posts(&mut w, 0)[0];
        assert!(p["deposit"] == -1 && people(&p["crew"]).len() == 2, "{p}");
        let had = w.cities[0].ware(ware);
        let mut carried = false;
        for _ in 0..8 * 60 {
            pass(&mut w, DAY / 60);
            carried |= trips(&mut w, "crew").iter().any(|t| t["load"]["n"] == 256 && t["load"]["good"] == serde_json::to_value(ware).unwrap());
        }
        let wall = w.cities[0].wall();
        assert!(carried, "nobody carried anything");
        assert!(w.cities[0].ware(ware) + wall.stone + wall.wood > had, "nothing came home");
    }
}

/// Rivals go for an outpost, and it is over.
fn raid(attack: i64, truce: bool) -> (World, Vec<News>) {
    let mut w = two(false, |c| c.factions.iter_mut().for_each(|f| (f.attack, f.defense) = (attack, 100)));
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    pass(&mut w, DAY);
    w.act(Act::Foray { from: 1, to: 0 });
    w.run_until(w.now + 100);
    let t = trips(&mut w, "robbers");
    assert!(t.len() == 1 && t[0]["to"] == 0 && t[0]["city"] == 1, "{t:?}");
    if truce {
        w.act(Act::Truce { a: 0, b: 1 });
    }
    let walk = t[0]["walk"].as_u64().unwrap();
    let news = pass(&mut w, 2 * walk + 1000);
    assert!(trips(&mut w, "robbers").is_empty());
    (w, news)
}

#[test]
fn raiders_plunder_an_outpost() {
    let (mut w, news) = raid(1_000_000, false);
    let Some(News::Plundered { by: 1, won: true, load, .. }) = news.iter().find(|n| matches!(n, News::Plundered { city: 0, .. })) else { panic!("{news:?}") };
    assert!(load.good == Ware::Clay && load.n > 0 && w.cities[0].totals.posts_lost == 1);
    // They build it again, and go back.
    let mut days = 0;
    while posts(&mut w, 0).is_empty() {
        pass(&mut w, DAY);
        days += 1;
        assert!(days < 30, "never set up again");
    }
}

#[test]
fn the_crew_can_hold_out() {
    let (mut w, news) = raid(1, false);
    assert!(news.iter().any(|n| matches!(n, News::Plundered { city: 0, won: false, .. })), "{news:?}");
    assert!(!posts(&mut w, 0).is_empty() && w.cities[0].totals.posts_lost == 0);
}

#[test]
fn peace_on_the_way_turns_them_back() {
    let (mut w, news) = raid(1_000_000, true);
    assert!(news.iter().all(|n| !matches!(n, News::Plundered { .. })));
    assert!(!posts(&mut w, 0).is_empty());
}

#[test]
fn rivals_go_for_outposts_by_themselves() {
    let mut w = two(false, |c| {
        c.factions.iter_mut().for_each(|f| (f.raid_percent, f.attack) = (100, 1_000_000));
        c.posts.raid_percent = 100;
        c.posts.raid_reach = 20_000;
        c.war.min_population = 10_000;
        c.trade.rob_percent = 0;
    });
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    let news = pass(&mut w, 8 * DAY);
    assert!(news.iter().any(|n| matches!(n, News::Plundered { by: 1, .. })), "{news:?}");
}

/// Whoever is killed or carried off takes only what is theirs out of the world.
#[test]
fn anyone_can_be_killed_on_the_way() {
    let mut w = two(false, |c| {
        c.posts.crew = [3; 5];
        c.supply.most = [0; 5];
        c.factions.iter_mut().for_each(|f| (f.attack, f.defense) = (1_000_000, 1));
    });
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    w.act(Act::Wall { city: 0, tier: 3, to: None });
    w.act(Act::Outpost { city: 0, ware: Ware::Stone });
    pass(&mut w, DAY);
    w.act(Act::Foray { from: 1, to: 0 });
    let (mut loot, mut porters, mut crew) = (0, 0, 0);
    for step in 0..400 {
        pass(&mut w, 500);
        if step % 60 == 20 {
            // Plundered by now, or finished with.
            w.act(Act::Outpost { city: 0, ware: Ware::Stone });
        }
        for t in trips(&mut w, "robbers").iter().chain(&trips(&mut w, "crew")) {
            let n = t["load"]["n"].as_i64().unwrap();
            let raider = t["what"] == "robbers";
            if n == 0 || raider && step % 2 == 0 {
                continue;
            }
            let city = t["city"].as_u64().unwrap() as u32;
            let (soldier, generation) = people(&t["party"])[0];
            w.act(if step % 4 < 2 { Act::Slay { city, soldier, generation } } else { Act::Grab { city, soldier, generation } });
            assert!(balanced(&w), "killing {t}");
            if raider { loot += 1 } else { porters += 1 }
        }
        if step % 90 == 89
            && let Some(p) = posts(&mut w, 0).first()
            && let Some(&(soldier, generation)) = people(&p["crew"]).first()
        {
            w.act(Act::Slay { city: 0, soldier, generation });
            assert!(balanced(&w));
            crew += 1;
        }
    }
    assert!(loot > 0 && porters > 0 && crew > 0, "{loot} {porters} {crew}");
}

#[test]
fn a_wall_can_cut_the_crew_off() {
    let mut w = two(false, |_| {});
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    let p = &posts(&mut w, 0)[0];
    let (dep, crew) = (p["deposit"].as_u64().unwrap() as u32, people(&p["crew"]));
    w.act(Act::CutOff { city: 0, by: 1, deposit: dep, home: false, caught: vec![] });
    let news = pass(&mut w, 500);
    assert!(news.iter().any(|n| matches!(n, News::ShutIn { city: 0, by: 1, people } if *people == crew.len() as i64)), "{news:?}");
    let news = pass(&mut w, 2 * DAY);
    assert!(news.iter().any(|n| matches!(n, News::GaveUp { from: 0, .. } | News::Perished { city: 0, .. })), "{news:?}");
    assert!(posts(&mut w, 0).iter().all(|p| p["deposit"] != dep));
}

#[test]
fn saves_carry_on_the_same_and_old_ones_still_load() {
    let mut w = two(false, |c| c.outposts.distance = 30);
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    pass(&mut w, 3 * DAY);
    w.act(Act::Foray { from: 1, to: 0 });
    pass(&mut w, 1000);
    let saved = w.save().unwrap();
    let mut again = World::load(w.map.cfg.clone(), &saved, 1).unwrap();
    w.run_until(w.now + 5 * DAY);
    again.run_until(again.now + 5 * DAY);
    assert_eq!(w.fingerprint(), again.fingerprint());

    // From before anyone lived at outposts.
    let mut w = two(true, |c| {
        c.outposts.distance = 30;
        c.posts.crew = [1; 5];
        c.supply.most = [0; 5];
        c.supply.aid_reach = 0;
    });
    w.run_until(12 * DAY + 13_000);
    let mut old: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in old["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("posts");
        c.as_object_mut().unwrap().remove("supplies");
        c["totals"].as_object_mut().unwrap().remove("posts_lost");
        // Nobody had that job either.
        for j in c["soldiers"]["job"].as_array_mut().unwrap() {
            if j == "Post" {
                *j = "Rest".into();
            }
        }
        let jobs = c["jobs"].as_array_mut().unwrap();
        let post = jobs[13].as_i64().unwrap();
        jobs[1] = (jobs[1].as_i64().unwrap() + post).into();
        jobs.truncate(13);
    }
    let mut w = World::load(w.map.cfg.clone(), &serde_json::to_vec(&old).unwrap(), 1).unwrap();
    assert!(balanced(&w));
    w.news = Some(Vec::new());
    pass(&mut w, 3 * DAY);
    assert!((0..2).any(|c| !posts(&mut w, c).is_empty()), "nobody moved in");
}
