//! What holds cities together that answer to another, and what drives them apart.
//!
//! A subject pays tribute (`campaign.rs`) and sends soldiers when its ruler, or
//! another subject, is attacked. The ruler does the same for it. Once a day each
//! subject looks at how its ruler is doing. A ruler who cannot feed its own
//! people, loses a war, has lost its avatar, rules too many or does not keep
//! them safe makes for unrest, which dies down in good times. At the top of it
//! a subject breaks away, and others who had enough go with it. Their old ruler
//! may march on them to bring them back.
//!
//! When a ruler of several cities falls, the strongest of them takes over
//! those who were content. The rest are free.
use super::*;
use crate::World;

/// What weighs most on a subject.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Cause {
    /// It rules too many to look after them.
    #[default]
    Strain,
    /// It does not have the clay to keep its own people whole.
    Hunger,
    /// It lost a war, at home or away.
    Defeat,
    /// It had an avatar, and has none now.
    Avatar,
    /// Raiders won here, and nobody kept them away.
    Neglect,
}

/// How a subject feels about the city it answers to.
#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Bond {
    /// When it came to answer to it.
    pub since: u64,
    /// 0 to 100. At 100 it breaks away as soon as it dares.
    pub unrest: i64,
    pub cause: Cause,
    /// When it last looked.
    seen: u64,
}

impl Bond {
    fn new(now: u64, unrest: i64) -> Self {
        Bond { since: now, unrest, cause: Cause::default(), seen: now }
    }
}

impl World {
    /// Whether this city rules enough others to be a capital.
    pub fn capital(&self, city: u32) -> bool {
        self.vassals(city).count() >= self.map.cfg.empires.capital
    }

    /// How many more cities this one can rule.
    pub fn room_to_rule(&self, city: u32) -> usize {
        let (c, cfg, n) = (&self.cities[city as usize], &self.map.cfg, self.vassals(city).count());
        let more = if n >= cfg.empires.capital { cfg.empires.capital_rules } else { 0 };
        if c.overlord.is_some() { 0 } else { (cfg.campaigns.rules[c.stage] + c.districts as usize + more).saturating_sub(n) }
    }

    /// Whether it rules others already and has room for more.
    pub(crate) fn ambitious(&self, city: u32) -> bool {
        self.vassals(city).next().is_some() && self.room_to_rule(city) > 0
    }

    /// Those who stand by a city because they are of one empire, as long as they are content.
    pub(crate) fn comrades(&self, of: u32) -> impl Iterator<Item = &City> {
        let (top, cfg) = (self.cities[of as usize].liege(), &self.map.cfg.empires);
        let loyal = |c: &City| c.overlord.is_none() || c.bond.unrest < cfg.join_unrest;
        let part = loyal(&self.cities[of as usize]);
        self.cities.iter().filter(move |c| part && c.id != of && c.liege() == top && loyal(c))
    }

    /// The day of a subject: how does its ruler do?
    pub(crate) fn homage(&mut self, from: u32) {
        let me = &self.cities[from as usize];
        let Some(top) = me.overlord.filter(|_| me.collapsed_at.is_none()) else { return };
        if me.bond.seen == 0 {
            // From before anyone kept count. What is past is past.
            return self.serve(from, top, 0);
        }
        let (cfg, lord, now) = (&self.map.cfg, &self.cities[top as usize], self.now);
        let c = &cfg.empires;
        let since = |t: Option<u64>| t.is_some_and(|t| t > me.bond.seen);
        let crowd = (self.vassals(top).count() as i64 - c.easy).max(0);
        let worries = [
            (crowd * c.strain, Cause::Strain),
            (if lord.hungry_days > 0 { c.hunger } else { 0 }, Cause::Hunger),
            (if since(lord.beaten_at) || since(lord.routed_at) { c.defeat } else { 0 }, Cause::Defeat),
            (if lord.lacks_avatar() { c.no_avatar } else { 0 }, Cause::Avatar),
            (if since(me.beaten_at) { c.neglect } else { 0 }, Cause::Neglect),
        ];
        let worst = worries.iter().copied().max_by_key(|w| w.0).filter(|w| w.0 > 0);
        let kin = if me.faction == lord.faction { c.kin } else { 0 };
        let awe = if lord.avatar().is_some() { c.awe } else { 0 };
        let more = worries.iter().map(|w| w.0).sum::<i64>() * cfg.factions[me.faction].pride / 100 - c.calm - kin - awe;
        let unrest = (me.bond.unrest + more).clamp(0, 100);
        let busy = me.at_war() || me.marching || me.hungry_days > 0;
        let old = now >= me.bond.since + c.min_days * cfg.world.day_ticks;
        let me = &mut self.cities[from as usize];
        me.bond.unrest = unrest;
        me.bond.seen = now;
        if let Some((_, cause)) = worst {
            me.bond.cause = cause;
        }
        if unrest >= 100 && old && !busy {
            self.rise(from, top, false);
        }
    }

