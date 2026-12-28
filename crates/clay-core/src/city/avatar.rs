//! What an avatar does on a day without war: it digs, fells and carries home
//! whatever its city is short of. It works as fast as a player with the same
//! tools would, and carries as much as one.
//!
//! While a player is near, the game really does this and says what came of it.
//! Otherwise it is worked out here, once a day, and the game makes the holes
//! later, when someone is there to see them.
use super::*;
use super::goods::Good;
use super::mine::Ore;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Want {
    Stone,
    Wood,
    Clay,
    Iron,
    Gold,
    Gems,
}
pub const WANTS: usize = 6;

/// Where it digs. A mine goes down for ore.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Dig {
    Quarry,
    Trees,
    Mine,
}
pub const DIGS: usize = 3;

/// Stone or wood in one block, as the walls count it.
const PIECES: i64 = 64;
/// No more holes than this are still to be made, of each sort.
const MOST_OWED: i64 = 2304;

#[derive(Clone, Copy, Default, Debug, Serialize, Deserialize)]
pub struct Labour {
    /// Ticks it worked where someone could see it, since it was last worked out here.
    seen: i64,
    /// Loads for the wall so far. Every third one is wood.
    loads: i64,
    /// Blocks dug to get down to the ore, and from there on.
    pub stairs: i64,
    /// Thousandths of an ore found, by kind: iron, gold and diamonds.
    luck: [i64; 3],
    /// Blocks it has dug that are still there in the world.
    pub owed: [i64; DIGS],
    /// There is none of it to be had near here before this.
    nowhere: [u64; WANTS],
}

impl Want {
    fn dig(self) -> Option<Dig> {
        match self {
            Want::Stone => Some(Dig::Quarry),
            Want::Wood => Some(Dig::Trees),
            Want::Clay => None, // the pits are kept in step anyway
            Want::Iron | Want::Gold | Want::Gems => Some(Dig::Mine),
        }
    }
    fn ore(self) -> Option<usize> {
        (self as usize).checked_sub(Want::Iron as usize)
    }
}

/// Ticks a player takes for one block that is this hard, in hundredths, with a tool that is
/// this fast. After each there are 6 more before the next.
pub fn block_ticks(hardness: i64, speed: i64) -> i64 {
    (hardness * 30 + speed * 100 - 1) / (speed * 100) + 6
}

impl City {
    pub fn labour(&self) -> &Labour {
        &self.labour
    }

    /// How fast its tools are. They are of stone until the city's own smith has something better.
    fn tool_speed(&self) -> i64 {
        [4, 4, 5, 6][self.mine.pick.min(mine::ORES)]
    }

    /// What the city lacks most of all that an avatar can bring, and how many of it.
    pub(super) fn avatar_wants(&self, cfg: &Config) -> Option<(Want, i64)> {
        let l = &self.labour;
        let wall = (self.wall.wants(&cfg.walls) + PIECES - 1) / PIECES;
        let wood = l.loads % 3 == 2;
        let room = (self.storage(cfg) - self.stock) / crate::BLOCK;
        // Gold and diamonds take a pick of iron, and iron one of stone.
        let deep = self.mine.pick >= mine::ORES;
        [
            (Want::Clay, if self.stock * 2 < self.storage(cfg) { room } else { 0 }),
            (if wood { Want::Wood } else { Want::Stone }, wall),
            (if wood { Want::Stone } else { Want::Wood }, wall),
            (Want::Iron, cfg.mines.keep - self.mine.ore[Ore::Iron as usize]),
            (Want::Gems, if deep { cfg.golems.gems - self.gems } else { 0 }),
            (Want::Gold, if deep { cfg.wonders.rare - self.goods.count(Good::Gold) } else { 0 }),
            (Want::Clay, room),
        ].into_iter().find(|(w, n)| *n > 0 && self.now >= l.nowhere[*w as usize])
    }

    /// Once a day: what it did while nobody was looking.
    pub(super) fn labour_day(&mut self, map: &Map) {
        let c = &map.cfg.avatar;
        let mut left = c.work_ticks - std::mem::take(&mut self.labour.seen);
        let idle = self.avatar().is_some_and(|a| a.engaged <= self.now && a.health * 2 >= map.cfg.golems.health[golems::AVATAR]);
        if !idle || self.marching {
            return;
        }
        while left > c.trip_ticks {
            let Some((want, n)) = self.avatar_wants(&map.cfg) else { return };
            left -= c.trip_ticks;
            left -= match want {
                Want::Clay => {
                    if self.far_clay(map, n, left) {
                        return; // it is a long way off, so that is it for today
                    }
                    self.none_here(&map.cfg, want);
                    0
                }
                Want::Stone | Want::Wood => {
                    let per = block_ticks(if want == Want::Stone { 150 } else { 200 }, self.tool_speed());
                    let blocks = n.min(c.load_blocks).min(left / per);
                    self.dug(want, blocks);
                    self.lay_down(&map.cfg, want, blocks);
                    blocks * per
                }
                _ => self.delve(&map.cfg, want, n, left),
            };
        }
    }

