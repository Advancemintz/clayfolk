//! What beats in a great golem, and what water does to one without it.
//!
//! Clay that was never fired goes soft in the rain. A heart changes that, or
//! gives a golem something else: a blaze rod burns and bakes it from within, an
//! echo shard lets it shout, and a heart of the sea keeps water out. Whoever
//! holds the field picks up the hearts of the fallen.
use super::golems::{COLOSSUS, GOLEM};
use super::*;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Heart {
    Fire,
    Echo,
    Sea,
}

impl Heart {
    pub const ALL: [Heart; 3] = [Heart::Fire, Heart::Echo, Heart::Sea];
    /// Water does it no harm.
    pub fn dry(self) -> bool {
        self != Heart::Echo
    }
}

impl Force {
    /// How well they fight for their numbers, in percent, with what their
    /// golems have for hearts and with the weather.
    pub(super) fn heartened(&self, cfg: &Config, raining: bool) -> i64 {
        let h = &cfg.hearts;
        let extra: i64 = self.golems.iter().filter(|g| g.kind != golems::AVATAR).map(|g| {
            let own = g.heart.map_or(0, |x| h.strength_percent[x as usize]);
            let wet = if raining && !g.heart.is_some_and(Heart::dry) { h.wet_percent } else { 0 };
            g.units(cfg) * (own - wet)
        }).sum();
        // Exactly 100 without any of this, so ordinary battles stay as they were.
        100 + extra / self.units(cfg).max(1)
    }

    /// Those who hold the field have their own fallen hearts and the others'.
    pub(super) fn pick_up(&mut self, from: &mut Force) {
        self.hearts.append(&mut from.hearts);
    }
}

impl City {
    /// Kept until there is a golem to put them in.
    pub fn hearts(&self) -> &[Heart] {
        &self.hearts
    }

    /// Once a day. A city comes across something fit for a heart now and then,
    /// and sets what it has into a golem that has none.
    pub(super) fn heart_day(&mut self, cfg: &Config) {
        let wants = |g: &Golem| matches!(g.kind, GOLEM | COLOSSUS) && g.heart.is_none();
        if !self.golems.iter().any(wants) {
            return;
        }
        if self.hearts.is_empty() && self.stage >= CITY && self.rng.below(cfg.hearts.find_days) == 0 {
            self.hearts.push(Heart::ALL[self.rng.below(3) as usize]);
        }
        let now = self.now;
        for g in self.golems.iter_mut().filter(|g| wants(g) && g.engaged <= now) {
            if self.hearts.is_empty() {
                break;
            }
            g.heart = Some(self.hearts.remove(0));
        }
    }

    /// Given, or brought home from a battle. There is no use for a heap of them.
    pub(crate) fn treasure_hearts(&mut self, cfg: &Config, more: impl IntoIterator<Item = Heart>) {
        let room = cfg.hearts.most.saturating_sub(self.hearts.len());
        self.hearts.extend(more.into_iter().take(room));
    }
}
