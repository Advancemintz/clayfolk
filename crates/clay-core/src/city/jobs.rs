//! What each soldier does next, and what happens when a trip ends.
use super::*;
use super::tools::Tool;

/// `target` for builders working inside the city rather than at an outpost.
const HOME: usize = u32::MAX as usize;
/// One in this many in a city sees to the walls before the houses.
const WALLERS: usize = 2;

impl City {
    pub(super) fn finish_job(&mut self, map: &Map, i: usize) {
        let cfg = &map.cfg;
        let (job, t, load) = (self.soldiers.job[i], self.soldiers.target[i] as usize, self.soldiers.load[i]);
        // Predators catch soldiers on the way home, before anything is delivered.
        let trip = match job {
            Job::Scout => Some((load, 50)),
            Job::Dig | Job::Haul => {
                let h = &self.holdings[t];
                Some((h.dist, map.deposits[h.dep as usize].danger))
            }
            _ => None,
        };
        if let Some((dist, danger)) = trip
            && self.caught(cfg, dist, danger)
        {
            self.remove_soldier(i);
            self.totals.fallen += cfg.clay.soldier_pieces;
            self.totals.eaten += 1;
            self.news.push(News::Eaten { city: self.id });
            return;
        }
        let pot = self.uses(i, Tool::Pot);
        let big = self.hauls(i);
        self.wear_tool(cfg, i);
        match job {
            Job::Scout => self.explore(map, load),
            Job::Dig if big.is_some() => self.dug_with_gear(cfg, t, load),
            Job::Dig => {
                let h = &mut self.holdings[t];
                h.dig_reserved -= load;
                if h.active {
                    h.ground -= load;
                    h.pile += load;
                }
            }
            Job::Haul => {
                let h = &mut self.holdings[t];
                h.haul_reserved -= load;
                if h.active {
                    h.pile -= load;
                    self.stock += load;
                    if h.ground == 0 && h.pile == 0 {
                        let dep = h.dep;
                        self.close_holding(t);
                        self.send(Msg::Release { dep, pieces: 0 });
                    }
                }
                self.consider_birth(cfg);
            }
            Job::Build if (walls::WOOD..=walls::CLAY).contains(&t) => self.wall_built(cfg, t, load),
            Job::Build if t == colossus::PIT => self.shaped(),
            Job::Build if let Some(g) = gear::errand(t) => self.fetched(cfg, g),
            Job::Build if let Some(w) = mine::work_at(t) => self.mine_done(cfg, w, load),
            Job::Build if let Some(tool) = tools::made_at(t) => {
                self.carried -= load;
                self.end_tool(tool, true);
            }
            Job::Build => {
                self.carried -= load;
                if t == HOME {
                    self.build_reserved -= load;
                    self.buildings += load;
                    self.damage -= load.min(self.damage);
                    self.update_stage(cfg);
                } else {
                    let h = &mut self.holdings[t];
                    h.outpost_reserved -= load;
                    // Someone may have finished it meanwhile.
                    let used = if h.active { load.min(h.outpost) } else { 0 };
                    h.outpost -= used;
                    self.outposts += used;
                    self.outposts_built += (used > 0 && h.outpost == 0) as u32;
                    self.stock += load - used;
                    let dep = h.dep;
                    self.raise_post(dep, used);
                }
            }
            Job::Renew => {
                let made = cfg.clay.renew_pieces + if pot { cfg.tools.mud_pieces } else { 0 };
                self.stock += made;
                self.totals.made += made;
                self.consider_birth(cfg);
            }
            Job::Post => return self.post_due(cfg, i),
            Job::Rest | Job::March | Job::Envoy | Job::Shut | Job::Trade | Job::Rob | Job::Run | Job::Foray | Job::Supply | Job::Aid | Job::Dead => {}
        }
        self.next_job(cfg, i);
    }

    fn caught(&mut self, cfg: &Config, dist: i64, danger: i64) -> bool {
        let p = &cfg.predators;
        let ppm = (p.trip_ppm + p.per_100_blocks_ppm * dist / 100) * (50 + danger) / 100
            * p.stage_percent[self.stage] / 100 * self.guarded(cfg) / 100;
        let hit = ppm > 0 && self.rng.below(1_000_000) < ppm;
        if hit && self.eaten_today < p.max_per_day && self.pop > p.min_population {
            self.eaten_today += 1;
            return true;
        }
        false
    }

