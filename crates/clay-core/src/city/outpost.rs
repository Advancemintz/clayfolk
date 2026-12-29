//! Outposts: a hut or two by a clay pit too far to walk to every day, or where
//! there is good stone or wood. A few people live there and dig. Rivals who
//! have no truce may come and plunder one, and then it has to be set up again.
use super::trade::{Load, Walk, Ware};
use super::*;
use crate::config::Posts as PostsCfg;

/// How many places it looks at before it gives up on finding stone or wood.
const LOOKS: usize = 8;

/// What someone with [`Job::Post`] is doing, by their load: there and at work,
/// on the way there, or bringing home one piece less than this below 0.
const THERE: i64 = 0;
const GOING: i64 = 1;

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Outpost {
    /// Never used again in this city. One set up again gets a new one.
    pub id: u32,
    pub ware: Ware,
    /// The deposit, if it is for clay.
    pub dep: Option<u32>,
    pub pos: Pos,
    dist: i64,
    /// Clay in the huts.
    pub clay: i64,
    /// Stone or wood waiting to be carried home. Clay waits at the pit.
    pub store: i64,
    /// Clay to eat, brought by caravan.
    #[serde(default)]
    pub larder: i64,
    /// Days that the good tools will last.
    #[serde(default)]
    pub tools: i64,
    /// No caravan goes there again before this.
    #[serde(default)]
    pub(super) next_train: u64,
    /// Somebody lives there, or has.
    pub opened: Option<u64>,
    /// Nobody goes for it before then.
    safe_until: u64,
    /// Given up. It is forgotten once the last of them are home.
    pub closed: bool,
}

/// One of them only walks home alone with stone or wood once this many loads wait.
const PORTER_WAITS: i64 = 6;

/// Raiders on their way to an outpost, or home.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Foray {
    pub trip: Walk,
    post: u32,
    /// Whether they won, once they have fought.
    pub won: Option<bool>,
}

/// All that a city needs to remember about its outposts.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Posts {
    pub list: Vec<Outpost>,
    next: u32,
    pub foray: Option<Foray>,
    foray_after: u64,
    /// No new one for stone or wood before this.
    seek_after: u64,
}

/// Raiders who reached an outpost.
#[derive(Serialize, Deserialize)]
pub struct Raiders {
    from: u32,
    left: u64,
    post: u32,
    count: i64,
    attack: i64,
}

#[derive(Serialize, Deserialize)]
pub struct Plunder {
    left: u64,
    fallen: i64,
    load: Load,
    won: bool,
}

/// People walking between a city and an outpost of theirs.
pub struct Walkers {
    pub post: Pos,
    pub left: u64,
    pub walk: u64,
    pub load: Load,
    pub party: Vec<(u32, u32)>,
}

/// In the ledger, clay in these letters is on its way.
pub(super) fn in_transit(kind: &Kind) -> i64 {
    if let Kind::Plunder(p) = kind { p.load.clay() } else { 0 }
}

/// The nearest outpost that people from this city could plunder: whose, which
/// and where. `whose` is for those of one city alone.
pub(crate) fn best_prey(cities: &[City], cfg: &Config, from: u32, whose: Option<u32>, now: u64) -> Option<(u32, u32, Pos)> {
    let a = &cities[from as usize];
    cities.iter().filter(|b| b.collapsed_at.is_none() && !a.friends_with(b) && !a.truce_with(b.id, now) && whose.is_none_or(|w| w == b.id))
        .flat_map(|b| b.posts.list.iter().filter(move |p| p.open() && (whose.is_some() || p.safe_until <= now)).map(move |p| (distance(a.pos, p.pos), b.id, p.id, p.pos)))
        .filter(|p| whose.is_some() || p.0 <= cfg.posts.raid_reach).min().map(|p| (p.1, p.2, p.3))
}

impl Outpost {
    /// People live there, and it has not been given up.
    pub fn open(&self) -> bool {
        self.opened.is_some() && !self.closed
    }

    pub(super) fn walk(&self, cfg: &Config) -> u64 {
        (self.dist * cfg.work.ticks_per_block).max(1) as u64
    }
}

impl City {
    pub fn posts(&self) -> &Posts {
        &self.posts
    }

    pub(super) fn outpost(&mut self, id: u32) -> Option<&mut Outpost> {
        self.posts.list.iter_mut().find(|p| p.id == id)
    }

