//! Small animals that a city tames and rides.
//!
//! What it can tame depends on what lives nearby, which the game tells it. A
//! city lays out bait, tries to break the animal in, and keeps it in a stable.
//! Every kind is good for something else, all of it in `Animals` in
//! `config.rs`. They eat clay, and run away from a city that has none.
//!
//! Mounts go to war in the army's `Kit`. Whoever wins takes some of the
//! loser's home. Animals are not made of clay, so the ledger only sees what
//! they eat.
use super::*;
use super::arms::{Arm, Mix};

pub const KINDS: usize = 9;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Animal {
    Chicken,
    Rabbit,
    Cat,
    Fox,
    Frog,
    Spider,
    Bee,
    Axolotl,
    Silverfish,
}
pub const ALL: [Animal; KINDS] = [Animal::Chicken, Animal::Rabbit, Animal::Cat, Animal::Fox, Animal::Frog, Animal::Spider, Animal::Bee, Animal::Axolotl, Animal::Silverfish];

impl Animal {
    /// Whether a faction has a way with it: brick with cats and silverfish,
    /// terracotta with rabbits and chickens, mud with frogs and spiders, and
    /// porcelain with bees and axolotls. Nobody has with foxes.
    pub fn favorite(self, faction: usize) -> bool {
        matches!((crate::config::style(faction), self), (0, Animal::Cat | Animal::Silverfish) | (1, Animal::Rabbit | Animal::Chicken) | (2, Animal::Frog | Animal::Spider) | (3, Animal::Bee | Animal::Axolotl))
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
pub struct Beast {
    pub id: u32,
    pub kind: Animal,
}

/// An animal being broken in.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
pub struct Taming {
    pub kind: Animal,
    pub since: u64,
    /// When they next find out whether it lets them ride.
    pub until: u64,
    pub tries: u32,
}

#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Stable {
    /// Those at home.
    beasts: Vec<Beast>,
    next: u32,
    taming: Option<Taming>,
    /// No new one before this.
    after: u64,
    /// What lives nearby. Empty until the game has said.
    local: Option<Vec<Animal>>,
    /// Its own luck, so that animals change nothing else by accident.
    luck: Option<Rng>,
}

fn add(list: &[Beast], of: &[i64; KINDS]) -> i64 {
    list.iter().map(|b| of[b.kind as usize]).sum()
}

/// How much better soldiers fight with these mounts among them, in percent.
/// There is no use in more mounts than riders.
pub(super) fn mounted<'a>(cfg: &Config, mounts: impl Iterator<Item = &'a Beast>, soldiers: i64) -> i64 {
    let help: i64 = mounts.take(soldiers.max(0) as usize).map(|b| cfg.animals.strength[b.kind as usize]).sum();
    100 + (help * 100 / soldiers.max(1)).min(cfg.animals.most_help_percent)
}

/// What is left of that help, in percent, when some of the other side have
/// pikes. Against enough of them it is worse than coming on foot.
pub(super) fn against_pikes(cfg: &Config, help: i64, foe: &Mix) -> i64 {
    100 + (help - 100) * (100 - foe[Arm::Pike as usize] * cfg.animals.pike_stops_percent / 100) / 100
}

/// Mounts that climb, leap, fly or dig carry some of the attackers over a wall that
/// helps this much, in percent. Returns how much better they do for it.
pub(super) fn over_the_wall(cfg: &Config, mounts: &[Beast], soldiers: i64, guard: i64) -> i64 {
    100 + guard * add(mounts, &cfg.animals.climbers).min(soldiers) / soldiers.max(1)
}

impl City {
    pub fn beasts(&self) -> &[Beast] {
        &self.stable.beasts
    }
    pub fn taming(&self) -> Option<&Taming> {
        self.stable.taming.as_ref()
    }

    /// How many it has room for.
    pub fn stalls(&self, cfg: &Config) -> usize {
        cfg.animals.stalls[self.stage] + self.districts as usize
    }

    /// Whether there are any of these to catch around here. Before the game has
    /// said, and in the simulator, every place has chickens and three others.
    pub fn lives_here(&self, kind: Animal) -> bool {
        match &self.stable.local {
            Some(l) => l.contains(&kind),
            None => {
                let (n, spot) = (kind as i64, (self.pos.0 / 200 + self.pos.1 / 200 * 7).rem_euclid(8));
                n == 0 || n - 1 == spot || n - 1 == (spot + 2) % 8 || n - 1 == (spot + 5) % 8
            }
        }
    }

    fn luck(&mut self) -> &mut Rng {
        let from = &self.rng;
        self.stable.luck.get_or_insert_with(|| Rng::new(from.clone().draw(), 6))
    }

