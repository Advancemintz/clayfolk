//! What it does above when a player has broken the King below: the Legion's fire is out, so no more kiln parties
//! come up, and the soft clay below grows back, so the ground near a seep slowly fills again.
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::settings::Settings;
use clay_core::world::distance;
use clay_core::{BLOCK, Config, World};

const DAY: u64 = 24_000;
const BALANCE: &str = include_str!("../../../config/balance.toml");

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

fn world(seed: u64, acts: i64, change: impl Fn(&mut Config)) -> World {
    let mut c = Config::parse(BALANCE).unwrap();
    c.predators.night_percent = [0; 5];
    change(&mut c);
    let mut w = World::new(c, seed, 1);
    w.news = Some(Vec::new());
    w.act(Act::Settings(Settings { acts, ..Settings::default() }));
    w
}

/// A player digs this much out of a deposit. Returns what was really taken.
fn dig(w: &mut World, dep: u32, pieces: i64) -> i64 {
    let before = w.deposit_left(dep).0;
    w.act(Act::Mine { deposit: dep, pieces, player: None });
    before - w.deposit_left(dep).0
}

/// Deposits within this far of an open seep, and how much each has left.
fn near_seeps(w: &World, range: i64) -> Vec<(u32, i64)> {
    let seeps: Vec<_> = w.map.open_seeps().map(|s| s.1).collect();
    (0..w.deposit_count() as u32).filter(|d| seeps.iter().any(|s| distance(*s, w.map.deposits[*d as usize].pos) <= range)).map(|d| (d, w.deposit_left(d).0)).collect()
}

/// Five bosses is all of them. With the King broken nothing of the Legion comes up, and a party on its way is gone.
#[test]
fn the_legion_stays_below_once_the_king_is_broken() {
    assert!(Settings { acts: 5, ..Settings::default() }.ended() && !Settings { acts: 4, ..Settings::default() }.ended());
    let mut w = world(3, 4, |c| c.legion.range = 100_000);
    w.run_until(9 * DAY);
    let l = w.strays.legion.totals;
    assert!(l.parties >= 1 && !w.strays.legion.parties.is_empty(), "no party came up while the King still stood: {l:?}");
    w.act(Act::Settings(Settings { acts: 5, ..Settings::default() }));
    w.news.as_mut().unwrap().clear();
    w.run_until(60 * DAY);
    let after = w.strays.legion.totals;
    assert!(w.strays.legion.parties.is_empty() && w.strays.legion.next_at.is_none() && after.parties == l.parties && after.baked == l.baked, "{l:?} and then {after:?}");
    assert!(!w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::KilnParty { .. } | News::Baked { .. })) && balanced(&w));
    // More than five is five.
    w.act(Act::Settings(Settings { acts: 9, ..Settings::default() }));
    assert!(w.map.cfg.settings.acts == 5);
}

/// Clay comes back into the ground near an open seep, a little a day, and never more than was there when the world
/// began. Far from every seep nothing comes back, and nothing does anywhere while the King stands.
#[test]
fn clay_comes_back_near_a_seep() {
    let quiet = |c: &mut Config| {
        c.strays.packs_per_day = 0;
        c.world.camp_soldiers = 0;
    };
    let mut w = world(5, 4, quiet);
    let range = w.map.cfg.doors.refill_range;
    let near = near_seeps(&w, range);
    assert!(!near.is_empty(), "no deposit lies near a seep in this world");
    // Somebody digs near the seeps, a hundred blocks from each or all there is, and far from them.
    let took: Vec<i64> = near.iter().map(|(d, left)| dig(&mut w, *d, (*left).min(100 * BLOCK))).collect();
    let far: Vec<(u32, i64)> = (0..w.deposit_count() as u32).filter(|d| !near.iter().any(|n| n.0 == *d)).take(40).map(|d| (d, dig(&mut w, d, 10 * BLOCK))).collect();
    assert!(balanced(&w));
    let dug = near_seeps(&w, range);
    w.run_until(30 * DAY);
    assert_eq!(dug, near_seeps(&w, range), "clay came back while the King still stood");

    w.act(Act::Settings(Settings { acts: 5, ..Settings::default() }));
    w.run_until(40 * DAY);
    let a_day = w.map.cfg.doors.refill;
    for (i, (d, left)) in near_seeps(&w, range).into_iter().enumerate() {
        let want = (dug[i].1 + 10 * a_day).min(near[i].1);
        assert!(took[i] == 0 || left == want, "deposit {d} had {} after digging, should have {want} ten days on and has {left}", dug[i].1);
        assert!(left <= near[i].1);
    }
    for (d, took) in &far {
        assert!(*took > 0 && w.deposit_left(*d).0 == w.map.deposits[*d as usize].pieces - took, "clay came back far from every seep");
    }
    assert!(w.strays.totals.refilled > 0 && balanced(&w));
    // Given time, all of it is back, and then no more comes.
    w.run_until(600 * DAY);
    assert!(near_seeps(&w, range) == near && balanced(&w));
    let all = w.strays.totals.refilled;
    w.run_until(620 * DAY);
    assert_eq!(all, w.strays.totals.refilled);
    // With the number at nothing, nothing comes back.
    let mut off = world(5, 5, |c| {
        quiet(c);
        c.doors.refill = 0;
    });
    let d = near_seeps(&off, range)[0].0;
    dig(&mut off, d, 10 * BLOCK);
    off.run_until(20 * DAY);
    assert!(off.strays.totals.refilled == 0 && off.deposit_left(d).0 < off.map.deposits[d as usize].pieces);
}

/// A town that works ground near a seep gets what comes back, and goes on living where it would have run dry.
#[test]
fn a_town_by_a_seep_has_clay_for_good() {
    let (mut stood, mut broken) = (world(7, 4, |c| c.legion.every_days = 0), world(7, 5, |c| c.legion.every_days = 0));
    stood.run_until(300 * DAY);
    broken.run_until(300 * DAY);
    assert!(broken.strays.totals.refilled > 0 && stood.strays.totals.refilled == 0);
    assert!(balanced(&stood) && balanced(&broken));
    // Strays who find nothing go home, some of them, and that is counted apart from those who crumble.
    assert!(broken.strays.totals.home > 0 && stood.strays.totals.home == 0, "{:?}", broken.strays.totals);
}
