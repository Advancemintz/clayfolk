//! What a city makes of a player, whom it knows only as a giant.
//!
//! It settles on a theory from what it has seen and tries one approach at a
//! time. Failures wear down its confidence until it tries something else.
use crate::config::{Config, Faction};
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Approach {
    Avoid,
    Study,
    Trade,
    DriveOff,
    Kill,
    /// Leave gifts and hope it goes well. Where failed fighters often end up.
    Appease,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Theory {
    /// Still making up their minds.
    Unknown,
    Feeder,
    Disaster,
    Guardian,
    Thief,
    Weather,
}

/// Something a giant did, or how an attempt to deal with it went.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Deed {
    Seen,
    Gift,
    Trade,
    Guard,
    Return,
    Punch,
    Kill,
    Stomp,
    Steal,
    Break,
    Grab,
    /// The city's current approach worked, or did not.
    Success,
    Failure,
    /// It was tried and nothing much happened.
    Nothing,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Relation {
    pub player: String,
    pub met_at: u64,
    pub seen_at: u64,
    pub alarm_until: u64,
    pub theory: Theory,
    pub approach: Approach,
    /// -100 to 100.
    pub trust: i64,
    /// Failures left before giving up, one for each of the faction's approaches.
    confidence: Vec<i64>,
    /// Tries of the current approach that led nowhere.
    idle: i64,
    /// What has been seen, one count for each theory but `Unknown`.
    evidence: [i64; 5],
    faded_at: u64,
}

impl Relation {
    pub fn new(cfg: &Config, f: &Faction, player: &str, now: u64) -> Self {
        Relation {
            player: player.into(), met_at: now, seen_at: now, alarm_until: now + cfg.giants.alarm_ticks,
            theory: Theory::Unknown, approach: f.approaches[0], trust: 0,
            confidence: vec![f.stubborn; f.approaches.len()], idle: 0, evidence: [0; 5], faded_at: now,
        }
    }

    pub fn feed(&self, add: &mut impl FnMut(i64)) {
        for v in [self.seen_at as i64, self.trust, self.theory as i64, self.approach as i64, self.idle] {
            add(v);
        }
        self.confidence.iter().chain(&self.evidence).for_each(|v| add(*v));
    }

    /// Takes in one event. `weight` is its size, such as blocks of clay given.
    pub fn see(&mut self, cfg: &Config, f: &Faction, now: u64, deed: Deed, weight: i64) {
        use Deed::*;
        self.fade(cfg, now);
        self.seen_at = now;
        let w = weight.clamp(1, 10);
        let (trust, clue) = match deed {
            Seen => (0, None),
            Gift => (4 + 2 * w, Some((Theory::Feeder, w))),
            Trade => (8, Some((Theory::Feeder, 1))),
            Guard => (12, Some((Theory::Guardian, 3))),
            Return => (15, Some((Theory::Guardian, 1))),
            Punch => (-8, Some((Theory::Disaster, 1))),
            Kill => (-25, Some((Theory::Disaster, 3))),
            Stomp => (-15, Some((Theory::Disaster, 2))),
            Steal => (-4 * w, Some((Theory::Thief, 2))),
            Break => (-5, Some((Theory::Thief, 1))),
            Grab => (-10, Some((Theory::Thief, 1))),
            Success | Failure | Nothing => (0, None),
        };
        self.trust = (self.trust + trust).clamp(-100, 100);
        if let Some((t, n)) = clue {
            self.evidence[t as usize - 1] += n;
        }
        if now >= self.met_at + cfg.giants.study_ticks {
            if self.evidence.iter().all(|e| *e == 0) {
                self.evidence[Theory::Weather as usize - 1] = 1;
            }
            self.settle();
        }
        let i = f.approaches.iter().position(|a| *a == self.approach).unwrap_or(0);
        match deed {
            Success => {
                self.idle = 0;
                self.confidence[i] = (self.confidence[i] + 1).min(f.stubborn * 2);
            }
            Failure => self.confidence[i] -= 1,
            Nothing => {
                self.idle += 1;
                if self.idle >= cfg.giants.patience {
                    self.idle = 0;
                    self.confidence[i] -= 1;
                }
            }
            // Kindness undermines a fight, and harm undermines a friendship.
            Gift | Trade | Guard | Return if self.hostile() => self.confidence[i] -= 1,
            Punch | Kill | Stomp if !self.hostile() => self.confidence[i] -= 1,
            _ => {}
        }
        self.choose(cfg, f);
    }

    /// Something they had heard before they met.
    pub fn told(&mut self, theory: Theory, n: i64) {
        if theory != Theory::Unknown {
            self.evidence[theory as usize - 1] += n;
        }
    }

    pub fn hostile(&self) -> bool {
        matches!(self.approach, Approach::Kill | Approach::DriveOff)
    }

    fn settle(&mut self) {
        const ALL: [Theory; 5] = [Theory::Feeder, Theory::Disaster, Theory::Guardian, Theory::Thief, Theory::Weather];
        let best = *self.evidence.iter().max().unwrap();
        // Ties keep the current belief, so they do not dither.
        let held = self.theory != Theory::Unknown && self.evidence[self.theory as usize - 1] == best;
        if !held && best > 0 {
            self.theory = ALL[self.evidence.iter().position(|e| *e == best).unwrap()];
        }
    }

    /// Stays the course while there is confidence in it, then takes the
    /// faction's next idea that suits how much the giant is trusted.
    fn choose(&mut self, cfg: &Config, f: &Faction) {
        use Approach::*;
        let fits = |a: Approach, trust: i64| match a {
            Kill => trust < cfg.giants.befriend_trust,
            DriveOff => trust < 5,
            Trade => trust > cfg.giants.forgive_trust,
            Avoid => trust < 10,
            Study | Appease => true,
        };
        let now = f.approaches.iter().position(|a| *a == self.approach);
        if now.is_some_and(|i| self.confidence[i] > 0) && fits(self.approach, self.trust) {
            return;
        }
        self.idle = 0;
        let n = f.approaches.len();
        let from = now.map_or(0, |i| i + 1);
        let next = (0..n).map(|k| (from + k) % n)
            .find(|&i| self.confidence[i] > 0 && fits(f.approaches[i], self.trust));
        if let Some(i) = next {
            self.approach = f.approaches[i];
            return;
        }
        // Out of ideas. Old plans look worth another try.
        self.confidence.fill(f.stubborn);
        let i = (0..n).map(|k| (from + k) % n).find(|&i| fits(f.approaches[i], self.trust));
        self.approach = i.map_or(Avoid, |i| f.approaches[i]);
    }

    /// Trust and grudges fade slowly.
    fn fade(&mut self, cfg: &Config, now: u64) {
        let step = cfg.giants.trust_fades_days as u64 * cfg.world.day_ticks;
        let n = (now - self.faded_at.min(now)) / step;
        self.faded_at += n * step;
        let n = (n as i64).min(self.trust.abs());
        self.trust -= self.trust.signum() * n;
    }
}