    fn explore(&mut self, map: &Map, dist: i64) {
        let vision = map.cfg.scouting.vision * self.sight(&map.cfg) / 100;
        let o = self.rng.offset(dist);
        let steps = (dist / vision).max(1);
        for s in 1..=steps {
            let p = (self.pos.0 + o.0 * s / steps, self.pos.1 + o.1 * s / steps);
            map.deposits_near(p, vision, |dep| {
                let new = !self.known.iter().any(|k| k.dep == dep)
                    && !self.holdings.iter().any(|h| h.active && h.dep == dep);
                if new {
                    self.known.push(Known { dep, blocked_until: 0 });
                }
            });
        }
        self.consider_claim(map);
    }

    pub(super) fn start(&mut self, cfg: &Config, i: usize, job: Job, target: usize, load: i64, ticks: i64) {
        self.set_job(i, job);
        self.soldiers.target[i] = target as u32;
        self.soldiers.load[i] = load;
        let slow = if self.hungry_days > 0 { cfg.work.hungry_slow_percent } else { 100 };
        let wet = if self.raining { cfg.work.rain_slow_percent } else { 100 };
        self.wake(i, self.now + (ticks * slow / 100 * wet / 100).max(1) as u64);
    }

    fn build_home(&mut self, cfg: &Config, i: usize, most: i64) {
        let load = cfg.work.build_pieces.min(most);
        self.build_reserved += load;
        self.stock -= load;
        self.carried += load;
        let ticks = self.build_ticks(cfg, i);
        self.start(cfg, i, Job::Build, HOME, load, ticks)
    }

    /// For one load, with a trowel if there is one.
    fn build_ticks(&mut self, cfg: &Config, i: usize) -> i64 {
        let pace = self.borrow_tool(i, Tool::Trowel).map_or(100, |g| cfg.tools.build_percent * cfg.mines.pace(g) / 100);
        cfg.work.build_ticks * pace / 100
    }

