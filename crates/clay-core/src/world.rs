//! The map, deposit claims, time steps and message delivery.
use crate::city::campaign::{Reason, Report};
use crate::city::{City, Event, Kind, Msg, letters, outpost, supply, trade};
use crate::{Config, Ledger, rng::Rng, strays::Strays};
use crate::news::News;
use rayon::prelude::*;
use serde::{Deserialize, Serialize};

pub type Pos = (i64, i64);
const CELL: i64 = 250;
pub(crate) const NOBODY: u32 = u32::MAX;
/// Below this many events per step, handing out work costs more than doing it.
const PARALLEL_EVENTS: u64 = 1000;

pub fn distance(a: Pos, b: Pos) -> i64 {
    let (x, y) = (a.0 - b.0, a.1 - b.1);
    (x * x + y * y).isqrt()
}

#[derive(Serialize, Deserialize)]
pub struct Deposit {
    pub pos: Pos,
    pub pieces: i64,
    /// 0 to 100. Raises predator risk on trips there.
    pub danger: i64,
}

/// Fixed facts every city may read at the same time.
pub struct Map {
    pub cfg: Config,
    pub deposits: Vec<Deposit>,
    grid: Vec<Vec<u32>>,
    side: i64,
    pub land: Option<Land>,
    /// Where clay from below leaks up, see `doors`.
    pub seeps: Vec<Pos>,
}

/// Which parts of the map are dry, as a square of `side` x `side` cells.
#[derive(Clone, Serialize, Deserialize)]
pub struct Land {
    pub side: i64,
    pub dry: Vec<bool>,
}

impl Map {
    fn new(cfg: Config, deposits: Vec<Deposit>, land: Option<Land>) -> Self {
        let side = cfg.world.size / CELL + 1;
        let mut grid = vec![Vec::new(); (side * side) as usize];
        for (i, d) in deposits.iter().enumerate() {
            grid[(d.pos.0 / CELL + d.pos.1 / CELL * side) as usize].push(i as u32);
        }
        Map { cfg, deposits, grid, side, land, seeps: Vec::new() }
    }
    /// True everywhere unless the game has said otherwise.
    pub fn is_land(&self, p: Pos) -> bool {
        let Some(l) = &self.land else { return true };
        let cell = |v: i64| v * l.side / self.cfg.world.size;
        (0..self.cfg.world.size).contains(&p.0) && (0..self.cfg.world.size).contains(&p.1)
            && l.dry[(cell(p.0) + cell(p.1) * l.side) as usize]
    }
    pub fn deposits_near(&self, p: Pos, range: i64, mut found: impl FnMut(u32)) {
        let cell = |v: i64| (v.div_euclid(CELL)).clamp(0, self.side - 1);
        for y in cell(p.1 - range)..=cell(p.1 + range) {
            for x in cell(p.0 - range)..=cell(p.0 + range) {
                for &d in &self.grid[(x + y * self.side) as usize] {
                    if distance(p, self.deposits[d as usize].pos) <= range {
                        found(d);
                    }
                }
            }
        }
    }
}

/// Who holds a deposit, and unclaimed clay still in it.
#[derive(Clone, Copy, Serialize, Deserialize)]
struct Claim {
    owner: u32,
    ground: i64,
}

fn pool(threads: usize) -> Option<rayon::ThreadPool> {
    (threads > 1).then(|| {
        rayon::ThreadPoolBuilder::new().num_threads(threads).build().expect("could not start worker threads")
    })
}

pub struct World {
    pub map: Map,
    pub cities: Vec<City>,
    pub now: u64,
    pub events: u64,
    claims: Vec<Claim>,
    seq: u64,
    start: i64,
    pool: Option<rayon::ThreadPool>,
    /// Use worker threads when the previous step had at least this many events.
    pub parallel_events: u64,
    last_step: u64,
    pub(crate) seed: u64,
    pub(crate) rng: Rng,
    pub(crate) arrived: i64,
    pub strays: Strays,
    /// Kept only when the game asks for it.
    pub news: Option<Vec<News>>,
}

