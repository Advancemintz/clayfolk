//! Rulers and those who answer to them: what makes for unrest, how an empire
//! breaks up, and who comes after a ruler that is gone.
use clay_core::city::campaign::{Goal, Reason};
use clay_core::city::empire::Cause;
use clay_core::city::siege::Way;
use clay_core::game::Act;
use clay_core::news::News;
use clay_core::opinion::Deed;
use clay_core::world::distance;
use clay_core::{BLOCK, Config, World};
use serde_json::{Value, json};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Four rivals of 40 with nothing else going on.
fn four(seed: u64, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = 4;
    cfg.world.camp_soldiers = 40;
    cfg.world.starter_pieces = 80 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.letters.run_percent = 0;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 0, 100);
    }
    edit(&mut cfg);
    let mut w = (seed * 1000..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| {
        let mut f: Vec<usize> = w.cities.iter().map(|c| c.faction).collect();
        f.sort();
        f.dedup();
        f.len() == 4
    }).unwrap();
    w.news = Some(Vec::new());
    w.run_until(3 * DAY);
    for city in 0..4 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w
}

/// The first rules the others.
fn empire(seed: u64, unrest: i64, edit: impl Fn(&mut Config)) -> World {
    let mut w = four(seed, edit);
    for city in 1..4 {
        w.act(Act::Swear { city, to: 0, unrest });
    }
    w
}

/// Nothing changes how anyone feels, except for what a test turns on again.
fn quiet(cfg: &mut Config) {
    let e = &mut cfg.empires;
    (e.strain, e.hunger, e.defeat, e.no_avatar, e.neglect, e.calm, e.kin, e.awe, e.min_days) = (0, 0, 0, 0, 0, 0, 0, 0, 0);
}

fn days(w: &mut World, n: u64) {
    for _ in 0..n * 24 {
        w.run_until(w.now + DAY / 24);
        assert!(balanced(w));
    }
}

fn unrest(w: &World, city: usize) -> i64 {
    w.cities[city].bond().unrest
}

/// Changes what is in a save.
fn edited(w: &World, f: impl Fn(&mut Value)) -> World {
    let mut v: Value = serde_json::from_slice(&w.save().unwrap()).unwrap();
    f(&mut v);
    let mut again = World::load(w.map.cfg.clone(), v.to_string().as_bytes(), 1).unwrap();
    again.news = Some(Vec::new());
    again
}

fn news(w: &World, f: impl Fn(&News) -> bool) -> bool {
    w.news.as_ref().unwrap().iter().any(f)
}

fn people(w: &mut World, city: u32, count: i64) {
    w.act(Act::Join { city, count });
    w.act(Act::Give { city, pieces: count * 20 });
}

fn end(w: &mut World, city: u32) {
    let all = w.cities[city as usize].population();
    w.act(Act::Borrow { city, count: all });
    for _ in 0..72 {
        if w.cities[city as usize].collapsed_at.is_some() {
            return;
        }
        w.run_until(w.now + DAY / 24);
        let all = w.cities[city as usize].population();
        w.act(Act::Borrow { city, count: all });
    }
    panic!("it is still there");
}

#[test]
fn a_city_that_rules_two_is_a_capital_and_can_rule_more() {
    let mut w = four(1, |c| { quiet(c); c.campaigns.rules = [2; 5]; });
    assert!(!w.capital(0));
    assert_eq!(w.room_to_rule(0), 2);
    w.act(Act::Swear { city: 1, to: 0, unrest: 0 });
    assert!(!w.capital(0));
    w.act(Act::Swear { city: 2, to: 0, unrest: 0 });
    assert!(w.capital(0));
    assert_eq!(w.room_to_rule(0), w.map.cfg.empires.capital_rules);
    assert_eq!(w.room_to_rule(1), 0, "it answers to another");
}

#[test]
fn unrest_dies_down_in_good_times() {
    let mut w = empire(2, 50, |c| { quiet(c); c.empires.calm = 3; });
    days(&mut w, 4);
    assert!((1..4).all(|c| (35..=41).contains(&unrest(&w, c))), "{}", unrest(&w, 1));
}

