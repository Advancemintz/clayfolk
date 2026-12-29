//! Tiny mines, and better tools from what comes out of them. Nobody has to
//! bring a city anything for this. Villages dig a hole of their own, and each
//! layer needs a pick made from the one above it: flint with bare hands, copper
//! with a flint pick, and iron with a copper one. A smith makes the tools at a
//! tiny anvil. None of this has any clay in it.
//!
//! Below iron there is one more layer, and it is not rock. A city that digs on breaks through to the land under
//! the map (see `doors`). From then on a little umber comes up, which is a clay of that land and is kept with
//! the goods, not counted with the clay of this one.
use super::*;
use super::goods::Good;
use super::tools::{TOOLS, Tool};

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Ore {
    Flint,
    Copper,
    Iron,
}
pub const ORES: usize = 3;
pub const ALL: [Ore; ORES] = [Ore::Flint, Ore::Copper, Ore::Iron];

/// `target` for someone in the mine. After those who were called. Their load is
/// ten times the grade of their pick, plus that of what they bring up.
const DOWN: usize = callup::CALLED as usize - 1;
/// For a smith who makes a pick. The next ones down make a shovel, a pot and a trowel. Their load is the grade.
pub(super) const SMITH: usize = DOWN - 1;

/// Grades count from 1 for flint. 0 is for bare hands.
#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Mine {
    /// Trips that went deeper so far.
    pub depth: i64,
    /// What lies by the mouth, by kind.
    pub ore: [i64; ORES],
    /// The grade of their picks.
    pub pick: usize,
    /// Ore in what is on the anvil.
    spent: i64,
    /// Under way now: picks, and tools by grade and kind.
    picks: i64,
    making: [[i64; TOOLS]; ORES],
    /// Trips that went on below iron.
    #[serde(default)]
    pub below: i64,
    /// Whether that broke through.
    #[serde(default)]
    pub breach: bool,
}

/// What someone brings up who went on below iron, and after the breach, in place of the grade of an ore. See `waking::CRYSTAL`.
const ON: usize = waking::CRYSTAL + 1;
const UMBER: usize = ON + 1;

pub(super) enum Work {
    Down,
    Pick,
    Make(Tool),
    /// See `waking`.
    Wake,
}

/// What a builder is doing for the mine, if anything.
pub(super) fn work_at(target: usize) -> Option<Work> {
    match target {
        DOWN => Some(Work::Down),
        SMITH => Some(Work::Pick),
        waking::FIRE => Some(Work::Wake),
        _ => (SMITH - TOOLS..SMITH).contains(&target).then(|| Work::Make(tools::ALL[SMITH - 1 - target])),
    }
}

/// How deep they are, as a grade.
fn layer(cfg: &Config, depth: i64) -> usize {
    cfg.mines.layers.iter().filter(|d| depth >= **d).count()
}

impl City {
    pub fn mine(&self) -> &Mine {
        &self.mine
    }

    /// Everything stays behind but the tools, and what they know how to make.
    pub(super) fn leave_mine(&mut self) {
        self.mine = Mine { pick: self.mine.pick, ore: self.mine.ore, ..Mine::default() };
    }

    /// Down the mine, if they have a use for more. True if this one goes.
    pub(super) fn go_down(&mut self, cfg: &Config, i: usize) -> bool {
        let (c, m) = (&cfg.mines, &self.mine);
        if self.stage < VILLAGE || c.people_per_miner == 0 || self.miners() >= (self.pop / c.people_per_miner).max(1) {
            return false;
        }
        let mut here = layer(cfg, m.depth).min(m.pick + 1);
        let deeper = layer(cfg, m.depth + 1) <= m.pick + 1 && m.depth < c.layers[ORES - 1];
        if !deeper && self.wants_crystals(cfg) && m.ore[here - 1] >= c.tool_ore {
            here = waking::CRYSTAL;
        } else if !deeper && m.ore[here - 1] >= c.keep {
            // Nothing they need from the rock. Big cities with iron picks dig on.
            let d = &cfg.doors;
            let bottom = m.depth >= c.layers[ORES - 1] && m.pick >= ORES && d.spacing > 0;
            if bottom && m.breach && self.goods.count(Good::Umber) < d.umber_keep {
                here = UMBER;
            } else if bottom && !m.breach && self.stage >= d.breach_stage {
                here = ON;
            } else {
                return false;
            }
        }
        let ticks = c.trip_ticks * (100 - c.pick_percent * m.pick as i64) / 100;
        let load = (m.pick * 10 + here) as i64;
        self.start(cfg, i, Job::Build, DOWN, load, ticks);
        true
    }

    fn miners(&self) -> i64 {
        let s = &self.soldiers;
        (0..s.job.len()).filter(|&i| s.job[i] == Job::Build && s.target[i] as usize == DOWN).count() as i64
    }