/// Everything needed to carry on later, apart from the balance numbers.
#[derive(Serialize, Deserialize)]
struct Saved {
    deposits: Vec<Deposit>,
    land: Option<Land>,
    cities: Vec<City>,
    now: u64,
    events: u64,
    claims: Vec<Claim>,
    seq: u64,
    start: i64,
    seed: u64,
    rng: Rng,
    arrived: i64,
    strays: Strays,
    /// Missing in worlds from before there were any. They get theirs when they are opened.
    #[serde(default)]
    seeps: Option<Vec<Pos>>,
}

impl World {
    pub fn new(cfg: Config, seed: u64, threads: usize) -> Self {
        Self::on_land(cfg, seed, threads, None)
    }

    /// A world where only the given parts are dry.
    pub fn on_land(cfg: Config, seed: u64, threads: usize, land: Option<Land>) -> Self {
        let land = land.filter(|l| l.dry.contains(&true));
        let mut cfg = cfg;
        if let Some(l) = &land {
            // Keep clay as common on land as on an all-dry map.
            let dry = l.dry.iter().filter(|d| **d).count();
            cfg.world.deposits = (cfg.world.deposits * dry / l.dry.len()).max(1);
        }
        let mut rng = Rng::new(seed, u64::MAX);
        let w = cfg.world.clone();
        let probe = Map::new(cfg.clone(), Vec::new(), land.clone());
        let deposits: Vec<Deposit> = (0..w.deposits)
            .map(|_| {
                let u = rng.below(1001);
                let blocks = w.deposit_min_blocks
                    + (w.deposit_max_blocks - w.deposit_min_blocks) * u * u * u / 1_000_000_000;
                let mut pos = (rng.below(w.size), rng.below(w.size));
                while !probe.is_land(pos) {
                    pos = (rng.below(w.size), rng.below(w.size));
                }
                Deposit { pos, pieces: blocks * 64, danger: rng.below(101) }
            })
            .collect();
        let mut map = Map::new(cfg, deposits, land);
        map.seeps = crate::doors::seeps(&map, seed);
        let claims = map.deposits.iter().map(|d| Claim { owner: NOBODY, ground: d.pieces }).collect();
        let pool = pool(threads);
        let mut w = World {
            map, cities: Vec::new(), now: 0, events: 0, claims, seq: 0, start: 0, pool,
            parallel_events: PARALLEL_EVENTS, last_step: 0, seed, rng, arrived: 0, strays: Strays::default(), news: None,
        };
        w.starting_camps();
        w.start = w.ledger().implied_start();
        w
    }

    /// Established cities of 100 soldiers with plenty to do, for timing.
    pub fn stress(mut cfg: Config, seed: u64, soldiers: usize, threads: usize) -> Self {
        cfg.world.window_ticks = 1; // the game will step every tick
        cfg.world.starting_camps = soldiers.div_ceil(100);
        cfg.world.max_camps = cfg.world.starting_camps;
        // A full set of strays to move about, but none who change the count.
        cfg.strays.packs_per_day = 1000;
        cfg.strays.fight_percent = 0;
        cfg.strays.found_percent = 0;
        cfg.world.explored_start = cfg.world.size / 2;
        cfg.world.camp_spacing = 0;
        cfg.world.camp_soldiers = 100;
        cfg.world.starter_pieces = 1_000_000;
        cfg.stages.max_population = 100; // already full, so no births
        cfg.districts.full_percent = 1000;
        cfg.stages.storage_blocks = [i64::MAX / 1024; 5]; // room to multiply
        cfg.predators.trip_ppm = 0;
        cfg.predators.per_100_blocks_ppm = 0;
        cfg.predators.night_percent = [0; 5];
        for f in &mut cfg.factions {
            f.raid_percent = 0;
        }
        let mut w = Self::new(cfg, seed, threads);
        for c in &mut w.cities {
            c.make_stress_city();
        }
        w.start = w.ledger().implied_start();
        w
    }

