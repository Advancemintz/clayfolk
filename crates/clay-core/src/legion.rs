//! Kiln parties. The Legion of the land below bakes whoever it can take. Once a player has beaten one of its bosses
//! down there, the lands below get harder for it, and it turns to the land above: a party comes up at an open seep,
//! walks to the nearest town, and fights it. If the town loses, some of its people are walked to the kiln and are gone.
//! Parties are bigger for each boss that has fallen. Their random numbers are their own, so a world in which no boss
//! has fallen draws the same numbers for everything else as it always did.
use crate::city::Kind;
use crate::news::News;
use crate::rng::Rng;
use crate::world::{Pos, World, distance};

#[derive(Clone, serde::Serialize, serde::Deserialize)]
pub struct Party {
    pub id: u32,
    pub pos: Pos,
    pub soldiers: i64,
    /// The city it makes for.
    pub to: u32,
}

#[derive(Clone, Copy, Default, Debug, serde::Serialize, serde::Deserialize)]
pub struct LegionTotals {
    pub parties: i64,
    pub soldiers: i64,
    /// Parties that took nobody.
    pub broken: i64,
    /// People of the cities that were baked.
    pub baked: i64,
    /// Of the Legion, in fights with cities and at the hands of players.
    pub fell: i64,
}

#[derive(Default, serde::Serialize, serde::Deserialize)]
pub struct Legion {
    pub parties: Vec<Party>,
    pub totals: LegionTotals,
    /// When the next party comes up, once there is a reason for one.
    pub next_at: Option<u64>,
    pub next_id: u32,
}

impl Legion {
    pub fn clay(&self, body: i64) -> i64 {
        self.parties.iter().map(|p| p.soldiers * body).sum()
    }
}

impl World {
    /// How long the Legion waits between parties, or nothing if it does not come up at all.
    fn legion_wait(&self) -> Option<u64> {
        let (l, s) = (&self.map.cfg.legion, &self.map.cfg.settings);
        (s.acts > 0 && !s.ended() && s.kiln_parties > 0 && !s.peaceful() && l.every_days > 0).then(|| l.every_days * self.map.cfg.world.day_ticks * 100 / s.kiln_parties as u64)
    }

    /// Moves every party once, and lets a new one come up when it is time. Called as often as strays move.
    pub(crate) fn step_legion(&mut self) {
        let s = &self.map.cfg.settings;
        if s.kiln_parties <= 0 || s.peaceful() || s.ended() {
            // The Legion is told to stay below, or its fire is out. Whoever was on the way is gone from up here.
            let body = self.map.cfg.clay.soldier_pieces;
            for p in std::mem::take(&mut self.strays.legion.parties) {
                self.strays.used += p.soldiers * body;
            }
            self.strays.legion.next_at = None;
            return;
        }
        // Before a boss has fallen none come up by themselves. One that was called up for trying things out walks on.
        match self.legion_wait() {
            Some(wait) => {
                let next = *self.strays.legion.next_at.get_or_insert(self.now + wait);
                if self.now >= next {
                    self.strays.legion.next_at = Some(self.now + wait);
                    self.kiln_party(None);
                }
            }
            None => self.strays.legion.next_at = None,
        }
        let walk = self.map.cfg.legion.walk;
        let mut parties = std::mem::take(&mut self.strays.legion.parties);
        parties.retain_mut(|p| {
            let Some(c) = self.cities.get(p.to as usize).filter(|c| c.collapsed_at.is_none() && p.soldiers > 0) else {
                // Nobody left to take: they go back down.
                self.strays.used += p.soldiers * self.map.cfg.clay.soldier_pieces;
                self.strays.legion.totals.broken += 1;
                return false;
            };
            let far = distance(p.pos, c.pos);
            if far <= walk {
                self.post(p.to, self.now, Kind::Kiln { soldiers: p.soldiers });
                return false;
            }
            p.pos = (p.pos.0 + (c.pos.0 - p.pos.0) * walk / far, p.pos.1 + (c.pos.1 - p.pos.1) * walk / far);
            true
        });
        self.strays.legion.parties = parties;
    }

    /// A party comes up at an open seep with a town in reach, and makes for the town nearest to it. With `to`, for
    /// trying things out, at the open seep nearest that city, however far, and for that city. Returns its number.
    pub(crate) fn kiln_party(&mut self, to: Option<u32>) -> Option<u32> {
        let l = self.map.cfg.legion.clone();
        let living = |w: &World, c: u32| w.cities.get(c as usize).is_some_and(|c| c.collapsed_at.is_none() && c.population() > 0);
        let nearest = |w: &World, seep: Pos| w.cities.iter().filter(|c| c.collapsed_at.is_none() && c.population() > 0).map(|c| (distance(c.pos, seep), c.id)).min();
        let (seep, city) = match to {
            Some(c) if living(self, c) => (self.map.open_seeps().map(|s| (distance(s.1, self.cities[c as usize].pos), s.1)).min()?.1, c),
            Some(_) => return None,
            None => {
                let seeps: Vec<(Pos, u32)> = self.map.open_seeps().filter_map(|s| nearest(self, s.1).filter(|n| n.0 <= l.range).map(|n| (s.1, n.1))).collect();
                if seeps.is_empty() {
                    return None;
                }
                let mut rng = Rng::new(self.seed ^ 0x4B49_4C4E_5041_5254, self.strays.legion.next_id as u64);
                seeps[rng.below(seeps.len() as i64) as usize]
            }
        };
        let soldiers = l.soldiers + l.more_soldiers * (self.map.cfg.settings.acts - 1).max(0);
        let id = self.strays.legion.next_id;
        self.strays.legion.next_id += 1;
        self.strays.legion.parties.push(Party { id, pos: seep, soldiers, to: city });
        self.strays.legion.totals.parties += 1;
        self.strays.legion.totals.soldiers += soldiers;
        self.arrived += soldiers * self.map.cfg.clay.soldier_pieces;
        self.note(News::KilnParty { party: id, from: seep, city, soldiers });
        Some(id)
    }

    /// A player struck down this many of a party where it walks. True if there was such a party.
    pub(crate) fn strike_party(&mut self, party: u32, n: i64) -> bool {
        let body = self.map.cfg.clay.soldier_pieces;
        let Some(p) = self.strays.legion.parties.iter_mut().find(|p| p.id == party) else { return false };
        let n = n.clamp(0, p.soldiers);
        p.soldiers -= n;
        self.strays.used += n * body;
        self.strays.legion.totals.fell += n;
        if p.soldiers == 0 {
            self.strays.legion.totals.broken += 1;
            self.strays.legion.parties.retain(|p| p.id != party);
        }
        true
    }
}
