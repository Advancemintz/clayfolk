//! Sharing and fighting over deposits.
use super::*;

impl City {
    pub(super) fn contested(&mut self, cfg: &Config, dep: u32, owner: u32, faction: usize) {
        self.claiming = false;
        self.move_target = None;
        let wait = cfg.war.cooldown_days as u64 * cfg.world.day_ticks;
        for k in self.known.iter_mut().filter(|k| k.dep == dep) {
            k.blocked_until = self.now + wait;
        }
        if faction == self.faction {
            self.send_at(self.now, owner, Kind::ShareAsk { from: self.id, dep });
        } else if self.war_target.is_none() && self.now >= self.raid_ready_at {
            // Cities with no clay left are twice as willing to fight.
            let desperate = 1 + (self.active_holdings() == 0) as i64;
            if self.rng.percent(cfg.factions[self.faction].raid_percent * desperate) {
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
        if self.pop >= w.min_population {
            self.march_on(map, owner, dep);
        }
    }

    pub(crate) fn any_deposit(&self) -> Option<u32> {
        self.holdings.iter().find(|h| h.active).map(|h| h.dep)
    }

    pub(crate) fn march_on(&mut self, map: &Map, owner: u32, dep: u32) {
        let (cfg, w) = (&map.cfg, &map.cfg.war);
        if self.away > 0 {
            return; // one raid at a time
        }
        let party = self.pop * w.party_percent / 100;
        for _ in 0..party {
            self.remove_random();
        }
        self.away += party;
        self.totals.raids_sent += 1;
        self.raid_ready_at = self.now + w.cooldown_days as u64 * cfg.world.day_ticks;
        let at = self.now + self.raid_walk(map, dep);
        let attack = cfg.factions[self.faction].attack;
        self.send_at(at, owner, Kind::Raid { from: self.id, party, dep, attack });
    }

    fn raid_walk(&self, map: &Map, dep: u32) -> u64 {
        (distance(self.pos, map.deposits[dep as usize].pos) * map.cfg.work.ticks_per_block) as u64
    }

    pub(super) fn defend(&mut self, map: &Map, from: u32, party: i64, dep: u32, attack: i64) {
        let (cfg, w) = (&map.cfg, &map.cfg.war);
        let Some(h) = self.holdings.iter().position(|h| h.active && h.dep == dep) else {
            // Nothing left to fight over.
            let back = Kind::RaidBack { survivors: party, loot: 0, dep, pieces: 0, won: false };
            return self.send_at(self.now + self.raid_walk(map, dep), from, back);
        };
        self.totals.raids_suffered += 1;
        let guards = if self.marching { 0 } else { (self.pop * w.defend_percent + 99) / 100 };
        let defense = cfg.factions[self.faction].defense;
        let (a, dropped, won) = self.battle(cfg, party, attack, guards, defense);
        self.news.push(News::Raid { city: self.id, from: Some(from), attackers: party, attackers_left: a, defenders: guards, won });
        let (mut loot, mut pieces) = (0, 0);
        if won {
            pieces = self.close_holding(h);
            let taken = self.stock.min(a * w.loot_pieces);
            self.stock -= taken;
            loot = taken + dropped;
            self.send(Msg::Transfer { dep, to: from });
        } else {
            self.stock += dropped;
        }
        let back = Kind::RaidBack { survivors: a, loot, dep, pieces, won };
        self.send_at(self.now + self.raid_walk(map, dep), from, back);
        self.update_stage(cfg);
    }

    pub(super) fn raid_back(&mut self, map: &Map, survivors: i64, loot: i64, dep: u32, pieces: i64, won: bool) {
        // Only one raid is out at a time, so everyone missing has fallen.
        self.away = 0;
        for _ in 0..survivors {
            self.add_soldier();
        }
        self.stock += loot;
        if won {
            self.totals.raids_won += 1;
            self.add_holding(map, dep, pieces);
        }
        self.update_stage(&map.cfg);
    }

    /// Fights until a side breaks. Returns surviving attackers, clay dropped
    /// by the fallen, and whether the attackers won.
    fn battle(&mut self, cfg: &Config, party: i64, attack: i64, guards: i64, defense: i64) -> (i64, i64, bool) {
        let holds = |n: i64, start: i64| n > 0 && n * 100 > start * cfg.war.retreat_percent;
        let (mut a, mut d) = (party, guards);
        while holds(a, party) && holds(d, guards) {
            // Each clash fells one soldier. Numbers and skill set the odds.
            if self.rng.below(a * attack + d * defense) < a * attack {
                d -= 1;
                self.remove_random();
            } else {
                a -= 1;
            }
        }
        let fallen = party - a + guards - d;
        let dropped = fallen * cfg.clay.fallen_pieces;
        self.totals.fallen += fallen * cfg.clay.soldier_pieces - dropped;
        (a, dropped, !holds(d, guards))
    }

    /// Strays attack for clay. Whoever survives goes back to wandering.
    pub(super) fn ambushed(&mut self, cfg: &Config, members: i64, stock: i64) {
        if self.collapsed_at.is_some() || self.pop == 0 {
            return self.turn_out(members, stock);
        }
        let guards = if self.marching { 0 } else { (self.pop * cfg.war.defend_percent + 99) / 100 };
        let defense = cfg.factions[self.faction].defense;
        let (a, dropped, won) = self.battle(cfg, members, cfg.strays.attack, guards, defense);
        self.news.push(News::Raid { city: self.id, from: None, attackers: members, attackers_left: a, defenders: guards, won });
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
