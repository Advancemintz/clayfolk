//! Soldiers who belong to no city. They come up at a seep near explored land, or anywhere in it, wander, and
//! may join a city, fight, band together, found a camp or die out.
use crate::city::{City, Kind};
use crate::news::News;
use crate::world::{NOBODY, Pos, World, distance};
use crate::rng::Rng;

#[derive(serde::Serialize, serde::Deserialize)]
pub struct Band {
    pub pos: Pos,
    pub members: i64,
    pub stock: i64,
    /// Steps left before they start to crumble.
    pub patience: i64,
    /// The city that last turned them out, which they stay away from.
    pub avoid: u32,
}

#[derive(Clone, Copy, Default, Debug, serde::Serialize, serde::Deserialize)]
pub struct StrayTotals {
    pub appeared: i64,
    pub turned_out: i64,
    pub founders: i64,
    pub camps: i64,
    pub fights: i64,
    pub attacks: i64,
    pub died: i64,
    /// Strays who found nothing and went home again, once there was a home to go back to.
    #[serde(default)]
    pub home: i64,
    /// Clay that came back into the ground near seeps.
    #[serde(default)]
    pub refilled: i64,
}

#[derive(Default, serde::Serialize, serde::Deserialize)]
pub struct Strays {
    pub bands: Vec<Band>,
    pub totals: StrayTotals,
    /// Clay lost with strays who died.
    pub used: i64,
    pub next_at: u64,
    /// The kiln parties of the Legion, which are nobody's soldiers either. Missing in worlds from before there were any.
    #[serde(default)]
    pub legion: crate::legion::Legion,
}

impl Strays {
    pub fn add(&mut self, pos: Pos, members: i64, stock: i64, patience: i64, avoid: u32) {
        self.bands.push(Band { pos, members, stock, patience, avoid });
    }
    pub fn clay(&self, body: i64) -> i64 {
        self.bands.iter().map(|b| b.members * body + b.stock).sum::<i64>() + self.legion.clay(body)
    }
}

impl World {
    /// How far from the middle of the map players have been so far.
    fn explored(&self) -> i64 {
        let w = &self.map.cfg.world;
        (w.explored_start + w.explored_per_day * (self.now / w.day_ticks) as i64).min(w.size / 2).min(self.map.cfg.settings.reach)
    }

    pub(crate) fn explored_spot(&mut self) -> Pos {
        let (r, mid) = (self.explored(), self.map.cfg.world.size / 2);
        let mut spot = (mid, mid);
        for _ in 0..200 {
            spot = (mid - r + self.rng.below(2 * r), mid - r + self.rng.below(2 * r));
            if self.map.is_land(spot) {
                break;
            }
        }
        spot
    }

    /// Moves every band once and lets new ones appear.
    pub(crate) fn step_strays(&mut self) {
        let s = self.map.cfg.strays.clone();
        self.strays.next_at += s.step_ticks;
        self.spawn_strays();
        self.step_legion();
        self.step_seeps();

        let mut bands = std::mem::take(&mut self.strays.bands);
        for i in 0..bands.len() {
            if bands[i].members > 0 {
                self.move_band(&mut bands, i);
            }
        }
        bands.retain(|b| b.members > 0);
        self.strays.bands = bands;
    }

    fn spawn_strays(&mut self) {
        let (s, w) = (self.map.cfg.strays.clone(), &self.map.cfg.world);
        let steps = (w.day_ticks / s.step_ticks) as i64;
        // Packs per day are spread evenly over the day's steps.
        let a_day = s.packs_per_day * self.map.cfg.settings.camps / 100;
        let mut packs = a_day / steps;
        packs += (self.rng.below(steps) < a_day % steps) as i64;
        for _ in 0..packs {
            if self.strays.bands.len() >= s.max_bands {
                return;
            }
            let spot = self.explored_spot();
            let pos = self.rise_at(spot);
            let members = 1 + self.rng.below(s.pack_max);
            let stock = members * s.carry_pieces;
            self.strays.add(pos, members, stock, s.patience_steps, NOBODY);
            self.strays.totals.appeared += members;
            self.arrived += stock + members * self.map.cfg.clay.soldier_pieces;
        }
    }

    fn lose_strays(&mut self, b: &mut Band, n: i64) {
        let n = n.min(b.members);
        b.members -= n;
        self.strays.totals.died += n;
        self.strays.used += n * self.map.cfg.clay.soldier_pieces;
        if b.members == 0 {
            self.strays.used += std::mem::take(&mut b.stock);
        }
    }