    pub(super) fn next_job(&mut self, cfg: &Config, i: usize) {
        let day = cfg.world.day_ticks;
        if self.now % day >= cfg.world.work_ticks {
            // Sleep, then set out at slightly different times in the morning.
            let dawn = (self.now / day + 1) * day + 1 + self.rng.below(cfg.work.idle_ticks) as u64;
            self.set_job(i, Job::Rest);
            return self.wake(i, dawn);
        }
        let w = &cfg.work;
        let walk = |dist: i64| 2 * dist * w.ticks_per_block;

        // Not if they are hungry, as nobody can live on that.
        let quiet = self.quiet_day > 0 && self.now / day == self.quiet_day && self.hungry_days == 0;
        if !quiet && self.jobs[Job::Scout as usize] < self.scouts_wanted(cfg) {
            let s = &cfg.scouting;
            let dist = s.min_distance + self.rng.below(s.max_distance * self.sight(cfg) / 100 - s.min_distance);
            return self.start(cfg, i, Job::Scout, 0, dist, walk(dist) * self.scout_time(cfg) / 100);
        }

        let nearest = |c: &City, ok: &dyn Fn(&Holding) -> bool| {
            (0..c.holdings.len()).filter(|&h| c.holdings[h].active && c.holdings[h].shut.is_none() && ok(&c.holdings[h]))
                .min_by_key(|&h| c.holdings[h].dist)
        };
        let room = self.stock < self.storage(cfg);

        let spare = self.stock - self.reserve(cfg);
        // Broken homes cannot wait until all the clay is in.
        let broken = (self.damage - self.build_reserved).min(spare);
        if broken > 0 {
            return self.build_home(cfg, i, broken);
        }
        if self.muster(cfg, i, room) {
            return;
        }
        if quiet {
            self.set_job(i, Job::Rest);
            return self.wake(i, self.now + w.idle_ticks as u64);
        }
        if self.go_to_pit(cfg, i) {
            return;
        }
        // New people come before new tools.
        if spare >= cfg.clay.soldier_pieces + tools::COST && let Some(what) = self.tool_wanted(cfg) {
            self.begin_tool(what);
            self.stock -= tools::COST;
            self.carried += tools::COST;
            return self.start(cfg, i, Job::Build, what, tools::COST, cfg.tools.make_ticks);
        }

        if self.go_smithing(cfg, i) || self.go_down(cfg, i) {
            return;
        }

        // Clear full loads next, or the last scraps of a finished deposit.
        if room && let Some(t) = nearest(self, &|h| {
            let free = h.pile - h.haul_reserved - self.for_train(cfg, h);
            free >= w.haul_pieces || (free > 0 && h.ground == 0)
        }) {
            let free = self.holdings[t].pile - self.holdings[t].haul_reserved;
            let pot = if free > w.haul_pieces { self.borrow_tool(i, Tool::Pot) } else { None };
            let h = &mut self.holdings[t];
            let load = (w.haul_pieces * pot.map_or(100, |g| cfg.tools.haul_percent * cfg.mines.more(g) / 100) / 100).min(free);
            h.haul_reserved += load;
            let ticks = walk(h.dist);
            return self.start(cfg, i, Job::Haul, t, load, ticks);
        }

        if spare > 0 {
            if let Some(t) = nearest(self, &|h| h.outpost > h.outpost_reserved) {
                let time = self.build_ticks(cfg, i);
                let h = &mut self.holdings[t];
                let load = w.build_pieces.min(h.outpost - h.outpost_reserved).min(spare);
                h.outpost_reserved += load;
                let ticks = walk(h.dist) + time;
                self.stock -= load;
                self.carried += load;
                return self.start(cfg, i, Job::Build, t, load, ticks);
            }
            // In a city there is always another district to build, so some keep
            // to the walls.
            if self.stage == CITY && self.damage == 0 && i.is_multiple_of(WALLERS)
                && let Some((what, load)) = self.wall_work(cfg)
            {
                let ticks = self.build_ticks(cfg, i);
                return self.start(cfg, i, Job::Build, what, load, ticks);
            }
            let need = self.building_wanted(cfg) - self.build_reserved;
            if need > 0 {
                return self.build_home(cfg, i, need.min(spare));
            }
        }

        if let Some((what, load)) = self.wall_work(cfg) {
            let ticks = self.build_ticks(cfg, i);
            return self.start(cfg, i, Job::Build, what, load, ticks);
        }

        if room && let Some(t) = nearest(self, &|h| h.outpost == 0 && h.ground > h.dig_reserved) {
            let pace = self.borrow_tool(i, Tool::Shovel).map_or(100, |g| cfg.tools.dig_percent * cfg.mines.pace(g) / 100);
            let h = &mut self.holdings[t];
            let load = w.dig_pieces.min(h.ground - h.dig_reserved);
            h.dig_reserved += load;
            let ticks = walk(h.dist) + load * w.dig_ticks_per_piece * pace / self.digging(cfg);
            return self.start(cfg, i, Job::Dig, t, load, ticks);
        }

        let makers = self.makers(cfg);
        if room && self.stage >= TOWN && self.jobs[Job::Renew as usize] < makers {
            self.borrow_tool(i, Tool::Pot); // for the water
            return self.start(cfg, i, Job::Renew, 0, 0, cfg.clay.renew_ticks);
        }
        self.set_job(i, Job::Rest);
        self.wake(i, self.now + w.idle_ticks as u64);
    }

    /// Percent of what other cities' scouts can do.
    fn sight(&self, cfg: &Config) -> i64 {
        if self.blessed(cfg, wonder::Marvel::Lighthouse) { cfg.wonders.sight_percent } else { 100 }
    }

    fn scouts_wanted(&self, cfg: &Config) -> i64 {
        if self.active_holdings() == 0 {
            (self.pop / 2).max(1) // a desperate search
        } else if self.wants_clay(cfg) {
            (1 + self.pop / 20) * (1 + (self.plan == Plan::Gather) as i64)
        } else {
            0
        }
    }
}
