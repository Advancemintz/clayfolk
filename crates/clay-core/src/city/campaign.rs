//! Wars with a purpose. A city goes to war for a reason and with a goal. It
//! first spends some days making arms while its scouts watch the other side,
//! and gives up if the war stops making sense. A great enough army does not
//! have to fight: it stops outside and demands surrender.
//!
//! The fighting itself is in `war.rs`. What an army carries is in `arms.rs`.
use super::arms::{Foe, Kit, edge};
use super::*;

/// Why a city goes to war.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Reason {
    /// They need the clay to live.
    #[default]
    Clay,
    /// The others are rich and weaker.
    Riches,
    /// They have quarrelled before.
    Grudge,
    /// They answered to this city and broke away.
    Revolt,
    /// They rule others already, and want more.
    Ambition,
}

/// What they mean to do there.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Goal {
    /// Take over a deposit.
    #[default]
    Deposit,
    /// Make the city answer to them.
    Rule,
    /// Tear it down for its clay.
    Destroy,
}
const GOALS: [Goal; 3] = [Goal::Deposit, Goal::Rule, Goal::Destroy];

/// A war being prepared.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Campaign {
    pub target: u32,
    pub dep: u32,
    pub reason: Reason,
    pub goal: Goal,
    pub since: u64,
    /// The day they mean to leave.
    pub leaves: u64,
    pub kit: Kit,
    /// What the scouts last made of the other side's strength.
    pub seen: i64,
    /// And of how it fights.
    #[serde(default)]
    pub foe: Option<Foe>,
}

/// An army outside, waiting for an answer.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Demand {
    pub from: u32,
    pub goal: Goal,
    pub until: u64,
    /// How many came, and how strong they look.
    pub party: i64,
    pub might: i64,
}

/// What scouts bring home about the other side.
#[derive(Clone, Copy, Debug, Serialize, Deserialize)]
pub struct Report {
    pub of: u32,
    pub might: i64,
    #[serde(default)]
    pub foe: Foe,
    /// Clay to fight over. Empty once there is no longer any war to be had.
    pub dep: Option<u32>,
}

impl City {
    pub fn campaign(&self) -> Option<&Campaign> {
        self.campaign.as_ref()
    }
    pub(crate) fn wants_to_rule(&self) -> bool {
        self.campaign.as_ref().is_some_and(|c| c.goal == Goal::Rule)
    }
    pub fn demand(&self) -> Option<&Demand> {
        self.demand.as_ref()
    }
    /// Preparing a war, away at one, or facing one at home.
    pub fn at_war(&self) -> bool {
        self.away > 0 || self.campaign.is_some() || self.demand.is_some()
    }

    /// Whether nobody is out on a raid.
    pub fn at_home(&self) -> bool {
        self.away == 0
    }

    pub(super) fn party(&self, cfg: &Config) -> i64 {
        self.at_hand() * cfg.war.party_percent / 100
    }
    /// Pieces of clay for everyone's arms.
    fn arms_wanted(&self, cfg: &Config) -> i64 {
        self.party(cfg) * cfg.campaigns.arms_pieces
    }
    /// How much of the arms for a war is ready, in percent.
    pub(super) fn armed(&self, cfg: &Config) -> i64 {
        self.campaign.as_ref().map_or(0, |c| (c.kit.arms * 100 / self.arms_wanted(cfg).max(1)).min(100))
    }
    /// How well its raiders fight, armed or not.
    pub(super) fn attack(&self, cfg: &Config, arms: i64, party: i64) -> i64 {
        let skill = self.trained(cfg, cfg.factions[self.faction].attack) * self.led_by_champion(cfg, party) / 100;
        let armed = (arms * 100 / (party * cfg.campaigns.arms_pieces).max(1)).min(100);
        skill * (100 + cfg.campaigns.arms_percent * armed / 100) / 100
    }

