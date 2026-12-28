//! Supply caravans to outposts and friends, and those who rob them.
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

fn post(w: &mut World) -> Value {
    look(w)["outposts"].as_array().unwrap().iter().find(|p| p["city"] == 0 && p["open"] == true).expect("no outpost").clone()
}

fn trips(w: &mut World, what: &str) -> Vec<Value> {
    look(w)["envoys"].as_array().unwrap().iter().filter(|t| t["what"] == what).cloned().collect()
}

fn n(v: &Value) -> i64 {
    v.as_i64().unwrap()
}

fn people(v: &Value) -> Vec<(u32, u32)> {
    serde_json::from_value(v["party"].clone()).unwrap()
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

/// City 0 has an outpost with clay waiting, and nothing leaves by itself.
fn waiting(friends: bool, change: impl Fn(&mut Config)) -> World {
    let mut w = two(friends, |c| {
        c.supply.most_percent = 0;
        c.posts.crew = [3; 5];
        (c.world.deposit_min_blocks, c.world.deposit_max_blocks) = (2000, 2000);
        change(c);
    });
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    pass(&mut w, 3 * DAY);
    assert!(n(&post(&mut w)["waiting"]) >= 500, "{}", post(&mut w));
    w.map.cfg.supply.most_percent = 25;
    w
}

/// Sends one now, and returns how it looks just after.
fn send(w: &mut World) -> Value {
    w.act(Act::Supply { city: 0 });
    w.run_until(w.now + 100);
    let t = trips(w, "supply");
    assert!(t.len() == 1 && t[0]["to"] == 0 && t[0]["city"] == 0, "{t:?}");
    t[0].clone()
}

fn home_at(t: &Value) -> u64 {
    (n(&t["left"]) + 2 * n(&t["walk"]) + n(&t["stay"])) as u64
}

#[test]
fn supplies_go_out_and_clay_comes_home() {
    let mut w = waiting(true, |_| {});
    let t = send(&mut w);
    let (good, had) = (t["load"]["good"].clone(), n(&t["load"]["n"]));
    assert!((good == "stone" || good == "wood") && had > 0, "{t}");
    let there = (n(&t["left"]) + n(&t["walk"])) as u64 + 100;
    let before = n(&post(&mut w)["supplies"]);
    let time = there - w.now;
    pass(&mut w, time);
    assert!(n(&post(&mut w)["supplies"]) > before, "nothing was unloaded");
    let back = &trips(&mut w, "supply")[0];
    assert!(back["load"]["good"] == "clay" && n(&back["load"]["n"]) == 64 * people(back).len() as i64, "{back}");
    let time = home_at(&t) + 100 - w.now;
    let news = pass(&mut w, time);
    assert!(news.iter().any(|x| matches!(x, News::Supplied { city: 0, load } if load.good == Ware::Clay && load.n > 0)), "{news:?}");
    assert!(w.cities[0].totals.hauled > 0 && w.cities[0].totals.convoys >= 1);
}

#[test]
fn they_go_by_themselves() {
    let mut w = two(true, |c| (c.world.deposit_min_blocks, c.world.deposit_max_blocks) = (2000, 2000));
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    pass(&mut w, 12 * DAY);
    let t = w.cities[0].totals;
    assert!(t.convoys >= 2 && t.hauled > 0, "{} caravans brought {}", t.convoys, t.hauled);
}

/// The same outpost for three days, with and without anything from home.
#[test]
fn supplies_help_them_dig() {
    let dug = |use_pieces| {
        let mut w = waiting(true, |c| c.supply.use_pieces = use_pieces);
        let t = send(&mut w);
        let time = home_at(&t) - w.now;
        pass(&mut w, time);
        assert_eq!(n(&post(&mut w)["supplies"]) > 0, use_pieces < 1000);
        w.map.cfg.supply.most_percent = 0;
        let dep = post(&mut w)["deposit"].as_u64().unwrap() as u32;
        let ground = w.deposit_left(dep).0;
        pass(&mut w, DAY);
        ground - w.deposit_left(dep).0
    };
    // A city never has enough of it to send for the second.
    let (with, without) = (dug(16), dug(100_000));
    assert!(with > without, "{with} with supplies, {without} without");
}

/// Robbers wait for a supply caravan.
fn robbery(attack: i64) -> (World, Vec<News>) {
    let mut w = waiting(false, |c| {
        c.trade.rob_reach = 20_000;
        c.trade.rob_gap = 0;
        c.factions.iter_mut().for_each(|f| (f.attack, f.defense) = (attack, 100));
        // So that they can be there in time from anywhere.
        c.supply.stay_ticks = 200_000;
    });
    let t = send(&mut w);
    w.act(Act::Rob { from: 1, to: 0 });
    w.run_until(w.now + 100);
    assert!(!trips(&mut w, "robbers").is_empty(), "nobody went");
    let time = home_at(&t) + DAY - w.now;
    let news = pass(&mut w, time);
    (w, news)
}

#[test]
fn robbers_can_take_the_load() {
    let (w, news) = robbery(1_000_000);
    assert!(news.iter().any(|x| matches!(x, News::Robbed { city: 0, by: 1, won: true, load, .. } if load.n > 0)), "{news:?}");
    let t = w.cities[0].totals;
    assert!(t.convoys_robbed == 1 && t.robbed == 0);
}

#[test]
fn drivers_can_fight_them_off() {
    let (w, news) = robbery(1);
    assert!(news.iter().any(|x| matches!(x, News::Robbed { city: 0, won: false, .. })), "{news:?}");
    assert!(w.cities[0].totals.convoys_robbed == 0 && w.cities[0].totals.hauled > 0);
}

/// A caravan is as big as what it has to carry, and people from home leave the digging to those who live there.
#[test]
fn clay_does_not_pile_up() {
    // With room at home for all of it, and as many living there as in the game.
    let mut w = waiting(true, |c| {
        c.stages.storage_blocks = [10_000; 5];
        c.posts.crew = clay_core::config::Posts::default().crew;
    });
    let most = w.map.cfg.supply.party[w.cities[0].stage];
    let before = n(&post(&mut w)["waiting"]);
    assert!(before > most * 64);
    assert_eq!(people(&send(&mut w)).len() as i64, most);
    pass(&mut w, 15 * DAY);
    assert!(n(&post(&mut w)["waiting"]) < before, "{before} before, and now {}", post(&mut w));
}

/// Killed or carried off one by one, on both legs, they lose exactly what they carry.
#[test]
fn anyone_can_be_killed_on_the_way() {
    for back in [false, true] {
        let mut w = waiting(true, |_| {});
        let t = send(&mut w);
        if back {
            let time = (n(&t["left"]) + n(&t["walk"])) as u64 + 100 - w.now;
            pass(&mut w, time);
        }
        let t = trips(&mut w, "supply")[0].clone();
        let clay = if t["load"]["good"] == "clay" { n(&t["load"]["n"]) } else { 0 };
        assert_eq!(clay > 0, back);
        let arrived = w.ledger().arrived;
        for (soldier, generation) in people(&t) {
            w.act(Act::Grab { city: 0, soldier, generation });
            assert!(balanced(&w));
        }
        assert_eq!(arrived - w.ledger().arrived, clay + 64 * people(&t).len() as i64);
        assert!(trips(&mut w, "supply").is_empty());
        pass(&mut w, 2 * DAY);
    }
}

#[test]
fn nobody_loads_up_behind_a_rivals_wall() {
    let mut w = waiting(false, |_| {});
    let t = send(&mut w);
    let deposit = post(&mut w)["deposit"].as_u64().unwrap() as u32;
    w.act(Act::CutOff { city: 0, by: 1, deposit, home: false, caught: vec![] });
    let time = (n(&t["left"]) + n(&t["walk"])) as u64 + 100 - w.now;
    pass(&mut w, time);
    let back = &trips(&mut w, "supply")[0];
    assert_eq!(back["load"], t["load"], "they should bring it all home");
    pass(&mut w, 3 * DAY);
}

/// A city with far too many mouths, and a rich one. Returns what happened.
fn hunger(friends: bool) -> (World, Vec<News>) {
    let mut w = two(friends, |c| {
        c.supply.aid_reach = 20_000;
        c.clay.upkeep_days = 2;
        // Quick enough to see it.
        c.work.ticks_per_block = 1;
    });
    w.act(Act::Expand { city: 0, districts: 1 });
    w.act(Act::Give { city: 0, pieces: 20_000 * BLOCK });
    for _ in 0..3 {
        w.act(Act::Join { city: 1, count: 50 });
    }
    let news = pass(&mut w, 20 * DAY);
    (w, news)
}

#[test]
fn friends_in_need_get_clay() {
    let (w, news) = hunger(true);
    assert!(news.iter().any(|x| matches!(x, News::Gift { city: 0, to: 1, load } if load.good == Ware::Clay)), "no help was sent");
    assert!(news.iter().any(|x| matches!(x, News::Relief { city: 1, from: 0, .. })), "it never got there");
    assert!(w.cities[0].totals.aid_sent >= 1 && w.cities[1].totals.aid_had >= 1);
}

#[test]
fn rivals_get_nothing() {
    let (_, news) = hunger(false);
    // Those who left may have started a camp of their own, and still have friends.
    assert!(news.iter().all(|x| !matches!(x, News::Gift { city: 0, to: 1, .. } | News::Gift { city: 1, to: 0, .. })));
}

#[test]
fn saves_carry_on_the_same_and_old_ones_still_load() {
    let mut w = waiting(true, |_| {});
    send(&mut w);
    let cfg = w.map.cfg.clone();
    let mut again = World::load(cfg.clone(), &w.save().unwrap(), 1).unwrap();
    let end = w.now + 5 * DAY;
    w.run_until(end);
    again.run_until(end);
    assert_eq!(w.fingerprint(), again.fingerprint());

    // From before there were any.
    let w = waiting(true, |_| {});
    let mut old: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    for c in old["cities"].as_array_mut().unwrap() {
        c.as_object_mut().unwrap().remove("supply");
        for t in ["convoys", "hauled", "convoys_robbed", "aid_sent", "aid_had"] {
            c["totals"].as_object_mut().unwrap().remove(t);
        }
        for p in c["posts"]["list"].as_array_mut().unwrap() {
            p.as_object_mut().unwrap().remove("supplies");
        }
        c["jobs"].as_array_mut().unwrap().pop();
    }
    let mut w = World::load(cfg, old.to_string().as_bytes(), 1).unwrap();
    w.news = Some(Vec::new());
    pass(&mut w, 4 * DAY);
    assert!(w.cities[0].totals.convoys > 0);
}

/// Cities that fall, move, fight and send caravans all at once, on any number of threads.
#[test]
fn clay_balances_in_a_busy_world() {
    let run = |threads| {
        let mut cfg = Config::parse(BALANCE).unwrap();
        cfg.world.starting_camps = 30;
        cfg.outposts.distance = 100;
        cfg.trade.rob_percent = 100;
        cfg.trade.rob_wait_days = 0;
        cfg.supply.aid_wait_days = 0;
        let mut w = World::new(cfg, 7, threads);
        w.parallel_events = 0;
        for d in 1..=100 {
            w.run_until(d * DAY);
            assert!(balanced(&w), "clay went missing on day {d}");
        }
        let t = |f: fn(&clay_core::city::Totals) -> u32| w.cities.iter().map(|c| f(&c.totals)).sum::<u32>();
        let (sent, robbed, aid) = (t(|t| t.convoys), t(|t| t.convoys_robbed), t(|t| t.aid_had));
        assert!(sent > 100 && robbed > 0 && aid > 0, "{sent} sent, {robbed} robbed, {aid} gifts");
        w.fingerprint()
    };
    let one = run(1);
    assert!(one == run(4) && one == run(8));
}
