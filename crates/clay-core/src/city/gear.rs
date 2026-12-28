//! Tools made for giants. One that a player gives them is far too big for
//! anybody, so four carry it together: a shovel to the clay, an axe to the
//! trees and a pickaxe to the rocks. A city has one of each kind at most.
use super::*;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Gear {
    Shovel,
    Axe,
    Pickaxe,
}
pub const GEAR: usize = 3;
const ALL: [Gear; GEAR] = [Gear::Shovel, Gear::Axe, Gear::Pickaxe];
/// How many it takes to lift one.
pub const CREW: usize = 4;
/// `target` for those with an axe, and the next one down with a pickaxe. After the tiny tools'.
const FELL: usize = tools::MAKE - tools::TOOLS;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
pub struct Lent {
    /// Blocks it can still dig before it breaks.
    pub left: i64,
    /// How many have hold of it.
    pub crew: i64,
}

/// By kind.
#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Store(pub [Option<Lent>; GEAR]);

/// What a builder has gone out for, if not to build.
pub(super) fn errand(target: usize) -> Option<Gear> {
    (target == FELL || target == FELL - 1).then(|| ALL[1 + FELL - target])
}

impl City {
    pub fn gear(&self) -> &Store {
        &self.gear
    }

    /// What this one helps to carry. See `held`: each of a crew has a number of their own.
    pub(super) fn hauls(&self, i: usize) -> Option<Gear> {
        let n = (self.held(i) as usize).checked_sub(tools::TOOLS + 1)?;
        ALL.get(n / CREW).copied()
    }

    pub(crate) fn lend(&mut self, g: Gear, left: i64) {
        if left > 0 {
            self.gear.0[g as usize] = Some(Lent { left, crew: 0 });
        }
    }

    /// Asked for by the player who gave it. Not while it is in use.
    pub(crate) fn hand_back(&mut self, g: Gear, player: String) {
        let slot = &mut self.gear.0[g as usize];
        if let Some(Lent { left, crew: 0 }) = *slot {
            *slot = None;
            self.news.push(News::GearBack { city: self.id, gear: g, left, player });
        }
    }

    /// Gets a crew together for one that nobody is using. Mostly in the morning,
    /// when the rest are still about. True if this one is going too.
    pub(super) fn muster(&mut self, cfg: &Config, i: usize, room: bool) -> bool {
        if self.gear.0.iter().all(|g| g.is_none_or(|g| g.crew > 0)) || self.jobs[Job::Rest as usize] < CREW as i64 - 1 {
            return false;
        }
        let c = &cfg.gear;
        for g in ALL {
            if self.gear.0[g as usize].is_none_or(|l| l.crew > 0) {
                continue;
            }
            let share = c.dig_blocks * crate::BLOCK / CREW as i64;
            let ready = |h: &Holding| h.active && h.shut.is_none() && h.outpost == 0 && h.ground - h.dig_reserved >= share * CREW as i64;
            let short = |have: i64| self.wall.need(&cfg.walls) > have;
            let (job, target, load, ticks) = match g {
                Gear::Shovel => {
                    let Some(t) = (0..self.holdings.len()).filter(|&h| room && ready(&self.holdings[h])).min_by_key(|&h| self.holdings[h].dist) else { continue };
                    let ticks = 2 * self.holdings[t].dist * cfg.work.ticks_per_block + share * cfg.work.dig_ticks_per_piece * c.dig_percent / 100;
                    (Job::Dig, t, share, ticks)
                }
                Gear::Axe if short(self.wall.wood) => (Job::Build, FELL, c.distance, 2 * c.distance * cfg.work.ticks_per_block + c.work_ticks),
                Gear::Pickaxe if short(self.wall.stone) => (Job::Build, FELL - 1, c.distance, 2 * c.distance * cfg.work.ticks_per_block + c.work_ticks),
                _ => continue,
            };
            let mut crew = vec![i];
            crew.extend((0..self.soldiers.job.len()).filter(|&o| o != i && self.soldiers.job[o] == Job::Rest).take(CREW - 1));
            if crew.len() < CREW {
                return false;
            }
            for (place, &who) in crew.iter().enumerate() {
                if who != i {
                    self.cancel_job(who);
                }
                self.grip(who, (tools::TOOLS + 1 + g as usize * CREW + place) as u8);
                if job == Job::Dig {
                    self.holdings[target].dig_reserved += load;
                }
                self.start(cfg, who, job, target, load, ticks);
            }
            self.gear.0[g as usize].as_mut().expect("looked at above").crew = CREW as i64;
            return true;
        }
        false
    }

    /// Lets go of it. True if that was the last of them, and it is still there.
    fn leave_gear(&mut self, g: Gear) -> bool {
        let Some(l) = &mut self.gear.0[g as usize] else { return false };
        l.crew -= 1;
        l.crew == 0
    }

    pub(super) fn put_gear_down(&mut self, g: Gear) {
        self.leave_gear(g);
    }

    /// Home again. It wears as it would in the hands of a player.
    pub(super) fn wear_gear(&mut self, cfg: &Config, g: Gear) {
        if self.leave_gear(g) {
            let slot = &mut self.gear.0[g as usize];
            let l = slot.as_mut().expect("just left");
            l.left -= if g == Gear::Shovel { cfg.gear.dig_blocks } else { cfg.gear.find_blocks };
            if l.left <= 0 {
                *slot = None;
                self.news.push(News::GearWorn { city: self.id, gear: g });
            }
        }
    }

    /// A player has the one who held it. If nobody else does, it falls.
    pub(super) fn drop_gear(&mut self, g: Gear) {
        if self.leave_gear(g) {
            let left = self.gear.0[g as usize].take().expect("just left").left;
            self.news.push(News::GearDropped { city: self.id, gear: g, left });
        }
    }

    /// One of the four is back from the clay. Some of it came home on the blade.
    pub(super) fn dug_with_gear(&mut self, cfg: &Config, t: usize, load: i64) {
        let h = &mut self.holdings[t];
        h.dig_reserved -= load;
        if !h.active {
            return;
        }
        let home = (cfg.gear.carry_blocks * crate::BLOCK / CREW as i64).min(load);
        h.ground -= load;
        h.pile += load - home;
        self.stock += home;
        if h.ground == 0 && h.pile == 0 {
            let dep = h.dep;
            self.close_holding(t);
            self.send(Msg::Release { dep, pieces: 0 });
        }
        self.consider_birth(cfg);
    }

    /// One of the four is back with wood or stone.
    pub(super) fn fetched(&mut self, cfg: &Config, g: Gear) {
        let n = cfg.gear.find_blocks * crate::BLOCK / CREW as i64;
        if g == Gear::Axe { self.donate(0, n) } else { self.donate(n, 0) }
    }
}
