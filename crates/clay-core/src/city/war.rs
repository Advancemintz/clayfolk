//! Sharing and fighting over deposits.
use super::*;

/// How a fight ended for the defenders.
#[derive(Clone, Copy, PartialEq, Eq)]
enum End {
    Held,
    Yielded,
    Lost,
}

/// How a band of attackers means to fight.
#[derive(Default)]
struct Assault {
    attack: i64,
    way: Way,
    fooled: bool,
    /// What the defenders can still give in to.
    terms: Option<Goal>,
    mix: arms::Mix,
    opening: Opening,
    /// Soldiers that whoever stands with them is worth.
    help: i64,
}

impl City {
    pub(super) fn contested(&mut self, cfg: &Config, dep: u32, owner: u32, friend: bool) {
        self.claiming = false;
        self.move_target = None;
        let wait = cfg.settings.rest(cfg.war.cooldown_days as u64 * cfg.world.day_ticks);
        for k in self.known.iter_mut().filter(|k| k.dep == dep) {
            k.blocked_until = self.now + wait;
        }
        if friend {
            self.send_at(self.now, owner, Kind::ShareAsk { from: self.id, dep });
            return;
        }
        // Allies share what they have, and never fight over it.
        if self.allied_with(owner, self.now) {
            self.send_at(self.now, owner, Kind::ShareAsk { from: self.id, dep });
            return;
        }
        let truce = self.truce_with(owner, self.now);
        if !truce {
            self.quarrel(owner);
        }
        if self.war_target.is_none() && self.campaign.is_none() && self.now >= self.raid_ready_at {
            // Cities with no clay left are twice as willing to fight. Only they
            // would break a truce over it.
            let desperate = self.active_holdings() == 0;
            let odds = match (truce, desperate) {
                (true, false) => 0,
                (true, true) => cfg.diplomacy.break_percent,
                (false, _) => 100 * (1 + desperate as i64),
            };
            if self.rng.percent(cfg.factions[self.faction].raid_percent * odds / 100 * cfg.settings.wars / 100) {
                self.war_target = Some((owner, dep));
            }
        }
    }

    /// Gives an ally half of what nobody has started digging.
    pub(super) fn share(&mut self, from: u32, dep: u32) {
        if let Some(h) = self.holdings.iter_mut().find(|h| h.active && h.dep == dep) {
            let pieces = (h.ground - h.dig_reserved) / 2;
            if pieces >= crate::BLOCK {
                h.ground -= pieces;
                self.send_at(self.now, from, Kind::ShareGive { dep, pieces });
            }
        }
    }

    pub(super) fn consider_raid(&mut self, map: &Map) {
        let w = &map.cfg.war;
        let Some((owner, dep)) = self.war_target.take() else { return };
        if self.pop >= w.min_population && self.campaign.is_none() {
            // With no clay left there is no time to get ready.
            let days = if self.active_holdings() == 0 { 0 } else { map.cfg.campaigns.days[self.stage] };
            self.prepare(&map.cfg, owner, dep, Reason::Clay, Goal::Deposit, days);
        }
    }

    pub(crate) fn any_deposit(&self) -> Option<u32> {
        self.holdings.iter().find(|h| h.active).map(|h| h.dep)
    }
    /// The one most worth taking.
    pub(crate) fn best_deposit(&self) -> Option<u32> {
        self.holdings.iter().filter(|h| h.active).max_by_key(|h| (h.ground + h.pile, Reverse(h.dep))).map(|h| h.dep)
    }

    /// Where to go to fight for the city itself, which may have no clay left to dig.
    pub(crate) fn way_there(&self) -> Option<u32> {
        self.best_deposit().or_else(|| self.holdings.last().map(|h| h.dep))
    }