    /// The outpost by this deposit, if it has one.
    fn post_at(&mut self, dep: u32) -> Option<&mut Outpost> {
        self.posts.list.iter_mut().find(|p| !p.closed && p.dep == Some(dep))
    }

    fn has_post(&self, dep: u32) -> bool {
        self.posts.list.iter().any(|p| !p.closed && p.dep == Some(dep))
    }

    fn new_post(&mut self, ware: Ware, dep: Option<u32>, pos: Pos, clay: i64) -> u32 {
        let id = self.posts.next;
        self.posts.next += 1;
        self.posts.list.push(Outpost { id, ware, dep, pos, dist: distance(self.pos, pos), clay, store: 0, larder: 0, tools: 0, next_train: 0, opened: None, safe_until: 0, closed: false });
        id
    }

    /// It has taken on a deposit that is too far for a day's walk. Returns the
    /// clay it will take, which is less if the huts of the last time still stand.
    pub(super) fn plan_post(&mut self, cfg: &Config, dep: u32, pos: Pos) -> i64 {
        if let Some(p) = self.post_at(dep) {
            return (cfg.outposts.pieces - p.clay).max(0);
        }
        self.new_post(Ware::Clay, Some(dep), pos, 0);
        cfg.outposts.pieces
    }

    /// Clay has been built into the outpost by this deposit.
    pub(super) fn raise_post(&mut self, dep: u32, clay: i64) {
        if let Some(p) = self.post_at(dep) {
            p.clay += clay;
        }
    }

    /// Those who live or walk there. Those who are `there` can work and fight.
    fn crew(&self, id: u32, there: bool) -> Vec<usize> {
        let s = &self.soldiers;
        (0..s.job.len()).filter(|&i| s.job[i] == Job::Post && s.target[i] == id && (!there || s.load[i] == THERE)).collect()
    }

    /// A few who can be spared, those at rest first.
    fn spare_hands(&self, n: usize) -> Vec<usize> {
        let mut who: Vec<usize> = (0..self.soldiers.job.len()).filter(|&i| self.soldiers.job[i] != Job::Dead && !AWAY.contains(&self.soldiers.job[i])).collect();
        who.sort_by_key(|&i| self.soldiers.job[i] != Job::Rest);
        who.truncate(n);
        who
    }

    /// Once a day, in the morning.
    pub(super) fn posts_day(&mut self, map: &Map) {
        let cfg = &map.cfg;
        if self.marching || self.pop == 0 {
            return;
        }
        // Older saves had huts by the pits and nobody in them.
        for h in 0..self.holdings.len() {
            let (dep, h) = (self.holdings[h].dep, &self.holdings[h]);
            if h.active && h.dist > cfg.outposts.distance && !self.has_post(dep) {
                let spoken_for: i64 = self.posts.list.iter().map(|p| p.clay).sum();
                let clay = (cfg.outposts.pieces - h.outpost).clamp(0, (self.outposts - spoken_for).max(0));
                self.new_post(Ware::Clay, Some(dep), map.deposits[dep as usize].pos, clay);
            }
        }
        self.posts.list.iter_mut().for_each(|p| p.tools = (p.tools - 1).max(0));
        self.leave_posts(cfg);
        self.consider_quarry(map);
        for k in 0..self.posts.list.len() {
            let p = &self.posts.list[k];
            if !p.closed && self.ready(p) {
                self.man(cfg, p.id, false);
            }
        }
        let gone: Vec<u32> = self.posts.list.iter().filter(|p| p.closed && self.crew(p.id, false).is_empty()).map(|p| p.id).collect();
        self.posts.list.retain(|p| !gone.contains(&p.id));
        self.consider_foray(cfg);
    }

    /// The huts are up and nobody stands in the way.
    fn ready(&self, p: &Outpost) -> bool {
        p.dep.is_none_or(|d| self.holdings.iter().any(|h| h.active && h.dep == d && h.outpost == 0 && h.shut.is_none()))
    }

    /// Sends as many to live there as it should have. `at_once` puts them there.
    fn man(&mut self, cfg: &Config, id: u32, at_once: bool) {
        let most = cfg.posts.crew[self.stage].min((self.pop / 4).max(1)) as usize;
        let short = most.saturating_sub(self.crew(id, false).len());
        for i in self.spare_hands(short) {
            self.cancel_job(i);
            self.set_job(i, Job::Post);
            self.soldiers.target[i] = id;
            if at_once {
                self.settle_in(cfg, i, id);
            } else {
                self.walk_out_to(cfg, i, id);
            }
        }
    }

