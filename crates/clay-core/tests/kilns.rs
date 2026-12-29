//! Kilns, which a town builds of umber, and umber as something caravans carry.
use clay_core::city::goods::Good;
use clay_core::city::trade::Ware;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::settings::Settings;
use clay_core::{BLOCK, Config, World};

const DAY: u64 = 24_000;
const BALANCE: &str = include_str!("../../../config/balance.toml");

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

fn quiet(c: &mut Config) {
    c.strays.packs_per_day = 0;
    c.predators.night_percent = [0; 5];
    c.predators.trip_ppm = 0;
    c.predators.per_100_blocks_ppm = 0;
    c.factions.iter_mut().for_each(|f| f.raid_percent = 0);
}

fn news(w: &mut World) -> Vec<News> {
    std::mem::take(w.news.as_mut().unwrap())
}

/// A town whose mine has broken through keeps the umber that comes up until there is enough, and then builds a kiln
/// with it, once. A camp is too small for one.
#[test]
fn a_town_with_umber_builds_a_kiln() {
    let run = |threads: usize| {
        let mut c = Config::parse(BALANCE).unwrap();
        quiet(&mut c);
        let m = &mut c.mines;
        (m.people_per_miner, m.trip_ticks, m.find, m.layers) = (25, 1600, 2, [0, 30, 90]);
        (c.doors.breach_trips, c.doors.breach_stage) = (60, 1);
        let mut w = World::new(c, 5, threads);
        w.news = Some(Vec::new());
        w.act(Act::Give { city: 0, pieces: 60 * BLOCK });
        w.run_until(5 * DAY);
        w.act(Act::Breach { city: 0 });
        w
    };
    let mut w = run(1);
    let (cost, stage) = (w.map.cfg.kilns.umber, w.map.cfg.kilns.stage);
    let (mut built, mut most) = (None, 0);
    while built.is_none() && w.now < 200 * DAY {
        most = w.cities[0].goods.count(Good::Umber);
        w.run_until(w.now + DAY / 4);
        built = news(&mut w).iter().any(|n| matches!(n, News::Kiln { city: 0 })).then_some(w.now);
        assert!(built.is_some() == w.cities[0].kiln.is_some() && balanced(&w));
    }
    let at = built.expect("no kiln in 200 days");
    let c = &w.cities[0];
    // What it was built of is gone. More has come up since, as the mine fills what is missing.
    let left = c.goods.count(Good::Umber);
    assert!(most >= cost && left >= most - cost && left < most && c.stage >= stage, "it had {most} umber and has {left}, at stage {}", c.stage);
    assert!(c.kiln.is_some_and(|t| t <= at && t + DAY > at));
    // It builds no second one, and the umber that still comes up is kept.
    w.run_until(at + 60 * DAY);
    let again = news(&mut w).iter().filter(|n| matches!(n, News::Kiln { city: 0 })).count();
    assert!(again == 0 && w.cities[0].goods.count(Good::Umber) > 0 && balanced(&w), "{again} more kilns, {} umber, balanced {}", w.cities[0].goods.count(Good::Umber), balanced(&w));
    let mut other = run(4);
    other.run_until(w.now);
    assert_eq!(w.fingerprint(), other.fingerprint());
    let saved = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
    assert_eq!(saved.cities[0].kiln, w.cities[0].kiln);

    // A camp with all the umber there is builds none.
    let mut c = Config::parse(BALANCE).unwrap();
    quiet(&mut c);
    c.kilns.stage = 4;
    let mut w = World::new(c, 5, 1);
    w.act(Act::Goods { city: 0, good: Good::Umber, count: 100 });
    w.run_until(10 * DAY);
    assert!(w.cities[0].kiln.is_none() && w.cities[0].goods.count(Good::Umber) == 100);
    // And with the number for it at nothing, nobody does.
    let mut c = Config::parse(BALANCE).unwrap();
    quiet(&mut c);
    (c.kilns.umber, c.kilns.stage) = (0, 0);
    let mut w = World::new(c, 5, 1);
    w.act(Act::Goods { city: 0, good: Good::Umber, count: 100 });
    w.run_until(10 * DAY);
    assert!(w.cities[0].kiln.is_none());
}

