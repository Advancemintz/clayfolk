//! Letters, and who carries them.
//!
//! Now and then a city sends one runner to a friend with something worth
//! knowing: clay that nobody has claimed, or a rival to look out for. A city
//! that trusts a player may hand them such a letter instead, or an offer of
//! peace for a rival. Then it is up to them. The city keeps a note of every
//! letter that is not in its own people's hands, so none can be delivered
//! twice or made up, and it holds a lost one against whoever had it.
//!
//! A rival who takes an offer of peace gives the player an answer to carry
//! home. If that never arrives, the truce comes to nothing.
use super::trade::Walk;
use super::*;
use crate::config::LetterCfg;
use crate::opinion::Deed;

/// What a letter has to say.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "about", rename_all = "snake_case")]
pub enum Topic {
    /// Nobody works this deposit yet.
    Clay { dep: u32, x: i64, z: i64 },
    /// We have quarrelled with them.
    Rival { with: u32 },
    /// Shall we stop fighting?
    Peace,
    /// Yes, until then.
    Agreed { until: u64 },
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Letter {
    /// Counted by the city that wrote it.
    pub id: u32,
    pub from: u32,
    pub to: u32,
    #[serde(flatten)]
    pub topic: Topic,
}

/// One that a player has, or that lies about somewhere.
#[derive(Clone, Debug, Serialize, Deserialize)]
struct Loose {
    letter: Letter,
    /// Whoever it was given to. Empty if it was taken from a runner.
    player: Option<String>,
    /// Nobody waits for it any longer than this.
    due: u64,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Runner {
    pub trip: Walk,
    pub letter: Letter,
    /// Whether it has been handed over.
    pub told: bool,
}

/// All that a city needs to remember about letters.
#[derive(Clone, Default, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Post {
    written: u32,
    pub runner: Option<Runner>,
    loose: Vec<Loose>,
    run_after: u64,
    hand_after: u64,
}

/// Whom a city would write to, and what. `peace` if it may ask a rival for a
/// truce, which its own people do as envoys.
pub(crate) fn subject(world: &crate::World, from: u32, peace: bool) -> Option<(u32, Topic)> {
    let (cities, l, now) = (&world.cities, &world.map.cfg.letters, world.now);
    let a = &cities[from as usize];
    let near = |b: &City| distance(a.pos, b.pos) <= l.reach;
    if peace && let Some(b) = a.wants_peace(&world.map.cfg).map(|b| &cities[b as usize])
        && b.collapsed_at.is_none() && !b.marching && !a.friends_with(b) && near(b)
    {
        return Some((b.id, Topic::Peace));
    }
    let mut friends: Vec<&City> = cities.iter().filter(|b| trade::partners(a, b, now) && near(b)).collect();
    friends.sort_by_key(|b| (distance(a.pos, b.pos), b.id));
    friends.iter().find_map(|b| about(world, a, b).map(|t| (b.id, t)))
}

/// Something that one city knows and the other does not.
fn about(world: &crate::World, a: &City, b: &City) -> Option<Topic> {
    let l = &world.map.cfg.letters;
    let clay = a.known.iter().filter(|k| {
        let (left, owner) = world.deposit_left(k.dep);
        left > 0 && owner.is_none() && distance(b.pos, world.map.deposits[k.dep as usize].pos) <= l.clay_reach && !b.known.iter().any(|o| o.dep == k.dep)
    }).min_by_key(|k| (distance(b.pos, world.map.deposits[k.dep as usize].pos), k.dep));
    if let Some(k) = clay {
        let (x, z) = world.map.deposits[k.dep as usize].pos;
        return Some(Topic::Clay { dep: k.dep, x, z });
    }
    let with = a.last_quarrel()?;
    let rival = &world.cities[with as usize];
    (rival.collapsed_at.is_none() && !rival.friends_with(b) && !b.has_dealings(with) && !b.warned_of(with)).then_some(Topic::Rival { with })
}

/// For trying things out: something to write to them, whether or not it is news.
pub(crate) fn anything(world: &crate::World, from: u32, to: u32) -> Topic {
    let (a, b) = (&world.cities[from as usize], &world.cities[to as usize]);
    if !a.friends_with(b) && !a.truce_with(to, world.now) {
        return Topic::Peace;
    }
    about(world, a, b).unwrap_or_else(|| {
        let other = world.cities.iter().filter(|c| c.collapsed_at.is_none() && !c.friends_with(b)).min_by_key(|c| (distance(c.pos, a.pos), c.id));
        Topic::Rival { with: other.map_or(from, |c| c.id) }
    })
}

impl City {
    pub fn post(&self) -> &Post {
        &self.post
    }

