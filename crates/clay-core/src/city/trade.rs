//! Caravans between cities, and those who rob them.
//!
//! Every city finds more of some things nearby than it needs. It keeps them,
//! and swaps them with friends, or rivals it has a truce with, for what it
//! lacks. A few soldiers carry one load there and another one back.
//!
//! Rivals without a truce may lie in wait on the way. The caravan is lost if
//! nobody is left to lead it, and whoever is on the spot takes the load.
use super::goods::Good;
use super::*;
use crate::BLOCK;
use crate::config::TradeCfg;

/// What can be carried. Clay is counted in pieces, stone and wood in pieces of
/// a wall, and everything else one by one.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Ware {
    Clay,
    Stone,
    Wood,
    Gunpowder,
    Glowstone,
    Books,
    Gold,
    Copper,
    /// A clay from the land under the map. Nobody finds it lying about: it comes up through a mine, and by caravan.
    Umber,
}
pub const WARES: [Ware; 9] = [Ware::Clay, Ware::Stone, Ware::Wood, Ware::Gunpowder, Ware::Glowstone, Ware::Books, Ware::Gold, Ware::Copper, Ware::Umber];

impl Ware {
    /// The rare ones are kept with the city's other goods.
    pub(super) fn rare(self) -> Option<Good> {
        Some(match self {
            Ware::Clay | Ware::Stone | Ware::Wood => return None,
            Ware::Gunpowder => Good::Gunpowder,
            Ware::Glowstone => Good::Glowstone,
            Ware::Books => Good::Books,
            Ware::Gold => Good::Gold,
            Ware::Copper => Good::Copper,
            Ware::Umber => Good::Umber,
        })
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Load {
    pub good: Ware,
    pub n: i64,
}

impl Load {
    pub const NONE: Load = Load { good: Ware::Clay, n: 0 };

    /// For the ledger.
    pub(super) fn clay(&self) -> i64 {
        if self.good == Ware::Clay { self.n } else { 0 }
    }
}

/// People walking somewhere together, waiting there, and walking home.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Walk {
    /// Whose city it is about.
    pub to: u32,
    pub end: Pos,
    pub left: u64,
    pub walk: u64,
    pub stay: u64,
    pub party: Vec<(u32, u32)>,
    pub load: Load,
}

impl Walk {
    pub fn home_at(&self) -> u64 {
        self.left + 2 * self.walk + self.stay
    }

    /// Where they are, as a straight line sees it.
    pub fn at(&self, home: Pos, now: u64) -> Pos {
        on_way(home, self.end, self.left, self.walk, self.stay, now)
    }
}

/// Where travellers are who left `home` then, as a straight line sees it.
pub fn on_way(home: Pos, end: Pos, left: u64, walk: u64, stay: u64, now: u64) -> Pos {
    let t = now.saturating_sub(left).min(2 * walk + stay);
    let done = t.min(walk).min(2 * walk + stay - t) as i64;
    let walk = walk.max(1) as i64;
    (home.0 + (end.0 - home.0) * done / walk, home.1 + (end.1 - home.1) * done / walk)
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Caravan {
    pub trip: Walk,
    pub want: Load,
    /// Whether they agreed, once they have been asked.
    pub dealt: Option<bool>,
}

/// Robbers waiting for a caravan that left home at `prey`.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Ambush {
    pub trip: Walk,
    prey: u64,
    strike: u64,
    /// Whether they got the load, once they have fought.
    pub won: Option<bool>,
}

/// All that a city needs to remember about trade.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Trading {
    /// To trade with. What is given to the wall is kept there.
    stone: i64,
    wood: i64,
    pub caravan: Option<Caravan>,
    pub ambush: Option<Ambush>,
    wait_until: u64,
    rob_after: u64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Offer {
    pub give: Load,
    pub want: Load,
}

/// A caravan at the gate.
#[derive(Serialize, Deserialize)]
pub struct Market {
    from: u32,
    left: u64,
    offer: Offer,
}

#[derive(Serialize, Deserialize)]
pub struct Traded {
    left: u64,
    load: Load,
    dealt: bool,
}

/// Robbers who reached the caravan.
#[derive(Serialize, Deserialize)]
pub struct Robbers {
    from: u32,
    left: u64,
    pub(super) prey: u64,
    count: i64,
    attack: i64,
    spot: Pos,
}

#[derive(Serialize, Deserialize)]
pub struct Robbed {
    left: u64,
    fallen: i64,
    load: Load,
    won: bool,
}

impl TradeCfg {
    /// How many of something a block of clay buys. The list in the file has a place for each of the first seven.
    fn per(&self, good: Ware) -> i64 {
        if good == Ware::Umber { self.umber_per_block.max(1) } else { self.per_block[good as usize - 1] }
    }