    pub(super) fn stable_day(&mut self, cfg: &Config) {
        self.fodder(cfg);
        let a = &cfg.animals;
        // On the move, or no longer big enough: whatever they had begun is off.
        if self.marching || self.stage < VILLAGE || self.hungry_days > 0 {
            self.stable.taming = None;
            return;
        }
        let room = self.stalls(cfg).saturating_sub(self.stable.beasts.len());
        let calm = matches!(self.plan, Plan::Grow | Plan::Hold) && self.demand.is_none() && self.away == 0;
        if self.stable.taming.is_some() || self.now < self.stable.after || room == 0 || !calm || self.stock - self.reserve(cfg) < a.bait_pieces {
            return;
        }
        // Favorites first, and rather something they do not have yet.
        let odds = ALL.map(|k| {
            let have = self.stable.beasts.iter().filter(|b| b.kind == k).count() as i64;
            if self.lives_here(k) { a.liking[k as usize] * if k.favorite(self.faction) { 4 } else { 1 } / (1 + have) } else { 0 }
        });
        let all: i64 = odds.iter().sum();
        if all == 0 {
            return;
        }
        let mut pick = self.luck().below(all);
        for k in ALL {
            pick -= odds[k as usize];
            if pick < 0 {
                return self.bait(cfg, k);
            }
        }
    }

    /// Everybody in the stable gets something to eat, or walks off.
    fn fodder(&mut self, cfg: &Config) {
        let a = &cfg.animals;
        let due: i64 = self.stable.beasts.iter().map(|b| if b.kind.favorite(self.faction) { a.feed_pieces / 2 } else { a.feed_pieces }).sum();
        let paid = due.min(self.stock);
        self.stock -= paid;
        self.totals.upkeep += paid;
        if paid < due && let Some(b) = self.stable.beasts.pop() {
            self.news.push(News::Bolted { city: self.id, animal: b.kind, tame: true, hurt: false });
        }
    }

    /// Starts on a new one, or tries the same one again.
    fn bait(&mut self, cfg: &Config, kind: Animal) {
        let a = &cfg.animals;
        let paid = a.bait_pieces.min(self.stock);
        self.stock -= paid;
        self.totals.upkeep += paid;
        self.start_taming(cfg, kind, 0);
        self.news.push(News::Taming { city: self.id, animal: kind });
    }

    fn start_taming(&mut self, cfg: &Config, kind: Animal, tries: u32) {
        let until = self.now + cfg.animals.tame_ticks;
        self.stable.taming = Some(Taming { kind, since: self.now, until, tries });
        self.at(until, Kind::Broken);
    }

    /// Someone gets on, and it lets them or throws them off.
    pub(super) fn broken(&mut self, cfg: &Config) {
        let a = &cfg.animals;
        let Some(t) = self.stable.taming.filter(|t| t.until == self.now) else { return };
        self.stable.taming = None;
        if self.marching || self.pop == 0 {
            return;
        }
        let favorite = t.kind.favorite(self.faction);
        if self.luck().percent(a.chance[t.kind as usize] + if favorite { a.favorite_percent } else { 0 }) {
            self.lead_in(t.kind);
            self.totals.tamed += 1;
            self.stable.after = self.now + a.wait_days * cfg.world.day_ticks;
            self.news.push(News::Tamed { city: self.id, animal: t.kind, gift: false });
            return;
        }
        let hurt = !favorite && self.pop > cfg.war.min_population && self.luck().percent(a.hurt_percent);
        if hurt {
            self.remove_random();
            self.stock += cfg.clay.fallen_pieces;
            self.totals.fallen += cfg.clay.soldier_pieces - cfg.clay.fallen_pieces;
        }
        if t.tries + 1 < a.tries {
            self.start_taming(cfg, t.kind, t.tries + 1);
        } else {
            self.stable.after = self.now + a.wait_days * cfg.world.day_ticks;
        }
        self.news.push(News::Bolted { city: self.id, animal: t.kind, tame: false, hurt });
    }

    fn lead_in(&mut self, kind: Animal) {
        self.stable.beasts.push(Beast { id: self.stable.next, kind });
        self.stable.next += 1;
    }

    // ---- What they are good for ----

    /// How likely someone is to be eaten, in percent of what it would be with
    /// nobody riding around the place.
    pub(super) fn guarded(&self, cfg: &Config) -> i64 {
        100 - add(&self.stable.beasts, &cfg.animals.guard_percent).min(cfg.animals.most_guard_percent)
    }

    /// The time a scout's trip takes, in percent. There may be a rabbit free.
    pub(super) fn scout_time(&self, cfg: &Config) -> i64 {
        let fast = self.stable.beasts.iter().filter(|b| b.kind == Animal::Rabbit).count() as i64;
        if self.jobs[Job::Scout as usize] < fast { cfg.animals.scout_percent } else { 100 }
    }

