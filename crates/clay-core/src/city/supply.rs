//! Supply caravans: they take food, tools and guards to the outposts and bring
//! home what has been dug there. Friends in need get clay, or a few people.
//!
//! A few soldiers walking together carry much more than one alone, but robbers
//! may lie in wait for them, see [`trade`].
use super::outpost::Outpost;
use super::*;

/// On the way to an outpost of their own, or to a friend.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Train {
    pub trip: Walk,
    /// The outpost, or nothing if it is for a friend.
    pub post: Option<u32>,
    /// How many of them are to stay there.
    stay: usize,
    /// They have been there, and it was as they thought.
    pub done: bool,
}

#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Supplies {
    pub trains: Vec<Train>,
    aid_after: u64,
    /// Outposts get guards until then.
    pub(super) alarm_until: u64,
}

/// What a friend is short of.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Need {
    Clay,
    People,
}

/// In the ledger, clay in these letters is on its way.
pub(super) fn in_transit(kind: &Kind) -> i64 {
    if let Kind::Aided { load, .. } = kind { load.clay() } else { 0 }
}

/// The nearest friend who could use some help from this city.
pub(crate) fn neediest(cities: &[City], cfg: &Config, from: u32) -> Option<(u32, Pos, Need)> {
    let a = &cities[from as usize];
    cities.iter().filter(|b| b.id != a.id && b.collapsed_at.is_none() && !b.marching && b.pop > 0 && a.friends_with(b))
        .map(|b| (distance(a.pos, b.pos), b)).filter(|b| b.0 <= cfg.supply.aid_reach)
        .filter_map(|(far, b)| Some((far, b.id, b.pos, b.need(cfg)?)))
        // One caravan is enough.
        .filter(|n| !cities.iter().any(|c| c.supplies.trains.iter().any(|t| t.post.is_none() && t.trip.to == n.1 && !t.done)))
        .min_by_key(|n| (n.0, n.1)).map(|n| (n.1, n.2, n.3))
}

impl City {
    pub fn supplies(&self) -> &Supplies {
        &self.supplies
    }

    fn need(&self, cfg: &Config) -> Option<Need> {
        if self.hungry_days > 0 || self.stock < self.reserve(cfg) {
            Some(Need::Clay)
        } else if self.demand.is_some() && self.population() < self.homes_for(cfg) {
            Some(Need::People)
        } else {
            None
        }
    }

    /// Once a day, in the morning.
    pub(super) fn supply_day(&mut self, cfg: &Config) {
        let s = &cfg.supply;
        self.send_train(cfg, false);
        if self.stage >= VILLAGE && self.away == 0 && self.hungry_days == 0 && self.supplies.aid_after <= self.now && self.campaign.is_none() && self.demand.is_none()
            && matches!(self.plan, Plan::Grow | Plan::Hold) && self.at_hand() >= cfg.trade.min_people
            && self.stock - self.reserve(cfg) >= s.party_most * s.carry_pieces
        {
            self.send(Msg::Aid);
        }
    }

    /// Sends some to the outpost that has the most waiting. One caravan at a
    /// time leaves, and no more are out than the city has room for.
    /// `at_any_rate` is for trying things out.
    pub(crate) fn send_train(&mut self, cfg: &Config, at_any_rate: bool) {
        let s = &cfg.supply;
        let out = self.supplies.trains.iter().filter(|t| t.post.is_some()).count();
        if self.marching || self.collapsed_at.is_some() || self.supplies.trains.iter().any(|t| t.trip.left == self.now)
            || !at_any_rate && (out >= s.most[self.stage] || self.at_hand() < s.min_people)
        {
            return;
        }
        let fed = self.stock - self.reserve(cfg) >= s.food_pieces;
        let best = self.posts.list.iter()
            .filter(|p| p.open() && self.reachable(p) && !self.supplies.trains.iter().any(|t| t.post == Some(p.id)))
            .map(|p| (self.waiting(p), p)).filter(|(n, p)| at_any_rate || p.next_train <= self.now && (*n >= s.least_pieces || p.larder == 0 && fed))
            .max_by_key(|(n, p)| (*n, Reverse(p.id))).map(|(n, p)| (n, p.clone()));
        let Some((waiting, p)) = best else { return };
        let guards = if self.supplies.alarm_until > self.now { s.guards.saturating_sub(self.guards_at(cfg, p.id)) } else { 0 };
        let hands = ((waiting + s.carry(p.ware) - 1) / s.carry(p.ware)).clamp(2, s.party_most);
        let n = (hands + guards as i64).min(self.at_hand() / 4).max(1) as usize;
        let load = self.pack(cfg, &p);
        let next = self.now + s.every_days * cfg.world.day_ticks;
        self.outpost(p.id).unwrap().next_train = next;
        let walk = p.walk(cfg);
        let mut trip = self.walk_out(Job::Supply, n, self.id, p.pos, walk, s.stay_ticks);
        trip.load = load;
        let stay = guards.min(trip.party.len().saturating_sub(2));
        self.launch(Train { trip, post: Some(p.id), stay, done: false });
    }

