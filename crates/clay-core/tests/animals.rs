//! Animals that cities tame, ride and lose.
use clay_core::city::animals::{ALL, Animal};
use clay_core::city::campaign::Goal;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// Two rivals of 40 people, who only do what they are told.
fn rivals(seed: u64, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 40;
    cfg.world.starter_pieces = 60 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.trade.reach = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 0, 100);
    }
    edit(&mut cfg);
    let mut w = (seed * 100..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
    w.run_until(3 * DAY); // until they have some clay to fight over
    for city in 0..2 {
        w.act(Act::Give { city, pieces: 100 * BLOCK });
    }
    w.news = Some(Vec::new());
    w
}

/// They keep only what the test gives them.
fn nobody_tames(cfg: &mut Config) {
    cfg.animals.liking = [0; 9];
}

fn balanced(w: &World) {
    assert_eq!(w.ledger().implied_start(), w.starting_clay());
}

fn on(w: &mut World, ticks: u64) -> Vec<News> {
    w.run_until(w.now + ticks);
    balanced(w);
    w.news.replace(Vec::new()).unwrap()
}

fn give(w: &mut World, city: u32, kind: Animal, n: usize) {
    for _ in 0..n {
        w.act(Act::Beast { city, kind });
    }
}

fn count(w: &World, city: usize, kind: Animal) -> usize {
    w.cities[city].beasts().iter().filter(|b| b.kind == kind).count()
}

#[test]
fn they_tame_only_what_lives_nearby_and_only_as_many_as_fit() {
    let mut w = rivals(1, |_| {});
    for city in 0..2 {
        w.act(Act::Expand { city, districts: 1 });
    }
    w.act(Act::Fauna { city: 0, kinds: vec![Animal::Frog, Animal::Fox] });
    w.act(Act::Fauna { city: 1, kinds: vec![] });
    // Whatever they had begun on before anyone told them.
    for city in 0..2 {
        w.act(Act::Shoo { city });
        for b in w.cities[city as usize].beasts().to_vec() {
            w.act(Act::Unleash { city, beast: b.id });
        }
    }
    for _ in 0..80 {
        for city in 0..2 {
            w.act(Act::Give { city, pieces: 10 * BLOCK });
        }
        on(&mut w, DAY);
        let c = &w.cities[0];
        assert!(c.beasts().len() <= c.stalls(&w.map.cfg));
    }
    assert!(!w.cities[0].beasts().is_empty(), "nothing tamed in 80 days");
    assert!(w.cities[0].beasts().iter().all(|b| matches!(b.kind, Animal::Frog | Animal::Fox)));
    assert!(w.cities[1].beasts().is_empty() && w.cities[1].taming().is_none());
}

#[test]
fn a_favorite_takes_fewer_tries_and_hurts_nobody() {
    // (tamed, given up, hurt) out of many tries, for cats.
    let tries = |brick: bool| {
        let (mut tamed, mut threw, mut hurt) = (0, 0, 0);
        for seed in 1..=300 {
            let mut w = rivals(seed, |c| { nobody_tames(c); c.animals.tries = 1; });
            for city in 0..2 {
                if (w.cities[city as usize].faction == 0) == brick {
                    w.act(Act::Tame { city, kind: Animal::Cat });
                }
            }
            for n in on(&mut w, DAY) {
                match n {
                    News::Tamed { .. } => tamed += 1,
                    News::Bolted { hurt: h, .. } => { threw += 1; hurt += h as i32; }
                    _ => {}
                }
            }
        }
        (tamed * 100 / (tamed + threw), hurt)
    };
    let (theirs, others) = (tries(true), tries(false));
    println!("favorites {theirs:?}, others {others:?}");
    assert!(theirs.0 > others.0 + 10, "{theirs:?} {others:?}");
    assert_eq!(theirs.1, 0);
    assert!(others.1 > 0, "{others:?}");
}

#[test]
fn a_hungry_city_loses_them() {
    let mut w = rivals(2, |c| { nobody_tames(c); c.animals.stalls = [8; 5]; c.animals.feed_pieces = 10_000_000; });
    give(&mut w, 0, Animal::Fox, 2);
    let news = on(&mut w, 2 * DAY);
    assert!(news.iter().any(|n| matches!(n, News::Bolted { city: 0, tame: true, .. })));
    assert!(w.cities[0].beasts().len() < 2);
}

