//! People shut in behind a rival's wall. The game knows where walls and gates
//! really stand, so it says who has no way home. They wait a while, in case
//! somebody lets them out, and then join the people whose wall it is or die.
use super::*;

/// A deposit that a rival's wall has cut off, while some of the workers who
/// are out there wait at the gate.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub(super) struct Shut {
    by: u32,
    pub(super) until: u64,
    /// It is the camp that is walled in, and not the clay.
    home: bool,
}

/// What a camp on the move will find at the end of the road.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub(super) enum Block {
    /// Walled in by this city.
    In(u32),
    /// The place they are going to is behind a wall. They get as far as this.
    Out(Pos),
}

/// Who gives up, or dies.
#[derive(Clone, Copy, Debug)]
pub enum Caught {
    /// Everyone, with all they have.
    Camp,
    /// Those who were working at this holding.
    Workers(usize),
}

impl City {
    /// A wall now stands between the camp and a deposit, and there is no way
    /// round. `out` are those on the wrong side of it.
    pub(crate) fn cut_off(&mut self, cfg: &Config, dep: u32, by: u32, home: bool, out: &[(u32, u32)]) {
        let Some(t) = self.holdings.iter().position(|h| h.active && h.shut.is_none() && h.dep == dep) else { return };
        // Nobody brings anything back from there now. Those on this side of the wall turn round.
        for i in 0..self.soldiers.job.len() {
            let trip = matches!(self.soldiers.job[i], Job::Dig | Job::Haul | Job::Build);
            if trip && self.soldiers.target[i] as usize == t {
                self.empty_handed(t, i);
            }
        }
        let mut waiting = 0;
        for i in self.crew_cut_off(cfg, dep) {
            self.shut_in(cfg, i, t, 500);
            waiting += 1;
        }
        for &(i, generation) in out {
            let there = self.has(i, generation) && matches!(self.soldiers.job[i as usize], Job::Dig | Job::Haul | Job::Build)
                && self.soldiers.target[i as usize] as usize == t;
            if there {
                let i = i as usize;
                let (since, until) = (self.soldiers.since[i], self.soldiers.until[i]);
                let along = (self.now.saturating_sub(since) * 1000 / (until - since).max(1)).min(1000) as i64;
                self.shut_in(cfg, i, t, along);
                waiting += 1;
            }
        }
        let until = self.now + cfg.boxed.patience_ticks;
        self.holdings[t].shut = Some(Shut { by, until, home });
        if waiting > 0 {
            self.news.push(News::ShutIn { city: self.id, by, people: waiting });
        }
        if waiting > 0 || self.walled_in(t) {
            self.at(until, Kind::Fate { holding: t as u32 });
        } else {
            self.lose_holding(cfg, t);
        }
    }

    /// They finish no job until it is decided what becomes of them. `along` is how far along the trip
    /// they were, in thousandths, for the game to draw them.
    fn shut_in(&mut self, cfg: &Config, i: usize, t: usize, along: i64) {
        self.soldiers.generation[i] = self.soldiers.generation[i].wrapping_add(1);
        self.set_job(i, Job::Shut);
        self.soldiers.target[i] = t as u32;
        self.soldiers.load[i] = along;
        self.soldiers.since[i] = self.now;
        self.soldiers.until[i] = self.now + cfg.boxed.patience_ticks;
    }

    /// They will carry nothing home from this trip.
    fn empty_handed(&mut self, t: usize, i: usize) {
        let load = std::mem::take(&mut self.soldiers.load[i]);
        let h = &mut self.holdings[t];
        match self.soldiers.job[i] {
            Job::Dig => h.dig_reserved -= load,
            Job::Haul => h.haul_reserved -= load,
            _ => {
                h.outpost_reserved -= load;
                self.carried -= load;
                self.stock += load;
            }
        }
    }

    /// Whether this was the last clay a small camp could get to from inside a
    /// rival's walls. Bigger places can live on what they make.
    fn walled_in(&self, t: usize) -> bool {
        self.holdings[t].shut.is_some_and(|s| s.home) && self.stage <= VILLAGE && !self.marching
            && self.away == 0 && self.active_holdings() == 0
    }

    /// Gives up a deposit they cannot get to, and leaves it alone for a while.
    fn lose_holding(&mut self, cfg: &Config, t: usize) {
        self.holdings[t].shut = None;
        if !self.holdings[t].active {
            return; // lost already, some other way
        }
        let dep = self.holdings[t].dep;
        let pieces = self.close_holding(t);
        self.send(Msg::Release { dep, pieces });
        let blocked_until = self.now + cfg.boxed.retry_days * cfg.world.day_ticks;
        self.known.retain(|k| k.dep != dep);
        self.known.push(Known { dep, blocked_until });
    }

    /// There is a way again. Whoever was waiting walks home.
    pub(crate) fn let_out(&mut self, cfg: &Config, dep: Option<u32>, away: Option<i64>) {
        let Some(dep) = dep else {
            self.block = None;
            return;
        };
        let Some(t) = self.holdings.iter().position(|h| h.active && h.shut.is_some() && h.dep == dep) else { return };
        self.holdings[t].shut = None;
        self.walk_home(cfg, t, away.unwrap_or(i64::MAX));
    }

    fn waiting_at(&self, t: usize) -> Vec<usize> {
        (0..self.soldiers.job.len()).filter(|&i| self.soldiers.job[i] == Job::Shut && self.soldiers.target[i] as usize == t).collect()
    }

