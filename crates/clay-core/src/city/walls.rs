//! City walls. The core counts how much of a wall is up; the game decides
//! where it stands. A better stage brings a better wall, partly made from the
//! old one. A new city starts on its great wall at once, whatever state the old
//! one is in. A city whose ring is finished builds on towards its friends.
//!
//! Walls are counted in visible pieces. One piece of clay makes several, since
//! most of a wall is earth and stone from nearby. A donated piece makes one.
use super::*;
use crate::config::Walls;

/// Visible pieces for each piece of clay.
pub const PER_CLAY: i64 = 4;
/// `target` for builders at the wall, by what they carry.
pub(super) const CLAY: usize = u32::MAX as usize - 1;
pub(super) const STONE: usize = u32::MAX as usize - 2;
pub(super) const WOOD: usize = u32::MAX as usize - 3;

#[derive(Clone, Default, Debug, Serialize, Deserialize)]
pub struct Wall {
    /// The stage it was planned for, or 0 for none.
    pub tier: usize,
    /// A great city has a second one, around all its districts.
    #[serde(default)]
    pub outer: bool,
    /// Pieces up around the city.
    pub pieces: i64,
    /// How many of those have been knocked out and not replaced yet.
    #[serde(default)]
    pub broken: i64,
    /// Clay in all of it, long walls included.
    pub clay: i64,
    /// Pieces builders are bringing now.
    reserved: i64,
    /// Donated pieces waiting to be used.
    pub stone: i64,
    pub wood: i64,
    pub links: Vec<Link>,
}

/// A long wall towards a friend. See `border.rs` for which.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Link {
    pub to: u32,
    pub end: Pos,
    pub pieces: i64,
    pub total: i64,
    /// How many of the pieces have been knocked out and not replaced yet.
    #[serde(default)]
    pub broken: i64,
}

impl Wall {
    /// Pieces in all around the city, long walls aside.
    pub fn ring(&self, w: &Walls) -> i64 {
        w.pieces[self.tier] * if self.outer { w.outer_percent } else { 100 } / 100
    }
    /// Stone or wood it could still use, on top of what has been given.
    pub(super) fn wants(&self, w: &Walls) -> i64 {
        if self.tier == 0 { 0 } else { (self.need(w) - self.stone - self.wood).max(0) }
    }
    pub fn finished(&self, w: &Walls) -> bool {
        self.pieces >= self.ring(w)
    }
    pub(super) fn need(&self, w: &Walls) -> i64 {
        (self.ring(w) - self.pieces).max(0) + self.broken + self.links.iter().map(|l| l.total - l.pieces + l.broken).sum::<i64>() - self.reserved
    }
    /// The first part of a great wall, which does not wait for a full store.
    fn starting(&self, w: &Walls) -> bool {
        self.tier == CITY && self.pieces * 100 < w.pieces[CITY] * w.start_percent
    }
    /// Takes out the clay in that many of the pieces that are up.
    fn take_clay(&mut self, pieces: i64) -> i64 {
        let up = self.pieces - self.broken + self.links.iter().map(|l| l.pieces - l.broken).sum::<i64>();
        let clay = if up > 0 { self.clay * pieces.min(up) / up } else { 0 };
        self.clay -= clay;
        clay
    }
    /// How much harder it makes the city to take, in percent.
    pub(super) fn guard(&self, w: &Walls) -> i64 {
        let (inner, all) = (w.pieces[self.tier], self.ring(w));
        if self.tier == 0 {
            return 0;
        }
        let up = self.pieces - self.broken;
        // A second wall helps half as much again.
        let second = if self.outer { (up - inner).clamp(0, all - inner) * 50 / (all - inner) } else { 0 };
        w.defense_percent[self.tier] * (up.min(inner) * 100 / inner + second) / 100
    }
}

impl City {
    pub fn wall(&self) -> &Wall {
        &self.wall
    }

    /// Once a day: plans a better wall, or a longer one.
    pub(super) fn consider_wall(&mut self, cfg: &Config) {
        let w = &cfg.walls;
        let great = self.stage == CITY && self.wall.tier < CITY;
        if !great && !self.wall.finished(w) {
            return;
        }
        if self.stage > self.wall.tier && w.pieces[self.stage] > 0 {
            self.wall.tier = self.stage;
            // There is nothing to take over from a hole.
            self.wall.pieces -= std::mem::take(&mut self.wall.broken);
        } else if self.wall.tier == CITY && !self.wall.outer && self.districts >= cfg.districts.great {
            self.wall.outer = true;
        } else if self.stage >= TOWN && self.wall.tier == self.stage {
            self.send(Msg::Ally { reach: w.link_reach });
        }
    }

    pub(crate) fn link(&mut self, w: &Walls, to: u32, end: Pos) {
        let total = distance(self.pos, end) * w.link_pieces;
        self.wall.links.push(Link { to, end, pieces: 0, total, broken: 0 });
    }