/// Raids by the first city, won out of all of them. Each side may have mounts.
fn wins(ours: Option<Animal>, theirs: Option<Animal>, wall: usize) -> i32 {
    armed(ours, theirs, wall, None)
}

/// The same with everybody carrying `arms`, if that is given.
fn armed(ours: Option<Animal>, theirs: Option<Animal>, wall: usize, arms: Option<[i64; 4]>) -> i32 {
    let mut won = 0;
    for seed in 1..=300 {
        let mut w = rivals(seed, |c| { nobody_tames(c); c.animals.stalls = [8; 5];
            if let Some(a) = arms { c.arms.usual = [a; 4]; c.arms.adapt_percent = 0; }
        });
        if wall > 0 {
            w.act(Act::Wall { city: 1, tier: wall, to: None });
        }
        if let Some(k) = ours { give(&mut w, 0, k, 8); }
        if let Some(k) = theirs { give(&mut w, 1, k, 8); }
        w.act(Act::Raid { from: 0, to: 1, way: Some(clay_core::city::siege::Way::Gate), goal: None });
        w.run_until(w.now + 3 * DAY);
        balanced(&w);
        won += w.cities[0].totals.raids_won as i32;
    }
    won
}

#[test]
fn riders_fight_better_on_both_sides_and_climbers_get_over_walls() {
    let (none, cats, met) = (wins(None, None, 0), wins(Some(Animal::Cat), None, 0), wins(None, Some(Animal::Cat), 0));
    assert!(cats > none + 15 && met < none - 15, "{none} {cats} {met}");
    // Rabbits are for scouts.
    assert!((wins(Some(Animal::Rabbit), None, 0) - none).abs() < 15);
    // Spiders fight as well as cats, and a wall is less help against them.
    let (cats, spiders) = (wins(Some(Animal::Cat), None, 4), wins(Some(Animal::Spider), None, 4));
    assert!(spiders > cats + 15, "{cats} {spiders}");
    // Bees fight worse than cats, and make up for it by flying over.
    let bees = wins(Some(Animal::Bee), None, 4);
    assert!(bees > cats, "{cats} {bees}");
}

#[test]
fn pikes_are_the_answer_to_riders() {
    // Everybody has the same arms, so only the cats make a difference.
    let help = |arms| armed(Some(Animal::Cat), None, 0, Some(arms)) - armed(None, None, 0, Some(arms));
    let (swords, some, pikes) = (help([100, 0, 0, 0]), help([50, 0, 0, 50]), help([0, 0, 0, 100]));
    println!("riders against swords, some pikes and only pikes: {swords} {some} {pikes}");
    assert!(swords > 15 && some.abs() < 15 && pikes < -15, "{swords} {some} {pikes}");
}

#[test]
fn axolotls_and_silverfish_help_with_the_digging() {
    let dug = |kind: Option<Animal>| {
        (1..=20).map(|seed| {
            let mut w = rivals(seed, |c| { nobody_tames(c); c.animals.stalls = [8; 5]; c.animals.feed_pieces = 0; c.stages.storage_blocks = [1_000_000; 5]; c.stages.max_holdings = [1; 5];
                (c.world.deposit_min_blocks, c.world.deposit_max_blocks) = (5000, 5001);
            });
            if let Some(k) = kind { give(&mut w, 0, k, 5); }
            let ground = |w: &mut World| {
                let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![], range: 0 })).unwrap();
                v["cities"][0]["holdings"].as_array().unwrap().iter().map(|h| h[4].as_i64().unwrap()).sum::<i64>()
            };
            let before = ground(&mut w);
            on(&mut w, 15 * DAY);
            before - ground(&mut w)
        }).sum::<i64>()
    };
    let (none, axolotls, silverfish, cats) = (dug(None), dug(Some(Animal::Axolotl)), dug(Some(Animal::Silverfish)), dug(Some(Animal::Cat)));
    println!("dug in 15 days: {none}, with axolotls {axolotls}, silverfish {silverfish}, cats {cats}");
    assert!(axolotls > none && silverfish > none && cats == none);
}