    fn walk_out_to(&mut self, cfg: &Config, i: usize, id: u32) {
        let walk = self.outpost(id).map_or(1, |p| p.walk(cfg));
        self.soldiers.load[i] = GOING;
        self.wake(i, self.now + walk);
    }

    /// They work until evening, and count up what they have done then.
    fn settle_in(&mut self, cfg: &Config, i: usize, id: u32) {
        let (now, day) = (self.now, cfg.world.day_ticks);
        let ware = {
            let Some(p) = self.outpost(id) else { return };
            let first = p.opened.is_none();
            p.opened.get_or_insert(now);
            first.then_some((p.ware, p.pos))
        };
        if let Some((ware, pos)) = ware {
            self.news.push(News::Outpost { city: self.id, ware, x: pos.0, z: pos.1 });
        }
        self.soldiers.load[i] = THERE;
        let evening = now / day * day + cfg.world.work_ticks;
        self.wake(i, if evening > now { evening } else { evening + day });
    }

    /// Someone who lives at an outpost has got there, or home, or it is evening.
    pub(super) fn post_due(&mut self, cfg: &Config, i: usize) {
        let (id, load) = (self.soldiers.target[i], self.soldiers.load[i]);
        let Some(p) = self.outpost(id).cloned() else { return self.next_job(cfg, i) };
        if load < THERE {
            self.bring_home(cfg, Load { good: p.ware, n: -load - 1 });
            if p.closed {
                return self.next_job(cfg, i);
            }
            return self.walk_out_to(cfg, i, id);
        }
        if load == THERE {
            self.day_done(cfg, i, &p);
            // When there is enough of it, one of them takes it home.
            let store = self.outpost(id).map_or(0, |p| p.store);
            // A caravan comes for it, unless there is far too much.
            if store >= cfg.posts.carry_pieces * PORTER_WAITS {
                self.outpost(id).unwrap().store -= cfg.posts.carry_pieces;
                return self.walk_back(i, &p, cfg.posts.carry_pieces, p.walk(cfg));
            }
        }
        self.settle_in(cfg, i, id);
    }

    /// No rival's wall is in the way.
    pub(super) fn reachable(&self, p: &Outpost) -> bool {
        p.dep.is_none_or(|d| self.holdings.iter().any(|h| h.active && h.dep == d && h.shut.is_none()))
    }

    /// How many more there are than usually live there.
    pub(super) fn guards_at(&self, cfg: &Config, id: u32) -> usize {
        self.crew(id, false).len().saturating_sub(cfg.posts.crew[self.stage] as usize)
    }

    /// Came with a caravan, and stays.
    pub(super) fn stay_at(&mut self, cfg: &Config, i: usize, id: u32) {
        self.soldiers.generation[i] = self.soldiers.generation[i].wrapping_add(1);
        self.set_job(i, Job::Post);
        self.soldiers.target[i] = id;
        self.settle_in(cfg, i, id);
    }

    /// What is left at a pit for the next caravan, as people alone carry so little.
    pub(super) fn for_train(&self, cfg: &Config, h: &Holding) -> i64 {
        let kept = h.ground > 0 && h.dist > cfg.outposts.distance && self.posts.list.iter().any(|p| p.open() && p.dep == Some(h.dep));
        if kept { cfg.supply.kept_loads * cfg.supply.party_most * cfg.supply.carry_pieces } else { 0 }
    }

    fn day_done(&mut self, cfg: &Config, i: usize, p: &Outpost) {
        let morning = self.now / cfg.world.day_ticks * cfg.world.day_ticks;
        let worked = self.now.saturating_sub(self.soldiers.since[i].max(morning)).min(cfg.world.work_ticks) as i64;
        let slow = if self.hungry_days > 0 { cfg.work.hungry_slow_percent } else { 100 };
        let mut done = cfg.posts.dig_pieces * worked / cfg.world.work_ticks as i64 * 100 / slow;
        if let Some(p) = self.outpost(p.id) {
            // What they eat there was paid for when it was sent.
            let meal = (BALL / cfg.clay.upkeep_days).min(p.larder);
            p.larder -= meal;
            if p.tools > 0 {
                done = done * cfg.supply.tool_percent / 100;
            }
            self.totals.upkeep += meal;
            self.upkeep_due -= meal * cfg.clay.upkeep_days;
        }
        match p.dep {
            Some(dep) => {
                if let Some(h) = self.holdings.iter_mut().find(|h| h.active && h.dep == dep) {
                    let done = done.min(h.ground - h.dig_reserved);
                    h.ground -= done;
                    h.pile += done;
                }
            }
            None => self.outpost(p.id).unwrap().store += done,
        }
    }

