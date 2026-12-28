//! Ways into a walled city. Most raiders go for a gate, but some break the
//! wall somewhere quieter, hide inside a present, or come as friends and have
//! a gate opened from inside. The raiders choose before they set out. The
//! defenders only find out when they arrive.
use super::*;

#[derive(Clone, Copy, Default, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Way {
    /// Break down a gate.
    #[default]
    Gate,
    /// Break a hole somewhere else.
    Wall,
    /// Hide in a wooden horse left as a present.
    Gift,
    /// Talk their way in as envoys or friends.
    Guests,
    /// Over the wall. This and the rest take something made for it.
    Ladder,
    /// Shoot a hole in it.
    Catapult,
    /// Blow it up.
    Fuse,
}
/// Those that take no preparation, in the order of `ways` in the balance file.
pub const WAYS: [Way; 4] = [Way::Gate, Way::Wall, Way::Gift, Way::Guests];

impl City {
    /// How a raid means to get in.
    pub(crate) fn choose_way(&mut self, cfg: &Config, target: u32) -> Way {
        // A friend is already trusted, so breaking a truce is a trick in itself.
        if self.truce_with(target, self.now) && self.rng.percent(cfg.siege.backstab_percent) {
            return Way::Guests;
        }
        let mut n = self.rng.below(cfg.siege.ways.iter().sum::<i64>().max(1));
        for (way, w) in WAYS.into_iter().zip(cfg.siege.ways) {
            if n < w {
                return way;
            }
            n -= w;
        }
        Way::Gate
    }

    /// Whether the city falls for it and lets them in. It is on its guard for
    /// a good while after any trick, whether or not that one worked.
    pub(super) fn fooled(&mut self, cfg: &Config, way: Way, friends: bool) -> bool {
        let s = &cfg.siege;
        // Nobody needs a trick where there is no gate to open.
        if !matches!(way, Way::Gift | Way::Guests) || self.wall.pieces == 0 {
            return false;
        }
        let believed = self.now >= self.wise_until && !self.on_guard();
        self.wise_until = self.now + s.wise_days * cfg.world.day_ticks;
        believed && self.rng.percent(if friends && way == Way::Guests { s.friend_percent } else { s.fooled_percent })
    }
}
