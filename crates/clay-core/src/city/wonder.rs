//! The one great building of a great city. Each faction has its own, and each
//! needs something rare besides clay.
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
    /// Each style of faction has its own.
    pub fn of(faction: usize) -> Self {
        [Marvel::Bell, Marvel::Lighthouse, Marvel::Colosseum, Marvel::Library][crate::config::style(faction)]
    }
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

impl City {
    pub fn wonder(&self) -> Option<&Wonder> {
        self.wonder.as_ref()
    }

    /// Started and never finished yet.
    pub(super) fn raising_wonder(&self) -> bool {
        self.wonder.is_some_and(|w| w.finished.is_none())
    }

    /// Whether this one stands here and does its work.
    pub(super) fn blessed(&self, cfg: &Config, kind: Marvel) -> bool {
        self.wonder.is_some_and(|w| w.kind == kind && w.finished.is_some() && w.clay * 100 >= cfg.wonders.cost() * cfg.wonders.works_percent)
    }

    /// Percent of the people who turn out when the city is attacked.
    pub(super) fn rallied(&self, cfg: &Config) -> i64 {
        if self.blessed(cfg, Marvel::Bell) { cfg.war.defend_percent.max(cfg.wonders.bell_percent) } else { cfg.war.defend_percent }
    }

    pub(super) fn trained(&self, cfg: &Config, skill: i64) -> i64 {
        if self.blessed(cfg, Marvel::Colosseum) { skill * cfg.wonders.train_percent / 100 } else { skill }
    }

    /// Once a day: looks for what it takes, starts on it, and builds or mends.
    pub(super) fn wonder_day(&mut self, cfg: &Config) {
        let c = &cfg.wonders;
        if self.marching || self.stage < CITY || self.hungry_days > 0 {
            return;
        }
        let spare = self.stock - self.reserve(cfg);
        let share = (c.cost() + c.days - 1) / c.days;
        if self.wonder.is_none() {
            let kind = Marvel::of(self.faction);
            if self.districts < cfg.districts.great {
                return;
            }
            if self.goods.count(kind.needs()) < c.rare {
                if self.rng.below(c.find_days) == 0 {
                    self.goods.add(kind.needs(), 1);
                }
                return;
            }
            // One great project at a time.
            let shaping = self.moulding.is_some_and(|m| m.kind == golems::AVATAR);
            if shaping || spare < share || !matches!(self.plan, Plan::Grow | Plan::Hold) {
                return;
            }
            self.begin_wonder(cfg);
        }
        let Some(w) = self.wonder.as_mut() else { return };
        let add = share.min(c.cost() - w.clay).min(spare).max(0);
        w.clay += add;
        self.stock -= add;
        self.crown(cfg);
    }

    fn begin_wonder(&mut self, cfg: &Config) {
        let kind = Marvel::of(self.faction);
        self.goods.take(kind.needs(), cfg.wonders.rare);
        self.wonder = Some(Wonder { kind, clay: 0, since: self.now, finished: None });
        self.news.push(News::Wonder { city: self.id, wonder: kind, finished: false });
    }

    /// The day it is done.
    fn crown(&mut self, cfg: &Config) {
        if let Some(w) = self.wonder.as_mut().filter(|w| w.finished.is_none() && w.clay >= cfg.wonders.cost()) {
            w.finished = Some(self.now);
            self.news.push(News::Wonder { city: self.id, wonder: w.kind, finished: true });
        }
    }

    /// Winning raiders knock some of it down.
    pub(super) fn spoil_wonder(&mut self, cfg: &Config) {
        if let Some(w) = self.wonder.as_mut() {
            let lost = w.clay * cfg.wonders.spoil_percent / 100;
            w.clay -= lost;
            self.totals.ruins += lost;
        }
    }

    /// Somebody broke this much out of it. Returns how much there really was.
    pub(crate) fn chip_wonder(&mut self, pieces: i64) -> i64 {
        let Some(w) = self.wonder.as_mut() else { return 0 };
        let lost = pieces.clamp(0, w.clay);
        w.clay -= lost;
        lost
    }

    /// Nobody can take it along. Returns the clay left standing there.
    pub(super) fn leave_wonder(&mut self) -> i64 {
        self.wonder.take().map_or(0, |w| w.clay)
    }

    /// For trying things out: starts one, and finishes it if asked. Returns the clay it brought.
    pub(crate) fn grant_wonder(&mut self, cfg: &Config, whole: bool) -> i64 {
        if self.marching || self.pop == 0 {
            return 0;
        }
        if self.wonder.is_none() {
            self.goods.add(Marvel::of(self.faction).needs(), cfg.wonders.rare);
            self.begin_wonder(cfg);
        }
        let Some(w) = self.wonder.as_mut().filter(|_| whole) else { return 0 };
        let add = cfg.wonders.cost() - w.clay;
        w.clay += add;
        self.crown(cfg);
        add
    }
}