    /// Sets out for home, `walk` ticks away, with this much of what they dug.
    fn walk_back(&mut self, i: usize, p: &Outpost, carry: i64, walk: u64) {
        self.soldiers.target[i] = p.id;
        self.soldiers.load[i] = -carry - 1;
        self.wake(i, self.now + walk);
    }

    pub(super) fn bring_home(&mut self, cfg: &Config, l: Load) {
        if l.n == 0 {
            return;
        }
        // The wall comes first, and what is left can be traded.
        let wall = self.wall.wants(&cfg.walls).min(l.n);
        if l.good == Ware::Wood { self.donate(0, wall) } else { self.donate(wall, 0) }
        let n = (l.n - wall).min((cfg.trade.most_common - self.ware(l.good)).max(0));
        self.keep(Load { good: l.good, n });
    }

    /// Everyone there packs up and goes home, wherever they are on the way.
    fn send_home(&mut self, cfg: &Config, id: u32) {
        let Some(p) = self.outpost(id).cloned() else { return };
        for i in self.crew(id, false) {
            let away = match self.soldiers.load[i] {
                THERE => p.walk(cfg),
                GOING => (self.now - self.soldiers.since[i]).min(p.walk(cfg)).max(1),
                _ => continue,
            };
            self.soldiers.generation[i] = self.soldiers.generation[i].wrapping_add(1);
            self.walk_back(i, &p, 0, away);
        }
    }

    /// Nothing is left to do there. They bring the clay in the huts along.
    fn close_post(&mut self, cfg: &Config, id: u32) {
        let Some(p) = self.outpost(id) else { return };
        p.closed = true;
        let clay = std::mem::take(&mut p.clay);
        let store = std::mem::take(&mut p.store).min(cfg.posts.carry_pieces);
        let food = std::mem::take(&mut p.larder);
        self.outposts -= clay;
        self.stock += clay + food;
        self.send_home(cfg, id);
        // One of them takes what is left.
        if store > 0 && let Some(&i) = self.crew(id, false).iter().find(|&&i| self.soldiers.load[i] == -1) {
            self.soldiers.load[i] -= store;
        }
    }

    /// Closes the outposts of deposits that are not theirs any more.
    fn leave_posts(&mut self, cfg: &Config) {
        let left: Vec<u32> = self.posts.list.iter()
            .filter(|p| !p.closed && p.dep.is_some_and(|d| !self.holdings.iter().any(|h| h.active && h.dep == d))).map(|p| p.id).collect();
        for id in left {
            self.close_post(cfg, id);
        }
    }

    /// The whole city is on the move, or gone.
    pub(super) fn quit_posts(&mut self) {
        if let Some(f) = self.posts.foray.take() {
            self.keep(f.trip.load);
        }
        self.quit_supplies();
        self.stock += self.posts.list.iter().map(|p| p.larder).sum::<i64>();
        self.posts.list.clear();
    }

    /// Those by this deposit are on the wrong side of a rival's wall now.
    pub(super) fn crew_cut_off(&mut self, cfg: &Config, dep: u32) -> Vec<usize> {
        let Some(id) = self.post_at(dep).map(|p| p.id) else { return Vec::new() };
        let there = self.crew(id, true);
        for &i in &there {
            self.set_job(i, Job::Shut);
        }
        // Those still on the way turn round.
        self.send_home(cfg, id);
        there
    }

    // ---- Stone and wood ----

