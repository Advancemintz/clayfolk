//! What whoever runs the world has chosen, on top of the balance numbers. The game owns these: it sends them when
//! a world opens and when one changes, so they are not saved here. With the values that nobody touched everything
//! is as if they were not there, to the same random numbers.
use crate::city::golems::AVATAR;
use crate::config::Config;
use crate::world::{Pos, World};
use serde::Deserialize;

#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(default)]
pub struct Settings {
    /// How many strays turn up, in percent of the usual. With none, those already about start no camps either.
    pub camps: i64,
    /// How often cities find a reason to fight, in percent of the usual. With none, wars being prepared are called off.
    pub wars: i64,
    /// Whether they shape giants, and avatars. Those that are there stay.
    pub giants: bool,
    pub avatars: bool,
    /// No new camps while this many are alive, if that is fewer than the balance says.
    pub most_camps: usize,
    /// No strays or new camps farther than this from the middle of the map, to each side.
    pub reach: i64,
    /// How many of the seeps are open, in percent. With none, strays turn up anywhere, as they did before there were seeps.
    pub seeps: i64,
    /// How often the Legion comes up, in percent of the usual. With none, parties on their way turn back.
    pub kiln_parties: i64,
    /// How many of the bosses below a player has beaten. The Legion does not come up before the first. Five is all of
    /// them, the King too: his fire is out, and the Legion's with it.
    pub acts: i64,
}

impl Default for Settings {
    fn default() -> Self {
        Settings { camps: 100, wars: 100, giants: true, avatars: true, most_camps: usize::MAX, reach: i64::MAX, seeps: 100, kiln_parties: 100, acts: 0 }
    }
}

impl Settings {
    /// The same, with nothing that makes no sense.
    pub(crate) fn checked(self) -> Self {
        Settings { camps: self.camps.clamp(0, 1000), wars: self.wars.clamp(0, 1000), reach: self.reach.max(1), seeps: self.seeps.clamp(0, 100), kiln_parties: self.kiln_parties.clamp(0, 1000), acts: self.acts.clamp(0, 5), ..self }
    }
    pub fn peaceful(&self) -> bool {
        self.wars == 0
    }
    /// The King below is broken. No more of the Legion come up, and the soft clay below grows back and leaks up.
    pub fn ended(&self) -> bool {
        self.acts >= 5
    }
    /// Looking for a reason more often is not enough, as few would find anybody they dare to go for. Fierce ones
    /// rest half as long, dare to fight more of the others and talk less about peace.
    fn fierce(&self) -> bool {
        self.wars > 100
    }
    pub(crate) fn rest(&self, ticks: u64) -> u64 {
        if self.fierce() { ticks / 2 } else { ticks }
    }
    /// How much of the other side's strength they want to have.
    pub(crate) fn courage(&self, percent: i64) -> i64 {
        if self.fierce() { percent * 3 / 4 } else { percent }
    }
    pub(crate) fn talks(&self, percent: i64) -> i64 {
        if self.fierce() { percent / 3 } else { percent }
    }
    /// The chance in percent that strays fight, or that somebody robs a caravan or an outpost. Never more than usual:
    /// hardly any strays would live to start a camp, and there would be fewer wars in the end.
    pub(crate) fn fight(&self, percent: i64) -> i64 {
        percent * self.wars.min(100) / 100
    }
    pub(crate) fn shapes(&self, kind: usize) -> bool {
        if kind == AVATAR { self.avatars } else { self.giants }
    }
    pub(crate) fn room_for_camp(&self, cfg: &Config, living: usize, pos: Pos) -> bool {
        let mid = cfg.world.size / 2;
        self.camps > 0 && living < self.most_camps.min(cfg.world.max_camps) && (pos.0 - mid).abs().max((pos.1 - mid).abs()) <= self.reach
    }
}

impl World {
    pub(crate) fn set(&mut self, settings: Settings) {
        self.map.cfg.settings = settings.checked();
    }
}