    pub(crate) fn march_on(&mut self, map: &Map, war: Campaign, way: Way, demand: bool) {
        let (cfg, w) = (&map.cfg, &map.cfg.war);
        let lead = demand && war.goal == Goal::Rule;
        let Campaign { target: owner, dep, goal, mut kit, foe, .. } = war;
        if self.away > 0 {
            self.unpack(&kit);
            return; // one raid at a time
        }
        let friends = way == Way::Guests && self.truce_with(owner, self.now);
        if friends {
            // Nobody is told until they are inside.
            self.totals.truces_broken += 1;
            self.dealings.iter_mut().filter(|d| d.with == owner).for_each(|d| d.until = 0);
        } else {
            self.break_truce(owner);
        }
        self.quarrel(owner);
        let golems = self.march_golems(cfg, lead);
        let party = self.pop * w.party_percent / 100;
        for _ in 0..party {
            self.remove_random();
        }
        self.away += party;
        self.totals.raids_sent += 1;
        self.raid_ready_at = self.now + cfg.settings.rest(w.cooldown_days as u64 * cfg.world.day_ticks);
        let at = self.now + self.raid_walk(map, dep);
        kit.mix = self.mix(cfg, foe.as_ref());
        // Those who come as friends, or with a present, look harmless.
        if !matches!(way, Way::Gift | Way::Guests) {
            self.send(Msg::March { to: owner, lands: at });
        }
        kit.mounts = self.saddle(cfg, party);
        let attack = self.attack(cfg, kit.arms, party) * animals::mounted(cfg, kit.mounts.iter(), party) / 100;
        if demand {
            self.send(Msg::Rally { to: owner, at });
        }
        self.send_at(at, owner, Kind::Raid(Box::new(Raid { from: self.id, party, dep, attack, golems, way, friends, sent: self.now, goal, demand, kit, lone: false })));
    }

    pub(super) fn raid_walk(&self, map: &Map, dep: u32) -> u64 {
        (distance(self.pos, map.deposits[dep as usize].pos) * map.cfg.work.ticks_per_block) as u64
    }

    pub(super) fn send_back(&mut self, map: &Map, to: u32, back: RaidBack) {
        self.send_at(self.now + self.raid_walk(map, back.dep), to, Kind::RaidBack(Box::new(back)));
    }

    /// Raiders arrive.
    pub(super) fn defend(&mut self, map: &Map, raid: Raid) {
        let truce = !raid.friends && self.turns_back(raid.from, raid.sent);
        let worth = if raid.goal == Goal::Deposit { self.holdings.iter().any(|h| h.active && h.dep == raid.dep) } else { self.standing() };
        if truce || !worth {
            // Nothing left to fight over.
            let back = RaidBack { survivors: raid.party, golems: raid.golems, dep: raid.dep, kit: raid.kit, lone: raid.lone, ..Default::default() };
            return self.send_back(map, raid.from, back);
        }
        if raid.demand && self.demand.is_none() {
            return self.face(&map.cfg, raid);
        }
        self.clash(map, raid, false);
    }

