//! Things that just happened, for the game to show.
use serde::Serialize;

#[derive(Clone, Debug, Serialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum News {
    Founded { city: u32 },
    Born { city: u32 },
    Eaten { city: u32 },
    Stage { city: u32, stage: usize },
    Moved { city: u32 },
    Fell { city: u32 },
    /// `from` is empty when the attackers were strays.
    Raid { city: u32, from: Option<u32>, attackers: i64, attackers_left: i64, defenders: i64, won: bool },
    /// A city changed how it deals with a giant.
    Turned { city: u32, player: String, from: crate::opinion::Approach, to: crate::opinion::Approach },
}