    /// Pieces of clay it is worth.
    fn worth(&self, l: Load) -> i64 {
        if l.good == Ware::Clay { l.n } else { l.n * BLOCK / self.per(l.good) }
    }

    /// As much as this many pieces of clay will buy.
    fn worth_of(&self, good: Ware, clay: i64) -> Load {
        Load { good, n: if good == Ware::Clay { clay } else { clay * self.per(good) / BLOCK } }
    }
}

/// Whether two cities would let each other's caravans in.
pub(super) fn partners(a: &City, b: &City, now: u64) -> bool {
    a.id != b.id && b.collapsed_at.is_none() && !b.marching && b.pop > 0
        && (a.friends_with(b) || a.truce_with(b.id, now) && b.truce_with(a.id, now))
}

/// A swap agreed on this very moment: who goes, where to and what for.
pub(crate) type Booking = (u32, u32, Offer);

/// The best swap between a city and any partner in reach: the most value, and
/// then the nearest.
pub(crate) fn best_deal(cities: &[City], cfg: &Config, from: u32, now: u64, booked: &[Booking]) -> Option<(u32, Offer)> {
    let (a, t) = (&cities[from as usize], &cfg.trade);
    // What is promised to caravans on their way there is as good as gone, and
    // what they bring as good as there.
    let room = |c: &City| {
        let mut spare = WARES.map(|g| t.worth(Load { good: g, n: c.spare(cfg, g) }));
        let mut lacks = WARES.map(|g| t.worth(Load { good: g, n: c.lacks(cfg, g) }));
        let on_the_way = cities.iter().filter_map(|x| x.trade.caravan.as_ref()).filter(|x| x.trip.to == c.id && x.dealt.is_none())
            .map(|x| Offer { give: x.trip.load, want: x.want });
        for o in on_the_way.chain(booked.iter().filter(|b| b.1 == c.id).map(|b| b.2)) {
            spare[o.want.good as usize] -= t.worth(o.want);
            lacks[o.give.good as usize] -= t.worth(o.give);
        }
        for b in booked.iter().filter(|b| b.0 == c.id) {
            spare[b.2.give.good as usize] -= t.worth(b.2.give);
        }
        (spare, lacks)
    };
    let (spare, lacks) = room(a);
    let mut best: Option<(i64, i64, u32, Offer)> = None;
    for b in cities.iter().filter(|b| partners(a, b, now)) {
        let far = distance(a.pos, b.pos);
        if far > t.reach {
            continue;
        }
        let (theirs, need) = room(b);
        for give in WARES {
            let sell = spare[give as usize].min(need[give as usize]);
            if sell < t.least_pieces {
                continue;
            }
            for want in WARES.into_iter().filter(|w| *w != give) {
                let clay = sell.min(theirs[want as usize]).min(lacks[want as usize]).min(t.load_blocks * BLOCK);
                if clay >= t.least_pieces && best.is_none_or(|k| (clay, Reverse(far), Reverse(b.id)) > (k.0, Reverse(k.1), Reverse(k.2))) {
                    best = Some((clay, far, b.id, Offer { give: t.worth_of(give, clay), want: t.worth_of(want, clay) }));
                }
            }
        }
    }
    best.map(|b| (b.2, b.3))
}

/// The first place where people from this city could meet a rival's caravan on
/// the open road: whose it is, when it left home, where and when. `whose` is for
/// one city's caravan alone.
pub(crate) fn best_ambush(cities: &[City], cfg: &Config, from: u32, whose: Option<u32>, now: u64) -> Option<(u32, u64, Pos, u64)> {
    const LOOKS: u64 = 24;
    let (a, t) = (&cities[from as usize], &cfg.trade);
    let mut best: Option<(u64, u32, u64, Pos)> = None;
    let prey = cities.iter().filter(|b| !a.friends_with(b) && !a.truce_with(b.id, now) && whose.is_none_or(|w| w == b.id));
    let trips = |b: &'_ City| b.trade.caravan.iter().map(|c| &c.trip).chain(b.supplies.trains.iter().map(|t| &t.trip)).cloned().collect::<Vec<_>>();
    for (b, w) in prey.flat_map(|b| trips(b).into_iter().map(move |w| (b, w))) {
        for i in 0..2 * LOOKS {
            let along = w.walk * (i % LOOKS) / LOOKS;
            let when = w.left + if i < LOOKS { along } else { w.walk + w.stay + along };
            let spot = w.at(b.pos, when);
            let far = distance(a.pos, spot);
            // They have to be there first, and not under anyone's walls.
            let soon = now + (far * cfg.work.ticks_per_block) as u64 + 200;
            if when >= soon && far <= t.rob_reach && distance(spot, b.pos).min(distance(spot, w.end)) >= t.rob_gap {
                if best.is_none_or(|k| (when, b.id) < (k.0, k.1)) {
                    best = Some((when, b.id, w.left, spot));
                }
                break;
            }
        }
    }
    best.map(|b| (b.1, b.2, b.3, b.0))
}

impl City {
    pub fn trade(&self) -> &Trading {
        &self.trade
    }

