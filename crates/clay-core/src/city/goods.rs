//! What a city keeps besides clay, by number of items. Stone and wood are not
//! here: they go straight to the wall's own stores (see `donate`).
use super::*;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Good {
    Gunpowder,
    Glowstone,
    Books,
    Gold,
    Copper,
}
pub const GOODS: usize = 5;
/// No city keeps more than this of any of them.
const MOST: i64 = 640;

/// Saved as a list, so more kinds can be added at the end.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
pub struct Goods(Vec<i64>);

impl Goods {
    pub fn count(&self, g: Good) -> i64 {
        self.0.get(g as usize).copied().unwrap_or(0)
    }
    /// Returns how many there was room for.
    pub fn add(&mut self, g: Good, n: i64) -> i64 {
        if self.0.len() < GOODS {
            self.0.resize(GOODS, 0);
        }
        let n = n.clamp(0, MOST - self.0[g as usize]);
        self.0[g as usize] += n;
        n
    }
    /// Takes that many, or none at all.
    pub fn take(&mut self, g: Good, n: i64) -> bool {
        let enough = n >= 0 && self.count(g) >= n;
        if enough && n > 0 {
            self.0[g as usize] -= n;
        }
        enough
    }
    pub fn list(&self) -> &[i64] {
        &self.0
    }
}