#[test]
fn ruling_too_many_strains_an_empire() {
    let strained = |easy| {
        let mut w = empire(3, 0, |c| { quiet(c); (c.empires.easy, c.empires.strain) = (easy, 2); });
        days(&mut w, 5);
        (unrest(&w, 1), w.cities[1].bond().cause)
    };
    assert_eq!(strained(3).0, 0);
    let (few, cause) = strained(2);
    assert!(few > 0 && cause == Cause::Strain);
    assert!(strained(1).0 > few);
}

#[test]
fn each_trouble_of_the_ruler_worries_its_subjects() {
    let base = |edit: fn(&mut Config)| empire(4, 0, move |c| { quiet(c); edit(c); });
    // Nothing to eat.
    let mut w = base(|c| c.empires.hunger = 10);
    days(&mut w, 2);
    assert_eq!(unrest(&w, 1), 0);
    let mut w = edited(&w, |v| v["cities"][0]["upkeep_due"] = json!(1_000_000_000));
    let mut worst = 0;
    for _ in 0..2 * 24 {
        days_part(&mut w);
        worst = worst.max(unrest(&w, 1));
    }
    assert!(worst > 0 && w.cities[1].bond().cause == Cause::Hunger);
    // A lost war at home, or away. It counts once.
    for lost in ["beaten_at", "routed_at"] {
        let mut w = base(|c| c.empires.defeat = 30);
        days(&mut w, 2);
        let now = w.now;
        let mut w = edited(&w, |v| v["cities"][0][lost] = json!(now));
        days(&mut w, 3);
        assert_eq!((unrest(&w, 1), w.cities[1].bond().cause), (30, Cause::Defeat), "{lost}");
    }
    // Raiders won against the subject. The others do not mind.
    let mut w = base(|c| c.empires.neglect = 40);
    days(&mut w, 2);
    let now = w.now;
    let mut w = edited(&w, |v| v["cities"][1]["beaten_at"] = json!(now));
    days(&mut w, 2);
    assert_eq!((unrest(&w, 1), unrest(&w, 2), w.cities[1].bond().cause), (40, 0, Cause::Neglect));
}

fn days_part(w: &mut World) {
    w.run_until(w.now + DAY / 24);
}

#[test]
fn an_avatar_keeps_them_in_awe_and_its_end_does_not() {
    let mut w = empire(5, 50, |c| { quiet(c); (c.empires.no_avatar, c.empires.awe) = (10, 5); });
    w.act(Act::Mould { city: 0, kind: clay_core::city::golems::AVATAR });
    let first = w.cities[0].first_avatar_at.is_some();
    days(&mut w, 2);
    assert!(unrest(&w, 1) < 50);
    let (golem, before) = (w.cities[0].avatar().unwrap().id, unrest(&w, 1));
    w.act(Act::Fell { city: 0, golem });
    let now = w.now;
    // One made up for a test may not count as its first.
    let mut w = if first { w } else { edited(&w, |v| v["cities"][0]["first_avatar_at"] = json!(now)) };
    days(&mut w, 2);
    assert!(unrest(&w, 1) > before && w.cities[1].bond().cause == Cause::Avatar);
}

#[test]
fn proud_ones_mind_more() {
    let run = |pride| {
        let mut w = empire(6, 0, |c| { quiet(c); (c.empires.easy, c.empires.strain) = (1, 2); c.factions.iter_mut().for_each(|f| f.pride = pride); });
        days(&mut w, 5);
        unrest(&w, 1)
    };
    assert!(run(200) > run(100));
}

#[test]
fn those_who_had_enough_break_away_together_and_keep_peace() {
    let mut w = empire(7, 0, |c| { quiet(c); c.empires.win_back_percent = 0; c.empires.dare_percent = 0; });
    w.act(Act::Swear { city: 1, to: 0, unrest: 100 });
    w.act(Act::Swear { city: 2, to: 0, unrest: 70 });
    days(&mut w, 2);
    let c = &w.cities;
    assert_eq!([1, 2, 3].map(|i: usize| c[i].overlord), [None, None, Some(0)]);
    assert!(c[1].truce_with(2, w.now) && c[2].truce_with(1, w.now));
    assert!(!c[1].truce_with(0, w.now));
    assert_eq!([1, 2, 3].map(|i: usize| c[i].totals.rebelled), [1, 1, 0]);
    assert!(news(&w, |n| matches!(n, News::Rebelled { city: 2, from: 0, leader: 1, .. })));
}

