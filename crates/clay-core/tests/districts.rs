//! Cities that keep growing.
use clay_core::{Config, World, game::{Act, Ask}};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Few places grow great by themselves, but every long game has some.
#[test]
fn great_cities_are_rare_but_there() {
    let cfg = Config::parse(BALANCE).unwrap();
    let (mut camps, mut great, mut without) = (0, 0, 0);
    for seed in 900..906 {
        let mut w = World::new(cfg.clone(), seed, 2);
        w.run_until(400 * DAY);
        assert!(balanced(&w), "seed {seed}");
        let n = w.cities.iter().filter(|c| c.great_at.is_some()).count();
        without += (n == 0) as u32;
        assert!(w.cities.iter().all(|c| c.stage == 4 || c.districts == 0));
        (camps, great) = (camps + w.cities.len(), great + n);
    }
    assert!(without <= 1, "{without} of 6 worlds never had one");
    assert!(great * 100 < camps * 7, "{great} of {camps} grew great");
}

/// Not every city does, as some have bad neighbors. About three in four, over 40 worlds.
#[test]
fn a_city_goes_on_growing() {
    let grew = (0..8).filter(|seed| goes_on(*seed)).count();
    assert!(grew >= 4, "{grew} of 8 went on growing");
}

/// Whether it opened at least two more districts in 300 days.
fn goes_on(seed: u64) -> bool {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.strays.packs_per_day = 0;
    cfg.world.starting_camps = 1;
    let mut w = World::new(cfg, seed, 1);
    w.act(Act::Expand { city: 0, districts: 3 });
    assert!(balanced(&w));
    let (before, wall) = (w.cities[0].population(), w.cities[0].wall().outer);
    assert!(w.cities[0].districts == 3 && !wall && before > 200);
    let bytes = w.save().unwrap();
    let mut w = World::load(Config::parse(BALANCE).unwrap(), &bytes, 1).unwrap();
    w.run_until(300 * DAY);
    let c = &w.cities[0];
    assert!(balanced(&w));
    let grew = c.districts > 4 && c.population() > before;
    assert!(c.wall().outer || !grew, "it grew without a second wall");
    grew
}

/// A district adds about as much to look at however dear it was.
#[test]
fn buildings_are_shown_in_step() {
    let cfg = Config::parse(BALANCE).unwrap();
    let mut last = 0;
    for clay in (0..400_000).step_by(500) {
        let n = cfg.shown(clay);
        assert!(n >= last && n <= clay * 2, "{clay} shows {n}");
        last = n;
    }
    let city = cfg.buildings_needed(4);
    assert_eq!(cfg.shown(city), cfg.districts.city_pieces);
    for n in 1..9 {
        assert_eq!(cfg.shown(city + cfg.districts.cost(n)), cfg.districts.city_pieces + n as i64 * cfg.districts.pieces);
    }
    let mut w = World::new(cfg, 1, 1);
    let _ = serde_json::to_string(&w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
}
