//! Clay giants: soldiers grown huge at great cost. The code calls them golems,
//! because everywhere else a "giant" is a player.
//!
//! A golem counts for as many soldiers as its `strength`, both in the odds and
//! in how much it can take. It has one health bar, and dies when that is empty.
//!
//! The avatar is the last of them: as tall as a player, shaped in public over
//! many days, from clay and diamonds. Only a great city can make one. It looks
//! like the player the city knows best, if it knows anyone well.
use super::*;

pub const KINDS: usize = 3;
pub const BRUTE: usize = 0;
pub const GOLEM: usize = 1;
pub const AVATAR: usize = 2;
/// Eight blocks tall. Only an empire makes one (`colossus.rs`), so it is not among the `KINDS`.
pub const COLOSSUS: usize = 3;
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
    #[serde(default)]
    pub heart: Option<Heart>,
}

impl Golem {
    fn new(cfg: &Config, id: u32, kind: usize) -> Self {
        Golem { id, kind, health: cfg.golem_health(kind), clay: cfg.golem_cost(kind), engaged: 0, heart: None }
    }
    /// Clay left lying where it falls. The rest is lost.
    pub fn remains(&self) -> i64 {
        self.clay / 2
    }
    /// How many soldiers it is worth in its present state.
    pub(super) fn units(&self, cfg: &Config) -> i64 {
        let (max, strength) = (cfg.golem_health(self.kind), cfg.golem_strength(self.kind));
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
#[derive(Default)]
pub(crate) struct Force {
    pub soldiers: i64,
    pub golems: Vec<Golem>,
    /// Lying on the field, out of fallen golems.
    pub hearts: Vec<Heart>,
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
                let (max, strength) = (cfg.golem_health(g.kind), cfg.golem_strength(g.kind));
                g.health -= (max + strength - 1) / strength;
                let dead = (g.health <= 0).then(|| self.golems.remove(i));
                self.hearts.extend(dead.and_then(|g| g.heart));
                return (false, dead);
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

    /// Once a day. Nobody finishes one that may not be, and all that went into it goes back.
    pub(super) fn leave_unshaped(&mut self, cfg: &Config) {
        if let Some(m) = self.moulding.take_if(|m| !cfg.settings.shapes(m.kind)) {
            self.stock += m.clay;
            self.gems += if m.kind == AVATAR { cfg.golems.gems } else { 0 };
        }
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
            cfg.settings.shapes(*k) && self.stage >= g.stage[*k]
                && (*k != AVATAR || self.may_shape_avatar(cfg))
                && self.golems.iter().filter(|x| x.kind == *k).count() < g.most[*k]
                && self.stock >= clay + self.reserve(cfg)
                && self.prospects(cfg, days) - clay >= self.upkeep(cfg, self.pop, days)
        };
        if let Some(kind) = (0..KINDS).rev().find(fit) {
            self.shape(cfg, kind);
        }
    }

    fn shape(&mut self, cfg: &Config, kind: usize) {
        let g = &cfg.golems;
        let (clay, until) = (g.cost(kind), self.now + g.days[kind] * cfg.world.day_ticks);
        self.stock -= clay;
        if kind == AVATAR {
            self.gems -= g.gems;
            self.likeness = self.most_regarded(cfg);
            self.news.push(News::Shaping { city: self.id, like: self.likeness.clone() });
        }
        self.moulding = Some(Moulding { kind, clay, since: self.now, until });
        self.at(until, Kind::Moulded);
    }

    /// The player whom they like or hate the most, if anyone much.
    fn most_regarded(&self, cfg: &Config) -> Option<String> {
        self.relations.iter().filter(|r| r.trust.abs() >= cfg.golems.avatar_known_trust)
            .max_by_key(|r| r.trust.abs()).map(|r| r.player.clone())
    }

    pub fn avatar(&self) -> Option<&Golem> {
        self.golems.iter().find(|g| g.kind == AVATAR)
    }

    fn may_shape_avatar(&self, cfg: &Config) -> bool {
        self.lone.to.is_none() && self.at_altar(cfg) && self.gems >= cfg.golems.gems && self.now >= self.avatar_after && !self.raising_wonder()
    }

    /// Once a day. A great city that wants an avatar comes across a diamond
    /// now and then.
    pub(super) fn avatar_day(&mut self, cfg: &Config) {
        let g = &cfg.golems;
        let making = self.moulding.is_some_and(|m| m.kind == AVATAR);
        if cfg.settings.avatars && self.avatar().is_none() && self.lone.to.is_none() && !making && self.away == 0 && self.districts >= cfg.districts.great
            && self.gems < g.gems && self.rng.below((g.gem_days / cfg.altars.gem_haste).max(1)) == 0
        {
            self.gems += 1;
        }
    }

    /// Raiders who win knock an unfinished avatar about.
    pub(super) fn spoil_avatar(&mut self, cfg: &Config) {
        let set_back = cfg.golems.days[AVATAR] * cfg.world.day_ticks / 4;
        let now = self.now;
        if let Some(m) = self.moulding.as_mut().filter(|m| m.kind == AVATAR) {
            let lost = set_back.min(now - m.since);
            m.since += lost;
            m.until += lost;
            let until = m.until;
            self.at(until, Kind::Moulded);
        }
    }

    pub(super) fn lost_avatar(&mut self, cfg: &Config) {
        self.avatar_after = self.now + cfg.golems.avatar_rest_days * cfg.world.day_ticks;
        self.news.push(News::AvatarFell { city: self.id });
    }

    /// Starts on an avatar at once, with everything it takes. Returns the clay it brought.
    pub(crate) fn begin_avatar(&mut self, cfg: &Config) -> i64 {
        if self.marching || self.pop == 0 || self.moulding.is_some() || self.lone.to.is_some() {
            return 0;
        }
        self.gems += cfg.golems.gems;
        self.stock += cfg.golems.cost(AVATAR);
        self.shape(cfg, AVATAR);
        cfg.golems.cost(AVATAR)
    }

    /// Diamonds given, or left over from a raid.
    pub(crate) fn hoard(&mut self, gems: i64) {
        self.gems = (self.gems + gems).clamp(0, 640);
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
        if g.kind == AVATAR {
            self.totals.avatars += 1;
            self.first_avatar_at.get_or_insert(self.now);
        }
        self.totals.colossi += (g.kind == COLOSSUS) as u32;
        self.news.push(News::Golem { city: self.id, golem: g.kind });
        self.golems.push(g);
    }

    /// Fresh clay is pressed into the cracks, once a day.
    pub(super) fn mend_golems(&mut self, cfg: &Config) {
        let g = &cfg.golems;
        let mut spare = self.stock - self.reserve(cfg);
        for x in &mut self.golems {
            let max = cfg.golem_health(x.kind);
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

    pub(super) fn fit(&self, cfg: &Config, g: &Golem) -> bool {
        g.engaged <= self.now && g.health * 2 >= cfg.golem_health(g.kind)
    }

    pub(super) fn fit_to_march(&self, cfg: &Config, g: &Golem) -> bool {
        g.kind != COLOSSUS && self.fit(cfg, g)
    }

    /// Villages and up look for a reason to go to war. Nobody pays for a golem
    /// to keep the peace, so a city with one to spare looks more often. Some
    /// factions are worse than others.
    pub(super) fn consider_war(&mut self, cfg: &Config) {
        let w = &cfg.war;
        let ready = self.stage >= VILLAGE && self.pop >= w.min_population && self.war_target.is_none() && self.campaign.is_none()
            && self.away == 0 && self.hungry_days == 0 && self.now >= self.raid_ready_at;
        if !ready {
            return;
        }
        let golem = self.plan == Plan::Grow && self.golems.iter().any(|g| self.fit_to_march(cfg, g));
        let percent = w.quarrel_percent + if golem { cfg.golems.war_percent } else { 0 };
        if self.rng.below(10_000) < percent * cfg.factions[self.faction].raid_percent * cfg.settings.wars / 100 {
            let reach = w.quarrel_reach.max(self.reach(cfg));
            self.send(Msg::Rival { reach });
        }
    }

    /// Those fit for a long walk leave with the raiders.
    pub(super) fn march_golems(&mut self, cfg: &Config, lead: bool) -> Vec<Golem> {
        let (go, stay) = std::mem::take(&mut self.golems).into_iter().partition(|g| self.fit_to_march(cfg, g) || lead && self.fit_to_lead(cfg, g));
        self.golems = stay;
        self.colossus_out = go.iter().any(|g: &Golem| g.kind == COLOSSUS);
        self.totals.colossi_led += self.colossus_out as u32;
        self.avatar_out = go.iter().any(|g: &Golem| g.kind == AVATAR);
        go
    }

    /// It gets up out of its pit, with this in its chest.
    pub(super) fn rise_from_pit(&mut self, cfg: &Config, clay: i64, heart: Option<Heart>) {
        self.arise(Golem { clay, heart, ..Golem::new(cfg, self.next_golem, COLOSSUS) });
    }

    /// Books the death of a golem. Returns the clay left behind.
    pub(super) fn mourn(&mut self, g: Golem) -> i64 {
        if g.kind == COLOSSUS {
            self.totals.colossi_fallen += 1;
        }
        self.totals.golems_fallen += 1;
        self.totals.avatars_fallen += (g.kind == AVATAR) as u32;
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
    pub(crate) fn fell(&mut self, cfg: &Config, id: u32) -> i64 {
        let Some(i) = self.golems.iter().position(|g| g.id == id) else { return 0 };
        let g = self.golems.remove(i);
        if g.kind == AVATAR {
            self.lost_avatar(cfg);
        }
        self.lost_colossus(&g);
        self.mourn(g)
    }

    /// A finished golem from nowhere. Returns the clay it brought.
    pub(crate) fn grant(&mut self, cfg: &Config, kind: usize) -> i64 {
        let g = Golem::new(cfg, self.next_golem, kind);
        if kind == AVATAR {
            self.likeness = self.most_regarded(cfg);
        }
        self.arise(g);
        g.clay
    }
}
