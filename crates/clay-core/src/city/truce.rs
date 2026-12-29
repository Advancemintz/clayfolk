//! Truces between rivals.
//!
//! A city remembers which rivals it has quarrelled with. Now and then it sends
//! one of them envoys, more often if it is worn down or its faction is not
//! fond of war. While a truce lasts neither side raids the other. It runs out
//! unless it is renewed, and a city with no clay left may break it.
//!
//! Envoys are soldiers who leave their work and walk there and back. Whatever
//! was agreed is only known at home once one of them returns. If none does, the
//! other side stops counting on it when they should have been back.
//!
//! What becomes of a truce that has been renewed often is in `alliance.rs`.
use super::*;

/// How many go, and the fewest a city needs before it can spare them.
const PARTY: usize = 2;
const MIN_POP: i64 = 6;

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
    /// When the present truce was agreed.
    #[serde(default)]
    since: u64,
    /// How often it has been renewed.
    #[serde(default)]
    renewals: u32,
    /// It has become an alliance, for as long as it lasts.
    #[serde(default)]
    pub ally: bool,
}

/// Envoys on their way to a rival, talking there, or on their way home.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Mission {
    pub to: u32,
    pub end: Pos,
    /// When they set out, how long they walk each way, and how long they stay.
    pub left: u64,
    pub walk: u64,
    pub stay: u64,
    /// Soldiers, by number and generation.
    pub party: Vec<(u32, u32)>,
    /// When the truce they were given runs out, or 0 if they were turned away.
    pub answer: Option<u64>,
    /// The answer was an alliance.
    #[serde(default)]
    pub ally: bool,
    /// Clay they have with them, see `tribute.rs`.
    #[serde(default)]
    pub gift: i64,
}

impl Mission {
    /// Where they are, as a straight line sees it.
    pub fn at(&self, home: Pos, now: u64) -> Pos {
        let t = now.saturating_sub(self.left).min(2 * self.walk + self.stay);
        let done = t.min(self.walk).min(2 * self.walk + self.stay - t) as i64;
        let walk = self.walk.max(1) as i64;
        (home.0 + (self.end.0 - home.0) * done / walk, home.1 + (self.end.1 - home.1) * done / walk)
    }
}

impl City {
    pub fn mission(&self) -> Option<&Mission> {
        self.mission.as_ref()
    }

    /// Rivals this city has a truce with.
    pub fn truces(&self, now: u64) -> impl Iterator<Item = &Dealing> {
        self.dealings.iter().filter(move |d| d.until > now)
    }

    pub fn truce_with(&self, other: u32, now: u64) -> bool {
        self.truces(now).any(|d| d.with == other)
    }

    pub fn allied_with(&self, other: u32, now: u64) -> bool {
        self.truces(now).any(|d| d.with == other && d.ally)
    }

    fn dealing(&mut self, with: u32) -> &mut Dealing {
        let i = self.dealings.iter().position(|d| d.with == with).unwrap_or_else(|| {
            self.dealings.push(Dealing { with, quarrel: 0, until: 0, ask_after: 0, wary_until: 0, since: 0, renewals: 0, ally: false });
            self.dealings.len() - 1
        });
        &mut self.dealings[i]
    }

    pub(super) fn quarrel(&mut self, with: u32) {
        let now = self.now;
        self.dealing(with).quarrel = now;
    }

    /// The rival they last fell out with, if they are not at peace now.
    pub(super) fn last_quarrel(&self) -> Option<u32> {
        self.dealings.iter().filter(|t| t.quarrel > 0 && t.until <= self.now).max_by_key(|t| (t.quarrel, t.with)).map(|t| t.with)
    }

    pub(super) fn has_dealings(&self, with: u32) -> bool {
        self.dealings.iter().any(|t| t.with == with)
    }

    /// Whoever they would like a truce with, as long as no envoys are on their way.
    pub(super) fn wants_peace(&self, cfg: &Config) -> Option<u32> {
        let soon = self.now + cfg.diplomacy.renew_days * cfg.world.day_ticks;
        self.dealings.iter().filter(|t| t.wary_until <= self.now && t.until <= soon && self.mission.is_none())
            .max_by_key(|t| (t.quarrel, t.with)).map(|t| t.with)
    }

    /// A friend has fallen out with them. That is worth remembering for a while.
    pub(super) fn hear_of(&mut self, with: u32) {
        if !self.has_dealings(with) {
            self.quarrel(with);
        }
    }

