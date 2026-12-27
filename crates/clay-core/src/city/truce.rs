//! Truces between rivals.
//!
//! A city remembers which rivals it has quarrelled with. Now and then it sends
//! one of them envoys, more often if it is worn down or its faction is not
//! fond of war. While a truce lasts neither side raids the other. It runs out
//! unless it is renewed, and a city with no clay left may break it.
use super::*;

/// How things stand with one rival city.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Dealing {
    pub with: u32,
    /// When they last fought, or wanted the same clay.
    quarrel: u64,
    /// When the truce runs out. 0 for none.
    pub until: u64,
    /// No envoys before this.
    ask_after: u64,
    /// They broke a truce, and are not believed before this.
    wary_until: u64,
}

impl City {
    /// Rivals this city has a truce with.
    pub fn truces(&self, now: u64) -> impl Iterator<Item = &Dealing> {
        self.dealings.iter().filter(move |d| d.until > now)
    }

    pub fn truce_with(&self, other: u32, now: u64) -> bool {
        self.truces(now).any(|d| d.with == other)
    }

    fn dealing(&mut self, with: u32) -> &mut Dealing {
        let i = self.dealings.iter().position(|d| d.with == with).unwrap_or_else(|| {
            self.dealings.push(Dealing { with, quarrel: 0, until: 0, ask_after: 0, wary_until: 0 });
            self.dealings.len() - 1
        });
        &mut self.dealings[i]
    }

    pub(super) fn quarrel(&mut self, with: u32) {
        let now = self.now;
        self.dealing(with).quarrel = now;
    }

    /// How ready they are to talk, in percent.
    fn willing(&self, cfg: &Config) -> i64 {
        let worn = matches!(self.plan, Plan::Recover | Plan::Gather | Plan::Join);
        let calm = (100 - cfg.factions[self.faction].raid_percent).max(cfg.diplomacy.least_percent);
        (calm + if worn { cfg.diplomacy.worn_percent } else { 0 }).min(100)
    }

    /// Once a day: lets old truces go, and may send envoys to one rival.
    pub(super) fn consider_truce(&mut self, cfg: &Config) {
        let (d, day, now) = (&cfg.diplomacy, cfg.world.day_ticks, self.now);
        for t in self.dealings.iter_mut().filter(|t| t.until > 0 && t.until <= now) {
            t.until = 0;
            self.news.push(News::TruceOver { city: self.id, with: t.with });
        }
        let memory = d.memory_days * day;
        self.dealings.retain(|t| t.until > now || t.wary_until > now || t.quarrel + memory > now);
        if self.away > 0 || self.marching || self.pop == 0 {
            return;
        }
        // The latest quarrel first. A truce about to end counts as well.
        let next = self.dealings.iter()
            .filter(|t| t.ask_after <= now && t.wary_until <= now && t.until <= now + d.renew_days * day)
            .max_by_key(|t| (t.quarrel, t.with)).map(|t| t.with);
        if let Some(to) = next && self.rng.below(10_000) < self.willing(cfg) * d.ask_percent {
            self.dealing(to).ask_after = now + d.wait_days * day;
            self.send(Msg::Envoy { to });
        }
    }

    /// Envoys are at the gate. `walk` is how long their way home takes.
    pub(super) fn envoy(&mut self, cfg: &Config, from: u32, walk: u64) {
        if self.collapsed_at.is_some() || self.pop == 0 {
            return;
        }
        let (now, believed) = (self.now, self.dealing(from).wary_until <= self.now);
        // Nobody talks while their own raiders are out.
        if self.away == 0 && believed && self.rng.percent(self.willing(cfg)) {
            let until = now + walk + cfg.diplomacy.truce_days * cfg.world.day_ticks;
            self.agree(from, until);
            self.send_at(now + walk, from, Kind::Truce { with: self.id, until });
        } else {
            self.news.push(News::Refused { city: self.id, from });
        }
    }

    pub(crate) fn agree(&mut self, with: u32, until: u64) {
        if self.collapsed_at.is_some() {
            return;
        }
        let renewed = self.truce_with(with, self.now);
        self.dealing(with).until = until;
        self.war_target = self.war_target.filter(|t| t.0 != with);
        if !renewed {
            self.totals.truces += 1;
            self.news.push(News::Truce { city: self.id, with });
        }
    }

    /// Marching on someone puts an end to any truce with them.
    pub(super) fn break_truce(&mut self, with: u32) {
        if self.truce_with(with, self.now) {
            self.dealing(with).until = 0;
            self.totals.truces_broken += 1;
            self.news.push(News::Betrayed { city: self.id, with });
            self.send_at(self.now, with, Kind::Betrayed { by: self.id });
        }
    }

    pub(super) fn betrayed(&mut self, cfg: &Config, by: u32) {
        let until = self.now + cfg.diplomacy.wary_days * cfg.world.day_ticks;
        let d = self.dealing(by);
        (d.until, d.wary_until) = (0, until);
    }

    pub(super) fn feed_dealings(&self, add: &mut impl FnMut(i64)) {
        for d in &self.dealings {
            for v in [d.with as u64, d.quarrel, d.until, d.ask_after, d.wary_until] {
                add(v as i64);
            }
        }
    }
}
