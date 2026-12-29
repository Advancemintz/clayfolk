//! A waking lump: clay fired with crystals from below the iron. It gets up,
//! climbs down the mine to where no clay person can go, and brings up clay from
//! there for a few days. It needs no food, and then it goes back to sleep. All
//! of its own clay is still there afterwards, so what it costs is crystals.
//! It is made at the altar of a lighthouse.
//! Cities old enough to have iron have mostly dug up the clay around them.
use super::*;

/// `target` for the smith who fires one. After the tools'. Their load is the clay.
pub(super) const FIRE: usize = mine::SMITH - tools::TOOLS - 1;
/// As the grade of what a miner brings up.
pub(super) const CRYSTAL: usize = mine::ORES + 1;

#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Lump {
    pub crystals: i64,
    /// In the one that is up, or in the fire.
    pub clay: i64,
    /// When it goes back to sleep, or 0 if there is none.
    pub until: u64,
}

impl City {
    pub fn lump(&self) -> &Lump {
        &self.lump
    }

    /// Miners go for these once there is iron for the next tool.
    pub(super) fn wants_crystals(&self, cfg: &Config) -> bool {
        self.mine.pick == mine::ORES && self.blessed(cfg, wonder::Marvel::Lighthouse) && self.lump.clay == 0 && self.lump.crystals < cfg.waking.crystals
    }

    pub(super) fn go_waking(&mut self, cfg: &Config, i: usize) -> bool {
        let (c, l) = (&cfg.waking, &self.lump);
        let clay = c.clay_blocks * crate::BLOCK;
        // Out of the reserve if need be, as it comes back.
        if c.crystals == 0 || !self.blessed(cfg, wonder::Marvel::Lighthouse) || l.clay > 0 || l.crystals < c.crystals || self.stock < c.stock_blocks * crate::BLOCK {
            return false;
        }
        self.lump.crystals -= c.crystals;
        self.lump.clay = clay;
        self.stock -= clay;
        self.start(cfg, i, Job::Build, FIRE, c.crystals, cfg.mines.make_ticks);
        true
    }

    pub(super) fn woken(&mut self, cfg: &Config) {
        self.lump.until = (self.now / cfg.world.day_ticks + cfg.waking.days) * cfg.world.day_ticks; // in the morning
        self.totals.woken += 1;
        self.news.push(News::Woke { city: self.id });
    }

    /// The smith was called away.
    pub(super) fn not_woken(&mut self, crystals: i64) {
        self.lump.crystals += crystals;
        self.stock += std::mem::take(&mut self.lump.clay);
    }

    /// Once a day, in the morning.
    pub(super) fn lump_day(&mut self, cfg: &Config) {
        if self.lump.until == 0 {
            return;
        }
        // Since yesterday morning. There is always more down there.
        let found = cfg.waking.find_pieces;
        self.stock += found;
        self.totals.made += found;
        if self.now >= self.lump.until {
            self.news.push(News::Slept { city: self.id });
            self.lull();
        }
    }

    /// Puts it to sleep, and its clay with the rest.
    pub(super) fn lull(&mut self) {
        self.stock += self.lump.clay;
        self.lump = Lump { crystals: self.lump.crystals, ..Lump::default() };
    }

    /// For trying things out. Returns the clay that came into the world.
    pub(crate) fn grant_lump(&mut self, cfg: &Config) -> i64 {
        if self.lump.clay > 0 || self.marching {
            return 0;
        }
        self.lump.clay = cfg.waking.clay_blocks * crate::BLOCK;
        self.woken(cfg);
        self.lump.clay
    }

    pub(super) fn feed_lump(&self, add: &mut impl FnMut(i64)) {
        let l = &self.lump;
        [l.crystals, l.clay, l.until as i64].into_iter().for_each(add);
    }
}
