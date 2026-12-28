//! Hearts of golems, and clay in the rain.
use clay_core::city::golems::GOLEM;
use clay_core::city::hearts::Heart;
use clay_core::city::siege::Way;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// Two cities of 30 and nothing else going on. They never come across a heart by themselves.
fn rivals(seed: u64, find_days: i64) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 20 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.hearts.find_days = find_days;
    // Plain to see in a few battles.
    (cfg.hearts.strength_percent, cfg.hearts.wet_percent) = ([100, 100, 0], 80);
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    let mut w = World::new(cfg, seed, 1);
    w.run_until(3 * DAY);
    w.news = Some(Vec::new());
    w
}
const NEVER: i64 = i64::MAX;
fn hearts(w: &World, city: usize) -> Vec<Option<Heart>> {
    w.cities[city].golems().iter().map(|g| g.heart).collect()
}
fn give(w: &mut World, city: u32, heart: Heart) {
    w.act(Act::Heart { city, heart });
}

#[test]
fn a_heart_goes_into_the_next_golem_that_has_none() {
    let mut w = rivals(1, NEVER);
    give(&mut w, 0, Heart::Echo);
    w.run_until(w.now + 2 * DAY);
    assert_eq!(w.cities[0].hearts(), [Heart::Echo], "kept until there is a golem");
    w.act(Act::Mould { city: 0, kind: 0 });
    w.act(Act::Mould { city: 0, kind: GOLEM });
    give(&mut w, 0, Heart::Sea);
    w.run_until(w.now + 2 * DAY);
    assert_eq!(hearts(&w, 0), [None, Some(Heart::Echo)], "brutes are too small for one");
    assert_eq!(w.cities[0].hearts(), [Heart::Sea]);
    for _ in 0..9 {
        give(&mut w, 0, Heart::Fire);
    }
    assert_eq!(w.cities[0].hearts().len(), 3, "a heap of them");
    // Saved with the world, and a world from before hearts has none.
    let text = w.save().unwrap();
    let back = World::load(Config::parse(BALANCE).unwrap(), &text, 1).unwrap();
    assert_eq!((hearts(&back, 0), back.cities[0].hearts().len()), (hearts(&w, 0), 3));
    assert!(w.ledger().implied_start() == w.starting_clay());
}

/// How often city 0 beats city 1, when both have a golem.
fn wins(ours: Option<Heart>, theirs: Option<Heart>, raining: bool) -> i32 {
    let mut won = 0;
    for seed in 0..80 {
        let mut w = rivals(seed, NEVER);
        for (city, heart) in [(0, ours), (1, theirs)] {
            w.act(Act::Mould { city, kind: GOLEM });
            if let Some(h) = heart {
                give(&mut w, city, h);
            }
        }
        w.act(Act::Rain { cities: vec![1], raining });
        w.run_until(w.now + DAY + 100);
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
        w.run_until(w.now + 3 * DAY);
        won += w.news.take().unwrap().iter().filter(|n| matches!(n, News::Raid { won: true, from: Some(0), .. })).count() as i32;
    }
    won
}

#[test]
fn hearts_and_rain_decide_battles() {
    let (even, fire) = (wins(None, None, false), wins(Some(Heart::Fire), None, false));
    assert!(fire > even + 5, "a burning golem won {fire}, a plain one {even}");
    let (sea, echo) = (wins(Some(Heart::Sea), None, true), wins(Some(Heart::Echo), Some(Heart::Sea), true));
    assert!(sea > even + 5 && echo < sea - 10, "in the rain: {sea} with a heart of the sea, {echo} without, {even} on a dry day");
}

#[test]
fn whoever_holds_the_field_gets_the_heart() {
    let (mut taken, mut kept, mut lost) = (0, 0, 0);
    for seed in 0..80 {
        let mut w = rivals(seed, NEVER);
        w.act(Act::Mould { city: 0, kind: GOLEM });
        w.act(Act::Mould { city: 1, kind: GOLEM });
        give(&mut w, 1, Heart::Echo);
        w.run_until(w.now + DAY + 100);
        assert_eq!(hearts(&w, 1), [Some(Heart::Echo)]);
        // Nearly dead already, or most battles would end before it falls.
        w.act(Act::Wound { city: 1, golem: 0, health: 10 });
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
        w.run_until(w.now + 3 * DAY);
        let has = |w: &World, c: usize| w.cities[c].hearts().len() + hearts(w, c).iter().flatten().count();
        let (us, them) = (has(&w, 0), has(&w, 1));
        assert!(us + them <= 1, "one heart became {}", us + them);
        if us == 1 {
            taken += 1;
        } else if them == 1 {
            kept += 1;
        } else {
            lost += 1;
        }
    }
    assert!(taken > 5 && kept > 5 && lost < 20, "{taken} taken, {kept} kept, {lost} lost");
}

#[test]
fn only_cities_with_a_golem_come_across_one() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.hearts.find_days = 1;
    let (mut found, mut spare) = (Vec::new(), 0);
    for seed in 0..12 {
        let mut w = World::new(cfg.clone(), seed, 1);
        w.run_until(150 * DAY);
        for c in &w.cities {
            found.extend(c.golems().iter().filter_map(|g| g.heart));
            spare += c.hearts().len();
        }
    }
    assert!(Heart::ALL.iter().all(|h| found.contains(h)), "only {found:?}");
    assert!(spare < found.len(), "{spare} lie about unused, and {} beat", found.len());
}
