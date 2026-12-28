//! Sharing and fighting over deposits.
use super::*;

impl City {
    pub(super) fn contested(&mut self, cfg: &Config, dep: u32, owner: u32, friend: bool) {
        self.claiming = false;
        self.move_target = None;
        let wait = cfg.war.cooldown_days as u64 * cfg.world.day_ticks;
        for k in self.known.iter_mut().filter(|k| k.dep == dep) {
            k.blocked_until = self.now + wait;
        }
        if friend {
            self.send_at(self.now, owner, Kind::ShareAsk { from: self.id, dep });
            return;
        }
        let truce = self.truce_with(owner, self.now);
        if !truce {
            self.quarrel(owner);
        }
        if self.war_target.is_none() && self.now >= self.raid_ready_at {
            // Cities with no clay left are twice as willing to fight. Only they
            // would break a truce over it.
            let desperate = self.active_holdings() == 0;
            let odds = match (truce, desperate) {
                (true, false) => 0,
                (true, true) => cfg.diplomacy.break_percent,
                (false, _) => 100 * (1 + desperate as i64),
            };
            if self.rng.percent(cfg.factions[self.faction].raid_percent * odds / 100) {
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
        // Not while their own envoys are there.
        if self.mission.as_ref().is_some_and(|m| m.to == owner) {
            return;
        }
        if self.pop >= w.min_population {
            let way = self.choose_way(&map.cfg, owner);
            self.march_on(map, owner, dep, way);
        }
    }

    pub(crate) fn any_deposit(&self) -> Option<u32> {
        self.holdings.iter().find(|h| h.active).map(|h| h.dep)
    }

    pub(crate) fn march_on(&mut self, map: &Map, owner: u32, dep: u32, way: Way) {
        let (cfg, w) = (&map.cfg, &map.cfg.war);
        if self.away > 0 {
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
        let golems = self.march_golems(cfg);
        let party = self.pop * w.party_percent / 100;
        for _ in 0..party {
            self.remove_random();
        }
        self.away += party;
        self.totals.raids_sent += 1;
        self.raid_ready_at = self.now + w.cooldown_days as u64 * cfg.world.day_ticks;
        let at = self.now + self.raid_walk(map, dep);
        let attack = self.trained(cfg, cfg.factions[self.faction].attack);
        self.send_at(at, owner, Kind::Raid(Box::new(Raid { from: self.id, party, dep, attack, golems, way, friends, sent: self.now })));
    }

    fn raid_walk(&self, map: &Map, dep: u32) -> u64 {
        (distance(self.pos, map.deposits[dep as usize].pos) * map.cfg.work.ticks_per_block) as u64
    }

    pub(super) fn defend(&mut self, map: &Map, raid: Raid) {
        let Raid { from, dep, attack, way, friends, .. } = raid;
        let party = Force { soldiers: raid.party, golems: raid.golems };
        let (cfg, w) = (&map.cfg, &map.cfg.war);
        let truce = !friends && self.turns_back(from, raid.sent);
        let Some(h) = self.holdings.iter().position(|h| h.active && h.dep == dep && !truce) else {
            // Nothing left to fight over.
            let back = RaidBack { survivors: party.soldiers, loot: 0, dep, pieces: 0, won: false, golems: party.golems, gems: 0 };
            return self.send_at(self.now + self.raid_walk(map, dep), from, Kind::RaidBack(Box::new(back)));
        };
        self.totals.raids_suffered += 1;
        if friends || way == Way::Guests && self.wall.pieces > 0 {
            // Coming in peace was a lie, whether or not anyone believed it.
            self.betrayed(cfg, from);
            self.news.push(News::Betrayed { city: from, with: self.id });
        }
        self.quarrel(from);
        let fooled = self.fooled(cfg, way, friends);
        let (party, dropped, won) = self.battle(cfg, Some(from), party, attack, way, fooled);
        let (mut loot, mut pieces, mut gems) = (0, 0, 0);
        if won {
            pieces = self.close_holding(h);
            let taken = self.stock.min(party.units(cfg) * w.loot_pieces);
            self.stock -= taken;
            loot = taken + dropped;
            gems = (self.gems + 1) / 2;
            self.gems -= gems;
            self.send(Msg::Transfer { dep, to: from });
        } else {
            self.stock += dropped;
        }
        let back = RaidBack { survivors: party.soldiers, loot, dep, pieces, won, golems: party.golems, gems };
        self.send_at(self.now + self.raid_walk(map, dep), from, Kind::RaidBack(Box::new(back)));
        self.update_stage(cfg);
    }

    pub(super) fn raid_back(&mut self, map: &Map, raid: RaidBack) {
        // Only one raid is out at a time, so everyone missing has fallen.
        self.away = 0;
        for _ in 0..raid.survivors {
            self.add_soldier();
        }
        if std::mem::take(&mut self.avatar_out) && !raid.golems.iter().any(|g| g.kind == golems::AVATAR) {
            self.lost_avatar(&map.cfg);
        }
        self.golems.extend(raid.golems);
        self.hoard(raid.gems);
        self.stock += raid.loot;
        if raid.won {
            self.totals.raids_won += 1;
            let far = distance(self.pos, map.deposits[raid.dep as usize].pos);
            if far <= self.reach(&map.cfg).max(map.cfg.stages.reach[VILLAGE]) {
                self.add_holding(map, raid.dep, raid.pieces);
            } else {
                // Too far to dig there. It was only ever about the loot.
                self.send(Msg::Release { dep: raid.dep, pieces: raid.pieces });
            }
        }
        self.update_stage(&map.cfg);
    }

    /// Fights at home until a side breaks. Returns what is left of the
    /// attackers, clay dropped by the fallen, and whether the attackers won.
    /// A city that was `fooled` opened its gate, so its wall is no help.
    fn battle(&mut self, cfg: &Config, from: Option<u32>, mut them: Force, attack: i64, way: Way, fooled: bool) -> (Force, i64, bool) {
        let skill = self.trained(cfg, cfg.factions[self.faction].defense);
        let defense = if fooled { skill } else { self.walled(cfg, skill, &them) };
        // On the march nobody is ready to fight, big or small.
        let mut us = Force { soldiers: 0, golems: Vec::new() };
        if !self.marching {
            us.soldiers = (self.pop * self.rallied(cfg) + 99) / 100;
            us.golems = std::mem::take(&mut self.golems);
        }
        let kinds = |f: &Force| f.golems.iter().map(|g| g.kind).collect::<Vec<_>>();
        let (attackers, defenders) = (them.soldiers, us.soldiers);
        let (attacking_golems, defending_golems) = (kinds(&them), kinds(&us));

        let holds = |n: i64, start: i64| n > 0 && n * 100 > start * cfg.war.retreat_percent;
        let (a0, d0) = (them.units(cfg), us.units(cfg));
        let (mut a, mut d) = (a0, d0);
        let mut dropped = 0;
        while holds(a, a0) && holds(d, d0) {
            // Each clash fells one soldier, or hurts a golem as much as that.
            // Numbers and skill set the odds.
            let ours = self.rng.below(a * attack + d * defense) < a * attack;
            let (soldier, golem) = (if ours { &mut us } else { &mut them }).suffer(cfg, &mut self.rng);
            if ours && soldier {
                self.remove_random();
            }
            if let Some(g) = golem {
                if ours && g.kind == golems::AVATAR {
                    self.lost_avatar(cfg);
                }
                dropped += self.mourn(g);
            }
            (a, d) = (them.units(cfg), us.units(cfg));
        }
        let fallen = attackers - them.soldiers + defenders - us.soldiers;
        dropped += fallen * cfg.clay.fallen_pieces;
        self.totals.fallen += fallen * (cfg.clay.soldier_pieces - cfg.clay.fallen_pieces);
        self.golems.append(&mut us.golems);
        let won = !holds(d, d0);
        let mut razed = 0;
        if won {
            self.beaten_at = Some(self.now);
            if !fooled {
                self.breach(cfg);
            }
            self.spoil_avatar(cfg);
            self.spoil_wonder(cfg);
            razed = self.wreck(self.buildings * cfg.war.razed_percent / 100);
            self.totals.ruins += razed;
        }
        self.news.push(News::Raid {
            city: self.id, from, attackers, attackers_left: them.soldiers, defenders, won, razed, attacking_golems, defending_golems, way, fooled,
        });
        (them, dropped, won)
    }

    /// Strays attack for clay. Whoever survives goes back to wandering.
    pub(super) fn ambushed(&mut self, cfg: &Config, members: i64, stock: i64) {
        if self.collapsed_at.is_some() || self.pop == 0 {
            return self.turn_out(members, stock);
        }
        let band = Force { soldiers: members, golems: Vec::new() };
        let (band, dropped, won) = self.battle(cfg, None, band, cfg.strays.attack, Way::Gate, false);
        let a = band.soldiers;
        let mut spoils = stock + dropped;
        if won && a > 0 {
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
}