    fn compose(&mut self, to: u32, topic: Topic) -> Letter {
        self.post.written += 1;
        Letter { id: self.post.written, from: self.id, to, topic }
    }

    /// Once a day: gives up on lost letters, and may send a runner.
    pub(super) fn post_day(&mut self, cfg: &Config) {
        let (l, now) = (&cfg.letters, self.now);
        let (lost, still) = std::mem::take(&mut self.post.loose).into_iter().partition(|x: &Loose| x.due <= now);
        self.post.loose = still;
        for x in lost {
            if let Topic::Agreed { until } = x.letter.topic {
                self.forget_truce(x.letter.to, until);
            }
            if let Some(p) = x.player {
                self.judge(cfg, now, &p, Deed::Steal, l.lost_weight);
                self.news.push(News::Lost { city: self.id, player: p });
            }
        }
        if !self.marching && self.away == 0 && self.at_hand() >= l.min_people && self.post.runner.is_none() && self.post.run_after <= now && self.rng.percent(l.run_percent) {
            self.send(Msg::Write);
        }
    }

    // ---- Runners ----

    pub(super) fn run_out(&mut self, cfg: &Config, to: u32, end: Pos, topic: Topic) {
        if self.marching || self.collapsed_at.is_some() || self.post.runner.is_some() || self.at_hand() < 2 {
            return;
        }
        self.post.run_after = self.now + cfg.letters.wait_days * cfg.world.day_ticks;
        let walk = (distance(self.pos, end) * cfg.work.ticks_per_block).max(1) as u64;
        let trip = self.walk_out(Job::Run, 1, to, end, walk, cfg.letters.stay_ticks);
        if trip.party.is_empty() {
            return;
        }
        self.at(trip.left + walk, Kind::Runner { left: trip.left });
        self.at(trip.home_at(), Kind::Runner { left: trip.left });
        self.see_home(&trip);
        let letter = self.compose(to, topic);
        self.totals.letters += 1;
        self.news.push(News::Runner { city: self.id, to });
        self.post.runner = Some(Runner { trip, letter, told: false });
    }

    /// The runner has got there, or home.
    pub(super) fn runner_due(&mut self, left: u64) {
        let Some(mut r) = self.post.runner.take_if(|r| r.trip.left == left) else { return };
        if self.still(&r.trip, Job::Run).is_empty() || self.now >= r.trip.home_at() {
            return;
        }
        self.send_at(self.now, r.letter.to, Kind::Letter(r.letter));
        self.gossip(r.letter.to);
        r.told = true;
        self.post.runner = Some(r);
    }

    /// A runner is about to be killed or carried off by a player, who has the letter then.
    pub(crate) fn drop_letter(&mut self, cfg: &Config, i: u32, generation: u32) {
        if self.post.runner.as_ref().is_some_and(|r| r.trip.party.contains(&(i, generation))) && self.has(i, generation) {
            let r = self.post.runner.take().unwrap();
            if !r.told {
                self.let_go(cfg, r.letter, None);
            }
        }
    }

    fn let_go(&mut self, cfg: &Config, letter: Letter, player: Option<String>) {
        let due = self.now + cfg.letters.carry_days * cfg.world.day_ticks;
        self.post.loose.push(Loose { letter, player, due });
    }