    /// Makes the best thing they are short of and have the means for. True if this one does.
    pub(super) fn go_smithing(&mut self, cfg: &Config, i: usize) -> bool {
        let c = &cfg.mines;
        if self.go_waking(cfg, i) {
            return true;
        }
        // One anvil.
        if self.mine.ore == [0; ORES] || self.mine.picks + self.mine.making.iter().flatten().sum::<i64>() > 0 {
            return false;
        }
        for grade in (1..=ORES.min(self.mine.pick + 1)).rev() {
            let have = self.mine.ore[grade - 1];
            let (what, cost) = if self.mine.pick < grade {
                if have < c.pick_ore {
                    continue; // save up for it, and use older ore meanwhile
                }
                self.mine.picks += 1;
                (SMITH, c.pick_ore)
            } else {
                let Some(k) = (0..TOOLS).filter(|&k| k != Tool::Pot as usize || grade > 1) // nobody can make a pot of flint
                    .map(|k| (self.pop * cfg.tools.per_100_people[k] / 100 - self.tools.at_least(grade, k), k))
                    .filter(|w| w.0 > 0 && have >= c.tool_ore).max_by_key(|w| (w.0, Reverse(w.1))).map(|w| w.1) else { continue };
                self.mine.making[grade - 1][k] += 1;
                (SMITH - 1 - k, c.tool_ore)
            };
            self.mine.ore[grade - 1] -= cost;
            self.mine.spent = cost;
            self.start(cfg, i, Job::Build, what, grade as i64, c.make_ticks);
            return true;
        }
        false
    }

    pub(super) fn mine_done(&mut self, cfg: &Config, w: Work, load: i64) {
        match w {
            Work::Wake => self.woken(cfg),
            Work::Down if load % 10 == waking::CRYSTAL as i64 => self.lump.crystals = (self.lump.crystals + 1).min(2 * cfg.waking.crystals),
            Work::Down if load % 10 == UMBER as i64 => _ = self.goods.add(Good::Umber, cfg.doors.umber_find),
            Work::Down if load % 10 == ON as i64 => {
                // Several may be down at once, and only one of them is the first through.
                self.mine.below = (self.mine.below + 1).min(cfg.doors.breach_trips);
                if !self.mine.breach && self.mine.below >= cfg.doors.breach_trips {
                    self.mine.breach = true;
                    self.news.push(News::Breach { city: self.id });
                }
            }
            Work::Down => {
                let (here, before) = ((load % 10) as usize, layer(cfg, self.mine.depth));
                self.mine.ore[here - 1] = (self.mine.ore[here - 1] + cfg.mines.find).min(2 * cfg.mines.keep);
                // Several may be down at once, but nobody gets through rock that is too hard.
                let next = layer(cfg, self.mine.depth + 1);
                if next <= self.mine.pick + 1 && self.mine.depth < cfg.mines.layers[ORES - 1] {
                    self.mine.depth += 1;
                    if next > before {
                        self.news.push(News::Struck { city: self.id, ore: ALL[next - 1] });
                    }
                }
            }
            Work::Pick => {
                self.mine.picks -= 1;
                self.mine.pick = self.mine.pick.max(load as usize);
            }
            Work::Make(t) => {
                self.mine.making[load as usize - 1][t as usize] -= 1;
                self.add_fine(t, load as usize, 1);
                self.totals.fine += 1;
            }
        }
    }

    /// Called away from it. The ore is still good.
    pub(super) fn mine_dropped(&mut self, w: Work, load: i64) {
        let back = match w {
            Work::Down => return,
            Work::Wake => return self.not_woken(load),
            Work::Pick => {
                self.mine.picks -= 1;
                self.mine.spent
            }
            Work::Make(t) => {
                self.mine.making[load as usize - 1][t as usize] -= 1;
                self.mine.spent
            }
        };
        self.mine.ore[load as usize - 1] += back;
    }

    pub(crate) fn grant_mine(&mut self, cfg: &Config, depth: i64) {
        let m = &mut self.mine;
        m.depth = (m.depth + depth.max(0)).min(cfg.mines.layers[ORES - 1]);
        let at = layer(cfg, m.depth);
        m.pick = m.pick.max(at);
        m.ore[at - 1] = m.ore[at - 1].max(cfg.mines.keep);
    }

    /// For trying things out: an iron mine that has broken through, with a little umber.
    pub(crate) fn grant_breach(&mut self, cfg: &Config) {
        self.grant_mine(cfg, cfg.mines.layers[ORES - 1]);
        if !self.mine.breach {
            self.mine.below = cfg.doors.breach_trips;
            self.mine.breach = true;
            self.news.push(News::Breach { city: self.id });
        }
        self.goods.add(Good::Umber, cfg.doors.umber_find);
    }

    pub(super) fn feed_mine(&self, add: &mut impl FnMut(i64)) {
        let m = &self.mine;
        [m.depth, m.pick as i64, m.picks, m.spent, m.below, m.breach as i64].into_iter().chain(m.ore).chain(m.making.into_iter().flatten()).for_each(add);
    }
}