#[test]
fn raiders_take_their_mounts_along_and_bring_home_some_of_the_losers() {
    let (mut rustled, mut lost) = (0, 0);
    for seed in 1..=30 {
        let mut w = rivals(seed, |c| { nobody_tames(c); c.animals.stalls = [8; 5]; });
        give(&mut w, 0, Animal::Cat, 4);
        give(&mut w, 0, Animal::Chicken, 1);
        give(&mut w, 1, Animal::Rabbit, 4);
        w.act(Act::Raid { from: 0, to: 1, way: None, goal: None });
        assert_eq!((count(&w, 0, Animal::Cat), count(&w, 0, Animal::Chicken)), (0, 1), "chickens stay at home");
        let news = on(&mut w, 4 * DAY);
        assert!(count(&w, 0, Animal::Cat) <= 4);
        lost += (count(&w, 0, Animal::Cat) < 4) as i32;
        let taken: usize = news.iter().map(|n| if let News::Rustled { city: 1, by: 0, animals } = n { animals.len() } else { 0 }).sum();
        assert_eq!(count(&w, 0, Animal::Rabbit), taken);
        assert!(count(&w, 1, Animal::Rabbit) + taken <= 4, "one turned up twice");
        assert_eq!(taken > 0, w.cities[0].totals.raids_won > 0);
        rustled += taken;
    }
    assert!(rustled > 0 && lost > 0, "{rustled} {lost}");
}

#[test]
fn cats_and_chickens_keep_hunters_away() {
    let eaten = |mounts: bool| {
        (1..=30).map(|seed| {
            let mut w = rivals(seed, |c| { nobody_tames(c); c.animals.stalls = [8; 5]; c.predators.night_percent = [30; 5]; });
            if mounts {
                give(&mut w, 0, Animal::Cat, 3);
            }
            w.run_until(w.now + 10 * DAY);
            w.cities[0].totals.eaten
        }).sum::<u32>()
    };
    let (with, without) = (eaten(true), eaten(false));
    assert!(with * 10 < without * 8, "{with} {without}");
}

#[test]
fn players_can_give_and_free_them() {
    let mut w = rivals(3, |c| { nobody_tames(c); c.animals.stalls = [3; 5]; });
    let room = w.cities[0].stalls(&w.map.cfg);
    give(&mut w, 0, Animal::Fox, room + 3);
    assert_eq!(w.cities[0].beasts().len(), room);
    let id = w.cities[0].beasts()[1].id;
    w.act(Act::Unleash { city: 0, beast: id });
    w.act(Act::Unleash { city: 0, beast: 999 });
    assert!(w.cities[0].beasts().len() == room - 1 && w.cities[0].beasts().iter().all(|b| b.id != id));

    w.act(Act::Tame { city: 1, kind: Animal::Cat });
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0, 1], spots: vec![], range: 0 })).unwrap();
    assert_eq!(v["cities"][0]["beasts"][0]["kind"], "fox");
    assert_eq!(v["cities"][1]["taming"]["kind"], "cat");
    w.act(Act::Shoo { city: 1 });
    assert!(w.cities[1].taming().is_none());
    let news = on(&mut w, DAY);
    assert!(!news.iter().any(|n| matches!(n, News::Tamed { city: 1, .. } | News::Bolted { city: 1, .. })), "it came back");
}

#[test]
fn nothing_is_left_of_the_stable_when_a_city_ends() {
    let mut w = rivals(4, |c| { nobody_tames(c); c.animals.stalls = [8; 5]; });
    give(&mut w, 1, Animal::Cat, 4);
    for _ in 0..30 {
        if w.cities[1].collapsed_at.is_some() {
            break;
        }
        w.act(Act::Raid { from: 0, to: 1, way: None, goal: Some(Goal::Destroy) });
        w.act(Act::Join { city: 0, count: 50 });
        on(&mut w, 4 * DAY);
    }
    assert!(w.cities[1].collapsed_at.is_some(), "it still stands");
    assert!(w.cities[1].beasts().is_empty());
}

#[test]
fn saves_with_animals_go_on_exactly_the_same() {
    let mut w = rivals(5, |c| c.animals.stalls = [8; 5]);
    for (i, k) in ALL.into_iter().enumerate() {
        w.act(Act::Beast { city: i as u32 % 2, kind: k });
    }
    w.act(Act::Tame { city: 0, kind: Animal::Spider });
    w.act(Act::Raid { from: 1, to: 0, way: None, goal: None });
    w.run_until(w.now + 500);
    let cfg = w.map.cfg.clone();
    let mut again = World::load(cfg, &w.save().unwrap(), 1).unwrap();
    for x in [&mut w, &mut again] {
        x.run_until(x.now + 20 * DAY);
    }
    assert_eq!(w.fingerprint(), again.fingerprint());
}