    /// Breaks away with whoever else has had enough, if together they stand a chance.
    fn rise(&mut self, from: u32, top: u32, surely: bool) {
        let cfg = &self.map.cfg;
        let c = &cfg.empires;
        let mut rebels: Vec<u32> = self.vassals(top).filter(|v| v.id == from || v.bond.unrest >= c.join_unrest && v.standing()).map(|v| v.id).collect();
        // They count on the giants who told them to.
        let giants = self.behind(&rebels);
        let ours = rebels.iter().map(|&r| self.cities[r as usize].might_home(cfg)).sum::<i64>() + giants.len() as i64 * cfg.campaigns.giant_units;
        if !surely && ours * 100 < self.cities[top as usize].might_away(cfg) * c.dare_percent {
            return;
        }
        let (until, now) = (self.now + c.pact_days * cfg.world.day_ticks, self.now);
        rebels.sort_by_key(|&r| r != from); // whoever began comes first
        for &r in &rebels {
            let cause = self.cities[r as usize].bond.cause;
            let me = &mut self.cities[r as usize];
            me.wind(now);
            me.go_free();
            me.old_lord = Some(top);
            me.quarrel(top);
            me.totals.rebelled += 1;
            // They stay friends for a while, whatever their colours.
            rebels.iter().filter(|o| **o != r).for_each(|&o| me.agree(o, until));
            self.note(News::Rebelled { city: r, from: top, cause, leader: from });
            let lord = &mut self.cities[top as usize];
            lord.wind(now);
            lord.quarrel(r);
        }
        self.thank(&rebels, top, &giants);
        let (me, lord) = (&self.cities[from as usize], &self.cities[top as usize]);
        // Nobody marches on their own colours.
        if let Some(dep) = me.way_there().filter(|_| !me.friends_with(lord)) {
            self.post(top, self.now, Kind::Rebels { who: from, dep });
        }
    }

    /// A ruler is gone. Its strongest subject may take its place.
    pub(crate) fn fall(&mut self, old: u32) {
        self.cities[old as usize].go_free();
        let cfg = &self.map.cfg;
        let c = &cfg.empires;
        let was = self.capital(old);
        let mut rest: Vec<u32> = self.vassals(old).map(|v| v.id).collect();
        let heir = self.vassals(old).filter(|v| was && v.stage >= c.heir_stage && v.standing())
            .max_by_key(|v| (v.might_home(cfg), std::cmp::Reverse(v.id))).map(|v| v.id);
        // The most content first, as there may not be room for all.
        rest.sort_by_key(|&r| (self.cities[r as usize].bond.unrest, r));
        for &r in &rest {
            self.cities[r as usize].go_free();
        }
        let mut kept = 0;
        if let Some(heir) = heir {
            let content = |w: &World, r: u32| r != heir && w.cities[r as usize].bond.unrest < c.join_unrest && w.cities[r as usize].standing();
            let room = self.room_to_rule(heir);
            let loyal: Vec<u32> = rest.iter().copied().filter(|&r| content(self, r)).take(room).collect();
            kept = loyal.len();
            let doubt = c.new_ruler;
            for r in loyal {
                self.serve(r, heir, doubt);
            }
            if kept > 0 {
                self.cities[heir as usize].totals.inherited += 1;
                self.note(News::Heir { city: heir, of: old, cities: kept });
            }
        }
        if !rest.is_empty() && kept == 0 {
            self.note(News::Freed { city: old, cities: rest.len() });
        }
    }