    /// The city moves away. The runner comes along, with the letter if it is still there.
    pub(super) fn call_runner(&mut self) {
        self.post.runner = None;
    }

    // ---- Letters in the hands of players ----

    /// Whether this city would trust that player with a letter now.
    pub(crate) fn entrusts(&self, l: &LetterCfg, player: &str) -> bool {
        !self.marching && self.post.hand_after <= self.now && !self.post.loose.iter().any(|x| x.player.as_deref() == Some(player))
            && self.relations.iter().any(|r| r.player == player && r.trust >= l.trust && r.alarm_until <= self.now && !r.hostile())
    }

    pub(crate) fn entrust(&mut self, cfg: &Config, player: &str, to: u32, topic: Topic) {
        self.post.hand_after = self.now + cfg.letters.hand_days * cfg.world.day_ticks;
        let letter = self.compose(to, topic);
        self.let_go(cfg, letter, Some(player.into()));
        self.news.push(News::Entrusted { city: self.id, player: player.into(), letter });
    }

    /// Whether a letter by that number is out, and belongs there or here.
    pub(crate) fn awaits(&self, id: u32, at: u32) -> bool {
        self.post.loose.iter().any(|x| x.letter.id == id && (x.letter.to == at || self.id == at))
    }

    /// It is back unread by those it was for. An agreement comes to nothing then.
    pub(crate) fn take_back(&mut self, l: Letter) {
        if let Topic::Agreed { until } = l.topic {
            self.forget_truce(l.to, until);
        }
    }

    /// Takes a letter off the list, once. Nothing if it was never on it.
    pub(crate) fn collect(&mut self, id: u32) -> Option<Letter> {
        let i = self.post.loose.iter().position(|x| x.letter.id == id)?;
        Some(self.post.loose.swap_remove(i).letter)
    }

    /// Whoever it was meant for reads it. `player` brought it, if anyone, and
    /// may have opened it on the way.
    pub(crate) fn read(&mut self, cfg: &Config, l: Letter, player: Option<&str>, opened: bool) {
        if self.collapsed_at.is_some() || self.pop == 0 {
            return;
        }
        match l.topic {
            Topic::Clay { dep, .. } => {
                if !self.known.iter().any(|k| k.dep == dep) && !self.holdings.iter().any(|h| h.active && h.dep == dep) {
                    self.learn(dep);
                }
            }
            Topic::Rival { with } if with != self.id => self.warn(cfg, l.from, with),
            Topic::Rival { .. } => {}
            Topic::Peace => {
                let sure = if opened { cfg.letters.opened_percent } else { 100 };
                if self.takes_peace(cfg, l.from, sure, 0) {
                    let until = self.now + (cfg.diplomacy.truce_days + cfg.letters.carry_days) * cfg.world.day_ticks;
                    self.agree(l.from, until);
                    if let Some(p) = player {
                        let answer = self.compose(l.from, Topic::Agreed { until });
                        self.let_go(cfg, answer, Some(p.into()));
                        self.news.push(News::Entrusted { city: self.id, player: p.into(), letter: answer });
                    }
                } else {
                    self.news.push(News::Refused { city: self.id, from: l.from });
                }
            }
            Topic::Agreed { until } => {
                if until > self.now {
                    self.agree(l.from, until);
                }
            }
        }
        self.totals.letters_read += 1;
        self.news.push(News::Letter { city: self.id, player: player.map(Into::into), opened, letter: l });
    }

    pub(super) fn feed_post(&self, add: &mut impl FnMut(i64)) {
        let p = &self.post;
        for v in [p.written as u64, p.run_after, p.hand_after, p.loose.len() as u64] {
            add(v as i64);
        }
        for x in &p.loose {
            add(x.letter.id as i64);
            add(x.due as i64);
        }
        if let Some(r) = &p.runner {
            for v in [r.letter.id as u64, r.letter.to as u64, r.trip.left, r.trip.walk, r.told as u64] {
                add(v as i64);
            }
        }
    }
}
