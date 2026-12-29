//! What whoever runs the world has chosen.
use clay_core::city::golems::AVATAR;
use clay_core::game::Act;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn world(seed: u64, threads: usize) -> World {
    let mut w = World::new(Config::parse(BALANCE).unwrap(), seed, threads);
    w.parallel_events = 0;
    w
}

/// The clay has to add up every day.
fn go(w: &mut World, days: u64) {
    for _ in 0..days {
        w.run_until(w.now + DAY);
        assert_eq!(w.ledger().implied_start(), w.starting_clay(), "clay changed on day {}", w.now / DAY);
    }
}

fn set(w: &mut World, json: &str) {
    w.act(serde_json::from_str(&format!(r#"{{"act":"settings"{json}}}"#)).unwrap());
}

fn sum(w: &World, f: impl Fn(&clay_core::city::Totals) -> u32) -> u32 {
    w.cities.iter().map(|c| f(&c.totals)).sum()
}

#[test]
fn the_usual_changes_nothing() {
    let (mut a, mut b) = (world(3, 1), world(3, 1));
    set(&mut b, "");
    go(&mut a, 60);
    go(&mut b, 30);
    set(&mut b, r#","camps":100,"wars":100,"giants":true,"avatars":true,"most_camps":100,"reach":5000"#);
    go(&mut b, 30);
    assert_eq!(a.fingerprint(), b.fingerprint());
}

#[test]
fn threads_agree_when_they_change() {
    let run = |threads| {
        let mut w = world(5, threads);
        go(&mut w, 40);
        set(&mut w, r#","camps":200,"wars":300"#);
        go(&mut w, 60);
        set(&mut w, r#","wars":0,"giants":false,"reach":1500"#);
        go(&mut w, 40);
        w.fingerprint()
    };
    assert_eq!(run(1), run(4));
}

#[test]
fn no_new_camps() {
    for (what, few) in [(r#","camps":0"#, 0), (r#","most_camps":0"#, 0)] {
        let mut w = world(1, 1);
        go(&mut w, 40);
        let (camps, cities) = (w.strays.totals.camps, w.cities.len());
        assert!(cities > 3, "nothing to compare with");
        set(&mut w, what);
        go(&mut w, 60);
        assert_eq!(w.strays.totals.camps - camps, few, "{what}");
        // One that a player makes is always welcome.
        w.act(Act::Found { x: 5000, z: 5000, count: 5, made: true, faction: None });
        go(&mut w, 1);
        assert!(w.cities.len() > cities, "{what}: a player's camp was refused");
    }
}

#[test]
fn more_and_fewer_strays() {
    let appeared = |camps: i64| {
        let mut w = world(2, 1);
        set(&mut w, &format!(r#","camps":{camps}"#));
        go(&mut w, 60);
        w.strays.totals.appeared
    };
    let (few, usual, many) = (appeared(40), appeared(100), appeared(200));
    assert!(few * 2 < usual + usual / 4 && many * 2 > usual * 3 && few > 0, "{few}, {usual}, {many}");
}

#[test]
fn nobody_settles_far_out() {
    let mut w = world(4, 1);
    set(&mut w, r#","reach":600,"camps":300"#);
    for _ in 0..100 {
        let known = w.cities.len();
        go(&mut w, 1);
        // They may move later on.
        for (x, z) in w.cities[known..].iter().map(|c| c.pos) {
            assert!((x - 5000).abs().max((z - 5000).abs()) <= 600, "one is at {x} {z}");
        }
    }
    assert!(w.strays.totals.camps > 0, "nobody settled at all");
}

/// Armies on their way finish their trip, and then it stays quiet.
#[test]
fn peace_comes_to_a_running_world() {
    let mut quiet = 0;
    for seed in 1..4 {
        let (mut a, mut b) = (world(seed, 4), world(seed, 4));
        go(&mut a, 200);
        go(&mut b, 200);
        assert!(sum(&b, |t| t.raids_sent) > 0, "a world without any war");
        set(&mut b, r#","wars":0"#);
        go(&mut b, 2);
        // Those already out to rob someone come home.
        let stolen = sum(&b, |t| t.robbed + t.posts_lost);
        let before = sum(&b, |t| t.raids_sent + t.lone_raids + t.campaigns);
        assert!(b.cities.iter().all(|c| c.campaign().is_none()), "still getting ready");
        go(&mut a, 82);
        go(&mut b, 80);
        assert_eq!(sum(&b, |t| t.raids_sent + t.lone_raids + t.campaigns), before);
        assert_eq!(sum(&b, |t| t.robbed + t.posts_lost), stolen, "somebody was robbed");
        quiet += sum(&a, |t| t.raids_sent) - sum(&b, |t| t.raids_sent);
        // And it can end again.
        set(&mut b, r#","wars":300"#);
        go(&mut b, 60);
        assert!(sum(&b, |t| t.raids_sent) > 0);
    }
    assert!(quiet > 0, "nobody would have fought anyway");
}

#[test]
fn fierce_ones_fight_more() {
    let raids = |wars: i64| (1..9).map(|seed| {
        let mut w = world(seed, 4);
        set(&mut w, &format!(r#","wars":{wars}"#));
        go(&mut w, 200);
        println!("wars {wars}, seed {seed}: {} raids, {} alive of {}", sum(&w, |t| t.raids_sent), w.cities.iter().filter(|c| c.collapsed_at.is_none()).count(), w.cities.len());
        sum(&w, |t| t.raids_sent)
    }).sum::<u32>();
    let (usual, fierce) = (raids(100), raids(300));
    // They run out of cities worth going for, so it is not three times as many.
    assert!(fierce * 100 > usual * 120, "{fierce} raids instead of {usual}");
}

#[test]
fn giants_and_avatars_can_be_left_out() {
    let mut w = world(6, 1);
    set(&mut w, r#","giants":false"#);
    go(&mut w, 150);
    assert_eq!(sum(&w, |t| t.golems) , sum(&w, |t| t.avatars));

    // One that is being shaped goes back into the store, with its diamonds.
    let c = w.cities.iter().find(|c| c.collapsed_at.is_none() && c.moulding().is_none() && c.avatar().is_none()).unwrap().id;
    w.act(Act::Give { city: c, pieces: 200 * BLOCK });
    w.act(Act::Shape { city: c });
    assert_eq!(w.cities[c as usize].moulding().unwrap().kind, AVATAR);
    set(&mut w, r#","avatars":false,"giants":false"#);
    go(&mut w, 1);
    assert!(w.cities[c as usize].moulding().is_none());
    go(&mut w, 30);
    assert!(w.cities[c as usize].avatar().is_none());

    // And those that are there stay.
    // Not every camp is still where it was 45 days on: some move and leave the work behind.
    let mut w = (6..16).map(|seed| {
        let mut w = world(seed, 1);
        go(&mut w, 5);
        w.act(Act::Shape { city: 0 });
        go(&mut w, 40);
        w
    }).find(|w| !w.cities[0].golems().is_empty()).expect("no camp finished its avatar");
    let had = w.cities[0].golems().len();
    set(&mut w, r#","avatars":false,"giants":false"#);
    go(&mut w, 1);
    assert!(had > 0 && w.cities[0].golems().len() == had, "{had} giants became {}", w.cities[0].golems().len());
}

#[test]
fn nonsense_does_no_harm() {
    let mut w = world(7, 1);
    set(&mut w, r#","camps":-5,"wars":-300,"reach":-1,"most_camps":0"#);
    go(&mut w, 20);
    set(&mut w, r#","camps":9000000000000000000,"wars":9000000000000000000,"reach":9000000000000000000"#);
    go(&mut w, 20);
}

/// Without wars, small places move in with bigger ones, and great cities still come about.
#[test]
fn peace_brings_great_cities_too() {
    let mut w = world(3, 4);
    set(&mut w, r#","wars":0"#);
    go(&mut w, 400);
    assert_eq!(sum(&w, |t| t.raids_sent), 0);
    assert!(sum(&w, |t| t.merged) > 0, "nobody moved in with anybody");
    assert!(w.cities.iter().any(|c| c.great_at.is_some()), "no great city");
}

/// Somebody who has made friends with a camp finds it where it was.
#[test]
fn a_camp_that_knows_a_player_stays() {
    let moved = |seed: u64, known: bool| {
        let mut c = Config::parse(BALANCE).unwrap();
        (c.peace.join_percent, c.peace.reach) = (0, 100_000);
        // Nobody leaves out of need, or because too few of them are left: only the wish to live together is left.
        c.status.poor = -1;
        c.predators.give_up_below = 0;
        let mut w = World::new(c, seed, 2);
        set(&mut w, r#","wars":0"#);
        go(&mut w, 60);
        let before: Vec<u32> = w.cities.iter().filter(|c| c.collapsed_at.is_none() && c.bound_for().is_none() && c.stage <= 1).map(|c| c.id).collect();
        assert!(before.len() > 5);
        if known {
            for &id in &before {
                w.act(serde_json::from_str(&format!(r#"{{"act":"deed","city":{id},"player":"p","deed":"seen"}}"#)).unwrap());
            }
        }
        // Only now do they begin to look.
        w.map.cfg.peace.join_percent = 100;
        go(&mut w, 15);
        before.iter().filter(|&&id| w.cities[id as usize].totals.merged > 0 || w.cities[id as usize].bound_for().is_some()).count()
    };
    // Not in every world does a camp want to move in those few days.
    let (free, known): (usize, usize) = (5..9).map(|seed| (moved(seed, false), moved(seed, true))).fold((0, 0), |a, b| (a.0 + b.0, a.1 + b.1));
    assert!(free > 0, "nobody moved");
    assert_eq!(known, 0);
}