    /// This city gave in to another, and answers to whoever is at the top there.
    pub(crate) fn bow(&mut self, from: u32, to: u32) {
        let top = self.cities[to as usize].liege();
        if top == from || self.cities[top as usize].collapsed_at.is_some() || self.cities[from as usize].collapsed_at.is_some() {
            return;
        }
        let subjects: Vec<(u32, i64)> = self.vassals(from).map(|v| (v.id, v.bond.unrest)).collect();
        for (v, unrest) in subjects {
            // Whoever was unhappy does not follow it into this.
            if unrest >= self.map.cfg.empires.join_unrest {
                self.cities[v as usize].go_free();
            } else {
                self.serve(v, top, self.map.cfg.empires.new_ruler);
                self.cities[v as usize].totals.bowed += 1;
            }
        }
        self.serve(from, top, self.map.cfg.empires.new_ruler);
        self.cities[from as usize].totals.bowed += 1;
        self.note(News::Bowed { city: from, to: top });
    }

    /// For trying things out. Nobody can answer to someone who answers to another.
    pub(crate) fn swear(&mut self, who: u32, to: u32, unrest: i64) {
        self.bow(who, to);
        let c = &mut self.cities[who as usize];
        if c.overlord.is_some() {
            c.bond.unrest = unrest.clamp(0, 100);
            if unrest >= 100 {
                c.bond.since = 0; // they have waited long enough
            }
        }
    }

    /// For trying things out: it breaks away now, whatever its chances.
    pub(crate) fn rebel(&mut self, who: u32) {
        if let Some(top) = self.cities[who as usize].overlord {
            self.rise(who, top, true);
        }
    }

    fn serve(&mut self, who: u32, top: u32, unrest: i64) {
        let now = self.now;
        let c = &mut self.cities[who as usize];
        c.overlord = Some(top);
        c.sides.clear();
        c.old_lord = None;
        c.bond = Bond::new(now, unrest);
    }
}

impl City {
    pub fn bond(&self) -> &Bond {
        &self.bond
    }

    /// Answers to nobody any more.
    fn go_free(&mut self) {
        self.overlord = None;
        self.bond = Bond { unrest: self.bond.unrest, ..Bond::default() };
    }

    /// It had one, and it did not just go to war.
    fn lacks_avatar(&self) -> bool {
        self.first_avatar_at.is_some() && self.avatar().is_none() && !self.avatar_out && self.lone.to.is_none()
    }

    pub(super) fn homage_day(&mut self) {
        if self.overlord.is_some() {
            self.send(Msg::Homage);
        }
    }

    /// Raiders are back. If they lost and left some behind, word gets around.
    pub(super) fn hear_of_defeat(&mut self, survivors: i64, won: bool) {
        if !won && survivors < self.away {
            self.routed_at = Some(self.now);
        }
    }

    /// Those who broke away. Bring them back, if there is nothing more pressing.
    pub(super) fn win_back(&mut self, cfg: &Config, who: u32, dep: u32) {
        let busy = self.collapsed_at.is_some() || self.marching || self.at_war() || self.hungry_days > 0 || self.pop < cfg.war.min_population;
        if !busy && self.rng.percent(cfg.empires.win_back_percent * cfg.settings.wars / 100) {
            self.prepare(cfg, who, dep, Reason::Revolt, Goal::Rule, cfg.campaigns.days[self.stage].max(1));
        }
    }

    pub(super) fn feed_bond(&self, add: &mut impl FnMut(i64)) {
        add(self.bond.unrest);
        add(self.bond.since as i64);
        add(self.routed_at.map_or(-1, |t| t as i64));
    }
}