    fn dug(&mut self, want: Want, blocks: i64) {
        if let Some(d) = want.dig() {
            let owed = &mut self.labour.owed[d as usize];
            *owed = (*owed + blocks).min(MOST_OWED);
        }
    }

    /// Down the stairs, or making them, and along until it has enough. Returns how long that took.
    fn delve(&mut self, cfg: &Config, want: Want, n: i64, left: i64) -> i64 {
        let (c, k) = (&cfg.avatar, want.ore().expect("ore"));
        // Below the middle of the world everything is deepslate.
        let (soft, hard) = (block_ticks(150, self.tool_speed()), block_ticks(300, self.tool_speed()));
        let per = if k == 0 { soft } else { hard };
        let can = left / per;
        let stairs = (c.stairs_blocks[k] - self.labour.stairs).clamp(0, can);
        self.labour.stairs += stairs;
        let rate = c.ore_per_1000[k];
        let blocks = (((n * 1000 - self.labour.luck[k]).max(0) + rate - 1) / rate).min(can - stairs).min(c.load_blocks);
        self.dug(want, stairs + blocks);
        self.labour.luck[k] += blocks * rate;
        let found = self.labour.luck[k] / 1000;
        self.labour.luck[k] %= 1000;
        self.lay_down(cfg, want, found);
        (stairs + blocks).max(1) * per
    }

    /// From the best place that is too far for the others, or else from their own furthest one.
    fn far_clay(&mut self, map: &Map, blocks: i64, left: i64) -> bool {
        let c = &map.cfg.avatar;
        let blocks = blocks.min(c.load_blocks).min(left / block_ticks(60, self.tool_speed()));
        if let Some(dep) = self.best_known(map, self.reach(&map.cfg) + 1, c.clay_reach) {
            self.send(Msg::Scoop { dep, pieces: blocks * crate::BLOCK });
            return true;
        }
        let far = self.holdings.iter_mut().filter(|h| h.active).max_by_key(|h| h.ground - h.dig_reserved);
        far.is_some_and(|h| {
            // The diggers close the pit, so the last of it is theirs.
            let most = blocks.min(map.cfg.golems.avatar_haul_blocks) * crate::BLOCK;
            let load = (h.ground - h.dig_reserved - crate::BLOCK).min(most).max(0);
            h.ground -= load;
            self.stock += load;
            load > 0
        })
    }

    /// Home with clay from a place that is nobody's. There may have been none.
    pub(super) fn scooped(&mut self, dep: u32, pieces: i64) {
        self.stock += pieces;
        if pieces == 0 {
            self.known.retain(|k| k.dep != dep);
        }
    }

    fn lay_down(&mut self, cfg: &Config, want: Want, n: i64) {
        self.labour.loads += matches!(want, Want::Stone | Want::Wood) as i64;
        match want {
            Want::Stone => self.donate(n * PIECES, 0),
            Want::Wood => self.donate(0, n * PIECES),
            Want::Clay => {}
            Want::Iron => {
                let o = &mut self.mine.ore[Ore::Iron as usize];
                *o = (*o).max((*o + n).min(2 * cfg.mines.keep));
            }
            Want::Gold => _ = self.goods.add(Good::Gold, n),
            Want::Gems => self.hoard(n),
        }
    }

    // ---- What the game says ----

    /// It is at work where a player could see it.
    pub(crate) fn toil(&mut self, ticks: i64) {
        self.labour.seen += ticks.max(0);
    }

    /// It came home with this many blocks or items.
    pub(crate) fn hauled(&mut self, cfg: &Config, want: Want, n: i64) {
        if n > 0 {
            self.lay_down(cfg, want, n.min(MOST_OWED));
        }
    }

    /// So many of the blocks that were owed are gone now.
    pub(crate) fn made_good(&mut self, dig: Dig, blocks: i64) {
        let owed = &mut self.labour.owed[dig as usize];
        *owed = (*owed - blocks.max(0)).max(0);
    }

    /// The game has looked, and there is none it may take. Nor is there anywhere for what was owed.
    pub(crate) fn none_here(&mut self, cfg: &Config, want: Want) {
        self.labour.nowhere[want as usize] = self.now + cfg.avatar.look_again_days * cfg.world.day_ticks;
        if let Some(d) = want.dig() {
            self.labour.owed[d as usize] = 0;
        }
    }

    pub(super) fn feed_labour(&self, add: &mut impl FnMut(i64)) {
        let l = &self.labour;
        [l.seen, l.loads, l.stairs].into_iter().chain(l.luck).chain(l.owed).chain(l.nowhere.map(|t| t as i64)).for_each(add);
    }
}
