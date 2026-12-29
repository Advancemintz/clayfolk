//! What armies carry, and what it does.
use clay_core::city::arms::{Engine, Foe, Mix};
use clay_core::city::siege::Way;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;
const SWORDS: Mix = [100, 0, 0, 0];
const BOWS: Mix = [0, 100, 0, 0];
const SHIELDS: Mix = [0, 0, 100, 0];
const PIKES: Mix = [0, 0, 0, 100];

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Two rival cities, everyone armed with what `usual` says for their faction.
fn rivals(seed: u64, people: i64, ours: Mix, theirs: Mix, wall: usize, change: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = people;
    cfg.world.starter_pieces = 60 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.arms.adapt_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent) = (100, 100, 0);
    }
    // Or it might build one before they come.
    cfg.walls.pieces[..if wall > 0 { 4 } else { 5 }].fill(0);
    change(&mut cfg);
    let mut w = World::new(cfg, seed, 1);
    // One of the first four, so that each has a style of its own.
    w.cities[0].faction %= 4;
    w.cities[1].faction %= 4;
    if w.cities[0].faction == w.cities[1].faction {
        w.cities[1].faction = (w.cities[0].faction + 1) % 4;
    }
    let (a, b) = (w.cities[0].faction, w.cities[1].faction);
    w.map.cfg.arms.usual[a] = ours;
    w.map.cfg.arms.usual[b] = theirs;
    // Big enough to have every kind of weapon.
    for city in 0..2 {
        w.act(Act::Expand { city, districts: 0 });
    }
    w.run_until(DAY);
    if wall > 0 {
        w.act(Act::Wall { city: 1, tier: wall, to: None });
    }
    w.news = Some(Vec::new());
    assert!(balanced(&w));
    w
}

struct Fight {
    won: bool,
    engine: Option<Engine>,
    wrecked: bool,
    fusers: i64,
    through: i64,
    blown: i64,
    holed: bool,
}

fn fight(w: &mut World, way: Way) -> Option<Fight> {
    let whole = w.cities[1].wall().pieces;
    w.act(Act::Raid { from: 0, to: 1, way: Some(way), goal: None });
    assert!(balanced(w), "{way:?} on the way");
    for _ in 0..60 {
        w.run_until(w.now + DAY / 20);
        let pieces = w.cities[1].wall().pieces;
        let found = w.news.as_ref().unwrap().iter().find_map(|n| match n {
            News::Raid { city: 1, from: Some(0), won, opening: o, .. } =>
                Some(Fight { won: *won, engine: o.engine, wrecked: o.wrecked, fusers: o.fusers, through: o.through, blown: o.blown, holed: pieces < whole }),
            _ => None,
        });
        if found.is_some() {
            assert!(balanced(w), "{way:?} after the fight");
            w.run_until(w.now + 2 * DAY);
            assert!(balanced(w), "{way:?} back home");
            return found;
        }
    }
    None
}

/// How many fights the attackers win, in percent.
fn wins(ours: Mix, theirs: Mix, wall: usize, way: Way, change: impl Fn(&mut Config) + Copy) -> usize {
    let all: Vec<Fight> = (0..150).filter_map(|s| fight(&mut rivals(s, 40, ours, theirs, wall, change), way)).collect();
    assert!(all.len() > 80, "only {} fights", all.len());
    all.iter().filter(|f| f.won).count() * 100 / all.len()
}

#[test]
fn every_weapon_beats_one_other() {
    let even = |c: &mut Config| c.war.party_percent = 40; // as many as defend
    for (good, bad) in [(SWORDS, SHIELDS), (SHIELDS, BOWS), (BOWS, PIKES)] {
        let (with, against) = (wins(good, bad, 0, Way::Gate, even), wins(bad, good, 0, Way::Gate, even));
        println!("{good:?} on {bad:?}: {with}%, the other way round {against}%");
        assert!(with > against + 25, "{good:?} on {bad:?}: {with}% and {against}%");
    }
}

#[test]
fn cities_learn_what_to_bring() {
    let w = rivals(1, 40, SWORDS, SWORDS, 0, |c| c.arms.adapt_percent = 40);
    let (cfg, c) = (&w.map.cfg, &w.cities[0]);
    let foe = |mix, giants| c.mix(cfg, Some(&Foe { mix, giants, guard: 0 }));
    assert_eq!(c.mix(cfg, None), SWORDS);
    assert_eq!(foe(BOWS, 0), [60, 0, 40, 0]);
    assert_eq!(foe(PIKES, 0), [60, 40, 0, 0]);
    assert_eq!(foe(SHIELDS, 0), SWORDS);
    assert_eq!(foe(BOWS, 60), [60, 0, 0, 40], "giants matter more");
    // Whoever is attacked remembers it.
    let mut w = rivals(1, 40, BOWS, SWORDS, 0, |c| c.arms.adapt_percent = 40);
    assert_eq!(w.cities[1].garrison(&w.map.cfg), SWORDS);
    fight(&mut w, Way::Gate).unwrap();
    assert_eq!(w.cities[1].garrison(&w.map.cfg), [60, 0, 40, 0]);
}

#[test]
fn camps_have_only_sticks() {
    let mut w = rivals(3, 40, PIKES, SWORDS, 0, |_| {});
    w.cities[0].stage = 0;
    assert_eq!(w.cities[0].mix(&w.map.cfg, None), SWORDS);
}