    /// How strong an army it could send once armed.
    pub(crate) fn might_away(&self, cfg: &Config) -> i64 {
        let party = self.party(cfg);
        let golems: i64 = self.golems.iter().filter(|g| self.fit_to_march(cfg, g)).map(|g| g.units(cfg)).sum();
        (party + golems + self.led_by_colossus(cfg)) * self.attack(cfg, party * cfg.campaigns.arms_pieces, party) / 100 * super::animals::mounted(cfg, self.beasts().iter(), party) / 100
    }
    /// How strong it is at home against soldiers.
    pub(crate) fn might_home(&self, cfg: &Config) -> i64 {
        self.might_against(cfg, &Force { soldiers: 1, ..Default::default() })
    }
    pub(crate) fn might_against(&self, cfg: &Config, them: &Force) -> i64 {
        let units = self.defenders(cfg) + self.golems.iter().map(|g| g.units(cfg)).sum::<i64>() + self.backing(self.now);
        units * self.walled(cfg, self.trained(cfg, cfg.factions[self.faction].defense), them, 100) / 100 * self.cavalry(cfg) / 100 * self.championed(cfg) / 100
    }
    pub(super) fn defenders(&self, cfg: &Config) -> i64 {
        (self.at_hand() * (self.rallied(cfg) + self.heard_early(cfg)).min(100) + 99) / 100
    }

    /// Clay that winning here would be worth.
    pub(crate) fn prize(&self) -> i64 {
        self.stock + self.held_clay() + self.buildings / 4 + self.wonder_clay() / 2 + self.gems * crate::BLOCK
    }

    /// Someone strong stands by this city, and counts as so many soldiers.
    pub(crate) fn back(&mut self, units: i64, until: u64) {
        let units = units.max(self.backed.filter(|b| b.1 >= until).map_or(0, |b| b.0));
        self.backed = Some((units, until));
    }
    pub(super) fn backing(&self, now: u64) -> i64 {
        self.backed.filter(|b| b.1 > now).map_or(0, |b| b.0) + self.helpers(now)
    }

    /// Whether they remember a quarrel with that city.
    pub(crate) fn resents(&self, other: u32, cfg: &Config, now: u64) -> bool {
        self.quarrelled(other).is_some_and(|t| t + cfg.campaigns.grudge_days * cfg.world.day_ticks > now)
    }
    pub(crate) fn works(&self, dep: u32) -> bool {
        self.holdings.iter().any(|h| h.active && h.dep == dep)
    }
    pub(crate) fn needs_clay(&self) -> bool {
        self.plan == Plan::Gather || self.active_holdings() == 0
    }

    /// A target worth a war turned up. `room` is whether they may rule another city.
    pub(super) fn scheme(&mut self, cfg: &Config, target: u32, dep: u32, reason: Reason, room: bool) {
        if self.campaign.is_some() || self.away > 0 || self.marching || self.truce_with(target, self.now) {
            return;
        }
        if reason == Reason::Ambition && !self.rng.percent(cfg.empires.ambition_percent) {
            return;
        }
        let mut odds = cfg.factions[self.faction].goals;
        if !room {
            odds[Goal::Rule as usize] = 0;
        }
        match reason {
            Reason::Clay => odds[Goal::Deposit as usize] *= 2,
            Reason::Grudge => odds[Goal::Destroy as usize] *= 2,
            Reason::Ambition | Reason::Revolt => odds = [0, 1, 0],
            Reason::Riches => {}
        }
        let mut n = self.rng.below(odds.iter().sum::<i64>().max(1));
        let goal = GOALS.into_iter().zip(odds).find(|(_, w)| { n -= w; n < 0 }).map_or(Goal::Deposit, |g| g.0);
        self.prepare(cfg, target, dep, reason, goal, cfg.campaigns.days[self.stage]);
    }