    /// A camp on the move will not get to where it is going.
    pub(crate) fn blocked(&mut self, by: u32, stop: Option<Pos>) {
        if self.marching {
            self.block = Some(stop.map_or(Block::In(by), Block::Out));
        }
    }

    /// At the end of the road. True if they are walled in, and it is up to others now.
    pub(super) fn road_blocked(&mut self, cfg: &Config) -> bool {
        match self.block.take() {
            None => false,
            Some(Block::Out(at)) => {
                self.bound_for = None;
                // They settle where they stand, and look for other clay from there.
                self.pos = at;
                for t in 0..self.holdings.len() {
                    if self.holdings[t].active {
                        self.lose_holding(cfg, t);
                    }
                }
                false
            }
            Some(Block::In(by)) => {
                self.give_in(by, Caught::Camp);
                true
            }
        }
    }

    fn give_in(&mut self, by: u32, who: Caught) {
        let roll = self.rng.below(100);
        self.send(Msg::Yield { by, who, roll });
    }

    /// Nobody let them out in time.
    pub(super) fn fate(&mut self, t: usize) {
        let Some(s) = self.holdings[t].shut.filter(|s| s.until == self.now && self.holdings[t].active) else { return };
        let who = if self.walled_in(t) { Caught::Camp } else { Caught::Workers(t) };
        self.give_in(s.by, who);
    }

    /// The deposit is gone for them, so nothing is left to wait for: it is decided now.
    pub(super) fn hurry_fate(&mut self, t: usize) {
        if let Some(s) = self.holdings[t].shut.take() && !self.waiting_at(t).is_empty() {
            self.give_in(s.by, Caught::Workers(t));
        }
    }

    /// The city whose wall it was is gone too, so the gates are open.
    pub(crate) fn wall_gone(&mut self, cfg: &Config, who: Caught) {
        for t in 0..self.holdings.len() {
            if matches!(who, Caught::Camp) || matches!(who, Caught::Workers(w) if w == t) {
                self.holdings[t].shut = None;
                self.walk_home(cfg, t, i64::MAX);
            }
        }
    }

    /// Those waiting at this holding set out for home, this many blocks away, with nothing to carry.
    fn walk_home(&mut self, cfg: &Config, t: usize, away: i64) {
        let dist = self.holdings[t].dist.max(1);
        let walk = |blocks: i64| (blocks * cfg.work.ticks_per_block).max(1) as u64;
        for i in self.waiting_at(t) {
            self.set_job(i, Job::Haul);
            self.soldiers.load[i] = 0;
            self.wake(i, self.now + walk(away.clamp(1, dist)));
            // On the second half of a trip that is this far along.
            self.soldiers.since[i] = self.soldiers.until[i].saturating_sub(2 * walk(dist));
        }
    }

    pub(crate) fn boxed_in(&self, who: Caught) -> i64 {
        match who {
            Caught::Camp => self.pop,
            Caught::Workers(t) => self.waiting_at(t).len() as i64,
        }
    }

    /// Whether these people could take in that many who gave up.
    pub(crate) fn can_hold(&self, cfg: &Config, members: i64) -> bool {
        self.collapsed_at.is_none() && !self.marching && self.pop > 0 && self.hungry_days == 0
            && self.population() + self.births + members <= self.homes_for(cfg)
    }

    /// How likely they are to join a rival rather than die, in percent.
    pub(crate) fn would_join(&self, cfg: &Config, them: &City) -> i64 {
        let b = &cfg.boxed;
        if self.truce_with(them.id, self.now) {
            return 100;
        }
        let mut p = 100 - cfg.factions[self.faction].stubborn * b.stubborn_percent;
        if self.hungry_days > 0 {
            p += b.hungry_percent;
        }
        if them.population() >= 2 * self.population() {
            p += b.outnumbered_percent;
        }
        if self.fought(cfg, them.id) {
            p -= b.grudge_percent;
        }
        p.clamp(0, 100)
    }

    /// They leave this city. If they are `joining`, they are on their way to
    /// their new home, and otherwise dead.
    pub(crate) fn part(&mut self, cfg: &Config, by: u32, who: Caught, joining: bool) -> Option<status::Refugees> {
        let body = cfg.clay.soldier_pieces;
        let members = self.boxed_in(who);
        match who {
            Caught::Camp => {
                // Those not finished yet are only clay again.
                self.stock += std::mem::take(&mut self.births) * body;
                self.queue.retain(|e| !matches!(e.0.kind, Kind::Born));
                self.call_off();
                while self.pop > 0 {
                    self.remove_random();
                }
            }
            Caught::Workers(t) => {
                for i in self.waiting_at(t) {
                    self.remove_soldier(i);
                }
                self.lose_holding(cfg, t);
            }
        }
        let camp = matches!(who, Caught::Camp);
        let guests = joining.then(|| status::Refugees::giving_up(self.id, members, camp));
        let guests = match guests {
            Some(mut g) => {
                if camp {
                    g.stock = std::mem::take(&mut self.stock);
                    g.golems = std::mem::take(&mut self.golems);
                }
                self.totals.gave_up += members as u32;
                Some(g)
            }
            None => {
                self.totals.fallen += members * body;
                self.totals.shut_in += members as u32;
                if members > 0 {
                    self.news.push(News::Perished { city: self.id, by, people: members, camp });
                }
                None
            }
        };
        if camp {
            self.end();
        } else {
            self.update_stage(cfg);
        }
        guests
    }
}