    /// `offered` if they could have given in, and still can.
    pub(super) fn clash(&mut self, map: &Map, raid: Raid, offered: bool) {
        let Raid { from, dep, attack, way, friends, goal, mut kit, lone, .. } = raid;
        let party = Force { soldiers: raid.party, golems: raid.golems, ..Default::default() };
        let (cfg, w) = (&map.cfg, &map.cfg.war);
        self.totals.raids_suffered += 1;
        if friends || way == Way::Guests && self.wall.pieces > 0 {
            // Coming in peace was a lie, whether or not anyone believed it.
            self.betrayed(cfg, from);
            self.news.push(News::Betrayed { city: from, with: self.id });
        }
        self.quarrel(from);
        let fooled = self.fooled(cfg, way, friends);
        let start = party.soldiers;
        let people = self.pop;
        if !kit.mounts.is_empty() {
            self.news.push(News::Riding { city: self.id, animals: kit.mounts.iter().map(|b| b.kind).collect() });
        }
        let terms = (offered && goal != Goal::Destroy).then_some(goal);
        let (opening, mut dropped) = self.open_with(cfg, &mut kit, way, fooled || way == Way::Guests);
        let climbed = if fooled { 100 } else { animals::over_the_wall(cfg, &kit.mounts, start, self.wall.guard(&cfg.walls) * opening.guard / 100) };
        let attack = attack * climbed / 100;
        let mix = kit.mix;
        let riders = animals::mounted(cfg, kit.mounts.iter(), start);
        let attack = attack * animals::against_pikes(cfg, riders, &self.garrison(cfg)) / riders;
        let help = if offered { self.in_their_ranks(cfg) } else { 0 };
        // For next time.
        let came = Foe { mix, giants: (party.units(cfg) - start) * 100 / party.units(cfg).max(1), guard: 0 };
        let (mut party, fallen, end) = self.battle(cfg, Some(from), party, Assault { attack, way, fooled, terms, mix, opening, help });
        self.faced = Some(came);
        dropped += fallen + kit.thin(party.soldiers, start);
        if end == End::Held {
            dropped += kit.leave_engine();
            if lone {
                dropped += self.bring_down(cfg, &mut party.golems);
                if party.golems.is_empty() {
                    self.hoard(cfg.golems.gems / 2);
                }
            }
        }
        let sly = self.after_fight(cfg, from, &mut kit.mounts, (party.soldiers, start), (self.pop, people), end == End::Lost);
        let mut back = RaidBack { survivors: party.soldiers, dep, won: end == End::Lost, kept: goal == Goal::Rule, kit, lone, ..Default::default() };
        match end {
            End::Yielded => return self.submit(map, from, party, dep, goal, back.kit, dropped),
            End::Held => self.stock += dropped,
            End::Lost => {
                back.gems = (self.gems + 1) / 2;
                self.gems -= back.gems;
                if goal != Goal::Rule {
                    back.things = self.loot_altar(from);
                    back.pieces = self.hand_over(dep, from);
                }
                if goal == Goal::Destroy {
                    back.more = self.hand_over_rest(from);
                }
                back.loot = dropped + sly + if goal == Goal::Destroy {
                    self.sack(cfg, &party, from)
                } else {
                    let taken = self.stock.min(party.units(cfg) * w.loot_pieces);
                    self.stock -= taken;
                    taken
                };
                if goal == Goal::Rule {
                    self.bow(from);
                }
            }
        }
        back.golems = party.golems;
        back.hearts = party.hearts;
        self.send_back(map, from, back);
        if self.collapsed_at.is_none() {
            self.update_stage(cfg);
        }
    }

    pub(super) fn raid_back(&mut self, map: &Map, raid: RaidBack) {
        if raid.lone {
            self.lone.to = None;
            self.totals.lone_won += raid.won as u32;
        } else {
            self.hear_of_defeat(raid.survivors, raid.won);
            // Only one raid is out at a time, so everyone missing has fallen.
            self.away = 0;
        }
        if self.collapsed_at.is_some() {
            // Home is gone.
            self.totals.ruins += raid.golems.iter().map(|g| g.clay).sum::<i64>();
            if raid.won && !raid.kept {
                self.send(Msg::Release { dep: raid.dep, pieces: raid.pieces });
            }
            for (dep, pieces) in raid.more {
                self.send(Msg::Release { dep, pieces });
            }
            return self.turn_out(raid.survivors, raid.loot + altar::clay(&raid.things) + raid.kit.clay());
        }
        for _ in 0..raid.survivors {
            self.add_soldier();
        }
        if (raid.lone || std::mem::take(&mut self.avatar_out)) && !raid.golems.iter().any(|g| g.kind == golems::AVATAR) {
            self.lost_avatar(&map.cfg);
        }
        if !raid.lone {
            self.colossus_home(&raid.golems);
        }
        self.golems.extend(raid.golems);
        self.hoard(raid.gems);
        self.treasure_hearts(&map.cfg, raid.hearts);
        self.keep_things(raid.things);
        self.stock += raid.loot;
        self.unpack(&raid.kit);
        self.unsaddle(&map.cfg, raid.kit.mounts.clone());
        if raid.won {
            self.totals.raids_won += 1;
        }
        let first = (raid.won && !raid.kept).then_some((raid.dep, raid.pieces));
        for (dep, pieces) in first.into_iter().chain(raid.more) {
            let far = distance(self.pos, map.deposits[dep as usize].pos);
            if far <= self.reach(&map.cfg).max(map.cfg.stages.reach[VILLAGE]) {
                self.add_holding(map, dep, pieces);
            } else {
                // Too far to dig there. It was only ever about the loot.
                self.send(Msg::Release { dep, pieces });
            }
        }
        self.update_stage(&map.cfg);
    }

