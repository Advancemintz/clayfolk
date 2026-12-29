//! How a city is doing, and what it decides to do about it.
//!
//! Each measure is a score from 0 to 100. The city looks at them once a day
//! and picks one plan, which the rest of its choices then follow. A city that
//! is failing and knows of no clay to go to travels to a friend and joins it.
use super::*;

#[derive(Clone, Copy, Default, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Plan {
    /// Doing well enough to spare clay for giants and wars of choice.
    Grow,
    /// Nothing wrong, but nothing to spare.
    #[default]
    Hold,
    /// Short of clay: search harder and spend nothing on giants or wars.
    Gather,
    /// Beaten not long ago: stay home and put up walls.
    Recover,
    /// Failing: find a friend to move in with.
    Join,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
pub struct Status {
    /// Overall, from the measures below.
    pub health: i64,
    /// Soldiers, against what its stage needs.
    pub people: i64,
    /// Clay in store, against a few days of upkeep.
    pub food: i64,
    /// Clay it can count on in the long run.
    pub supply: i64,
    /// Clay in buildings, against what the next stage needs.
    pub homes: i64,
    /// Time since raiders last broke in.
    pub safety: i64,
    pub plan: Plan,
}

/// Everyone from another city, arriving with all they could carry.
#[derive(Serialize, Deserialize)]
pub struct Refugees {
    from: u32,
    pub(super) members: i64,
    pub(super) stock: i64,
    pub(super) golems: Vec<Golem>,
    /// They were boxed in by a wall, and joined those who built it. `Some(true)` for a whole camp.
    #[serde(default)]
    gave_up: Option<bool>,
}

impl Refugees {
    pub(super) fn giving_up(from: u32, members: i64, camp: bool) -> Self {
        Refugees { from, members, stock: 0, golems: Vec::new(), gave_up: Some(camp) }
    }
}

fn score(have: i64, want: i64) -> i64 {
    if want <= 0 { 100 } else { (have.max(0) * 100 / want).min(100) }
}

impl City {
    pub fn status(&self, cfg: &Config) -> Status {
        let s = &cfg.status;
        let people = score(self.population(), cfg.stages.soldiers[self.stage]);
        let food = if self.hungry_days > 0 { 0 } else { score(self.stock, self.upkeep(cfg, self.pop, s.food_days)) };
        let days = cfg.clay.lookahead_days[self.stage];
        let supply = score(self.prospects(cfg, days), self.upkeep(cfg, self.pop, days));
        let homes = score(self.buildings, cfg.buildings_needed((self.stage + 1).min(CITY)));
        let safety = self.beaten_at.map_or(100, |t| score((self.now - t) as i64, s.raid_days * cfg.world.day_ticks as i64));
        let [a, b, c, d, e] = s.weights;
        let mean = (people * a + food * b + supply * c + homes * d + safety * e) / (a + b + c + d + e).max(1);
        // Nice houses do not help anyone with no clay at all.
        Status { health: (mean + food.max(supply)) / 2, people, food, supply, homes, safety, plan: self.plan }
    }

    /// Where it is going to live with friends, if it is on its way.
    pub fn bound_for(&self) -> Option<u32> {
        self.bound_for
    }

    /// Once a day.
    pub(super) fn decide(&mut self, cfg: &Config) {
        let (s, now) = (&cfg.status, self.status(cfg));
        self.failing_days = if now.health < s.poor { self.failing_days + 1 } else { 0 };
        // A city that has just been raided does not wait to see if it gets worse.
        let patience = if now.safety < 50 { 1 } else { s.patience_days };
        self.plan = if self.failing_days >= patience {
            Plan::Join
        } else if now.safety < 50 {
            Plan::Recover
        } else if now.food < s.low || now.supply < s.low {
            Plan::Gather
        } else if now.health >= s.good {
            Plan::Grow
        } else {
            Plan::Hold
        };
    }

    /// Free to pack up: everyone is home and nothing is under way.
    pub(super) fn free_to_go(&self) -> bool {
        self.pop > 0 && self.away == 0 && self.births == 0 && !self.claiming && !self.marching
            && self.jobs[Job::Shut as usize] == 0
    }

    /// Looks for a friend to join. True if it asked, and an answer will come.
    pub(super) fn seek_refuge(&mut self, cfg: &Config) -> bool {
        let ask = self.free_to_go();
        if ask {
            self.seeking = true;
            self.send(Msg::Refuge { reach: cfg.status.reach });
        }
        ask
    }

    /// Whether this city would take in that many from a friend.
    pub(crate) fn has_room(&self, cfg: &Config, members: i64) -> bool {
        self.collapsed_at.is_none() && !self.marching && self.pop > 0 && self.hungry_days == 0 && self.plan != Plan::Join
            && self.population() + self.births + members <= self.homes_for(cfg)
            && self.status(cfg).health >= cfg.status.host_health
    }

    pub(super) fn refuge(&mut self, map: &Map, to: u32, pos: Pos) {
        if std::mem::take(&mut self.seeking) && self.free_to_go() {
            // Stop short of their houses, in case there is no room after all.
            self.depart(map, pos, map.cfg.status.camp_gap);
            self.bound_for = Some(to);
            self.news.push(News::Leaving { city: self.id, to });
        }
    }

    /// The end of the road. This city is over, and its people move in.
    pub(crate) fn merge(&mut self) -> Option<Refugees> {
        if !self.free_to_go() {
            return None;
        }
        self.recall();
        self.stand_down();
        let members = self.pop;
        while self.pop > 0 {
            self.remove_random();
        }
        let guests = Refugees { from: self.id, members, stock: std::mem::take(&mut self.stock), golems: std::mem::take(&mut self.golems), gave_up: None };
        self.totals.merged += 1;
        self.end();
        Some(guests)
    }

    pub(super) fn take_in(&mut self, cfg: &Config, r: Refugees) {
        if self.collapsed_at.is_some() {
            self.totals.ruins += r.golems.iter().map(|g| g.clay).sum::<i64>();
            return self.turn_out(r.members, r.stock);
        }
        // Others may have moved in first. Whoever does not fit walks on.
        let room = (self.homes_for(cfg) - self.population() - self.births).clamp(0, r.members);
        for _ in 0..room {
            self.add_soldier();
        }
        self.stock += r.stock;
        for g in r.golems {
            self.golems.push(Golem { id: self.next_golem, ..g });
            self.next_golem += 1;
        }
        self.totals.sheltered += room as u32;
        self.turn_out(r.members - room, 0);
        self.news.push(match r.gave_up {
            Some(camp) => News::GaveUp { city: self.id, from: r.from, people: room, camp },
            None => News::Joined { city: self.id, from: r.from, people: room },
        });
        self.update_stage(cfg);
    }
}
