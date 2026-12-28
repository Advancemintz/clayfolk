//! Living walls. Guards on a long wall see an army coming and light a fire. The
//! next city along the wall sees that and lights its own, and so on. A warned
//! city fights better and falls for no tricks. Rivals' caravans that come through
//! a long wall leave a part of their load at the gate.
use super::trade::Load;
use super::*;
use crate::world::World;

/// The last warning a city had.
#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Watch {
    /// The fires burn until then.
    pub lit_until: u64,
    /// And until then everyone is on their guard.
    pub ready_until: u64,
}

/// What a caravan paid at a gate.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Paid {
    pub from: u32,
    pub load: Load,
}

/// A gate on the way of a caravan.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Toll {
    /// Whose wall it is.
    pub to: u32,
    /// How far along the way, in thousandths.
    pub at: i64,
}

impl City {
    pub fn watch(&self) -> Watch {
        self.watch
    }

    pub(super) fn on_guard(&self) -> bool {
        self.now < self.watch.ready_until
    }

    /// Someone saw an army on its way to `of`, which gets there at `lands`.
    pub(super) fn warned(&mut self, cfg: &Config, of: u32, foe: u32, lands: u64) {
        if self.collapsed_at.is_some() || self.marching {
            return;
        }
        let news = self.now >= self.watch.lit_until;
        self.watch.lit_until = self.watch.lit_until.max(lands + cfg.living.burn_ticks);
        self.watch.ready_until = self.watch.ready_until.max(lands + cfg.living.ready_ticks);
        if news {
            self.totals.warnings += 1;
            self.news.push(News::Beacon { city: self.id, of, foe });
        }
    }

    /// The caravan that left then is at the gate of that city's wall.
    pub(super) fn toll_due(&mut self, cfg: &Config, left: u64, to: u32) {
        let Some(c) = self.trade.caravan.as_mut().filter(|c| c.trip.left == left && c.trip.load.n > 1) else { return };
        let load = Load { n: (c.trip.load.n * cfg.living.toll_percent / 100).clamp(1, c.trip.load.n - 1), ..c.trip.load };
        c.trip.load.n -= load.n;
        self.totals.tolls += 1;
        self.send_at(self.now, to, Kind::Paid(Paid { from: self.id, load }));
    }

    pub(super) fn toll_paid(&mut self, p: Paid) {
        if self.collapsed_at.is_some() {
            return self.spill(p.load);
        }
        self.keep(p.load);
        self.news.push(News::Toll { city: self.id, from: p.from, load: p.load });
    }

    pub(super) fn feed_watch(&self, add: &mut impl FnMut(i64)) {
        if self.watch.ready_until > 0 {
            add(self.watch.lit_until as i64);
            add(self.watch.ready_until as i64);
        }
    }
}

impl World {
    /// Whether these two have a finished long wall between them and are still friends.
    fn walled_to(&self, a: &City, b: &City) -> bool {
        let whole = |a: &City, b: &City| a.wall.links.iter().any(|l| l.to == b.id && l.pieces >= l.total);
        b.collapsed_at.is_none() && a.friends_with(b) && (whole(a, b) || whole(b, a))
    }

    /// Passes a warning on from wall to wall. A city without a long wall sees nothing coming.
    pub(crate) fn alarm(&mut self, foe: u32, of: u32, lands: u64) {
        let l = &self.map.cfg.living;
        let first = self.now.max(lands.saturating_sub(l.warn_ticks));
        let (hop, mut seen, mut next) = (l.hop_ticks, vec![(of, 0)], 0);
        while let Some(&(at, hops)) = seen.get(next) {
            next += 1;
            let a = &self.cities[at as usize];
            for b in &self.cities {
                // Nobody is warned about their own army or that of a friend.
                if self.walled_to(a, b) && !b.friends_with(&self.cities[foe as usize]) && seen.iter().all(|s| s.0 != b.id) {
                    seen.push((b.id, hops + 1));
                }
            }
        }
        if seen.len() > 1 {
            for (c, hops) in seen {
                self.post(c, first + hops * hop, Kind::Beacon { of, foe, lands });
            }
        }
    }

    /// The gates of rivals' long walls on the way between two cities, nearest first.
    pub(crate) fn tolls(&self, from: u32, to: u32) -> Vec<Toll> {
        let (a, b) = (&self.cities[from as usize], &self.cities[to as usize]);
        let mut out: Vec<_> = if self.map.cfg.living.toll_percent == 0 { Vec::new() } else {
            self.cities.iter().filter(|c| c.id != to && c.collapsed_at.is_none() && !c.friends_with(a))
                .flat_map(|c| c.wall.links.iter().filter(|l| l.pieces >= l.total).map(move |l| (c, l)))
                .filter_map(|(c, l)| Some(Toll { to: c.id, at: crossing(a.pos, b.pos, c.pos, l.end)? })).collect()
        };
        out.sort_unstable_by_key(|t| (t.at, t.to));
        out
    }
}

/// How far along the way from `a` to `b` it meets the line from `c` to `d`, in thousandths, if it does.
pub fn crossing(a: Pos, b: Pos, c: Pos, d: Pos) -> Option<i64> {
    let cross = |u: Pos, v: Pos| u.0 * v.1 - u.1 * v.0;
    let less = |u: Pos, v: Pos| (u.0 - v.0, u.1 - v.1);
    let (way, wall, gap) = (less(b, a), less(d, c), less(c, a));
    let n = cross(way, wall);
    let (t, s) = (cross(gap, wall) * n.signum(), cross(gap, way) * n.signum());
    (n != 0 && (0..=n.abs()).contains(&t) && (0..=n.abs()).contains(&s)).then(|| t * 1000 / n.abs())
}
