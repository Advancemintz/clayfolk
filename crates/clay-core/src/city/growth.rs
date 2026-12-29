//! Daily upkeep, births, stages, claiming deposits and moving the city.
use super::*;

impl City {
    pub(super) fn daily(&mut self, map: &Map) {
        let cfg = &map.cfg;
        if self.collapsed_at.is_some() {
            return; // moved in with friends since
        }
        self.eaten_today = 0;
        self.night_hunt(cfg);
        self.pay_upkeep(cfg);
        let too_few = self.population() + self.births < cfg.predators.give_up_below;
        // Too few to hold a camp. They ask their friends first, and wait a day
        // for an answer before they scatter.
        let unheard = std::mem::take(&mut self.seeking);
        if self.stage == 0 && too_few && self.away == 0 && self.births == 0 && self.bound_for.is_none()
            && (unheard || !self.seek_refuge(cfg))
        {
            self.dismiss(self.pop);
        }
        if self.pop == 0 && self.births == 0 && self.away == 0 {
            return self.collapse();
        }
        self.at(self.now + cfg.world.day_ticks, Kind::Daily);
        self.update_stage(cfg);
        self.decide(cfg);
        self.consider_birth(cfg);
        self.mend_golems(cfg);
        self.leave_unshaped(cfg);
        if !matches!(self.plan, Plan::Gather | Plan::Join) {
            self.consider_golem(cfg);
        }
        self.gather_day(cfg);
        self.avatar_day(cfg);
        self.labour_day(map);
        self.heart_day(cfg);
        self.wonder_day(cfg);
        self.altar_day(cfg);
        self.labour_in_pit(cfg);
        self.consider_claim(map);
        // Clay of their own is better, if they know where to find it.
        if self.plan == Plan::Join {
            self.seek_refuge(cfg);
        }
        if !self.marching {
            if self.plan != Plan::Recover {
                self.consider_raid(map);
            }
            if matches!(self.plan, Plan::Grow | Plan::Hold) {
                self.consider_war(cfg);
                self.lone_day(cfg);
            }
            self.consider_wall(cfg);
        }
        self.campaign_day(map);
        self.pay_tribute(cfg);
        self.homage_day();
        self.consider_truce(cfg);
        self.trade_day(cfg);
        self.kiln_day(cfg);
        self.post_day(cfg);
        self.forget(cfg);
        self.stable_day(cfg);
        self.posts_day(map);
        self.supply_day(cfg);
        self.lump_day(&map.cfg);
    }

    /// Foxes and cats visit in the dark. Marching bands are just as exposed.
    fn night_hunt(&mut self, cfg: &Config) {
        let p = &cfg.predators;
        if self.rng.below(10_000) < p.night_percent[self.stage] * self.wildness * self.guarded(cfg) / 100 {
            for _ in 0..(1 + self.rng.below(2)).min(self.pop - p.min_population) {
                self.remove_random();
                self.totals.fallen += cfg.clay.soldier_pieces;
                self.totals.eaten += 1;
                self.news.push(News::Eaten { city: self.id });
            }
        }
    }

    fn pay_upkeep(&mut self, cfg: &Config) {
        self.upkeep_due += self.pop * BALL;
        let owed = self.upkeep_due / cfg.clay.upkeep_days;
        self.upkeep_due %= cfg.clay.upkeep_days;
        let paid = owed.min(self.stock);
        self.stock -= paid;
        self.totals.upkeep += paid;
        self.hungry_days = if paid < owed { self.hungry_days + 1 } else { 0 };
        if self.hungry_days > cfg.clay.crack_days {
            let leaving = (self.pop * cfg.clay.leave_percent + 99) / 100;
            self.dismiss(leaving);
        }
    }

    /// These soldiers walk out and become strays.
    fn dismiss(&mut self, n: i64) {
        for _ in 0..n {
            self.remove_random();
        }
        self.totals.left += n as u32;
        self.turn_out(n, 0);
    }