#[test]
fn nobody_breaks_away_too_soon_or_from_someone_too_strong() {
    let mut w = empire(8, 90, |c| { quiet(c); (c.empires.easy, c.empires.strain) = (0, 5); c.empires.min_days = 5; c.empires.dare_percent = 0; c.empires.win_back_percent = 0; });
    days(&mut w, 4);
    assert!(w.cities[1].overlord.is_some() && unrest(&w, 1) == 100);
    days(&mut w, 3);
    assert!(w.cities[1].overlord.is_none());

    let mut w = four(8, |c| { quiet(c); c.empires.dare_percent = 100; });
    people(&mut w, 0, 400);
    w.act(Act::Swear { city: 1, to: 0, unrest: 100 });
    days(&mut w, 4);
    assert_eq!(w.cities[1].overlord, Some(0), "it is far too strong");
}

#[test]
fn their_old_ruler_marches_to_bring_them_back() {
    let run = |percent| {
        let mut w = four(9, |c| { quiet(c); c.empires.win_back_percent = percent; c.empires.dare_percent = 0; });
        people(&mut w, 0, 200);
        w.act(Act::Swear { city: 1, to: 0, unrest: 100 });
        let mut war = false;
        for _ in 0..20 * 24 {
            days_part(&mut w);
            assert!(balanced(&w));
            war |= w.cities[0].campaign().is_some_and(|c| c.target == 1 && c.reason == Reason::Revolt && c.goal == Goal::Rule);
        }
        (war, w.cities[1].totals.rebelled > 0, w.cities[0].totals.raids_sent)
    };
    assert_eq!(run(0), (false, true, 0));
    let (war, rebelled, raids) = run(100);
    assert!(war && rebelled && raids > 0);
}

#[test]
fn the_strongest_content_subject_takes_over_from_a_ruler_that_is_gone() {
    let mut w = empire(10, 10, |c| { quiet(c); c.empires.heir_stage = 0; c.campaigns.rules = [3; 5]; });
    people(&mut w, 2, 100);
    w.act(Act::Swear { city: 3, to: 0, unrest: 80 });
    end(&mut w, 0);
    let c = &w.cities;
    assert_eq!([1, 2, 3].map(|i: usize| c[i].overlord), [Some(2), None, None], "the unhappy one goes its own way");
    assert_eq!(c[2].totals.inherited, 1);
    assert_eq!(unrest(&w, 1), w.map.cfg.empires.new_ruler);
    assert!(news(&w, |n| matches!(n, News::Heir { city: 2, of: 0, cities: 1 })));
    assert!(balanced(&w));
}

#[test]
fn without_an_heir_all_are_free() {
    let mut w = empire(11, 10, |c| { quiet(c); c.empires.heir_stage = 4; });
    end(&mut w, 0);
    assert!((0..4).all(|c| w.cities[c].overlord.is_none()));
    assert!(news(&w, |n| matches!(n, News::Freed { city: 0, cities: 3 })));
}

#[test]
fn when_a_ruler_gives_in_the_unhappy_do_not_follow() {
    let mut w = four(12, quiet);
    w.act(Act::Swear { city: 2, to: 1, unrest: 80 });
    w.act(Act::Swear { city: 3, to: 1, unrest: 10 });
    w.act(Act::Swear { city: 1, to: 0, unrest: 0 });
    assert_eq!([1, 2, 3].map(|i: usize| w.cities[i].overlord), [Some(0), None, Some(0)]);
}

#[test]
fn the_unhappy_keep_back_tribute() {
    let paid = |unrest| {
        let mut w = four(13, |c| { quiet(c); c.empires.min_days = 100; c.campaigns.tribute_days = 1; });
        w.act(Act::Swear { city: 1, to: 0, unrest });
        w.act(Act::Give { city: 1, pieces: 100 * BLOCK });
        days(&mut w, 2);
        w.cities[1].totals.tribute
    };
    let (happy, unhappy) = (paid(0), paid(60));
    assert!(0 < unhappy && unhappy < happy, "{unhappy} of {happy}");
    assert_eq!(paid(100), 0);
}