    /// How much of something is kept to trade with.
    pub fn ware(&self, ware: Ware) -> i64 {
        match (ware, ware.rare()) {
            (_, Some(g)) => self.goods.count(g),
            (Ware::Stone, _) => self.trade.stone,
            (Ware::Wood, _) => self.trade.wood,
            _ => self.stock,
        }
    }

    pub(super) fn keep(&mut self, l: Load) {
        match (l.good, l.good.rare()) {
            (_, Some(g)) => _ = self.goods.add(g, l.n),
            (Ware::Stone, _) => self.trade.stone += l.n,
            (Ware::Wood, _) => self.trade.wood += l.n,
            _ => self.stock += l.n,
        }
    }

    /// Only what is there: see [`City::ware`].
    pub(super) fn hand_out(&mut self, l: Load) {
        match l.good.rare() {
            Some(g) => _ = self.goods.take(g, l.n),
            None => self.keep(Load { n: -l.n, ..l }),
        }
    }

    /// What it keeps, or still looks for, to build its wonder or for an altar.
    fn for_wonder(&self, cfg: &Config, ware: Ware) -> i64 {
        let needs = self.dream.is_some_and(|k| ware.rare() == Some(k.needs()));
        if needs { cfg.wonders.rare } else { ware.rare().map_or(0, |g| self.for_altar(cfg, g)) }
    }

    /// What there is more of around here: one kind of wall, and one rare thing.
    pub fn plenty(&self) -> (Ware, Ware) {
        let h = (self.pos.0 * 7919 + self.pos.1 * 104_729).rem_euclid(9973);
        (if h % 2 == 0 { Ware::Stone } else { Ware::Wood }, WARES[3 + (h / 2 % 5) as usize])
    }

    /// What it would part with.
    fn spare(&self, cfg: &Config, good: Ware) -> i64 {
        if good == Ware::Umber {
            // Until the kiln stands, all of it is for the kiln.
            return if self.kiln.is_some() || cfg.kilns.umber == 0 { (self.ware(good) - cfg.kilns.keep).max(0) } else { 0 };
        }
        if good != Ware::Clay {
            return (self.ware(good) - self.for_wonder(cfg, good)).max(0);
        }
        if !matches!(self.plan, Plan::Grow | Plan::Hold) || self.hungry_days > 0 {
            return 0;
        }
        let days = cfg.clay.lookahead_days[self.stage];
        let keep = self.reserve(cfg).max(self.storage(cfg) * cfg.trade.keep_percent / 100);
        (self.stock - keep).min(self.prospects(cfg, days) - self.upkeep(cfg, self.pop, days)).max(0)
    }