    /// Strays ask to join. Hungry or fallen cities turn them away.
    pub(super) fn join(&mut self, cfg: &Config, members: i64, stock: i64) {
        if self.collapsed_at.is_some() || self.hungry_days > 0 {
            return self.turn_out(members, stock);
        }
        let room = (self.homes_for(cfg) - self.population() - self.births).clamp(0, members);
        if room == 0 {
            return self.turn_out(members, stock);
        }
        for _ in 0..room {
            self.add_soldier();
        }
        self.stock += stock;
        self.totals.joined += room as u32;
        self.turn_out(members - room, 0);
        self.update_stage(cfg);
    }

    fn collapse(&mut self) {
        self.news.push(News::Fell { city: self.id });
        self.end();
    }

    /// Nobody lives here any more.
    pub(super) fn end(&mut self) {
        self.stand_down();
        self.call_back();
        self.demand = None;
        self.send(Msg::Free);
        self.collapsed_at = Some(self.now);
        self.bound_for = None;
        self.totals.ruins += self.mission.take().map_or(0, |m| m.gift);
        self.close_trade();
        self.post = Post::default();
        self.open_stable();
        self.gear = gear::Store::default();
        self.mine = mine::Mine::default();
        self.lull();
        self.lump = waking::Lump::default();
        self.melt_altar();
        self.quit_posts();
        self.stage = 0;
        self.districts = 0;
        self.release_all();
        self.totals.ruins += std::mem::take(&mut self.stock)
            + std::mem::take(&mut self.buildings) + std::mem::take(&mut self.outposts) + self.golem_clay() + std::mem::take(&mut self.tools).clay()
            + self.leave_wall() + self.leave_wonders() + self.abandon_pit();
        self.golems.clear();
        self.moulding = None;
        self.damage = 0;
    }

    pub(super) fn update_stage(&mut self, cfg: &Config) {
        let (s, before) = (&cfg.stages, self.stage);
        while self.stage < CITY {
            let next = self.stage + 1;
            let ready = self.pop >= s.soldiers[next]
                && self.buildings >= cfg.buildings_needed(next)
                && (next < TOWN || self.deposits_claimed >= s.town_deposits)
                && (next < CITY || self.outposts_built >= s.city_outposts);
            if !ready {
                break;
            }
            self.stage = next;
            self.reached[next].get_or_insert(self.now);
        }
        while self.stage > 0 && self.population() * 100 < s.soldiers[self.stage] * s.demote_percent {
            self.stage -= 1;
        }
        let d = &cfg.districts;
        let (people, had) = (self.population(), self.districts);
        if self.stage < CITY {
            self.districts = 0;
        }
        while self.stage == CITY && people * 100 >= self.homes_for(cfg) * d.full_percent
            && self.buildings >= self.district_buildings(cfg, self.districts + 1)
        {
            self.districts += 1;
        }
        while self.districts > 0 && people * 100 < self.homes_for(cfg) * s.demote_percent {
            self.districts -= 1;
        }
        if self.districts > had && self.districts > self.peak_districts {
            self.peak_districts = self.districts;
            let great = self.districts >= d.great && self.great_at.is_none();
            if great {
                self.great_at = Some(self.now);
            }
            self.news.push(News::District { city: self.id, districts: self.districts, great });
        }
        if self.stage != before {
            self.news.push(News::Stage { city: self.id, stage: self.stage });
        }
        if self.stage > self.peak_stage {
            self.peak_stage = self.stage;
            self.peak_at = self.now;
        }
    }

    /// Clay this city can count on over the next `days`.
    pub(super) fn prospects(&self, cfg: &Config, days: i64) -> i64 {
        let mut clay = self.stock + self.held_clay();
        if self.stage >= TOWN {
            clay += self.makers(cfg) * (cfg.world.work_ticks as i64 / cfg.clay.renew_ticks) * cfg.clay.renew_pieces * days;
        }
        clay
    }

