//! Clayfolk's city simulation. Knows nothing about Minecraft.
pub mod city;
pub mod config;
pub mod doors;
pub mod game;
pub mod ledger;
pub mod legion;
pub mod news;
pub mod opinion;
pub mod rng;
pub mod settings;
pub mod strays;
pub mod world;

pub use config::Config;
pub use ledger::Ledger;
pub use world::World;

/// Pieces in one clay block.
pub const BLOCK: i64 = 64;
/// Pieces in one clay ball.
pub const BALL: i64 = 16;