#[test]
fn cities_of_one_empire_send_help_as_long_as_they_are_content() {
    let helped = |unrest| {
        let near = |w: &World| distance(w.cities[1].pos, w.cities[2].pos) + 200 < distance(w.cities[1].pos, w.cities[3].pos);
        let mut w = (14..).map(|seed| four(seed, |c| { quiet(c); c.alliances.reach = 100_000; c.empires.min_days = 100; c.factions.iter_mut().for_each(|f| f.pride = 1_000_000); })).find(near).unwrap();
        w.act(Act::Swear { city: 1, to: 0, unrest: 0 });
        w.act(Act::Swear { city: 2, to: 0, unrest });
        w.act(Act::Raid { from: 3, to: 1, way: Some(Way::Gate), goal: Some(Goal::Rule) });
        days(&mut w, 3);
        w.cities[2].totals.rescues
    };
    assert_eq!(helped(90), 0);
    assert_eq!(helped(0), 1);
}

#[test]
fn a_ruler_wants_more_cities_even_without_clay_there() {
    let run = |percent| {
        let mut wars = 0;
        for seed in 0..6 {
            let mut cfg = Config::parse(BALANCE).unwrap();
            cfg.empires.ambition_percent = percent;
            let mut w = World::new(cfg, seed, 0);
            for hour in 0..200 * 4 {
                w.run_until(hour * DAY / 4);
                for c in w.cities.iter().filter_map(|c| c.campaign()).filter(|c| c.reason == Reason::Ambition) {
                    assert_eq!(c.goal, Goal::Rule);
                    wars += 1;
                }
            }
        }
        wars
    };
    assert_eq!(run(0), 0);
    assert!(run(20) > 0);
}

#[test]
fn it_all_survives_saving_and_old_saves_forget_old_defeats() {
    let mut a = empire(15, 40, |_| {});
    for hours in 0..24 {
        let mut b = World::load(a.map.cfg.clone(), &a.save().unwrap(), 1).unwrap();
        a.run_until(a.now + DAY / 24);
        b.run_until(a.now);
        assert_eq!(a.fingerprint(), b.fingerprint(), "saved after {hours} hours");
    }
    let now = a.now;
    let mut old = edited(&a, |v| for c in v["cities"].as_array_mut().unwrap() {
        let c = c.as_object_mut().unwrap();
        assert!(c.remove("bond").is_some() && c.remove("routed_at").is_some());
        c.insert("beaten_at".into(), json!(now / 2));
    });
    days(&mut old, 2);
    assert_eq!(old.cities[1].overlord, Some(0));
    assert!(unrest(&old, 1) < 5, "{}", unrest(&old, 1));
}

#[test]
fn empires_rise_and_break_up_the_same_on_any_number_of_threads() {
    let run = |threads| {
        let mut w = World::new(Config::parse(BALANCE).unwrap(), 3, threads);
        let mut capitals = 0;
        for day in 1..=250 {
            w.run_until(day * DAY);
            capitals += (0..w.cities.len() as u32).filter(|&c| w.capital(c)).count();
            for c in w.cities.iter().filter(|c| c.overlord.is_some()) {
                let o = &w.cities[c.overlord.unwrap() as usize];
                assert!(o.id != c.id && o.overlord.is_none() && o.collapsed_at.is_none());
            }
        }
        assert!(balanced(&w));
        (w.fingerprint(), capitals, w.cities.iter().map(|c| c.totals.rebelled).sum::<u32>())
    };
    let one = run(1);
    assert!(one.1 > 0 && one.2 > 0, "{one:?}");
    assert_eq!(one, run(4));
    assert_eq!(one, run(8));
}

fn trust(w: &World, city: usize, player: &str) -> i64 {
    w.cities[city].relations.iter().find(|r| r.player == player).map_or(0, |r| r.trust)
}

fn befriend(w: &mut World, city: u32, player: &str) {
    for _ in 0..3 {
        w.act(Act::Deed { city, player: player.into(), deed: Deed::Gift, weight: 10 });
    }
}

fn side(w: &mut World, city: u32, player: &str, free: bool) {
    w.act(Act::Side { city, player: player.into(), free });
}

