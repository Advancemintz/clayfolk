//! The bridge Java calls. Kept tiny: all unsafe code lives here.
//!
//! The simulation runs on its own thread. Java asks for one more tick and
//! carries on at once, so a slow city can never hold up the game. A panic in
//! the simulation is caught and reported as a failure, not a crash.
use clay_core::game::{Act, Ask};
use clay_core::world::Land;
use clay_core::{Config, World};
use serde::Deserialize;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU64, Ordering::*};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;

/// Raised whenever a function or the status layout changes.
const VERSION: u32 = 2;
/// tick, requested tick, living cities, people, strays, events, clay error.
const STATUS_LEN: usize = 7;
/// Most ticks done before publishing, so stopping stays quick when behind.
const CHUNK: u64 = 200;

/// How often the idle worker looks for new ticks. It looks rather than being
/// woken because waking a thread can cost the game some 4 ms on a full
/// processor: the system may run something else first.
const LOOK: std::time::Duration = std::time::Duration::from_millis(5);

/// Kinds of `clay_call`.
const ACT: u32 = 1;
const VIEW: u32 = 2;
const SAVE: u32 = 3;

#[derive(Default)]
struct Shared {
    wanted: AtomicU64,
    status: [AtomicI64; STATUS_LEN],
    failed: AtomicBool,
    stop: AtomicBool,
    /// Held only while a few ticks run, so reading it is quick.
    world: Mutex<Option<World>>,
    /// Waiting to be applied before the next tick.
    acts: Mutex<Vec<Act>>,
}

impl Shared {
    fn apply(&self, w: &mut World) {
        let acts = std::mem::take(&mut *self.acts.lock().unwrap());
        acts.into_iter().for_each(|a| w.act(a));
    }
}

pub struct Handle {
    shared: Arc<Shared>,
    worker: Option<JoinHandle<()>>,
    /// The last answer, kept until the next call so Java can copy it.
    answer: Vec<u8>,
}

/// How to start: all JSON, apart from a saved world.
#[derive(Deserialize)]
struct Start {
    seed: u64,
    threads: usize,
    /// Dry cells as '1' and wet ones as '0', row by row. Empty for all dry.
    land: String,
    /// The world below, which has numbers of its own in the balance file.
    #[serde(default)]
    below: bool,
}

impl Handle {
    fn start(world: World) -> std::io::Result<Self> {
        let shared = Arc::new(Shared::default());
        publish(&shared, &world);
        shared.wanted.store(world.now, Release);
        *shared.world.lock().unwrap() = Some(world);
        let s = shared.clone();
        let worker = std::thread::Builder::new().name("clayfolk".into()).spawn(move || {
            if catch_unwind(AssertUnwindSafe(|| work(&s))).is_err() {
                s.failed.store(true, Release);
            }
        })?;
        Ok(Handle { shared, worker: Some(worker), answer: Vec::new() })
    }

    /// Handles one question from the game. `None` means busy, try again.
    fn call(&mut self, kind: u32, text: &[u8]) -> Result<Option<Vec<u8>>, String> {
        let bad = |e: serde_json::Error| e.to_string();
        if self.shared.failed.load(Acquire) {
            return Err("the simulation has stopped".into());
        }
        if kind == ACT {
            let mut acts: Vec<Act> = serde_json::from_slice(text).map_err(bad)?;
            self.shared.acts.lock().map_err(|e| e.to_string())?.append(&mut acts);
            return Ok(Some(Vec::new()));
        }
        // Saving must not be skipped, but looking can wait for the next tick.
        let mut guard = if kind == SAVE {
            self.shared.world.lock().map_err(|e| e.to_string())?
        } else {
            match self.shared.world.try_lock() {
                Ok(g) => g,
                Err(std::sync::TryLockError::WouldBlock) => return Ok(None),
                Err(e) => return Err(e.to_string()),
            }
        };
        let world = guard.as_mut().ok_or("the simulation has stopped")?;
        self.shared.apply(world);
        match kind {
            VIEW => {
                let ask: Ask = serde_json::from_slice(text).map_err(bad)?;
                serde_json::to_vec(&world.view(&ask)).map(Some).map_err(bad)
            }
            SAVE => world.save().map(Some),
            _ => Err(format!("unknown call {kind}")),
        }
    }