    pub(crate) fn prepare(&mut self, cfg: &Config, target: u32, dep: u32, reason: Reason, goal: Goal, days: u64) {
        self.stand_down();
        let leaves = self.now + days * cfg.world.day_ticks;
        self.campaign = Some(Campaign { target, dep, reason, goal, since: self.now, leaves, kit: Kit::default(), seen: 0, foe: None });
        self.totals.campaigns += 1;
        if days > 0 {
            self.send(Msg::Scout { to: target });
            self.news.push(News::Preparing { city: self.id, target, reason, goal, days });
        }
    }

    /// Puts everything back in the store.
    pub(super) fn stand_down(&mut self) -> Option<Campaign> {
        let c = self.campaign.take()?;
        self.unpack(&c.kit);
        Some(c)
    }

    /// Gives up on a war before it began.
    pub(super) fn call_off_war(&mut self) {
        if let Some(c) = self.stand_down() {
            self.totals.called_off += 1;
            self.news.push(News::CalledOff { city: self.id, target: c.target });
        }
    }

    pub(super) fn scouted(&mut self, r: Report) {
        let Some(c) = self.campaign.as_mut().filter(|c| c.target == r.of) else { return };
        match r.dep {
            Some(dep) => (c.dep, c.seen, c.foe) = (dep, r.might, Some(r.foe)),
            None => self.call_off_war(),
        }
    }

    /// Once a day: make arms, watch the other side, and leave when ready.
    pub(super) fn campaign_day(&mut self, map: &Map) {
        let (cfg, c) = (&map.cfg, &map.cfg.campaigns);
        let Some(war) = &self.campaign else { return };
        let (target, leaves, seen, desperate) = (war.target, war.leaves, war.seen, war.leaves == war.since);
        let bold = matches!(war.reason, Reason::Ambition | Reason::Revolt);
        let unfit = cfg.settings.peaceful() || self.pop < cfg.war.min_population || self.marching
            || !desperate && (self.hungry_days > 0 || matches!(self.plan, Plan::Recover | Plan::Join));
        if unfit {
            return self.call_off_war();
        }
        // Not while their own envoys are there, or an army is at the gates.
        let busy = self.away > 0 || self.demand.is_some() || self.mission.as_ref().is_some_and(|m| m.to == target);
        if desperate {
            if !busy {
                self.set_off(map);
            }
            return;
        }
        let left = (leaves.saturating_sub(self.now) / cfg.world.day_ticks + 1) as i64;
        // They go without for a war. A growing city never has much more than its reserve.
        let (wanted, spare) = (self.arms_wanted(cfg), self.stock - self.reserve(cfg) / 2);
        if let Some(war) = &mut self.campaign {
            let add = ((wanted - war.kit.arms + left - 1) / left).min(spare).max(0);
            war.kit.arms += add;
            self.stock -= add;
            self.equip(cfg, spare - add);
        }
        if self.now >= leaves && !busy {
            let courage = cfg.settings.courage(if bold { cfg.empires.courage_percent } else { c.courage_percent });
            if self.might_away(cfg) * 100 >= seen * courage {
                return self.set_off(map);
            }
            if self.now >= leaves + c.patience_days * cfg.world.day_ticks {
                return self.call_off_war();
            }
        }
        self.send(Msg::Scout { to: target });
    }

    fn set_off(&mut self, map: &Map) {
        let cfg = &map.cfg;
        let might = self.might_away(cfg);
        let Some(war) = self.campaign.take() else { return };
        // Those who clearly have the upper hand show it. Others rely on tricks.
        // A colossus cannot be hidden.
        let mighty = war.goal != Goal::Destroy && war.seen > 0
            && (might * 100 >= war.seen * cfg.campaigns.show_percent || self.colossus_leads(cfg, &war));
        let way = match (self.choose_way(cfg, war.target), self.armed_way(cfg, &war)) {
            (Way::Guests, _) if !mighty && self.truce_with(war.target, self.now) => Way::Guests,
            (_, Some(way)) => way,
            (Way::Gift | Way::Guests, _) if mighty => Way::Gate,
            (way, _) => way,
        };
        // Whoever comes openly after days of preparation is seen coming.
        let demand = war.leaves > war.since && !matches!(way, Way::Gift | Way::Guests);
        self.march_on(map, war, way, demand);
    }

