//! Clay accounting. Every piece is always in exactly one of these places.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Ledger {
    pub ground: i64,
    /// Deposits claimed by cities, including dug piles waiting for haulers.
    pub held: i64,
    pub stock: i64,
    pub carried: i64,
    pub soldiers: i64,
    /// Walls included.
    pub buildings: i64,
    /// Golems at home, and the clay set aside for one being shaped.
    pub golems: i64,
    /// In hands and on racks.
    pub tools: i64,
    pub ruins: i64,
    /// Strays and what they carry.
    pub strays: i64,
    /// Travelling between cities: raiders, loot and deposits changing hands.
    pub transit: i64,
    pub used_upkeep: i64,
    pub used_fallen: i64,
    /// Broken tools.
    pub used_worn: i64,
    /// Renewable clay made by towns.
    pub made: i64,
    /// Brought by strays appearing in the world.
    pub arrived: i64,
}

impl Ledger {
    pub fn existing(&self) -> i64 {
        self.ground + self.held + self.stock + self.carried + self.soldiers
            + self.buildings + self.golems + self.tools + self.ruins + self.strays + self.transit
    }
    pub fn used(&self) -> i64 {
        self.used_upkeep + self.used_fallen + self.used_worn
    }
    /// Should always equal the clay the world began with.
    pub fn implied_start(&self) -> i64 {
        self.existing() + self.used() - self.made - self.arrived
    }
}