    /// The answer to that truce was lost, unless there has been a newer one.
    pub(super) fn forget_truce(&mut self, with: u32, until: u64) {
        if self.truces(self.now).any(|d| d.with == with && d.until == until) {
            self.lapsed(with, 0, false);
        }
    }

    /// Whether they agree to stop fighting. `sure` is how far they believe it, and
    /// `more` what else speaks for it, both in percent.
    pub(super) fn takes_peace(&mut self, cfg: &Config, from: u32, sure: i64, more: i64) -> bool {
        // Nobody talks while their own raiders are out.
        let believed = self.dealing(from).wary_until <= self.now;
        // Friends may have told them what those are like.
        let sure = if self.warned_of(from) { sure * cfg.rumors.warned_percent / 100 } else { sure };
        self.away == 0 && believed && self.rng.percent(self.willing(cfg) * sure / 100 + more)
    }

    /// When they last fell out with that city.
    pub(super) fn quarrelled(&self, with: u32) -> Option<u64> {
        self.dealings.iter().find(|d| d.with == with && d.quarrel > 0).map(|d| d.quarrel)
    }

    /// Rivals it has fallen out with, and has no truce with.
    pub(super) fn quarrels(&self) -> usize {
        self.dealings.iter().filter(|d| d.quarrel > 0 && d.until <= self.now).count()
    }

    /// Whether envoys may go to them now.
    pub(super) fn may_ask(&self, with: u32) -> bool {
        let now = self.now;
        self.away == 0 && self.mission.is_none() && self.dealings.iter().filter(|d| d.with == with).all(|d| d.ask_after.max(d.wary_until).max(d.until) <= now)
    }
    pub(super) fn wait_to_ask(&mut self, cfg: &Config, with: u32) {
        self.dealing(with).ask_after = self.now + cfg.diplomacy.wait_days * cfg.world.day_ticks;
    }

    /// How ready they are to talk, in percent.
    pub fn willing(&self, cfg: &Config) -> i64 {
        let worn = matches!(self.plan, Plan::Recover | Plan::Gather | Plan::Join);
        let calm = (100 - cfg.factions[self.faction].raid_percent).max(cfg.diplomacy.least_percent);
        let wise = if self.blessed(cfg, wonder::Marvel::Library) { cfg.wonders.peace_percent } else { 0 };
        // Old enemies stand together once they have seen what comes up out of the ground.
        let seen = self.kiln_seen.is_some_and(|t| self.now < t + cfg.legion.truce_days * cfg.world.day_ticks);
        (calm + wise + if worn { cfg.diplomacy.worn_percent } else { 0 } + if seen { cfg.legion.truce_percent } else { 0 }).min(100)
    }

    /// Once a day: lets old truces go, and may send envoys to one rival.
    pub(super) fn consider_truce(&mut self, cfg: &Config) {
        let (d, day, now) = (&cfg.diplomacy, cfg.world.day_ticks, self.now);
        for t in self.dealings.iter_mut().filter(|t| t.until > 0 && t.until <= now) {
            t.until = 0;
            self.news.push(if t.ally { News::AllianceOver { city: self.id, with: t.with } } else { News::TruceOver { city: self.id, with: t.with } });
        }
        let memory = d.memory_days * day;
        self.dealings.retain(|t| t.until > now || t.wary_until > now || t.quarrel + memory > now);
        if self.away > 0 || self.marching || self.mission.is_some() || self.pop < MIN_POP {
            return;
        }
        // The latest quarrel first. A truce about to end counts as well.
        let next = self.dealings.iter()
            .filter(|t| t.ask_after <= now && t.wary_until <= now && t.until <= now + d.renew_days * day)
            .max_by_key(|t| (t.quarrel, t.with)).map(|t| (t.with, t.until > now));
        // Peace that has held is worth another walk.
        let keen = |held| if held { cfg.alliances.keep_percent } else { 100 };
        if let Some((to, held)) = next && self.rng.below(10_000) < self.willing(cfg) * cfg.settings.talks(d.ask_percent) * keen(held) / 100 {
            self.wait_to_ask(cfg, to);
            self.send(Msg::Envoy { to });
        }
    }

