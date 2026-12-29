//! What players can do to a city, and what the game may read about it.
use super::*;
use crate::opinion::Deed;
use serde::Serialize;

/// number, generation, job, holding, load, start, end, tool in hand
type Person = (u32, u32, u8, u32, i64, u64, u64, u8);

/// The parts of a demand, as listed where it is used.
type Outside = (u32, super::campaign::Goal, u64, i64, i64, i64, bool, bool);

/// A city as the game sees it.
#[derive(Serialize)]
pub struct CityView<'a> {
    id: u32,
    faction: usize,
    x: i64,
    z: i64,
    stage: usize,
    /// Beyond the first.
    districts: u32,
    great: bool,
    pop: i64,
    stock: i64,
    buildings: i64,
    /// Clay knocked out of them and not yet put back.
    damage: i64,
    /// Visible pieces in the buildings once nothing is damaged.
    shown: i64,
    hungry: i64,
    known: usize,
    alive: bool,
    /// Whether it has built a kiln, so that what it shapes is baked.
    kiln: bool,
    march: Option<(Pos, u64, u64)>,
    soldiers: Vec<Person>,
    /// number, deposit, x, z, ground, pile, cut off by a rival's wall
    holdings: Vec<(usize, u32, i64, i64, i64, i64, bool)>,
    /// A camp on the move that will not get through.
    blocked: bool,
    /// number, kind, health, full health, clay left when it falls, and what it has for a heart
    golems: Vec<(u32, usize, i64, i64, i64, Option<super::hearts::Heart>)>,
    /// Waiting for a golem.
    hearts: &'a [super::hearts::Heart],
    /// Diamonds in store and how many an avatar takes, and the player it looks like.
    gems: (i64, i64),
    /// What the avatar is to bring and how many, the grade of its tools, blocks of stairs down so far, and
    /// the holes still to be made. Only if there is one at home.
    #[serde(skip_serializing_if = "Option::is_none")]
    #[allow(clippy::type_complexity)]
    labour: Option<(Option<(avatar::Want, i64)>, usize, i64, [i64; avatar::DIGS])>,
    likeness: Option<&'a str>,
    /// The one being shaped: kind, start, end
    moulding: Option<(usize, u64, u64)>,
    /// stage it is for, pieces up, pieces in all, donated stone and wood waiting,
    /// pieces in the inner one, and pieces knocked out that count as up
    wall: (usize, i64, i64, i64, i64, i64, i64),
    /// kind, clay in it, clay when whole, whether it was ever finished
    wonders: Vec<(super::wonder::Marvel, i64, i64, bool)>,
    /// The wonder it would like next, what that needs besides clay, how many it has, and how many it takes.
    treasure: Option<(super::wonder::Marvel, super::goods::Good, i64, i64)>,
    goods: &'a [i64],
    /// Animals at home, how many there is room for, and one being broken in.
    beasts: &'a [super::animals::Beast],
    stalls: usize,
    taming: Option<&'a super::animals::Taming>,
    tools: &'a super::tools::Tools,
    gear: &'a super::gear::Store,
    mine: &'a super::mine::Mine,
    lump: &'a super::waking::Lump,
    /// What lies on the altars, and what they have from them.
    altar: &'a super::altar::Altar,
    /// The colossus that is being made.
    #[serde(skip_serializing_if = "Option::is_none")]
    pit: Option<super::colossus::PitView>,
    overlord: Option<u32>,
    /// How it feels about that.
    bond: Option<&'a super::empire::Bond>,
    /// Players it has just listened to about that.
    told_by: Vec<&'a str>,
    /// A war it prepares: on whom, why, what for, since when, when they leave, and how much of the arms is made, in percent.
    campaign: Option<(u32, super::campaign::Reason, super::campaign::Goal, u64, u64, i64)>,
    /// What it has made for that: how many carry each kind of weapon in percent, fusers, and an engine.
    kit: Option<(super::arms::Mix, i64, Option<super::arms::Engine>)>,
    /// The same weapons for those at home.
    garrison: super::arms::Mix,
    /// An army at the gates: whose, what for, until when it waits, how many came, how strong they are and how strong the city is.
    /// Then whether it broke away from them before, and whether a player stands with them.
    demand: Option<Outside>,
    status: super::status::Status,
    relations: &'a [Relation],
}