    /// How fast they dig, in percent. Axolotls go down where it is wet, and
    /// silverfish know their way through the ground.
    pub(super) fn digging(&self, cfg: &Config) -> i64 {
        100 + add(&self.stable.beasts, &cfg.animals.dig_percent).min(cfg.animals.most_dig_percent)
    }

    /// How well it fights at home for having mounts, in percent.
    pub(super) fn cavalry(&self, cfg: &Config) -> i64 {
        mounted(cfg, self.stable.beasts.iter(), self.defenders(cfg))
    }

    /// Those worth taking to war, out of the stable.
    pub(super) fn saddle(&mut self, cfg: &Config, party: i64) -> Vec<Beast> {
        let (mut go, mut stay) = (Vec::new(), Vec::new());
        for b in std::mem::take(&mut self.stable.beasts) {
            if cfg.animals.strength[b.kind as usize] > 0 && (go.len() as i64) < party { go.push(b) } else { stay.push(b) }
        }
        self.stable.beasts = stay;
        go
    }

    /// Back from a war, some of them perhaps new to the place.
    pub(super) fn unsaddle(&mut self, cfg: &Config, mounts: Vec<Beast>) {
        for b in mounts {
            if self.stable.beasts.len() < self.stalls(cfg) {
                self.lead_in(b.kind);
            }
        }
    }

    /// After a fight here. A mount that loses its rider runs off, on both
    /// sides, and if the raiders won they take some of the rest. Returns the
    /// clay that foxes got away with.
    pub(super) fn after_fight(&mut self, cfg: &Config, from: u32, mounts: &mut Vec<Beast>, (left, came): (i64, i64), (now, before): (i64, i64), lost: bool) -> i64 {
        let share = |n: usize, left: i64, of: i64| (n as i64 * left.clamp(0, of.max(1)) + of.max(1) - 1) / of.max(1);
        mounts.truncate(share(mounts.len(), left, came) as usize);
        // At home only some of them are ridden, so fewer are lost.
        let keep = share(self.stable.beasts.len(), now + before, 2 * before);
        self.stable.beasts.truncate(keep as usize);
        if !lost || left == 0 {
            return 0;
        }
        let sly = self.stock.min(add(mounts, &cfg.animals.loot_pieces));
        self.stock -= sly;
        let take = self.stable.beasts.len() * cfg.animals.capture_percent as usize / 100;
        if take > 0 {
            let caught = self.stable.beasts.split_off(self.stable.beasts.len() - take);
            self.news.push(News::Rustled { city: self.id, by: from, animals: caught.iter().map(|b| b.kind).collect() });
            mounts.extend(caught);
        }
        sly
    }

    // ---- What happens in the game ----

    /// What the game has seen living around here.
    pub(crate) fn fauna(&mut self, kinds: Vec<Animal>) {
        self.stable.local = Some(kinds);
    }

    /// Someone brought them a tame one, or it is for trying things out.
    /// Returns whether there was room for it.
    pub(crate) fn stall(&mut self, cfg: &Config, kind: Animal) -> bool {
        let room = !self.marching && self.pop > 0 && self.stable.beasts.len() < self.stalls(cfg);
        if room {
            self.lead_in(kind);
            self.news.push(News::Tamed { city: self.id, animal: kind, gift: true });
        }
        room
    }

    /// For trying things out: they start on one now.
    pub(crate) fn try_taming(&mut self, cfg: &Config, kind: Animal) {
        if !self.marching && self.pop > 0 {
            self.bait(cfg, kind);
        }
    }

    /// One was let out or killed.
    pub(crate) fn unleash(&mut self, id: u32) {
        self.stable.beasts.retain(|b| b.id != id);
    }

    /// The one they were trying to tame is dead or gone.
    pub(crate) fn scare_off(&mut self, cfg: &Config) {
        if self.stable.taming.take().is_some() {
            self.stable.after = self.now + cfg.animals.wait_days * cfg.world.day_ticks;
        }
    }

    /// Nobody is left to look after them.
    pub(super) fn open_stable(&mut self) {
        self.stable = Stable { local: self.stable.local.take(), next: self.stable.next, luck: self.stable.luck.take(), ..Stable::default() };
    }

    pub(super) fn feed_stable(&self, add: &mut impl FnMut(i64)) {
        for b in &self.stable.beasts {
            add(b.id as i64);
            add(b.kind as i64);
        }
        if let Some(t) = &self.stable.taming {
            add(t.kind as i64);
            add(t.until as i64);
        }
        add(self.stable.after as i64);
    }
}
