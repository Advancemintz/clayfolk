//! People called away from their work at home for a moment, to help in the world:
//! they pass pots of water along to a fire. They only stand there as far as this
//! core knows. The game calls again and again for as long as it needs them.
use super::*;

/// `target` for someone at rest who was called. After those who carry something big.
pub(super) const CALLED: u32 = (tools::MAKE - tools::TOOLS - gear::GEAR + 1) as u32;

impl City {
    pub(super) fn is_called(&self, i: usize) -> bool {
        self.soldiers.job[i] == Job::Rest && self.soldiers.target[i] == CALLED
    }

    /// Those who came before stay until `until`, and others join them if there are fewer than `count`.
    pub(crate) fn call_up(&mut self, count: usize, until: u64) {
        let mut here = 0;
        let mut free = Vec::new();
        for i in 0..self.soldiers.job.len() {
            if self.is_called(i) {
                here += 1;
                // The event that ends it is put off when it comes, see `stays`.
                self.soldiers.until[i] = self.soldiers.until[i].max(until);
            } else if self.is_near(i) {
                free.push(i);
            }
        }
        free.sort_by_key(|&i| self.soldiers.job[i] != Job::Rest);
        for i in free.into_iter().take(count.saturating_sub(here)) {
            self.cancel_job(i);
            self.set_job(i, Job::Rest);
            self.soldiers.target[i] = CALLED;
            self.soldiers.load[i] = 0;
            self.wake(i, until);
        }
    }

    /// At home, with nothing that others wait for.
    fn is_near(&self, i: usize) -> bool {
        match self.soldiers.job[i] {
            Job::Rest | Job::Renew => true,
            // Not those who build an outpost, went for wood and stone, or are down the mine.
            Job::Build => self.soldiers.target[i] as usize >= self.holdings.len() && gear::errand(self.soldiers.target[i] as usize).is_none()
                && !matches!(mine::work_at(self.soldiers.target[i] as usize), Some(mine::Work::Down)),
            _ => false,
        }
    }

    /// True if this one was called again in the meantime, and is not done yet.
    pub(super) fn stays(&mut self, i: usize) -> bool {
        if !self.is_called(i) {
            return false;
        }
        let until = self.soldiers.until[i];
        if until > self.now {
            self.at(until, Kind::Soldier { i: i as u32, generation: self.soldiers.generation[i] });
            return true;
        }
        self.soldiers.target[i] = u32::MAX;
        false
    }
}