    pub(super) fn consider_birth(&mut self, cfg: &Config) {
        let body = cfg.clay.soldier_pieces;
        while !self.marching
            && self.hungry_days == 0
            && self.pop > 0
            && self.births < 1 + self.pop / 20
            && self.population() + self.births < self.homes_for(cfg)
            && self.stock >= body + self.reserve(cfg)
            && self.prospects(cfg, cfg.clay.lookahead_days[self.stage]) - body
                >= self.upkeep(cfg, self.pop + self.births + 1, cfg.clay.lookahead_days[self.stage])
        {
            self.stock -= body;
            self.births += 1;
            self.at(self.now + self.birth_ticks(cfg), Kind::Born);
        }
    }

    /// Clay still needed in buildings. Repairs come first. They build more once
    /// homes are full, or when the store is nearly full and there is nothing
    /// better to do.
    pub(super) fn building_wanted(&self, cfg: &Config) -> i64 {
        let homes_full = self.population() + self.births >= self.homes_for(cfg);
        let store_full = self.stock * 4 >= self.storage(cfg) * 3;
        // A city makes itself safe before it opens another district.
        let unsafe_yet = self.stage == CITY && !(self.wall.tier == CITY && self.wall.finished(&cfg.walls));
        // And a district would take all the clay for the wonder, so that waits too, but not forever.
        let wonder_first = self.wonders.iter().any(|w| w.finished.is_none() && self.now < w.since + 2 * cfg.wonders.days as u64 * cfg.world.day_ticks);
        if unsafe_yet || wonder_first || !(homes_full || store_full) {
            return self.damage;
        }
        let next = if self.stage == CITY { self.district_buildings(cfg, self.districts + 1) } else { cfg.buildings_needed(self.stage + 1) };
        (next - self.buildings).max(self.damage)
    }

    /// A city with this many districts out of nowhere. Returns the clay it brought.
    pub(crate) fn expand(&mut self, cfg: &Config, districts: u32) -> i64 {
        if self.marching || self.pop == 0 {
            return 0;
        }
        for s in self.stage + 1..=CITY {
            self.reached[s].get_or_insert(self.now);
        }
        self.stage = CITY;
        self.districts = self.districts.max(districts);
        let clay = (self.district_buildings(cfg, self.districts) - self.buildings).max(0);
        let stock = (self.storage(cfg) / 2 - self.stock).max(0);
        let people = (self.homes_for(cfg) * cfg.districts.full_percent / 100 - self.population()).max(0);
        self.buildings += clay;
        self.stock += stock;
        for _ in 0..people {
            self.add_soldier();
        }
        self.news.push(News::Stage { city: self.id, stage: CITY });
        self.update_stage(cfg);
        self.choose_wonder(cfg);
        clay + stock + people * cfg.clay.soldier_pieces
    }

    /// Clay in the buildings.
    pub fn homes(&self) -> i64 {
        self.buildings
    }

    /// Knocks clay out of the buildings. Returns how much there really was.
    pub(crate) fn wreck(&mut self, pieces: i64) -> i64 {
        let lost = pieces.clamp(0, self.buildings);
        self.buildings -= lost;
        self.damage += lost;
        lost
    }

    pub(super) fn wants_clay(&self, cfg: &Config) -> bool {
        let days = cfg.clay.lookahead_days[self.stage];
        let cap = self.homes_for(cfg);
        let growth = (cap - self.pop).max(0) * cfg.clay.soldier_pieces + self.building_wanted(cfg);
        self.active_holdings() < cfg.stages.max_holdings[self.stage] + self.districts as usize
            && self.prospects(cfg, days) < self.upkeep(cfg, cap, days) + growth
    }