    /// Once there is clay enough, a town sends a few people for stone or wood
    /// while its wall needs it.
    fn consider_quarry(&mut self, map: &Map) {
        let (cfg, c) = (&map.cfg, &map.cfg.posts);
        let ware = if self.wall.tier <= VILLAGE { Ware::Wood } else { Ware::Stone };
        let wants = self.wall.wants(&cfg.walls);
        if let Some(p) = self.posts.list.iter().find(|p| !p.closed && p.dep.is_none()) {
            let (id, enough) = (p.id, wants == 0 && self.ware(p.ware) >= cfg.trade.most_common / 2);
            if enough || matches!(self.plan, Plan::Join | Plan::Gather) {
                self.close_post(cfg, id);
                self.posts.seek_after = self.now + c.wait_days * cfg.world.day_ticks;
            }
            return;
        }
        let clay_first = self.posts.list.iter().all(|p| p.open() || p.closed) && self.posts.list.iter().any(|p| p.open());
        if self.stage < TOWN || !clay_first || self.now < self.posts.seek_after || wants < c.least_pieces
            || !matches!(self.plan, Plan::Grow | Plan::Hold) || self.stock < self.reserve(cfg) + 2 * cfg.outposts.pieces
        {
            return;
        }
        if let Some(pos) = self.find_quarry(map, c.quarry_near, c.quarry_far) {
            self.stock -= cfg.outposts.pieces;
            self.outposts += cfg.outposts.pieces;
            self.new_post(ware, None, pos, cfg.outposts.pieces);
        }
    }

    fn find_quarry(&mut self, map: &Map, near: i64, far: i64) -> Option<Pos> {
        for _ in 0..LOOKS {
            let dist = near + self.rng.below(far - near + 1);
            let o = self.rng.offset(dist);
            let p = (self.pos.0 + o.0, self.pos.1 + o.1);
            let size = map.cfg.world.size;
            if (0..size).contains(&p.0) && (0..size).contains(&p.1) && map.is_land(p)
                && self.posts.list.iter().all(|x| distance(x.pos, p) > near / 2)
            {
                return Some(p);
            }
        }
        None
    }

    // ---- Raids on them ----

    fn consider_foray(&mut self, cfg: &Config) {
        let mood = cfg.settings.fight(cfg.factions[self.faction].raid_percent * cfg.posts.raid_percent / 100);
        if self.at_hand() >= cfg.trade.min_people && self.away == 0 && self.posts.foray.is_none() && self.posts.foray_after <= self.now
            && !matches!(self.plan, Plan::Recover | Plan::Join) && self.rng.percent(mood)
        {
            self.send(Msg::Foray);
        }
    }

    pub(super) fn set_upon(&mut self, cfg: &Config, whose: u32, post: u32, end: Pos) {
        if self.marching || self.collapsed_at.is_some() || self.posts.foray.is_some() || self.at_hand() < cfg.trade.min_people {
            return;
        }
        let c: &PostsCfg = &cfg.posts;
        self.posts.foray_after = self.now + c.raid_wait_days * cfg.world.day_ticks;
        let n = (self.pop * cfg.trade.rob_party_percent / 100).clamp(2, c.raid_party) as usize;
        let who = self.spare_hands(n);
        let walk = (distance(self.pos, end) * cfg.work.ticks_per_block).max(1) as u64;
        for &i in &who {
            self.cancel_job(i);
            self.set_job(i, Job::Foray);
        }
        let party = who.iter().map(|&i| (i as u32, self.soldiers.generation[i])).collect();
        let trip = Walk { to: whose, end, left: self.now, walk, stay: c.raid_ticks, party, load: Load::NONE };
        self.at(trip.left + walk, Kind::Foray { left: trip.left });
        self.at(trip.home_at(), Kind::Foray { left: trip.left });
        for &i in &who {
            self.wake(i, trip.home_at());
        }
        self.posts.foray = Some(Foray { trip, post, won: None });
    }

    /// They have got there, or home.
    pub(super) fn foray_due(&mut self, cfg: &Config, left: u64) {
        let Some(mut f) = self.posts.foray.take_if(|f| f.trip.left == left) else { return };
        f.trip.party = self.still(&f.trip, Job::Foray);
        if f.trip.party.is_empty() {
            return self.spill(f.trip.load);
        }
        if self.now < f.trip.home_at() {
            // Not if they have made peace since.
            if !self.truce_with(f.trip.to, self.now) {
                let r = Raiders { from: self.id, left, post: f.post, count: f.trip.party.len() as i64, attack: cfg.factions[self.faction].attack };
                self.send_at(self.now, f.trip.to, Kind::Raiders(Box::new(r)));
            }
            self.posts.foray = Some(f);
            return;
        }
        self.keep(f.trip.load);
    }

