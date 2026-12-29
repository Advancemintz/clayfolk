//! Things that just happened, for the game to show.
use crate::city::animals::Animal;
use crate::city::arms::{Engine, Mix, Opening};
use crate::city::campaign::{Goal, Reason};
use crate::city::{letters::Letter, trade::Load};
use crate::world::Pos;
use serde::Serialize;

#[derive(Clone, Debug, Serialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum News {
    Founded { city: u32 },
    /// A town built a kiln of umber.
    Kiln { city: u32 },
    /// A kiln party of the Legion came up at a seep, and makes for that city.
    KilnParty { party: u32, from: Pos, city: u32, soldiers: i64 },
    /// A kiln party took this many of the city's people, to bake them.
    Baked { city: u32, people: i64 },
    /// A city broke a kiln party, or it found nobody there.
    KilnBroken { city: u32 },
    Born { city: u32 },
    Eaten { city: u32 },
    Stage { city: u32, stage: usize },
    /// A city opened another district. It never had so many before. `great` if
    /// that made it a great city, for the first time.
    District { city: u32, districts: u32, great: bool },
    Moved { city: u32 },
    Fell { city: u32 },
    /// Set out to live with a friend.
    Leaving { city: u32, to: u32 },
    /// Friends moved in.
    Joined { city: u32, from: u32, people: i64 },
    /// Shut in behind a rival's wall, and waiting to be let out.
    ShutIn { city: u32, by: u32, people: i64 },
    /// People from a rival, who were boxed in by a wall, joined this city. `camp` if that was all of them.
    GaveUp { city: u32, from: u32, people: i64, camp: bool },
    /// Boxed in by a rival's wall, and would not or could not join them.
    Perished { city: u32, by: u32, people: i64, camp: bool },
    /// Sent someone to talk peace with a rival.
    Envoys { city: u32, to: u32 },
    /// Made with a rival. Both sides report it.
    Truce { city: u32, with: u32 },
    /// It ran out.
    TruceOver { city: u32, with: u32 },
    /// A truce became an alliance. Both sides report it.
    Allied { city: u32, with: u32 },
    AllianceOver { city: u32, with: u32 },
    /// Sent soldiers to an ally whom `against` marches on.
    Rescue { city: u32, to: u32, against: u32, people: i64 },
    /// Soldiers of an ally have come to stand by this city.
    Helped { city: u32, from: u32, people: i64 },
    /// This city went to war on someone it had a truce with.
    Betrayed { city: u32, with: u32 },
    /// Sent a caravan with `give` to swap it for `want`.
    Caravan { city: u32, to: u32, give: Load, want: Load },
    /// It came home with this.
    Traded { city: u32, with: u32, got: Load },
    /// Robbers attacked this city's caravan there. `won` if they got the load.
    Robbed { city: u32, by: u32, won: bool, load: Load, x: i64, z: i64 },
    /// A rival's caravan paid this at the gate of a long wall of this city.
    Toll { city: u32, from: u32, load: Load },
    /// This city lit its signal fires, because an army of `foe` is on its way to `of`.
    Beacon { city: u32, of: u32, foe: u32 },
    /// Sent a runner with a letter to a friend.
    Runner { city: u32, to: u32 },
    /// A player is to carry this letter for the city.
    Entrusted { city: u32, player: String, letter: Letter },
    /// Heard from `by` what a player is like. `level` is how tall the story is, from 1 to 3.
    Rumor { city: u32, by: u32, player: String, tale: crate::city::rumors::Tale, level: i64 },
    /// Met a player for the first time, and had heard of them.
    Known { city: u32, player: String, tale: crate::city::rumors::Tale, level: i64 },
    /// This city has read a letter. `player` brought it, or a runner if empty.
    Letter { city: u32, player: Option<String>, opened: bool, letter: Letter },
    /// A player brought a letter that nobody waits for any more.
    OldLetter { city: u32, player: String },
    /// A letter that this player was given never arrived.
    Lost { city: u32, player: String },
    /// People moved into a new outpost of this city.
    Outpost { city: u32, ware: crate::city::trade::Ware, x: i64, z: i64 },
    /// Raiders attacked an outpost of this city. `won` if they plundered it.
    Plundered { city: u32, by: u32, won: bool, load: Load, x: i64, z: i64 },
    /// Sent a caravan to a friend who needs it, or people to stay there.
    Aid { city: u32, to: u32, load: Load, people: i64 },
    /// Friends brought this.
    Aided { city: u32, from: u32, load: Load },
    /// Turned a rival's envoys away.
    Refused { city: u32, from: u32 },
    /// `from` is empty when the attackers were strays. `razed` is the clay
    /// knocked out of the buildings by raiders who won. The last two list the
    /// kinds of golem on each side at the start. `way` is how they meant to get
    /// past a wall, and `fooled` is whether they were let in.
    Raid {
        city: u32, from: Option<u32>, attackers: i64, attackers_left: i64, defenders: i64, won: bool, razed: i64,
        attacking_golems: Vec<usize>, defending_golems: Vec<usize>,
        way: crate::city::siege::Way, fooled: bool,
        /// They gave in before it was over, and `won` is false.
        yielded: bool,
        /// What each side's soldiers carried, attackers first.
        arms: [Mix; 2],
        #[serde(flatten)]
        opening: Opening,
    },
    /// Getting ready for war. They leave in this many days.
    Preparing { city: u32, target: u32, reason: Reason, goal: Goal, days: u64 },
    /// Gave up on it before it began.
    CalledOff { city: u32, target: u32 },
    /// An army with these golems stands outside and waits until then for an answer. `back` if it broke away from them before.
    Demand { city: u32, from: u32, goal: Goal, party: i64, golems: Vec<usize>, until: u64, arms: Mix, garrison: Mix, fusers: i64, engine: Option<Engine>, back: bool },
    /// This player stands with the army from its old ruler.
    InRanks { city: u32, from: u32, player: String },
    /// It left again without a fight.
    Withdrew { city: u32, from: u32 },
    /// Gave in to what the army wanted. `fought` if only after losing people.
    Yielded { city: u32, to: u32, goal: Goal, fought: bool },
    /// Answers to another city from now on.
    Bowed { city: u32, to: u32 },
    /// Broke away from the city it answered to. `leader` is who began it.
    Rebelled { city: u32, from: u32, cause: crate::city::empire::Cause, leader: u32 },
    /// So many cities that answered to one that is gone answer to this one now.
    Heir { city: u32, of: u32, cities: usize },
    /// The wall along the border of its empire is whole. It joins so many cities and is so many blocks long.
    GreatWall { city: u32, cities: usize, blocks: i64 },
    /// It found out which player told `of` and whoever went along to break away.
    Blamed { city: u32, player: String, of: u32 },
    /// This city is gone, and as many that answered to it are free.
    Freed { city: u32, cities: usize },
    /// Clay arrived from a city that answers to this one.
    Tribute { city: u32, from: u32, pieces: i64 },
    /// Laid out bait for an animal, to break it in.
    Taming { city: u32, animal: Animal },
    /// It lets them ride. `gift` if someone brought it.
    Tamed { city: u32, animal: Animal, gift: bool },
    /// It threw its rider, who was `hurt` too badly to mend, or a `tame` one ran away for want of food.
    Bolted { city: u32, animal: Animal, tame: bool, hurt: bool },
    /// The raiders of the next `Raid` on this city ride these.
    Riding { city: u32, animals: Vec<Animal> },
    /// Raiders took these from the stable of this city.
    Rustled { city: u32, by: u32, animals: Vec<Animal> },
    /// Sent envoys with clay, so that there will be no war.
    Offer { city: u32, to: u32, pieces: i64 },
    /// Took clay from a city's envoys, and leaves it in peace.
    Paid { city: u32, from: u32, pieces: i64 },
    /// Torn down for its clay.
    Destroyed { city: u32, from: u32 },
    /// A great city began on its avatar. `like` is the player it is to look like.
    Shaping { city: u32, like: Option<String> },
    /// A great city began or finished its wonder.
    Wonder { city: u32, wonder: crate::city::wonder::Marvel, finished: bool },
    /// Something was made at the altar of this wonder.
    Crafted { city: u32, thing: crate::city::wonder::Marvel },
    /// An empire starts on its colossus, or gives it up.
    Pit { city: u32, begun: bool },
    /// Raiders took these from the altars.
    Looted { city: u32, by: u32, things: Vec<crate::city::wonder::Marvel> },
    /// An avatar fell, at home or away.
    AvatarFell { city: u32 },
    /// Its avatar went out alone, against that city.
    Lone { city: u32, to: u32 },
    /// A golem of this kind was finished.
    Golem { city: u32, golem: usize },
    /// A wall around the city was finished, for the first time or after repairs.
    Wall { city: u32, tier: usize },
    /// A lump of clay got up to look for more of it, or lay down again.
    Woke { city: u32 },
    Slept { city: u32 },
    /// Their mine has reached something new.
    Struck { city: u32, ore: crate::city::mine::Ore },
    /// Their mine went on below iron and broke through to the land under the map.
    Breach { city: u32 },
    /// A tool that a player lent them broke at last.
    GearWorn { city: u32, gear: crate::city::gear::Gear },
    /// A player took it from the last of its crew.
    GearDropped { city: u32, gear: crate::city::gear::Gear, left: i64 },
    /// Its owner asked for it.
    GearBack { city: u32, gear: crate::city::gear::Gear, left: i64, player: String },
    /// A city changed how it deals with a giant.
    Turned { city: u32, player: String, from: crate::opinion::Approach, to: crate::opinion::Approach },
}