/// Each engine makes a wall less of a help, and only a catapult leaves a hole.
#[test]
fn engines_get_past_walls() {
    let more = |c: &mut Config| (c.arms.ballista_percent, c.war.party_percent) = (0, 50);
    let plain = wins(SWORDS, SWORDS, 4, Way::Gate, more);
    for (way, engine) in [(Way::Ladder, Engine::Ladder), (Way::Catapult, Engine::Catapult)] {
        let with = wins(SWORDS, SWORDS, 4, way, more);
        println!("{way:?}: {with}%, without {plain}%");
        assert!(with > plain + 12, "{way:?}: {with}%, without {plain}%");
        let f = (0..60).filter_map(|s| fight(&mut rivals(s, 40, SWORDS, SWORDS, 4, more), way)).find(|f| f.won).unwrap();
        assert!(f.engine == Some(engine) && !f.wrecked && f.holed == (way == Way::Catapult));
    }
}

/// A town with a kiln bakes its wall, and a blast does half as much to it: fusers win fewer fights at one.
#[test]
fn a_baked_wall_takes_a_blast_better() {
    let run = |kiln: bool| {
        let all: Vec<Fight> = (0..150).filter_map(|s| {
            // Only the wall: its soldiers fight as they did.
            let mut w = rivals(s, 40, SWORDS, SWORDS, 4, |c| c.kilns.soldier_percent = 100);
            if kiln {
                w.act(Act::Kiln { city: 1 });
                assert!(w.cities[1].kiln.is_some());
            }
            fight(&mut w, Way::Fuse)
        }).collect();
        assert!(all.len() > 80, "only {} fights", all.len());
        all.iter().filter(|f| f.won).count() * 100 / all.len()
    };
    let (plain, baked) = (run(false), run(true));
    println!("fusers win {plain}% at a wall, and {baked}% at a baked one");
    assert!(baked + 4 < plain, "fusers win {plain}% at a wall, and {baked}% at a baked one");
}

#[test]
fn towers_shoot_engines_down() {
    // In fewer worlds than this it is up to luck.
    let all = |tier| (0..320).filter_map(|s| fight(&mut rivals(s, 40, SWORDS, SWORDS, tier, |_| {}), Way::Catapult)).filter(|f| f.wrecked).count();
    let (stone, great) = (all(3), all(4));
    println!("shot down from a stone wall {stone}, from a great wall {great} of 320");
    assert!(stone > 12 && great > stone + 20);
}

#[test]
fn fusers_blow_up_walls_or_people_but_not_in_the_rain() {
    let run = |wall, theirs, change: fn(&mut Config), rain| {
        let mut sum = (0, 0, 0);
        for s in 0..40 {
            let mut w = rivals(s, 40, SWORDS, theirs, wall, change);
            w.act(Act::Rain { cities: vec![1], raining: rain });
            if let Some(f) = fight(&mut w, Way::Fuse) {
                assert!(f.fusers == 6 && f.through <= 6);
                sum = (sum.0 + f.fusers, sum.1 + f.through, sum.2 + f.blown);
            }
        }
        sum
    };
    let dry = run(0, SWORDS, |_| {}, false);
    let (wet, shot, wall) = (run(0, SWORDS, |_| {}, true), run(0, BOWS, |_| {}, false), run(4, SWORDS, |_| {}, false));
    println!("dry {dry:?}, wet {wet:?}, against bows {shot:?}, at a wall {wall:?}");
    assert!(dry.1 * 100 > dry.0 * 70 && dry.2 == dry.1 * 2);
    assert!(wet.1 * 2 < dry.1 && shot.1 * 4 < dry.1);
    assert!(wall.1 > 0 && wall.2 < wall.1, "the wall takes it first");
}

/// Those who build in mud make them, those of white clay do not, and only with gunpowder and for a wall worth an engine.
#[test]
fn armies_get_ready_for_what_scouts_saw() {
    let mut seen = [false; 4];
    for seed in 0..30 {
        let mut w = rivals(seed, 60, SWORDS, SWORDS, 4, |c| c.arms.use_percent = 100);
        let f = w.cities[0].faction;
        w.act(Act::Goods { city: 0, good: clay_core::city::goods::Good::Gunpowder, count: 20 });
        w.act(Act::War { from: 0, to: 1, goal: clay_core::city::campaign::Goal::Deposit, days: 5 });
        w.run_until(w.now + 4 * DAY);
        let Some(c) = w.cities[0].campaign() else { continue };
        assert!(balanced(&w) && c.kit.engine == Some(Engine::Catapult), "{:?}", c.kit);
        assert_eq!(c.kit.fusers > 0, w.map.cfg.arms.fusers[f] > 0, "{f} {:?}", c.kit);
        seen[f] = true;
        let powder = w.cities[0].goods.count(clay_core::city::goods::Good::Gunpowder);
        assert!(powder >= 20 - c.kit.fusers);
        // Saving and loading keeps all of it.
        let mut again = World::load(w.map.cfg.clone(), &w.save().unwrap(), 1).unwrap();
        w.run_until(w.now + 12 * DAY);
        again.run_until(w.now);
        assert!(balanced(&w) && w.fingerprint() == again.fingerprint());
    }
    assert!(seen[2] && seen[3], "{seen:?}");
}