    fn move_band(&mut self, bands: &mut [Band], i: usize) {
        let s = self.map.cfg.strays.clone();
        let size = self.map.cfg.world.size;
        let o = self.rng.offset(s.walk);
        let b = &mut bands[i];
        b.pos = ((b.pos.0 + o.0).clamp(0, size - 1), (b.pos.1 + o.1).clamp(0, size - 1));
        b.patience -= 1;
        // Hunters take them, and those who find nothing slowly crumble. With the King below broken, some of those
        // go home instead: they came to see the land of giants, and have seen it.
        let hunted = self.rng.percent(s.hunted_percent);
        if hunted || b.patience < 0 {
            let home = !hunted && self.map.cfg.settings.ended() && (b.patience.unsigned_abs() + b.pos.0 as u64) % 100 < self.map.cfg.doors.home_percent as u64;
            self.lose_strays(b, 1);
            if home {
                self.strays.totals.died -= 1;
                self.strays.totals.home += 1;
            }
            if b.members == 0 {
                return;
            }
        }
        if self.meet_city(b) {
            return;
        }
        let (pos, members) = (bands[i].pos, bands[i].members);
        let other = (0..bands.len()).filter(|&j| j != i && bands[j].members > 0)
            .map(|j| (distance(pos, bands[j].pos), j))
            .filter(|d| d.0 <= s.notice).min();
        if let Some((_, j)) = other {
            self.meet_band(bands, i, j);
        } else if members >= s.founders && self.rng.percent(s.found_percent) && self.can_settle(pos) {
            let b = &mut bands[i];
            let (n, stock) = (std::mem::take(&mut b.members), std::mem::take(&mut b.stock));
            self.found_camp(pos, n, stock, None);
            self.strays.totals.camps += 1;
            self.strays.totals.founders += n;
        }
    }

    /// Joins or attacks the nearest city in sight. True if the band is busy.
    fn meet_city(&mut self, b: &mut Band) -> bool {
        let s = &self.map.cfg.strays;
        let near = self.cities.iter()
            .filter(|c| c.collapsed_at.is_none() && c.id != b.avoid)
            .map(|c| (distance(c.pos, b.pos), c.id))
            .filter(|d| d.0 <= s.notice).min();
        let Some((_, city)) = near else { return false };
        let weak = self.cities[city as usize].population() <= b.members * s.bold_ratio;
        let fight = weak && self.rng.percent(self.map.cfg.settings.fight(s.fight_percent));
        let (members, stock) = (std::mem::take(&mut b.members), std::mem::take(&mut b.stock));
        let kind = if fight {
            self.strays.totals.attacks += 1;
            Kind::Ambush { members, stock }
        } else {
            Kind::Join { members, stock }
        };
        self.post(city, self.now, kind);
        true
    }

    fn meet_band(&mut self, bands: &mut [Band], i: usize, j: usize) {
        if !self.rng.percent(self.map.cfg.settings.fight(self.map.cfg.strays.fight_percent)) {
            let (n, stock) = (std::mem::take(&mut bands[j].members), std::mem::take(&mut bands[j].stock));
            let patience = bands[j].patience;
            bands[i].members += n;
            bands[i].stock += stock;
            bands[i].patience = bands[i].patience.max(patience);
            return;
        }
        // A brawl: one falls at a time until a side is gone or loses heart.
        self.strays.totals.fights += 1;
        let c = &self.map.cfg.clay;
        let (body, dropped) = (c.soldier_pieces, c.fallen_pieces);
        let half = (bands[i].members / 2, bands[j].members / 2);
        while bands[i].members > half.0 && bands[j].members > half.1 {
            let total = bands[i].members + bands[j].members;
            let (lose, gain) = if self.rng.below(total) < bands[i].members { (j, i) } else { (i, j) };
            bands[lose].members -= 1;
            bands[gain].stock += dropped;
            self.strays.used += body - dropped;
            self.strays.totals.died += 1;
            if bands[lose].members == 0 {
                bands[gain].stock += std::mem::take(&mut bands[lose].stock);
            }
        }
    }

    /// Room for another camp here, with unclaimed clay in walking distance.
    fn can_settle(&self, pos: Pos) -> bool {
        let w = &self.map.cfg.world;
        let living = || self.cities.iter().filter(|c| c.collapsed_at.is_none());
        let mut clay = false;
        self.map.deposits_near(pos, w.camp_clay_max, |d| clay |= self.unclaimed(d) >= w.deposit_min_blocks * 64);
        clay && self.map.is_land(pos) && self.map.cfg.settings.room_for_camp(&self.map.cfg, living().count(), pos) && living().all(|c| distance(c.pos, pos) >= w.camp_spacing)
    }