    /// Two of them set out, from those at rest if possible, with that much clay.
    pub(super) fn set_out(&mut self, cfg: &Config, to: u32, end: Pos, gift: i64) {
        if self.marching || self.mission.is_some() || self.pop < MIN_POP {
            return;
        }
        let mut who: Vec<usize> = (0..self.soldiers.job.len()).filter(|&i| self.soldiers.job[i] != Job::Dead && !AWAY.contains(&self.soldiers.job[i])).collect();
        if who.len() < PARTY {
            return;
        }
        who.sort_by_key(|&i| self.soldiers.job[i] != Job::Rest);
        who.truncate(PARTY);
        let gift = gift.min(self.stock);
        let walk = (distance(self.pos, end) * cfg.work.ticks_per_block).max(1) as u64;
        let (left, stay) = (self.now, cfg.diplomacy.talk_ticks);
        // Before the soldiers' own events, so that they are still envoys when it ends.
        self.at(left + walk, Kind::Mission { left });
        self.at(left + 2 * walk + stay, Kind::Mission { left });
        for &i in &who {
            self.cancel_job(i);
            self.set_job(i, Job::Envoy);
            self.wake(i, left + 2 * walk + stay);
        }
        let party = who.iter().map(|&i| (i as u32, self.soldiers.generation[i])).collect();
        self.mission = Some(Mission { to, end, left, walk, stay, party, answer: None, ally: false, gift });
        self.stock -= gift;
        if gift > 0 {
            self.totals.offers += 1;
            self.news.push(News::Offer { city: self.id, to, pieces: gift });
        } else {
            self.news.push(News::Envoys { city: self.id, to });
        }
    }

    /// They have got there, or home. Nothing comes of it if none of them has.
    pub(super) fn mission_due(&mut self, left: u64) {
        let Some(mut m) = self.mission.take_if(|m| m.left == left) else { return };
        m.party.retain(|&(i, generation)| self.has(i, generation) && self.soldiers.job[i as usize] == Job::Envoy);
        if m.party.is_empty() {
            self.totals.ruins += m.gift; // left on the road
            if m.answer.is_some_and(|t| t > 0) {
                self.lapse(m.to);
            }
            return;
        }
        if self.now == m.left + m.walk {
            self.send_at(self.now, m.to, Kind::Envoy { from: self.id, walk: m.stay + m.walk, gift: std::mem::take(&mut m.gift) });
            self.gossip(m.to);
            self.mission = Some(m);
        } else {
            self.stock += m.gift;
            if let Some(until) = m.answer.filter(|t| *t > self.now) {
                self.settle(m.to, until, m.ally);
            }
        }
    }

    /// What the rival said, while they are still there.
    pub(super) fn answered(&mut self, by: u32, until: u64, ally: bool, back: i64) {
        if let Some(m) = self.mission.as_mut().filter(|m| m.to == by) {
            (m.answer, m.ally, m.gift) = (Some(until), ally, back);
            return;
        }
        self.totals.ruins += back; // nobody is there to take it
        if until > 0 {
            self.lapse(by);
        }
    }

    /// The city moves away or ends while some are out walking, and they come along.
    pub(super) fn call_off(&mut self) {
        if let Some(to) = self.mission.as_ref().filter(|m| m.answer.is_some_and(|t| t > 0)).map(|m| m.to) {
            self.lapse(to);
        }
        self.stock += self.mission.take().map_or(0, |m| m.gift);
        self.call_back();
        self.recall();
        self.call_runner();
    }

    /// Nobody here heard of a truce that a rival agreed to.
    fn lapse(&mut self, with: u32) {
        let (until, ally) = self.truces(self.now).find(|d| d.with == with).map_or((0, false), |d| (d.until, d.ally));
        self.send_at(self.now, with, Kind::Lapsed { with: self.id, until, ally });
    }

    pub(super) fn lapsed(&mut self, with: u32, until: u64, ally: bool) {
        let now = self.now;
        let Some(d) = self.dealings.iter_mut().find(|d| d.with == with && d.until > until.max(now)) else { return };
        d.until = until;
        d.ally &= ally;
        if until <= now {
            d.until = 0;
            self.news.push(News::TruceOver { city: self.id, with });
        }
    }

