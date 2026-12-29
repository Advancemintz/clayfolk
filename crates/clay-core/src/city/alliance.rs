//! Alliances, and soldiers who come to a friend's aid.
//!
//! Rivals who have renewed a truce often enough become allies. That is still a
//! truce, only a longer one that nobody breaks for want of clay. Allies share
//! deposits, and when an army sets out openly for one of them, the others send
//! soldiers. They walk there, stand with the defenders, and can fall. It counts
//! for something before the first blow too: scouts see who would come.
//!
//! Nobody comes in time against a trick, or a camp with nothing left to lose.
use super::trade::Walk;
use super::*;
use crate::World;

/// People from here who are helping someone.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Sent {
    pub trip: Walk,
    pub against: u32,
    /// Whether they are there yet.
    pub there: bool,
}

/// Allies who stand with this city, until then.
#[derive(Clone, Debug, Serialize, Deserialize)]
struct Helper {
    from: u32,
    people: i64,
    fallen: i64,
    until: u64,
}

/// All that a city needs to remember about helping and being helped.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Aid {
    pub sent: Option<Sent>,
    helpers: Vec<Helper>,
}

impl World {
    /// Allies, and others of its empire, who would come if `by` marched on that city, and how many of them.
    pub(crate) fn allies(&self, of: u32, by: u32) -> impl Iterator<Item = (&City, i64)> {
        let (b, a, cfg, now) = (&self.cities[of as usize], &self.cities[by as usize], &self.map.cfg, self.now);
        b.truces(now).filter(|d| d.ally).map(|d| &self.cities[d.with as usize])
            .filter(move |c| c.allied_with(of, now) && c.liege() != b.liege())
            .chain(self.comrades(of))
            .filter(move |c| c.id != by && !c.friends_with(a) && !c.truce_with(by, now))
            .filter(move |c| c.collapsed_at.is_none() && distance(c.pos, b.pos) <= cfg.alliances.reach)
            .map(move |c| (c, c.can_send(cfg))).filter(|c| c.1 > 0)
    }

    /// What they would add to its strength.
    pub(crate) fn help_for(&self, of: u32, by: u32) -> i64 {
        let skill = self.map.cfg.factions[self.cities[of as usize].faction].defense;
        self.allies(of, by).map(|c| c.1).sum::<i64>() * skill / 100
    }

    /// An army is on its way there and arrives at `at`. Whoever can be there
    /// before it stops talking sets out.
    pub(crate) fn rally(&mut self, to: u32, by: u32, at: u64) {
        let cfg = &self.map.cfg;
        // Until the answer is given, and the fight that may follow is over.
        let until = at + cfg.campaigns.demand_ticks + 2 * cfg.world.window_ticks;
        let end = self.cities[to as usize].pos;
        let coming: Vec<u32> = self.allies(to, by).map(|c| c.0)
            .filter(|c| self.now + (distance(c.pos, end) * cfg.work.ticks_per_block) as u64 + cfg.world.window_ticks < at + cfg.campaigns.demand_ticks)
            .map(|c| c.id).collect();
        for c in coming {
            self.post(c, self.now, Kind::Rally { to, by, pos: end, until });
        }
    }
}

impl City {
    pub fn aid(&self) -> &Aid {
        &self.aid
    }

    /// How many it would send to an ally now.
    fn can_send(&self, cfg: &Config) -> i64 {
        let a = &cfg.alliances;
        let busy = self.marching || self.away > 0 || self.demand.is_some() || self.aid.sent.is_some() || self.hungry_days > 0;
        if busy || self.at_hand() < a.min_people { 0 } else { (self.pop * a.aid_percent / 100).clamp(1, a.most) }
    }

    pub(super) fn go_and_help(&mut self, cfg: &Config, to: u32, against: u32, end: Pos, until: u64) {
        let walk = (distance(self.pos, end) * cfg.work.ticks_per_block).max(1) as u64;
        let n = self.can_send(cfg);
        if self.collapsed_at.is_some() || n == 0 || self.now + walk >= until {
            return;
        }
        let trip = self.walk_out(Job::Aid, n as usize, to, end, walk, until - self.now - walk);
        self.at(trip.left + walk, Kind::Aid { left: trip.left });
        self.at(trip.home_at(), Kind::Aid { left: trip.left });
        self.see_home(&trip);
        self.totals.rescues += 1;
        self.news.push(News::Rescue { city: self.id, to, against, people: trip.party.len() as i64 });
        self.aid.sent = Some(Sent { trip, against, there: false });
    }