    /// Asks for more ticks. False once the simulation has failed.
    fn tick(&self, n: u64) -> bool {
        if self.shared.failed.load(Acquire) {
            return false;
        }
        self.shared.wanted.fetch_add(n, Release);
        true
    }
}

impl Drop for Handle {
    fn drop(&mut self) {
        self.shared.stop.store(true, Release);
        if let Some(w) = self.worker.take() {
            w.thread().unpark();
            let _ = w.join();
        }
    }
}

fn work(s: &Shared) {
    let mut done = s.status[0].load(Acquire) as u64;
    loop {
        while s.wanted.load(Acquire) <= done && !s.stop.load(Acquire) {
            std::thread::park_timeout(LOOK);
        }
        let wanted = s.wanted.load(Acquire);
        if s.stop.load(Acquire) {
            return;
        }
        {
            let mut guard = s.world.lock().unwrap();
            let world = guard.as_mut().unwrap();
            s.apply(world);
            world.run_until(wanted.min(world.now + CHUNK));
            done = world.now;
            publish(s, world);
        }
        if done < wanted {
            std::thread::yield_now(); // let the game look in while catching up
        }
    }
}

fn publish(s: &Shared, w: &World) {
    let values = [
        w.now as i64,
        0, // filled in when read
        w.cities.iter().filter(|c| c.collapsed_at.is_none()).count() as i64,
        w.population(),
        w.strays.bands.iter().map(|b| b.members).sum(),
        w.events as i64,
        // Checking every piece of clay is slow, so only once a day.
        if w.now.is_multiple_of(24_000) { w.ledger().implied_start() - w.starting_clay() } else { s.status[6].load(Relaxed) },
    ];
    // The tick goes last, so whoever sees it also sees the numbers behind it.
    for (slot, v) in s.status.iter().zip(values).rev() {
        slot.store(v, Release);
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn clay_version() -> u32 {
    VERSION
}

/// SAFETY: the caller promises `p` points to `len` readable bytes, or `len` is 0.
unsafe fn bytes<'a>(p: *const u8, len: u64) -> &'a [u8] {
    if len == 0 { &[] } else { unsafe { std::slice::from_raw_parts(p, len as usize) } }
}

fn create(config: &[u8], start: &[u8], saved: &[u8]) -> Result<Handle, String> {
    let text = std::str::from_utf8(config).map_err(|e| e.to_string())?;
    let start: Start = serde_json::from_slice(start).map_err(|e| e.to_string())?;
    let mut cfg = if start.below { Config::parse_below(text)? } else { Config::parse(text)? };
    cfg.world.window_ticks = 1;
    let threads = start.threads.clamp(1, 64);
    let mut world = if saved.is_empty() {
        let dry: Vec<bool> = start.land.bytes().map(|b| b == b'1').collect();
        let side = dry.len().isqrt();
        let land = (side > 0 && side * side == dry.len()).then_some(Land { side: side as i64, dry });
        World::on_land(cfg, start.seed, threads, land)
    } else {
        World::load(cfg, saved, threads)?
    };
    world.news = Some(Vec::new());
    Handle::start(world).map_err(|e| e.to_string())
}

/// Starts a world, or carries on a saved one if `saved_len` is not 0. Returns
/// null on failure and writes the reason, as zero-terminated UTF-8, into `error`.
///
/// # Safety
/// Each pointer must have as many readable bytes as the length after it, and
/// `error` must have `error_len` writable bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn clay_create(
    config: *const u8, config_len: u64, start: *const u8, start_len: u64, saved: *const u8, saved_len: u64,
    error: *mut u8, error_len: u64,
) -> *mut Handle {
    let made = catch_unwind(AssertUnwindSafe(|| {
        // SAFETY: promised by the caller.
        let (c, s, w) = unsafe { (bytes(config, config_len), bytes(start, start_len), bytes(saved, saved_len)) };
        create(c, s, w)
    }));
    let reason = match made {
        Ok(Ok(h)) => return Box::into_raw(Box::new(h)),
        Ok(Err(e)) => e,
        Err(_) => "the simulation crashed while starting".into(),
    };
    if !error.is_null() && error_len > 0 {
        let n = reason.len().min(error_len as usize - 1);
        // SAFETY: n + 1 bytes fit in the caller's buffer.
        unsafe {
            std::ptr::copy_nonoverlapping(reason.as_ptr(), error, n);
            *error.add(n) = 0;
        }
    }
    std::ptr::null_mut()
}

/// Sends JSON and gets JSON back. Returns the answer's length and points `out`
/// at it, which stays valid until the next call. -1 means busy, -2 an error,
/// with the reason as the answer in `out` and its length in `out_len`.
///
/// # Safety
/// As `clay_tick`, `text` must have `len` readable bytes, and `out` and
/// `out_len` must be writable. Only one thread may call this at a time.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn clay_call(
    h: *mut Handle, kind: u32, text: *const u8, len: u64, out: *mut *const u8, out_len: *mut u64,
) -> i32 {
    // SAFETY: promised by the caller.
    let (Some(h), text) = (unsafe { h.as_mut() }, unsafe { bytes(text, len) }) else { return -2 };
    let result = catch_unwind(AssertUnwindSafe(|| h.call(kind, text)));
    let code = match result {
        Ok(Ok(Some(answer))) => {
            h.answer = answer;
            0
        }
        Ok(Ok(None)) => return -1,
        Ok(Err(e)) => {
            h.answer = e.into_bytes();
            -2
        }
        Err(_) => {
            h.shared.failed.store(true, Release);
            h.answer = b"the simulation crashed".to_vec();
            -2
        }
    };
    // SAFETY: promised by the caller.
    unsafe {
        *out = h.answer.as_ptr();
        *out_len = h.answer.len() as u64;
    }
    code
}

