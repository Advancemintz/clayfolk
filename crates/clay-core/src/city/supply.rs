//! Supply caravans. A few people take stone or wood to an outpost, where it
//! keeps tools and fences whole, and bring home the clay that waits there.
//! Cities that do well also send some to friends in need.
//!
//! Rivals may lie in wait for them as they do for traders: see `trade.rs`.
use super::outpost::Outpost;
use super::trade::{Load, Walk, Ware};
use super::*;
use crate::BLOCK;

/// Between two that leave on the same morning.
const GAP: u64 = 41;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum Errand {
    /// To this outpost of their own, and home with what waits there.
    Post(u32),
    /// With a gift for a friend.
    Friend,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Convoy {
    pub trip: Walk,
    pub errand: Errand,
}

impl Convoy {
    /// Whether robbers would find anything on them, on the way there and back.
    pub(super) fn worth_robbing(&self) -> (bool, bool) {
        let full = self.trip.load.n > 0;
        (full, full || matches!(self.errand, Errand::Post(_)))
    }
}

/// All that a city needs to remember about its supply caravans.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Supplies {
    pub convoys: Vec<Convoy>,
    aid_after: u64,
}

/// A gift from a friend at the gate, or one that comes back because nobody was there.
#[derive(Serialize, Deserialize)]
pub struct Relief {
    from: u32,
    left: u64,
    load: Load,
}

/// In the ledger, clay in these letters is on its way.
pub(super) fn in_transit(kind: &Kind) -> i64 {
    match kind {
        Kind::Relief(r) | Kind::Returned(r) => r.load.clay(),
        _ => 0,
    }
}

/// The friend who needs help most, and what to send. `helped` are those someone
/// else has just set out for.
pub(crate) fn best_gift(cities: &[City], cfg: &Config, from: u32, helped: &[u32]) -> Option<(u32, Load)> {
    let (a, c) = (&cities[from as usize], &cfg.supply);
    let on_the_way = |to: u32| helped.contains(&to) || cities.iter().any(|x| x.supply.convoys.iter().any(|v| v.errand == Errand::Friend && v.trip.to == to));
    cities.iter()
        .filter(|b| b.id != a.id && a.friends_with(b) && b.collapsed_at.is_none() && !b.marching && b.pop > 0)
        .map(|b| (distance(a.pos, b.pos), b)).filter(|(far, _)| *far <= c.aid_reach)
        .filter_map(|(far, b)| {
            let (urgent, load) = b.need(cfg)?;
            let n = load.n.min(a.gift(cfg, load.good));
            (n >= c.least_pieces).then_some((Reverse(urgent), far, b.id, Load { good: load.good, n }))
        })
        .filter(|x| !on_the_way(x.2)).min_by_key(|x| (x.0, x.1, x.2)).map(|x| (x.2, x.3))
}

impl City {
    pub fn supplies(&self) -> &Supplies {
        &self.supply
    }

    /// Big enough, and with nothing more urgent to do.
    fn sends_supplies(&self, cfg: &Config) -> bool {
        !self.marching && self.away == 0 && self.pop >= cfg.supply.min_people
    }

    /// Whether what is dug there waits for a caravan, so that nobody has to walk
    /// all that way for a handful.
    pub(super) fn by_caravan(&self, cfg: &Config, dep: u32) -> bool {
        self.sends_supplies(cfg) && self.posts.list.iter().any(|p| p.open() && p.dep == Some(dep))
    }

    /// More waits at an outpost than the next caravan can carry, so digging there helps nobody.
    pub(super) fn enough_there(&self, cfg: &Config, h: &Holding) -> bool {
        h.pile >= cfg.supply.party[self.stage] * cfg.supply.carry_pieces && self.by_caravan(cfg, h.dep)
    }

    /// Once a day, in the morning.
    pub(super) fn supply_day(&mut self, cfg: &Config) {
        if !self.sends_supplies(cfg) {
            return;
        }
        let mut at = self.now;
        for k in 0..self.posts.list.len() {
            if self.worth_a_trip(cfg, &self.posts.list[k]) {
                at += GAP;
                let post = self.posts.list[k].id;
                self.at(at, Kind::Convoy { post });
            }
        }
        if self.plan == Plan::Grow && self.supply.aid_after <= self.now && !self.supply.convoys.iter().any(|c| c.errand == Errand::Friend) {
            self.send(Msg::Gift);
        }
    }

    fn worth_a_trip(&self, cfg: &Config, p: &Outpost) -> bool {
        if !p.open() || self.supply.convoys.iter().any(|c| c.errand == Errand::Post(p.id)) {
            return false;
        }
        let waiting = self.waiting(p);
        let last = match p.dep {
            // Those who live there bring stone and wood themselves.
            None => return p.supplies == 0 && self.supplies_for(cfg, p).n > 0,
            Some(d) => match self.holdings.iter().find(|h| h.active && h.dep == d) {
                Some(h) if h.shut.is_none() => h.ground == 0 && waiting > 0,
                _ => return false,
            },
        };
        let room = self.stock < self.storage(cfg);
        room && (waiting >= cfg.supply.least_pieces || last) || p.supplies == 0 && self.supplies_for(cfg, p).n > 0
    }