    pub(super) fn consider_claim(&mut self, map: &Map) {
        let cfg = &map.cfg;
        if self.claiming || self.marching || self.pop == 0 || !self.wants_clay(cfg) {
            return;
        }
        let reach = self.reach(cfg);
        if let Some(dep) = self.best_known(map, 0, reach) {
            self.claiming = true;
            return self.send(Msg::Claim(dep));
        }
        // Nothing left nearby: a small city packs up if it knows somewhere better.
        let short = self.stock < self.upkeep(cfg, self.pop, cfg.moving.stock_days);
        if self.stage <= VILLAGE && self.active_holdings() == 0 && short && self.away == 0
            && let Some(dep) = self.best_known(map, reach, cfg.moving.max_distance)
        {
            self.claiming = true;
            self.move_target = Some(dep);
            self.send(Msg::Claim(dep));
        }
    }

    /// Best remembered deposit by size, distance and danger.
    pub(super) fn best_known(&self, map: &Map, from: i64, to: i64) -> Option<u32> {
        self.known.iter().filter(|k| k.blocked_until <= self.now)
            .filter_map(|k| {
                let d = &map.deposits[k.dep as usize];
                let dist = distance(self.pos, d.pos);
                (dist >= from && dist <= to)
                    .then(|| (d.pieces * (200 - d.danger) / (dist + 100), Reverse(k.dep)))
            })
            .max().map(|b| b.1.0)
    }

    pub(super) fn claimed(&mut self, map: &Map, dep: u32, pieces: i64) {
        self.claiming = false;
        let moving = self.move_target.take() == Some(dep);
        if self.pop == 0 {
            return self.send(Msg::Release { dep, pieces });
        }
        if moving {
            // Settle a short walk from the clay, on the side they came from.
            self.depart(map, map.deposits[dep as usize].pos, 40);
            self.totals.moves += 1;
            self.news.push(News::Moved { city: self.id });
        }
        self.add_holding(map, dep, pieces);
    }

    /// Packs up and marches to within `gap` of a place.
    pub(super) fn depart(&mut self, map: &Map, to: Pos, gap: i64) {
        let m = &map.cfg.moving;
        for i in 0..self.soldiers.job.len() {
            if !matches!(self.soldiers.job[i], Job::Dead | Job::Shut) {
                self.cancel_job(i);
                self.set_job(i, Job::March);
            }
        }
        self.call_off();
        self.call_off_war();
        self.quit_posts();
        self.release_all();
        self.lull();
        self.clear_altar(); // what is done comes along
        let kept = self.stock.min(self.pop * m.carry_pieces);
        self.totals.ruins += self.stock - kept
            + std::mem::take(&mut self.buildings) + std::mem::take(&mut self.outposts)
            + self.leave_wall() + self.leave_wonders() + self.abandon_pit() + self.moulding.take().map_or(0, |m| m.clay); // the finished ones walk along
        self.stock = kept;
        self.damage = 0;
        self.marching = true;
        self.leave_mine();

        let dist = distance(self.pos, to);
        let gap = dist.min(gap);
        let from = self.pos;
        let d = dist.max(1);
        self.pos = (to.0 + (self.pos.0 - to.0) * gap / d, to.1 + (self.pos.1 - to.1) * gap / d);
        let ticks = dist * map.cfg.work.ticks_per_block * m.slow_percent / 100;
        let arrive = self.now + ticks.max(1) as u64;
        self.at(arrive, Kind::Arrive);
        self.march = Some((from, self.now, arrive));
        self.stage = 0;
        self.districts = 0;
        self.wildness = self.rng.below(201);
        self.war_target = None;
        self.block = None;
    }

    pub(super) fn arrive(&mut self, cfg: &Config) {
        self.marching = false;
        self.march = None;
        for i in 0..self.soldiers.job.len() {
            if self.soldiers.job[i] == Job::March {
                self.set_job(i, Job::Rest);
                let wait = self.rng.below(200) as u64;
                self.wake(i, self.now + wait);
            }
        }
        if self.collapsed_at.is_none() && self.road_blocked(cfg) {
            self.bound_for = None;
            return;
        }
        self.update_stage(cfg);
        // If the friends are gone by now, this is a camp like any other.
        if let Some(to) = self.bound_for.take() && self.collapsed_at.is_none() {
            self.send(Msg::Merge { to });
        }
    }
}