    /// Fights at home until a side breaks. Returns what is left of the
    /// attackers, clay dropped by the fallen, and how it ended.
    /// A city that was `fooled` opened its gate, so its wall is no help.
    /// With `terms`, it can still give in to what the attackers want.
    fn battle(&mut self, cfg: &Config, from: Option<u32>, mut them: Force, how: Assault) -> (Force, i64, End) {
        let Assault { attack, way, fooled, mut terms, mix, opening, help } = how;
        let skill = self.trained(cfg, cfg.factions[self.faction].defense) * self.championed(cfg) / 100 * animals::against_pikes(cfg, self.cavalry(cfg), &mix) / 100;
        let skill = if self.on_guard() { skill * (100 + cfg.living.ready_percent) / 100 } else { skill };
        let defense = if fooled { skill } else { self.walled(cfg, skill, &them, opening.guard) };
        let garrison = self.garrison(cfg);
        // On the march nobody is ready to fight, big or small.
        let mut us = Force::default();
        if !self.marching {
            us.soldiers = self.defenders(cfg);
            us.golems = std::mem::take(&mut self.golems);
        }
        let kinds = |f: &Force| f.golems.iter().map(|g| g.kind).collect::<Vec<_>>();
        let (attackers, defenders) = (them.soldiers, us.soldiers);
        let (attacking_golems, defending_golems) = (kinds(&them), kinds(&us));

        let holds = |n: i64, start: i64| n > 0 && n * 100 > start * cfg.war.retreat_percent;
        let (a0, d0) = (them.units(cfg), us.units(cfg));
        let share = |all: i64, small: i64| (all - small) * 100 / all.max(1);
        let attack = attack * edge(cfg, &mix, &garrison) / 100 * reach(cfg, &mix, share(d0, defenders)) / 100;
        let defense = defense * reach(cfg, &garrison, share(a0, attackers)) / 100;
        // The rain falls on both, but not everybody minds.
        // And what is baked does not mind it at all.
        let (attack, defense) = (attack * them.heartened(cfg, self.raining) / 100, defense * us.heartened(cfg, self.raining && self.kiln.is_none()) / 100);
        let (mut a, mut d) = (a0, d0);
        let mut backing = self.backing(self.now);
        let (mut dropped, mut yielded) = (0, None);
        while holds(a, a0) && holds(d, d0) {
            // Each clash fells one soldier, or hurts a golem as much as that.
            // Numbers and skill set the odds.
            let ours = self.rng.below((a + help) * attack + (d + backing) * defense) < (a + help) * attack;
            if ours && self.ally_falls(d + self.helpers(self.now)) {
                backing -= 1;
                continue;
            }
            let (soldier, golem) = (if ours { &mut us } else { &mut them }).suffer(cfg, &mut self.rng);
            if ours && soldier {
                self.remove_random();
            }
            if let Some(g) = golem {
                if ours && g.kind == golems::AVATAR {
                    self.lost_avatar(cfg);
                }
                if ours {
                    self.lost_colossus(&g);
                }
                dropped += self.mourn(g);
            }
            (a, d) = (them.units(cfg), us.units(cfg));
            // Once it goes badly, they think again.
            if d * 100 < d0 * cfg.campaigns.waver_percent && let Some(goal) = terms.take()
                && self.loses_heart(cfg, (a + help) * attack * 100 / ((d + backing) * defense).max(1), goal)
            {
                yielded = Some(goal);
                break;
            }
        }
        let fallen = attackers - them.soldiers + defenders - us.soldiers;
        dropped += fallen * cfg.clay.fallen_pieces;
        self.totals.fallen += fallen * (cfg.clay.soldier_pieces - cfg.clay.fallen_pieces);
        self.golems.append(&mut us.golems);
        self.tell_allies(from);
        let won = yielded.is_none() && !holds(d, d0);
        if won {
            them.pick_up(&mut us);
        } else if yielded.is_none() {
            us.pick_up(&mut them);
        }
        self.treasure_hearts(cfg, us.hearts);
        let mut razed = 0;
        if won {
            self.beaten_at = Some(self.now);
            if !fooled && !(way == Way::Ladder && opening.engine.is_some() && !opening.wrecked) {
                self.breach(cfg);
            }
            self.spoil_avatar(cfg);
            self.spoil_wonder(cfg);
            self.spoil_pit(cfg);
            razed = self.wreck(self.buildings * cfg.war.razed_percent / 100);
            self.totals.ruins += razed;
        }
        self.news.push(News::Raid {
            city: self.id, from, attackers, attackers_left: them.soldiers, defenders, won, razed, attacking_golems, defending_golems, way, fooled, yielded: yielded.is_some(),
            arms: [mix, garrison], opening,
        });
        if let (Some(goal), Some(to)) = (yielded, from) {
            self.news.push(News::Yielded { city: self.id, to, goal, fought: true });
        }
        (them, dropped, if won { End::Lost } else if yielded.is_some() { End::Yielded } else { End::Held })
    }