    /// What it would like more of.
    fn lacks(&self, cfg: &Config, good: Ware) -> i64 {
        match good {
            Ware::Clay => (self.storage(cfg) * cfg.trade.want_percent / 100 - self.stock).max(0),
            // A wall takes either, but the early ones are wooden.
            Ware::Wood if self.wall.tier <= VILLAGE => self.wall.wants(&cfg.walls),
            Ware::Stone if self.wall.tier > VILLAGE => self.wall.wants(&cfg.walls),
            Ware::Umber => if self.kiln.is_none() && self.stage >= cfg.kilns.stage { (cfg.kilns.umber - self.ware(good)).max(0) } else { 0 },
            _ => (self.for_wonder(cfg, good) - self.ware(good)).max(0),
        }
    }

    fn find(&mut self, good: Ware, n: i64, most: i64) {
        let n = n.min(most - self.ware(good)).max(0);
        self.keep(Load { good, n });
    }

    /// Once a day: finds a little, and may send a caravan or a few robbers.
    pub(super) fn trade_day(&mut self, cfg: &Config) {
        let t = &cfg.trade;
        if self.marching || self.pop < t.min_people {
            return;
        }
        let (common, rare) = self.plenty();
        self.find(common, self.pop * t.find_percent / 100, t.most_common);
        if self.rng.below(t.rare_days) == 0 {
            self.find(rare, 1, t.most_rare);
        }
        if self.away == 0 && self.trade.caravan.is_none() && self.trade.wait_until <= self.now {
            self.send(Msg::Trade);
        }
        let mood = cfg.settings.fight(cfg.factions[self.faction].raid_percent * t.rob_percent / 100);
        if self.away == 0 && self.trade.ambush.is_none() && self.trade.rob_after <= self.now
            && !matches!(self.plan, Plan::Recover | Plan::Join) && self.rng.percent(mood)
        {
            self.send(Msg::Rob);
        }
    }

    /// Everyone who is neither away already nor shut in somewhere.
    pub(crate) fn at_hand(&self) -> i64 {
        self.pop - AWAY.iter().map(|j| self.jobs[*j as usize]).sum::<i64>()
    }

    /// Some leave their work and set out together, those at rest first.
    pub(super) fn walk_out(&mut self, job: Job, n: usize, to: u32, end: Pos, walk: u64, stay: u64) -> Walk {
        let mut who: Vec<usize> = (0..self.soldiers.job.len()).filter(|&i| self.soldiers.job[i] != Job::Dead && !AWAY.contains(&self.soldiers.job[i])).collect();
        who.sort_by_key(|&i| self.soldiers.job[i] != Job::Rest);
        who.truncate(n);
        let left = self.now;
        for &i in &who {
            self.cancel_job(i);
            self.set_job(i, job);
        }
        let party = who.iter().map(|&i| (i as u32, self.soldiers.generation[i])).collect();
        Walk { to, end, left, walk, stay, party, load: Load::NONE }
    }

    /// They are busy until then. After the events of the walk itself, so that
    /// they still belong to it when it ends.
    pub(super) fn see_home(&mut self, w: &Walk) {
        for &(i, _) in &w.party {
            self.wake(i as usize, w.home_at());
        }
    }

    pub(super) fn still(&self, w: &Walk, job: Job) -> Vec<(u32, u32)> {
        w.party.iter().copied().filter(|&(i, g)| self.has(i, g) && self.soldiers.job[i as usize] == job).collect()
    }

    /// Whoever a soldier walks with, and what each of them carries.
    fn bundle(&self, i: u32) -> Option<Load> {
        if let (Job::Envoy, Some(m)) = (self.soldiers.job[i as usize], &self.mission) {
            let n = m.party.iter().filter(|p| self.has(p.0, p.1) && self.soldiers.job[p.0 as usize] == Job::Envoy).count() as i64;
            return Some(Load { good: Ware::Clay, n: (m.gift + n - 1) / n.max(1) });
        }
        let (w, job) = match self.soldiers.job[i as usize] {
            Job::Trade => (&self.trade.caravan.as_ref()?.trip, Job::Trade),
            Job::Rob => (&self.trade.ambush.as_ref()?.trip, Job::Rob),
            _ => return None,
        };
        let n = self.still(w, job).len() as i64;
        Some(Load { good: w.load.good, n: (w.load.n + n - 1) / n.max(1) })
    }

