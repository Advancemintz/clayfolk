//! The great buildings of a great city. It picks the one it needs most, and each
//! needs something rare besides clay. The bigger the city, the more it may have.
//!
//! It goes up a little every day, from clay the city can spare, so hard times
//! hold it up. Raiders who win knock some of it down, and it is mended the same
//! way. It does its work once finished, for as long as most of it stands.
use super::*;
use super::goods::Good;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Marvel {
    /// Its bell calls more people to defend the city.
    Bell,
    /// Scouts find their way back from farther off, and see more.
    Lighthouse,
    /// Fighters train here.
    Colosseum,
    /// They know their rivals, and find the words to make peace.
    Library,
}

impl Marvel {
    pub const ALL: [Marvel; 4] = [Marvel::Bell, Marvel::Lighthouse, Marvel::Colosseum, Marvel::Library];

    pub fn needs(self) -> Good {
        match self {
            Marvel::Bell => Good::Copper,
            Marvel::Lighthouse => Good::Glowstone,
            Marvel::Colosseum => Good::Gold,
            Marvel::Library => Good::Books,
        }
    }
}

#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Wonder {
    pub kind: Marvel,
    /// Clay in it so far.
    pub clay: i64,
    pub since: u64,
    pub finished: Option<u64>,
}

/// How much it weighs, next to 100 for a city in the worst trouble: having all of
/// the rare thing it takes, living where that is found, and having set its heart on it.
const HAVE: i64 = 40;
const NEAR: i64 = 20;
const SET: i64 = 15;
/// Days that a lost fight is on their minds.
const SHAKEN: u64 = 30;

/// Saves from before a city could have more than one have it alone, or nothing.
pub(super) fn one_or_more<'de, D: serde::Deserializer<'de>>(d: D) -> Result<Vec<Wonder>, D::Error> {
    #[derive(Deserialize)]
    #[serde(untagged)]
    enum Kept {
        Many(Vec<Wonder>),
        One(Option<Wonder>),
    }
    Ok(match Kept::deserialize(d)? {
        Kept::Many(all) => all,
        Kept::One(one) => one.into_iter().collect(),
    })
}

impl City {
    /// In the order they were begun.
    pub fn wonders(&self) -> &[Wonder] {
        &self.wonders
    }

    /// The one it would build next, if it may have another.
    pub fn dream(&self) -> Option<Marvel> {
        self.dream
    }

    /// Started and never finished yet.
    pub(super) fn raising_wonder(&self) -> bool {
        self.wonders.iter().any(|w| w.finished.is_none())
    }

    fn owns(&self, kind: Marvel) -> bool {
        self.wonders.iter().any(|w| w.kind == kind)
    }

    /// How many it has the size for. Every city dreams of its first.
    fn wonders_for(&self, cfg: &Config) -> usize {
        1 + cfg.wonders.more_districts.iter().filter(|n| self.districts >= **n).count()
    }

    /// How much good this one would do here, up to 100, and how easy its material is to come by.
    fn longs_for(&self, cfg: &Config, kind: Marvel) -> i64 {
        let fierce = cfg.factions[self.faction].raid_percent.clamp(0, 100);
        let foes = self.quarrels() as i64;
        let need = match kind {
            // They were beaten, or may be soon.
            Marvel::Bell => {
                let shaken = self.beaten_at.is_some_and(|t| self.now < t + SHAKEN * cfg.world.day_ticks);
                foes * 12 + if shaken { 60 } else { 0 }
            }
            // Nowhere to dig next.
            Marvel::Lighthouse => 70 - 8 * self.known.len() as i64,
            // They look for a fight.
            Marvel::Colosseum => fierce * 4 / 10 + if self.campaign.is_some() { 20 } else { 0 },
            // They would rather not have one.
            Marvel::Library => (100 - fierce) * 5 / 10 + foes * 6,
        };
        let have = self.goods.count(kind.needs()).min(cfg.wonders.rare) * HAVE / cfg.wonders.rare.max(1);
        need.clamp(0, 100) + have
            + if self.plenty().1.rare() == Some(kind.needs()) { NEAR } else { 0 }
            + if self.dream == Some(kind) { SET } else { 0 }
    }

    /// Picks the one to build next. It may think again until it begins.
    pub(super) fn choose_wonder(&mut self, cfg: &Config) {
        self.dream = if self.stage < CITY || self.wonders.len() >= self.wonders_for(cfg) {
            None
        } else {
            self.best_wonder(cfg)
        };
    }

    fn best_wonder(&self, cfg: &Config) -> Option<Marvel> {
        Marvel::ALL.into_iter().filter(|k| !self.owns(*k)).max_by_key(|k| (self.longs_for(cfg, *k), Reverse(*k as u8)))
    }

    /// Whether this one stands here and does its work.
    pub(super) fn blessed(&self, cfg: &Config, kind: Marvel) -> bool {
        self.wonders.iter().any(|w| w.kind == kind && w.finished.is_some() && w.clay * 100 >= cfg.wonders.cost() * cfg.wonders.works_percent)
    }

