//! Rumors: what cities have heard, and not seen.
//!
//! What a giant does to a city is worth telling. Whoever travels to another
//! city, with a letter, goods or a white flag, tells it there, and from there
//! it goes on. Everyone makes it a little bigger than they heard it, and now
//! and then someone gets it the wrong way round.
//!
//! A city that has met a giant trusts its own eyes. One that has not goes by
//! what it has heard, once they do meet.
//!
//! It also remembers for a while which rivals a friend has warned it about.
use super::*;
use crate::opinion::{Deed, Relation, Theory};

/// What a giant is said to be like.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Tale {
    Giver,
    Guardian,
    Killer,
    Thief,
}

impl Tale {
    /// What there is to tell about a deed, and how much of it.
    fn of(deed: Deed, weight: i64) -> Option<(Tale, i64)> {
        let w = weight.clamp(1, 10);
        Some(match deed {
            Deed::Gift => (Tale::Giver, w),
            Deed::Trade => (Tale::Giver, 1),
            Deed::Guard => (Tale::Guardian, 4),
            Deed::Return => (Tale::Guardian, 2),
            Deed::Kill => (Tale::Killer, 4),
            Deed::Stomp => (Tale::Killer, 2),
            Deed::Punch => (Tale::Killer, 1),
            Deed::Steal => (Tale::Thief, w),
            Deed::Break | Deed::Grab => (Tale::Thief, 1),
            Deed::Seen | Deed::Success | Deed::Failure | Deed::Nothing => return None,
        })
    }

    pub fn good(self) -> bool {
        matches!(self, Tale::Giver | Tale::Guardian)
    }

    /// There was a fight, or clay changed hands. Who did what is easily mixed up.
    fn twisted(self) -> Tale {
        match self {
            Tale::Giver => Tale::Thief,
            Tale::Thief => Tale::Giver,
            Tale::Guardian => Tale::Killer,
            Tale::Killer => Tale::Guardian,
        }
    }

    fn theory(self) -> Theory {
        match self {
            Tale::Giver => Theory::Feeder,
            Tale::Guardian => Theory::Guardian,
            Tale::Killer => Theory::Disaster,
            Tale::Thief => Theory::Thief,
        }
    }
}

/// Nothing gets bigger than this.
const BIGGEST: i64 = 20;

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Rumor {
    pub player: String,
    pub tale: Tale,
    /// What it really was.
    was: Tale,
    /// How much of it, up to 20.
    pub size: i64,
    /// The city it happened to, and when it last did.
    pub from: u32,
    pub at: u64,
    /// How many times it has been passed on. 0 if they were there themselves.
    pub hops: u32,
}

impl Rumor {
    /// How tall the story is: 1 to 3.
    pub fn level(&self) -> i64 {
        1 + (self.size >= 5) as i64 + (self.size >= 12) as i64
    }
}

/// All that a city knows only from others, and what it has to tell them.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Rumors {
    pub known: Vec<Rumor>,
    /// Rivals that friends have warned them about, and until when they mind.
    warned: Vec<(u32, u64)>,
}

impl City {
    pub fn rumors(&self) -> &[Rumor] {
        &self.rumors.known
    }

    /// A giant did something here.
    pub(super) fn witness(&mut self, cfg: &Config, player: &str, deed: Deed, weight: i64) {
        let Some((tale, n)) = Tale::of(deed, weight) else { return };
        let (id, now) = (self.id, self.now);
        if let Some(r) = self.rumors.known.iter_mut().find(|r| r.from == id && r.was == tale && r.player == player) {
            (r.size, r.at) = ((r.size + n).min(BIGGEST), now);
        } else {
            self.note_down(cfg, Rumor { player: player.into(), tale, was: tale, size: n, from: id, at: now, hops: 0 });
        }
    }

    fn note_down(&mut self, cfg: &Config, r: Rumor) {
        let known = &mut self.rumors.known;
        known.push(r);
        if known.len() > cfg.rumors.most {
            let oldest = (0..known.len()).min_by_key(|&i| known[i].at).unwrap();
            known.remove(oldest);
        }
    }

