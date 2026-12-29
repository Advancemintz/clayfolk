//! The colossus: the greatest work of an empire. Only a capital with a finished
//! wonder starts on one, and an empire has one at a time.
//!
//! It is shaped lying in a pit, a little every day that there are hands and clay
//! for it. The clay comes from every member that is content: porters bring what
//! they can spare. Raiders who win spoil some of it, and so can a player who gets
//! at the pit. What goes into its chest in the end comes off the altar.
use super::golems::COLOSSUS;
use super::wonder::Marvel;
use super::*;
use crate::World;

/// What a builder has as target who works on it.
pub(super) const PIT: usize = u32::MAX as usize - 19;

#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Pit {
    /// Clay in it so far.
    pub clay: i64,
    /// Promised by members, and on its way here.
    pub due: i64,
    /// Days of work done.
    pub work: i64,
    pub since: u64,
    /// How often someone has worked on it since the last day that counted.
    #[serde(default)]
    pub shifts: usize,
    /// For trying things out: it goes on without an empire or an altar.
    #[serde(default)]
    pub granted: bool,
}

/// What the game sees of it.
#[derive(Serialize)]
pub struct PitView {
    clay: i64,
    cost: i64,
    work: i64,
    days: i64,
    /// Whether anyone works on it these days.
    busy: bool,
}

impl World {
    /// A capital asks its empire for clay, or whether it may start at all.
    pub(crate) fn pit_day(&mut self, from: u32) {
        let (capital, cfg) = (self.capital(from), &self.map.cfg);
        let Some(pit) = self.cities[from as usize].pit else {
            let another = self.vassals(from).chain([&self.cities[from as usize]]).any(|c| c.has_colossus() || c.pit.is_some());
            if capital && !another && cfg.settings.shapes(COLOSSUS) {
                let now = self.now;
                self.cities[from as usize].dig_pit(now, false);
            }
            return;
        };
        if pit.granted {
            return;
        }
        if !capital || !cfg.settings.shapes(COLOSSUS) {
            return self.cities[from as usize].leave_pit();
        }
        let c = &cfg.colossus;
        let mut missing = cfg.golem_cost(COLOSSUS) - pit.clay - pit.due;
        let givers: Vec<u32> = self.vassals(from).filter(|v| v.standing() && v.bond.unrest < cfg.empires.join_unrest).map(|v| v.id).collect();
        // As much as they can spare, but nobody has to bring it all at once.
        let most = c.give_blocks * crate::BLOCK;
        let (walk, now) = (cfg.campaigns.tribute_ticks, self.now);
        for v in givers {
            let pieces = self.cities[v as usize].spare_for_pit(&self.map.cfg, most.min(missing));
            if pieces > 0 {
                missing -= pieces;
                self.cities[from as usize].pit.as_mut().unwrap().due += pieces;
                self.post(from, now + walk, Kind::Levy { from: v, pieces });
            }
        }
        let own = self.cities[from as usize].spare_for_pit(&self.map.cfg, most.min(missing));
        self.cities[from as usize].pit.as_mut().unwrap().clay += own;
    }
}

impl City {
    pub fn pit(&self) -> Option<&Pit> {
        self.pit.as_ref()
    }

    pub fn has_colossus(&self) -> bool {
        self.colossus_out || self.golems.iter().any(|g| g.kind == COLOSSUS)
    }

    /// When they last lost one.
    pub fn colossus_fell(&self) -> Option<u64> {
        self.colossus_fell
    }

    /// Whether it would walk at the head of an army.
    pub(super) fn fit_to_lead(&self, cfg: &Config, g: &Golem) -> bool {
        g.kind == COLOSSUS && self.fit(cfg, g)
    }

    /// It leaves home only for the greatest show of force: to make another city
    /// bow, after days of preparation and in the open. Never to rob or destroy.
    pub(super) fn colossus_leads(&self, cfg: &Config, war: &Campaign) -> bool {
        war.goal == Goal::Rule && war.leaves > war.since && self.golems.iter().any(|g| self.fit_to_lead(cfg, g))
    }

