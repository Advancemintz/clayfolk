//! Clay giants: soldiers grown huge at great cost. The code calls them golems,
//! because everywhere else a "giant" is a player.
//!
//! A golem counts for as many soldiers as its `strength`, both in the odds and
//! in how much it can take. It has one health bar, and dies when that is empty.
use super::*;

pub const KINDS: usize = 2;
pub const BRUTE: usize = 0;
pub const GOLEM: usize = 1;
/// How much likelier a golem is to be hit than soldiers of the same worth.
const FRONT: i64 = 3;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Golem {
    /// Never used twice in one city.
    pub id: u32,
    pub kind: usize,
    pub health: i64,
    /// Clay in its body, whatever the price is now.
    pub clay: i64,
    /// Busy with a player until this tick, so not free to go raiding.
    #[serde(default)]
    pub engaged: u64,
}

impl Golem {
    fn new(cfg: &Config, id: u32, kind: usize) -> Self {
        Golem { id, kind, health: cfg.golems.health[kind], clay: cfg.golems.cost(kind), engaged: 0 }
    }
    /// Clay left lying where it falls. The rest is lost.
    pub fn remains(&self) -> i64 {
        self.clay / 2
    }
    /// How many soldiers it is worth in its present state.
    fn units(&self, cfg: &Config) -> i64 {
        let (max, strength) = (cfg.golems.health[self.kind], cfg.golems.strength[self.kind]);
        ((self.health * strength + max - 1) / max).max(1)
    }
}

/// One being shaped. Its clay is already set aside.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Moulding {
    pub kind: usize,
    pub clay: i64,
    pub since: u64,
    pub until: u64,
}

/// One side of a battle.
pub(super) struct Force {
    pub soldiers: i64,
    pub golems: Vec<Golem>,
}

impl Force {
    pub fn units(&self, cfg: &Config) -> i64 {
        self.soldiers + self.golems.iter().map(|g| g.units(cfg)).sum::<i64>()
    }

    /// Takes one blow. True if a soldier fell, otherwise a golem was hurt, and
    /// it is handed back if that killed it.
    pub fn suffer(&mut self, cfg: &Config, rng: &mut Rng) -> (bool, Option<Golem>) {
        // No draw without golems, so ordinary battles are unchanged by them.
        // Golems stand in front, so they are hit more than their share.
        let golems = self.units(cfg) - self.soldiers;
        let mut at = if golems == 0 { 0 } else { rng.below(self.soldiers + golems * FRONT) };
        if at < self.soldiers {
            self.soldiers -= 1;
            return (true, None);
        }
        at -= self.soldiers;
        for i in 0..self.golems.len() {
            let g = &mut self.golems[i];
            let units = g.units(cfg) * FRONT;
            if at < units {
                let (max, strength) = (cfg.golems.health[g.kind], cfg.golems.strength[g.kind]);
                g.health -= (max + strength - 1) / strength;
                return (false, (g.health <= 0).then(|| self.golems.remove(i)));
            }
            at -= units;
        }
        (false, None)
    }
}

impl City {
    pub fn golems(&self) -> &[Golem] {
        &self.golems
    }
    pub fn moulding(&self) -> Option<Moulding> {
        self.moulding
    }
    pub(super) fn golem_clay(&self) -> i64 {
        self.golems.iter().map(|g| g.clay).sum::<i64>() + self.moulding.map_or(0, |m| m.clay)
    }

    /// Once a day. The biggest kind they are ready for comes first, but never
    /// at the cost of going hungry.
    pub(super) fn consider_golem(&mut self, cfg: &Config) {
        // Those away on a raid cannot be counted, so wait for them.
        if self.moulding.is_some() || self.marching || self.away > 0 || self.pop == 0 || self.hungry_days > 0 {
            return;
        }
        let g = &cfg.golems;
        let days = cfg.clay.lookahead_days[self.stage];
        let fit = |k: &usize| {
            let clay = g.cost(*k);
            self.stage >= g.stage[*k]
                && self.golems.iter().filter(|x| x.kind == *k).count() < g.most[*k]
                && self.stock >= clay + self.reserve(cfg)
                && self.prospects(cfg, days) - clay >= self.upkeep(cfg, self.pop, days)
        };
        let Some(kind) = (0..KINDS).rev().find(fit) else { return };
        let (clay, until) = (g.cost(kind), self.now + g.days[kind] * cfg.world.day_ticks);
        self.stock -= clay;
        self.moulding = Some(Moulding { kind, clay, since: self.now, until });
        self.at(until, Kind::Moulded);
    }