    /// A soldier about to be killed or carried off lets go of their part of the
    /// load. Returns the clay in it.
    pub(crate) fn drop_share(&mut self, i: u32, generation: u32) -> i64 {
        if !self.has(i, generation) {
            return 0;
        }
        if let Some(clay) = self.drop_loot(i) {
            return clay;
        }
        let Some(l) = self.bundle(i) else { return 0 };
        if let (Job::Envoy, Some(m)) = (self.soldiers.job[i as usize], &mut self.mission) {
            m.gift -= l.n;
            return l.clay();
        }
        let trade = self.soldiers.job[i as usize] == Job::Trade;
        let t = &mut self.trade;
        let w = if trade { &mut t.caravan.as_mut().unwrap().trip } else { &mut t.ambush.as_mut().unwrap().trip };
        w.load.n -= l.n;
        l.clay()
    }

    /// Into the store, or straight to the wall if that is what it was bought for.
    fn unload(&mut self, l: Load, bought: bool) {
        match l.good {
            Ware::Stone if bought => self.donate(l.n, 0),
            Ware::Wood if bought => self.donate(0, l.n),
            _ => self.keep(l),
        }
    }

    /// Lost on the road, for good.
    pub(super) fn spill(&mut self, l: Load) {
        self.totals.ruins += l.clay();
    }

    // ---- Caravans ----

    pub(super) fn trade_with(&mut self, cfg: &Config, to: u32, end: Pos, offer: Offer, tolls: &[Toll]) {
        let t = &cfg.trade;
        if self.marching || self.collapsed_at.is_some() || self.trade.caravan.is_some() || self.at_hand() < t.min_people || self.ware(offer.give.good) < offer.give.n {
            return;
        }
        self.hand_out(offer.give);
        self.trade.wait_until = self.now + t.wait_days * cfg.world.day_ticks;
        let walk = (distance(self.pos, end) * cfg.work.ticks_per_block).max(1) as u64;
        let mut trip = self.walk_out(Job::Trade, t.party, to, end, walk, t.stay_ticks);
        trip.load = offer.give;
        for t in tolls {
            self.at(trip.left + walk * t.at as u64 / 1000, Kind::Gate { left: trip.left, to: t.to });
        }
        self.at(trip.left + walk, Kind::Caravan { left: trip.left });
        self.at(trip.home_at(), Kind::Caravan { left: trip.left });
        self.see_home(&trip);
        self.totals.caravans += 1;
        self.news.push(News::Caravan { city: self.id, to, give: offer.give, want: offer.want });
        self.trade.caravan = Some(Caravan { trip, want: offer.want, dealt: None });
    }

    /// They have got there, or home.
    pub(super) fn caravan_due(&mut self, left: u64) {
        let Some(mut c) = self.trade.caravan.take_if(|c| c.trip.left == left) else { return };
        c.trip.party = self.still(&c.trip, Job::Trade);
        if c.trip.party.is_empty() {
            return self.spill(c.trip.load);
        }
        if self.now == c.trip.left + c.trip.walk {
            if c.trip.load.n > 0 {
                let give = std::mem::replace(&mut c.trip.load, Load::NONE);
                // As much as is left of it, if some was lost on the way.
                let offer = Offer { give, want: c.want };
                self.send_at(self.now, c.trip.to, Kind::Market(Box::new(Market { from: self.id, left, offer })));
            }
            self.gossip(c.trip.to);
            self.trade.caravan = Some(c);
            return;
        }
        self.unload(c.trip.load, c.dealt == Some(true));
        if c.dealt == Some(true) && c.trip.load.n > 0 {
            self.totals.trades += 1;
            self.news.push(News::Traded { city: self.id, with: c.trip.to, got: c.trip.load });
        }
    }

