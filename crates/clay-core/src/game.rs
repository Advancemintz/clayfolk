//! What the game asks of a running world, and what it tells it.
use crate::city::{animals::Animal, lone::Mark, arms::Kit, campaign::{Campaign, Goal, Reason}};
use crate::city::{CityView, avatar::{Dig, Want}, Kind, STAGES, golems::COLOSSUS, gear::Gear, goods::Good, tools::{self, Tool}, letters::{self, Letter}, mine, outpost, siege::Way, supply::Need, trade::{self, Load, Walk, Ware, on_way}, wonder::Marvel};
use crate::news::News;
use crate::opinion::Deed;
use crate::world::{Pos, World, distance};
use serde::{Deserialize, Serialize};

#[derive(Debug, Deserialize)]
#[serde(tag = "act", rename_all = "snake_case")]
pub enum Act {
    /// A player did something a city noticed.
    Deed { city: u32, player: String, deed: Deed, #[serde(default)] weight: i64 },
    /// Clay handed over.
    Give { city: u32, pieces: i64 },
    /// A soldier was killed in the world, leaving some clay behind there.
    Slay { city: u32, soldier: u32, generation: u32 },
    /// A soldier was picked up.
    Grab { city: u32, soldier: u32, generation: u32 },
    /// Soldiers become real mobs for a while.
    Borrow { city: u32, count: i64 },
    /// They come home, or strays from the world join.
    Join { city: u32, count: i64 },
    /// Word from a sister town in the other world of what it thinks of a giant. They take it as their own.
    Heard { city: u32, player: String, trust: i64 },
    /// Strays in the world start a camp.
    Found {
        x: i64, z: i64, count: i64,
        #[serde(default)]
        made: bool,
        /// Which one they belong to, if that is known already. A player may have dyed them.
        #[serde(default)]
        faction: Option<usize>,
    },
    /// A player dug clay out of a deposit.
    Mine { deposit: u32, pieces: i64, #[serde(default)] player: Option<String> },
    Rain { cities: Vec<u32>, raining: bool },
    /// They keep this day quiet, after a loss, and leave most of their work until the next.
    Quiet { city: u32, day: u64 },
    /// What whoever runs the world has chosen. What is left out is as usual.
    Settings(crate::settings::Settings),
    /// For trying things out: one city marches on another at once. With a `goal`
    /// it stops outside first and says what it wants.
    /// Sends a fresh avatar out alone, with one from nowhere if there is none.
    Lone { from: u32, to: u32 },
    Raid { from: u32, to: u32, #[serde(default)] way: Option<Way>, #[serde(default)] goal: Option<Goal> },
    /// For trying things out: one city prepares a war on another for this many days.
    War { from: u32, to: u32, goal: Goal, days: u64 },
    /// A player stands by a city that faces an army.
    Stand { city: u32 },
    /// A player stands with the army of its old ruler outside a city that broke away.
    March { city: u32, player: String },
    /// For trying things out: a city answers to another from now on, and this is how unhappy it is about that, from 0 to 100.
    Swear { city: u32, to: u32, #[serde(default)] unrest: i64 },
    /// For trying things out: a city breaks away from the one it answers to.
    Rebel { city: u32 },
    /// A player tells a city to break away from the one it answers to, or to stay with it.
    Side { city: u32, player: String, free: bool },
    /// For trying things out: a truce between two rivals.
    Truce { a: u32, b: u32 },
    /// For trying things out: the same, but they become allies.
    Ally { a: u32, b: u32 },
    /// For trying things out: one city sends soldiers to stand by another, as an ally with people enough would.
    Rescue { from: u32, to: u32 },
    /// For trying things out: one city sends envoys to a rival.
    Envoys { from: u32, to: u32 },
    /// For trying things out: the same, with as much clay as peace costs, out of nowhere.
    Offer { from: u32, to: u32 },
    /// For trying things out: a kiln party of the Legion comes up at the open seep nearest a city, and makes for it.
    KilnParty { to: u32 },
    /// A player struck down this many of a kiln party where it walks.
    Strike { party: u32, n: i64 },
    /// For trying things out: a city has umber enough for a kiln, and builds it.
    Kiln { city: u32 },
    /// For trying things out: one city sends a caravan to another, even without a truce.
    Trade { from: u32, to: u32 },
    /// For trying things out: one city lies in wait for another's caravan, if there is one.
    Rob { from: u32, to: u32 },
    /// A player whom a city may trust with a letter is at hand. With `force`,
    /// for trying things out, it does so whatever it thinks of them.
    Entrust { city: u32, player: String, #[serde(default)] force: bool },
    /// A player hands over a letter by that number of `from`, in `city`. Back
    /// where it came from, it is simply returned.
    Deliver { city: u32, from: u32, id: u32, player: String, #[serde(default)] opened: bool },
    /// For trying things out: one city sends a runner to another.
    Write { from: u32, to: u32 },
    /// For trying things out: a finished outpost with people in it.
    Outpost { city: u32, ware: Ware },
    /// For trying things out: a supply caravan to one of its outposts.
    Supply { city: u32 },
    /// For trying things out: help for another city, needed or not.
    Aid { from: u32, to: u32, need: Need },
    /// For trying things out: one city goes for the nearest outpost of another.
    Foray { from: u32, to: u32 },
    /// A golem has business with a player for this long, so it stays off raids.
    Engage { city: u32, golem: u32, ticks: u64 },
    /// A golem was hurt in the world and has this much health left.
    Wound { city: u32, golem: u32, health: i64 },
    /// A golem was killed in the world, leaving some clay behind there.
    Fell { city: u32, golem: u32 },
    /// For trying things out: a finished golem, clay and all.
    Mould { city: u32, kind: usize },
    /// The avatar is at work where a player could see it, so it is not worked out here as well.
    Toil { city: u32, ticks: i64 },
    /// It came home with this many blocks or items.
    Haul { city: u32, want: Want, count: i64 },
    /// This many of the blocks it dug while nobody was near are gone from the world now.
    Dug { city: u32, dig: Dig, blocks: i64 },
    /// There is none of it nearby that it may take.
    Nowhere { city: u32, want: Want },
    /// Diamonds handed over.
    Gems { city: u32, count: i64 },
    /// Something fit for the heart of a golem, given.
    Heart { city: u32, heart: crate::city::hearts::Heart },
    /// Something other than clay, stone and wood handed over.
    Goods { city: u32, good: Good, count: i64 },
    /// A player gives them a tool that is good for so many more blocks, or wants it back.
    Lend { city: u32, gear: Gear, left: i64 },
    TakeBack { city: u32, gear: Gear, player: String },
    /// People leave their work at home for a moment, until there are this many.
    Call { city: u32, count: usize, ticks: u64 },
    /// Tools of theirs that someone brought them.
    Tools {
        city: u32, tool: Tool, count: i64,
        /// 0 for clay, and 1 to 3 for flint, copper and iron.
        #[serde(default)]
        grade: usize,
    },
    /// For trying things out: a village has dug this much deeper, and has ore and picks for what it found.
    Sink { city: u32, depth: i64 },
    /// For trying things out: a village has an iron mine that broke through to the land under the map.
    Breach { city: u32 },
    /// For trying things out: a lump of clay gets up.
    Wake { city: u32 },
    /// For trying things out: they have what is made at that altar.
    Craft { city: u32, kind: Marvel },
    /// For trying things out: a city starts on a wonder, or has it at once. Without a kind it is up to them.
    Wonder {
        city: u32,
        whole: bool,
        #[serde(default)]
        kind: Option<Marvel>,
    },
    /// Somebody broke this much clay out of a wonder and it is gone.
    Chip {
        city: u32,
        pieces: i64,
        #[serde(default)]
        kind: Option<Marvel>,
    },
    /// Somebody broke this much clay out of the colossus that lies in the pit, and it is gone.
    Spoil { city: u32, pieces: i64 },
    /// For trying things out: a colossus lies in a pit there, done to this percent.
    Pit { city: u32, percent: i64 },
    /// For trying things out: a city starts on its avatar, whatever its size.
    Shape { city: u32 },
    /// Somebody broke this much clay out of the buildings and it is gone.
    Damage { city: u32, pieces: i64 },
    /// Pieces were knocked out of the wall around a city.
    Hole { city: u32, pieces: i64 },
    /// The same for its long wall to another city.
    LongHole { city: u32, to: u32, pieces: i64 },
    /// Which animals live around a city, for it to tame.
    Fauna { city: u32, kinds: Vec<Animal> },
    /// A tame animal handed over, or just there for trying things out.
    Beast { city: u32, kind: Animal },
    /// For trying things out: a city starts to tame one of these.
    Tame { city: u32, kind: Animal },
    /// One from the stable was set free or killed.
    Unleash { city: u32, beast: u32 },
    /// The one they were breaking in is gone.
    Shoo { city: u32 },
    /// Building material handed over, in pieces.
    Donate { city: u32, #[serde(default)] stone: i64, #[serde(default)] wood: i64 },
    /// For trying things out: a city with this many districts.
    Expand { city: u32, districts: u32 },
    /// For trying things out: a finished wall, and a long one to another city.
    Wall { city: u32, tier: usize, #[serde(default)] to: Option<u32> },
    /// A wall of `by` stands between a city and a deposit, with no way round. `home` if it is the city that is
    /// walled in. `caught` are those on the wrong side, by number and generation.
    CutOff { city: u32, by: u32, deposit: u32, #[serde(default)] home: bool, #[serde(default)] caught: Vec<(u32, u32)> },
    /// A camp on the move is walled in by `by`, or if there is a `stop`, gets no further than that.
    Blocked { city: u32, by: u32, #[serde(default)] stop: Option<Pos> },
    /// There is a way again, to a deposit or for a camp on the move.
    /// `away` is how far those waiting have to walk home, if it is not all the way.
    LetOut { city: u32, #[serde(default)] deposit: Option<u32>, #[serde(default)] away: Option<i64> },
}

#[derive(Debug, Deserialize)]
pub struct Ask {
    /// Cities to describe in full.
    pub cities: Vec<u32>,
    /// Deposits within `range` of these spots are listed.
    pub spots: Vec<Pos>,
    pub range: i64,
}

#[derive(Serialize)]
pub struct View<'a> {
    now: u64,
    /// number, faction, x, z, stage, people, alive, the city it answers to
    #[allow(clippy::type_complexity)]
    all: Vec<(u32, usize, i64, i64, usize, i64, bool, u32)>,
    cities: Vec<CityView<'a>>,
    /// number, x, z, pieces left in the ground, owner or -1
    deposits: Vec<(u32, i64, i64, i64, i64)>,
    /// Long walls passing near: city, faction, city it leads to, x, z, end x, end z, pieces up, pieces in all,
    /// pieces knocked out that count as up
    #[allow(clippy::type_complexity)]
    long_walls: Vec<(u32, usize, u32, i64, i64, i64, i64, i64, i64, i64)>,
    /// The walls along the borders of empires: whose, and how far along they are.
    borders: Vec<(u32, crate::city::border::Border)>,
    /// Pairs of rivals who have a truce, when it runs out, and whether it is an alliance.
    truces: Vec<(u32, u32, u64, bool)>,
    /// Cities whose signal fires burn.
    fires: Vec<u32>,
    envoys: Vec<Trip>,
    outposts: Vec<PostView>,
    /// Every open seep: number, x, z
    seeps: Vec<(u32, i64, i64)>,
    /// Kiln parties of the Legion near one of the spots: number, x, z, soldiers, the city they make for
    parties: Vec<(u32, i64, i64, i64, u32)>,
    news: Vec<News>,
}

/// An outpost near one of the spots, or with one near the way to it.
#[derive(Serialize)]
struct PostView {
    city: u32,
    faction: usize,
    id: u32,
    ware: Ware,
    /// The deposit, or -1.
    deposit: i64,
    x: i64,
    z: i64,
    /// Where the city is.
    home: Pos,
    /// Clay in the huts, and in finished ones.
    clay: i64,
    most: i64,
    /// Whether anybody has moved in.
    open: bool,
    /// Pieces waiting to be brought home.
    waiting: i64,
    /// Those who are there: number, generation
    crew: Vec<(u32, u32)>,
}

/// Envoys, a caravan, robbers, a runner or soldiers helping an ally, near one of the spots.
#[derive(Serialize)]
struct Trip {
    city: u32,
    faction: usize,
    to: u32,
    from: Pos,
    end: Pos,
    left: u64,
    walk: u64,
    stay: u64,
    /// "envoys", "caravan", "robbers", "runner" or "aid"
    what: &'static str,
    /// Empty while nobody has answered. For robbers, whether they got the load.
    agreed: Option<bool>,
    load: Load,
    /// What a runner still has to hand over.
    letter: Option<Letter>,
    /// number, generation
    party: Vec<(u32, u32)>,
}

/// Whether the line from `a` to `b` comes within `range` of `p`.
fn passes(p: Pos, a: Pos, b: Pos, range: i64) -> bool {
    let (dx, dz) = (b.0 - a.0, b.1 - a.1);
    let len = (dx * dx + dz * dz).max(1);
    let t = ((p.0 - a.0) * dx + (p.1 - a.1) * dz).clamp(0, len);
    distance(p, (a.0 + dx * t / len, a.1 + dz * t / len)) <= range
}

impl World {
    pub fn view(&mut self, ask: &Ask) -> View<'_> {
        let news = self.news.replace(Vec::new()).unwrap_or_default();
        let mut near = Vec::new();
        for p in &ask.spots {
            self.map.deposits_near(*p, ask.range, |d| near.push(d));
        }
        near.sort_unstable();
        near.dedup();
        View {
            now: self.now,
            all: self.cities.iter().map(|c| (c.id, c.faction, c.pos.0, c.pos.1, c.stage, c.population(), c.collapsed_at.is_none(), c.liege())).collect(),
            cities: ask.cities.iter().filter_map(|&c| self.cities.get(c as usize)).map(|c| c.view(&self.map)).collect(),
            deposits: near.into_iter().map(|d| {
                let (p, (left, owner)) = (self.map.deposits[d as usize].pos, self.deposit_left(d));
                (d, p.0, p.1, left, owner.map_or(-1, i64::from))
            }).collect(),
            long_walls: self.cities.iter().flat_map(|c| c.wall().links.iter().map(move |l| (c, l)))
                .filter(|(c, l)| ask.spots.iter().any(|p| passes(*p, c.pos, l.end, ask.range)))
                .map(|(c, l)| (c.id, c.faction, l.to, c.pos.0, c.pos.1, l.end.0, l.end.1, l.pieces, l.total, l.broken)).collect(),
            borders: (0..self.cities.len() as u32).map(|c| (c, self.border_wall(c))).filter(|b| b.1.all > 0).collect(),
            truces: self.truces().into_iter().map(|(a, b, until)| (a, b, until, self.allied(a, b))).collect(),
            fires: self.cities.iter().filter(|c| c.collapsed_at.is_none() && self.now < c.watch().lit_until).map(|c| c.id).collect(),
            envoys: self.cities.iter().flat_map(|c| {
                let w = |w: &Walk, what, agreed| Trip {
                    city: c.id, faction: c.faction, to: w.to, from: c.pos, end: w.end, left: w.left, walk: w.walk, stay: w.stay,
                    what, agreed, load: w.load, letter: None, party: w.party.clone(),
                };
                let t = c.trade();
                let m = c.mission().map(|m| Trip {
                    city: c.id, faction: c.faction, to: m.to, from: c.pos, end: m.end, left: m.left, walk: m.walk, stay: m.stay,
                    what: "envoys", agreed: m.answer.map(|t| t > 0), load: Load { n: m.gift, ..Load::NONE }, letter: None, party: m.party.clone(),
                });
                let run = c.post().runner.as_ref().map(|r| Trip { letter: (!r.told).then_some(r.letter), ..w(&r.trip, "runner", r.told.then_some(true)) });
                let raid = c.posts().foray.as_ref().map(|x| w(&x.trip, "robbers", x.won));
                let crew = c.walkers(&self.map.cfg).into_iter().map(|x| Trip {
                    city: c.id, faction: c.faction, to: c.id, from: c.pos, end: x.post, left: x.left, walk: x.walk, stay: 0,
                    what: "crew", agreed: None, load: x.load, letter: None, party: x.party,
                });
                let aid = c.aid().sent.as_ref().map(|s| w(&s.trip, "aid", None));
                [m, run, raid, aid, t.caravan.as_ref().map(|x| w(&x.trip, "caravan", x.dealt)), t.ambush.as_ref().map(|x| w(&x.trip, "robbers", x.won))].into_iter().flatten().chain(crew)
                    .chain(c.supplies().trains.iter().map(move |t| w(&t.trip, "supply", t.done.then_some(true))))
            })
                .filter(|t| ask.spots.iter().any(|p| distance(*p, on_way(t.from, t.end, t.left, t.walk, t.stay, self.now)) <= ask.range))
                .map(|mut t| {
                    t.party.retain(|p| self.cities[t.city as usize].has(p.0, p.1));
                    t
                }).filter(|t| !t.party.is_empty()).collect(),
            outposts: self.cities.iter().flat_map(|c| c.posts().list.iter().map(move |p| (c, p)))
                .filter(|(c, p)| !p.closed && ask.spots.iter().any(|s| passes(*s, c.pos, p.pos, ask.range)))
                .map(|(c, p)| PostView {
                    city: c.id, faction: c.faction, id: p.id, ware: p.ware, deposit: p.dep.map_or(-1, i64::from), x: p.pos.0, z: p.pos.1, home: c.pos,
                    clay: p.clay, most: self.map.cfg.outposts.pieces, open: p.open(), waiting: c.waiting(p), crew: c.crew_there(p.id),
                }).collect(),
            seeps: self.map.open_seeps().map(|s| (s.0, s.1.0, s.1.1)).collect(),
            parties: self.strays.legion.parties.iter().filter(|p| ask.spots.iter().any(|s| distance(*s, p.pos) <= ask.range))
                .map(|p| (p.id, p.pos.0, p.pos.1, p.soldiers, p.to)).collect(),
            news,
        }
    }

    /// Pairs of living rivals with a truce, lowest number first. Both must have heard of it.
    pub fn truces(&self) -> Vec<(u32, u32, u64)> {
        let alive = |c: u32| self.cities[c as usize].collapsed_at.is_none();
        self.cities.iter().filter(|c| alive(c.id)).flat_map(|c| c.truces(self.now).map(move |t| (c.id, t.with, t.until)))
            .filter(|t| t.0 < t.1 && alive(t.1) && self.cities[t.1 as usize].truce_with(t.0, self.now)).collect()
    }

    /// Whether both of them know of an alliance.
    pub fn allied(&self, a: u32, b: u32) -> bool {
        self.cities[a as usize].allied_with(b, self.now) && self.cities[b as usize].allied_with(a, self.now)
    }

    /// Applies something that happened in the game. Unknown cities and
    /// soldiers are ignored, since the game may be a moment behind.
    pub fn act(&mut self, act: Act) {
        let body = self.map.cfg.clay.soldier_pieces;
        let cfg = &self.map.cfg;
        match act {
            Act::Settings(s) => self.set(s),
            Act::Deed { city, player, deed, weight } => {
                let Some(c) = self.living(city) else { return };
                let (faction, pos) = (self.cities[c].faction, self.cities[c].pos);
                self.cities[c].judge(&self.map.cfg, self.now, &player, deed, weight);
                // Word of the big things reaches the rest of the faction.
                if matches!(deed, Deed::Kill | Deed::Guard | Deed::Trade) {
                    let (now, map) = (self.now, &self.map);
                    for o in &mut self.cities {
                        let told = o.id != city && o.faction == faction && o.collapsed_at.is_none()
                            && distance(o.pos, pos) <= map.cfg.giants.news_range
                            && o.relations.iter().any(|r| r.player == player);
                        if told {
                            o.make_of(&map.cfg, now, &player, if deed == Deed::Kill { Deed::Punch } else { Deed::Gift }, 1);
                        }
                    }
                }
            }
            Act::Give { city, pieces } if pieces > 0 => {
                if let Some(c) = self.living(city) {
                    self.arrived += pieces;
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.cities[c].give(&self.map.cfg, pieces);
                }
            }
            Act::Slay { city, soldier, generation } => {
                let dropped = cfg.clay.fallen_pieces;
                if let Some(c) = self.living(city) {
                    self.cities[c].drop_letter(cfg, soldier, generation);
                    self.arrived -= self.cities[c].drop_share(soldier, generation) + self.cities[c].drop_tool(soldier, generation);
                }
                if let Some(c) = self.living(city) && self.cities[c].take(Some((soldier, generation))) {
                    self.cities[c].totals.fallen += body - dropped;
                    self.arrived -= dropped;
                }
                self.deliver(); // in case something big fell with them
            }
            Act::Grab { city, soldier, generation } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].drop_letter(cfg, soldier, generation);
                    self.arrived -= self.cities[c].drop_share(soldier, generation) + self.cities[c].drop_tool(soldier, generation);
                }
                if let Some(c) = self.living(city) && self.cities[c].take(Some((soldier, generation))) {
                    self.arrived -= body;
                }
                self.deliver();
            }
            Act::Borrow { city, count } => {
                let Some(c) = self.living(city) else { return };
                for _ in 0..count.clamp(0, 50) {
                    if self.cities[c].take(None) {
                        self.arrived -= body;
                    }
                }
            }
            Act::Join { city, count } => {
                let count = count.clamp(0, 50);
                if let Some(c) = self.living(city) {
                    self.arrived += count * body;
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.cities[c].welcome(&self.map.cfg, count);
                }
            }
            Act::Heard { city, player, trust } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].take_word(&self.map.cfg, self.now, &player, trust);
                }
            }
            Act::Found { x, z, count, made, faction } => {
                let size = cfg.world.size;
                if (0..size).contains(&x) && (0..size).contains(&z) && (1..=50).contains(&count) {
                    let stock = cfg.strays.carry_pieces * count;
                    self.arrived += count * body + stock;
                    let camp = self.found_camp((x, z), count, stock, faction);
                    if made {
                        self.show_clay(camp);
                    }
                }
            }
            Act::Mine { deposit, pieces, player } => {
                if deposit as usize >= self.map.deposits.len() || pieces <= 0 {
                    return;
                }
                let owner = self.deposit_left(deposit).1;
                self.take_ground(deposit, pieces);
                if let (Some(o), Some(p)) = (owner, player) {
                    self.cities[o as usize].judge(&self.map.cfg, self.now, &p, Deed::Steal, pieces / 64);
                }
            }
            Act::Rain { cities, raining } => {
                for c in cities {
                    if let Some(c) = self.living(c) {
                        self.cities[c].raining = raining;
                    }
                }
            }
            Act::Quiet { city, day } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].quiet_day = day;
                }
            }
            Act::Lone { from, to } => {
                let (Some(a), Some(b)) = (self.living(from), self.living(to)) else { return };
                if a != b && let Some(dep) = self.cities[b].any_deposit() {
                    let now = self.now;
                    self.cities[a].wind(now);
                    self.arrived += self.cities[a].make_ready_alone(&self.map.cfg);
                    self.cities[a].go_alone(&self.map, Mark { to, dep });
                    self.deliver();
                }
            }
            Act::Raid { from, to, way, goal } => {
                let (Some(a), Some(b)) = (self.living(from), self.living(to)) else { return };
                let now = self.now;
                if a != b && let Some(dep) = self.cities[b].any_deposit() {
                    self.cities[a].wind(now);
                    let way = way.unwrap_or_else(|| if goal.is_some() { Way::Gate } else { self.cities[a].choose_way(&self.map.cfg, to) });
                    let war = Campaign { target: to, dep, reason: Reason::Riches, goal: goal.unwrap_or_default(), since: now, leaves: now, kit: Kit::for_show(way), seen: 0, foe: Some(self.cities[b].looks(&self.map.cfg)) };
                    if self.cities[a].at_home() {
                        self.arrived += war.kit.clay();
                    }
                    self.cities[a].march_on(&self.map, war, way, goal.is_some());
                    self.deliver();
                }
            }
            Act::War { from, to, goal, days } => {
                let (Some(a), Some(b)) = (self.living(from), self.living(to)) else { return };
                let now = self.now;
                if a != b && !self.cities[a].friends_with(&self.cities[b]) && let Some(dep) = self.cities[b].any_deposit() {
                    self.cities[a].wind(now);
                    self.cities[a].prepare(&self.map.cfg, to, dep, Reason::Riches, goal, days.min(30));
                    self.deliver();
                }
            }
            Act::Call { city, count, ticks } => {
                let until = self.now + ticks;
                if let Some(c) = self.living(city) {
                    self.cities[c].wind(until - ticks);
                    self.cities[c].call_up(count, until);
                }
            }
            Act::Stand { city } => {
                let until = self.now + cfg.campaigns.demand_ticks / 4;
                if let Some(c) = self.living(city) {
                    self.cities[c].back(cfg.campaigns.giant_units, until);
                }
            }
            Act::March { city, player } => {
                if self.living(city).is_some() {
                    self.join_ranks(city, &player);
                }
            }
            Act::Swear { city, to, unrest } => {
                if self.living(city).is_some() && self.living(to).is_some() {
                    self.swear(city, to, unrest);
                }
            }
            Act::Rebel { city } => {
                if self.living(city).is_some() {
                    self.rebel(city);
                    self.deliver();
                }
            }
            Act::Side { city, player, free } => {
                if self.living(city).is_some() {
                    self.take_side(city, &player, free);
                }
            }
            Act::Truce { a, b } | Act::Ally { a, b } => {
                let (Some(x), Some(y)) = (self.living(a), self.living(b)) else { return };
                if !self.cities[x].friends_with(&self.cities[y]) {
                    let ally = matches!(act, Act::Ally { .. });
                    let until = self.now + if ally { cfg.alliances.days } else { cfg.diplomacy.truce_days } * cfg.world.day_ticks;
                    for (c, with) in [(x, b), (y, a)] {
                        self.cities[c].wind(self.now);
                        self.cities[c].settle(with, until, ally);
                    }
                    self.deliver();
                }
            }
            Act::Rescue { from, to } => {
                let (Some(a), Some(b)) = (self.living(from), self.living(to)) else { return };
                if a != b {
                    let few = (self.map.cfg.alliances.min_people - self.cities[a].at_hand()).clamp(0, 50);
                    self.act(Act::Ally { a: from, b: to });
                    self.act(Act::Join { city: from, count: few });
                    let (pos, cfg) = (self.cities[b].pos, &self.map.cfg);
                    let walk = (distance(self.cities[a].pos, pos) * cfg.work.ticks_per_block) as u64;
                    let until = self.now + walk + 3 * cfg.campaigns.demand_ticks;
                    self.post(from, self.now, Kind::Rally { to, by: to, pos, until });
                }
            }
            Act::Envoys { from, to } => {
                let (Some(a), Some(b)) = (self.living(from), self.living(to)) else { return };
                if !self.cities[a].friends_with(&self.cities[b]) {
                    let pos = self.cities[b].pos;
                    self.post(from, self.now, Kind::Talk { to, pos, gift: 0 });
                }
            }
            Act::Offer { from, to } => {
                let (Some(a), Some(b)) = (self.living(from), self.living(to)) else { return };
                if !self.cities[a].friends_with(&self.cities[b]) {
                    let (pos, gift) = (self.cities[b].pos, self.cities[b].fee(cfg));
                    self.arrived += gift;
                    self.cities[a].fund(gift);
                    self.post(from, self.now, Kind::Talk { to, pos, gift });
                }
            }
            Act::Trade { from, to } => {
                let (Some(a), Some(b)) = (self.living(from), self.living(to)) else { return };
                if a != b {
                    let (pos, offer) = (self.cities[b].pos, self.cities[b].sample(cfg));
                    self.arrived += offer.give.n;
                    self.cities[a].fund(offer.give.n);
                    let tolls = self.tolls(from, to);
                    self.post(from, self.now, Kind::Deal { to, pos, offer, tolls });
                }
            }
            Act::KilnParty { to } => _ = self.kiln_party(Some(to)),
            Act::Strike { party, n } => _ = self.strike_party(party, n),
            Act::Kiln { city } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].grant_kiln(&self.map.cfg);
                    self.deliver();
                }
            }
            Act::Rob { from, to } => {
                if self.living(from).is_some() && self.living(to).is_some()
                    && let Some((whose, prey, spot, at)) = trade::best_ambush(&self.cities, cfg, from, Some(to), self.now)
                {
                    self.post(from, self.now, Kind::Prey { whose, prey, spot, at });
                }
            }
            Act::Entrust { city, player, force } => {
                let Some(c) = self.living(city) else { return };
                self.cities[c].wind(self.now);
                if !force && !self.cities[c].entrusts(&self.map.cfg.letters, &player) {
                    return;
                }
                let any = || {
                    let a = &self.cities[c];
                    let b = self.cities.iter().filter(|b| b.collapsed_at.is_none() && b.id != city).min_by_key(|b| (b.friends_with(a), distance(a.pos, b.pos)))?;
                    Some((b.id, letters::anything(self, city, b.id)))
                };
                if let Some((to, topic)) = letters::subject(self, city, true).or_else(|| if force { any() } else { None }) {
                    self.cities[c].entrust(&self.map.cfg, &player, to, topic);
                    self.deliver(); // they are standing there waiting
                }
            }
            Act::Deliver { city, from, id, player, opened } => {
                let (Some(c), Some(a), now) = (self.living(city), self.living(from), self.now) else { return };
                self.cities[c].wind(now);
                let Some(letter) = self.cities[a].awaits(id, city).then(|| self.cities[a].collect(id)).flatten() else {
                    self.cities[c].news.push(News::OldLetter { city, player });
                    return self.deliver();
                };
                if a == c {
                    self.cities[a].take_back(letter);
                    return;
                }
                self.cities[c].read(&self.map.cfg, letter, Some(&player), opened);
                // Both are glad of it, unless someone was nosy.
                let (here, there) = if opened { (Deed::Break, None) } else { (Deed::Return, Some(Deed::Trade)) };
                self.cities[c].judge(&self.map.cfg, now, &player, here, 1);
                if let Some(d) = there {
                    self.cities[a].judge(&self.map.cfg, now, &player, d, 1);
                }
                self.deliver();
            }
            Act::Write { from, to } => {
                if let (Some(a), Some(b)) = (self.living(from), self.living(to)) && a != b {
                    let (pos, topic) = (self.cities[b].pos, letters::anything(self, from, to));
                    self.post(from, self.now, Kind::Write { to, pos, topic });
                }
            }
            Act::Supply { city } => {
                let Some(c) = self.living(city) else { return };
                self.cities[c].wind(self.now);
                self.cities[c].send_train(&self.map.cfg, true);
            }
            Act::Aid { from, to, need } => {
                if let (Some(a), Some(b)) = (self.living(from), self.living(to)) && a != b {
                    let pos = self.cities[b].pos;
                    self.post(from, self.now, Kind::Help { to, pos, need });
                }
            }
            Act::Outpost { city, ware } => {
                let Some(c) = self.living(city) else { return };
                let now = self.now;
                self.cities[c].wind(now);
                let reach = self.map.cfg.moving.max_distance;
                if ware == Ware::Clay && !self.cities[c].wants_post() && !self.hand_over(c, reach) {
                    return;
                }
                self.arrived += self.cities[c].grant_post(&self.map, ware);
            }
            Act::Foray { from, to } => {
                if self.living(from).is_some() && self.living(to).is_some()
                    && let Some((whose, post, pos)) = outpost::best_prey(&self.cities, cfg, from, Some(to), self.now)
                {
                    self.post(from, self.now, Kind::Prowl { whose, post, pos });
                }
            }
            Act::Engage { city, golem, ticks } => {
                let until = self.now + ticks.min(cfg.world.day_ticks);
                if let Some(c) = self.living(city) {
                    self.cities[c].engage(golem, until);
                }
            }
            Act::Wound { city, golem, health } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].wound(golem, health);
                }
            }
            Act::Fell { city, golem } => {
                if let Some(c) = self.living(city) {
                    self.arrived -= self.cities[c].fell(&self.map.cfg, golem);
                }
            }
            Act::Mould { city, kind } if kind <= COLOSSUS => {
                if let Some(c) = self.living(city) {
                    self.arrived += self.cities[c].grant(&self.map.cfg, kind);
                }
            }
            Act::Toil { city, ticks } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].toil(ticks);
                }
            }
            Act::Haul { city, want, count } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].hauled(&self.map.cfg, want, count);
                }
            }
            Act::Dug { city, dig, blocks } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].made_good(dig, blocks);
                }
            }
            Act::Nowhere { city, want } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].none_here(&self.map.cfg, want);
                }
            }
            Act::Fauna { city, kinds } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].fauna(kinds);
                }
            }
            Act::Beast { city, kind } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].stall(&self.map.cfg, kind);
                }
            }
            Act::Tame { city, kind } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].wind(self.now);
                    self.cities[c].try_taming(&self.map.cfg, kind);
                }
            }
            Act::Unleash { city, beast } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].unleash(beast);
                }
            }
            Act::Shoo { city } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].wind(self.now);
                    self.cities[c].scare_off(&self.map.cfg);
                }
            }
            Act::Gems { city, count } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].hoard(count.max(0));
                }
            }
            Act::Heart { city, heart } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].treasure_hearts(&self.map.cfg, [heart]);
                }
            }
            Act::Goods { city, good, count } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].goods.add(good, count);
                }
            }
            Act::Lend { city, gear, left } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].lend(gear, left);
                }
            }
            Act::TakeBack { city, gear, player } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].hand_back(gear, player);
                    self.deliver(); // they are standing there waiting
                }
            }
            Act::Wake { city } => {
                if let Some(c) = self.living(city) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.arrived += self.cities[c].grant_lump(&self.map.cfg);
                }
            }
            Act::Craft { city, kind } => {
                if let Some(c) = self.living(city) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.arrived += self.cities[c].grant_thing(&self.map.cfg, kind);
                }
            }
            Act::Sink { city, depth } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].grant_mine(&self.map.cfg, depth);
                }
            }
            Act::Breach { city } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].grant_breach(&self.map.cfg);
                    self.deliver();
                }
            }
            Act::Tools { city, tool, count, grade } => {
                if let Some(c) = self.living(city) {
                    let count = count.clamp(0, 64);
                    if (1..=mine::ORES).contains(&grade) {
                        self.cities[c].add_fine(tool, grade, count);
                    } else {
                        self.arrived += count * tools::COST;
                        self.cities[c].add_tools(tool, count);
                    }
                }
            }
            Act::Wonder { city, whole, kind } => {
                if let Some(c) = self.living(city) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.arrived += self.cities[c].grant_wonder(&self.map.cfg, kind, whole);
                }
            }
            Act::Chip { city, pieces, kind } => {
                if let Some(c) = self.living(city) {
                    self.arrived -= self.cities[c].chip_wonder(kind, pieces);
                }
            }
            Act::Spoil { city, pieces } => {
                if let Some(c) = self.living(city) {
                    self.arrived -= self.cities[c].chip_pit(&self.map.cfg, pieces);
                }
            }
            Act::Pit { city, percent } => {
                if let Some(c) = self.living(city) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.arrived += self.cities[c].grant_pit(&self.map.cfg, percent);
                }
            }
            Act::Shape { city } => {
                if let Some(c) = self.living(city) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.arrived += self.cities[c].begin_avatar(&self.map.cfg);
                }
            }
            Act::Damage { city, pieces } => {
                if let Some(c) = self.living(city) {
                    self.arrived -= self.cities[c].wreck(pieces);
                }
            }
            Act::Hole { city, pieces } => {
                if let Some(c) = self.living(city) {
                    self.arrived -= self.cities[c].hole(pieces);
                }
            }
            Act::LongHole { city, to, pieces } => {
                if let Some(c) = self.living(city) {
                    self.arrived -= self.cities[c].long_hole(to, pieces);
                }
            }
            Act::Donate { city, stone, wood } => {
                if let Some(c) = self.living(city) {
                    self.cities[c].donate(stone.clamp(0, 1 << 20), wood.clamp(0, 1 << 20));
                }
            }
            Act::Expand { city, districts } => {
                if let Some(c) = self.living(city) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.arrived += self.cities[c].expand(&self.map.cfg, districts.min(12));
                }
            }
            Act::Wall { city, tier, to } if (1..STAGES.len()).contains(&tier) => {
                let Some(c) = self.living(city) else { return };
                let cfg = &self.map.cfg;
                if let Some(o) = to.and_then(|o| self.living(o)).filter(|o| *o != c) {
                    let end = self.cities[o].pos;
                    if !self.cities[c].wall().links.iter().any(|l| l.to == o as u32) {
                        self.cities[c].link(&cfg.walls, o as u32, end);
                    }
                }
                self.arrived += self.cities[c].grant_wall(cfg, tier);
            }
            Act::CutOff { city, by, deposit, home, caught } => {
                if let (Some(c), Some(b)) = (self.living(city), self.living(by)) && !self.cities[c].friends_with(&self.cities[b]) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.cities[c].cut_off(&self.map.cfg, deposit, by, home, &caught);
                    self.deliver();
                }
            }
            Act::Blocked { city, by, stop } => {
                let size = self.map.cfg.world.size;
                let fine = stop.is_none_or(|p| (0..size).contains(&p.0) && (0..size).contains(&p.1));
                if let (Some(c), Some(b)) = (self.living(city), self.living(by)) && fine && !self.cities[c].friends_with(&self.cities[b]) {
                    self.cities[c].blocked(by, stop);
                }
            }
            Act::LetOut { city, deposit, away } => {
                if let Some(c) = self.living(city) {
                    let now = self.now;
                    self.cities[c].wind(now);
                    self.cities[c].let_out(&self.map.cfg, deposit, away);
                }
            }
            Act::Give { .. } | Act::Mould { .. } | Act::Wall { .. } => {}
        }
    }

    fn living(&self, city: u32) -> Option<usize> {
        self.cities.get(city as usize).filter(|c| c.collapsed_at.is_none()).map(|c| c.id as usize)
    }
}
