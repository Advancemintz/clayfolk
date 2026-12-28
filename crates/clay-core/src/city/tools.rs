//! Tiny tools of fired clay. A city shapes them from its own store, lends them
//! out for a job, and they break after enough of those. Whoever finds none left
//! does the job by hand, as everyone did before there were any.
use super::*;
use super::gear::Gear;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Tool {
    /// Digs faster.
    Shovel,
    /// Carried on the head, so more fits in one trip.
    Pot,
    /// Builds faster.
    Trowel,
}
pub const TOOLS: usize = 3;
const ALL: [Tool; TOOLS] = [Tool::Shovel, Tool::Pot, Tool::Trowel];
/// The clay in one, whatever it is. A player can hold it as an item, so this is not a setting.
pub const COST: i64 = BALL;
/// Of it goes back into the store when one is worn out at home.
const GROG: i64 = COST / 2;

/// `target` for a builder who shapes one: this, or one or two less. Next after the wall's.
pub(super) const MAKE: usize = walls::WOOD - 1;

/// By kind.
#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Tools {
    /// Fit for use, in someone's hands or not.
    pub whole: [i64; TOOLS],
    /// Waiting on the rack.
    pub idle: [i64; TOOLS],
    making: [i64; TOOLS],
    /// Jobs done since the last one broke.
    wear: [i64; TOOLS],
}

impl Tools {
    pub(super) fn clay(&self) -> i64 {
        self.whole.iter().sum::<i64>() * COST
    }
}

/// Which tool a builder is busy making, if it is a tool at all.
pub(super) fn made_at(target: usize) -> Option<Tool> {
    (target <= MAKE && target > MAKE - TOOLS).then(|| ALL[MAKE - target])
}

impl City {
    pub fn tools(&self) -> &Tools {
        &self.tools
    }

    /// What someone holds, as the game is told: 0 for nothing.
    pub(super) fn held(&self, i: usize) -> u8 {
        self.soldiers.tool.get(i).copied().unwrap_or(0)
    }

    /// Takes one for the job ahead, if there is one.
    pub(super) fn borrow_tool(&mut self, i: usize, t: Tool) -> bool {
        debug_assert!(self.held(i) == 0);
        let k = t as usize;
        if self.tools.idle[k] == 0 {
            return false;
        }
        self.tools.idle[k] -= 1;
        self.grip(i, k as u8 + 1);
        true
    }

    pub(super) fn grip(&mut self, i: usize, what: u8) {
        // Older saves have none.
        if self.soldiers.tool.len() <= i {
            self.soldiers.tool.resize(self.soldiers.job.len(), 0);
        }
        self.soldiers.tool[i] = what;
    }

    /// The tiny tool this one held, if it was one. `then` is for something bigger.
    fn empty_hands(&mut self, i: usize, then: impl FnOnce(&mut Self, Gear)) -> Option<usize> {
        let k = self.held(i).checked_sub(1)? as usize;
        let big = self.hauls(i);
        self.soldiers.tool[i] = 0;
        match big {
            Some(g) => {
                then(self, g);
                None
            }
            None => Some(k),
        }
    }

    /// Back on the rack, no worse for it.
    pub(super) fn put_back(&mut self, i: usize) {
        if let Some(k) = self.empty_hands(i, Self::put_gear_down) {
            self.tools.idle[k] += 1;
        }
    }

    /// Back on the rack after a job, unless that was one too many.
    pub(super) fn wear_tool(&mut self, cfg: &Config, i: usize) {
        let Some(k) = self.empty_hands(i, |c, g| c.wear_gear(cfg, g)) else { return };
        self.tools.wear[k] += 1;
        if self.tools.wear[k] < cfg.tools.uses[k] {
            self.tools.idle[k] += 1;
        } else {
            self.tools.wear[k] = 0;
            self.break_tool(k);
            // Crushed shards make the next clay stronger.
            self.totals.worn -= GROG;
            self.stock += GROG;
        }
    }

    fn break_tool(&mut self, k: usize) {
        self.tools.whole[k] -= 1;
        self.totals.worn += COST;
    }

    /// Lost with its owner.
    pub(super) fn lose_tool(&mut self, i: usize) {
        // The city fetches what is left of a crew's.
        if let Some(k) = self.empty_hands(i, Self::put_gear_down) {
            self.break_tool(k);
        }
    }

    /// Someone is about to leave the world, and what they hold falls at a player's feet. Returns its clay.
    pub(crate) fn drop_tool(&mut self, i: u32, generation: u32) -> i64 {
        if !self.has(i, generation) {
            return 0;
        }
        let Some(k) = self.empty_hands(i as usize, Self::drop_gear) else { return 0 };
        self.tools.whole[k] -= 1;
        COST
    }

    pub(crate) fn add_tools(&mut self, t: Tool, n: i64) {
        self.tools.whole[t as usize] += n;
        self.tools.idle[t as usize] += n;
    }

    /// The tool they miss most, as a target for a builder.
    pub(super) fn tool_wanted(&self, cfg: &Config) -> Option<usize> {
        let (c, t) = (&cfg.tools, &self.tools);
        if t.making.iter().sum::<i64>() > self.pop / c.people_per_maker {
            return None;
        }
        (0..TOOLS).filter(|&k| k == Tool::Trowel as usize || self.active_holdings() > 0)
            .map(|k| (self.pop * c.per_100_people[k] / 100 - t.whole[k] - t.making[k], k))
            .filter(|w| w.0 > 0).max_by_key(|w| (w.0, Reverse(w.1))).map(|w| MAKE - w.1)
    }

    pub(super) fn begin_tool(&mut self, target: usize) {
        self.tools.making[made_at(target).expect("a tool") as usize] += 1;
    }

    /// Done, or given up. Whoever calls this moves the clay.
    pub(super) fn end_tool(&mut self, t: Tool, done: bool) {
        self.tools.making[t as usize] -= 1;
        if done {
            self.add_tools(t, 1);
            self.totals.tools += 1;
        }
    }

    pub(super) fn feed_tools(&self, add: &mut impl FnMut(i64)) {
        let t = &self.tools;
        for k in 0..TOOLS {
            [t.whole[k], t.idle[k], t.wear[k]].into_iter().for_each(&mut *add);
        }
    }
}