    /// Soldiers it adds to the army of the war they prepare, if it goes along.
    pub(super) fn led_by_colossus(&self, cfg: &Config) -> i64 {
        if !self.campaign.as_ref().is_some_and(|w| self.colossus_leads(cfg, w)) {
            return 0;
        }
        self.golems.iter().filter(|g| self.fit_to_lead(cfg, g)).map(|g| g.units(cfg)).sum()
    }

    /// One of their own has fallen, here or far away.
    pub(super) fn lost_colossus(&mut self, g: &Golem) {
        if g.kind == COLOSSUS {
            self.colossus_fell = Some(self.now);
        }
    }

    /// The army is back, with or without it.
    pub(super) fn colossus_home(&mut self, back: &[Golem]) {
        if std::mem::take(&mut self.colossus_out) && !back.iter().any(|g| g.kind == COLOSSUS) {
            self.colossus_fell = Some(self.now);
        }
    }

    pub(super) fn pit_view(&self, cfg: &Config) -> Option<PitView> {
        self.pit.map(|p| PitView { clay: p.clay, cost: cfg.golem_cost(COLOSSUS), work: p.work, days: cfg.colossus.days, busy: self.can_shape(cfg) })
    }

    /// Hands to spare, and peace enough for it.
    fn can_labour(&self, cfg: &Config) -> bool {
        !self.marching && self.hungry_days == 0 && self.demand.is_none() && self.pop - self.away >= cfg.colossus.crew
    }

    /// Whether there is clay in it for another day of work, and someone to do it.
    fn can_shape(&self, cfg: &Config) -> bool {
        let c = &cfg.colossus;
        self.can_labour(cfg) && self.pit.is_some_and(|p| p.work < c.days && p.clay * c.days >= cfg.golem_cost(COLOSSUS) * (p.work + 1))
    }

    /// One more goes to shape it, unless there are enough of them. It takes a morning or so.
    pub(super) fn go_to_pit(&mut self, cfg: &Config, i: usize) -> bool {
        let c = &cfg.colossus;
        if self.pit.is_none() || !self.can_shape(cfg) {
            return false;
        }
        if self.at_pit() >= c.hands {
            return false;
        }
        self.start(cfg, i, Job::Build, PIT, 0, c.shift_ticks);
        true
    }

    /// How many are shaping it now.
    pub fn at_pit(&self) -> usize {
        let s = &self.soldiers;
        (0..s.job.len()).filter(|&o| s.job[o] == Job::Build && s.target[o] as usize == PIT).count()
    }

    pub(super) fn shaped(&mut self) {
        if let Some(p) = &mut self.pit {
            p.shifts += 1;
        }
    }

    /// Once a day: thinks of starting on one, or works on it.
    pub(super) fn labour_in_pit(&mut self, cfg: &Config) {
        let c = &cfg.colossus;
        let Some(pit) = self.pit else {
            let fit = self.overlord.is_none() && !self.has_colossus() && self.stage == CITY && self.districts >= cfg.districts.great
                && self.at_altar(cfg) && self.avatar().is_some() && !self.at_war() && matches!(self.plan, Plan::Grow | Plan::Hold) && self.can_labour(cfg);
            // No draw for all the others, so their days are as they were.
            let rested = self.colossus_fell.is_none_or(|t| self.now >= t + c.rest_days * cfg.world.day_ticks);
            if fit && rested && self.rng.below(c.think_days) == 0 {
                self.send(Msg::Pit);
            }
            return;
        };
        if pit.shifts >= c.hands && self.can_shape(cfg) {
            let pit = self.pit.as_mut().unwrap();
            pit.work += 1;
            pit.shifts = 0;
        }
        self.wake_colossus(cfg);
        if self.pit.is_some() {
            self.send(Msg::Pit);
        }
    }

    fn dig_pit(&mut self, now: u64, granted: bool) {
        self.pit = Some(Pit { clay: 0, due: 0, work: 0, since: now, shifts: 0, granted });
        self.news.push(News::Pit { city: self.id, begun: true });
    }

