//! Supply caravans to outposts, and help for friends.
use clay_core::city::{supply::Need, trade::Ware};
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

/// All of its supply caravans on their way.
fn trains(w: &mut World, city: u32) -> Vec<Value> {
    trips(w, "supply").into_iter().filter(|t| t["city"] == city).collect()
}

fn number(v: &Value) -> i64 {
    v.as_i64().unwrap()
}

/// A village with an outpost for clay, where nobody but the caravan carries anything.
fn village(friends: bool, change: impl Fn(&mut Config)) -> World {
    let mut w = two(friends, |c| {
        c.outposts.distance = 0;
        c.supply.aid_reach = 0;
        change(c);
    });
    w.run_until(9 * DAY); // for people and stores
    w.act(Act::Outpost { city: 0, ware: Ware::Clay });
    w
}

#[test]
fn food_goes_out_and_clay_comes_home() {
    let mut w = village(true, |_| {});
    pass(&mut w, DAY);
    w.act(Act::Supply { city: 0 });
    let (mut clay, mut tools, mut fed) = (0, 0, 0);
    for _ in 0..24 * 25 * 5 {
        pass(&mut w, 200);
        for t in trains(&mut w, 0) {
            let (n, good, back) = (number(&t["load"]["n"]), &t["load"]["good"], t["agreed"] == true);
            assert!(people(&t["party"]).len() <= 5 && t["to"] == 0, "{t}");
            match (back, good.as_str().unwrap()) {
                (false, "clay") => assert!(n == 0 || n == 32, "{t}"),
                (false, _) => tools = tools.max(n),
                (true, _) => clay = clay.max(n),
            }
        }
        fed = fed.max(w.cities[0].posts().list.iter().map(|p| p.larder).max().unwrap_or(0));
    }
    assert!(fed > 0 && fed <= 64 && tools == 64 && clay >= 64, "{fed} of food there, {tools} for tools, {clay} came home");
    assert!(w.cities[0].totals.supplies > 3);
}

#[test]
fn good_tools_dig_more() {
    let dug = |tool_pieces: i64| {
        let mut w = two(true, |c| {
            c.supply.tool_pieces = tool_pieces;
            c.supply.food_pieces = 1_000_000; // never enough for that
            c.supply.aid_reach = 0;
            c.posts.crew = [2; 5];
        });
        w.run_until(6 * DAY);
        w.act(Act::Wall { city: 0, tier: 3, to: None });
        let ware = w.cities[0].plenty().0;
        w.act(Act::Outpost { city: 0, ware });
        w.act(Act::Supply { city: 0 });
        // They go to the outpost with the most waiting, which may be another one.
        let mut most = 0;
        for _ in 0..8 {
            pass(&mut w, DAY / 4);
            most = most.max(w.cities[0].posts().list.iter().map(|p| p.tools).max().unwrap_or(0));
        }
        most
    };
    assert!(dug(8) > 0 && dug(1_000_000) == 0);
}

#[test]
fn robbers_take_what_comes_home() {
    let mut w = village(false, |c| {
        c.trade.rob_reach = 20_000;
        c.trade.rob_gap = 0;
        c.supply.party_most = 2;
        c.factions.iter_mut().for_each(|f| (f.attack, f.defense) = (1_000_000, 1));
    });
    let mut news = Vec::new();
    for _ in 0..60 {
        w.act(Act::Supply { city: 0 });
        pass(&mut w, 100);
        w.act(Act::Rob { from: 1, to: 0 });
        news.append(&mut pass(&mut w, DAY / 2));
    }
    let robbed = news.iter().filter(|n| matches!(n, News::Robbed { city: 0, by: 1, won: true, load, .. } if load.n > 0)).count();
    assert!(robbed > 0 && w.cities[0].totals.robbed as usize == robbed, "{robbed}");
}

#[test]
fn anyone_can_be_killed_on_the_way() {
    let mut w = village(true, |_| {});
    let mut killed = 0;
    for step in 0..120 {
        w.act(Act::Supply { city: 0 });
        pass(&mut w, 2500);
        for t in trains(&mut w, 0) {
            let (soldier, generation) = people(&t["party"])[0];
            w.act(if step % 2 == 0 { Act::Slay { city: 0, soldier, generation } } else { Act::Grab { city: 0, soldier, generation } });
            assert!(balanced(&w), "killing {t}");
            killed += (number(&t["load"]["n"]) > 0) as u32;
        }
        if step % 10 == 0 {
            w.act(Act::Join { city: 0, count: 10 });
        }
    }
    assert!(killed > 3, "only {killed}");
}

/// After raiders have won somewhere, guards go along and stay.
#[test]
fn guards_go_out_after_a_raid() {
    let mut w = village(false, |c| c.factions.iter_mut().for_each(|f| (f.attack, f.defense) = (1_000_000, 1)));
    w.act(Act::Foray { from: 1, to: 0 });
    let mut most = 0;
    for _ in 0..30 {
        pass(&mut w, DAY);
        w.act(Act::Outpost { city: 0, ware: Ware::Clay });
        w.act(Act::Supply { city: 0 });
        most = posts(&mut w, 0).iter().map(|p| people(&p["crew"]).len()).max().unwrap_or(0).max(most);
    }
    let usual = w.map.cfg.posts.crew[w.cities[0].stage] as usize;
    assert!(w.cities[0].totals.posts_lost > 0 && most > usual, "{} lost, {most} there, {usual} as a rule", w.cities[0].totals.posts_lost);
}

#[test]
fn friends_get_clay_and_people() {
    let mut w = two(true, |c| c.supply.aid_reach = 0);
    w.run_until(8 * DAY);
    for need in [Need::Clay, Need::People] {
        let had = (w.cities[0].population(), w.cities[1].totals.joined);
        w.act(Act::Aid { from: 0, to: 1, need });
        pass(&mut w, 100);
        let t = trains(&mut w, 0).into_iter().find(|t| t["to"] == 1).expect("nobody went");
        assert_eq!(number(&t["load"]["n"]) > 0, need == Need::Clay);
        let news = pass(&mut w, 2 * t["walk"].as_u64().unwrap() + 1500);
        if need == Need::Clay {
            assert!(news.iter().any(|n| matches!(n, News::Aided { city: 1, from: 0, load } if load.n > 0)), "{news:?}");
        } else {
            assert!(w.cities[1].totals.joined > had.1 && w.cities[0].population() < had.0 + 5, "nobody stayed");
        }
        assert!(trains(&mut w, 0).iter().all(|t| t["to"] != 1));
    }
}

/// Nobody asks for it: a city that has enough notices by itself.
#[test]
fn hungry_friends_are_helped() {
    let mut w = two(true, |c| c.supply.aid_reach = 20_000);
    w.run_until(8 * DAY);
    let mut helped = false;
    for _ in 0..60 {
        w.act(Act::Give { city: 0, pieces: 20 * BLOCK });
        w.act(Act::Join { city: 1, count: 20 });
        helped |= pass(&mut w, DAY).iter().any(|n| matches!(n, News::Aided { city: 1, .. }));
    }
    assert!(helped, "nobody helped");
}

#[test]
fn saves_carry_on_the_same() {
    let mut w = village(true, |_| {});
    w.act(Act::Supply { city: 0 });
    w.act(Act::Aid { from: 1, to: 0, need: Need::Clay });
    pass(&mut w, 1000);
    assert!(!trips(&mut w, "supply").is_empty());
    let mut again = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
    w.run_until(w.now + 6 * DAY);
    again.run_until(again.now + 6 * DAY);
    assert_eq!(w.fingerprint(), again.fingerprint());
}
