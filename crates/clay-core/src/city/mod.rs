//! One city: its soldiers, clay and plans. Runs on one thread at a time and
//! affects others only through messages.
pub mod alliance;
pub mod altar;
pub mod animals;
pub mod arms;
pub mod avatar;
pub mod beacon;
pub mod boxed;
mod callup;
pub mod campaign;
pub mod empire;
mod giants;
mod gather;
pub mod gear;
pub mod goods;
pub mod colossus;
pub mod golems;
mod growth;
pub mod hearts;
mod kiln;
mod jobs;
pub mod letters;
pub mod lone;
pub mod mine;
pub mod outpost;
pub mod rumors;
pub mod siege;
pub mod status;
pub mod supply;
pub mod tools;
pub mod trade;
pub mod truce;
pub mod border;
mod ranks;
mod sides;
pub mod waking;
pub mod walls;
pub mod tribute;
mod war;
pub mod wonder;

use alliance::Aid;
use animals::Stable;
use arms::{Foe, Kit, Opening, edge, reach};
use campaign::{Campaign, Demand, Goal, Reason, Report};
pub use giants::CityView;
use letters::{Letter, Post, Topic};
use goods::Goods;
use lone::{Lone, Mark};
use golems::{Force, Golem, Moulding};
use hearts::Heart;
use outpost::{Plunder, Posts, Raiders};
use siege::Way;
use status::{Plan, Refugees};
use beacon::{Paid, Toll, Watch};
use supply::{Need, Supplies};
use tools::Tools;
use trade::{Load, Market, Offer, Robbed, Robbers, Traded, Trading, Walk, Ware};
use truce::{Dealing, Mission};
use walls::Wall;
use wonder::Wonder;

use crate::world::{Map, Pos, distance};
use crate::{BALL, Config, Ledger, rng::Rng};
use std::cmp::{Ordering, Reverse};
use crate::news::News;
use crate::opinion::Relation;
use serde::{Deserialize, Serialize};
use std::collections::BinaryHeap;

pub const STAGES: [&str; 5] = ["camp", "settlement", "village", "town", "city"];
pub(crate) const VILLAGE: usize = 2;
const TOWN: usize = 3;
const CITY: usize = 4;