    /// A caravan at the gate. They swap all of it or nothing.
    pub(super) fn market(&mut self, cfg: &Config, m: Market) {
        let (t, Offer { give, want }) = (&cfg.trade, m.offer);
        // Some of it may have been lost on the way.
        let pay = t.worth_of(want.good, t.worth(give)).n.min(want.n);
        let have = if want.good == Ware::Clay { self.stock - self.reserve(cfg) } else { self.ware(want.good) };
        let dealt = self.collapsed_at.is_none() && !self.marching && self.pop > 0 && pay > 0 && have >= pay;
        let load = if dealt {
            let paid = Load { good: want.good, n: pay };
            self.hand_out(paid);
            self.unload(give, true);
            paid
        } else {
            give
        };
        self.send_at(self.now, m.from, Kind::Traded(Box::new(Traded { left: m.left, load, dealt })));
    }

    pub(super) fn traded(&mut self, t: Traded) {
        match self.trade.caravan.as_mut().filter(|c| c.trip.left == t.left) {
            Some(c) => (c.trip.load, c.dealt) = (t.load, Some(t.dealt)),
            None => self.spill(t.load),
        }
    }

    // ---- Robbers ----

    pub(super) fn lie_in_wait(&mut self, cfg: &Config, whose: u32, prey: u64, spot: Pos, strike: u64) {
        let walk = (distance(self.pos, spot) * cfg.work.ticks_per_block).max(1) as u64;
        let n = (self.pop * cfg.trade.rob_party_percent / 100).clamp(2, cfg.trade.rob_party) as usize;
        if self.marching || self.collapsed_at.is_some() || self.trade.ambush.is_some() || self.at_hand() < cfg.trade.min_people || self.now + walk > strike {
            return;
        }
        self.trade.rob_after = self.now + cfg.trade.rob_wait_days * cfg.world.day_ticks;
        // Long enough to hear how the fight went.
        let stay = strike - self.now - walk + 2 * cfg.world.window_ticks;
        let trip = self.walk_out(Job::Rob, n, whose, spot, walk, stay);
        self.at(strike, Kind::Ambushers { left: trip.left });
        self.at(trip.home_at(), Kind::Ambushers { left: trip.left });
        self.see_home(&trip);
        self.trade.ambush = Some(Ambush { trip, prey, strike, won: None });
    }

    /// Time to attack, or home again.
    pub(super) fn ambush_due(&mut self, cfg: &Config, left: u64) {
        let Some(mut a) = self.trade.ambush.take_if(|a| a.trip.left == left) else { return };
        a.trip.party = self.still(&a.trip, Job::Rob);
        if a.trip.party.is_empty() {
            return self.spill(a.trip.load);
        }
        if self.now < a.trip.home_at() {
            // Not if they have made peace since.
            if !self.truce_with(a.trip.to, self.now) && self.overlord != Some(a.trip.to) {
                let r = Robbers { from: self.id, left, prey: a.prey, count: a.trip.party.len() as i64, attack: cfg.factions[self.faction].attack, spot: a.trip.end };
                self.send_at(a.strike, a.trip.to, Kind::Robbers(Box::new(r)));
            }
            self.trade.ambush = Some(a);
            return;
        }
        self.unload(a.trip.load, false);
    }

    /// Robbers have caught this city's caravan, if it is still out there.
    pub(super) fn waylaid(&mut self, cfg: &Config, r: Robbers) {
        let Some(mut c) = self.trade.caravan.take_if(|c| c.trip.left == r.prey) else { return self.train_waylaid(cfg, r) };
        self.fend_off(cfg, &r, &mut c.trip, Job::Trade);
        if c.trip.party.is_empty() {
            self.spill(c.trip.load);
        } else {
            self.trade.caravan = Some(c);
        }
    }