#[test]
fn a_friend_can_talk_a_subject_into_staying() {
    let mut w = empire(20, 0, quiet);
    w.act(Act::Swear { city: 1, to: 0, unrest: 70 });
    side(&mut w, 1, "ann", false);
    assert_eq!(unrest(&w, 1), 70, "they do not know them");
    befriend(&mut w, 1, "ann");
    side(&mut w, 1, "ann", false);
    assert_eq!(unrest(&w, 1), 40);
    assert!(trust(&w, 0, "ann") > 0, "the ruler hears of it");
    // Once is enough for a while, and they do not take both sides.
    side(&mut w, 1, "ann", false);
    side(&mut w, 1, "ann", true);
    assert_eq!(unrest(&w, 1), 40);
    befriend(&mut w, 1, "ben");
    side(&mut w, 1, "ben", true);
    assert_eq!(unrest(&w, 1), 60, "someone else may");
    days(&mut w, 11);
    side(&mut w, 1, "ann", false);
    assert_eq!(unrest(&w, 1), 30, "and they again later");
    // Nobody listens who is content, or answers to nobody.
    befriend(&mut w, 2, "ann");
    side(&mut w, 2, "ann", true);
    assert_eq!(unrest(&w, 2), 0);
    befriend(&mut w, 0, "ann");
    side(&mut w, 0, "ann", true);
    assert_eq!(unrest(&w, 0), 0);
}

/// A subject at the end of its patience whose ruler is a little too strong for it.
fn waiting(seed: u64) -> World {
    let mut w = four(seed, |c| { quiet(c); c.empires.dare_percent = 100; c.empires.win_back_percent = 0; });
    people(&mut w, 0, 120);
    w.act(Act::Swear { city: 1, to: 0, unrest: 85 });
    befriend(&mut w, 1, "ann");
    w
}

#[test]
fn rebels_count_on_a_giant_and_their_ruler_finds_out() {
    let mut w = waiting(21);
    w.act(Act::Swear { city: 1, to: 0, unrest: 100 });
    days(&mut w, 3);
    assert_eq!(w.cities[1].overlord, Some(0), "it does not dare to alone");

    let mut w = waiting(21);
    side(&mut w, 1, "ann", true);
    assert_eq!(unrest(&w, 1), 100);
    assert_eq!(trust(&w, 0, "ann"), 0, "the ruler knows nothing yet");
    let before = trust(&w, 1, "ann");
    // It is saved, and an old save without it still loads.
    let mut w = edited(&w, |v| v["cities"][1]["bond"]["since"] = json!(0));
    edited(&w, |v| { v["cities"][1].as_object_mut().unwrap().remove("sides"); });
    days(&mut w, 3);
    assert_eq!(w.cities[1].overlord, None);
    assert!(news(&w, |n| matches!(n, News::Blamed { city: 0, player, of: 1 } if player == "ann")));
    assert!(trust(&w, 0, "ann") < 0 && trust(&w, 1, "ann") >= before);
}

#[test]
fn those_who_asked_them_to_stay_are_not_to_blame() {
    let mut w = empire(22, 0, |c| { quiet(c); c.empires.dare_percent = 0; c.empires.win_back_percent = 0; });
    w.act(Act::Swear { city: 1, to: 0, unrest: 90 });
    befriend(&mut w, 1, "ann");
    side(&mut w, 1, "ann", false);
    let liked = trust(&w, 0, "ann");
    let mut w = edited(&w, |v| { v["cities"][1]["bond"]["unrest"] = json!(100); v["cities"][1]["bond"]["since"] = json!(0); });
    days(&mut w, 2);
    assert_eq!(w.cities[1].overlord, None);
    assert!(!news(&w, |n| matches!(n, News::Blamed { .. })) && trust(&w, 0, "ann") == liked);
}

/// A city that broke away, with an army of its old ruler outside that `ann` is a friend of.
fn besieged(seed: u64, people_there: i64) -> Option<World> {
    let mut w = four(seed, |c| {
        quiet(c);
        (c.empires.win_back_percent, c.empires.dare_percent, c.empires.courage_percent) = (100, 0, 0);
    });
    people(&mut w, 0, people_there);
    w.act(Act::Swear { city: 1, to: 0, unrest: 100 });
    befriend(&mut w, 0, "ann");
    for _ in 0..15 * 24 {
        days_part(&mut w);
        if w.cities[1].demand().is_some() {
            return Some(w);
        }
    }
    None
}