    /// They have got there, or home.
    pub(super) fn aid_due(&mut self, left: u64) {
        let Some(mut s) = self.aid.sent.take_if(|s| s.trip.left == left) else { return };
        s.trip.party = self.still(&s.trip, Job::Aid);
        if s.trip.party.is_empty() || self.now >= s.trip.home_at() {
            return;
        }
        let until = s.trip.left + s.trip.walk + s.trip.stay;
        self.send_at(self.now, s.trip.to, Kind::Helpers { from: self.id, people: s.trip.party.len() as i64, until });
        s.there = true;
        self.aid.sent = Some(s);
    }

    /// Allies have come. With no `people`, they have left again.
    pub(super) fn helped(&mut self, from: u32, people: i64, until: u64) {
        let now = self.now;
        self.aid.helpers.retain(|h| h.from != from && h.until > now);
        if people > 0 && self.standing() {
            self.aid.helpers.push(Helper { from, people, fallen: 0, until });
            self.news.push(News::Helped { city: self.id, from, people });
        }
    }

    /// How many allies stand by this city.
    pub(super) fn helpers(&self, now: u64) -> i64 {
        self.aid.helpers.iter().filter(|h| h.until > now).map(|h| h.people).sum()
    }

    /// Of `all` who defend this city, one falls. Whether it was an ally.
    pub(super) fn ally_falls(&mut self, all: i64) -> bool {
        let (now, n) = (self.now, self.helpers(self.now));
        if n == 0 || self.rng.below(all.max(1)) >= n {
            return false;
        }
        let mut k = self.rng.below(n);
        if let Some(h) = self.aid.helpers.iter_mut().filter(|h| h.until > now).find(|h| { k -= h.people; k < 0 }) {
            h.people -= 1;
            h.fallen += 1;
        }
        true
    }

    /// The fight is over. Those who helped hear at home how it went.
    pub(super) fn tell_allies(&mut self, by: Option<u32>) {
        let now = self.now;
        for h in self.aid.helpers.iter_mut().filter(|h| h.until > now) {
            let fallen = std::mem::take(&mut h.fallen);
            self.outbox.push((now, Msg::Send { to: h.from, kind: Kind::Fought { beside: self.id, by, fallen } }));
        }
    }

    /// Their friends bring home what is left of the fallen.
    pub(super) fn fought_beside(&mut self, cfg: &Config, beside: u32, by: Option<u32>, fallen: i64) {
        let Some(mut s) = self.aid.sent.take_if(|s| s.trip.to == beside) else { return };
        s.trip.party = self.still(&s.trip, Job::Aid);
        for _ in 0..fallen {
            if let Some((i, _)) = s.trip.party.pop() {
                self.remove_soldier(i as usize);
                self.totals.rescuers_fallen += 1;
                self.totals.fallen += cfg.clay.soldier_pieces - cfg.clay.fallen_pieces;
                self.stock += cfg.clay.fallen_pieces;
            }
        }
        if let Some(by) = by {
            self.quarrel(by);
        }
        if !s.trip.party.is_empty() {
            self.aid.sent = Some(s);
        }
    }

    /// The city moves away or ends. Its people come along, and nobody helps it any more.
    pub(super) fn call_back(&mut self) {
        if let Some(s) = std::mem::take(&mut self.aid).sent && s.there {
            self.send_at(self.now, s.trip.to, Kind::Helpers { from: self.id, people: 0, until: 0 });
        }
    }

    pub(super) fn feed_aid(&self, add: &mut impl FnMut(i64)) {
        if let Some(s) = &self.aid.sent {
            for v in [s.trip.to as u64, s.trip.left, s.trip.walk, s.trip.party.len() as u64, s.against as u64, s.there as u64] {
                add(v as i64);
            }
        }
        for h in &self.aid.helpers {
            for v in [h.from as i64, h.people, h.fallen, h.until as i64] {
                add(v);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::{Kind, Msg};
    use crate::{Config, World, game::Act};

    /// Two who want the same clay fall out over it, unless they are allies.
    #[test]
    fn allies_share_clay() {
        for ally in [false, true] {
            let mut cfg = Config::parse(include_str!("../../../../config/balance.toml")).unwrap();
            cfg.world.starting_camps = 2;
            let mut w = (3..).map(|seed| World::new(cfg.clone(), seed, 1)).find(|w| w.cities[0].faction != w.cities[1].faction).unwrap();
            w.act(if ally { Act::Ally { a: 0, b: 1 } } else { Act::Truce { a: 0, b: 1 } });
            let c = &mut w.cities[0];
            c.outbox.clear();
            c.contested(&cfg, 0, 1, false);
            let asked = c.outbox.iter().any(|m| matches!(m.1, Msg::Send { to: 1, kind: Kind::ShareAsk { from: 0, dep: 0 } }));
            assert_eq!(asked, ally);
            assert!(c.quarrelled(1).is_none());
        }
    }
}