    /// Percent of the people who turn out when the city is attacked.
    pub(super) fn rallied(&self, cfg: &Config) -> i64 {
        if self.blessed(cfg, Marvel::Bell) { cfg.war.defend_percent.max(cfg.wonders.bell_percent) } else { cfg.war.defend_percent }
    }

    pub(super) fn trained(&self, cfg: &Config, skill: i64) -> i64 {
        self.baked(cfg, if self.blessed(cfg, Marvel::Colosseum) { skill * cfg.wonders.train_percent / 100 } else { skill })
    }

    /// Once a day: looks for what it takes, starts on it, and builds or mends.
    pub(super) fn wonder_day(&mut self, cfg: &Config) {
        let c = &cfg.wonders;
        if self.marching || self.stage < CITY || self.hungry_days > 0 {
            return;
        }
        let share = (c.cost() + c.days - 1) / c.days;
        self.choose_wonder(cfg);
        // One great project at a time.
        if let Some(kind) = self.dream.filter(|_| self.districts >= cfg.districts.great && !self.raising_wonder()) {
            let shaping = self.moulding.is_some_and(|m| m.kind == golems::AVATAR);
            if self.goods.count(kind.needs()) < c.rare {
                if self.rng.below(c.find_days) == 0 {
                    self.goods.add(kind.needs(), 1);
                }
            } else if !shaping && self.stock - self.reserve(cfg) >= share && matches!(self.plan, Plan::Grow | Plan::Hold) {
                self.begin_wonder(cfg, kind);
            }
        }
        // The older ones are mended first.
        let mut spare = (self.stock - self.reserve(cfg)).min(share).max(0);
        for w in &mut self.wonders {
            let add = spare.min(c.cost() - w.clay).max(0);
            w.clay += add;
            self.stock -= add;
            spare -= add;
        }
        self.crown(cfg);
    }

    fn begin_wonder(&mut self, cfg: &Config, kind: Marvel) {
        self.goods.take(kind.needs(), cfg.wonders.rare);
        self.wonders.push(Wonder { kind, clay: 0, since: self.now, finished: None });
        self.news.push(News::Wonder { city: self.id, wonder: kind, finished: false });
        self.choose_wonder(cfg);
    }

    /// The day it is done.
    fn crown(&mut self, cfg: &Config) {
        for w in self.wonders.iter_mut().filter(|w| w.finished.is_none() && w.clay >= cfg.wonders.cost()) {
            w.finished = Some(self.now);
            self.news.push(News::Wonder { city: self.id, wonder: w.kind, finished: true });
        }
    }

    /// Winning raiders knock some of the biggest one down.
    pub(super) fn spoil_wonder(&mut self, cfg: &Config) {
        if let Some(w) = self.wonders.iter_mut().max_by_key(|w| (w.clay, Reverse(w.kind as u8))) {
            let lost = w.clay * cfg.wonders.spoil_percent / 100;
            w.clay -= lost;
            self.totals.ruins += lost;
        }
    }

    /// Somebody broke this much out of it. Returns how much there really was.
    pub(crate) fn chip_wonder(&mut self, kind: Option<Marvel>, pieces: i64) -> i64 {
        let Some(w) = self.wonders.iter_mut().find(|w| kind.is_none_or(|k| k == w.kind)) else { return 0 };
        let lost = pieces.clamp(0, w.clay);
        w.clay -= lost;
        lost
    }

    /// Clay in all of them.
    pub(super) fn wonder_clay(&self) -> i64 {
        self.wonders.iter().map(|w| w.clay).sum()
    }

    /// Nobody can take them along. Returns the clay left standing there.
    pub(super) fn leave_wonders(&mut self) -> i64 {
        self.dream = None;
        std::mem::take(&mut self.wonders).iter().map(|w| w.clay).sum()
    }

    /// For trying things out: starts one, and finishes it if asked. Without a kind
    /// it is the one they are at, or else the next they would like. Returns the clay it brought.
    pub(crate) fn grant_wonder(&mut self, cfg: &Config, kind: Option<Marvel>, whole: bool) -> i64 {
        if self.marching || self.pop == 0 {
            return 0;
        }
        let at_it = self.wonders.iter().find(|w| w.finished.is_none()).map(|w| w.kind);
        let Some(kind) = kind.or(at_it).or_else(|| self.best_wonder(cfg)) else { return 0 };
        if !self.owns(kind) {
            self.goods.add(kind.needs(), cfg.wonders.rare);
            self.begin_wonder(cfg, kind);
        }
        let Some(w) = self.wonders.iter_mut().find(|w| whole && w.kind == kind) else { return 0 };
        let add = cfg.wonders.cost() - w.clay;
        w.clay += add;
        self.crown(cfg);
        add
    }
}
