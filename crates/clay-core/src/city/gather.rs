//! Growing together. Where nobody takes another's clay by force, small places near a bigger one of their friends give up
//! their own fire and move in, and cities have hands to spare for making clay. Only in worlds that are set to be
//! peaceful: elsewhere wars bring clay together.
use super::*;
use crate::world::World;

/// How many work at making clay from mud, in percent of the usual.
pub(super) fn hands(cfg: &Config, stage: usize) -> i64 {
    if stage == CITY && cfg.settings.peaceful() { cfg.peace.hands_percent } else { 100 }
}

impl City {
    /// Once a day. Those who know a player stay, or somebody would find their friends gone.
    pub(super) fn gather_day(&mut self, cfg: &Config) {
        let p = &cfg.peace;
        if cfg.settings.peaceful() && self.stage <= VILLAGE && self.bound_for.is_none() && !self.seeking && self.relations.is_empty()
            && self.now >= self.founded_at + p.days * cfg.world.day_ticks && self.rng.percent(p.join_percent) && self.free_to_go()
        {
            self.seeking = true;
            self.send(Msg::Gather);
        }
    }
}

impl World {
    /// The nearest bigger place of friends that has beds for all of them.
    pub(crate) fn town_to_join(&self, from: u32) -> Option<u32> {
        let (a, cfg) = (&self.cities[from as usize], &self.map.cfg);
        self.cities.iter()
            .filter(|c| c.id != from && c.stage >= TOWN && c.population() >= a.population() * cfg.peace.times)
            .filter(|c| a.friends_with(c) || a.truce_with(c.id, self.now))
            .map(|c| (distance(a.pos, c.pos), c.id)).filter(|c| c.0 <= cfg.peace.reach)
            .filter(|c| self.cities[c.1 as usize].has_room(cfg, a.population())).min().map(|c| c.1)
    }
}