    /// Something to do at the wall: what to carry and how much. Donated
    /// material goes first. Clay is used only when there is plenty.
    pub(super) fn wall_work(&mut self, cfg: &Config) -> Option<(usize, i64)> {
        let w = &cfg.walls;
        let trip = cfg.work.build_pieces * PER_CLAY;
        let need = self.wall.need(w).min(trip);
        let hurry = 1 + (self.plan == Plan::Recover) as i64;
        let crew = (self.pop * w.builders_percent * hurry / 100).max(1);
        if self.wall.tier == 0 || need <= 0 || self.hungry_days > 0 || self.wall.reserved >= crew * trip {
            return None;
        }
        // Early walls are mostly wood, later ones stone.
        let (stone, wood) = ((STONE, self.wall.stone), (WOOD, self.wall.wood));
        let order = if self.wall.tier <= VILLAGE { [wood, stone] } else { [stone, wood] };
        if let Some((what, have)) = order.into_iter().find(|o| o.1 > 0) {
            let load = need.min(have);
            *self.donated(what) -= load;
            self.wall.reserved += load;
            return Some((what, load));
        }
        let load = (need + PER_CLAY - 1) / PER_CLAY;
        let days = cfg.clay.lookahead_days[self.stage];
        let plenty = (self.wall.starting(w) || self.stock * 100 / w.store_percent.max(1) >= self.storage(cfg))
            && self.stock - load >= self.reserve(cfg)
            && self.prospects(cfg, days) - load >= self.upkeep(cfg, self.pop, days);
        if !plenty {
            return None;
        }
        self.stock -= load;
        self.carried += load;
        self.wall.reserved += load * PER_CLAY;
        Some((CLAY, load))
    }

    fn donated(&mut self, what: usize) -> &mut i64 {
        if what == WOOD { &mut self.wall.wood } else { &mut self.wall.stone }
    }

    /// A load arrives at the wall.
    pub(super) fn wall_built(&mut self, cfg: &Config, what: usize, load: i64) {
        let pieces = if what == CLAY {
            self.carried -= load;
            self.wall.clay += load;
            load * PER_CLAY
        } else {
            load
        };
        self.wall.reserved -= pieces;
        self.raise_wall(cfg, pieces);
    }

    /// Holes come first, then the rest of the ring, then holes in the long walls, then the rest of those in order.
    fn raise_wall(&mut self, cfg: &Config, mut pieces: i64) {
        let mended = pieces.min(self.wall.broken);
        self.wall.broken -= mended;
        pieces -= mended;
        let gap = (self.wall.ring(&cfg.walls) - self.wall.pieces).max(0);
        if gap > 0 && pieces >= gap {
            self.news.push(News::Wall { city: self.id, tier: self.wall.tier });
        }
        self.wall.pieces += pieces.min(gap);
        pieces -= pieces.min(gap);
        for l in &mut self.wall.links {
            let n = pieces.min(l.broken);
            l.broken -= n;
            pieces -= n;
        }
        for l in &mut self.wall.links {
            let n = pieces.min(l.total - l.pieces);
            l.pieces += n;
            pieces -= n;
        }
    }

    /// A builder never got there.
    pub(super) fn wall_dropped(&mut self, what: usize, load: i64) {
        if what == CLAY {
            self.carried -= load;
            self.stock += load;
            self.wall.reserved -= load * PER_CLAY;
        } else {
            *self.donated(what) += load;
            self.wall.reserved -= load;
        }
    }

    /// Defenders' skill behind the wall. It holds back soldiers, but golems
    /// step over it. `left` is how much of it still stands in the way, in percent.
    pub(super) fn walled(&self, cfg: &Config, skill: i64, them: &Force, left: i64) -> i64 {
        skill + skill * self.wall.guard(&cfg.walls) * left / 100 * them.soldiers / (100 * them.units(cfg).max(1))
    }

    /// Attackers who win leave a hole.
    pub(super) fn breach(&mut self, cfg: &Config) {
        let lost = self.wall.pieces * cfg.walls.breach_percent / 100;
        if lost > 0 {
            let clay = self.wall.take_clay(lost);
            self.wall.pieces -= lost;
            self.wall.broken = self.wall.broken.min(self.wall.pieces);
            self.totals.ruins += clay;
        }
    }

    /// Everything is left behind. Returns the clay in it.
    pub(super) fn leave_wall(&mut self) -> i64 {
        std::mem::take(&mut self.wall).clay
    }

    // ---- What happens in the game ----

    /// Someone knocks pieces out of the ring. Returns the clay that was in them.
    pub(crate) fn hole(&mut self, pieces: i64) -> i64 {
        let lost = pieces.clamp(0, self.wall.pieces - self.wall.broken);
        let clay = self.wall.take_clay(lost);
        self.wall.broken += lost;
        clay
    }

    /// The same for its long wall to another city.
    pub(crate) fn long_hole(&mut self, to: u32, pieces: i64) -> i64 {
        let Some(k) = self.wall.links.iter().position(|l| l.to == to) else { return 0 };
        let lost = pieces.clamp(0, self.wall.links[k].pieces - self.wall.links[k].broken);
        let clay = self.wall.take_clay(lost);
        self.wall.links[k].broken += lost;
        clay
    }

    pub(crate) fn donate(&mut self, stone: i64, wood: i64) {
        self.wall.stone += stone;
        self.wall.wood += wood;
    }

    /// A finished wall from nowhere. Returns the clay it brought.
    pub(crate) fn grant_wall(&mut self, cfg: &Config, tier: usize) -> i64 {
        if cfg.walls.pieces[tier] > 0 {
            self.wall.tier = self.wall.tier.max(tier);
        }
        let need = self.wall.need(&cfg.walls).max(0);
        let clay = need / PER_CLAY;
        self.wall.clay += clay;
        self.raise_wall(cfg, need);
        clay
    }
}