/// What a kiln bakes fights better: of the same kiln parties, a town with a kiln breaks more.
#[test]
fn a_town_with_a_kiln_fights_better() {
    let broken = |kiln: bool| {
        (0..60).filter(|seed| {
            let mut c = Config::parse(BALANCE).unwrap();
            quiet(&mut c);
            (c.legion.attack, c.legion.every_days, c.kilns.soldier_percent) = (70, 100_000, 250);
            c.world.camp_soldiers = 24;
            let mut w = World::new(c, *seed, 1);
            w.news = Some(Vec::new());
            w.act(Act::Settings(Settings { acts: 1, ..Settings::default() }));
            if kiln {
                w.act(Act::Kiln { city: 0 });
                assert!(w.cities[0].kiln.is_some());
            }
            w.act(Act::KilnParty { to: 0 });
            let mut end = None;
            while end.is_none() && w.now < 60 * DAY {
                w.run_until(w.now + 400);
                end = news(&mut w).into_iter().find(|n| matches!(n, News::Baked { city: 0, .. } | News::KilnBroken { city: 0 }));
            }
            assert!(balanced(&w));
            matches!(end, Some(News::KilnBroken { .. }))
        }).count()
    };
    let (plain, baked) = (broken(false), broken(true));
    println!("of 60 kiln parties, towns without a kiln broke {plain} and towns with one {baked}");
    assert!(baked > plain + 8 && plain < 50, "without a kiln {plain}, with one {baked}");
}

/// A town with a kiln sells the umber it has no more use for, and a town without one buys it until it can build its own.
#[test]
fn umber_goes_by_caravan_to_a_town_that_has_none() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    quiet(&mut cfg);
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.trade.want_percent = 500;
    cfg.trade.wait_days = 1;
    let mut w = (3..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| w.cities[0].faction == w.cities[1].faction).unwrap();
    w.news = Some(Vec::new());
    for city in 0..2 {
        w.act(Act::Expand { city, districts: 0 });
        w.act(Act::Give { city, pieces: 400 * BLOCK });
    }
    // A town that has no kiln yet sells none of what it has, as it is all for the kiln.
    w.act(Act::Goods { city: 0, good: Good::Umber, count: 10 });
    w.run_until(w.now + 6 * DAY);
    assert!(w.cities[0].goods.count(Good::Umber) == 10 && w.cities[1].goods.count(Good::Umber) == 0 && w.cities[0].kiln.is_none());
    w.act(Act::Kiln { city: 0 });
    w.act(Act::Goods { city: 0, good: Good::Umber, count: 60 });
    let had = w.cities[0].goods.count(Good::Umber);
    assert!(w.cities[0].kiln.is_some() && had >= 60);
    news(&mut w);
    let (mut carried, mut built) = (0, false);
    while !built && w.now < 60 * DAY {
        w.run_until(w.now + DAY / 4);
        assert!(balanced(&w));
        for n in news(&mut w) {
            match n {
                News::Caravan { city: 0, to: 1, give, .. } if give.good == Ware::Umber => carried += give.n,
                News::Caravan { city: 1, to: 0, want, .. } if want.good == Ware::Umber => carried += want.n,
                News::Kiln { city: 1 } => built = true,
                _ => {}
            }
        }
    }
    let (a, b) = (&w.cities[0], &w.cities[1]);
    assert!(built && b.kiln.is_some() && carried >= w.map.cfg.kilns.umber, "caravans carried {carried} umber, and the second town has {}", b.goods.count(Good::Umber));
    // It keeps a little back.
    assert!(a.goods.count(Good::Umber) >= w.map.cfg.kilns.keep && a.goods.count(Good::Umber) < had);
    // The game is told who has a kiln.
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0, 1], spots: vec![], range: 0 })).unwrap();
    assert!(v["cities"][0]["kiln"] == true && v["cities"][1]["kiln"] == true, "the game is not told of the kilns");
}