/// Something that happens to a city at a set time.
#[derive(Serialize, Deserialize)]
pub enum Kind {
    Soldier { i: u32, generation: u32 },
    Daily,
    Born,
    Arrive,
    Claimed { dep: u32, pieces: i64 },
    Contested { dep: u32, owner: u32, faction: usize, #[serde(default)] friend: bool },
    Empty { dep: u32 },
    /// Clay an avatar took from a place that is nobody's.
    Scooped { dep: u32, pieces: i64 },
    ShareAsk { from: u32, dep: u32 },
    ShareGive { dep: u32, pieces: i64 },
    // Boxed because they are big and rare, and every event is as big as the
    // biggest kind.
    Raid(Box<Raid>),
    RaidBack(Box<RaidBack>),
    Moulded,
    /// A city worth a war, and clay of theirs to take.
    Rival { owner: u32, dep: u32, #[serde(default)] reason: Reason, #[serde(default)] room: bool },
    Scouted(Report),
    /// From a city that answers to this one.
    Tribute { from: u32, pieces: i64 },
    /// Clay from a member of the empire, for the colossus.
    Levy { from: u32, pieces: i64 },
    /// Time is up for whoever faces an army.
    Answer(Box<Raid>),
    Join { members: i64, stock: i64 },
    Ambush { members: i64, stock: i64 },
    /// A kiln party of the Legion is here, to bake whoever it can take.
    Kiln { soldiers: i64 },
    /// A friend who will take them in.
    Refuge { to: u32, pos: Pos },
    Refugees(Box<Refugees>),
    /// A rival wants to talk peace.
    /// `gift` is clay they brought, which is taken only if there is to be peace.
    Envoy { from: u32, walk: u64, #[serde(default)] gift: i64 },
    /// A rival's answer to our envoys. `until` is 0 for no, and `back` is clay they did not take.
    Truce { with: u32, until: u64, #[serde(default)] ally: bool, #[serde(default)] back: i64 },
    /// A rival is still there to talk to, at this place.
    Talk { to: u32, pos: Pos, #[serde(default)] gift: i64 },
    /// The envoys who left then have arrived, there or back.
    Mission { left: u64 },
    Betrayed { by: u32 },
    /// Their envoys never brought the news home, so only what was agreed before still holds.
    Lapsed { with: u32, until: u64, #[serde(default)] ally: bool },
    /// Those shut in at this holding have waited long enough.
    Fate { holding: u32 },
    /// Someone the avatar can go for alone.
    Lone(Mark),
    /// Someone to trade with, and what for.
    Deal { to: u32, pos: Pos, offer: Offer, #[serde(default)] tolls: Vec<Toll> },
    /// The caravan that left then has arrived, there or back.
    Caravan { left: u64 },
    /// The caravan that left then is at a gate of this city's long wall.
    Gate { left: u64, to: u32 },
    Paid(Paid),
    /// An army of `foe` gets to `of` at `lands`, as the fires along the wall tell.
    Beacon { of: u32, foe: u32, lands: u64 },
    Market(Box<Market>),
    Traded(Box<Traded>),
    /// A rival's caravan will pass there at that time. It left home at `prey`.
    Prey { whose: u32, prey: u64, spot: Pos, at: u64 },
    /// The robbers who left then attack, or are home again.
    Ambushers { left: u64 },
    Robbers(Box<Robbers>),
    Robbed(Box<Robbed>),
    /// Someone to write to, where they live, and what to say.
    Write { to: u32, pos: Pos, topic: Topic },
    /// The runner who left then has arrived, there or back.
    Runner { left: u64 },
    /// Brought by a runner.
    Letter(Letter),
    /// They have had long enough to break in an animal.
    Broken,
    /// A rival's outpost to go for.
    Prowl { whose: u32, post: u32, pos: Pos },
    /// The raiders who left then are at the outpost, or home again.
    Foray { left: u64 },
    Raiders(Box<Raiders>),
    Plunder(Box<Plunder>),
    /// A friend who needs something.
    Help { to: u32, pos: Pos, need: Need },
    /// The supply caravan that left then has arrived, there or back.
    Train { left: u64 },
    /// Brought by friends.
    Aided { from: u32, load: Load },
    /// An army of `by` is on its way to an ally, who lives there and needs help until then.
    Rally { to: u32, by: u32, pos: Pos, until: u64 },
    /// Those who left then to help have arrived, there or back.
    Aid { left: u64 },
    /// Allies are here to help, or have left if there are no `people`.
    Helpers { from: u32, people: i64, until: u64 },
    /// How it went for those who helped.
    Fought { beside: u32, by: Option<u32>, fallen: i64 },
    /// Scouts of a stronger city have been seen.
    Threat(tribute::Threat),
    /// That city answered to this one and broke away.
    Rebels { who: u32, dep: u32 },
    /// Someone from that city tells them what they have heard.
    Rumor { by: u32, rumor: Box<rumors::Rumor> },
}

#[derive(Serialize, Deserialize)]
pub struct Raid {
    from: u32,
    party: i64,
    dep: u32,
    attack: i64,
    #[serde(default)]
    golems: Vec<Golem>,
    #[serde(default)]
    way: Way,
    /// They set out while there was still a truce.
    #[serde(default)]
    friends: bool,
    /// When they set out.
    #[serde(default)]
    sent: u64,
    #[serde(default)]
    goal: Goal,
    /// They stop outside and make their demand first.
    #[serde(default)]
    demand: bool,
    #[serde(default)]
    kit: Kit,
    /// An avatar on its own.
    #[serde(default)]
    lone: bool,
}

#[derive(Default, Serialize, Deserialize)]
pub struct RaidBack {
    survivors: i64,
    loot: i64,
    dep: u32,
    pieces: i64,
    won: bool,
    #[serde(default)]
    golems: Vec<Golem>,
    #[serde(default)]
    gems: i64,
    #[serde(default)]
    hearts: Vec<Heart>,
    /// They won something else than the deposit.
    #[serde(default)]
    kept: bool,
    /// Every other deposit of a city torn down.
    #[serde(default)]
    more: Vec<(u32, i64)>,
    #[serde(default)]
    kit: Kit,
    #[serde(default)]
    lone: bool,
    /// Off the altars there.
    #[serde(default)]
    things: [i64; 4],
}

#[derive(Serialize, Deserialize)]
pub struct Event {
    pub at: u64,
    pub src: u32,
    pub seq: u64,
    pub kind: Kind,
}
impl Event {
    fn key(&self) -> (u64, u32, u64) {
        (self.at, self.src, self.seq)
    }
}
impl PartialEq for Event {
    fn eq(&self, o: &Self) -> bool {
        self.key() == o.key()
    }
}
impl Eq for Event {}
impl PartialOrd for Event {
    fn partial_cmp(&self, o: &Self) -> Option<Ordering> {
        Some(self.cmp(o))
    }
}
impl Ord for Event {
    fn cmp(&self, o: &Self) -> Ordering {
        self.key().cmp(&o.key())
    }
}

pub enum Msg {
    Claim(u32),
    /// An avatar takes this much from a place, if it is still nobody's.
    Scoop { dep: u32, pieces: i64 },
    Release { dep: u32, pieces: i64 },
    Transfer { dep: u32, to: u32 },
    Stray { members: i64, stock: i64 },
    /// How it went with a kiln party: how many of them fell, and how many of this city's people they took.
    Legion { fell: i64, baked: i64 },
    /// Looking for a reason to go to war within this distance.
    Rival { reach: i64 },
    /// How strong is that city now?
    Scout { to: u32 },
    /// Answers to that city from now on, or to whoever it answers to.
    Bow { to: u32 },
    /// Gone. Whoever answered to it is free, or has a new ruler.
    Free,
    /// A new day for a city that answers to another.
    Homage,
    /// A capital is at its colossus, or would like to start on one.
    Pit,
    /// Looking for a friend within this distance to build a long wall to.
    Ally { reach: i64 },
    /// Looking for a friend within this distance to move in with.
    Refuge { reach: i64 },
    /// Looking for a bigger town of friends to move into, though nothing is wrong at home.
    Gather,
    /// Arrived at that friend's city, all of them.
    Merge { to: u32 },
    /// Someone to talk peace with that rival.
    Envoy { to: u32 },
    /// Boxed in by that city: whether they join its people or die. `roll` is from 0 to 99.
    Yield { by: u32, who: boxed::Caught, roll: i64 },
    /// Looking for someone to send the avatar against.
    Lone,
    /// Sent an army to that city, which gets there then.
    March { to: u32, lands: u64 },
    /// Looking for someone to trade with.
    Trade,
    /// Looking for a caravan to rob.
    Rob,
    /// Looking for someone to write to.
    Write,
    /// Looking for an outpost to plunder.
    Foray,
    /// Looking for a friend in need.
    Aid,
    /// An army marches openly on that city and will be there then.
    Rally { to: u32, at: u64 },
    Send { to: u32, kind: Kind },
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
pub enum Job {
    Dead,
    Rest,
    March,
    Scout,
    Dig,
    Haul,
    Build,
    Renew,
    Envoy,
    /// Behind a rival's wall, with no way home.
    Shut,
    Trade,
    Rob,
    Run,
    /// Lives and works at an outpost, or walks there or back.
    Post,
    /// Off to plunder one.
    Foray,
    /// With supplies for an outpost or a friend.
    Supply,
    /// Helping an ally.
    Aid,
}
/// Those far from home, whom nobody there can count on.
const AWAY: [Job; 9] = [Job::Envoy, Job::Shut, Job::Trade, Job::Rob, Job::Run, Job::Post, Job::Foray, Job::Supply, Job::Aid];
/// How many jobs there are.
const JOBS: usize = Job::Aid as usize + 1;

/// Soldiers in packed arrays. `target` is a holding number and `load` is
/// pieces reserved, or distance for scouts.
#[derive(Default, Serialize, Deserialize)]
struct Soldiers {
    job: Vec<Job>,
    generation: Vec<u32>,
    target: Vec<u32>,
    load: Vec<i64>,
    /// When the current job began and ends, so the game can draw it.
    since: Vec<u64>,
    until: Vec<u64>,
    /// What they hold, see `held`. Shorter than the rest until someone picks up a tool.
    #[serde(default)]
    tool: Vec<u8>,
    free: Vec<u32>,
}

/// Older saves knew fewer jobs.
fn tally<'de, D: serde::Deserializer<'de>>(d: D) -> Result<[i64; JOBS], D::Error> {
    let mut v = Vec::<i64>::deserialize(d)?;
    v.resize(JOBS, 0);
    Ok(v.try_into().expect("one for each"))
}

/// A deposit this city is working.
#[derive(Serialize, Deserialize)]
struct Holding {
    dep: u32,
    active: bool,
    ground: i64,
    pile: i64,
    /// Promised to diggers and haulers already on the way.
    dig_reserved: i64,
    haul_reserved: i64,
    dist: i64,
    /// Outpost clay still needed before work can start.
    outpost: i64,
    outpost_reserved: i64,
    #[serde(default)]
    shut: Option<boxed::Shut>,
}

#[derive(Serialize, Deserialize)]
struct Known {
    dep: u32,
    blocked_until: u64,
}

#[derive(Clone, Copy, Default, Serialize, Deserialize)]
pub struct Totals {
    pub upkeep: i64,
    pub fallen: i64,
    pub left: u32,
    pub joined: u32,
    pub made: i64,
    pub ruins: i64,
    pub births: u32,
    pub eaten: u32,
    pub moves: u32,
    pub raids_sent: u32,
    pub raids_won: u32,
    pub raids_suffered: u32,
    #[serde(default)]
    pub golems: u32,
    #[serde(default)]
    pub golems_fallen: u32,
    #[serde(default)]
    pub colossi: u32,
    #[serde(default)]
    pub colossi_fallen: u32,
    /// Armies with a colossus at their head.
    #[serde(default)]
    pub colossi_led: u32,
    /// Clay from others for one.
    #[serde(default)]
    pub levied: i64,
    #[serde(default)]
    pub avatars: u32,
    /// On either side of a fight here.
    #[serde(default)]
    pub avatars_fallen: u32,
    /// Times one went out alone against a rival, and how often that ended the rival.
    #[serde(default)]
    pub lone_raids: u32,
    #[serde(default)]
    pub lone_won: u32,
    /// Gave up their city to live with friends.
    #[serde(default)]
    pub merged: u32,
    /// Soldiers taken in from friends who did.
    #[serde(default)]
    pub sheltered: u32,
    #[serde(default)]
    pub truces: u32,
    /// By this city.
    #[serde(default)]
    pub truces_broken: u32,
    /// Wars prepared, and how many of them were given up before they began.
    #[serde(default)]
    pub campaigns: u32,
    /// Battles here that began with a ladder, a catapult or fusers, and engines shot down.
    #[serde(default)]
    pub ladders: u32,
    #[serde(default)]
    pub catapults: u32,
    #[serde(default)]
    pub wrecked: u32,
    #[serde(default)]
    pub fusers: u32,
    #[serde(default)]
    pub called_off: u32,
    /// Armies that left again without a fight.
    #[serde(default)]
    pub faced_down: u32,
    /// Gave in to an army, before or during the fight.
    #[serde(default)]
    pub yielded: u32,
    /// Times it came to answer to another city.
    #[serde(default)]
    pub bowed: u32,
    /// Times it broke away from one.
    #[serde(default)]
    pub rebelled: u32,
    /// Took over from a ruler that was gone.
    #[serde(default)]
    pub inherited: u32,
    /// Times the wall along the border of its empire was whole.
    #[serde(default)]
    pub great_walls: u32,
    #[serde(default)]
    pub destroyed: u32,
    /// Clay paid to whoever it answered to.
    #[serde(default)]
    pub tribute: i64,
    /// Boxed in by a rival's wall, and joined them or died.
    #[serde(default)]
    pub gave_up: u32,
    #[serde(default)]
    pub shut_in: u32,
    #[serde(default)]
    pub caravans: u32,
    /// Caravans that came home with what they went for.
    #[serde(default)]
    pub trades: u32,
    /// Caravans of this city that lost their load to robbers.
    #[serde(default)]
    pub robbed: u32,
    /// Times a caravan of this city paid at a rival's long wall.
    #[serde(default)]
    pub tolls: u32,
    /// Armies that signal fires warned it of.
    #[serde(default)]
    pub warnings: u32,
    /// Supply caravans sent out.
    #[serde(default)]
    pub supplies: u32,
    /// Of friends, that brought this city something.
    #[serde(default)]
    pub aided: u32,
    /// Runners sent out with one.
    #[serde(default)]
    pub letters: u32,
    /// From others, whoever brought them.
    #[serde(default)]
    pub letters_read: u32,
    /// Animals broken in, not counting presents.
    #[serde(default)]
    pub tamed: u32,
    /// Made here.
    #[serde(default)]
    pub tools: u32,
    /// Those of flint, copper and iron.
    #[serde(default)]
    pub fine: u32,
    /// Lumps of clay that got up.
    #[serde(default)]
    pub woken: u32,
    /// Things made at its altars, without the lumps.
    #[serde(default)]
    pub things: u32,
    /// Pieces of clay in the ones that broke.
    #[serde(default)]
    pub worn: i64,
    /// Outposts of this city that raiders plundered.
    #[serde(default)]
    pub posts_lost: u32,
    #[serde(default)]
    pub alliances: u32,
    /// Times it sent soldiers to an ally, and how many of them fell.
    #[serde(default)]
    pub rescues: u32,
    #[serde(default)]
    pub rescuers_fallen: u32,
    /// Times it sent clay for peace, and times it took some.
    #[serde(default)]
    pub offers: u32,
    #[serde(default)]
    pub bought_off: u32,
    /// Heard from others, and new.
    #[serde(default)]
    pub rumors: u32,
}

#[derive(Serialize, Deserialize)]
pub struct City {
    pub id: u32,
    pub faction: usize,
    pub pos: Pos,
    pub stage: usize,
    pub peak_stage: usize,
    pub peak_at: u64,
    /// When each stage was first reached.
    pub reached: [Option<u64>; 5],
    pub founded_at: u64,
    pub collapsed_at: Option<u64>,
    pub totals: Totals,
    #[serde(skip)]
    pub outbox: Vec<(u64, Msg)>,
    pub handled: u64,
    rng: Rng,
    queue: BinaryHeap<Reverse<Event>>,
    seq: u64,
    now: u64,
    soldiers: Soldiers,
    pop: i64,
    births: i64,
    away: i64,
    #[serde(deserialize_with = "tally")]
    jobs: [i64; JOBS],
    stock: i64,
    carried: i64,
    buildings: i64,
    outposts: i64,
    build_reserved: i64,
    /// Parts of the city beyond the first, each with homes of its own.
    #[serde(default)]
    pub districts: u32,
    /// The most it ever had.
    #[serde(default)]
    pub peak_districts: u32,
    /// When it first became a great city.
    #[serde(default)]
    pub great_at: Option<u64>,
    /// Clay knocked out of the buildings and not yet put back.
    #[serde(default)]
    damage: i64,
    holdings: Vec<Holding>,
    known: Vec<Known>,
    claiming: bool,
    move_target: Option<u32>,
    marching: bool,
    /// Set by the game. Raw clay hates rain, so work slows down.
    pub raining: bool,
    /// The last day that was kept quiet, counted from 0.
    #[serde(default)]
    pub quiet_day: u64,
    war_target: Option<(u32, u32)>,
    raid_ready_at: u64,
    upkeep_due: i64,
    hungry_days: i64,
    eaten_today: i64,
    /// How dangerous this spot is at night, 0 to 200 percent.
    wildness: i64,
    deposits_claimed: u32,
    outposts_built: u32,
    /// The march in progress: where from, when it began and when it ends.
    march: Option<(Pos, u64, u64)>,
    /// Those at home. Raiding ones travel with the raid.
    #[serde(default)]
    golems: Vec<Golem>,
    #[serde(default)]
    next_golem: u32,
    #[serde(default)]
    moulding: Option<Moulding>,
    /// Kept for a golem without one.
    #[serde(default)]
    hearts: Vec<Heart>,
    /// Diamonds kept for an avatar.
    #[serde(default)]
    gems: i64,
    /// The player its avatar looks like.
    #[serde(default)]
    likeness: Option<String>,
    /// No new avatar before this.
    #[serde(default)]
    avatar_after: u64,
    /// The avatar is out with the raiders.
    #[serde(default)]
    avatar_out: bool,
    /// At the head of an army.
    #[serde(default)]
    colossus_out: bool,
    #[serde(default)]
    lone: Lone,
    #[serde(default)]
    pub first_avatar_at: Option<u64>,
    #[serde(default)]
    wall: Wall,
    /// Things other than clay.
    #[serde(default)]
    pub goods: Goods,
    #[serde(default, alias = "wonder", deserialize_with = "wonder::one_or_more")]
    wonders: Vec<Wonder>,
    /// The one it would like next.
    #[serde(default)]
    dream: Option<wonder::Marvel>,
    /// The city this one answers to.
    #[serde(default)]
    pub overlord: Option<u32>,
    #[serde(default)]
    bond: empire::Bond,
    /// Players who spoke for or against the city it answers to.
    #[serde(default)]
    sides: Vec<sides::Side>,
    /// Whether the wall along the border of its empire is whole.
    #[serde(default)]
    walled_in: bool,
    /// Whom it answered to until it broke away.
    #[serde(default)]
    old_lord: Option<u32>,
    /// Players standing with the army outside.
    #[serde(default)]
    ranks: Vec<ranks::Rank>,
    /// When it last lost a fight away from home.
    #[serde(default)]
    routed_at: Option<u64>,
    #[serde(default)]
    campaign: Option<Campaign>,
    #[serde(default)]
    demand: Option<Demand>,
    /// Someone who stands by it: worth how many soldiers, and until when.
    #[serde(default)]
    backed: Option<(i64, u64)>,
    /// What the last army here was like.
    #[serde(default)]
    faced: Option<Foe>,
    #[serde(default)]
    plan: Plan,
    /// Days in a row that things have looked hopeless.
    #[serde(default)]
    failing_days: i64,
    /// When raiders last won here.
    #[serde(default)]
    beaten_at: Option<u64>,
    /// After a trick, no present or guest is trusted before this.
    #[serde(default)]
    wise_until: u64,
    /// Waiting to hear of a friend to join.
    #[serde(default)]
    seeking: bool,
    #[serde(default)]
    bound_for: Option<u32>,
    #[serde(default)]
    dealings: Vec<Dealing>,
    #[serde(default)]
    mission: Option<Mission>,
    /// The march will not get to where it was going.
    #[serde(default)]
    block: Option<boxed::Block>,
    #[serde(default)]
    trade: Trading,
    #[serde(default)]
    rumors: rumors::Rumors,
    #[serde(default)]
    post: Post,
    #[serde(default)]
    stable: Stable,
    #[serde(default)]
    tools: Tools,
    /// Lent by players.
    #[serde(default)]
    gear: gear::Store,
    #[serde(default)]
    mine: mine::Mine,
    #[serde(default)]
    labour: avatar::Labour,
    #[serde(default)]
    lump: waking::Lump,
    /// When its kiln was built, if it has one. A kiln is built of umber, and what it bakes is harder.
    #[serde(default)]
    pub kiln: Option<u64>,
    /// When a kiln party of the Legion last stood before it.
    #[serde(default)]
    pub kiln_seen: Option<u64>,
    #[serde(default)]
    altar: altar::Altar,
    #[serde(default)]
    pit: Option<colossus::Pit>,
    #[serde(default)]
    colossus_fell: Option<u64>,
    #[serde(default)]
    watch: Watch,
    #[serde(default)]
    posts: Posts,
    #[serde(default)]
    supplies: Supplies,
    #[serde(default)]
    aid: Aid,
    /// What this city thinks of each giant it has met.
    pub relations: Vec<Relation>,
    #[serde(skip)]
    pub news: Vec<News>,
}

impl City {
    #[allow(clippy::too_many_arguments)]
    pub fn new(map: &Map, id: u32, faction: usize, pos: Pos, now: u64, soldiers: i64, stock: i64, rng: Rng) -> Self {
        let mut c = City {
            id, faction, pos, stage: 0, peak_stage: 0, peak_at: now, founded_at: now, reached: [Some(now), None, None, None, None], collapsed_at: None,
            totals: Totals::default(), outbox: Vec::new(), handled: 0, rng,
            queue: BinaryHeap::new(), seq: 0, now, soldiers: Soldiers::default(),
            pop: 0, births: 0, away: 0, jobs: [0; JOBS], stock,
            carried: 0, buildings: 0, outposts: 0, build_reserved: 0, districts: 0, peak_districts: 0, great_at: None, damage: 0, holdings: Vec::new(),
            known: Vec::new(), claiming: false, move_target: None, marching: false, raining: false, quiet_day: 0,
            war_target: None, raid_ready_at: 0, upkeep_due: 0, hungry_days: 0, eaten_today: 0, wildness: 100,
            deposits_claimed: 0, outposts_built: 0, march: None, golems: Vec::new(), next_golem: 0, moulding: None, hearts: Vec::new(), gems: 0, likeness: None, avatar_after: 0, avatar_out: false, colossus_out: false, lone: Lone::default(), first_avatar_at: None, wall: Wall::default(),
            goods: Goods::default(), wonders: Vec::new(), dream: None, overlord: None, bond: empire::Bond::default(), sides: Vec::new(), walled_in: false, old_lord: None, ranks: Vec::new(), routed_at: None, campaign: None, demand: None, backed: None, faced: None,
            plan: Plan::default(), failing_days: 0, beaten_at: None, wise_until: 0, seeking: false, bound_for: None, dealings: Vec::new(), mission: None, block: None, trade: Trading::default(), rumors: Default::default(), post: Post::default(), stable: Stable::default(), tools: Tools::default(), gear: gear::Store::default(), mine: mine::Mine::default(), lump: waking::Lump::default(), kiln: None, kiln_seen: None, altar: altar::Altar::default(), pit: None, colossus_fell: None, watch: Watch::default(), labour: avatar::Labour::default(), supplies: Supplies::default(), aid: Aid::default(), posts: Posts::default(),
            relations: Vec::new(), news: Vec::new(),
        };
        c.wildness = c.rng.below(201);
        for _ in 0..soldiers {
            c.add_soldier();
        }
        let day = map.cfg.world.day_ticks;
        c.at((now / day + 1) * day, Kind::Daily);
        c
    }

    pub(crate) fn make_stress_city(&mut self) {
        self.stage = CITY;
        self.peak_stage = CITY;
        self.buildings = 1_000_000;
        for dist in [50, 90, 140] {
            self.holdings.push(Holding {
                dep: 0, active: true, ground: 1 << 40, pile: 0, dig_reserved: 0,
                haul_reserved: 0, dist, outpost: 0, outpost_reserved: 0, shut: None,
            });
        }
    }

    /// The city at the top: its overlord, or itself.
    pub fn liege(&self) -> u32 {
        self.overlord.unwrap_or(self.id)
    }
    /// Whether they stand together. Everything that treats cities as friends or
    /// rivals asks this.
    pub fn friends_with(&self, other: &City) -> bool {
        self.faction == other.faction || self.liege() == other.liege()
    }

    pub fn next_event(&self) -> Option<u64> {
        self.queue.peek().map(|e| e.0.at)
    }
    pub fn receive(&mut self, e: Event) {
        self.queue.push(Reverse(e));
    }
    /// Sends soldiers off to fend for themselves.
    fn turn_out(&mut self, members: i64, stock: i64) {
        if members > 0 {
            self.send(Msg::Stray { members, stock });
        }
    }
    /// Soldiers belonging to this city, including raiders who are out.
    pub fn population(&self) -> i64 {
        self.pop + self.away
    }
    pub fn working(&self) -> i64 {
        self.jobs[Job::Scout as usize..=Job::Renew as usize].iter().sum()
    }

    /// Brings an idle city's clock up to date before it acts on something new.
    pub(crate) fn wind(&mut self, now: u64) {
        self.now = self.now.max(now);
    }
    fn at(&mut self, at: u64, kind: Kind) {
        self.seq += 1;
        self.queue.push(Reverse(Event { at, src: self.id, seq: self.seq, kind }));
    }
    fn send(&mut self, msg: Msg) {
        self.outbox.push((self.now, msg));
    }
    fn send_at(&mut self, at: u64, to: u32, kind: Kind) {
        self.outbox.push((at, Msg::Send { to, kind }));
    }

    pub fn run(&mut self, map: &Map, end: u64) {
        while self.next_event().is_some_and(|t| t < end) {
            let e = self.queue.pop().unwrap().0;
            self.now = e.at;
            self.handled += 1;
            match e.kind {
                Kind::Soldier { i, generation } => {
                    if self.soldiers.generation[i as usize] == generation && !self.stays(i as usize) {
                        self.finish_job(map, i as usize);
                    }
                }
                Kind::Daily => self.daily(map),
                Kind::Born => {
                    self.births -= 1;
                    if self.collapsed_at.is_some() {
                        self.turn_out(1, 0);
                        continue;
                    }
                    self.totals.births += 1;
                    self.news.push(News::Born { city: self.id });
                    self.add_soldier();
                    self.update_stage(&map.cfg);
                }
                Kind::Arrive => self.arrive(&map.cfg),
                Kind::Claimed { dep, pieces } => self.claimed(map, dep, pieces),
                Kind::Contested { dep, owner, faction, friend } => self.contested(&map.cfg, dep, owner, friend || faction == self.faction),
                Kind::Scooped { dep, pieces } => self.scooped(dep, pieces),
                Kind::Empty { dep } => {
                    self.claiming = false;
                    self.move_target = None;
                    self.known.retain(|k| k.dep != dep);
                }
                Kind::ShareAsk { from, dep } => self.share(from, dep),
                Kind::ShareGive { dep, pieces } => {
                    if self.pop == 0 {
                        self.send(Msg::Release { dep, pieces });
                    } else {
                        self.add_holding(map, dep, pieces);
                    }
                }
                Kind::Join { members, stock } => self.join(&map.cfg, members, stock),
                Kind::Ambush { members, stock } => self.ambushed(&map.cfg, members, stock),
                Kind::Kiln { soldiers } => self.kilned(&map.cfg, soldiers),
                Kind::Raid(r) => self.defend(map, *r),
                Kind::Answer(r) => self.answer(map, *r),
                Kind::RaidBack(r) => self.raid_back(map, *r),
                Kind::Refuge { to, pos } => self.refuge(map, to, pos),
                Kind::Refugees(r) => self.take_in(&map.cfg, *r),
                Kind::Moulded => self.moulded(&map.cfg),
                Kind::Rival { owner, dep, reason, room } => self.scheme(&map.cfg, owner, dep, reason, room),
                Kind::Scouted(r) => self.scouted(r),
                Kind::Tribute { from, pieces } => self.receive_tribute(from, pieces),
                Kind::Levy { from, pieces } => self.receive_levy(&map.cfg, from, pieces),
                Kind::Envoy { from, walk, gift } => self.envoy(&map.cfg, from, walk, gift),
                Kind::Truce { with, until, ally, back } => self.answered(with, until, ally, back),
                Kind::Talk { to, pos, gift } => self.set_out(&map.cfg, to, pos, gift),
                Kind::Mission { left } => self.mission_due(left),
                Kind::Lone(m) => self.go_alone(map, m),
                Kind::Lapsed { with, until, ally } => self.lapsed(with, until, ally),
                Kind::Betrayed { by } => self.betrayed(&map.cfg, by),
                Kind::Fate { holding } => self.fate(holding as usize),
                Kind::Deal { to, pos, offer, tolls } => self.trade_with(&map.cfg, to, pos, offer, &tolls),
                Kind::Gate { left, to } => self.toll_due(&map.cfg, left, to),
                Kind::Paid(p) => self.toll_paid(p),
                Kind::Beacon { of, foe, lands } => self.warned(&map.cfg, of, foe, lands),
                Kind::Caravan { left } => self.caravan_due(left),
                Kind::Market(m) => self.market(&map.cfg, *m),
                Kind::Traded(t) => self.traded(*t),
                Kind::Prey { whose, prey, spot, at } => self.lie_in_wait(&map.cfg, whose, prey, spot, at),
                Kind::Ambushers { left } => self.ambush_due(&map.cfg, left),
                Kind::Robbers(r) => self.waylaid(&map.cfg, *r),
                Kind::Robbed(r) => self.robbed(&map.cfg, *r),
                Kind::Write { to, pos, topic } => self.run_out(&map.cfg, to, pos, topic),
                Kind::Runner { left } => self.runner_due(left),
                Kind::Rumor { by, rumor } => self.hear(&map.cfg, by, *rumor),
                Kind::Letter(l) => self.read(&map.cfg, l, None, false),
                Kind::Broken => self.broken(&map.cfg),
                Kind::Prowl { whose, post, pos } => self.set_upon(&map.cfg, whose, post, pos),
                Kind::Foray { left } => self.foray_due(&map.cfg, left),
                Kind::Raiders(r) => self.beset(&map.cfg, *r),
                Kind::Plunder(p) => self.plundered(&map.cfg, *p),
                Kind::Help { to, pos, need } => self.help(&map.cfg, to, pos, need),
                Kind::Train { left } => self.train_due(&map.cfg, left),
                Kind::Aided { from, load } => self.aided(from, load),
                Kind::Rally { to, by, pos, until } => self.go_and_help(&map.cfg, to, by, pos, until),
                Kind::Aid { left } => self.aid_due(left),
                Kind::Helpers { from, people, until } => self.helped(from, people, until),
                Kind::Fought { beside, by, fallen } => self.fought_beside(&map.cfg, beside, by, fallen),
                Kind::Threat(t) => self.threatened(&map.cfg, t),
                Kind::Rebels { who, dep } => self.win_back(&map.cfg, who, dep),
            }
        }
    }

    fn add_soldier(&mut self) {
        let s = &mut self.soldiers;
        let i = s.free.pop().unwrap_or_else(|| {
            s.job.push(Job::Dead);
            s.generation.push(0);
            s.target.push(0);
            s.load.push(0);
            s.since.push(0);
            s.until.push(0);
            s.job.len() as u32 - 1
        });
        self.pop += 1;
        if self.marching {
            s.job[i as usize] = Job::March;
            self.jobs[Job::March as usize] += 1;
        } else {
            s.job[i as usize] = Job::Rest;
            self.jobs[Job::Rest as usize] += 1;
            let wait = self.rng.below(200) as u64;
            self.wake(i as usize, self.now + wait);
        }
    }

    fn wake(&mut self, i: usize, at: u64) {
        self.soldiers.since[i] = self.now;
        self.soldiers.until[i] = at;
        self.at(at, Kind::Soldier { i: i as u32, generation: self.soldiers.generation[i] });
    }

    fn set_job(&mut self, i: usize, job: Job) {
        self.jobs[self.soldiers.job[i] as usize] -= 1;
        self.jobs[job as usize] += 1;
        self.soldiers.job[i] = job;
    }

    /// Hands back whatever a soldier had promised to do, so nobody who dies or
    /// is called away can block work.
    fn cancel_job(&mut self, i: usize) {
        let (t, load) = (self.soldiers.target[i] as usize, self.soldiers.load[i]);
        match self.soldiers.job[i] {
            Job::Dig => self.holdings[t].dig_reserved -= load,
            Job::Haul => self.holdings[t].haul_reserved -= load,
            Job::Build if (walls::WOOD..=walls::CLAY).contains(&t) => self.wall_dropped(t, load),
            Job::Build if t == colossus::PIT || gear::errand(t).is_some() => {}
            Job::Build if let Some(w) = mine::work_at(t) => self.mine_dropped(w, load),
            Job::Build if let Some(tool) = tools::made_at(t) => {
                self.carried -= load;
                self.stock += load;
                self.end_tool(tool, false);
            }
            Job::Build => {
                self.carried -= load;
                self.stock += load;
                match self.holdings.get_mut(t) {
                    Some(h) => h.outpost_reserved -= load,
                    None => self.build_reserved -= load,
                }
            }
            Job::Rest => self.soldiers.target[i] = u32::MAX, // whoever was called is no longer
            _ => {}
        }
        self.put_back(i);
        self.soldiers.generation[i] = self.soldiers.generation[i].wrapping_add(1);
    }

    /// Takes a soldier off the books. The caller accounts for the clay.
    fn remove_soldier(&mut self, i: usize) {
        self.lose_tool(i);
        self.cancel_job(i);
        self.jobs[self.soldiers.job[i] as usize] -= 1;
        self.soldiers.job[i] = Job::Dead;
        self.soldiers.free.push(i as u32);
        self.pop -= 1;
    }

    fn remove_random(&mut self) {
        debug_assert!(self.pop > 0);
        // Travellers, and those shut in behind a wall, are far away from whatever happens here.
        let others = self.pop > AWAY.iter().map(|j| self.jobs[*j as usize]).sum();
        loop {
            let i = self.rng.below(self.soldiers.job.len() as i64) as usize;
            if self.soldiers.job[i] != Job::Dead && !(others && AWAY.contains(&self.soldiers.job[i])) {
                return self.remove_soldier(i);
            }
        }
    }

    fn add_holding(&mut self, map: &Map, dep: u32, pieces: i64) {
        let dist = distance(self.pos, map.deposits[dep as usize].pos);
        if let Some(h) = self.holdings.iter_mut().find(|h| h.active && h.dep == dep) {
            h.ground += pieces;
            return;
        }
        let far = dist > map.cfg.outposts.distance;
        let outpost = if far { self.plan_post(&map.cfg, dep, map.deposits[dep as usize].pos) } else { 0 };
        self.holdings.push(Holding {
            dep, active: true, ground: pieces, pile: 0, dig_reserved: 0, haul_reserved: 0, dist,
            outpost, outpost_reserved: 0, shut: None,
        });
        self.deposits_claimed += 1;
        self.known.retain(|k| k.dep != dep);
    }

    /// Stops working a holding and returns the clay left in it.
    fn close_holding(&mut self, h: usize) -> i64 {
        self.hurry_fate(h);
        let h = &mut self.holdings[h];
        h.active = false;
        std::mem::take(&mut h.ground) + std::mem::take(&mut h.pile)
    }

    fn release_all(&mut self) {
        for h in 0..self.holdings.len() {
            if self.holdings[h].active {
                let dep = self.holdings[h].dep;
                let pieces = self.close_holding(h);
                self.send(Msg::Release { dep, pieces });
            }
        }
    }

    pub fn add_to_ledger(&self, cfg: &Config, l: &mut Ledger) {
        let body = cfg.clay.soldier_pieces;
        let clay = |g: &[Golem]| g.iter().map(|g| g.clay).sum::<i64>();
        l.held += self.holdings.iter().map(|h| h.ground + h.pile).sum::<i64>();
        l.stock += self.stock + self.campaign.as_ref().map_or(0, |c| c.kit.clay());
        l.carried += self.carried;
        l.soldiers += (self.pop + self.births) * body;
        l.buildings += self.buildings + self.outposts + self.wall.clay + self.wonder_clay() + self.altar_clay();
        l.golems += self.golem_clay() + self.lump.clay + self.pit_clay();
        l.tools += self.tools.clay();
        l.used_worn += self.totals.worn;
        l.ruins += self.totals.ruins;
        l.transit += self.mission.as_ref().map_or(0, |m| m.gift) + self.on_the_road() + self.posts.foray.as_ref().map_or(0, |f| f.trip.load.clay())
            + self.supplies_clay() + self.posts.list.iter().map(|p| p.larder).sum::<i64>();
        l.used_upkeep += self.totals.upkeep;
        l.used_fallen += self.totals.fallen;
        l.made += self.totals.made;
        for e in &self.queue {
            l.transit += match &e.0.kind {
                Kind::Claimed { pieces, .. } | Kind::Scooped { pieces, .. } | Kind::ShareGive { pieces, .. } | Kind::Tribute { pieces, .. } | Kind::Levy { pieces, .. } => *pieces,
                Kind::Raid(r) | Kind::Answer(r) => r.party * body + clay(&r.golems) + r.kit.clay(),
                Kind::Join { members, stock } | Kind::Ambush { members, stock } => members * body + stock,
                Kind::Kiln { soldiers } => soldiers * body,
                Kind::Refugees(r) => r.members * body + r.stock + clay(&r.golems),
                Kind::RaidBack(r) => altar::clay(&r.things) + r.survivors * body + r.loot + r.pieces + r.more.iter().map(|m| m.1).sum::<i64>() + clay(&r.golems) + r.kit.clay(),
                k => trade::in_transit(k) + outpost::in_transit(k) + supply::in_transit(k) + tribute::in_transit(k),
            };
        }
    }

    pub fn feed(&self, add: &mut impl FnMut(i64)) {
        for v in [self.pos.0, self.pos.1, self.stage as i64, self.pop, self.away, self.births,
            self.stock, self.carried, self.buildings, self.outposts, self.upkeep_due,
            self.hungry_days, self.totals.upkeep, self.totals.fallen, self.totals.joined as i64,
            self.totals.made, self.totals.ruins, self.seq as i64, self.now as i64,
            self.rng.clone().draw() as i64] {
            add(v);
        }
        for r in &self.relations {
            r.feed(add);
        }
        for g in &self.golems {
            add(g.id as i64);
            add(g.health);
            add(g.heart.map_or(-1, |h| h as i64));
        }
        self.hearts.iter().for_each(|h| add(*h as i64));
        add(self.moulding.map_or(0, |m| m.until as i64));
        if self.wall.tier > 0 {
            for v in [self.wall.tier as i64, self.wall.pieces, self.wall.clay, self.wall.stone, self.wall.wood] {
                add(v);
            }
            self.wall.links.iter().for_each(|l| add(l.pieces));
            self.wall.links.iter().filter(|l| l.broken > 0).for_each(|l| add(l.broken));
            add(self.walled_in as i64);
            if self.wall.broken > 0 {
                add(self.wall.broken);
            }
        }
        self.feed_dealings(add);
        self.feed_lone(add);
        self.feed_campaign(add);
        self.feed_ranks(add);
        self.feed_trade(add);
        self.feed_post(add);
        self.feed_rumors(add);
        self.feed_stable(add);
        self.feed_tools(add);
        self.feed_watch(add);
        self.feed_mine(add);
        self.feed_labour(add);
        self.feed_lump(add);
        self.feed_altar(add);
        self.feed_pit(add);
        for l in self.gear.0.iter().flatten() {
            add(l.left);
            add(l.crew);
        }
        self.feed_posts(add);
        self.feed_aid(add);
        self.feed_supplies(add);
        self.goods.list().iter().for_each(|n| add(*n));
        add(self.dream.map_or(-1, |k| k as i64));
        for w in &self.wonders {
            add(w.kind as i64);
            add(w.clay);
            add(w.finished.map_or(-1, |t| t as i64));
        }
        add(self.overlord.map_or(-1, i64::from));
        self.feed_bond(add);
        self.feed_sides(add);
        for v in [self.plan as i64, self.failing_days, self.beaten_at.map_or(-1, |t| t as i64), self.bound_for.map_or(-1, i64::from), self.damage, self.districts as i64, self.gems, self.avatar_after as i64, self.wise_until as i64] {
            add(v);
        }
        for h in &self.holdings {
            add(h.dep as i64);
            add(h.ground);
            add(h.pile);
            if let Some(s) = h.shut {
                add(s.until as i64);
            }
        }
        for i in 0..self.soldiers.job.len() {
            add(self.soldiers.job[i] as i64);
            add(self.soldiers.load[i]);
        }
    }

    /// Upkeep for this many soldiers over this many days, in pieces.
    fn upkeep(&self, cfg: &Config, soldiers: i64, days: i64) -> i64 {
        soldiers * BALL * days / cfg.clay.upkeep_days
    }
    fn reserve(&self, cfg: &Config) -> i64 {
        self.upkeep(cfg, self.pop, cfg.clay.reserve_days)
    }
    fn held_clay(&self) -> i64 {
        self.holdings.iter().filter(|h| h.shut.is_none()).map(|h| h.ground + h.pile).sum()
    }
    /// Those they can get to.
    fn active_holdings(&self) -> usize {
        self.holdings.iter().filter(|h| h.active && h.shut.is_none()).count()
    }
    fn storage(&self, cfg: &Config) -> i64 {
        (cfg.stages.storage_blocks[self.stage] + self.districts as i64 * cfg.districts.storage_blocks) * 64
    }
    /// How many can live here.
    pub fn homes_for(&self, cfg: &Config) -> i64 {
        cfg.population_cap(self.stage) + self.districts as i64 * cfg.districts.people
    }
    /// How far away it will dig.
    fn reach(&self, cfg: &Config) -> i64 {
        cfg.stages.reach[self.stage] + self.districts as i64 * cfg.districts.reach
    }
    /// How many can make clay from mud. There is only so much mud about, so big
    /// cities depend on real clay.
    fn makers(&self, cfg: &Config) -> i64 {
        self.pop.min(cfg.clay.renew_people + self.districts as i64 * cfg.districts.renew_people) * cfg.clay.renew_worker_percent * gather::hands(cfg, self.stage) / 10_000
    }
    /// Clay the buildings need for so many districts.
    fn district_buildings(&self, cfg: &Config, n: u32) -> i64 {
        cfg.buildings_needed(CITY) + cfg.districts.cost(n)
    }
}
