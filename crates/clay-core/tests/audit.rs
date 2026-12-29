//! Things that were found wrong when the whole mod was looked over, so that they stay right.
use clay_core::city::siege::Way;
use clay_core::city::trade::Ware;
use clay_core::game::{Act, Ask};
use clay_core::news::News;
use clay_core::world::distance;
use clay_core::{BLOCK, Config, World};

const BALANCE: &str = include_str!("../../../config/balance.toml");
const DAY: u64 = 24_000;

fn balanced(w: &World) -> bool {
    w.ledger().implied_start() == w.starting_clay()
}

/// Rivals of 40 who have a village each, with nothing else going on.
fn rivals(seed: u64, camps: usize, edit: impl Fn(&mut Config)) -> World {
    let mut cfg = Config::parse(BALANCE).unwrap();
    cfg.world.starting_camps = camps;
    cfg.world.camp_soldiers = 40;
    cfg.world.starter_pieces = 80 * BLOCK;
    cfg.strays.packs_per_day = 0;
    cfg.predators.night_percent = [0; 5];
    cfg.predators.trip_ppm = 0;
    cfg.predators.per_100_blocks_ppm = 0;
    cfg.diplomacy.ask_percent = 0;
    cfg.trade.rob_reach = 5000;
    for f in &mut cfg.factions {
        (f.attack, f.defense, f.raid_percent, f.pride) = (100, 100, 0, 100);
    }
    edit(&mut cfg);
    let mut w = (seed * 1000..).map(|s| World::new(cfg.clone(), s, 1)).find(|w| {
        let mut f: Vec<usize> = w.cities.iter().map(|c| c.faction).collect();
        f.sort();
        f.dedup();
        f.len() == camps
    }).unwrap();
    w.news = Some(Vec::new());
    w.run_until(3 * DAY);
    for city in 0..camps as u32 {
        w.act(Act::Give { city, pieces: 60 * BLOCK });
    }
    w
}

fn gems(w: &mut World) -> i64 {
    let v = serde_json::to_value(w.view(&Ask { cities: vec![0], spots: vec![w.cities[0].pos], range: 100 })).unwrap();
    v["cities"][0]["gems"][0].as_i64().unwrap_or_else(|| panic!("{}", v["cities"][0]))
}

#[test]
fn a_great_city_finds_diamonds_as_often_as_the_settings_say() {
    // Three times as often as once in 4 days, which is not the same as every day.
    let (mut days, mut found) = (0, 0);
    for seed in 0..12 {
        let mut cfg = Config::parse(BALANCE).unwrap();
        cfg.world.starting_camps = 1;
        cfg.strays.packs_per_day = 0;
        (cfg.golems.gem_days, cfg.altars.gem_haste, cfg.golems.gems) = (4, 3, 100);
        let mut w = World::new(cfg, seed, 1);
        w.act(Act::Expand { city: 0, districts: 6 });
        let had = gems(&mut w);
        w.run_until(w.now + 40 * DAY);
        (days, found) = (days + 40, found + gems(&mut w) - had);
    }
    assert!((found * 100 / days - 75).abs() < 10, "{found} in {days} days");
}

#[test]
fn an_army_takes_as_long_as_the_way_to_the_city() {
    let mut fought = 0;
    for seed in 1..8 {
        let mut w = rivals(seed, 2, |_| {});
        let walk = distance(w.cities[0].pos, w.cities[1].pos) as u64 * w.map.cfg.work.ticks_per_block as u64;
        let left = w.now;
        w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
        while w.now < left + walk {
            assert!(!w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Raid { .. })), "there after {} of {walk}", w.now - left);
            w.run_until(w.now + 100);
        }
        w.run_until(w.now + 200);
        fought += w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Raid { from: Some(0), .. })) as i32;
        assert!(!w.cities[0].at_home());
        w.run_until(left + 2 * walk + 400);
        assert!(w.cities[0].at_home() && balanced(&w));
    }
    assert!(fought >= 5, "only {fought} of 7 fought");
}

#[test]
fn nobody_fights_a_city_that_joined_their_own_ruler_on_the_way() {
    for joins in [false, true] {
        let mut w = rivals(2, 3, |_| {});
        w.act(Act::Swear { city: 1, to: 0, unrest: 0 });
        let people = w.cities[1].population();
        w.act(Act::Raid { from: 1, to: 2, way: Some(Way::Gate), goal: None });
        assert!(!w.cities[1].at_home());
        if joins {
            w.act(Act::Swear { city: 2, to: 0, unrest: 0 });
        }
        for _ in 0..300 {
            w.run_until(w.now + 100);
            if w.cities[1].at_home() {
                break;
            }
        }
        let fought = w.news.as_ref().unwrap().iter().any(|n| matches!(n, News::Raid { from: Some(1), .. }));
        assert_eq!(fought, !joins);
        assert!(balanced(&w) && w.cities[1].at_home());
        assert!(!joins || w.cities[1].population() >= people, "somebody was lost");
    }
}

#[test]
fn those_who_are_away_neither_march_nor_defend() {
    let mut w = rivals(3, 2, |_| {});
    for city in 0..2 {
        for ware in [Ware::Stone, Ware::Wood] {
            w.act(Act::Outpost { city, ware });
        }
    }
    w.act(Act::Trade { from: 0, to: 1 });
    let c = &w.cities[0];
    let (all, here) = (c.population(), c.at_hand());
    assert!(here + 3 <= all, "{here} of {all}");
    w.act(Act::Raid { from: 0, to: 1, way: Some(Way::Gate), goal: None });
    let party = here * w.map.cfg.war.party_percent / 100;
    assert!(party < all * w.map.cfg.war.party_percent / 100, "the same either way");
    let mut most = 0;
    for _ in 0..500 {
        most = w.cities[1].at_hand();
        w.run_until(w.now + 100);
        let found = w.news.as_ref().unwrap().iter().find_map(|n| match n {
            News::Raid { attackers, defenders, .. } => Some((*attackers, *defenders)),
            _ => None,
        });
        if let Some((attackers, defenders)) = found {
            assert_eq!(attackers, party);
            assert!(defenders <= most + 2, "{defenders} fought, but only {most} were there");
            return;
        }
    }
    panic!("no fight, with {most} at home");
}

/// Everything a soldier was made of can be picked up again here, so nothing may go missing.
#[test]
fn friends_bring_home_what_is_left_of_the_fallen() {
    for attack in [1, 100, 1_000_000] {
        let mut w = rivals(4, 2, |c| {
            c.clay.fallen_pieces = c.clay.soldier_pieces;
            c.factions.iter_mut().for_each(|f| f.attack = attack);
        });
        w.act(Act::Outpost { city: 0, ware: Ware::Clay });
        w.act(Act::Trade { from: 0, to: 1 });
        w.run_until(w.now + 100);
        w.act(Act::Rob { from: 1, to: 0 });
        w.act(Act::Foray { from: 1, to: 0 });
        let mut news = Vec::new();
        for _ in 0..600 {
            w.run_until(w.now + 100);
            assert!(balanced(&w));
            news.append(w.news.as_mut().unwrap());
        }
        assert!(news.iter().any(|n| matches!(n, News::Robbed { .. })) && news.iter().any(|n| matches!(n, News::Plundered { .. })), "{news:?}");
        assert_eq!([w.cities[0].totals.fallen, w.cities[1].totals.fallen], [0, 0], "attack {attack}");
    }
}
