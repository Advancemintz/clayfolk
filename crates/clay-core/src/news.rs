//! Things that just happened, for the game to show.
use crate::city::{letters::Letter, trade::Load};
use serde::Serialize;

#[derive(Clone, Debug, Serialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum News {
    Founded { city: u32 },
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
    /// This city went to war on someone it had a truce with.
    Betrayed { city: u32, with: u32 },
    /// Sent a caravan with `give` to swap it for `want`.
    Caravan { city: u32, to: u32, give: Load, want: Load },
    /// It came home with this.
    Traded { city: u32, with: u32, got: Load },
    /// Robbers attacked this city's caravan there. `won` if they got the load.
    Robbed { city: u32, by: u32, won: bool, load: Load, x: i64, z: i64 },
    /// Sent a runner with a letter to a friend.
    Runner { city: u32, to: u32 },
    /// A player is to carry this letter for the city.
    Entrusted { city: u32, player: String, letter: Letter },
    /// This city has read a letter. `player` brought it, or a runner if empty.
    Letter { city: u32, player: Option<String>, opened: bool, letter: Letter },
    /// A player brought a letter that nobody waits for any more.
    OldLetter { city: u32, player: String },
    /// A letter that this player was given never arrived.
    Lost { city: u32, player: String },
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
    },
    /// A great city began on its avatar. `like` is the player it is to look like.
    Shaping { city: u32, like: Option<String> },
    /// A great city began or finished its wonder.
    Wonder { city: u32, wonder: crate::city::wonder::Marvel, finished: bool },
    /// An avatar fell, at home or away.
    AvatarFell { city: u32 },
    /// A golem of this kind was finished.
    Golem { city: u32, golem: usize },
    /// A wall around the city was finished, for the first time or after repairs.
    Wall { city: u32, tier: usize },
    /// A tool that a player lent them broke at last.
    GearWorn { city: u32, gear: crate::city::gear::Gear },
    /// A player took it from the last of its crew.
    GearDropped { city: u32, gear: crate::city::gear::Gear, left: i64 },
    /// Its owner asked for it.
    GearBack { city: u32, gear: crate::city::gear::Gear, left: i64, player: String },
    /// A city changed how it deals with a giant.
    Turned { city: u32, player: String, from: crate::opinion::Approach, to: crate::opinion::Approach },
}