    /// Raiders are at one of this city's outposts.
    pub(super) fn beset(&mut self, cfg: &Config, r: Raiders) {
        let Some(p) = self.outpost(r.post).filter(|p| p.open()).cloned() else { return };
        if self.truce_with(r.from, self.now) {
            return;
        }
        let (c, body) = (&cfg.posts, cfg.clay.soldier_pieces);
        let now = self.now;
        let defense = cfg.factions[self.faction].defense * c.guard_percent / 100;
        let mut crew = self.crew(p.id, true);
        let (mut them, start) = (r.count, crew.len() as i64);
        // They run before the last of them falls, unless they were alone.
        let brave = |n: i64, start: i64| n > start / 2;
        while brave(them, r.count) && brave(crew.len() as i64, start) {
            let (a, d) = (them * r.attack, crew.len() as i64 * defense);
            if self.rng.below(a + d) < a {
                self.remove_soldier(crew.pop().unwrap());
                self.totals.fallen += body;
            } else {
                them -= 1;
            }
        }
        let won = brave(them, r.count) && !brave(crew.len() as i64, start);
        let mut load = Load { good: p.ware, n: 0 };
        if won {
            load.n = self.plunder(cfg, &p, them * c.loot_pieces);
        } else {
            self.outpost(r.post).unwrap().safe_until = now + c.safe_days * cfg.world.day_ticks;
        }
        self.quarrel(r.from);
        self.totals.posts_lost += won as u32;
        self.news.push(News::Plundered { city: self.id, by: r.from, won, load, x: p.pos.0, z: p.pos.1 });
        self.send_at(self.now, r.from, Kind::Plunder(Box::new(Plunder { left: r.left, fallen: r.count - them, load, won })));
        self.update_stage(cfg);
    }

    /// The huts come down, and whoever is left runs home. Returns what the raiders take.
    fn plunder(&mut self, cfg: &Config, p: &Outpost, most: i64) -> i64 {
        self.outposts -= p.clay;
        let hut = p.clay + p.larder;
        let old = self.outpost(p.id).unwrap();
        (old.closed, old.clay, old.larder) = (true, 0, 0);
        self.supplies.alarm_until = self.now + cfg.supply.alarm_days * cfg.world.day_ticks;
        self.send_home(cfg, p.id);
        let Some(dep) = p.dep else {
            self.totals.ruins += hut;
            self.posts.seek_after = self.now + cfg.posts.safe_days * cfg.world.day_ticks;
            return p.store.min(most);
        };
        let Some(h) = self.holdings.iter_mut().find(|h| h.active && h.dep == dep) else {
            self.totals.ruins += hut;
            return 0;
        };
        let pile = (h.pile - h.haul_reserved).clamp(0, most);
        h.pile -= pile;
        // The deposit is still theirs, but somebody has to build there again.
        h.outpost = cfg.outposts.pieces;
        self.outposts_built = self.outposts_built.saturating_sub(1);
        let scraps = hut.min(most - pile);
        self.totals.ruins += hut - scraps;
        let id = self.new_post(Ware::Clay, Some(dep), p.pos, 0);
        let now = self.now;
        self.outpost(id).unwrap().safe_until = now + cfg.posts.safe_days * cfg.world.day_ticks;
        pile + scraps
    }

    /// The raiders of this city hear how it went.
    pub(super) fn plundered(&mut self, cfg: &Config, r: Plunder) {
        let Some(mut f) = self.posts.foray.take_if(|f| f.trip.left == r.left) else { return self.spill(r.load) };
        f.trip.party = self.still(&f.trip, Job::Foray);
        for _ in 0..r.fallen {
            if let Some((i, _)) = f.trip.party.pop() {
                self.remove_soldier(i as usize);
                self.totals.fallen += cfg.clay.soldier_pieces;
            }
        }
        self.quarrel(f.trip.to);
        f.trip.load = r.load;
        f.won = Some(r.won);
        if f.trip.party.is_empty() {
            return self.spill(f.trip.load);
        }
        self.posts.foray = Some(f);
    }

    /// A soldier about to be killed or carried off lets go of what they carry.
    /// Returns the clay in it, or nothing if they are not on such a trip.
    pub(super) fn drop_loot(&mut self, i: u32) -> Option<i64> {
        match self.soldiers.job[i as usize] {
            Job::Post => Some(0), // only ever stone and wood
            Job::Supply => Some(self.drop_supplies(i)),
            Job::Foray => {
                let mut f = self.posts.foray.take()?;
                let n = self.still(&f.trip, Job::Foray).len() as i64;
                let part = Load { good: f.trip.load.good, n: (f.trip.load.n + n - 1) / n.max(1) };
                f.trip.load.n -= part.n;
                self.posts.foray = Some(f);
                Some(part.clay())
            }
            _ => None,
        }
    }

