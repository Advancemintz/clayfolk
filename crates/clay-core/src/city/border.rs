//! The Great Wall. A city that has finished the wall around itself builds on
//! towards others. In an empire that is not just towards whoever is nearest: its
//! members join their pieces into one line along the border, from each outlying
//! city to the next, whatever their factions. A member too small to build is
//! joined up by its neighbours. Towns help with the border too.
use super::*;
use crate::World;
use crate::world::distance;

/// How far along an empire is with the wall around it.
#[derive(Clone, Copy, Default, Debug, PartialEq, Eq, Serialize)]
pub struct Border {
    /// Stretches between two cities that stand, and in all.
    pub done: usize,
    pub all: usize,
    /// Blocks of wall that stand.
    pub blocks: i64,
}

impl World {
    /// The stretches along the border of whoever this city rules, each once. None for less than a capital.
    pub fn border(&self, top: u32) -> Vec<(u32, u32)> {
        if !self.capital(top) {
            return Vec::new();
        }
        let mut all: Vec<(Pos, u32)> = self.cities.iter()
            .filter(|c| c.liege() == top && c.stage > 0 && c.standing()).map(|c| (c.pos, c.id)).collect();
        all.sort_unstable();
        if all.len() < 3 {
            return Vec::new();
        }
        // Around the outside. Whoever is right on the line is part of it.
        let side = |some: &mut dyn Iterator<Item = &(Pos, u32)>| {
            let mut out: Vec<(Pos, u32)> = Vec::new();
            for &p in some {
                while let [.., a, b] = out[..] && turn(a.0, b.0, p.0) < 0 {
                    out.pop();
                }
                out.push(p);
            }
            out
        };
        let (there, back) = (side(&mut all.iter()), side(&mut all.iter().rev()));
        let mut pairs: Vec<(u32, u32)> = there.windows(2).chain(back.windows(2)).map(|w| (w[0].1.min(w[1].1), w[0].1.max(w[1].1))).collect();
        pairs.sort_unstable();
        pairs.dedup();
        pairs.retain(|p| distance(self.cities[p.0 as usize].pos, self.cities[p.1 as usize].pos) <= self.map.cfg.walls.link_reach);
        pairs
    }

    /// The long wall between two cities, if either has begun one.
    fn between(&self, a: u32, b: u32) -> Option<&walls::Link> {
        let from = |a: u32, b: u32| {
            let end = self.cities[b as usize].pos;
            self.cities[a as usize].wall.links.iter().find(move |l| l.to == b && l.end == end)
        };
        from(a, b).or_else(|| from(b, a))
    }

    pub fn border_wall(&self, top: u32) -> Border {
        let all = self.border(top);
        let done: Vec<_> = all.iter().filter_map(|p| self.between(p.0, p.1)).filter(|l| l.pieces >= l.total).collect();
        let per = self.map.cfg.walls.link_pieces.max(1);
        Border { done: done.len(), all: all.len(), blocks: done.iter().map(|l| l.total / per).sum() }
    }

    /// A city with nothing left to do on its own wall looks for where to build on.
    pub(crate) fn build_on(&mut self, from: u32, reach: i64) {
        self.give_up_links(from);
        let a = &self.cities[from as usize];
        let top = a.liege();
        self.count_border(top);
        let a = &self.cities[from as usize];
        if a.wall.links.iter().any(|l| l.pieces < l.total) {
            return;
        }
        let far = |id: u32| (distance(a.pos, self.cities[id as usize].pos), id);
        let next = self.border(top).into_iter().filter(|p| p.0 == from || p.1 == from)
            .map(|p| if p.0 == from { p.1 } else { p.0 }).filter(|&to| self.between(from, to).is_none()).map(far).min();
        // Otherwise a city builds to the nearest settled friend not joined already, from either side.
        let joined = |a: &City, b: &City| a.wall.links.iter().any(|l| l.to == b.id);
        let best = next.or_else(|| {
            self.cities.iter().filter(|_| a.stage == CITY && a.wall.links.len() < self.map.cfg.walls.links)
                .filter(|c| c.id != from && a.friends_with(c) && c.stage > 0 && c.collapsed_at.is_none())
                .filter(|c| !joined(a, c) && !joined(c, a)).map(|c| far(c.id)).filter(|c| c.0 <= reach).min()
        });
        if let Some((_, to)) = best {
            let end = self.cities[to as usize].pos;
            self.cities[from as usize].link(&self.map.cfg.walls, to, end);
        }
    }

    /// Nobody goes on with half a wall towards an enemy, or to where nobody lives any more.
    fn give_up_links(&mut self, from: u32) {
        let a = &self.cities[from as usize];
        let keep: Vec<bool> = a.wall.links.iter().map(|l| {
            let b = &self.cities[l.to as usize];
            l.pieces >= l.total || b.collapsed_at.is_none() && b.pos == l.end && a.friends_with(b)
        }).collect();
        let mut keep = keep.into_iter();
        self.cities[from as usize].wall.links.retain(|_| keep.next().unwrap());
    }

    /// News for everyone once it is whole.
    fn count_border(&mut self, top: u32) {
        let b = self.border_wall(top);
        let whole = b.all > 1 && b.done == b.all;
        let had = std::mem::replace(&mut self.cities[top as usize].walled_in, whole);
        if whole && !had {
            self.cities[top as usize].totals.great_walls += 1;
            self.note(News::GreatWall { city: top, cities: b.all, blocks: b.blocks });
        }
    }
}

/// Above 0 for a turn to the left on the way from `a` over `b` to `c`, and 0 for none.
fn turn(a: Pos, b: Pos, c: Pos) -> i64 {
    (b.0 - a.0) * (c.1 - a.1) - (b.1 - a.1) * (c.0 - a.0)
}