    /// Someone from here has got to another city, and has a lot to tell.
    pub(super) fn gossip(&mut self, to: u32) {
        for r in self.rumors.known.iter().filter(|r| r.from != to) {
            self.outbox.push((self.now, Msg::Send { to, kind: Kind::Rumor { by: self.id, rumor: Box::new(r.clone()) } }));
        }
    }

    /// Someone from another city tells them something, a little bigger than it was.
    pub(super) fn hear(&mut self, cfg: &Config, teller: u32, mut r: Rumor) {
        let c = &cfg.rumors;
        if self.collapsed_at.is_some() || self.pop == 0 || r.from == self.id || r.hops >= c.hops || r.at + c.forget_days * cfg.world.day_ticks <= self.now {
            return;
        }
        // What they heard first is how it was, until there is more to tell.
        let old = self.rumors.known.iter().position(|o| o.from == r.from && o.player == r.player && o.was == r.was);
        if old.is_some_and(|i| self.rumors.known[i].at >= r.at) {
            return;
        }
        if r.hops > 0 && self.rng.percent(c.twist_percent) {
            r.tale = r.tale.twisted();
        }
        r.hops += 1;
        r.size = (r.size + 1 + r.size * c.grow_percent / 100).min(BIGGEST);
        let before = old.map(|i| self.rumors.known.remove(i));
        // The same again is no news.
        if before.is_none_or(|o| (o.tale, o.level()) != (r.tale, r.level())) {
            self.totals.rumors += 1;
            self.news.push(News::Rumor { city: self.id, by: teller, player: r.player.clone(), tale: r.tale, level: r.level() });
        }
        self.note_down(cfg, r);
    }

    /// A giant they have not met stands before them. They may know what to think of it.
    pub(super) fn think_back(&mut self, cfg: &Config, rel: &mut Relation) {
        let c = &cfg.rumors;
        let mut trust = 0;
        let mut tallest: Option<&Rumor> = None;
        let player = rel.player.clone();
        for r in self.rumors.known.iter().filter(|r| r.player == player) {
            trust += r.size * c.trust_each * if r.tale.good() { 1 } else { -1 };
            rel.told(r.tale.theory(), r.level());
            if tallest.is_none_or(|t| r.size > t.size) {
                tallest = Some(r);
            }
        }
        let Some(t) = tallest else { return };
        rel.trust = trust.clamp(-c.trust_most, c.trust_most);
        if rel.trust >= c.calm_trust {
            // This is the one everybody talks about. No need to hide.
            rel.alarm_until = self.now;
        }
        self.news.push(News::Known { city: self.id, player, tale: t.tale, level: t.level() });
    }

    // ---- Warnings ----

    /// A friend has fallen out with them. An ally's quarrel is theirs too, and
    /// anyone else is careful for a while.
    pub(super) fn warn(&mut self, cfg: &Config, by: u32, of: u32) {
        if self.allied_with(by, self.now) {
            return self.hear_of(of);
        }
        let until = self.now + cfg.rumors.forget_days * cfg.world.day_ticks;
        self.rumors.warned.retain(|w| w.0 != of);
        self.rumors.warned.push((of, until));
    }

    pub(super) fn warned_of(&self, other: u32) -> bool {
        self.rumors.warned.iter().any(|w| w.0 == other && w.1 > self.now)
    }

    /// Once a day.
    pub(super) fn forget(&mut self, cfg: &Config) {
        let (now, long) = (self.now, cfg.rumors.forget_days * cfg.world.day_ticks);
        self.rumors.known.retain(|r| r.at + long > now);
        self.rumors.warned.retain(|w| w.1 > now);
    }

    pub(super) fn feed_rumors(&self, add: &mut impl FnMut(i64)) {
        for r in &self.rumors.known {
            for v in [r.tale as i64, r.size, r.from as i64, r.at as i64, r.hops as i64] {
                add(v);
            }
        }
        for w in &self.rumors.warned {
            add(w.0 as i64);
            add(w.1 as i64);
        }
    }
}
