//! Signal fires along long walls, and what rivals pay at their gates.
use clay_core::city::beacon::crossing;
use clay_core::city::siege::Way;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::world::{Pos, distance};
use clay_core::{BLOCK, Config, World};

const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Many camps in a world where nobody goes anywhere unless told to.
fn quiet(seed: u64, change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(include_str!("../../../config/balance.toml")).unwrap();
    cfg.world.starting_camps = 40;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 20 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.trade.reach = 0;
    cfg.trade.rob_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    change(&mut cfg);
    let mut w = World::new(cfg, seed, 1);
    w.run_until(DAY);
    w.news = Some(Vec::new());
    w
}

/// The nearest other city that fits.
fn near(w: &World, a: u32, fits: impl Fn(u32) -> bool) -> u32 {
    let at = w.cities[a as usize].pos;
    w.cities.iter().filter(|c| c.id != a && c.collapsed_at.is_none() && fits(c.id)).min_by_key(|c| (distance(at, c.pos), c.id)).unwrap().id
}
fn friends(w: &World, a: u32, b: u32) -> bool {
    w.cities[a as usize].friends_with(&w.cities[b as usize])
}
fn fires(w: &mut World) -> Vec<u64> {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![], spots: vec![], range: 0 })).unwrap();
    v["fires"].as_array().unwrap().iter().map(|n| n.as_u64().unwrap()).collect()
}

/// Two friends beyond each other and a rival of theirs: a - b - c.
fn chain(w: &World) -> (u32, u32, u32, u32) {
    let a = 0;
    let b = near(w, a, |x| friends(w, a, x));
    let c = near(w, b, |x| x != a && friends(w, a, x));
    (a, b, c, near(w, a, |x| !friends(w, a, x)))
}

#[test]
fn a_warning_goes_along_the_walls() {
    let mut w = quiet(1, |_| {});
    let (a, b, c, foe) = chain(&w);
    let alone = near(&w, c, |x| x != a && x != b && friends(&w, a, x));
    w.act(Act::Wall { city: a, tier: 4, to: Some(b) });
    // Either end may have built it.
    w.act(Act::Wall { city: c, tier: 4, to: Some(b) });
    w.act(Act::Raid { from: foe, to: a, way: Some(Way::Gate), goal: None });
    let (mut lit, mut before, mut news) = (Vec::new(), true, Vec::new());
    while w.now < 6 * DAY {
        w.run_until(w.now + 100);
        news.append(w.news.as_mut().unwrap());
        let now = fires(&mut w);
        if w.cities[a as usize].totals.raids_suffered == 0 {
            before &= w.cities[a as usize].watch().ready_until == 0 || now.contains(&(a as u64));
        }
        lit.extend(now);
    }
    lit.sort_unstable();
    lit.dedup();
    let mut all = vec![a as u64, b as u64, c as u64];
    all.sort_unstable();
    assert_eq!(lit, all, "{alone} has no wall");
    assert!(before && w.cities[a as usize].totals.warnings == 1);
    let told: Vec<_> = news.iter().filter_map(|n| match n {
        News::Beacon { city, of, foe: by } => Some((*city, *of, *by)),
        _ => None,
    }).collect();
    assert_eq!(told.len(), 3);
    assert!(told[0].0 == a && told.iter().all(|t| t.1 == a && t.2 == foe), "{told:?}");
    assert!(fires(&mut w).is_empty() && balanced(&w));
}

#[test]
fn friends_bring_no_warning() {
    let mut w = quiet(1, |_| {});
    let (a, b, _, foe) = chain(&w);
    // Nobody to pass it on to, and then someone who only pretends.
    w.act(Act::Raid { from: foe, to: a, way: Some(Way::Gate), goal: None });
    w.run_until(4 * DAY);
    assert_eq!(w.cities[a as usize].totals.warnings, 0);
    let mut w = quiet(1, |_| {});
    w.act(Act::Wall { city: a, tier: 4, to: Some(b) });
    w.act(Act::Raid { from: foe, to: a, way: Some(Way::Guests), goal: None });
    w.run_until(4 * DAY);
    assert_eq!(w.cities.iter().map(|c| c.totals.warnings).sum::<u32>(), 0);
}