    /// What there is to send there: whichever the city has more of.
    fn supplies_for(&self, cfg: &Config, p: &Outpost) -> Load {
        let good = if self.ware(Ware::Wood) > self.ware(Ware::Stone) { Ware::Wood } else { Ware::Stone };
        let c = &cfg.supply;
        let wanted = (cfg.posts.crew[self.stage] * c.use_pieces * c.supply_days - p.supplies).max(0);
        // Not for a day or two.
        let n = wanted.min(self.ware(good));
        Load { good, n: if n >= c.use_pieces * 2 { n } else { 0 } }
    }

    /// How many go for so many loads, or 0 if nobody can be spared.
    fn drivers(&self, cfg: &Config, loads: i64) -> usize {
        let c = &cfg.supply;
        let out: i64 = self.supply.convoys.iter().map(|v| v.trip.party.len() as i64).sum();
        let n = loads.clamp(2, c.party[self.stage]).min(self.pop * c.most_percent / 100 - out);
        if self.at_hand() < c.min_people || n < 2 { 0 } else { n as usize }
    }

    /// Caravans are told apart by when they left. True if one has just gone.
    fn just_left(&self) -> bool {
        self.supply.convoys.iter().map(|c| c.trip.left).chain(self.trade.caravan.as_ref().map(|c| c.trip.left)).any(|t| t == self.now)
    }

    /// Time to load up for this outpost.
    pub(super) fn convoy_out(&mut self, cfg: &Config, post: u32) {
        let Some(p) = self.posts.list.iter().find(|p| p.id == post).cloned() else { return };
        if !self.sends_supplies(cfg) || !self.worth_a_trip(cfg, &p) {
            return;
        }
        if self.just_left() {
            return self.at(self.now + 1, Kind::Convoy { post });
        }
        self.depart_with(cfg, self.id, p.pos, Errand::Post(post), self.supplies_for(cfg, &p));
    }

    /// A friend needs this.
    pub(super) fn send_gift(&mut self, cfg: &Config, to: u32, pos: Pos, load: Load) {
        if !self.sends_supplies(cfg) || self.gift(cfg, load.good) < load.n {
            return;
        }
        if self.just_left() {
            return self.at(self.now + 1, Kind::Gift { to, pos, load });
        }
        if self.depart_with(cfg, to, pos, Errand::Friend, load) {
            self.supply.aid_after = self.now + cfg.supply.aid_wait_days * cfg.world.day_ticks;
            self.totals.aid_sent += 1;
            self.news.push(News::Gift { city: self.id, to, load });
        }
    }

    fn depart_with(&mut self, cfg: &Config, to: u32, end: Pos, errand: Errand, load: Load) -> bool {
        let carry = cfg.supply.carry_pieces;
        let loads = match errand {
            Errand::Post(id) => self.posts.list.iter().find(|p| p.id == id).map_or(0, |p| self.waiting(p)),
            Errand::Friend => load.clay(),
        };
        let n = self.drivers(cfg, (loads + carry - 1) / carry);
        if n == 0 {
            return false;
        }
        self.hand_out(load);
        let walk = (distance(self.pos, end) * cfg.work.ticks_per_block).max(1) as u64;
        let mut trip = self.walk_out(Job::Supply, n, to, end, walk, cfg.supply.stay_ticks);
        trip.load = load;
        self.at(trip.left + walk, Kind::Supply { left: trip.left });
        self.at(trip.home_at(), Kind::Supply { left: trip.left });
        self.see_home(&trip);
        self.totals.convoys += 1;
        self.supply.convoys.push(Convoy { trip, errand });
        true
    }

    pub(super) fn take_convoy(&mut self, left: u64) -> Option<Convoy> {
        let k = self.supply.convoys.iter().position(|c| c.trip.left == left)?;
        Some(self.supply.convoys.remove(k))
    }

    /// They have got there, or home.
    pub(super) fn supply_due(&mut self, cfg: &Config, left: u64) {
        let Some(mut c) = self.take_convoy(left) else { return };
        c.trip.party = self.still(&c.trip, Job::Supply);
        if c.trip.party.is_empty() {
            return self.spill(c.trip.load);
        }
        if self.now >= c.trip.home_at() {
            let load = c.trip.load;
            self.keep(load);
            if load.n > 0 && c.errand != Errand::Friend {
                self.totals.hauled += load.clay();
                self.news.push(News::Supplied { city: self.id, load });
            }
            // Others may go for what is left, if it is still early.
            if let Errand::Post(post) = c.errand && self.now % cfg.world.day_ticks < cfg.world.work_ticks {
                self.at(self.now + GAP, Kind::Convoy { post });
            }
            return self.consider_birth(cfg);
        }
        match c.errand {
            Errand::Post(id) => self.swap_loads(cfg, &mut c.trip, id),
            Errand::Friend => {
                let load = std::mem::replace(&mut c.trip.load, Load::NONE);
                if load.n > 0 {
                    self.send_at(self.now, c.trip.to, Kind::Relief(Box::new(Relief { from: self.id, left, load })));
                }
            }
        }
        self.supply.convoys.push(c);
    }