fn march(w: &mut World, player: &str) {
    w.act(Act::March { city: 1, player: player.into() });
}

fn in_ranks(w: &World) -> usize {
    w.news.as_ref().unwrap().iter().filter(|n| matches!(n, News::InRanks { city: 1, from: 0, .. })).count()
}

#[test]
fn friends_of_the_old_ruler_can_stand_with_its_army() {
    let mut w = (0..20).find_map(|s| besieged(s, 60)).expect("no army ever came");
    assert!(news(&w, |n| matches!(n, News::Demand { city: 1, from: 0, back: true, .. })));
    let (liked, feared) = (trust(&w, 0, "ann"), trust(&w, 1, "ann"));
    march(&mut w, "ben");
    assert_eq!(in_ranks(&w), 0, "a stranger");
    march(&mut w, "ann");
    march(&mut w, "ann");
    assert_eq!(in_ranks(&w), 1, "told more than once");
    assert!(trust(&w, 0, "ann") > liked && trust(&w, 1, "ann") < feared, "nobody minds");
    let after = trust(&w, 0, "ann");
    march(&mut w, "ann");
    assert_eq!(trust(&w, 0, "ann"), after, "thanked twice for one war");

    let ask = clay_core::game::Ask { cities: vec![1], spots: vec![], range: 100 };
    let flags = |w: &mut World| { let v = serde_json::to_value(w.view(&ask)).unwrap(); (v["cities"][0]["demand"][6].clone(), v["cities"][0]["demand"][7].clone()) };
    assert_eq!(flags(&mut w), (json!(true), json!(true)));
    // Saved, and an old save does without.
    let mut again = edited(&w, |_| {});
    assert_eq!(again.fingerprint(), w.fingerprint());
    assert_eq!(flags(&mut again).1, json!(true));
    let mut old = edited(&w, |v| { let c = v["cities"][1].as_object_mut().unwrap(); c.remove("ranks"); c.remove("old_lord"); });
    assert_eq!(flags(&mut old), (json!(false), json!(false)));

    // Any other army is none of their business.
    let mut w = four(3, |c| { quiet(c); c.empires.courage_percent = 0; });
    people(&mut w, 0, 100);
    befriend(&mut w, 0, "ann");
    w.act(Act::War { from: 0, to: 1, goal: Goal::Rule, days: 1 });
    for _ in 0..8 * 24 {
        days_part(&mut w);
        if w.cities[1].demand().is_some() {
            break;
        }
    }
    assert!(w.cities[1].demand().is_some(), "no army came");
    march(&mut w, "ann");
    assert_eq!(in_ranks(&w), 0);
}

#[test]
fn a_giant_in_the_ranks_helps_to_bring_them_back() {
    let run = |with: bool| {
        let (mut came, mut back) = (0, 0);
        for seed in 0..30 {
            let Some(mut w) = besieged(seed, 40) else { continue };
            came += 1;
            while w.cities[1].demand().is_some() {
                if with {
                    march(&mut w, "ann");
                }
                w.run_until(w.now + 100);
                assert!(balanced(&w));
            }
            days(&mut w, 1);
            back += (w.cities[1].overlord == Some(0)) as i32;
        }
        (came, back)
    };
    let (alone, helped) = (run(false), run(true));
    println!("alone {alone:?}, helped {helped:?}");
    assert!(alone.0 >= 10 && alone.0 == helped.0);
    assert!(helped.1 >= alone.1 + alone.0 / 4, "alone {alone:?}, helped {helped:?}");
}

#[test]
fn a_city_can_be_made_to_break_away_at_once() {
    let mut w = empire(5, 0, |c| c.empires.dare_percent = 10_000);
    w.act(Act::Rebel { city: 1 });
    w.act(Act::Rebel { city: 0 });
    assert_eq!([1, 2].map(|i: usize| w.cities[i].overlord), [None, Some(0)]);
    assert!(balanced(&w));
}