    /// Which faction a new camp here belongs to. Some take after the nearest city.
    fn colour(&mut self, pos: Pos) -> usize {
        // Those that a new game begins with are all different.
        if self.now == 0 && self.map.land.is_some() && self.cities.len() < self.map.cfg.factions.len() {
            let free: Vec<_> = (0..self.map.cfg.factions.len()).filter(|f| self.cities.iter().all(|c| c.faction != *f)).collect();
            return free[self.rng.below(free.len() as i64) as usize];
        }
        let near = self.cities.iter().filter(|c| c.collapsed_at.is_none()).min_by_key(|c| (distance(c.pos, pos), c.id)).map(|c| c.faction);
        match near {
            Some(f) if self.rng.percent(self.map.cfg.strays.kin_percent) => f,
            _ => self.rng.below(self.map.cfg.factions.len() as i64) as usize,
        }
    }

    pub(crate) fn found_camp(&mut self, pos: Pos, soldiers: i64, stock: i64, faction: Option<usize>) -> u32 {
        let id = self.cities.len() as u32;
        let faction = faction.filter(|f| *f < self.map.cfg.factions.len()).unwrap_or_else(|| self.colour(pos));
        let rng = Rng::new(self.seed, id as u64);
        self.cities.push(City::new(&self.map, id, faction, pos, self.now, soldiers, stock, rng));
        self.note(News::Founded { city: id });
        id
    }

    /// In the game, one camp starts a short walk from where players appear,
    /// already knowing of clay close by, so there is something to find.
    fn camp_near_players(&mut self) {
        let (mid, w) = (self.map.cfg.world.size / 2, self.map.cfg.world.clone());
        let near = |w: &mut World, from: Pos, least: i64, most: i64| {
            for reach in 0..200 {
                let d = least + w.rng.below(most - least + 1) + reach * 2;
                let o = w.rng.offset(d);
                let p = (from.0 + o.0, from.1 + o.1);
                if w.map.is_land(p) {
                    return p;
                }
            }
            (from.0 + least, from.1)
        };
        let pos = near(self, (mid, mid), 70, 110);
        let clay = near(self, pos, 32, 48);
        let dep = self.add_deposit(clay, 90 * crate::BLOCK);
        let camp = self.found_camp(pos, w.camp_soldiers, w.starter_pieces, None);
        self.cities[camp as usize].learn(dep);
    }

    /// A camp a player made starts with free clay it knows of, like the first
    /// camp does. If there is none within a short walk, some turns up.
    pub(crate) fn show_clay(&mut self, camp: u32) {
        const WALK: i64 = 90;
        let pos = self.cities[camp as usize].pos;
        let mut near = Vec::new();
        self.map.deposits_near(pos, WALK, |d| near.push(d));
        let free = near.into_iter().filter(|&d| self.deposit_left(d).1.is_none() && self.deposit_left(d).0 >= 30 * crate::BLOCK)
            .min_by_key(|&d| crate::world::distance(pos, self.map.deposits[d as usize].pos));
        let dep = free.unwrap_or_else(|| {
            let o = self.rng.offset(40);
            let pieces = 60 * crate::BLOCK;
            self.arrived += pieces;
            let edge = self.map.cfg.world.size - 1;
            self.add_deposit(((pos.0 + o.0).clamp(0, edge), (pos.1 + o.1).clamp(0, edge)), pieces)
        });
        self.cities[camp as usize].learn(dep);
    }

    /// The camps a new world begins with, placed near clay.
    pub(crate) fn starting_camps(&mut self) {
        let w = self.map.cfg.world.clone();
        let mut spacing = w.camp_spacing;
        if self.map.land.is_some() {
            self.camp_near_players();
        }
        while self.cities.len() < w.starting_camps {
            let mut placed = false;
            for _ in 0..500 {
                let pos = self.explored_spot();
                let mut clay = false;
                self.map.deposits_near(pos, w.camp_clay_max, |_| clay = true);
                if clay && self.cities.iter().all(|c| distance(c.pos, pos) >= spacing) {
                    self.found_camp(pos, w.camp_soldiers, w.starter_pieces, None);
                    placed = true;
                    break;
                }
            }
            if !placed {
                spacing = spacing * 9 / 10; // crowded, or little clay about
                assert!(spacing > 0 || !self.map.deposits.is_empty(), "nowhere to place a camp");
            }
        }
    }
}