    // ---- For the game ----

    pub(crate) fn crew_there(&self, id: u32) -> Vec<(u32, u32)> {
        self.crew(id, true).into_iter().map(|i| (i as u32, self.soldiers.generation[i])).collect()
    }

    /// What waits at an outpost to be brought home.
    pub(crate) fn waiting(&self, p: &Outpost) -> i64 {
        p.dep.map_or(p.store, |d| self.holdings.iter().filter(|h| h.active && h.dep == d).map(|h| h.pile).sum())
    }

    /// Everyone on the way to an outpost or back, by who walks together.
    pub(crate) fn walkers(&self, cfg: &Config) -> Vec<Walkers> {
        let mut out: Vec<Walkers> = Vec::new();
        let s = &self.soldiers;
        for i in (0..s.job.len()).filter(|&i| s.job[i] == Job::Post && s.load[i] != THERE) {
            let Some(p) = self.posts.list.iter().find(|p| p.id == s.target[i]) else { continue };
            let walk = p.walk(cfg);
            let going = s.load[i] == GOING;
            // As if they had set out from home, whichever way they go.
            let left = s.until[i].saturating_sub(if going { walk } else { 2 * walk });
            let load = if going { Load::NONE } else { Load { good: p.ware, n: -s.load[i] - 1 } };
            let who = (i as u32, s.generation[i]);
            match out.iter_mut().find(|w| w.post == p.pos && w.left == left && load.n == 0 && w.load.n == 0) {
                Some(w) => w.party.push(who),
                None => out.push(Walkers { post: p.pos, left, walk, load, party: vec![who] }),
            }
        }
        out
    }

    pub(crate) fn take_over(&mut self, map: &Map, dep: u32, ground: i64) {
        self.add_holding(map, dep, ground);
    }

    /// Whether it digs clay somewhere that nobody lives by yet.
    pub(crate) fn wants_post(&self) -> bool {
        self.holdings.iter().any(|h| h.active && h.shut.is_none() && !self.posts.list.iter().any(|p| p.open() && p.dep == Some(h.dep)))
    }

    /// For trying things out: an outpost that is ready, with people in it.
    /// Returns the clay it brought.
    pub(crate) fn grant_post(&mut self, map: &Map, ware: Ware) -> i64 {
        let cfg = &map.cfg;
        let most = cfg.outposts.pieces;
        if self.marching || self.pop < 2 || !matches!(ware, Ware::Clay | Ware::Stone | Ware::Wood) {
            return 0;
        }
        let (id, clay) = if ware == Ware::Clay {
            // The nearest one that nobody lives by yet.
            let Some(t) = (0..self.holdings.len()).filter(|&t| {
                let h = &self.holdings[t];
                h.active && h.shut.is_none() && !self.posts.list.iter().any(|p| p.open() && p.dep == Some(h.dep))
            }).min_by_key(|&t| self.holdings[t].dist) else { return 0 };
            let dep = self.holdings[t].dep;
            let id = match self.post_at(dep) {
                Some(p) => p.id,
                None => self.new_post(ware, Some(dep), map.deposits[dep as usize].pos, 0),
            };
            self.holdings[t].outpost = 0;
            let clay = (most - self.outpost(id).unwrap().clay).max(0);
            (id, clay)
        } else {
            let Some(pos) = self.find_quarry(map, 50, 80) else { return 0 };
            (self.new_post(ware, None, pos, 0), most)
        };
        self.outpost(id).unwrap().clay += clay;
        self.outposts += clay;
        self.man(cfg, id, true);
        clay
    }

    pub(super) fn feed_posts(&self, add: &mut impl FnMut(i64)) {
        add(self.posts.foray_after as i64);
        for p in &self.posts.list {
            for v in [p.id as i64, p.ware as i64, p.pos.0, p.pos.1, p.clay, p.store, p.larder, p.tools, p.closed as i64] {
                add(v);
            }
        }
        if let Some(f) = &self.posts.foray {
            for v in [f.trip.to as i64, f.trip.left as i64, f.trip.party.len() as i64, f.trip.load.n] {
                add(v);
            }
        }
    }
}