    /// Envoys are at the gate. `walk` is how long until they are home again.
    pub(super) fn envoy(&mut self, cfg: &Config, from: u32, walk: u64, gift: i64) {
        if self.collapsed_at.is_some() || self.pop == 0 {
            if gift > 0 {
                self.send_at(self.now, from, Kind::Truce { with: self.id, until: 0, ally: false, back: gift });
            }
            return;
        }
        let now = self.now;
        if self.takes_peace(cfg, from, 100, self.swayed(cfg, from, gift)) {
            // They have kept their word often enough.
            let ally = self.truces(now).any(|d| d.with == from && (d.ally || d.renewals + 1 >= cfg.alliances.renewals));
            let days = if ally { cfg.alliances.days } else { cfg.diplomacy.truce_days };
            let until = now + walk + days * cfg.world.day_ticks;
            self.settle(from, until, ally);
            self.send_at(now, from, Kind::Truce { with: self.id, until, ally, back: 0 });
            self.paid(from, gift);
        } else {
            self.send_at(now, from, Kind::Truce { with: self.id, until: 0, ally: false, back: gift });
            self.news.push(News::Refused { city: self.id, from });
        }
    }

    pub(crate) fn agree(&mut self, with: u32, until: u64) {
        self.settle(with, until, false);
    }

    /// Makes or renews a truce, or turns one into an alliance. One that is there already stays.
    pub(crate) fn settle(&mut self, with: u32, until: u64, ally: bool) {
        if self.collapsed_at.is_some() {
            return;
        }
        let renewed = self.truce_with(with, self.now);
        let already = self.allied_with(with, self.now);
        let d = self.dealing(with);
        d.until = until;
        d.renewals = if renewed { d.renewals + 1 } else { 0 };
        d.ally = ally || already;
        self.war_target = self.war_target.filter(|t| t.0 != with);
        if self.campaign.as_ref().is_some_and(|c| c.target == with) {
            self.call_off_war();
        }
        if !renewed {
            self.dealing(with).since = self.now;
            self.totals.truces += 1;
        }
        if ally && !already {
            self.totals.alliances += 1;
            self.news.push(News::Allied { city: self.id, with });
        } else if !renewed {
            self.news.push(News::Truce { city: self.id, with });
        }
    }

    /// Whether raiders who set out at `sent` have to go home, as peace was made
    /// while they were on the road. If they came after that, their city never
    /// heard of it, and there is no truce after all.
    pub(super) fn turns_back(&mut self, from: u32, sent: u64) -> bool {
        if !self.truce_with(from, self.now) {
            return false;
        }
        let d = self.dealing(from);
        if sent > d.since {
            d.until = 0;
        }
        sent <= d.since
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

    /// Whether they have come to blows lately.
    pub(super) fn fought(&self, cfg: &Config, with: u32) -> bool {
        let memory = cfg.diplomacy.memory_days * cfg.world.day_ticks;
        self.dealings.iter().any(|d| d.with == with && d.quarrel > 0 && d.quarrel + memory > self.now)
    }

    pub(super) fn feed_dealings(&self, add: &mut impl FnMut(i64)) {
        if let Some(m) = &self.mission {
            for v in [m.to as u64, m.left, m.walk, m.party.len() as u64, m.answer.unwrap_or(1), m.gift as u64] {
                add(v as i64);
            }
        }
        for d in &self.dealings {
            for v in [d.with as u64, d.quarrel, d.until, d.ask_after, d.wary_until, d.since, d.renewals as u64, d.ally as u64] {
                add(v as i64);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use crate::{Config, World, game::Act};

    /// Whether the news is on its way to them or already with them when they leave.
    #[test]
    fn moving_away_ends_a_truce_nobody_heard_of() {
        for early in [false, true] {
            let mut cfg = Config::parse(include_str!("../../../../config/balance.toml")).unwrap();
            cfg.world.starting_camps = 2;
            cfg.world.camp_soldiers = 30;
            cfg.factions.iter_mut().for_each(|f| f.raid_percent = 0);
            let mut w = (3..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
            w.act(Act::Envoys { from: 0, to: 1 });
            w.run_until(w.now + 200);
            let m = w.cities[0].mission.clone().unwrap();
            let there = m.left + m.walk;
            w.run_until(if early { there - 1 } else { there + 300 });
            if early {
                // They have arrived, and the city packs up in the same moment.
                w.cities[0].wind(there);
                w.cities[0].mission_due(m.left);
            }
            assert_eq!(w.cities[1].truce_with(0, w.now), !early);
            let to = (w.cities[0].pos.0 + 200, w.cities[0].pos.1);
            w.cities[0].depart(&w.map, to, 0);
            w.run_until(there + 2000);
            assert!(!w.cities[1].truce_with(0, w.now) && w.cities[0].mission.is_none());
        }
    }
}