    /// Supplies into the huts, and as much as they can carry out of them.
    fn swap_loads(&mut self, cfg: &Config, w: &mut Walk, id: u32) {
        // Nobody there, or no way in: home again with what they have.
        let Some(k) = self.posts.list.iter().position(|p| p.id == id && p.open()) else { return };
        let dep = self.posts.list[k].dep;
        let pit = dep.and_then(|d| self.holdings.iter().position(|h| h.active && h.dep == d));
        if dep.is_some() && pit.is_none_or(|t| self.holdings[t].shut.is_some()) {
            return;
        }
        self.posts.list[k].supplies += std::mem::replace(&mut w.load, Load::NONE).n;
        let Some(t) = pit else { return };
        let h = &mut self.holdings[t];
        let n = (w.party.len() as i64 * cfg.supply.carry_pieces).min(h.pile - h.haul_reserved).max(0);
        h.pile -= n;
        w.load = Load { good: Ware::Clay, n };
        if h.ground == 0 && h.pile == 0 {
            let dep = h.dep;
            self.close_holding(t);
            self.send(Msg::Release { dep, pieces: 0 });
        }
    }

    // ---- Friends ----

    /// What this city needs from its friends, and how badly.
    fn need(&self, cfg: &Config) -> Option<(i64, Load)> {
        let most = cfg.supply.aid_blocks * BLOCK;
        let short = self.upkeep(cfg, self.pop, cfg.supply.aid_days) - self.stock;
        if short > 0 && (self.hungry_days > 0 || matches!(self.plan, Plan::Gather | Plan::Join)) {
            return Some((1 + self.hungry_days, Load { good: Ware::Clay, n: most }));
        }
        // Beaten not long ago, with holes in the wall.
        let good = if self.wall.tier <= VILLAGE { Ware::Wood } else { Ware::Stone };
        (self.plan == Plan::Recover).then(|| (0, Load { good, n: self.wall.wants(&cfg.walls).min(most * 4) }))
    }

    /// How much of something it would give away.
    fn gift(&self, cfg: &Config, good: Ware) -> i64 {
        if good == Ware::Clay { self.spare(cfg, good) } else { self.ware(good) / 2 }
    }

    /// A friend's caravan is at the gate.
    pub(super) fn relief(&mut self, cfg: &Config, r: Relief) {
        if self.collapsed_at.is_some() || self.marching || self.pop == 0 {
            return self.send_at(self.now, r.from, Kind::Returned(Box::new(r)));
        }
        self.unload(r.load, true);
        self.totals.aid_had += 1;
        self.news.push(News::Relief { city: self.id, from: r.from, load: r.load });
        self.consider_birth(cfg);
    }

    /// Nobody was there to take it.
    pub(super) fn returned(&mut self, r: Relief) {
        match self.supply.convoys.iter_mut().find(|c| c.trip.left == r.left) {
            Some(c) => c.trip.load = r.load,
            None => self.spill(r.load),
        }
    }

    // ---- The rest ----

    /// Whoever is out comes along with what they have.
    pub(super) fn recall_supplies(&mut self) {
        for c in std::mem::take(&mut self.supply.convoys) {
            self.keep(c.trip.load);
        }
    }

    pub(super) fn supplies_on_the_road(&self) -> i64 {
        self.supply.convoys.iter().map(|c| c.trip.load.clay()).sum()
    }

    /// For trying things out: sends one to the nearest outpost at once, whatever
    /// waits there. False if there is none, or nobody to go.
    pub(crate) fn call_convoy(&mut self, cfg: &Config) -> bool {
        let free = |c: &City, p: &Outpost| p.open() && !c.supply.convoys.iter().any(|v| v.errand == Errand::Post(p.id));
        let Some(p) = self.posts.list.iter().filter(|p| free(self, p)).min_by_key(|p| (p.dep.is_none(), distance(self.pos, p.pos))).cloned() else { return false };
        !self.marching && !self.just_left() && self.depart_with(cfg, self.id, p.pos, Errand::Post(p.id), self.supplies_for(cfg, &p))
    }

    pub(super) fn feed_supplies(&self, add: &mut impl FnMut(i64)) {
        add(self.supply.aid_after as i64);
        for c in &self.supply.convoys {
            let w = &c.trip;
            for v in [w.to as i64, w.left as i64, w.walk as i64, w.party.len() as i64, w.load.good as i64, w.load.n] {
                add(v);
            }
        }
    }
}
