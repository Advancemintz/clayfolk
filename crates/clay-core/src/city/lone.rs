//! The lone raider. A warlike great city may send its avatar against a rival all
//! by itself: no army, no weeks of getting ready, and no demand. It means to leave
//! nothing standing. Camps, villages and many towns are no match for it. A city
//! with giants and pikes is, and then it may never come home.
use super::golems::{AVATAR, Force, Golem};
use super::*;
use crate::world::World;

/// Whom to go for, as the world answers `Msg::Lone`.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Mark {
    pub to: u32,
    pub dep: u32,
}

/// The avatar's days out.
#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Lone {
    /// The city it is out against.
    pub to: Option<u32>,
    /// It rests at home until then.
    pub ready_at: u64,
}

impl City {
    /// Which city its avatar is out against, alone.
    pub fn lone(&self) -> Option<u32> {
        self.lone.to
    }

    fn ready_alone(&self, cfg: &Config) -> bool {
        self.lone.to.is_none() && self.now >= self.lone.ready_at && !self.marching && self.away == 0 && self.campaign.is_none()
            && self.demand.is_none() && self.hungry_days == 0 && self.avatar().is_some_and(|g| self.fit_to_march(cfg, g))
    }

    /// Once a day. Peaceful factions hardly ever think of it.
    pub(super) fn lone_day(&mut self, cfg: &Config) {
        // Without an avatar nothing is drawn, so nothing else changes.
        if self.ready_alone(cfg) && self.rng.below(10_000) < cfg.lone.day_percent * cfg.factions[self.faction].raid_percent * cfg.settings.wars / 100 {
            self.send(Msg::Lone);
        }
    }

    /// What it is worth out there, in soldiers.
    fn alone(&self, cfg: &Config) -> i64 {
        self.avatar().map_or(0, |g| g.units(cfg)) * self.attack(cfg, 0, 1) / 100 * cfg.lone.skill_percent / 100
    }

    /// Off it goes.
    pub(crate) fn go_alone(&mut self, map: &Map, mark: Mark) {
        let cfg = &map.cfg;
        if !self.ready_alone(cfg) {
            return;
        }
        let Some(i) = self.golems.iter().position(|g| g.kind == AVATAR) else { return };
        let attack = self.attack(cfg, 0, 1) * cfg.lone.skill_percent / 100;
        self.break_truce(mark.to);
        self.quarrel(mark.to);
        self.totals.lone_raids += 1;
        self.lone = Lone { to: Some(mark.to), ready_at: self.now + cfg.lone.rest_days * cfg.world.day_ticks };
        self.news.push(News::Lone { city: self.id, to: mark.to });
        let golems = vec![self.golems.remove(i)];
        let at = self.now + self.raid_walk(map, mark.dep);
        self.send_at(at, mark.to, Kind::Raid(Box::new(Raid {
            from: self.id, party: 0, dep: mark.dep, attack, golems, way: Way::Gate, friends: false, sent: self.now, goal: Goal::Destroy, demand: false, kit: Kit::default(), lone: true,
        })));
    }

    /// It was beaten. Badly hurt and far from home, it is often brought down before
    /// it gets away. Returns the clay it leaves here. Its diamonds stay here too.
    pub(super) fn bring_down(&mut self, cfg: &Config, golems: &mut Vec<Golem>) -> i64 {
        if golems.is_empty() || !self.rng.percent(cfg.lone.caught_percent) {
            return 0;
        }
        let all = std::mem::take(golems);
        all.into_iter().map(|g| self.mourn(g)).sum()
    }

    /// A finished one, ready to go, for trying things out. Returns the clay it brought.
    pub(crate) fn make_ready_alone(&mut self, cfg: &Config) -> i64 {
        if self.lone.to.is_some() {
            return 0;
        }
        self.lone.ready_at = 0;
        self.call_off();
        let brought = if self.avatar().is_none() { self.grant(cfg, AVATAR) } else { 0 };
        for g in self.golems.iter_mut().filter(|g| g.kind == AVATAR) {
            (g.health, g.engaged) = (cfg.golems.health[AVATAR], 0);
        }
        brought
    }

    pub(super) fn feed_lone(&self, add: &mut impl FnMut(i64)) {
        if self.lone.ready_at > 0 {
            add(self.lone.to.map_or(-1, i64::from));
            add(self.lone.ready_at as i64);
        }
    }
}

impl World {
    /// The most to gain for the least walk and risk, among those it can beat alone.
    pub(crate) fn mark(&self, from: u32) -> Option<Mark> {
        let (a, cfg) = (&self.cities[from as usize], &self.map.cfg);
        let might = a.alone(cfg);
        let them = Force { soldiers: 0, golems: a.avatar().copied().into_iter().collect(), ..Default::default() };
        self.cities.iter()
            .filter(|c| c.id != from && c.collapsed_at.is_none() && distance(a.pos, c.pos) <= cfg.lone.reach)
            .filter(|c| !a.friends_with(c) && !a.truce_with(c.id, self.now))
            .filter_map(|c| {
                let home = c.might_against(cfg, &them);
                let prize = c.prize() * if a.resents(c.id, cfg, self.now) { 2 } else { 1 };
                (might * 100 >= home * cfg.lone.courage_percent && prize >= cfg.lone.prize_blocks * crate::BLOCK)
                    .then_some((prize * 100_000 / ((distance(a.pos, c.pos) + 500) * (home + 20)), Reverse(c.id), c.best_deposit()?))
            })
            .max().map(|(_, Reverse(to), dep)| Mark { to, dep })
    }
}
