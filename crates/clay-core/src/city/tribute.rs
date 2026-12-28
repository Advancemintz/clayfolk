//! Clay for peace. A city that is getting ready for war watches the other side,
//! and its scouts are seen. A city that is clearly weaker may then send envoys
//! with clay, before the army sets out. The more it is, next to what raiders
//! could hope to bring home, the more likely the others are to take it and make
//! a truce. Otherwise the envoys carry it home again.
//!
//! What cities that gave in pay afterwards is in `campaign.rs`.
use super::*;
use crate::{BLOCK, World};

/// Someone means to attack, and this is how it looks from the other side.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Threat {
    pub by: u32,
    pub pos: Pos,
    /// How strong they are, in percent of those who would defend.
    pub press: i64,
    /// Clay that would make them think again.
    pub fee: i64,
    /// The day they mean to leave.
    pub leaves: u64,
}

impl World {
    /// The scouts of `by` have been to look at that city.
    pub(crate) fn seen_scouting(&mut self, by: u32, of: u32, home: i64) {
        let (a, b, cfg) = (&self.cities[by as usize], &self.cities[of as usize], &self.map.cfg);
        // Desperate camps give nobody time.
        let Some(war) = a.campaign().filter(|c| c.target == of && c.leaves > c.since) else { return };
        if b.collapsed_at.is_some() || a.friends_with(b) {
            return;
        }
        let threat = Threat { by, pos: a.pos, press: a.might_away(cfg) * 100 / home.max(1), fee: a.fee(cfg), leaves: war.leaves };
        self.post(of, self.now, Kind::Threat(threat));
    }
}

impl City {
    /// What peace with this city costs, in whole blocks, going by the raiders it would send.
    pub(crate) fn fee(&self, cfg: &Config) -> i64 {
        ((self.party(cfg) * cfg.tribute.raider_pieces + BLOCK - 1) / BLOCK).max(1) * BLOCK
    }

    /// Whether to buy them off, while there is time.
    pub(super) fn threatened(&mut self, cfg: &Config, t: Threat) {
        let c = &cfg.tribute;
        let walk = (distance(self.pos, t.pos) * cfg.work.ticks_per_block) as u64;
        let gift = t.fee.min(self.stock * c.stock_percent / 100) / BLOCK * BLOCK;
        if t.press < c.fear_percent || self.hungry_days > 0 || self.now + walk >= t.leaves || gift == 0 || gift * 100 < t.fee * c.least_percent || !self.may_ask(t.by) {
            return;
        }
        if self.rng.percent(c.offer_percent * 100 / cfg.factions[self.faction].pride.max(1)) {
            self.wait_to_ask(cfg, t.by);
            self.set_out(cfg, t.by, t.pos, gift);
        }
    }

    /// How much readier for peace a gift makes them, in percent.
    pub(super) fn swayed(&self, cfg: &Config, from: u32, gift: i64) -> i64 {
        // Some things are not about clay.
        let bitter = self.campaign.as_ref().is_some_and(|c| c.target == from && (c.reason == Reason::Grudge || c.goal == Goal::Destroy));
        (gift * 100 / self.fee(cfg)).min(100) / if bitter { 2 } else { 1 }
    }

    /// Envoys have left this here.
    pub(super) fn paid(&mut self, from: u32, pieces: i64) {
        if pieces > 0 {
            self.stock += pieces;
            self.totals.bought_off += 1;
            self.news.push(News::Paid { city: self.id, from, pieces });
        }
    }
}

/// Clay that is offered or handed back in this very moment.
pub(super) fn in_transit(k: &Kind) -> i64 {
    match k {
        Kind::Envoy { gift, .. } => *gift,
        Kind::Truce { back, .. } => *back,
        _ => 0,
    }
}
