//! Tiny tools of fired clay. A city shapes them from its own store, lends them
//! out for a job, and they break after enough of those. Whoever finds none left
//! does the job by hand, as everyone did before there were any. Better ones of
//! flint, copper and iron come from their smith, see `mine`.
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
pub(super) const ALL: [Tool; TOOLS] = [Tool::Shovel, Tool::Pot, Tool::Trowel];
/// The clay in one, whatever it is. A player can hold it as an item, so this is not a setting.
pub const COST: i64 = BALL;
/// Of it goes back into the store when one is worn out at home.
const GROG: i64 = COST / 2;

/// `target` for a builder who shapes one: this, or one or two less. Next after the wall's.
pub(super) const MAKE: usize = walls::WOOD - 1;
/// What someone holds counts on from here for flint, copper and iron, with every kind in turn. After the crews' numbers.
const FINE: u8 = (TOOLS + gear::GEAR * gear::CREW + 1) as u8;

/// Better ones of one kind of ore, by kind of tool.
#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Fine {
    pub whole: [i64; TOOLS],
    pub idle: [i64; TOOLS],
    wear: [i64; TOOLS],
}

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
    /// Of flint, copper and iron. There is no clay in them.
    #[serde(default)]
    pub fine: [Fine; mine::ORES],
}

impl Tools {
    /// Of this kind, made or being used, of this grade or a better one. 0 is for clay.
    pub fn at_least(&self, grade: usize, k: usize) -> i64 {
        self.fine.iter().skip(grade.max(1) - 1).map(|f| f.whole[k]).sum::<i64>() + if grade == 0 { self.whole[k] } else { 0 }
    }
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

    /// Whether this one has such a tool in hand, of whatever grade.
    pub(super) fn uses(&self, i: usize, t: Tool) -> bool {
        let n = self.held(i);
        n == t as u8 + 1 || n >= FINE && (n - FINE) as usize % TOOLS == t as usize
    }

    /// Takes the best one for the job ahead, if there is any, and says of what grade it is.
    pub(super) fn borrow_tool(&mut self, i: usize, t: Tool) -> Option<usize> {
        debug_assert!(self.held(i) == 0);
        let k = t as usize;
        if let Some(g) = (0..mine::ORES).rev().find(|&g| self.tools.fine[g].idle[k] > 0) {
            self.tools.fine[g].idle[k] -= 1;
            self.grip(i, FINE + (g * TOOLS + k) as u8);
            return Some(g + 1);
        }
        if self.tools.idle[k] == 0 {
            return None;
        }
        self.tools.idle[k] -= 1;
        self.grip(i, k as u8 + 1);
        Some(0)
    }

    pub(super) fn grip(&mut self, i: usize, what: u8) {
        // Older saves have none.
        if self.soldiers.tool.len() <= i {
            self.soldiers.tool.resize(self.soldiers.job.len(), 0);
        }
        self.soldiers.tool[i] = what;
    }

    /// The grade and kind of the tiny tool this one held, if it was one. `then` is for something bigger.
    fn empty_hands(&mut self, i: usize, then: impl FnOnce(&mut Self, Gear)) -> Option<(usize, usize)> {
        let k = self.held(i).checked_sub(1)? as usize;
        let big = self.hauls(i);
        self.soldiers.tool[i] = 0;
        if let Some(n) = (k + 1).checked_sub(FINE as usize) {
            return Some((n / TOOLS + 1, n % TOOLS));
        }
        match big {
            Some(g) => {
                then(self, g);
                None
            }
            None => Some((0, k)),
        }
    }

    /// Back on the rack, no worse for it.
    pub(super) fn put_back(&mut self, i: usize) {
        if let Some((grade, k)) = self.empty_hands(i, Self::put_gear_down) {
            self.rack(grade)[k] += 1;
        }
    }

    fn rack(&mut self, grade: usize) -> &mut [i64; TOOLS] {
        if grade == 0 { &mut self.tools.idle } else { &mut self.tools.fine[grade - 1].idle }
    }

    /// Back on the rack after a job, unless that was one too many.
    pub(super) fn wear_tool(&mut self, cfg: &Config, i: usize) {
        let Some((grade, k)) = self.empty_hands(i, |c, g| c.wear_gear(cfg, g)) else { return };
        if grade > 0 {
            let f = &mut self.tools.fine[grade - 1];
            f.wear[k] += 1;
            if f.wear[k] < cfg.tools.uses[k] * cfg.mines.last_percent[grade - 1] / 100 {
                f.idle[k] += 1;
            } else {
                f.wear[k] = 0;
                f.whole[k] -= 1;
            }
            return;
        }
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
        if let Some((grade, k)) = self.empty_hands(i, Self::put_gear_down) {
            if grade > 0 {
                self.tools.fine[grade - 1].whole[k] -= 1;
                return;
            }
            self.break_tool(k);
        }
    }

    /// Someone is about to leave the world, and what they hold falls at a player's feet. Returns its clay.
    pub(crate) fn drop_tool(&mut self, i: u32, generation: u32) -> i64 {
        if !self.has(i, generation) {
            return 0;
        }
        let Some((grade, k)) = self.empty_hands(i as usize, Self::drop_gear) else { return 0 };
        if grade > 0 {
            self.tools.fine[grade - 1].whole[k] -= 1;
            return 0;
        }
        self.tools.whole[k] -= 1;
        COST
    }

    pub(crate) fn add_tools(&mut self, t: Tool, n: i64) {
        self.tools.whole[t as usize] += n;
        self.tools.idle[t as usize] += n;
    }

    pub(crate) fn add_fine(&mut self, t: Tool, grade: usize, n: i64) {
        let f = &mut self.tools.fine[grade - 1];
        f.whole[t as usize] += n;
        f.idle[t as usize] += n;
    }

    /// The tool they miss most, as a target for a builder.
    pub(super) fn tool_wanted(&self, cfg: &Config) -> Option<usize> {
        let (c, t) = (&cfg.tools, &self.tools);
        if t.making.iter().sum::<i64>() > self.pop / c.people_per_maker {
            return None;
        }
        (0..TOOLS).filter(|&k| k == Tool::Trowel as usize || self.active_holdings() > 0)
            .map(|k| (self.pop * c.per_100_people[k] / 100 - t.at_least(0, k) - t.making[k], k))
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
            for f in &t.fine {
                [f.whole[k], f.idle[k], f.wear[k]].into_iter().for_each(&mut *add);
            }
        }
    }
}