/// Asks for `n` more ticks and returns at once. 1 if accepted, 0 if the
/// simulation has failed.
///
/// # Safety
/// `h` must come from `clay_create` and not have been destroyed.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn clay_tick(h: *const Handle, n: u32) -> i32 {
    // SAFETY: promised by the caller.
    unsafe { h.as_ref() }.is_some_and(|h| h.tick(n as u64)) as i32
}

/// Copies the latest status into `out`. Returns how many values were written.
///
/// # Safety
/// As `clay_tick`, and `out` must have room for `len` values.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn clay_status(h: *const Handle, out: *mut i64, len: u32) -> i32 {
    // SAFETY: promised by the caller.
    let Some(h) = (unsafe { h.as_ref() }) else { return 0 };
    if out.is_null() {
        return 0;
    }
    let n = STATUS_LEN.min(len as usize);
    for i in 0..n {
        let v = if i == 1 { h.shared.wanted.load(Relaxed) as i64 } else { h.shared.status[i].load(Acquire) };
        // SAFETY: i is below len.
        unsafe { out.add(i).write(v) };
    }
    n as i32
}

/// Stops the simulation and frees it.
///
/// # Safety
/// `h` must come from `clay_create`, and must not be used again.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn clay_destroy(h: *mut Handle) {
    if !h.is_null() {
        // SAFETY: promised by the caller.
        let h = unsafe { Box::from_raw(h) };
        let _ = catch_unwind(AssertUnwindSafe(|| drop(h)));
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{Duration, Instant};

    const BALANCE: &str = include_str!("../../../config/balance.toml");

    fn world() -> World {
        let mut cfg = Config::parse(BALANCE).unwrap();
        cfg.world.window_ticks = 1;
        World::new(cfg, 1, 1)
    }
    fn wait(what: impl Fn() -> bool) {
        let t = Instant::now();
        while !what() {
            assert!(t.elapsed() < Duration::from_secs(20), "timed out");
            std::thread::sleep(Duration::from_millis(1));
        }
    }

    #[test]
    fn background_run_matches_a_direct_run() {
        let h = Handle::start(world()).unwrap();
        for _ in 0..48_000 {
            assert!(h.tick(1));
        }
        wait(|| h.shared.status[0].load(Acquire) == 48_000);
        let mut w = world();
        w.run_until(48_000);
        wait(|| h.shared.status[5].load(Acquire) == w.events as i64);
        assert_eq!(h.shared.status[3].load(Acquire), w.population());
        assert_eq!(h.shared.status[6].load(Acquire), 0);
    }

    #[test]
    fn a_crash_inside_is_reported_not_spread() {
        let mut w = world();
        w.cities.clear(); // strays that try to join will now hit a missing city
        w.map.deposits.clear();
        w.map.cfg.strays.step_ticks = 0; // and this makes the first step divide by zero
        let h = Handle::start(w).unwrap();
        h.tick(1);
        wait(|| h.shared.failed.load(Acquire));
        assert!(!h.tick(1));
    }

    fn view(h: &mut Handle, city: u32) -> serde_json::Value {
        let ask = format!(r#"{{"cities":[{city}],"spots":[],"range":1}}"#);
        loop {
            if let Some(v) = h.call(VIEW, ask.as_bytes()).unwrap() {
                return serde_json::from_slice(&v).unwrap();
            }
        }
    }

    #[test]
    fn a_saved_world_carries_on_exactly() {
        let start = format!(r#"{{"seed":5,"threads":1,"land":"{}"}}"#, "01".repeat(128));
        let mut h = create(BALANCE.as_bytes(), start.as_bytes(), &[]).unwrap();
        h.tick(50_000);
        wait(|| h.shared.status[0].load(Acquire) == 50_000);
        let act = r#"[{"act":"deed","city":0,"player":"p","deed":"gift","weight":3},{"act":"give","city":0,"pieces":640}]"#;
        h.call(ACT, act.as_bytes()).unwrap();
        let before = view(&mut h, 0);
        assert_eq!(before["cities"][0]["relations"][0]["trust"], 10);
        let saved = h.call(SAVE, &[]).unwrap().unwrap();
        let mut again = create(BALANCE.as_bytes(), start.as_bytes(), &saved).unwrap();
        for x in [&h, &again] {
            x.tick(50_000);
        }
        for x in [&h, &again] {
            wait(|| x.shared.status[0].load(Acquire) == 100_000);
        }
        assert_eq!(h.call(SAVE, &[]).unwrap(), again.call(SAVE, &[]).unwrap());
    }

    #[test]
    fn bad_calls_give_a_reason() {
        let mut h = Handle::start(world()).unwrap();
        assert!(h.call(ACT, b"[{}]").is_err());
        assert!(h.call(99, b"").is_err());
        assert!(create(BALANCE.as_bytes(), br#"{"seed":5,"threads":1,"land":""}"#, b"junk").is_err());
    }

    #[test]
    fn bad_config_gives_a_reason() {
        let mut err = [1u8; 200];
        let text = b"nonsense";
        let none = std::ptr::null();
        let h = unsafe { clay_create(text.as_ptr(), text.len() as u64, none, 0, none, 0, err.as_mut_ptr(), 200) };
        assert!(h.is_null());
        assert!(err.iter().position(|&b| b == 0).unwrap() > 5);
    }

    /// Not a check but a measurement: how long the game's thread spends asking for a tick.
    #[test]
    #[ignore = "a measurement: run with --ignored --nocapture on a busy or narrow machine"]
    fn how_long_a_tick_request_takes() {
        let start = r#"{"seed":5,"threads":2,"land":""}"#;
        let h = create(BALANCE.as_bytes(), start.as_bytes(), &[]).unwrap();
        let (mut asking, mut playing) = (Vec::new(), Vec::new());
        for _ in 0..4000 {
            let began = std::time::Instant::now();
            h.tick(20);
            asking.push(began.elapsed().as_micros());
            // The rest of a game tick, to see that the wait has not just moved there.
            let mut spins = 0u64;
            let began = std::time::Instant::now();
            while spins < 400_000 {
                spins = std::hint::black_box(spins + 1);
            }
            playing.push(began.elapsed().as_micros());
            std::thread::sleep(std::time::Duration::from_millis(4));
        }
        for (what, mut t) in [("asking", asking), ("playing on", playing)] {
            t.sort_unstable();
            let slow = t.iter().filter(|&&x| x > 1000).count();
            println!("{what}, microseconds: median {}, 99% {}, slowest {}, over 1 ms: {slow} of 4000", t[2000], t[3960], t[3999]);
        }
    }
}