    /// Clay that a member lets go for it, up to `most`.
    fn spare_for_pit(&mut self, cfg: &Config, most: i64) -> i64 {
        if self.hungry_days > 0 || self.marching {
            return 0;
        }
        let pieces = (self.stock - self.reserve(cfg)).min(most).max(0);
        self.stock -= pieces;
        pieces
    }

    /// Porters from a member are here.
    pub(super) fn receive_levy(&mut self, cfg: &Config, from: u32, pieces: i64) {
        let Some(pit) = self.pit.as_mut() else { return self.receive_tribute(from, pieces) };
        let used = pieces.min(cfg.golem_cost(COLOSSUS) - pit.clay).max(0);
        pit.due = (pit.due - pieces).max(0);
        pit.clay += used;
        self.stock += pieces - used;
        self.totals.levied += pieces;
    }

    /// The last day: something off the altar goes into its chest, and it gets up.
    fn wake_colossus(&mut self, cfg: &Config) {
        let Some(pit) = self.pit.filter(|p| p.work >= cfg.colossus.days && p.clay >= cfg.golem_cost(COLOSSUS)) else { return };
        let heart = Marvel::ALL.into_iter().find(|&k| self.blessed(cfg, k)).map(|k| match k {
            Marvel::Bell | Marvel::Library => Heart::Echo,
            Marvel::Lighthouse => Heart::Sea,
            Marvel::Colosseum => Heart::Fire,
        });
        if heart.is_none() && !pit.granted {
            return; // it waits until the wonder is mended
        }
        self.pit = None;
        self.rise_from_pit(cfg, pit.clay, heart);
    }

    /// No longer theirs to finish. The clay is only clay again.
    fn leave_pit(&mut self) {
        if let Some(p) = self.pit.take() {
            self.stock += p.clay;
            self.news.push(News::Pit { city: self.id, begun: false });
        }
    }

    /// Nobody can take it along. Returns the clay left lying there.
    pub(super) fn abandon_pit(&mut self) -> i64 {
        self.pit.take().map_or(0, |p| p.clay)
    }

    /// Winning raiders tread some of it to mud.
    pub(super) fn spoil_pit(&mut self, cfg: &Config) {
        let lost = self.pit.map_or(0, |p| p.clay * cfg.colossus.spoil_percent / 100);
        self.totals.ruins += self.chip_pit(cfg, lost);
    }

    /// This much was broken out of it, and the work on that is lost too. Returns how much there really was.
    pub(crate) fn chip_pit(&mut self, cfg: &Config, pieces: i64) -> i64 {
        let Some(p) = self.pit.as_mut() else { return 0 };
        let lost = pieces.clamp(0, p.clay);
        p.clay -= lost;
        p.work = p.work.min(p.clay * cfg.colossus.days / cfg.golem_cost(COLOSSUS));
        lost
    }

    pub(super) fn pit_clay(&self) -> i64 {
        self.pit.map_or(0, |p| p.clay)
    }

    /// For trying things out: this much of one lies there. Returns the clay it brought.
    pub(crate) fn grant_pit(&mut self, cfg: &Config, percent: i64) -> i64 {
        if self.marching || self.pop == 0 || self.has_colossus() {
            return 0;
        }
        if self.pit.is_none() {
            self.dig_pit(self.now, true);
        }
        let p = self.pit.as_mut().unwrap();
        let percent = percent.clamp(0, 100);
        let more = (cfg.golem_cost(COLOSSUS) * percent / 100 - p.clay).max(0);
        p.clay += more;
        // Unless it is whole, they have some of the clay still to shape.
        p.work = p.work.max(cfg.colossus.days * percent / 100 - if percent < 100 { 3 } else { 0 });
        self.wake_colossus(cfg);
        more
    }

    pub(super) fn feed_pit(&self, add: &mut impl FnMut(i64)) {
        if let Some(p) = self.pit {
            [p.clay, p.due, p.work].into_iter().for_each(add);
        }
    }
}
