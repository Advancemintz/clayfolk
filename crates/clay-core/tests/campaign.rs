//! Wars with a purpose: getting ready, demanding surrender, and what follows.
use clay_core::city::campaign::Goal;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

/// Two rivals of 30 and nothing else going on. The first gets `more` people.
fn rivals(seed: u64, more: i64, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 2;
    cfg.world.camp_soldiers = 30;
    cfg.world.starter_pieces = 60 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 0, 100);
    }
    edit(&mut cfg);
    let mut w = (seed * 100..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
    w.run_until(3 * DAY);
    w.act(Act::Give { city: 0, pieces: 100 * BLOCK });
    if more > 0 {
        for _ in 0..more / 50 {
            w.act(Act::Join { city: 0, count: 50 });
        }
    }
    w.news = Some(Vec::new());
    w
}

fn news(w: &World, f: impl Fn(&News) -> bool) -> bool {
    w.news.as_ref().unwrap().iter().any(f)
}

/// Runs until something happened, and checks the clay all the way.
fn until(w: &mut World, days: u64, f: impl Fn(&World) -> bool) -> bool {
    for _ in 0..days * 24 {
        w.run_until(w.now + DAY / 24);
        assert_eq!(w.ledger().implied_start(), w.starting_clay());
        if f(w) {
            return true;
        }
    }
    false
}

fn demanded(w: &World) -> bool {
    w.cities[1].demand().is_some()
}

#[test]
fn they_get_ready_before_they_leave() {
    let mut w = rivals(1, 150, |_| {});
    let sent = w.cities[0].totals.raids_sent;
    w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 3 });
    assert!(news(&w, |n| matches!(n, News::Preparing { city: 0, target: 1, goal: Goal::Rule, days: 3, .. })));
    w.run_until(w.now + 2 * DAY);
    let war = w.cities[0].campaign().expect("still getting ready");
    assert!(war.kit.arms > 0 && war.seen > 0, "{war:?}");
    assert_eq!(w.cities[0].totals.raids_sent, sent);
    assert!(until(&mut w, 4, |w| w.cities[0].totals.raids_sent > sent), "never left");
}

#[test]
fn a_great_force_makes_most_give_in_without_a_fight() {
    let (mut peaceful, mut asked, mut paid) = (0, 0, 0);
    for seed in 0..30 {
        let mut w = rivals(seed, 250, |_| {});
        w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 3 });
        if !until(&mut w, 8, demanded) {
            continue;
        }
        asked += 1;
        let people = w.cities[1].population();
        until(&mut w, 1, |w| !demanded(w));
        if news(&w, |n| matches!(n, News::Yielded { city: 1, to: 0, goal: Goal::Rule, fought: false })) {
            peaceful += 1;
            assert_eq!(w.cities[1].overlord, Some(0));
            assert!(w.cities[1].population() >= people, "somebody died");
            assert!(w.cities[0].friends_with(&w.cities[1]));
            // They pay once they have something to spare.
            paid += until(&mut w, 15, |w| news(w, |n| matches!(n, News::Tribute { city: 0, from: 1, .. }))) as usize;
        }
    }
    assert!(asked >= 25 && peaceful * 100 / asked >= 60, "{peaceful} of {asked}");
    assert!(paid * 2 > peaceful, "{paid} of {peaceful} paid");
}

#[test]
fn some_fight_first_and_then_give_in() {
    let mut fought = 0;
    for seed in 0..40 {
        let mut w = rivals(seed, 100, |c| c.factions.iter_mut().for_each(|f| f.pride = 160));
        w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 3 });
        until(&mut w, 9, |w| w.cities[1].overlord.is_some());
        if news(&w, |n| matches!(n, News::Yielded { city: 1, fought: true, .. })) {
            fought += 1;
            assert!(news(&w, |n| matches!(n, News::Raid { city: 1, yielded: true, won: false, razed: 0, .. })));
            assert!(w.cities[1].collapsed_at.is_none());
        }
    }
    assert!(fought > 0);
}

#[test]
fn a_city_can_be_torn_down() {
    let mut w = rivals(2, 200, |_| {});
    let before = w.cities[0].population();
    w.act(Act::War { from: 0, to: 1, goal: Goal::Destroy, days: 2 });
    assert!(until(&mut w, 9, |w| w.cities[1].collapsed_at.is_some()), "it still stands");
    assert!(news(&w, |n| matches!(n, News::Destroyed { city: 1, from: 0 })));
    assert!(!news(&w, |n| matches!(n, News::Yielded { .. })));
    assert!(w.strays.totals.turned_out > 0, "nobody got away");
    assert!(until(&mut w, 3, |w| w.cities[0].totals.raids_won > 0), "nobody came home");
    assert!(w.cities[0].population() > before / 2);
}