    /// An army stops outside. The answer comes a little later, so that there is
    /// time for someone to do something about it.
    pub(super) fn face(&mut self, cfg: &Config, raid: Raid) {
        let until = self.now + cfg.campaigns.demand_ticks;
        let force = Force { soldiers: raid.party, golems: raid.golems, ..Default::default() };
        let (from, goal, party, might) = (raid.from, raid.goal, raid.party, force.units(cfg) * raid.attack / 100);
        self.ranks.clear();
        let demand = Demand { from, goal, until, party, might };
        self.demand = Some(demand);
        let back = self.won_back_by(&demand);
        let kit = &raid.kit;
        self.news.push(News::Demand {
            city: self.id, from, goal, party, golems: force.golems.iter().map(|g| g.kind).collect(), until,
            arms: kit.mix, garrison: self.garrison(cfg), fusers: kit.fusers, engine: kit.engine, back,
        });
        self.at(until, Kind::Answer(Box::new(Raid { golems: force.golems, ..raid })));
    }

    /// Chance in percent that they give in to a force so many times their own,
    /// in percent.
    fn gives_in(&self, cfg: &Config, press: i64, goal: Goal) -> i64 {
        let c = &cfg.campaigns;
        let worn = (50 - self.status(cfg).health).max(0);
        // Losing a deposit is easier to bear than losing their freedom.
        let easy = if goal == Goal::Deposit { 15 } else { 0 };
        let pride = cfg.factions[self.faction].pride.max(1);
        ((press - c.fear_percent).max(0) * 50 / pride + if press > c.fear_percent { worn + easy } else { 0 }).min(95)
    }

    /// What becomes of a demand. Whoever set out to destroy has nothing to offer.
    pub(super) fn answer(&mut self, map: &Map, raid: Raid) {
        let cfg = &map.cfg;
        self.demand = self.demand.filter(|d| d.from != raid.from);
        if !self.standing() {
            return self.defend(map, raid);
        }
        let force = Force { soldiers: raid.party, golems: raid.golems, ..Default::default() };
        let might = (force.units(cfg) + self.in_their_ranks(cfg)) * raid.attack * edge(cfg, &raid.kit.mix, &self.garrison(cfg)) / 10_000;
        let press = might * 100 / self.might_against(cfg, &force).max(1);
        let raid = Raid { golems: force.golems, ..raid };
        if press < cfg.campaigns.turn_percent {
            self.quarrel(raid.from);
            self.totals.faced_down += 1;
            self.news.push(News::Withdrew { city: self.id, from: raid.from });
            let back = RaidBack { survivors: raid.party, golems: raid.golems, kit: raid.kit, dep: raid.dep, ..Default::default() };
            return self.send_back(raid.from, back);
        }
        let chance = self.gives_in(cfg, press, raid.goal);
        if raid.goal != Goal::Destroy && self.rng.percent(chance) {
            self.news.push(News::Yielded { city: self.id, to: raid.from, goal: raid.goal, fought: false });
            let Raid { from, party, dep, golems, goal, kit, .. } = raid;
            let force = Force { soldiers: party, golems, ..Default::default() };
            return self.submit(map, from, force, dep, goal, kit, 0);
        }
        self.clash(map, raid, true);
    }

    /// Whether they give in during a fight that goes badly.
    pub(super) fn loses_heart(&mut self, cfg: &Config, press: i64, goal: Goal) -> bool {
        let chance = self.gives_in(cfg, press, goal);
        self.rng.percent(chance)
    }