    /// Strays attack for clay. Whoever survives goes back to wandering.
    pub(super) fn ambushed(&mut self, cfg: &Config, members: i64, stock: i64) {
        if self.collapsed_at.is_some() || self.pop == 0 {
            return self.turn_out(members, stock);
        }
        let band = Force { soldiers: members, ..Default::default() };
        let (band, dropped, end) = self.battle(cfg, None, band, Assault { attack: cfg.strays.attack, opening: Opening { guard: 100, ..Default::default() }, ..Default::default() });
        let a = band.soldiers;
        let mut spoils = stock + dropped;
        if end == End::Lost && a > 0 {
            let taken = self.stock.min(a * cfg.war.loot_pieces);
            self.stock -= taken;
            spoils += taken;
            self.turn_out(a, spoils);
        } else {
            self.stock += spoils;
            self.turn_out(a, 0);
        }
        self.update_stage(cfg);
    }

    /// A kiln party of the Legion attacks, to bake whoever it can take. If it wins, some of the people here are
    /// walked to the kiln, and they are gone. Whoever of the party is left goes back down.
    pub(super) fn kilned(&mut self, cfg: &Config, soldiers: i64) {
        let body = cfg.clay.soldier_pieces;
        if self.collapsed_at.is_some() || self.pop == 0 {
            self.totals.fallen += soldiers * body;
            return self.send(Msg::Legion { fell: 0, baked: 0 });
        }
        self.kiln_seen = Some(self.now);
        let band = Force { soldiers, ..Default::default() };
        let (band, dropped, end) = self.battle(cfg, None, band, Assault { attack: cfg.legion.attack, opening: Opening { guard: 100, ..Default::default() }, ..Default::default() });
        self.stock += dropped;
        let mut baked = 0;
        if end == End::Lost && band.soldiers > 0 {
            baked = (self.pop * cfg.legion.take_percent / 100).max(1).min(self.pop);
            for _ in 0..baked {
                self.remove_random();
            }
            self.news.push(News::Baked { city: self.id, people: baked });
        } else {
            self.news.push(News::KilnBroken { city: self.id });
        }
        // Baked clay is used up: it never comes back to the ground.
        self.totals.fallen += (band.soldiers + baked) * body;
        self.send(Msg::Legion { fell: soldiers - band.soldiers, baked });
        self.update_stage(cfg);
    }
}