    /// The whole world as text, for the game's own save files.
    pub fn save(&self) -> Result<Vec<u8>, String> {
        #[derive(Serialize)]
        struct Ref<'a> {
            deposits: &'a [Deposit],
            land: &'a Option<Land>,
            cities: &'a [City],
            now: u64,
            events: u64,
            claims: &'a [Claim],
            seq: u64,
            start: i64,
            seed: u64,
            rng: &'a Rng,
            arrived: i64,
            strays: &'a Strays,
            seeps: &'a [Pos],
        }
        serde_json::to_vec(&Ref {
            deposits: &self.map.deposits, land: &self.map.land, cities: &self.cities, now: self.now,
            events: self.events, claims: &self.claims, seq: self.seq, start: self.start, seed: self.seed,
            rng: &self.rng, arrived: self.arrived, strays: &self.strays, seeps: &self.map.seeps,
        }).map_err(|e| e.to_string())
    }

    pub fn load(cfg: Config, bytes: &[u8], threads: usize) -> Result<Self, String> {
        let s: Saved = serde_json::from_slice(bytes).map_err(|e| e.to_string())?;
        if s.claims.len() != s.deposits.len() || s.cities.iter().any(|c| c.faction >= cfg.factions.len()) {
            return Err("the saved cities do not match this version".into());
        }
        let mut map = Map::new(cfg, s.deposits, s.land);
        map.seeps = s.seeps.unwrap_or_else(|| crate::doors::seeps(&map, s.seed));
        Ok(World {
            map, cities: s.cities, now: s.now, events: s.events, claims: s.claims,
            seq: s.seq, start: s.start, pool: pool(threads), parallel_events: PARALLEL_EVENTS, last_step: 0,
            seed: s.seed, rng: s.rng, arrived: s.arrived, strays: s.strays, news: None,
        })
    }

    pub(crate) fn add_deposit(&mut self, pos: Pos, pieces: i64) -> u32 {
        let id = self.map.deposits.len() as u32;
        self.map.deposits.push(Deposit { pos, pieces, danger: 20 });
        let cell = (pos.0 / CELL + pos.1 / CELL * self.map.side) as usize;
        self.map.grid[cell].push(id);
        self.claims.push(Claim { owner: NOBODY, ground: pieces });
        id
    }

    pub(crate) fn note(&mut self, n: News) {
        if let Some(news) = &mut self.news {
            news.push(n);
        }
    }

    /// Clay still in the ground at a deposit, and who works it.
    pub fn deposit_left(&self, dep: u32) -> (i64, Option<u32>) {
        let c = &self.claims[dep as usize];
        if c.owner == NOBODY {
            return (c.ground, None);
        }
        (c.ground + self.cities[c.owner as usize].ground_at(dep), Some(c.owner))
    }

    /// Clay came back into ground that nobody works.
    pub(crate) fn add_ground(&mut self, dep: u32, pieces: i64) {
        self.claims[dep as usize].ground += pieces;
    }

    /// A giant dug up clay. Returns how much was really there.
    pub(crate) fn take_ground(&mut self, dep: u32, pieces: i64) -> i64 {
        let owner = self.claims[dep as usize].owner;
        let c = &mut self.claims[dep as usize];
        let free = pieces.min(c.ground);
        c.ground -= free;
        let mut got = free;
        if owner != NOBODY {
            got += self.cities[owner as usize].lose_ground(dep, pieces - free);
        }
        self.arrived -= got;
        got
    }

    pub fn deposit_count(&self) -> usize {
        self.map.deposits.len()
    }

    pub fn starting_clay(&self) -> i64 {
        self.start
    }

    pub fn run_until(&mut self, end: u64) {
        let window = self.map.cfg.world.window_ticks;
        while self.now < end {
            // Skip straight to the next window in which anything happens.
            let next = self.cities.iter().filter_map(City::next_event).min().unwrap_or(u64::MAX).min(self.strays.next_at);
            let start = (next / window * window).max(self.now);
            if start >= end {
                self.now = end;
                break;
            }
            self.now = start;
            self.step();
        }
    }

    /// Runs one window. Cities only touch their own state here, then their
    /// messages are handled one by one in a fixed order.
    pub fn step(&mut self) {
        let end = self.now + self.map.cfg.world.window_ticks;
        if self.strays.next_at < end {
            self.step_strays();
        }
        let map = &self.map;
        let due = |c: &City| c.next_event().is_some_and(|t| t < end);
        match &self.pool {
            Some(pool) if self.last_step >= self.parallel_events => {
                let cities = &mut self.cities;
                pool.install(|| cities.par_iter_mut().filter(|c| due(c)).for_each(|c| c.run(map, end)));
            }
            _ => self.cities.iter_mut().filter(|c| due(c)).for_each(|c| c.run(map, end)),
        }
        self.now = end;
        self.deliver();
    }

    pub(crate) fn deliver(&mut self) {
        let mut mail: Vec<(u64, u32, Msg)> = Vec::new();
        let before = self.events;
        for c in &mut self.cities {
            self.events += std::mem::take(&mut c.handled);
            match &mut self.news {
                Some(news) => news.append(&mut c.news),
                None => c.news.clear(),
            }
            let id = c.id;
            mail.extend(c.outbox.drain(..).map(|(at, m)| (at, id, m)));
        }
        self.last_step = self.events - before;
        // Stable sort: earliest first, then city number, then sending order.
        mail.sort_by_key(|m| (m.0, m.1));
        let mut booked = Vec::new();
        for (at, from, msg) in mail {
            match msg {
                Msg::Claim(dep) => {
                    let c = &mut self.claims[dep as usize];
                    let reply = if c.owner != NOBODY && c.owner != from {
                        let owner = &self.cities[c.owner as usize];
                        Kind::Contested { dep, owner: c.owner, faction: owner.faction, friend: owner.friends_with(&self.cities[from as usize]) }
                    } else if c.ground == 0 {
                        Kind::Empty { dep }
                    } else {
                        c.owner = from;
                        Kind::Claimed { dep, pieces: std::mem::take(&mut c.ground) }
                    };
                    self.post(from, self.now, reply);
                }
                Msg::Scoop { dep, pieces } => {
                    let c = &mut self.claims[dep as usize];
                    // Someone who claims it is told how much is left, so never take from under them.
                    let load = if c.owner == NOBODY { pieces.min(c.ground) } else { 0 };
                    c.ground -= load;
                    self.post(from, self.now, Kind::Scooped { dep, pieces: load });
                }
                Msg::Release { dep, pieces } => {
                    let c = &mut self.claims[dep as usize];
                    c.ground += pieces;
                    if c.owner == from {
                        c.owner = NOBODY;
                    }
                }
                Msg::Rival { reach } => {
                    let (a, cfg) = (&self.cities[from as usize], &self.map.cfg);
                    let might = a.might_away(cfg);
                    let ambition = self.ambitious(from);
                    let courage = cfg.settings.courage(if ambition { cfg.empires.courage_percent } else { cfg.campaigns.courage_percent });
                    // The most to gain for the least walk and risk, from someone
                    // they can beat. Mere camps are beneath them, and a poor city is only
                    // worth it to someone with a grudge.
                    let best = self.cities.iter()
                        .filter(|c| c.stage > 0 && c.collapsed_at.is_none() && distance(a.pos, c.pos) <= reach)
                        .filter(|c| !a.friends_with(c) && !a.truce_with(c.id, self.now))
                        .filter_map(|c| {
                            let mut home = c.might_home(cfg);
                            // Only worth asking about if they could beat it alone.
                            if might * 100 >= home * courage {
                                home += self.help_for(c.id, from);
                            }
                            if might * 100 < home * courage {
                                return None;
                            }
                            let grudge = a.resents(c.id, cfg, self.now);
                            let prize = c.prize() * if grudge { 2 } else { 1 };
                            (grudge || ambition || a.needs_clay() || prize >= cfg.campaigns.prize_blocks * crate::BLOCK)
                                .then_some((prize * 100_000 / ((distance(a.pos, c.pos) + 500) * (home + 20)), std::cmp::Reverse(c.id), if ambition { c.way_there()? } else { c.best_deposit()? }, grudge))
                        }).max();
                    if let Some((_, std::cmp::Reverse(owner), dep, grudge)) = best {
                        let reason = if ambition && !self.cities[owner as usize].works(dep) { Reason::Ambition } else if a.needs_clay() { Reason::Clay } else if grudge { Reason::Grudge } else if ambition { Reason::Ambition } else { Reason::Riches };
                        let room = self.room_to_rule(from) > 0;
                        self.post(from, self.now, Kind::Rival { owner, dep, reason, room });
                    }
                }
                Msg::Scout { to } => {
                    let (a, b) = (&self.cities[from as usize], &self.cities[to as usize]);
                    let gone = b.collapsed_at.is_some() || a.friends_with(b);
                    let home = b.might_home(&self.map.cfg) + self.help_for(to, from);
                    let report = Report { of: to, might: home, foe: b.looks(&self.map.cfg), dep: if a.wants_to_rule() { b.way_there() } else { b.best_deposit() }.filter(|_| !gone) };
                    self.post(from, self.now, Kind::Scouted(report));
                    self.seen_scouting(from, to, home);
                }
                Msg::Bow { to } => self.bow(from, to),
                Msg::Free => self.fall(from),
                Msg::Homage => self.homage(from),
                Msg::Pit => self.pit_day(from),
                Msg::Ally { reach } => self.build_on(from, reach),
                Msg::Refuge { reach } => {
                    let a = &self.cities[from as usize];
                    let cfg = &self.map.cfg;
                    // The nearest friend who is doing well and has beds for all.
                    let best = self.cities.iter()
                        .filter(|c| c.id != from && a.friends_with(c) && c.collapsed_at.is_none())
                        .map(|c| (distance(a.pos, c.pos), c.id)).filter(|c| c.0 <= reach)
                        .filter(|c| self.cities[c.1 as usize].has_room(cfg, a.population())).min();
                    if let Some((_, to)) = best {
                        let pos = self.cities[to as usize].pos;
                        self.post(from, self.now, Kind::Refuge { to, pos });
                    }
                }
                Msg::Gather => {
                    if let Some(to) = self.town_to_join(from) {
                        let pos = self.cities[to as usize].pos;
                        self.post(from, self.now, Kind::Refuge { to, pos });
                    }
                }
                Msg::Merge { to } => {
                    let (a, b) = (&self.cities[from as usize], &self.cities[to as usize]);
                    if b.has_room(&self.map.cfg, a.population()) && distance(a.pos, b.pos) <= self.map.cfg.status.camp_gap + 3
                        && let Some(guests) = self.cities[from as usize].merge()
                    {
                        self.post(to, self.now, Kind::Refugees(Box::new(guests)));
                    }
                }
                Msg::Envoy { to } => {
                    let (a, b) = (&self.cities[from as usize], &self.cities[to as usize]);
                    if b.collapsed_at.is_none() && !a.friends_with(b) {
                        let pos = b.pos;
                        self.post(from, self.now, Kind::Talk { to, pos, gift: 0 });
                    }
                }
                Msg::Yield { by, who, roll } => {
                    if self.cities[from as usize].collapsed_at.is_some() {
                        continue;
                    }
                    if self.cities[by as usize].collapsed_at.is_some() {
                        self.cities[from as usize].wall_gone(&self.map.cfg, who);
                        continue;
                    }
                    let (a, cfg) = (&self.cities[from as usize], &self.map.cfg);
                    let n = a.boxed_in(who);
                    let owner = &self.cities[by as usize];
                    // The city whose wall it is, or else the nearest of its friends with beds for them.
                    let host = self.cities.iter().filter(|c| c.friends_with(owner) && c.id != from && c.can_hold(cfg, n))
                        .map(|c| (c.id != by, distance(a.pos, c.pos), c.id)).min().map(|h| h.2);
                    let joining = host.filter(|&h| n > 0 && roll < a.would_join(cfg, &self.cities[h as usize]));
                    let guests = self.cities[from as usize].part(cfg, by, who, joining.is_some());
                    if let (Some(to), Some(guests)) = (joining, guests) {
                        self.post(to, self.now, Kind::Refugees(Box::new(guests)));
                    }
                }
                Msg::Lone => {
                    if let Some(m) = self.mark(from) {
                        self.post(from, self.now, Kind::Lone(m));
                    }
                }
                Msg::March { to, lands } => self.alarm(from, to, lands),
                Msg::Trade => {
                    if let Some((to, offer)) = trade::best_deal(&self.cities, &self.map.cfg, from, self.now, &booked) {
                        booked.push((from, to, offer));
                        let (pos, tolls) = (self.cities[to as usize].pos, self.tolls(from, to));
                        self.post(from, self.now, Kind::Deal { to, pos, offer, tolls });
                    }
                }
                Msg::Rob => {
                    if let Some((whose, prey, spot, at)) = trade::best_ambush(&self.cities, &self.map.cfg, from, None, self.now) {
                        self.post(from, self.now, Kind::Prey { whose, prey, spot, at });
                    }
                }
                Msg::Write => {
                    if let Some((to, topic)) = letters::subject(self, from, false) {
                        let pos = self.cities[to as usize].pos;
                        self.post(from, self.now, Kind::Write { to, pos, topic });
                    }
                }
                Msg::Foray => {
                    if let Some((whose, post, pos)) = outpost::best_prey(&self.cities, &self.map.cfg, from, None, self.now) {
                        self.post(from, self.now, Kind::Prowl { whose, post, pos });
                    }
                }
                Msg::Aid => {
                    if let Some((to, pos, need)) = supply::neediest(&self.cities, &self.map.cfg, from) {
                        self.post(from, self.now, Kind::Help { to, pos, need });
                    }
                }
                Msg::Rally { to, at } => self.rally(to, from, at),
                Msg::Transfer { dep, to } => self.claims[dep as usize].owner = to,
                Msg::Stray { members, stock } => {
                    let pos = self.cities[from as usize].pos;
                    let patience = self.map.cfg.strays.patience_steps;
                    self.strays.totals.turned_out += members;
                    self.strays.add(pos, members, stock, patience, from);
                }
                Msg::Legion { fell, baked } => {
                    let t = &mut self.strays.legion.totals;
                    t.fell += fell;
                    t.baked += baked;
                    t.broken += (baked == 0) as i64;
                }
                Msg::Send { to, kind } => self.post(to, at.max(self.now), kind),
            }
        }
        // Whoever left their home just now gave up their clay too, and what is
        // still in the mail would not be saved.
        if self.cities.iter().any(|c| !c.outbox.is_empty()) {
            let step = self.last_step;
            self.deliver();
            self.last_step += step;
        }
    }

    /// Cities that answer to this one.
    pub fn vassals(&self, of: u32) -> impl Iterator<Item = &City> {
        self.cities.iter().filter(move |c| c.overlord == Some(of))
    }

    /// The nearest clay nobody works, given to this city.
    pub(crate) fn hand_over(&mut self, city: usize, reach: i64) -> bool {
        let pos = self.cities[city].pos;
        let mut best: Option<(i64, u32)> = None;
        self.map.deposits_near(pos, reach, |d| {
            let c = &self.claims[d as usize];
            if c.owner == NOBODY && c.ground > 0 {
                let near = (distance(pos, self.map.deposits[d as usize].pos), d);
                best = Some(best.map_or(near, |b| b.min(near)));
            }
        });
        let Some((_, dep)) = best else { return false };
        let c = &mut self.claims[dep as usize];
        c.owner = city as u32;
        let ground = std::mem::take(&mut c.ground);
        self.cities[city].take_over(&self.map, dep, ground);
        true
    }

    pub(crate) fn unclaimed(&self, dep: u32) -> i64 {
        let c = &self.claims[dep as usize];
        if c.owner == NOBODY { c.ground } else { 0 }
    }

    pub(crate) fn post(&mut self, to: u32, at: u64, kind: Kind) {
        self.seq += 1;
        self.cities[to as usize].receive(Event { at, src: NOBODY, seq: self.seq, kind });
    }

    pub fn population(&self) -> i64 {
        self.cities.iter().map(|c| c.population()).sum()
    }

    pub fn ledger(&self) -> Ledger {
        let mut l = Ledger { ground: self.claims.iter().map(|c| c.ground).sum(), arrived: self.arrived,
            strays: self.strays.clay(self.map.cfg.clay.soldier_pieces), used_fallen: self.strays.used, ..Default::default() };
        for c in &self.cities {
            c.add_to_ledger(&self.map.cfg, &mut l);
        }
        l
    }

    /// Fingerprint of the full state, to compare runs.
    pub fn fingerprint(&self) -> u64 {
        let mut h = 0xcbf2_9ce4_8422_2325u64;
        let mut add = |v: i64| h = (h ^ v as u64).wrapping_mul(0x0100_0000_01b3).rotate_left(23);
        add(self.now as i64);
        add(self.events as i64);
        for b in &self.strays.bands {
            for v in [b.pos.0, b.pos.1, b.members, b.stock, b.patience] {
                add(v);
            }
        }
        for p in &self.strays.legion.parties {
            for v in [p.pos.0, p.pos.1, p.soldiers, p.to as i64] {
                add(v);
            }
        }
        for c in &self.claims {
            add(c.owner as i64);
            add(c.ground);
        }
        for c in &self.cities {
            c.feed(&mut add);
        }
        h
    }
}