    /// The fight over the load of any kind of caravan.
    pub(super) fn fend_off(&mut self, cfg: &Config, r: &Robbers, trip: &mut Walk, job: Job) {
        let mut guards = self.still(trip, job);
        if guards.is_empty() || trip.load.n == 0 || self.now >= trip.home_at() || self.truce_with(r.from, self.now) {
            return;
        }
        let (mut them, defense, body) = (r.count, cfg.factions[self.faction].defense, cfg.clay.soldier_pieces);
        // They run before the last of them falls, unless they were alone.
        let brave = |n: i64, start: i64| n > start / 2;
        let start = guards.len() as i64;
        while brave(them, r.count) && brave(guards.len() as i64, start) {
            let (a, d) = (them * r.attack, guards.len() as i64 * defense);
            if self.rng.below(a + d) < a {
                let (i, _) = guards.pop().unwrap();
                self.remove_soldier(i as usize);
                self.totals.fallen += body;
            } else {
                them -= 1;
            }
        }
        let won = !brave(guards.len() as i64, start);
        let load = if won { std::mem::replace(&mut trip.load, Load::NONE) } else { Load::NONE };
        self.quarrel(r.from);
        self.totals.robbed += won as u32;
        self.news.push(News::Robbed { city: self.id, by: r.from, won, load, x: r.spot.0, z: r.spot.1 });
        self.send_at(self.now, r.from, Kind::Robbed(Box::new(Robbed { left: r.left, fallen: r.count - them, load, won })));
        trip.party = guards;
    }

    pub(super) fn robbed(&mut self, cfg: &Config, r: Robbed) {
        let Some(mut a) = self.trade.ambush.take_if(|a| a.trip.left == r.left) else { return self.spill(r.load) };
        a.trip.party = self.still(&a.trip, Job::Rob);
        for _ in 0..r.fallen {
            if let Some((i, _)) = a.trip.party.pop() {
                self.remove_soldier(i as usize);
                self.totals.fallen += cfg.clay.soldier_pieces;
            }
        }
        self.quarrel(a.trip.to);
        a.trip.load = r.load;
        a.won = Some(r.won);
        if a.trip.party.is_empty() {
            return self.spill(a.trip.load);
        }
        self.trade.ambush = Some(a);
    }

    // ---- The rest ----

    /// The city moves away, and whoever is out comes along with what they have.
    pub(super) fn recall(&mut self) {
        let loads = [self.trade.caravan.take().map(|c| c.trip.load), self.trade.ambush.take().map(|a| a.trip.load)];
        for l in loads.into_iter().flatten() {
            self.unload(l, false);
        }
    }

    /// Nothing is left of the city.
    pub(super) fn close_trade(&mut self) {
        self.recall();
        self.trade = Trading::default();
    }

    pub(super) fn on_the_road(&self) -> i64 {
        self.trade.caravan.as_ref().map_or(0, |c| c.trip.load.clay()) + self.trade.ambush.as_ref().map_or(0, |a| a.trip.load.clay())
    }

    /// For trying things out: a full load of what there is most of here, out of
    /// nowhere, and what it costs.
    pub(crate) fn sample(&mut self, cfg: &Config) -> Offer {
        let give = Load { good: Ware::Clay, n: cfg.trade.load_blocks * BLOCK };
        let want = cfg.trade.worth_of(self.plenty().0, give.n);
        self.keep(want);
        Offer { give, want }
    }

    pub(crate) fn fund(&mut self, clay: i64) {
        self.stock += clay;
    }

    pub(super) fn feed_trade(&self, add: &mut impl FnMut(i64)) {
        add(self.trade.stone);
        add(self.trade.wood);
        add(self.trade.wait_until as i64);
        add(self.trade.rob_after as i64);
        for w in [self.trade.caravan.as_ref().map(|c| &c.trip), self.trade.ambush.as_ref().map(|a| &a.trip)].into_iter().flatten() {
            for v in [w.to as i64, w.left as i64, w.walk as i64, w.party.len() as i64, w.load.good as i64, w.load.n] {
                add(v);
            }
        }
    }
}

/// In the ledger, clay in these letters is on its way.
pub(super) fn in_transit(kind: &Kind) -> i64 {
    match kind {
        Kind::Market(m) => m.offer.give.clay(),
        Kind::Traded(t) => t.load.clay(),
        Kind::Robbed(r) => r.load.clay(),
        Kind::Paid(p) => p.load.clay(),
        _ => 0,
    }
}