    pub(super) fn moulded(&mut self, cfg: &Config) {
        // One given up on leaves its event behind.
        let Some(m) = self.moulding.filter(|m| m.until == self.now) else { return };
        self.moulding = None;
        let g = Golem { clay: m.clay, ..Golem::new(cfg, self.next_golem, m.kind) };
        self.arise(g);
    }

    fn arise(&mut self, g: Golem) {
        self.next_golem += 1;
        self.totals.golems += 1;
        self.news.push(News::Golem { city: self.id, golem: g.kind });
        self.golems.push(g);
    }

    /// Fresh clay is pressed into the cracks, once a day.
    pub(super) fn mend_golems(&mut self, cfg: &Config) {
        let g = &cfg.golems;
        let mut spare = self.stock - self.reserve(cfg);
        for x in &mut self.golems {
            let max = g.health[x.kind];
            let heal = (max - x.health).min((max * g.mend_percent / 100).max(1));
            // Being mended from nothing costs half a new body.
            let price = (heal * x.clay / 2 + max - 1) / max;
            if heal > 0 && price <= spare {
                x.health += heal;
                spare -= price;
                self.stock -= price;
                self.totals.upkeep += price;
            }
        }
    }

    fn fit_to_march(&self, cfg: &Config, g: &Golem) -> bool {
        g.engaged <= self.now && g.health * 2 >= cfg.golems.health[g.kind]
    }

    /// Villages and up pick quarrels with neighbours no bigger than themselves.
    /// Nobody pays for a golem to keep the peace, so a city with one to spare
    /// does so more often and takes on anyone. Some factions are worse than others.
    pub(super) fn consider_war(&mut self, cfg: &Config) {
        let w = &cfg.war;
        let ready = self.stage >= VILLAGE && self.pop >= w.min_population && self.war_target.is_none()
            && self.away == 0 && self.hungry_days == 0 && self.now >= self.raid_ready_at;
        if !ready {
            return;
        }
        let golem = self.plan == Plan::Grow && self.golems.iter().any(|g| self.fit_to_march(cfg, g));
        let percent = w.quarrel_percent + if golem { cfg.golems.war_percent } else { 0 };
        if self.rng.below(10_000) < percent * cfg.factions[self.faction].raid_percent {
            let reach = w.quarrel_reach.max(cfg.stages.reach[self.stage]);
            self.send(Msg::Rival { reach, most: if golem { CITY } else { self.stage } });
        }
    }

    /// Those fit for a long walk leave with the raiders.
    pub(super) fn march_golems(&mut self, cfg: &Config) -> Vec<Golem> {
        let (go, stay) = std::mem::take(&mut self.golems).into_iter().partition(|g| self.fit_to_march(cfg, g));
        self.golems = stay;
        go
    }

    /// Books the death of a golem. Returns the clay left behind.
    pub(super) fn mourn(&mut self, g: Golem) -> i64 {
        self.totals.golems_fallen += 1;
        self.totals.fallen += g.clay - g.remains();
        g.remains()
    }

    // ---- What happens to them in the game ----

    pub(crate) fn engage(&mut self, id: u32, until: u64) {
        if let Some(g) = self.golems.iter_mut().find(|g| g.id == id) {
            g.engaged = g.engaged.max(until);
        }
    }

    /// Blows never heal, however late the news of them arrives.
    pub(crate) fn wound(&mut self, id: u32, health: i64) {
        if let Some(g) = self.golems.iter_mut().find(|g| g.id == id) {
            g.health = g.health.min(health.max(1));
        }
    }

    /// Killed in the game. Returns the clay left lying there.
    pub(crate) fn fell(&mut self, id: u32) -> i64 {
        let Some(i) = self.golems.iter().position(|g| g.id == id) else { return 0 };
        let g = self.golems.remove(i);
        self.mourn(g)
    }

    /// A finished golem from nowhere. Returns the clay it brought.
    pub(crate) fn grant(&mut self, cfg: &Config, kind: usize) -> i64 {
        let g = Golem::new(cfg, self.next_golem, kind);
        self.arise(g);
        g.clay
    }
}
