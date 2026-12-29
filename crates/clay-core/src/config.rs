//! Balance numbers, loaded from `config/balance.toml`.
use crate::city::golems::{COLOSSUS, KINDS};
use serde::Deserialize;

macro_rules! section {
    ($name:ident { $($(#[$a:meta])* $f:ident : $t:ty),* $(,)? }) => {
        #[derive(Clone, Debug, Deserialize)]
        #[serde(deny_unknown_fields)]
        pub struct $name { $($(#[$a])* pub $f: $t),* }
    };
}

section!(Config {
    world: WorldCfg, stages: Stages, clay: Clay, work: Work, scouting: Scouting,
    outposts: Outposts, moving: Moving, predators: Predators, war: War,
    strays: StrayCfg, giants: Giants,
    #[serde(default)] golems: Golems, #[serde(default)] hearts: Hearts, #[serde(default)] colossus: Colossus, #[serde(default)] walls: Walls, #[serde(default)] siege: Siege,
    #[serde(default)] status: StatusCfg, #[serde(default)] diplomacy: Diplomacy, #[serde(default)] trade: TradeCfg, #[serde(default)] letters: LetterCfg, #[serde(default)] arms: Arms, #[serde(default)] tools: ToolCfg, #[serde(default)] gear: GearCfg, #[serde(default)] mines: MineCfg, #[serde(default)] waking: WakingCfg,
    #[serde(default)] districts: Districts, #[serde(default)] wonders: Wonders, #[serde(default)] altars: Altars, #[serde(default)] boxed: Boxed,
    #[serde(default)] campaigns: Campaigns, #[serde(default)] animals: Animals,
    #[serde(default)] posts: Posts, #[serde(default)] supply: SupplyCfg,
    #[serde(default)] alliances: Alliances, #[serde(default)] tribute: Tribute, #[serde(default)] empires: Empires, #[serde(default)] sides: Sides, #[serde(default)] peace: Peace,
    #[serde(default)] living: Living,
    #[serde(default)] rumors: Rumors,
    #[serde(default)] lone: LoneCfg, #[serde(default)] avatar: AvatarCfg,
    #[serde(default)] doors: Doors,
    #[serde(default)] kilns: Kilns, #[serde(default)] legion: LegionCfg,
    factions: Vec<Faction>,
    /// Not from the file: the game sends these.
    #[serde(skip)] settings: crate::settings::Settings,
});
section!(WorldCfg {
    size: i64, starting_camps: usize, max_camps: usize, camp_spacing: i64,
    camp_clay_max: i64, explored_start: i64, explored_per_day: i64, camp_soldiers: i64, starter_pieces: i64,
    deposits: usize, deposit_min_blocks: i64, deposit_max_blocks: i64,
    window_ticks: u64, day_ticks: u64, work_ticks: u64,
});
section!(Stages {
    soldiers: [i64; 5], total_blocks: [i64; 5], max_population: i64,
    storage_blocks: [i64; 5], max_holdings: [usize; 5], reach: [i64; 5],
    town_deposits: u32, city_outposts: u32, demote_percent: i64,
});
section!(Clay {
    soldier_pieces: i64, fallen_pieces: i64, upkeep_days: i64, crack_days: i64,
    leave_percent: i64, reserve_days: i64, lookahead_days: [i64; 5], renew_pieces: i64,
    renew_ticks: i64, renew_worker_percent: i64, renew_people: i64,
});
section!(Work {
    ticks_per_block: i64, dig_pieces: i64, dig_ticks_per_piece: i64, haul_pieces: i64,
    build_pieces: i64, build_ticks: i64, birth_ticks: u64, idle_ticks: i64,
    hungry_slow_percent: i64, rain_slow_percent: i64,
});
section!(Scouting { min_distance: i64, max_distance: i64, vision: i64 });
section!(Outposts { distance: i64, pieces: i64 });
section!(Moving { max_distance: i64, stock_days: i64, carry_pieces: i64, slow_percent: i64 });
section!(Predators { trip_ppm: i64, per_100_blocks_ppm: i64, max_per_day: i64, min_population: i64, stage_percent: [i64; 5], night_percent: [i64; 5], give_up_below: i64 });
section!(StrayCfg {
    packs_per_day: i64, pack_max: i64, max_bands: usize, carry_pieces: i64, step_ticks: u64,
    walk: i64, notice: i64, hunted_percent: i64, patience_steps: i64, fight_percent: i64,
    bold_ratio: i64, attack: i64, founders: i64, found_percent: i64, kin_percent: i64,
});
section!(War {
    min_population: i64, party_percent: i64, defend_percent: i64, retreat_percent: i64,
    cooldown_days: i64, loot_pieces: i64, razed_percent: i64,
    quarrel_percent: i64, quarrel_reach: i64,
});
section!(Giants {
    alarm_ticks: u64, study_ticks: u64, patience: i64, trust_fades_days: i64, news_range: i64,
    befriend_trust: i64, forgive_trust: i64,
});
// `pride` is how hard it is to make them give in, and `goals` how often they go
// to war for a deposit, to rule and to destroy.
// `approaches` is what it tries on a giant, in order. `stubborn` is how many
// failures it takes to change its mind.
section!(Faction {
    name: String, raid_percent: i64, attack: i64, defense: i64,
    approaches: Vec<crate::opinion::Approach>, stubborn: i64,
    #[serde(default = "pride")] pride: i64, #[serde(default = "goals")] goals: [i64; 3],
});
/// How a faction builds and fights: bricks, terracotta, mud or porcelain. There are four
/// styles for all the colours, in turn.
pub fn style(faction: usize) -> usize {
    faction % 4
}

fn pride() -> i64 {
    100
}
fn goals() -> [i64; 3] {
    [40, 45, 15]
}

// Wars with a purpose. This section may be left out of the file. `days` and
// `rules` have one entry per stage.
section!(Campaigns {
    days: [u64; 5], patience_days: u64, arms_pieces: i64, arms_percent: i64, courage_percent: i64,
    prize_blocks: i64, grudge_days: u64, rules: [usize; 5], show_percent: i64, demand_ticks: u64,
    turn_percent: i64, fear_percent: i64, waver_percent: i64, gift_percent: i64, sack_pieces: i64, giant_units: i64,
    tribute_days: u64, tribute_percent: i64, tribute_ticks: u64,
});

impl Default for Campaigns {
    fn default() -> Self {
        Campaigns {
            days: [0, 1, 3, 5, 7],    // to get ready
            patience_days: 4,         // they wait longer if the other side looks too strong
            arms_pieces: 4,           // for each soldier who goes
            arms_percent: 20,         // better fighters, with all of them armed
            courage_percent: 115,     // of the other side's strength, or they stay home
            prize_blocks: 40,         // that a city must be worth, without a grudge
            grudge_days: 15,
            rules: [0, 0, 1, 2, 3],   // cities it can rule, and one more for each district
            show_percent: 150,        // stronger than this, they need no tricks
            demand_ticks: 1200,       // to think about it
            turn_percent: 80,         // weaker than this, the army leaves again
            fear_percent: 120,        // stronger than this, some give in
            waver_percent: 75,        // of the defenders left, when they think again
            gift_percent: 25,         // of the store, from those who give in
            sack_pieces: 128,          // that each soldier carries off from a city torn down
            giant_units: 80,          // soldiers a player is worth, standing by a city
            tribute_days: 5,
            tribute_percent: 50,      // of what those who answer to another can spare
            tribute_ticks: 2400,      // on the road
        }
    }
}

// What cities hear about players and rivals. This section may be left out of the file too.
section!(Rumors {
    hops: u32, most: usize, forget_days: u64, grow_percent: i64, twist_percent: i64,
    trust_each: i64, trust_most: i64, calm_trust: i64, warned_percent: i64,
});

impl Default for Rumors {
    fn default() -> Self {
        Rumors {
            hops: 4,            // from city to city, before nobody passes it on
            most: 8,            // that a city remembers
            forget_days: 12,
            grow_percent: 40,   // each time it is told
            twist_percent: 10,  // to get it the wrong way round, if they were not there themselves
            trust_each: 2,      // for each bit of it, up to 20 bits
            trust_most: 25,     // that hearsay is worth, for or against someone they never met
            calm_trust: 10,     // with this much they do not hide at first sight
            warned_percent: 50, // as ready for peace, with a rival their friends warned them about
        }
    }
}

// Animals to ride. This section may be left out of the file. Most lists have
// one entry per kind: chicken, rabbit, cat, fox, frog,
// spider, bee, axolotl, silverfish.
section!(Animals {
    stalls: [usize; 5], liking: [i64; 9], chance: [i64; 9], favorite_percent: i64, tries: u32, tame_ticks: u64,
    hurt_percent: i64, wait_days: u64, bait_pieces: i64, feed_pieces: i64,
    strength: [i64; 9], most_help_percent: i64, climbers: [i64; 9], loot_pieces: [i64; 9],
    guard_percent: [i64; 9], most_guard_percent: i64, scout_percent: i64, capture_percent: i64,
    dig_percent: [i64; 9], most_dig_percent: i64, pike_stops_percent: i64,
});

impl Default for Animals {
    fn default() -> Self {
        Animals {
            stalls: [0, 0, 1, 3, 5],           // for each stage, and one more for each district
            liking: [2, 3, 3, 2, 3, 3, 3, 2, 2],        // which they would rather have, and four times that for a favorite
            chance: [70, 50, 35, 40, 45, 35, 40, 50, 35],  // percent, each time they try
            favorite_percent: 30,              // better, with a favorite
            tries: 3,
            tame_ticks: 9000,
            hurt_percent: 15,                  // of failures cost a soldier, but never with a favorite
            wait_days: 5,                      // between animals
            bait_pieces: 16,
            feed_pieces: 2,                    // a day, and half that for a favorite
            strength: [0, 0, 2, 1, 1, 2, 1, 0, 1],      // soldiers that one is worth in a fight
            most_help_percent: 25,
            climbers: [0, 0, 0, 0, 2, 4, 4, 0, 3],      // soldiers that one gets over a wall
            loot_pieces: [0, 0, 0, 48, 0, 0, 0, 0, 0],  // that one gets away with, on top of the usual
            guard_percent: [10, 0, 20, 0, 0, 0, 0, 0, 0], // fewer people eaten, for each
            most_guard_percent: 60,
            scout_percent: 60,                 // of the time, on a rabbit
            capture_percent: 50,               // of the stable goes to raiders who win
            dig_percent: [0, 0, 0, 0, 0, 0, 0, 5, 4], // faster digging, for each
            most_dig_percent: 20,
            pike_stops_percent: 200,           // of what riders are worth, against nothing but pikes
        }
    }
}

// Clay giants. Each list has one entry per kind: brute, golem. The whole section
// may be left out of the file, and then these numbers apply.
section!(Golems {
    cost_blocks: [i64; KINDS], health: [i64; KINDS], strength: [i64; KINDS],
    stage: [usize; KINDS], most: [usize; KINDS], days: [u64; KINDS], mend_percent: i64,
    war_percent: i64, gems: i64, gem_days: i64, avatar_rest_days: u64, avatar_haul_blocks: i64, avatar_known_trust: i64,
});

impl Default for Golems {
    fn default() -> Self {
        Golems {
            cost_blocks: [8, 40, 100], // brute, golem, avatar
            health: [40, 150, 160],
            strength: [6, 25, 35], // soldiers it is worth in a fight, at full health
            stage: [3, 4, 4],  // town, city, and an avatar takes a great city
            most: [2, 1, 1],   // per city
            days: [1, 3, 12],  // to shape one
            mend_percent: 20,  // of full health a day, for clay
            // Chance a day that a city with a golem starts a war, times its
            // faction's raid_percent.
            war_percent: 8,
            gems: 8,                // diamonds in an avatar
            gem_days: 4,            // for a great city to come across one, on average
            avatar_rest_days: 30,   // after losing one, before they start another
            avatar_haul_blocks: 4,  // of clay it brings home on a day without war
            avatar_known_trust: 30, // liked or hated this much, a player is worth copying
        }
    }
}

// The greatest of clay giants. Its numbers are like those of the others, but it never
// goes on raids. This section may be left out of the file too.
section!(Colossus { cost_blocks: i64, health: i64, strength: i64, days: i64, crew: i64, think_days: i64, spoil_percent: i64, rest_days: u64, give_blocks: i64, hands: usize, shift_ticks: i64 });

impl Default for Colossus {
    fn default() -> Self {
        Colossus {
            cost_blocks: 150, health: 400,
            strength: 60, // soldiers it is worth in a fight, at full health
            days: 20,          // of work in the pit
            crew: 40,          // people at home that it takes to work on it
            think_days: 60,    // for a capital that could start on one to do so, on average
            spoil_percent: 25, // of what lies in the pit is lost to winning raiders
            rest_days: 60,     // after losing one, before they start another
            give_blocks: 20,   // the most that one city adds in a day
            hands: 20,         // who shape it at the same time
            shift_ticks: 2000,
        }
    }
}

// What beats in a golem, one number each for fire, echo and sea, and what rain does to
// brutes and golems. This section may be left out of the file too.
section!(Hearts { find_days: i64, most: usize, strength_percent: [i64; 3], wet_percent: i64 });

impl Default for Hearts {
    fn default() -> Self {
        Hearts {
            find_days: 40, // for a city with a golem that has none to come across one, on average
            most: 3,       // kept in store
            strength_percent: [20, 20, 5], // more than its size says
            wet_percent: 30, // weaker in the rain, unless its heart keeps it dry
        }
    }
}

// City walls, one entry per stage. Sizes are in visible pieces. This section may
// be left out of the file too.
section!(Walls {
    pieces: [i64; 5], defense_percent: [i64; 5], breach_percent: i64, store_percent: i64, start_percent: i64,
    builders_percent: i64, links: usize, link_reach: i64, link_pieces: i64, outer_percent: i64,
});

impl Default for Walls {
    fn default() -> Self {
        Walls {
            // Nothing, a stick fence, earth and logs, stone, a thick wall with a walkway.
            pieces: [0, 600, 3200, 6400, 14_400],
            defense_percent: [0, 5, 15, 30, 50], // when whole, against soldiers
            breach_percent: 25,   // of the ring, lost with a battle
            store_percent: 40,    // clay is spared only when the store is this full
            start_percent: 33,    // of a great wall goes up without waiting for that
            builders_percent: 25, // of the soldiers, at most
            links: 3,             // long walls per city
            link_reach: 2500,     // blocks
            link_pieces: 12,      // per block of length
            outer_percent: 350,   // both walls of a great city, next to one alone
        }
    }
}

// How raiders get past walls. This section may be left out of the file too.
section!(Boxed {
    patience_ticks: u64, retry_days: u64, stubborn_percent: i64, hungry_percent: i64, outnumbered_percent: i64, grudge_percent: i64,
});

impl Default for Boxed {
    fn default() -> Self {
        Boxed {
            patience_ticks: 12_000, // half a day for somebody to let them out
            retry_days: 10,         // before they claim a deposit again that was behind a wall
            // How likely they are to join rather than die: 100, less this for each point of their faction's `stubborn`,
            stubborn_percent: 12,
            // more if they are hungry, or facing at least twice as many,
            hungry_percent: 20,
            outnumbered_percent: 10,
            // and less if the two cities have fought lately. With a truce they always join.
            grudge_percent: 20,
        }
    }
}

// What armies carry. This section may be left out of the file too.
section!(Arms {
    usual: [[i64; 4]; 4], adapt_percent: i64, edge_percent: i64, pike_percent: i64,
    fusers: [i64; 4], most_fusers: i64, fusers_a_day: i64, stop_percent: i64, wet_percent: i64,
    blast_percent: i64, blast_soldiers: i64, blast_walls: [i64; 4],
    engine_guard: i64, use_percent: i64, ladder_percent: i64, catapult_percent: i64, ballista_percent: i64,
});

impl Default for Arms {
    fn default() -> Self {
        Arms {
            // Swords, bows, shields and pikes, for each style of faction in turn.
            usual: [[30, 20, 40, 10], [35, 40, 15, 10], [50, 15, 10, 25], [25, 40, 25, 10]],
            adapt_percent: 40,     // take up whatever beats the other side
            edge_percent: 40,      // better, if everyone met the kind they beat
            pike_percent: 50,      // better against giants, if everyone had a pike
            fusers: [5, 5, 15, 0], // for every 100 who go to war
            most_fusers: 8,
            fusers_a_day: 2,
            stop_percent: 20,      // of fusers never get there, and one more for each percent of bows
            wet_percent: 50,       // more of them in the rain
            blast_percent: 20,     // of the wall's help, gone with each fuser
            blast_soldiers: 2,     // lost to each, where there is no wall
            blast_walls: [50, 100, 100, 100], // how much of a blast each faction's walls feel
            engine_guard: 12,      // percent that a wall helps, before it is worth an engine
            use_percent: 80,       // of those who have one plan on using it
            ladder_percent: 60,    // of the wall's help left with a ladder
            catapult_percent: 45,  // and with a catapult
            ballista_percent: 15,  // chance to shoot an engine down from a stone wall, twice that from a great one
        }
    }
}

section!(Siege {
    ways: [i64; 4], backstab_percent: i64, fooled_percent: i64, friend_percent: i64, wise_days: u64,
});

impl Default for Siege {
    fn default() -> Self {
        Siege {
            // Out of the total: break a gate, break the wall, a wooden horse, false friends.
            ways: [55, 20, 13, 12],
            backstab_percent: 70, // of raids on someone they have a truce with
            fooled_percent: 50,   // chance that a trick works
            friend_percent: 85,   // the same for friends who turn
            wise_days: 30,        // before another trick can work on the same city
        }
    }
}

// How cities judge themselves. This section may be left out of the file too.
section!(StatusCfg {
    weights: [i64; 5], food_days: i64, raid_days: i64, good: i64, low: i64, poor: i64,
    patience_days: i64, host_health: i64, reach: i64, camp_gap: i64,
});

impl Default for StatusCfg {
    fn default() -> Self {
        StatusCfg {
            weights: [25, 30, 25, 10, 10], // people, food, supply, homes, safety
            food_days: 10,     // clay in store for this long is a full score
            raid_days: 10,     // to feel safe again after losing a fight at home
            good: 70,          // health to spare clay for wars of choice
            low: 50,           // food or supply below this comes before anything else
            poor: 35,          // health at which they look for a friend to join
            patience_days: 2,  // this long in a row, or at once after a lost fight
            host_health: 50,   // friends worse off than this cannot take anyone in
            reach: 2500,       // blocks they will walk
            camp_gap: 90,      // where they camp if they cannot move in after all
        }
    }
}

// How cities keep growing. This section may be left out of the file too.
section!(Districts {
    people: i64, renew_people: i64, blocks: i64, dearer_percent: i64, storage_blocks: i64, reach: i64, full_percent: i64,
    great: u32, city_pieces: i64, pieces: i64,
});

impl Default for Districts {
    fn default() -> Self {
        Districts {
            people: 50,          // homes in each
            renew_people: 32,    // more who can live by mud, for each
            blocks: 70,          // clay in the buildings of the first one
            dearer_percent: 135, // each costs this much of the one before
            storage_blocks: 60,
            reach: 150,          // blocks farther that a city will dig, for each
            full_percent: 90,    // homes taken before it opens another
            great: 3,            // districts that make a great city
            city_pieces: 12_800, // visible pieces in a new city
            pieces: 6400,        // and in each district, however dear it was
        }
    }
}

impl Districts {
    /// Pieces of clay in the buildings of the first `n`.
    pub fn cost(&self, n: u32) -> i64 {
        let (mut sum, mut one) = (0, self.blocks * crate::BLOCK);
        for _ in 0..n {
            sum += one;
            one = one * self.dearer_percent / 100;
        }
        sum
    }
}

// Truces between rivals. This section may be left out of the file too. A
// faction is as ready to talk as it is slow to raid: 100 less its raid_percent.
section!(Diplomacy {
    least_percent: i64, worn_percent: i64, ask_percent: i64, wait_days: u64, truce_days: u64,
    renew_days: u64, memory_days: u64, wary_days: u64, break_percent: i64, talk_ticks: u64,
});

impl Default for Diplomacy {
    fn default() -> Self {
        Diplomacy {
            least_percent: 10, // even the most warlike talk sometimes
            worn_percent: 30,  // more ready when short of clay or just beaten
            ask_percent: 10,   // of that, the chance a day to send envoys
            wait_days: 6,      // between envoys to the same city
            truce_days: 9,
            renew_days: 4,     // before the end, they may ask again
            memory_days: 15,   // a quarrel is forgotten after this
            wary_days: 40,     // to trust someone who broke a truce
            talk_ticks: 600,   // that envoys stay
            break_percent: 25, // of raid_percent, for a city with no clay of its own
        }
    }
}

// Truces that last. This section may be left out of the file too.
section!(Alliances {
    renewals: u32, keep_percent: i64, days: u64, reach: i64, min_people: i64, aid_percent: i64, most: i64,
});

// Clay a weak city offers to avoid a war. This section may be left out of the file.
section!(Tribute { fear_percent: i64, offer_percent: i64, stock_percent: i64, raider_pieces: i64, least_percent: i64 });

// Rulers and those who answer to them. This section may be left out of the file. Unrest goes from 0 to 100.
// Players who take a side in an empire.
section!(Sides { uneasy: i64, trust: i64, urge: i64, soothe: i64, days: u64 });

impl Default for Sides {
    fn default() -> Self {
        Sides {
            uneasy: 30, // unrest from which a subject listens
            trust: 15,  // it must have in whoever speaks
            urge: 20,   // more unrest when told to break away
            soothe: 30, // less when told to stay
            days: 10,   // it remembers that, and listens to nothing more from them
        }
    }
}

// Worlds that are set to be peaceful. This section may be left out of the file.
section!(Peace { days: u64, join_percent: i64, reach: i64, times: i64, hands_percent: i64 });

impl Default for Peace {
    fn default() -> Self {
        Peace {
            days: 10,           // a small place has a go by itself first
            join_percent: 30,   // of the days, on which it looks for a bigger one to join
            reach: 1500,        // blocks they will walk for that
            times: 2,           // as many people as they are, or more
            hands_percent: 118, // of the usual, making clay in a city
        }
    }
}

section!(Empires {
    capital: usize, capital_rules: usize, min_days: u64, easy: i64, strain: i64, hunger: i64, defeat: i64, no_avatar: i64, neglect: i64,
    calm: i64, kin: i64, awe: i64, courage_percent: i64, ambition_percent: i64, join_unrest: i64, dare_percent: i64, pact_days: u64, win_back_percent: i64, heir_stage: usize, new_ruler: i64,
});

impl Default for Empires {
    fn default() -> Self {
        Empires {
            capital: 2,           // subjects that make a city one
            capital_rules: 1,     // more city it can rule then
            min_days: 10,         // before anyone breaks away
            easy: 1,              // subjects a ruler can look after
            strain: 1,            // unrest a day for each one more
            hunger: 8,            // a day, while the ruler cannot keep its own people whole
            defeat: 40,           // when the ruler loses a war
            no_avatar: 5,         // a day, when it had an avatar and has none
            neglect: 50,          // when raiders win against the subject
            calm: 1,              // less of it each day
            kin: 1,               // and for those of the same faction
            awe: 3,               // and with an avatar at the ruler's side
            courage_percent: 100, // of the other side's strength, for a ruler who wants more cities or its own back
            ambition_percent: 2,  // chance that a ruler who could take another city means to
            join_unrest: 60,      // from here on they go along when another breaks away, and help nobody
            dare_percent: 60,     // of the army their ruler could send, or they wait
            pact_days: 20,        // rebels keep peace with each other
            win_back_percent: 75, // chance that the ruler marches on them
            heir_stage: 2,        // of a subject that can take its ruler's place
            new_ruler: 20,        // unrest to begin with
        }
    }
}

impl Default for Tribute {
    fn default() -> Self {
        Tribute {
            fear_percent: 250,  // stronger than this, next to those at home, and they think of paying
            offer_percent: 3,   // of the times such a city's scouts are seen, with a pride of 100
            stock_percent: 40,  // of their clay, at most
            raider_pieces: 12,  // for each of the others' raiders is a full price
            least_percent: 25,  // of that, or they do not try
        }
    }
}

impl Default for Alliances {
    fn default() -> Self {
        Alliances {
            renewals: 2,     // of a truce, until it becomes an alliance
            keep_percent: 800, // of the usual chance to send envoys, to renew one that held
            days: 60,        // that one lasts, and it can be renewed like a truce
            reach: 1500,     // blocks they will walk to help
            min_people: 15,  // at home, before a city can spare anyone
            aid_percent: 20, // of its people go
            most: 12,        // and never more than this
        }
    }
}

// Runners, and letters that players carry. This section may be left out of the file too.
section!(LetterCfg {
    min_people: i64, reach: i64, clay_reach: i64, run_percent: i64, wait_days: u64, stay_ticks: u64,
    trust: i64, hand_days: u64, carry_days: u64, lost_weight: i64, opened_percent: i64,
});

impl Default for LetterCfg {
    fn default() -> Self {
        LetterCfg {
            min_people: 12,
            reach: 2500,
            clay_reach: 600,    // clay further from them than this is no use to them
            run_percent: 20,    // a day
            wait_days: 3,       // between runners from one city
            stay_ticks: 200,    // to catch their breath
            trust: 30,          // a player needs this much to be given a letter
            hand_days: 2,       // between letters handed to players
            carry_days: 4,      // before a letter counts as lost
            lost_weight: 2,     // of the theft that is held against them, 4 trust each
            opened_percent: 50, // how far an offer of peace is believed with a broken seal
        }
    }
}

// Tools of fired clay: shovels, pots and trowels. This section may be left out of the file too.
section!(ToolCfg {
    per_100_people: [i64; 3], uses: [i64; 3], dig_percent: i64, haul_percent: i64, build_percent: i64, mud_pieces: i64,
    make_ticks: i64, people_per_maker: i64,
});

impl Default for ToolCfg {
    fn default() -> Self {
        ToolCfg {
            // Shovels, pots and trowels, here and below.
            per_100_people: [10, 16, 6],
            uses: [25, 40, 40],   // jobs until one breaks
            dig_percent: 70,      // of the time it takes by hand
            haul_percent: 150,    // of what fits in two hands
            build_percent: 75,    // of the time
            mud_pieces: 1,        // more from each job, with a pot to fetch water
            make_ticks: 800,
            people_per_maker: 40, // one more may make tools at once for each
        }
    }
}

// Avatars that go out alone against a rival. This section may be left out of the file too.
section!(LoneCfg { day_percent: i64, reach: i64, prize_blocks: i64, skill_percent: i64, courage_percent: i64, caught_percent: i64, rest_days: u64 });

impl Default for LoneCfg {
    fn default() -> Self {
        LoneCfg {
            day_percent: 30,      // the chance a day, times the faction's raid_percent
            reach: 2000,          // blocks it will walk
            prize_blocks: 20,     // of clay it must be worth
            skill_percent: 150,   // of what the same avatar does in an army
            courage_percent: 110, // of the other side's strength that it wants to have
            caught_percent: 50,   // of those beaten never get home
            rest_days: 12,        // before the next time
        }
    }
}

// What an avatar digs and carries, see `avatar`. This section may be left out of the file too.
section!(AvatarCfg {
    work_ticks: i64, trip_ticks: i64, load_blocks: i64, clay_reach: i64, stairs_blocks: [i64; 3], ore_per_1000: [i64; 3], look_again_days: u64,
});

impl Default for AvatarCfg {
    fn default() -> Self {
        AvatarCfg {
            work_ticks: 10_000,             // a day
            trip_ticks: 1200,               // there and back, and to unload
            load_blocks: 2304,              // a player's 36 stacks
            clay_reach: 2500,               // blocks, for clay that is too far for the others
            stairs_blocks: [180, 320, 440], // dug on the way down to iron, gold and diamonds
            ore_per_1000: [65, 15, 13],     // found by digging that many blocks down there, see OreClientTest
            look_again_days: 3,             // for something there was none of nearby
        }
    }
}

// Signal fires and tolls at long walls. This section may be left out of the file too.
section!(Living { warn_ticks: u64, hop_ticks: u64, burn_ticks: u64, ready_ticks: u64, ready_percent: i64, toll_percent: i64 });

impl Default for Living {
    fn default() -> Self {
        Living {
            warn_ticks: 3000,   // before an army arrives
            hop_ticks: 60,      // from one city to the next
            burn_ticks: 1200,   // after it was to arrive
            ready_ticks: 24000, // that a warned city stays on guard
            ready_percent: 15,  // better at defending while it does
            toll_percent: 10,   // of the load of a rival's caravan, or 0 for none
        }
    }
}

// Full-size tools that players give them, each carried by a crew. This section may be left out of the file too.
section!(GearCfg {
    dig_blocks: i64, dig_percent: i64, carry_blocks: i64, find_blocks: i64, distance: i64, work_ticks: i64,
});

impl Default for GearCfg {
    fn default() -> Self {
        GearCfg {
            dig_blocks: 8,    // of clay on each trip, and what that takes off the shovel
            dig_percent: 50,  // of the time it would take them by hand
            carry_blocks: 2,  // that come home on the blade
            find_blocks: 4,   // of wood with an axe, or stone with a pickaxe
            distance: 40,     // to where they find it
            work_ticks: 1000, // and how long they are at it
        }
    }
}

// Their own mines, and what a smith makes from it. This section may be left out of the file too.
section!(MineCfg {
    people_per_miner: i64, trip_ticks: i64, pick_percent: i64, find: i64, layers: [i64; 3], keep: i64,
    pick_ore: i64, tool_ore: i64, make_ticks: i64, dig_percent: [i64; 3], haul_percent: [i64; 3], last_percent: [i64; 3],
});

impl Default for MineCfg {
    fn default() -> Self {
        MineCfg {
            people_per_miner: 100,         // one may be down there for each, and always one. 0 for no mines
            trip_ticks: 4000,
            pick_percent: 10,              // of that saved by each better kind of pick
            find: 1,                       // brought up each time
            layers: [0, 200, 600],         // trips until they are at flint, copper and iron
            keep: 24,                      // of what they are at, before they stop
            pick_ore: 16,
            tool_ore: 8,
            make_ticks: 2000,
            dig_percent: [95, 88, 78],     // of the time it takes with clay tools, for flint, copper and iron
            haul_percent: [100, 105, 112], // of what fits in a clay pot
            last_percent: [125, 200, 300], // of the jobs a clay one lasts
        }
    }
}

// Ways down to the land under the map. This section may be left out of the file too.
section!(Doors {
    spacing: i64, first_within: i64, stray_range: i64, stray_percent: i64,
    breach_stage: usize, breach_trips: i64, umber_find: i64, umber_keep: i64,
    #[serde(default = "refill")] refill: i64, #[serde(default = "refill_range")] refill_range: i64, #[serde(default = "home_percent")] home_percent: i64,
});

fn refill() -> i64 {
    32
}
fn refill_range() -> i64 {
    300
}
fn home_percent() -> i64 {
    50
}

impl Default for Doors {
    fn default() -> Self {
        Doors {
            spacing: 1500,      // one seep for each square with sides this long. 0 for none
            first_within: 1000, // of the middle of the map there is always one
            stray_range: 800,   // strays come up at a seep this near to where they would have appeared
            stray_percent: 80,  // of them, if there is one
            breach_stage: 4,    // a mine below iron is dug on from this stage. 5 for never
            breach_trips: 900,  // below iron, until it breaks through
            umber_find: 1,      // brought up each time after that
            umber_keep: 32,     // before they stop
            refill: refill(),             // pieces a day that come back into each deposit near an open seep, once the King is broken. 0 for none
            refill_range: refill_range(), // how near
            home_percent: home_percent(), // of strays who find nothing, then, that go home again
        }
    }
}

// Kilns, which a town with umber builds, as plain clay cannot take the heat. This section may be left out of the file too.
section!(Kilns { umber: i64, stage: usize, soldier_percent: i64, blast_percent: i64, umber_per_block: i64, keep: i64 });

impl Default for Kilns {
    fn default() -> Self {
        Kilns {
            umber: 16,            // it takes to build one. 0 for none
            stage: 2,             // from this stage
            soldier_percent: 115, // how well those of a town with a kiln fight. Rain does not slow them either
            blast_percent: 50,    // of what a blast does to a wall, to a baked one
            umber_per_block: 4,   // that a block of clay buys from a caravan
            keep: 4,              // umber a town with a kiln keeps back from trade
        }
    }
}

// Kiln parties: the Legion of the land below, come up at a seep to take a camp and bake its people. Only after a
// player has beaten a boss down there. This section may be left out of the file too.
section!(LegionCfg {
    every_days: u64, range: i64, soldiers: i64, more_soldiers: i64, attack: i64, walk: i64, take_percent: i64,
    truce_days: u64, truce_percent: i64,
});

impl Default for LegionCfg {
    fn default() -> Self {
        LegionCfg {
            every_days: 8,     // between kiln parties, with the usual setting. 0 for none
            range: 600,        // how far from an open seep a town may be for a party to go for it
            soldiers: 12,      // in a party after the first boss
            more_soldiers: 6,  // more for each boss after that
            attack: 130,       // how well they fight, in percent
            walk: 40,          // blocks each time strays move
            take_percent: 50,  // of the people of a camp that loses to them, who are baked
            truce_days: 10,    // a town that saw a kiln party is readier to talk for this long
            truce_percent: 40, // by this much
        }
    }
}

// Clay that gets up and looks for more in the mine. This section may be left out of the file too.
section!(WakingCfg { crystals: i64, clay_blocks: i64, stock_blocks: i64, days: u64, find_pieces: i64 });

impl Default for WakingCfg {
    fn default() -> Self {
        WakingCfg {
            crystals: 30,    // from the mine for each one, one a trip. 0 for none at all
            clay_blocks: 1,  // in it, which they get back
            stock_blocks: 4, // they must have to lend it any
            days: 4,         // until it goes back to sleep
            find_pieces: 32, // that it brings up in a day
        }
    }
}

impl MineCfg {
    /// Percent of the time that a clay tool takes, by grade.
    pub(crate) fn pace(&self, grade: usize) -> i64 {
        grade.checked_sub(1).map_or(100, |g| self.dig_percent[g])
    }
    pub(crate) fn more(&self, grade: usize) -> i64 {
        grade.checked_sub(1).map_or(100, |g| self.haul_percent[g])
    }
}

// Caravans and robbers. This section may be left out of the file too.
section!(TradeCfg {
    min_people: i64, party: usize, reach: i64, wait_days: u64, stay_ticks: u64, load_blocks: i64, least_pieces: i64,
    per_block: [i64; 7], find_percent: i64, most_common: i64, rare_days: i64, most_rare: i64, keep_percent: i64, want_percent: i64,
    rob_percent: i64, rob_reach: i64, rob_gap: i64, rob_party: i64, rob_party_percent: i64, rob_wait_days: u64,
    /// Not from this section of the file: see `[kilns]`.
    #[serde(skip)] umber_per_block: i64,
});

impl Default for TradeCfg {
    fn default() -> Self {
        TradeCfg {
            min_people: 15,
            party: 3,
            reach: 2500,      // blocks they will walk
            wait_days: 3,     // between caravans from one city
            stay_ticks: 400,  // at the market
            load_blocks: 3,   // of clay, or as much of something else as that buys
            least_pieces: 32, // not worth the walk for less
            // What one block of clay buys: pieces of stone and wood, gunpowder,
            // glowstone, books, gold and copper.
            per_block: [512, 512, 4, 1, 1, 1, 1],
            umber_per_block: 4,
            find_percent: 250, // pieces of stone or wood each day, per 100 people
            most_common: 2048, // of it in store
            rare_days: 6,      // to come across something rare, on average
            most_rare: 8,
            keep_percent: 35,  // of a full store is not for sale
            want_percent: 80,  // of a full store, below which they buy clay
            rob_percent: 30,   // of raid_percent, the chance a day to look for a caravan
            rob_reach: 800,
            rob_gap: 60,       // from either city
            rob_party: 6,
            rob_party_percent: 15,
            rob_wait_days: 5,
        }
    }
}

// Caravans to outposts and to friends in need. This section may be left out of the file too.
section!(SupplyCfg {
    most: [usize; 5], every_days: u64, kept_loads: i64, min_people: i64, party_most: i64, carry_pieces: i64, least_pieces: i64, stay_ticks: u64,
    food_pieces: i64, tool_pieces: i64, tool_days: i64, tool_percent: i64, guards: usize, alarm_days: u64,
    aid_reach: i64, aid_people: usize, aid_wait_days: u64,
});

impl Default for SupplyCfg {
    fn default() -> Self {
        SupplyCfg {
            most: [0, 1, 1, 2, 3], // out at once to outposts, by stage
            every_days: 2,         // to the same one
            kept_loads: 4,         // of a caravan that others leave for the next ones
            min_people: 8,
            party_most: 5,
            carry_pieces: 32,      // of clay each. Stone and wood are lighter, see carry
            least_pieces: 64,      // waiting there before it is worth the walk
            stay_ticks: 300,
            food_pieces: 32,
            tool_pieces: 64,       // of wood or stone
            tool_days: 8,          // that they last
            tool_percent: 130,     // of what is dug without them
            guards: 2,             // who stay at an outpost while raiders are about
            alarm_days: 15,        // after they last won
            aid_reach: 1500,
            aid_people: 5,
            aid_wait_days: 10,
        }
    }
}

impl SupplyCfg {
    /// How much each of them can carry.
    pub fn carry(&self, ware: crate::city::trade::Ware) -> i64 {
        if ware == crate::city::trade::Ware::Clay { self.carry_pieces } else { self.carry_pieces * 4 }
    }
}

// Life at outposts, and raids on them. This section may be left out of the file too.
section!(Posts {
    crew: [i64; 5], dig_pieces: i64, carry_pieces: i64, quarry_near: i64, quarry_far: i64, least_pieces: i64, wait_days: u64,
    raid_percent: i64, raid_reach: i64, raid_party: i64, raid_wait_days: u64, raid_ticks: u64, guard_percent: i64, loot_pieces: i64, safe_days: u64,
});

impl Default for Posts {
    fn default() -> Self {
        Posts {
            crew: [1, 2, 2, 3, 4], // who live at each, by stage
            dig_pieces: 128,       // that each digs in a day
            carry_pieces: 256,     // of stone or wood that one of them takes home
            quarry_near: 120,      // where to look for stone or wood
            quarry_far: 280,
            least_pieces: 512,     // missing from the wall before it is worth it
            wait_days: 10,         // before the next one for stone or wood
            raid_percent: 20,      // of raid_percent, the chance a day to go for an outpost
            raid_reach: 900,
            raid_party: 6,
            raid_wait_days: 8,
            raid_ticks: 300,       // that raiders stay
            guard_percent: 140,    // how well people defend their own hut
            loot_pieces: 64,       // that each raider takes home
            safe_days: 8,          // before anyone goes for the same people again
        }
    }
}

// The great buildings of a great city. This section may be left out of the file too.
section!(Wonders {
    blocks: i64, days: i64, rare: i64, find_days: i64, spoil_percent: i64, works_percent: i64,
    bell_percent: i64, sight_percent: i64, train_percent: i64, peace_percent: i64,
    #[serde(default = "more_districts")] more_districts: [u32; 3],
});

fn more_districts() -> [u32; 3] {
    [5, 8, 11]
}

impl Default for Wonders {
    fn default() -> Self {
        Wonders {
            blocks: 160,
            days: 20,           // to build one, with clay to spare
            rare: 16,           // of the rare thing that a wonder needs
            find_days: 2,       // for a great city to come across one, on average
            spoil_percent: 15,  // knocked down by raiders who win
            works_percent: 50,  // of it must stand for it to do its work
            bell_percent: 60,   // of the people defend a city with a bell
            sight_percent: 150, // of how far others scout, from a lighthouse
            train_percent: 115, // of their skill, with a colosseum
            peace_percent: 30,  // more ready to make peace, with a library
            more_districts: more_districts(), // that a city needs for its second, third and fourth
        }
    }
}

section!(Altars {
    clay_blocks: i64, rare: i64, find_days: i64, days: u64, gem_haste: i64,
    ear_percent: i64, champion_strength: i64, champion_most_percent: i64, young_percent: u64,
});

impl Default for Altars {
    fn default() -> Self {
        Altars {
            clay_blocks: 4,            // in each thing made at one
            rare: 4,                   // of the rare thing its wonder was built with
            find_days: 3,              // to come across one, on average
            days: 5,                   // to make it
            gem_haste: 3,              // times as many diamonds turn up as [golems] gem_days says
            ear_percent: 10,           // more of the people turn out, if they hear raiders early
            champion_strength: 12,     // soldiers that one with champion's clay is worth
            champion_most_percent: 25, // better they fight with it at most, in a small city
            young_percent: 50,         // of the time it takes to raise someone, with a memory tablet
        }
    }
}

impl Wonders {
    /// Pieces of clay in a whole one.
    pub fn cost(&self) -> i64 {
        self.blocks * crate::BLOCK
    }
}

impl Golems {
    /// Pieces of clay in a new one.
    pub fn cost(&self, kind: usize) -> i64 {
        self.cost_blocks[kind] * crate::BLOCK
    }
}

impl Config {
    /// Pieces of clay in one of this kind.
    pub fn golem_cost(&self, kind: usize) -> i64 {
        if kind == COLOSSUS { self.colossus.cost_blocks * crate::BLOCK } else { self.golems.cost(kind) }
    }
    pub fn golem_health(&self, kind: usize) -> i64 {
        if kind == COLOSSUS { self.colossus.health } else { self.golems.health[kind] }
    }
    pub fn golem_strength(&self, kind: usize) -> i64 {
        if kind == COLOSSUS { self.colossus.strength } else { self.golems.strength[kind] }
    }

    pub fn parse(text: &str) -> Result<Self, String> {
        Self::read(text, false)
    }

    /// The numbers for the world below. They are the same file with whatever `[below]` says laid over it: `[below.world]`
    /// changes `[world]`, and so on. A section that is a list, like the factions, is replaced whole.
    pub fn parse_below(text: &str) -> Result<Self, String> {
        Self::read(text, true)
    }

    fn read(text: &str, below: bool) -> Result<Self, String> {
        let mut all: toml::Table = text.parse().map_err(|e: toml::de::Error| e.to_string())?;
        match all.remove("below") {
            Some(toml::Value::Table(over)) if below => lay(&mut all, over),
            Some(toml::Value::Table(_)) | None => {}
            Some(_) => return Err("[below] must be a section".into()),
        }
        let mut c: Config = all.try_into().map_err(|e: toml::de::Error| e.to_string())?;
        c.trade.umber_per_block = c.kilns.umber_per_block;
        c.check()?;
        Ok(c)
    }

    pub fn check(&self) -> Result<(), String> {
        let w = &self.world;
        let rules = [
            (w.window_ticks > 0 && w.day_ticks.is_multiple_of(w.window_ticks.max(1)), "day_ticks must be a multiple of window_ticks"),
            (w.work_ticks > 0 && w.work_ticks < w.day_ticks, "work_ticks must be shorter than a day"),
            (w.size > 0 && w.max_camps > 0 && w.deposits > 0 && w.camp_soldiers > 0, "the world needs size, camps, soldiers and deposits"),
            (0 < w.deposit_min_blocks && w.deposit_min_blocks <= w.deposit_max_blocks, "deposit sizes are out of order"),
            (w.camp_clay_max > 0 && w.explored_start > 0, "camps need explored land and clay in range"),
            (self.strays.pack_max > 0 && self.strays.step_ticks > 0 && w.day_ticks.is_multiple_of(self.strays.step_ticks.max(1)), "strays need a pack size and a step that divides the day"),
            (!self.factions.is_empty(), "at least one faction is needed"),
            (self.factions.iter().all(|f| !f.approaches.is_empty() && f.stubborn > 0), "factions need approaches and stubbornness"),
            (self.giants.patience > 0 && self.giants.trust_fades_days > 0, "giants settings must be positive"),
            (self.golems.cost_blocks.iter().chain(&self.golems.health).chain(&self.golems.strength).all(|n| *n > 0), "golems need a cost, health and strength"),
            (self.trade.party > 0 && self.trade.rob_party >= 2 && self.trade.rare_days > 0 && self.trade.per_block.iter().all(|n| *n > 0), "trade settings must be positive"),
            (self.tools.per_100_people.iter().all(|n| *n >= 0) && self.tools.uses.iter().all(|n| *n > 0) && self.tools.make_ticks > 0 && self.tools.people_per_maker > 0, "tools must last for a job and take time to make"),
            (self.lone.day_percent >= 0 && self.lone.skill_percent > 0 && self.lone.reach >= 0, "a lone avatar needs some strength"),
            (self.avatar.trip_ticks > 0 && self.avatar.load_blocks > 0 && self.avatar.stairs_blocks.iter().all(|n| *n >= 0) && self.avatar.ore_per_1000.iter().all(|n| *n > 0), "an avatar's work must take time and bring something home"),
            (self.living.ready_percent >= 0 && (0..100).contains(&self.living.toll_percent), "a toll must leave something of the load"),
            (self.gear.dig_blocks >= 4 && self.gear.carry_blocks >= 0 && self.gear.find_blocks >= 1 && self.gear.distance > 0 && self.gear.work_ticks > 0 && self.gear.dig_percent > 0, "a crew must bring something back"),
            ((1..=100).contains(&self.tools.dig_percent) && (1..=100).contains(&self.tools.build_percent) && self.tools.haul_percent >= 100 && self.tools.mud_pieces >= 0, "tools must help"),
            (self.mines.people_per_miner >= 0 && self.mines.trip_ticks > 0 && self.mines.make_ticks > 0 && (0..=30).contains(&self.mines.pick_percent) && self.mines.find > 0, "mining must take time and bring something up"),
            (self.mines.layers[0] == 0 && self.mines.layers.is_sorted() && self.mines.keep >= self.mines.pick_ore.max(self.mines.tool_ore) && self.mines.pick_ore > 0 && self.mines.tool_ore > 0, "the layers of a mine are out of order, or they stop before they have enough"),
            (self.kilns.umber >= 0 && self.kilns.soldier_percent > 0 && (0..=100).contains(&self.kilns.blast_percent) && self.kilns.umber_per_block > 0 && self.kilns.keep >= 0, "kiln settings are wrong"),
            (self.legion.range >= 0 && self.legion.soldiers > 0 && self.legion.more_soldiers >= 0 && self.legion.attack > 0 && self.legion.walk > 0 && (0..=100).contains(&self.legion.take_percent) && self.legion.truce_percent >= 0, "kiln party settings are wrong"),
            (self.doors.spacing >= 0 && self.doors.first_within > 0 && self.doors.stray_range >= 0 && (0..=100).contains(&self.doors.stray_percent) && self.doors.breach_trips > 0 && self.doors.umber_find > 0 && self.doors.umber_keep >= 0, "door settings are wrong"),
            (self.waking.crystals >= 0 && self.waking.clay_blocks > 0 && self.waking.days > 0 && self.waking.find_pieces >= 0 && self.waking.stock_blocks >= self.waking.clay_blocks, "a waking lump needs clay and time"),
            (self.mines.dig_percent.iter().all(|n| (1..=100).contains(n)) && self.mines.haul_percent.iter().chain(&self.mines.last_percent).all(|n| *n >= 100), "better tools must be better"),
            (self.golems.gems >= 0 && self.golems.gem_days > 0 && self.golems.avatar_haul_blocks >= 0, "avatar settings are wrong"),
            (self.colossus.cost_blocks > 0 && self.colossus.health > 0 && self.colossus.strength > 0 && self.colossus.days > 0 && self.colossus.think_days > 0 && (0..=100).contains(&self.colossus.spoil_percent), "a colossus needs a cost, health, strength and time"),
            (self.hearts.find_days > 0 && (0..100).contains(&self.hearts.wet_percent) && self.hearts.strength_percent.iter().all(|n| *n >= 0), "hearts must help, and rain must not kill"),
            (self.golems.days.iter().all(|d| *d > 0) && self.golems.mend_percent >= 0, "golem times must be positive"),
            (self.walls.pieces[0] == 0 && self.walls.pieces.iter().all(|p| *p >= 0) && self.walls.link_pieces > 0 && self.walls.outer_percent > 100, "wall sizes are wrong, or a camp has a wall"),
            ((0..=100).contains(&self.walls.breach_percent) && self.walls.defense_percent.iter().all(|p| *p >= 0), "walls cannot help attackers"),
            (self.posts.crew.iter().all(|n| *n > 0) && self.posts.dig_pieces > 0 && self.posts.carry_pieces > 0 && self.posts.raid_party >= 2 && 0 < self.posts.quarry_near && self.posts.quarry_near <= self.posts.quarry_far, "outposts need people, work and somewhere to be"),
            (self.boxed.patience_ticks > 0 && self.boxed.stubborn_percent >= 0, "people who are boxed in need a moment to be let out"),
            (self.siege.ways.iter().all(|w| *w >= 0) && self.siege.ways[0] > 0, "raiders must sometimes go for the gate"),
            (self.status.weights.iter().all(|w| *w >= 0) && self.status.poor < self.status.host_health && self.status.camp_gap >= 0, "a city that needs help cannot also give it"),
            (self.altars.clay_blocks > 0 && self.altars.rare >= 0 && self.altars.find_days > 0 && self.altars.days > 0 && self.altars.gem_haste > 0 && self.altars.young_percent > 0 && self.altars.ear_percent >= 0 && self.altars.champion_strength >= 0, "things made at an altar must cost something and take time"),
            (self.wonders.blocks > 0 && self.wonders.days > 0 && self.wonders.rare >= 0 && self.wonders.find_days > 0 && (0..=100).contains(&self.wonders.spoil_percent) && self.wonders.sight_percent >= 100, "wonders must cost something and take time"),
            (self.diplomacy.truce_days > self.diplomacy.renew_days && self.diplomacy.wait_days > 0, "a truce must outlast the days to renew it"),
            (self.factions.iter().all(|f| f.pride > 0 && f.goals.iter().all(|g| *g >= 0)), "factions need pride and goals"),
            ((0..=100).contains(&self.peace.join_percent) && self.peace.times > 0 && self.peace.reach >= 0 && (0..=1000).contains(&self.peace.hands_percent), "peace settings are wrong"),
            ((0..=100).contains(&self.campaigns.gift_percent) && self.campaigns.arms_pieces >= 0 && self.campaigns.demand_ticks > 0 && self.campaigns.tribute_days > 0 && (0..=100).contains(&self.campaigns.tribute_percent), "campaign settings are wrong"),
            (self.empires.capital > 0 && self.empires.courage_percent > 0 && self.empires.calm >= 0 && (0..=100).contains(&self.empires.new_ruler) && (0..=100).contains(&self.empires.ambition_percent), "empire settings are wrong"),
            (self.sides.urge >= 0 && self.sides.soothe >= 0 && self.sides.days > 0, "side settings are wrong"),
            ((0..=100).contains(&self.rumors.twist_percent) && (0..=100).contains(&self.rumors.warned_percent) && self.rumors.grow_percent >= 0 && self.rumors.trust_most >= 0 && self.rumors.most > 0, "rumor settings are wrong"),
            ((0..=100).contains(&self.war.razed_percent) && self.war.quarrel_percent >= 0, "raids cannot wreck more than there is"),
            (self.districts.people > 0 && self.districts.blocks > 0 && self.districts.dearer_percent >= 100 && self.districts.great > 0 && self.districts.pieces > 0, "districts must cost something, and never less than the last"),
            (self.clay.upkeep_days > 0, "upkeep_days must be positive"),
            (self.clay.fallen_pieces <= self.clay.soldier_pieces, "fallen soldiers cannot leave more clay than they cost"),
            (self.stages.soldiers.is_sorted() && self.stages.total_blocks.is_sorted(), "stages must grow"),
            ((0..5).all(|s| self.stages.total_blocks[s] * 64 >= self.stages.soldiers[s] * self.clay.soldier_pieces), "total_blocks must cover the stage's soldiers"),
            (self.stages.max_population >= self.stages.soldiers[4], "max_population is below the city stage"),
            (self.work.idle_ticks > 0 && self.work.ticks_per_block > 0 && self.work.birth_ticks > 0, "work times must be positive"),
            (self.supply.party_most >= 2 && self.supply.carry_pieces > 0 && self.supply.food_pieces > 0 && self.supply.tool_pieces > 0 && self.supply.aid_people > 0 && self.supply.stay_ticks > 0, "supply caravans need people and something to carry"),
            (self.work.dig_pieces > 0 && self.work.haul_pieces > 0 && self.work.build_pieces > 0, "work loads must be positive"),
            (self.scouting.vision > 0 && self.scouting.max_distance > self.scouting.min_distance, "scouting distances are out of order"),
        ];
        match rules.iter().find(|r| !r.0) {
            Some(r) => Err(r.1.to_string()),
            None => Ok(()),
        }
    }

    /// Clay that must be in buildings to hold a stage.
    pub fn buildings_needed(&self, stage: usize) -> i64 {
        self.stages.total_blocks[stage] * 64 - self.stages.soldiers[stage] * self.clay.soldier_pieces
    }
    /// Visible pieces in buildings that took this much clay. Two for each at
    /// first. Later more goes into each piece, so that a great city is not
    /// too much for the game to show.
    pub fn shown(&self, clay: i64) -> i64 {
        let d = &self.districts;
        let (mut from, mut shown) = (self.buildings_needed(3), 2 * self.buildings_needed(3));
        if clay <= from {
            return 2 * clay.max(0);
        }
        let (mut to, mut n) = (self.buildings_needed(4), 0);
        let mut more = (d.city_pieces - shown).max(0);
        while clay > to {
            (from, shown, more, n) = (to, shown + more, d.pieces, n + 1);
            to = self.buildings_needed(4) + d.cost(n);
        }
        shown + more * (clay - from) / (to - from).max(1)
    }
    /// Population limit while at a stage.
    pub fn population_cap(&self, stage: usize) -> i64 {
        if stage == 4 { self.stages.max_population } else { self.stages.soldiers[stage + 1] }
    }
}

/// Lays one table over another. Tables are gone into, and anything else is replaced.
fn lay(under: &mut toml::Table, over: toml::Table) {
    for (key, value) in over {
        match (under.get_mut(&key), value) {
            (Some(toml::Value::Table(a)), toml::Value::Table(b)) => lay(a, b),
            (_, value) => {
                under.insert(key, value);
            }
        }
    }
}
