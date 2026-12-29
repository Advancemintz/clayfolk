//! What soldiers fight with, and what else an army brings.
//!
//! Every kind of soldier is good against one other kind, and pikes against
//! giants. A city has a usual mix, and leans towards whatever beats what it
//! saw the other side bring. Scouts look at the target, and a city that was
//! attacked remembers what came.
//!
//! For a walled target an army may also build a siege engine, or make fusers:
//! clay people with gunpowder who are not meant to come home. All of it is
//! part of the army's `Kit`, and so of the ledger.
use super::*;
use crate::config::style;
use super::goods::Good;
use super::siege::Way;

/// Kinds of soldiers, in the order of a `Mix`.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Arm {
    Sword,
    Bow,
    Shield,
    Pike,
}
/// How many of each there are, in percent. All 0 if nobody knows.
pub type Mix = [i64; 4];
/// Whom each kind beats: swords get past shields, shields stop arrows, arrows
/// outrange pikes, and pikes keep giants off.
const BEATS: [Option<Arm>; 4] = [Some(Arm::Shield), Some(Arm::Pike), Some(Arm::Bow), None];

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Engine {
    /// Up and over the wall, which stays whole.
    Ladder,
    /// Knocks a hole in it from afar.
    Catapult,
}

/// Clay in a fuser: 4 balls. The gunpowder comes from the store.
const FUSER: i64 = 4 * BALL;

impl Engine {
    pub const fn clay(self) -> i64 {
        match self {
            Engine::Ladder => 2 * crate::BLOCK,
            Engine::Catapult => 6 * crate::BLOCK,
        }
    }
}

/// What can be seen of another city's fighters and wall.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug, Serialize, Deserialize)]
pub struct Foe {
    pub mix: Mix,
    /// Share of its strength that is giants, in percent.
    pub giants: i64,
    /// How much its wall helps, in percent.
    pub guard: i64,
}

/// What an army takes along. `clay` must count everything in it.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Kit {
    /// Pieces in arms and armour.
    pub arms: i64,
    pub mix: Mix,
    pub fusers: i64,
    pub engine: Option<Engine>,
    /// Animals are the one thing in here that is not made of clay.
    pub mounts: Vec<super::animals::Beast>,
}

impl Kit {
    pub fn clay(&self) -> i64 {
        self.arms + self.fusers * FUSER + self.engine.map_or(0, Engine::clay)
    }
    /// For trying things out: whatever it takes to go in that way.
    pub(crate) fn for_show(way: Way) -> Kit {
        let engine = match way {
            Way::Ladder => Some(Engine::Ladder),
            Way::Catapult => Some(Engine::Catapult),
            _ => None,
        };
        Kit { fusers: if way == Way::Fuse { 6 } else { 0 }, engine, ..Kit::default() }
    }
    /// Leaves behind what the fallen carried. Returns the clay in it.
    pub(super) fn thin(&mut self, left: i64, of: i64) -> i64 {
        let before = self.clay();
        self.arms = self.arms * left.clamp(0, of) / of.max(1);
        before - self.clay()
    }
    /// The engine is wrecked or left standing. Returns the clay in it.
    pub(super) fn leave_engine(&mut self) -> i64 {
        self.engine.take().map_or(0, Engine::clay)
    }
}

/// What came of fusers and engines, before anyone crossed swords.
#[derive(Clone, Copy, Default, Debug, Serialize)]
pub struct Opening {
    pub fusers: i64,
    /// Fusers who got as far as the wall or the defenders.
    pub through: i64,
    pub engine: Option<Engine>,
    /// Shot to pieces from a tower.
    pub wrecked: bool,
    /// How much of the wall's help is left, in percent.
    #[serde(skip)]
    pub guard: i64,
    /// Defenders lost to fusers.
    pub blown: i64,
}

/// How well one side's soldiers suit the other's, in percent.
pub(super) fn edge(cfg: &Config, us: &Mix, them: &Mix) -> i64 {
    let mut sum = 0;
    for (i, prey) in BEATS.iter().enumerate() {
        if let Some(j) = *prey {
            sum += us[i] * them[j as usize] - them[i] * us[j as usize];
        }
    }
    100 + sum * cfg.arms.edge_percent / 10_000
}

/// Pikes against giants, in percent. `giants` is their share of the other side.
pub(super) fn reach(cfg: &Config, us: &Mix, giants: i64) -> i64 {
    100 + us[Arm::Pike as usize] * giants * cfg.arms.pike_percent / 10_000
}

/// The kind that does best against that.
fn answer_to(foe: &Foe) -> Option<Arm> {
    if foe.giants >= 40 {
        return Some(Arm::Pike);
    }
    if foe.mix.iter().sum::<i64>() == 0 {
        return None;
    }
    let good = |a: Arm| {
        let prey = BEATS[a as usize].map_or(0, |p| foe.mix[p as usize]);
        let hunter = BEATS.iter().position(|p| *p == Some(a)).map_or(0, |i| foe.mix[i]);
        prey - hunter
    };
    [Arm::Sword, Arm::Bow, Arm::Shield, Arm::Pike].into_iter().max_by_key(|a| (good(*a), Reverse(*a as usize)))
}

impl City {
    /// What its soldiers carry, against someone in particular if it has seen them.
    pub fn mix(&self, cfg: &Config, foe: Option<&Foe>) -> Mix {
        let a = &cfg.arms;
        let mut mix = a.usual[style(self.faction)];
        // Camps have sticks, settlements bows as well, and villages everything.
        for kind in [Arm::Bow, Arm::Shield, Arm::Pike].into_iter().skip(match self.stage { 0 => 0, 1 => 1, _ => 3 }) {
            mix[Arm::Sword as usize] += std::mem::take(&mut mix[kind as usize]);
        }
        if self.stage >= VILLAGE && let Some(best) = foe.and_then(answer_to) {
            for m in &mut mix {
                *m = *m * (100 - a.adapt_percent) / 100;
            }
            mix[best as usize] += 100 - mix.iter().sum::<i64>();
        }
        mix
    }