    /// Food if there is little left, or else tools.
    fn pack(&mut self, cfg: &Config, p: &Outpost) -> Load {
        let s = &cfg.supply;
        let mut load = Load::NONE;
        if p.larder * 2 < s.food_pieces && self.stock - self.reserve(cfg) >= s.food_pieces {
            load.n = s.food_pieces;
        } else if p.tools * 2 < s.tool_days
            && let Some(good) = [Ware::Wood, Ware::Stone].into_iter().find(|g| self.ware(*g) >= s.tool_pieces)
        {
            load = Load { good, n: s.tool_pieces };
        }
        self.hand_out(load);
        load
    }

    fn launch(&mut self, t: Train) {
        self.at(t.trip.left + t.trip.walk, Kind::Train { left: t.trip.left });
        self.at(t.trip.home_at(), Kind::Train { left: t.trip.left });
        self.see_home(&t.trip);
        self.totals.supplies += 1;
        self.supplies.trains.push(t);
    }

    fn take_train(&mut self, left: u64) -> Option<Train> {
        let i = self.supplies.trains.iter().position(|t| t.trip.left == left)?;
        Some(self.supplies.trains.remove(i))
    }

    /// They have got there, or home.
    pub(super) fn train_due(&mut self, cfg: &Config, left: u64) {
        let Some(mut t) = self.take_train(left) else { return };
        t.trip.party = self.still(&t.trip, Job::Supply);
        if t.trip.party.is_empty() {
            return self.spill(t.trip.load);
        }
        if self.now >= t.trip.home_at() {
            // Whatever nobody was there to take goes back where it came from.
            if t.done { self.store_away(cfg, t.trip.load) } else { self.keep(t.trip.load) }
            self.consider_birth(cfg);
            if t.post.is_some() {
                self.send_train(cfg, false);
            }
            return;
        }
        match t.post {
            Some(id) => self.swap_loads(cfg, &mut t, id),
            None => self.hand_over_aid(cfg, &mut t),
        }
        if !t.trip.party.is_empty() {
            self.supplies.trains.push(t);
        }
    }

    /// Stone and wood are for the wall first.
    fn store_away(&mut self, cfg: &Config, l: Load) {
        if matches!(l.good, Ware::Stone | Ware::Wood) { self.bring_home(cfg, l) } else { self.keep(l) }
    }

    /// At the outpost: what they brought is left there, and what waits is loaded.
    fn swap_loads(&mut self, cfg: &Config, t: &mut Train, id: u32) {
        let s = &cfg.supply;
        // It may be gone, or behind a wall. Then they take everything home again.
        let Some(p) = self.outpost(id).filter(|p| p.open()).cloned() else { return };
        if !self.reachable(&p) {
            return;
        }
        t.done = true;
        let load = std::mem::replace(&mut t.trip.load, Load::NONE);
        let there = self.outpost(id).unwrap();
        match load.good {
            Ware::Clay => there.larder += load.n,
            _ if load.n > 0 => there.tools = s.tool_days,
            _ => {}
        }
        for _ in 0..t.stay.min(t.trip.party.len().saturating_sub(1)) {
            let (i, _) = t.trip.party.pop().unwrap();
            self.stay_at(cfg, i as usize, id);
        }
        let most = t.trip.party.len() as i64 * s.carry(p.ware);
        let n = match p.dep {
            Some(dep) => self.load_clay(dep, most),
            None => {
                let there = self.outpost(id).unwrap();
                let n = there.store.min(most);
                there.store -= n;
                n
            }
        };
        t.trip.load = Load { good: p.ware, n };
    }

