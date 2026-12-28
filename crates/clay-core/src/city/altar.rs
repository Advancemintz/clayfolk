//! Every finished wonder has an altar, where a city makes what nobody else
//! can: its avatar, and one thing that goes with that wonder. It keeps one of
//! each. They are of clay, and raiders who win carry them off.
use super::*;
use super::wonder::Marvel;

#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Making {
    /// Whose altar it is made at.
    pub kind: Marvel,
    pub clay: i64,
    pub since: u64,
    pub until: u64,
}

#[derive(Clone, Default, Debug, Serialize, Deserialize)]
pub struct Altar {
    pub making: Option<Making>,
    /// Pieces of clay in each thing they have, in the order of the wonders. The
    /// lighthouse makes lumps, which see to themselves.
    pub things: [i64; 4],
}

/// For the ledger and the raiders' packs.
pub(super) fn clay(things: &[i64; 4]) -> i64 {
    things.iter().sum()
}

impl City {
    pub fn altar(&self) -> &Altar {
        &self.altar
    }

    /// Whether they have what is made at that wonder's altar.
    pub fn has_thing(&self, kind: Marvel) -> bool {
        self.altar.things[kind as usize] > 0
    }

    /// Whether an altar stands here at all.
    pub(super) fn at_altar(&self, cfg: &Config) -> bool {
        Marvel::ALL.into_iter().any(|k| self.blessed(cfg, k))
    }

    /// What they would make next.
    fn thing_wanted(&self, cfg: &Config) -> Option<Marvel> {
        Marvel::ALL.into_iter().find(|&k| k != Marvel::Lighthouse && !self.has_thing(k) && self.blessed(cfg, k))
    }

    /// What it keeps, or still looks for, to lay on an altar.
    pub(super) fn for_altar(&self, cfg: &Config, good: goods::Good) -> i64 {
        let wanted = self.altar.making.is_none() && self.thing_wanted(cfg).is_some_and(|k| k.needs() == good);
        if wanted { cfg.altars.rare } else { 0 }
    }

    /// Once a day: finishes what lies there, or begins on something.
    pub(super) fn altar_day(&mut self, cfg: &Config) {
        let c = &cfg.altars;
        if let Some(m) = self.altar.making {
            if !self.blessed(cfg, m.kind) {
                self.clear_altar(); // knocked down
            } else if self.now >= m.until {
                self.altar.making = None;
                // They may have carried one home in the meantime.
                let mut things = [0; 4];
                things[m.kind as usize] = m.clay;
                self.keep_things(things);
                self.totals.things += 1;
                self.news.push(News::Crafted { city: self.id, thing: m.kind });
            }
            return;
        }
        if self.marching || self.hungry_days > 0 {
            return;
        }
        let Some(kind) = self.thing_wanted(cfg) else { return };
        let clay = c.clay_blocks * crate::BLOCK;
        if self.goods.count(kind.needs()) < c.rare {
            if self.rng.below(c.find_days) == 0 {
                self.goods.add(kind.needs(), 1);
            }
        } else if self.stock - self.reserve(cfg) >= clay {
            self.goods.take(kind.needs(), c.rare);
            self.stock -= clay;
            self.altar.making = Some(Making { kind, clay, since: self.now, until: self.now + c.days * cfg.world.day_ticks });
        }
    }

    /// With an ear in the wall they hear raiders early, and more have time to turn out. In percent of the people.
    pub(super) fn heard_early(&self, cfg: &Config) -> i64 {
        if self.has_thing(Marvel::Bell) && self.wall.pieces > 0 { cfg.altars.ear_percent } else { 0 }
    }

    /// How well they fight at home with a champion among them, in percent.
    pub(super) fn championed(&self, cfg: &Config) -> i64 {
        // It goes along to war.
        if self.away > 0 { 100 } else { self.led_by_champion(cfg, self.defenders(cfg)) }
    }

    /// The same for so many soldiers anywhere. It means more to a few of them.
    pub(super) fn led_by_champion(&self, cfg: &Config, soldiers: i64) -> i64 {
        if !self.has_thing(Marvel::Colosseum) {
            return 100;
        }
        100 + (cfg.altars.champion_strength * 100 / soldiers.max(1)).min(cfg.altars.champion_most_percent)
    }

    /// Ticks for a newcomer to be ready. With a tablet nobody has to learn it all anew.
    pub(super) fn birth_ticks(&self, cfg: &Config) -> u64 {
        cfg.work.birth_ticks * if self.has_thing(Marvel::Library) { cfg.altars.young_percent } else { 100 } / 100
    }

    /// Raiders carry off all of it.
    pub(super) fn loot_altar(&mut self, by: u32) -> [i64; 4] {
        let things = std::mem::take(&mut self.altar.things);
        if clay(&things) > 0 {
            let which = Marvel::ALL.into_iter().filter(|k| things[*k as usize] > 0).collect();
            self.news.push(News::Looted { city: self.id, by, things: which });
        }
        things
    }

    /// Home with someone else's. A second one is only clay.
    pub(super) fn keep_things(&mut self, things: [i64; 4]) {
        for (mine, clay) in self.altar.things.iter_mut().zip(things) {
            if *mine > 0 { self.stock += clay } else { *mine = clay }
        }
    }

    pub(super) fn altar_clay(&self) -> i64 {
        clay(&self.altar.things) + self.altar.making.map_or(0, |m| m.clay)
    }

    /// What is not done yet is only clay again.
    pub(super) fn clear_altar(&mut self) {
        self.stock += self.altar.making.take().map_or(0, |m| m.clay);
    }

    /// Nobody is left to use them.
    pub(super) fn melt_altar(&mut self) {
        self.stock += self.altar_clay();
        self.altar = Altar::default();
    }

    /// For trying things out. Returns the clay that came into the world.
    pub(crate) fn grant_thing(&mut self, cfg: &Config, kind: Marvel) -> i64 {
        if self.marching || self.pop == 0 || self.has_thing(kind) {
            return 0;
        }
        if kind == Marvel::Lighthouse {
            return self.grant_lump(cfg);
        }
        let clay = cfg.altars.clay_blocks * crate::BLOCK;
        self.altar.things[kind as usize] = clay;
        self.news.push(News::Crafted { city: self.id, thing: kind });
        clay
    }

    pub(super) fn feed_altar(&self, add: &mut impl FnMut(i64)) {
        self.altar.things.into_iter().for_each(&mut *add);
        if let Some(m) = self.altar.making {
            [m.kind as i64, m.clay, m.until as i64].into_iter().for_each(add);
        }
    }
}