    /// Those who would defend it now.
    pub fn garrison(&self, cfg: &Config) -> Mix {
        self.mix(cfg, self.faced.as_ref())
    }

    /// What a scout sees from outside.
    pub(crate) fn looks(&self, cfg: &Config) -> Foe {
        let giants: i64 = self.golems.iter().map(|g| g.units(cfg)).sum();
        Foe { mix: self.garrison(cfg), giants: giants * 100 / (giants + self.defenders(cfg)).max(1), guard: self.wall.guard(&cfg.walls) }
    }

    /// Once a day in a war being prepared: fusers and an engine, for a wall that is worth it.
    pub(super) fn equip(&mut self, cfg: &Config, spare: i64) {
        let a = &cfg.arms;
        let (party, village, town) = (self.party(cfg), self.stage >= VILLAGE, self.stage >= TOWN);
        let powder = self.goods.count(Good::Gunpowder);
        let Some(war) = &mut self.campaign else { return };
        let Some(foe) = war.foe else { return };
        let mut spare = spare;
        if town && foe.guard >= a.engine_guard && war.kit.engine.is_none() {
            let engine = if self.stage == CITY { Engine::Catapult } else { Engine::Ladder };
            if spare >= engine.clay() {
                war.kit.engine = Some(engine);
                spare -= engine.clay();
                self.stock -= engine.clay();
            }
        }
        let most = (party * a.fusers[style(self.faction)] / 100).min(a.most_fusers);
        let n = (most - war.kit.fusers).min(powder).min(spare / FUSER).min(a.fusers_a_day);
        if village && n > 0 && self.goods.take(Good::Gunpowder, n) {
            war.kit.fusers += n;
            self.stock -= n * FUSER;
        }
    }

    /// Takes everything back into the store.
    pub(super) fn unpack(&mut self, kit: &Kit) {
        self.stock += kit.clay();
        self.goods.add(Good::Gunpowder, kit.fusers);
    }

    /// A way in that the army has the means for, if it wants to use them.
    pub(super) fn armed_way(&mut self, cfg: &Config, war: &Campaign) -> Option<Way> {
        let wall = war.foe.is_some_and(|f| f.guard > 0);
        let way = match war.kit.engine {
            Some(Engine::Ladder) => Way::Ladder,
            Some(Engine::Catapult) => Way::Catapult,
            None if wall && war.kit.fusers >= 2 => Way::Fuse,
            None => return None,
        };
        self.rng.percent(cfg.arms.use_percent).then_some(way)
    }

    /// Fusers run ahead and engines get to work, against whoever defends here.
    /// Returns what came of it and the clay left lying about.
    pub(super) fn open_with(&mut self, cfg: &Config, kit: &mut Kit, way: Way, open: bool) -> (Opening, i64) {
        let a = &cfg.arms;
        let mix = self.garrison(cfg);
        let mut o = Opening { guard: 100, ..Opening::default() };
        let mut dropped = 0;
        if open {
            return (o, 0); // they are let in, and nobody blows up a friend
        }
        let wall = self.wall.guard(&cfg.walls);
        if let Some(e) = kit.engine.filter(|_| matches!(way, Way::Ladder | Way::Catapult) && wall > 0) {
            o.engine = Some(e);
            // Only a wall with towers has anything to shoot back with.
            let shot = if self.wall.tier < TOWN { 0 } else if self.wall.tier == CITY { 2 * a.ballista_percent } else { a.ballista_percent };
            o.wrecked = self.rng.percent(shot);
            if o.wrecked {
                dropped += kit.leave_engine();
            } else {
                o.guard = if e == Engine::Ladder { a.ladder_percent } else { a.catapult_percent };
            }
        }
        o.fusers = std::mem::take(&mut kit.fusers);
        let t = &mut self.totals;
        t.ladders += (o.engine == Some(Engine::Ladder)) as u32;
        t.catapults += (o.engine == Some(Engine::Catapult)) as u32;
        t.wrecked += o.wrecked as u32;
        t.fusers += o.fusers as u32;
        // Arrows stop them, and a wet fuse does not burn.
        let stopped = (a.stop_percent + mix[Arm::Bow as usize] + if self.raining { a.wet_percent } else { 0 }).min(95);
        for _ in 0..o.fusers {
            if self.rng.percent(stopped) {
                dropped += FUSER / 2;
                self.totals.fallen += FUSER - FUSER / 2;
                continue;
            }
            self.totals.fallen += FUSER;
            o.through += 1;
            if wall > 0 && o.guard > 0 {
                // A baked wall takes a blast better.
                let baked = if self.kiln.is_some() { cfg.kilns.blast_percent } else { 100 };
                o.guard = (o.guard - a.blast_percent * a.blast_walls[style(self.faction)] / 100 * baked / 100).max(0);
                continue;
            }
            // Shields take the worst of it.
            let hit = a.blast_soldiers - (mix[Arm::Shield as usize] >= 30) as i64;
            for _ in 0..hit {
                if !self.marching && self.pop > 1 {
                    self.remove_random();
                    o.blown += 1;
                }
            }
        }
        dropped += o.blown * cfg.clay.fallen_pieces;
        self.totals.fallen += o.blown * (cfg.clay.soldier_pieces - cfg.clay.fallen_pieces);
        (o, dropped)
    }
}