/// Somebody big standing next to the smaller side is enough.
#[test]
fn a_player_can_stop_a_war_without_a_blow() {
    let (mut stopped, mut asked) = (0, 0);
    for seed in 0..20 {
        let mut w = rivals(seed, 50, |c| c.campaigns.show_percent = 100);
        w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 2 });
        if !until(&mut w, 8, demanded) {
            continue;
        }
        asked += 1;
        while demanded(&w) {
            w.act(Act::Stand { city: 1 });
            w.run_until(w.now + 100);
        }
        stopped += news(&w, |n| matches!(n, News::Withdrew { city: 1, from: 0 })) as usize;
        until(&mut w, 2, |_| false);
    }
    assert!(asked > 5 && stopped * 100 / asked >= 80, "{stopped} of {asked}");
}

#[test]
fn they_give_up_on_a_war_they_would_lose() {
    let mut w = rivals(3, 0, |_| {});
    for _ in 0..4 {
        w.act(Act::Join { city: 1, count: 50 });
    }
    w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 2 });
    let stock = w.cities[0].totals.called_off;
    assert!(until(&mut w, 10, |w| w.cities[0].totals.called_off > stock), "they went anyway");
    assert!(w.cities[0].campaign().is_none() && w.cities[0].totals.raids_sent == 0);
}

#[test]
fn peace_ends_the_preparations() {
    let mut w = rivals(4, 150, |_| {});
    w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 5 });
    w.run_until(w.now + 2 * DAY);
    w.act(Act::Truce { a: 0, b: 1 });
    assert!(w.cities[0].campaign().is_none());
    assert_eq!(w.ledger().implied_start(), w.starting_clay());
}

/// Nobody rules a ruler's subjects but the one at the top, and all are free when that one is gone.
#[test]
fn nobody_answers_to_a_city_that_answers_to_another() {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.max_camps = 200;
    for seed in 40..43 {
        let mut w = World::new(cfg.clone(), seed, 4);
        let mut ruled = 0;
        for day in 1..=200 {
            w.run_until(day * DAY);
            for c in w.cities.iter().filter(|c| c.collapsed_at.is_none()) {
                if let Some(o) = c.overlord {
                    ruled += 1;
                    let o = &w.cities[o as usize];
                    assert!(o.id != c.id && o.overlord.is_none() && o.collapsed_at.is_none(), "city {} on day {day}", c.id);
                }
            }
        }
        assert!(ruled > 0);
        assert_eq!(w.ledger().implied_start(), w.starting_clay());
    }
}

/// Wars in every state survive saving, and go on the same way.
#[test]
fn a_war_survives_saving() {
    for hours in [30, 80, 90, 96, 100, 110] {
        let mut a = rivals(5, 250, |_| {});
        a.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 3 });
        a.run_until(a.now + hours * DAY / 24);
        let mut b = World::load(a.map.cfg.clone(), &a.save().unwrap(), 1).unwrap();
        for w in [&mut a, &mut b] {
            w.run_until(w.now + 12 * DAY);
        }
        assert_eq!(a.fingerprint(), b.fingerprint(), "saved after {hours} hours");
    }
}

/// What the game shows of it.
#[test]
fn the_game_can_see_a_war_coming() {
    let mut w = rivals(1, 150, |_| {});
    w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 3 });
    w.run_until(w.now + 2 * DAY);
    let ask = clay_core::game::Ask { cities: vec![0, 1], spots: vec![], range: 0 };
    let v = serde_json::to_value(w.view(&ask)).unwrap();
    let war = &v["cities"][0]["campaign"];
    assert!(war[0] == 1 && war[2] == "rule" && war[5].as_i64().unwrap() > 30, "{war}");
    w.act(Act::Raid { from: 0, to: 1, way: None, goal: Some(Goal::Deposit) });
    assert!(until(&mut w, 3, demanded));
    let v = serde_json::to_value(w.view(&ask)).unwrap();
    let army = &v["cities"][1]["demand"];
    assert!(army[0] == 0 && army[1] == "deposit" && army[3].as_i64().unwrap() > 50 && army[5].as_i64().unwrap() > 0, "{army}");
}
