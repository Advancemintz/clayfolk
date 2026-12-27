//! The map, deposit claims, time steps and message delivery.
use crate::city::{City, Event, Kind, Msg};
use crate::{Config, Ledger, rng::Rng, strays::Strays};
use rayon::prelude::*;

pub type Pos = (i64, i64);
const CELL: i64 = 250;
pub(crate) const NOBODY: u32 = u32::MAX;
/// Below this many events per step, handing out work costs more than doing it.
const PARALLEL_EVENTS: u64 = 1000;

pub fn distance(a: Pos, b: Pos) -> i64 {
    let (x, y) = (a.0 - b.0, a.1 - b.1);
    (x * x + y * y).isqrt()
}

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
}

impl Map {
    fn new(cfg: Config, deposits: Vec<Deposit>) -> Self {
        let side = cfg.world.size / CELL + 1;
        let mut grid = vec![Vec::new(); (side * side) as usize];
        for (i, d) in deposits.iter().enumerate() {
            grid[(d.pos.0 / CELL + d.pos.1 / CELL * side) as usize].push(i as u32);
        }
        Map { cfg, deposits, grid, side }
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
#[derive(Clone, Copy)]
struct Claim {
    owner: u32,
    ground: i64,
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
}

impl World {
    pub fn new(cfg: Config, seed: u64, threads: usize) -> Self {
        let mut rng = Rng::new(seed, u64::MAX);
        let w = cfg.world.clone();
        let deposits: Vec<Deposit> = (0..w.deposits)
            .map(|_| {
                let u = rng.below(1001);
                let blocks = w.deposit_min_blocks
                    + (w.deposit_max_blocks - w.deposit_min_blocks) * u * u * u / 1_000_000_000;
                Deposit { pos: (rng.below(w.size), rng.below(w.size)), pieces: blocks * 64, danger: rng.below(101) }
            })
            .collect();
        let map = Map::new(cfg, deposits);
        let claims = map.deposits.iter().map(|d| Claim { owner: NOBODY, ground: d.pieces }).collect();
        let pool = (threads > 1).then(|| {
            rayon::ThreadPoolBuilder::new().num_threads(threads).build().expect("could not start worker threads")
        });
        let mut w = World {
            map, cities: Vec::new(), now: 0, events: 0, claims, seq: 0, start: 0, pool,
            parallel_events: PARALLEL_EVENTS, last_step: 0, seed, rng, arrived: 0, strays: Strays::default(),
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
        cfg.stages.storage_blocks = [i64::MAX / 128; 5];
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

    fn deliver(&mut self) {
        let mut mail: Vec<(u64, u32, Msg)> = Vec::new();
        let before = self.events;
        for c in &mut self.cities {
            self.events += std::mem::take(&mut c.handled);
            let id = c.id;
            mail.extend(c.outbox.drain(..).map(|(at, m)| (at, id, m)));
        }
        self.last_step = self.events - before;
        // Stable sort: earliest first, then city number, then sending order.
        mail.sort_by_key(|m| (m.0, m.1));
        for (at, from, msg) in mail {
            match msg {
                Msg::Claim(dep) => {
                    let c = &mut self.claims[dep as usize];
                    let reply = if c.owner != NOBODY && c.owner != from {
                        let faction = self.cities[c.owner as usize].faction;
                        Kind::Contested { dep, owner: c.owner, faction }
                    } else if c.ground == 0 {
                        Kind::Empty { dep }
                    } else {
                        c.owner = from;
                        Kind::Claimed { dep, pieces: std::mem::take(&mut c.ground) }
                    };
                    self.post(from, self.now, reply);
                }
                Msg::Release { dep, pieces } => {
                    let c = &mut self.claims[dep as usize];
                    c.ground += pieces;
                    if c.owner == from {
                        c.owner = NOBODY;
                    }
                }
                Msg::Transfer { dep, to } => self.claims[dep as usize].owner = to,
                Msg::Stray { members, stock } => {
                    let pos = self.cities[from as usize].pos;
                    let patience = self.map.cfg.strays.patience_steps;
                    self.strays.totals.turned_out += members;
                    self.strays.add(pos, members, stock, patience, from);
                }
                Msg::Send { to, kind } => self.post(to, at.max(self.now), kind),
            }
        }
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
