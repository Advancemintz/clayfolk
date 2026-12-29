//! Ways down. Another land lies under the map, and where its clay leaks up there is a seep. Strays come up at
//! seeps, and under each a vein of clay runs down to a crack, which is the door. A city that digs far enough below
//! iron breaks through to it as well. The core only knows where seeps are: what they look like is the game's business.
use crate::rng::Rng;
use crate::world::{Map, Pos, World, distance};

/// A stream of its own, so that a world with seeps draws the same numbers for everything else as one without.
const STREAM: u64 = 0x5EE9;

/// Where the seeps of a map are. They depend on nothing but the seed and the land. The first is the one near
/// the middle.
pub(crate) fn seeps(map: &Map, seed: u64) -> Vec<Pos> {
    let (d, size) = (&map.cfg.doors, map.cfg.world.size);
    if d.spacing == 0 {
        return Vec::new();
    }
    let (mut rng, mid) = (Rng::new(seed, STREAM), size / 2);
    // One near where the world starts, but not right there.
    let far = d.first_within.min(mid - 1).max(3);
    let mut first = (mid + far / 2, mid);
    for _ in 0..200 {
        let len = far / 3 + rng.below(far * 2 / 3 + 1);
        let o = rng.offset(len);
        let p = ((mid + o.0).clamp(0, size - 1), (mid + o.1).clamp(0, size - 1));
        if map.is_land(p) {
            first = p;
            break;
        }
    }
    let mut out = vec![first];
    // One in each square, away from its edges so that no two are close.
    let cells = (size / d.spacing).max(1);
    let (cell, edge) = (size / cells, size / cells / 8);
    for cz in 0..cells {
        for cx in 0..cells {
            for _ in 0..8 {
                let p = (cx * cell + edge + rng.below(cell - 2 * edge), cz * cell + edge + rng.below(cell - 2 * edge));
                if map.is_land(p) && distance(p, first) >= d.spacing / 2 {
                    out.push(p);
                    break;
                }
            }
        }
    }
    out
}

/// From 0 to 99, and always the same for a seep. Those with a low number are open in worlds with few of them.
fn rank(p: Pos) -> i64 {
    Rng::new(p.0 as u64, p.1 as u64).below(100)
}

impl Map {
    /// The seeps that are open with what whoever runs the world has chosen, by number: the first, and as many
    /// in a hundred of the rest as they said.
    pub fn open_seeps(&self) -> impl Iterator<Item = (u32, Pos)> + '_ {
        let percent = self.cfg.settings.seeps;
        self.seeps.iter().enumerate().filter(move |(i, p)| percent > 0 && (*i == 0 || rank(**p) < percent)).map(|(i, p)| (i as u32, *p))
    }
}

impl World {
    /// Where strays who would have appeared at `spot` come up: at an open seep if one is near enough, most of the time.
    pub(crate) fn rise_at(&mut self, spot: Pos) -> Pos {
        let d = &self.map.cfg.doors;
        let near = self.map.open_seeps().map(|s| (distance(s.1, spot), s.1)).filter(|s| s.0 <= d.stray_range).min();
        match near {
            Some((_, seep)) if self.rng.percent(d.stray_percent) => seep,
            _ => spot,
        }
    }
}
