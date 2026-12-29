//! Players who march with a ruler. When a subject has broken away and its old
//! ruler sends an army to bring it back, a giant that ruler trusts can stand
//! with the army outside. That counts like standing by the city does for the
//! other side: they give in sooner, and fight against worse odds. The ruler
//! thinks better of the giant for it, and the city worse.
use super::campaign::{Demand, Goal};
use super::*;
use crate::World;
use crate::opinion::Deed;

/// A giant among the besiegers, for as long as it is seen there.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub(super) struct Rank {
    player: String,
    until: u64,
}

impl World {
    /// A player stands with the army outside this city.
    pub(crate) fn join_ranks(&mut self, city: u32, player: &str) {
        let (me, cfg, now) = (&self.cities[city as usize], &self.map.cfg, self.now);
        let Some(d) = me.demand().copied().filter(|d| me.won_back_by(d)) else { return };
        let lord = &self.cities[d.from as usize];
        if lord.collapsed_at.is_some() || !lord.relations.iter().any(|r| r.player == player && r.trust >= cfg.sides.trust) {
            return;
        }
        let until = now + cfg.campaigns.demand_ticks / 4;
        let me = &mut self.cities[city as usize];
        if let Some(r) = me.ranks.iter_mut().find(|r| r.player == player) {
            r.until = until;
            return;
        }
        me.wind(now);
        me.ranks.push(Rank { player: player.into(), until });
        me.judge(cfg, now, player, Deed::Punch, 1);
        let lord = &mut self.cities[d.from as usize];
        lord.wind(now);
        lord.judge(cfg, now, player, Deed::Guard, 1);
        self.note(News::InRanks { city, from: d.from, player: player.into() });
    }
}

impl City {
    /// Whether this army is their old ruler's, come to rule them again.
    pub(super) fn won_back_by(&self, d: &Demand) -> bool {
        d.goal == Goal::Rule && self.old_lord == Some(d.from)
    }

    /// Soldiers that whoever stands with the army outside is worth. Like by the city, more than one count for no more.
    pub(super) fn in_their_ranks(&self, cfg: &Config) -> i64 {
        if self.ranks.iter().any(|r| r.until > self.now) { cfg.campaigns.giant_units } else { 0 }
    }

    pub(super) fn feed_ranks(&self, add: &mut impl FnMut(i64)) {
        if let Some(l) = self.old_lord {
            add(l as i64);
        }
        for r in &self.ranks {
            add(r.until as i64);
        }
    }
}