/// Of 60 raids, those that the city beat off.
fn held(ready: i64) -> i32 {
    (1..61).map(|seed| {
        let mut w = quiet(seed, |c| {
            c.living.ready_percent = ready;
            c.world.starting_camps = 20;
        });
        let a = (0..20).find(|a| (0..20).any(|b| *a != b && friends(&w, *a, b))).unwrap();
        let (b, foe) = (near(&w, a, |x| friends(&w, a, x)), near(&w, a, |x| !friends(&w, a, x)));
        w.act(Act::Wall { city: a, tier: 1, to: Some(b) });
        w.act(Act::Raid { from: foe, to: a, way: Some(Way::Gate), goal: None });
        let mut held = 0;
        while w.now < 8 * DAY {
            w.run_until(w.now + 1000);
            for n in w.news.as_mut().unwrap().drain(..) {
                if let News::Raid { city, won, .. } = n && city == a {
                    held = !won as i32;
                }
            }
        }
        assert!(balanced(&w));
        held
    }).sum()
}

#[test]
fn a_warned_city_fights_better() {
    let (plain, ready) = (held(0), held(200));
    println!("held {plain} of 60, and {ready} when ready");
    assert!(ready > plain);
}

#[test]
fn rivals_pay_to_come_through() {
    let mut w = quiet(3, |_| {});
    // Whoever has a wall to pay at on the way to someone.
    let n = w.cities.len() as u32;
    let (from, to, own, end) = (0..n).flat_map(|a| (0..n).map(move |b| (a, b))).filter(|(a, b)| a != b).find_map(|(a, b)| {
        let at = |c: u32| w.cities[c as usize].pos;
        (0..n).flat_map(|c| (0..n).map(move |d| (c, d))).find(|(c, d)| {
            c != d && ![a, b].contains(c) && ![a, b].contains(d) && friends(&w, *c, *d) && !friends(&w, a, *c)
                && crossing(at(a), at(b), at(*c), at(*d)).is_some()
        }).map(|(c, d)| (a, b, c, d))
    }).unwrap();
    let trade = |w: &mut World| {
        w.news.as_mut().unwrap().clear();
        w.act(Act::Trade { from, to });
        w.run_until(w.now + 100);
        let give = w.cities[from as usize].trade().caravan.as_ref().unwrap().trip.load.n;
        while w.cities[from as usize].trade().caravan.is_some() {
            w.run_until(w.now + 100);
            assert!(balanced(w), "at {}", w.now);
        }
        let paid: Vec<_> = w.news.as_mut().unwrap().iter().filter_map(|n| match n {
            News::Toll { city, from, load } => Some((*city, *from, load.n)),
            _ => None,
        }).collect();
        (give, paid)
    };
    assert_eq!(trade(&mut w).1, [], "there is no wall yet");
    // Afresh, as a camp may have moved on by now.
    let mut w = quiet(3, |_| {});
    w.act(Act::Wall { city: own, tier: 4, to: Some(end) });
    let (give, paid) = trade(&mut w);
    assert_eq!(paid, [(own, from, (give / 10).max(1))]);
    assert_eq!(w.cities[from as usize].totals.tolls, 1);
}

#[test]
fn where_ways_cross() {
    let x = |a: Pos, b, c, d| crossing(a, b, c, d);
    assert_eq!(x((0, 0), (100, 0), (25, -10), (25, 10)), Some(250));
    assert_eq!(x((0, 0), (100, 0), (25, 10), (25, -10)), Some(250));
    assert_eq!(x((100, 0), (0, 0), (25, 10), (25, -10)), Some(750));
    assert_eq!(x((0, 0), (100, 0), (25, 1), (25, 10)), None, "stops short");
    assert_eq!(x((0, 0), (100, 0), (125, -10), (125, 10)), None, "beyond");
    assert_eq!(x((0, 0), (100, 0), (0, 5), (100, 5)), None, "side by side");
}

#[test]
fn a_toll_leaves_something() {
    let text = include_str!("../../../config/balance.toml");
    let with = |n: i64| Config::parse(&format!("{text}\n[living]\nwarn_ticks = 3000\nhop_ticks = 60\nburn_ticks = 1200\nready_ticks = 24000\nready_percent = 15\ntoll_percent = {n}\n"));
    assert!(with(10).is_ok() && with(0).is_ok() && with(100).is_err());
}
