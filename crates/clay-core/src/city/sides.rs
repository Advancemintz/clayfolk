//! Players who take a side when a subject is unhappy with the city it answers to.
//!
//! A subject listens to a giant it trusts. It can be talked into staying, and
//! its ruler hears who did that. Or it can be told to go: then it counts on
//! that giant when it weighs up whether it dares to, and if it does break
//! away, its old ruler learns who was behind it.
use super::*;
use crate::World;
use crate::opinion::Deed;

/// What a giant told them.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub(super) struct Side {
    player: String,
    /// To break away, and not to stay.
    free: bool,
    at: u64,
}

impl World {
    /// A player speaks for or against the city this one answers to.
    pub(crate) fn take_side(&mut self, city: u32, player: &str, free: bool) {
        let (me, cfg, now) = (&self.cities[city as usize], &self.map.cfg, self.now);
        let s = &cfg.sides;
        let trusted = me.relations.iter().any(|r| r.player == player && r.trust >= s.trust);
        let Some(top) = me.overlord.filter(|_| trusted && me.bond.unrest >= s.uneasy && !me.told_by(cfg, now).any(|p| p == player)) else { return };
        let me = &mut self.cities[city as usize];
        me.wind(now);
        me.sides.retain(|t| t.player != player);
        me.sides.push(Side { player: player.into(), free, at: now });
        me.bond.unrest = (me.bond.unrest + if free { s.urge } else { -s.soothe }).clamp(0, 100);
        if !free {
            let lord = &mut self.cities[top as usize];
            lord.wind(now);
            lord.judge(cfg, now, player, Deed::Guard, 1);
        }
    }

    /// The giants these rebels count on, each of them once.
    pub(super) fn behind(&self, rebels: &[u32]) -> Vec<String> {
        let cfg = &self.map.cfg;
        let mut all: Vec<String> = rebels.iter().map(|&r| &self.cities[r as usize])
            .flat_map(|c| c.sides.iter().filter(|t| t.free && t.lately(cfg, self.now)).map(|t| t.player.clone())).collect();
        all.sort();
        all.dedup();
        all
    }

    /// They broke away. Everyone learns who had a hand in it.
    pub(super) fn thank(&mut self, rebels: &[u32], top: u32, players: &[String]) {
        for p in players {
            let (cfg, now) = (&self.map.cfg, self.now);
            for &r in rebels {
                let c = &mut self.cities[r as usize];
                if c.sides.iter().any(|t| t.free && t.player == *p) {
                    c.judge(cfg, now, p, Deed::Guard, 1);
                }
            }
            self.cities[top as usize].judge(cfg, now, p, Deed::Punch, 1);
            self.note(News::Blamed { city: top, player: p.clone(), of: rebels[0] });
        }
        for &r in rebels {
            self.cities[r as usize].sides.clear();
        }
    }
}

impl Side {
    fn lately(&self, cfg: &Config, now: u64) -> bool {
        now < self.at + cfg.sides.days * cfg.world.day_ticks
    }
}

impl City {
    /// Players it has just listened to, and will not listen to again for a while.
    pub(super) fn told_by<'a>(&'a self, cfg: &Config, now: u64) -> impl Iterator<Item = &'a str> + use<'a> {
        let most = cfg.sides.days * cfg.world.day_ticks;
        self.sides.iter().filter(move |t| now < t.at + most).map(|t| t.player.as_str())
    }

    pub(super) fn feed_sides(&self, add: &mut impl FnMut(i64)) {
        for t in &self.sides {
            add(t.at as i64 * 2 + t.free as i64);
        }
    }
}