    /// Takes clay that nobody else is coming for from the heap at a pit.
    fn load_clay(&mut self, dep: u32, most: i64) -> i64 {
        let Some(k) = self.holdings.iter().position(|h| h.active && h.dep == dep) else { return 0 };
        let h = &mut self.holdings[k];
        let n = (h.pile - h.haul_reserved).clamp(0, most);
        h.pile -= n;
        if h.ground == 0 && h.pile == 0 {
            self.close_holding(k);
            self.send(Msg::Release { dep, pieces: 0 });
        }
        n
    }

    // ---- Friends ----

    /// A friend needs something. With `give` 0 as much as they can carry.
    pub(super) fn help(&mut self, cfg: &Config, to: u32, end: Pos, need: Need) {
        let s = &cfg.supply;
        let n = if need == Need::People { s.aid_people } else { s.party_most as usize };
        let clay = if need == Need::Clay { (self.stock - self.reserve(cfg)).min(n as i64 * s.carry_pieces) } else { 0 };
        if self.marching || self.collapsed_at.is_some() || self.at_hand() < cfg.trade.min_people || need == Need::Clay && clay <= 0
            || self.supplies.trains.iter().any(|t| t.post.is_none() || t.trip.left == self.now)
        {
            return;
        }
        self.supplies.aid_after = self.now + s.aid_wait_days * cfg.world.day_ticks;
        let walk = (distance(self.pos, end) * cfg.work.ticks_per_block).max(1) as u64;
        let mut trip = self.walk_out(Job::Supply, n, to, end, walk, s.stay_ticks);
        trip.load = Load { good: Ware::Clay, n: clay };
        self.stock -= clay;
        let stay = if need == Need::People { trip.party.len() } else { 0 };
        self.news.push(News::Aid { city: self.id, to, load: trip.load, people: stay as i64 });
        self.launch(Train { trip, post: None, stay, done: false });
    }

    fn hand_over_aid(&mut self, cfg: &Config, t: &mut Train) {
        t.done = true;
        let load = std::mem::replace(&mut t.trip.load, Load::NONE);
        if load.n > 0 {
            self.send_at(self.now, t.trip.to, Kind::Aided { from: self.id, load });
            self.gossip(t.trip.to);
        }
        if t.stay > 0 {
            let people = t.trip.party.len() as i64;
            for (i, _) in t.trip.party.drain(..) {
                self.remove_soldier(i as usize);
            }
            self.send_at(self.now, t.trip.to, Kind::Join { members: people, stock: 0 });
            self.update_stage(cfg);
        }
    }

    pub(super) fn aided(&mut self, from: u32, load: Load) {
        if self.collapsed_at.is_some() {
            return self.spill(load);
        }
        self.keep(load);
        self.totals.aided += 1;
        self.news.push(News::Aided { city: self.id, from, load });
    }

    // ---- The rest ----

    /// Robbers have caught one of them, if it is still out there.
    pub(super) fn train_waylaid(&mut self, cfg: &Config, r: Robbers) {
        let Some(mut t) = self.take_train(r.prey) else { return };
        self.fend_off(cfg, &r, &mut t.trip, Job::Supply);
        if t.trip.party.is_empty() {
            self.spill(t.trip.load);
        } else {
            self.supplies.trains.push(t);
        }
    }

    /// Someone on the way lets go of their part of the load. Returns the clay in it.
    pub(super) fn drop_supplies(&mut self, i: u32) -> i64 {
        let who = (i, self.soldiers.generation[i as usize]);
        let Some(k) = self.supplies.trains.iter().position(|t| t.trip.party.contains(&who)) else { return 0 };
        let n = self.still(&self.supplies.trains[k].trip, Job::Supply).len() as i64;
        let load = &mut self.supplies.trains[k].trip.load;
        let part = Load { good: load.good, n: (load.n + n - 1) / n.max(1) };
        load.n -= part.n;
        part.clay()
    }

    /// The whole city is on the move, or gone.
    pub(super) fn quit_supplies(&mut self) {
        for t in std::mem::take(&mut self.supplies).trains {
            self.keep(t.trip.load);
        }
    }

    pub(super) fn supplies_clay(&self) -> i64 {
        self.supplies.trains.iter().map(|t| t.trip.load.clay()).sum()
    }

    pub(super) fn feed_supplies(&self, add: &mut impl FnMut(i64)) {
        add(self.supplies.aid_after as i64);
        add(self.supplies.alarm_until as i64);
        for t in &self.supplies.trains {
            for v in [t.trip.to as i64, t.trip.left as i64, t.trip.party.len() as i64, t.trip.load.good as i64, t.trip.load.n, t.done as i64] {
                add(v);
            }
        }
    }
}