impl City {
    pub fn view(&self, map: &Map) -> CityView<'_> {
        let s = &self.soldiers;
        CityView {
            id: self.id, faction: self.faction, x: self.pos.0, z: self.pos.1, stage: self.stage, districts: self.districts, great: self.districts >= map.cfg.districts.great, pop: self.pop,
            stock: self.stock, buildings: self.buildings, damage: self.damage, shown: map.cfg.shown(self.buildings + self.damage), hungry: self.hungry_days, known: self.known.len(),
            alive: self.collapsed_at.is_none(), kiln: self.kiln.is_some(), march: self.march,
            soldiers: (0..s.job.len()).filter(|&i| s.job[i] != Job::Dead)
                .map(|i| (i as u32, s.generation[i], s.job[i] as u8, s.target[i], s.load[i], s.since[i], s.until[i], self.held(i))).collect(),
            holdings: self.holdings.iter().enumerate().filter(|(_, h)| h.active).map(|(i, h)| {
                let p = map.deposits[h.dep as usize].pos;
                (i, h.dep, p.0, p.1, h.ground, h.pile, h.shut.is_some())
            }).collect(),
            blocked: self.block.is_some(),
            golems: self.golems.iter().map(|g| (g.id, g.kind, g.health, map.cfg.golem_health(g.kind), g.remains(), g.heart)).collect(),
            hearts: self.hearts(),
            gems: (self.gems, map.cfg.golems.gems),
            labour: self.avatar().map(|_| (self.avatar_wants(&map.cfg), self.mine.pick, self.labour.stairs, self.labour.owed)),
            likeness: self.likeness.as_deref(),
            moulding: self.moulding.map(|m| (m.kind, m.since, m.until)),
            wall: (self.wall.tier, self.wall.pieces, self.wall.ring(&map.cfg.walls), self.wall.stone, self.wall.wood, map.cfg.walls.pieces[self.wall.tier], self.wall.broken),
            wonders: self.wonders().iter().map(|w| (w.kind, w.clay, map.cfg.wonders.cost(), w.finished.is_some())).collect(),
            treasure: self.dream().map(|k| (k, k.needs(), self.goods.count(k.needs()), map.cfg.wonders.rare)),
            goods: self.goods.list(),
            beasts: self.beasts(),
            stalls: self.stalls(&map.cfg),
            taming: self.taming(),
            tools: self.tools(),
            gear: self.gear(),
            mine: self.mine(),
            lump: self.lump(),
            altar: self.altar(),
            pit: self.pit_view(&map.cfg),
            overlord: self.overlord,
            bond: self.overlord.map(|_| self.bond()),
            told_by: self.told_by(&map.cfg, self.now).collect(),
            campaign: self.campaign().map(|c| (c.target, c.reason, c.goal, c.since, c.leaves, self.armed(&map.cfg))),
            kit: self.campaign().map(|c| (self.mix(&map.cfg, c.foe.as_ref()), c.kit.fusers, c.kit.engine)),
            garrison: self.garrison(&map.cfg),
            demand: self.demand().map(|d| (d.from, d.goal, d.until, d.party, d.might, self.might_home(&map.cfg), self.won_back_by(d), self.in_their_ranks(&map.cfg) > 0)),
            status: self.status(&map.cfg),
            relations: &self.relations,
        }
    }

    pub(crate) fn learn(&mut self, dep: u32) {
        self.known.push(Known { dep, blocked_until: 0 });
    }

    /// Clay the game can still show in the ground: everything nobody has dug.
    pub(crate) fn ground_at(&self, dep: u32) -> i64 {
        self.holdings.iter().filter(|h| h.active && h.dep == dep).map(|h| h.ground).sum()
    }

    /// Clay came back into ground this city works. False if it works none of that deposit now.
    pub(crate) fn gain_ground(&mut self, dep: u32, pieces: i64) -> bool {
        match self.holdings.iter_mut().find(|h| h.active && h.dep == dep) {
            Some(h) => {
                h.ground += pieces;
                true
            }
            None => false,
        }
    }

    /// Diggers already on their way keep what they were promised.
    pub(crate) fn lose_ground(&mut self, dep: u32, pieces: i64) -> i64 {
        let Some(t) = self.holdings.iter().position(|h| h.active && h.dep == dep) else { return 0 };
        let h = &mut self.holdings[t];
        let got = pieces.min(h.ground - h.dig_reserved).max(0);
        h.ground -= got;
        if h.ground == 0 && h.pile == 0 {
            self.close_holding(t);
            self.send(Msg::Release { dep, pieces: 0 });
        }
        got
    }

    pub(crate) fn give(&mut self, cfg: &Config, pieces: i64) {
        self.stock += pieces;
        self.consider_birth(cfg);
    }

    pub(crate) fn has(&self, i: u32, generation: u32) -> bool {
        let i = i as usize;
        i < self.soldiers.job.len() && self.soldiers.job[i] != Job::Dead && self.soldiers.generation[i] == generation
    }

    /// Takes one soldier out of the city, a given one or anyone.
    pub(crate) fn take(&mut self, who: Option<(u32, u32)>) -> bool {
        match who {
            Some((i, generation)) if self.has(i, generation) => self.remove_soldier(i as usize),
            Some(_) => return false,
            None if self.pop == 0 => return false,
            None => self.remove_random(),
        }
        true
    }

    pub(crate) fn welcome(&mut self, cfg: &Config, members: i64) {
        for _ in 0..members {
            self.add_soldier();
        }
        self.update_stage(cfg);
    }

    /// Something a giant did here, which they will tell others about.
    pub(crate) fn judge(&mut self, cfg: &Config, now: u64, player: &str, deed: Deed, weight: i64) {
        self.make_of(cfg, now, player, deed, weight);
        self.witness(cfg, player, deed, weight);
    }

    /// What a sister town thinks of a giant becomes what they think. Someone they were told of is no surprise, so there is no panic.
    pub(crate) fn take_word(&mut self, cfg: &Config, now: u64, player: &str, trust: i64) {
        let new = !self.relations.iter().any(|r| r.player == player);
        self.make_of(cfg, now, player, Deed::Seen, 1);
        if let Some(r) = self.relations.iter_mut().find(|r| r.player == player) {
            r.trust = trust.clamp(-100, 100);
            if new {
                r.alarm_until = now;
            }
        }
    }

    /// What they make of something a giant did. New giants cause a panic first.
    pub(crate) fn make_of(&mut self, cfg: &Config, now: u64, player: &str, deed: Deed, weight: i64) {
        let f = &cfg.factions[self.faction];
        let i = self.relations.iter().position(|r| r.player == player).unwrap_or_else(|| {
            let mut r = Relation::new(cfg, f, player, now);
            self.think_back(cfg, &mut r);
            self.relations.push(r);
            self.relations.len() - 1
        });
        let r = &mut self.relations[i];
        let from = r.approach;
        r.see(cfg, f, now, deed, weight);
        if r.approach != from {
            self.news.push(News::Turned { city: self.id, player: player.into(), from, to: r.approach });
        }
    }
}