    /// Hands over what was asked and a present, and nobody else gets hurt.
    #[allow(clippy::too_many_arguments)]
    pub(super) fn submit(&mut self, map: &Map, to: u32, party: Force, dep: u32, goal: Goal, kit: Kit, dropped: i64) {
        let cfg = &map.cfg;
        self.totals.yielded += 1;
        let gift = (self.stock * cfg.campaigns.gift_percent / 100).min(party.units(cfg) * cfg.war.loot_pieces);
        self.stock -= gift;
        let kept = goal == Goal::Rule;
        let pieces = if kept { self.bow(to); 0 } else { self.hand_over(dep, to) };
        let back = RaidBack { survivors: party.soldiers, golems: party.golems, hearts: party.hearts, loot: gift + dropped, dep, pieces, won: true, kept, kit, ..Default::default() };
        self.send_back(to, back);
        self.update_stage(cfg);
    }

    pub(super) fn bow(&mut self, to: u32) {
        self.call_off_war();
        self.send(Msg::Bow { to });
    }

    /// Every few days a city that answers to another pays some of what it can spare.
    pub(super) fn pay_tribute(&mut self, cfg: &Config) {
        let (c, day) = (&cfg.campaigns, cfg.world.day_ticks);
        let Some(to) = self.overlord else { return };
        if !(self.now / day).is_multiple_of(c.tribute_days) || self.hungry_days > 0 || self.marching {
            return;
        }
        // The less they like it, the more they keep back.
        let pieces = (self.stock - self.reserve(cfg)).max(0) * c.tribute_percent / 100 * (100 - self.bond.unrest) / 100;
        if pieces > 0 {
            self.stock -= pieces;
            self.totals.tribute += pieces;
            self.send_at(self.now + c.tribute_ticks, to, Kind::Tribute { from: self.id, pieces });
        }
    }

    pub(super) fn receive_tribute(&mut self, from: u32, pieces: i64) {
        if self.collapsed_at.is_some() {
            self.totals.ruins += pieces; // left at the empty houses
            return;
        }
        self.stock += pieces;
        self.news.push(News::Tribute { city: self.id, from, pieces });
    }

    /// The deposit changes hands, if it is still theirs. Returns the clay in it.
    pub(super) fn hand_over(&mut self, dep: u32, to: u32) -> i64 {
        let Some(h) = self.holdings.iter().position(|h| h.active && h.dep == dep) else { return 0 };
        self.send(Msg::Transfer { dep, to });
        self.close_holding(h)
    }

    /// Every other deposit too, from a city that is no more.
    pub(super) fn hand_over_rest(&mut self, to: u32) -> Vec<(u32, i64)> {
        let deps: Vec<u32> = self.holdings.iter().filter(|h| h.active).map(|h| h.dep).collect();
        deps.into_iter().map(|d| (d, self.hand_over(d, to))).collect()
    }

    /// Torn down for its clay. Whoever is left runs. Returns what the winners carry off.
    pub(super) fn sack(&mut self, cfg: &Config, party: &Force, from: u32) -> i64 {
        let most = party.units(cfg) * cfg.campaigns.sack_pieces;
        self.stand_down();
        self.call_off();
        let stock = self.stock.min(most);
        let walls = self.buildings.min(most - stock);
        self.stock -= stock;
        self.buildings -= walls;
        let people = self.pop;
        while self.pop > 0 {
            self.remove_random();
        }
        self.totals.left += people as u32;
        self.turn_out(people, 0);
        self.totals.destroyed += 1;
        self.news.push(News::Destroyed { city: self.id, from });
        self.end();
        stock + walls
    }

    /// Still a city that can be won or lost.
    pub(super) fn standing(&self) -> bool {
        self.collapsed_at.is_none() && !self.marching && self.pop > 0
    }

    pub(super) fn feed_campaign(&self, add: &mut impl FnMut(i64)) {
        if let Some(c) = &self.campaign {
            for v in [c.target as i64, c.dep as i64, c.reason as i64, c.goal as i64, c.leaves as i64, c.kit.clay(), c.kit.fusers, c.seen] {
                add(v);
            }
        }
        if let Some(d) = &self.demand {
            add(d.from as i64);
            add(d.until as i64);
        }
        if let Some((units, until)) = self.backed {
            add(units);
            add(until as i64);
        }
    }
}
