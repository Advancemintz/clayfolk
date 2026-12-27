//! The bridge Java calls. Kept tiny: all unsafe code lives here.
//!
//! The simulation runs on its own thread. Java asks for one more tick and
//! carries on at once, so a slow city can never hold up the game. A panic in
//! the simulation is caught and reported as a failure, not a crash.
use clay_core::{Config, World};
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU64, Ordering::*};
use std::sync::{Arc, Condvar, Mutex};
use std::thread::JoinHandle;

/// Raised whenever a function or the status layout changes.
const VERSION: u32 = 1;
/// tick, requested tick, living cities, people, strays, events, clay error.
const STATUS_LEN: usize = 7;
/// Most ticks done before publishing, so stopping stays quick when behind.
const CHUNK: u64 = 200;

#[derive(Default)]
struct Shared {
    wanted: AtomicU64,
    status: [AtomicI64; STATUS_LEN],
    failed: AtomicBool,
    stop: AtomicBool,
    lock: Mutex<()>,
    wake: Condvar,
}

pub struct Handle {
    shared: Arc<Shared>,
    worker: Option<JoinHandle<()>>,
}

impl Handle {
    fn start(world: World) -> std::io::Result<Self> {
        let shared = Arc::new(Shared::default());
        publish(&shared, &world);
        let s = shared.clone();
        let worker = std::thread::Builder::new().name("clayfolk".into()).spawn(move || {
            if catch_unwind(AssertUnwindSafe(|| work(&s, world))).is_err() {
                s.failed.store(true, Release);
            }
        })?;
        Ok(Handle { shared, worker: Some(worker) })
    }

    /// Asks for one more tick. False once the simulation has failed.
    fn tick(&self) -> bool {
        if self.shared.failed.load(Acquire) {
            return false;
        }
        self.shared.wanted.fetch_add(1, Release);
        // Taking the lock stops a wake-up slipping past a worker about to wait.
        drop(self.shared.lock.lock());
        self.shared.wake.notify_one();
        true
    }
}

impl Drop for Handle {
    fn drop(&mut self) {
        self.shared.stop.store(true, Release);
        drop(self.shared.lock.lock());
        self.shared.wake.notify_one();
        if let Some(w) = self.worker.take() {
            let _ = w.join();
        }
    }
}

fn work(s: &Shared, mut world: World) {
    loop {
        let wanted = {
            let mut guard = s.lock.lock().unwrap();
            while s.wanted.load(Acquire) <= world.now && !s.stop.load(Acquire) {
                guard = s.wake.wait(guard).unwrap();
            }
            s.wanted.load(Acquire)
        };
        if s.stop.load(Acquire) {
            return;
        }
        world.run_until(wanted.min(world.now + CHUNK));
        publish(s, &world);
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

/// Starts a world. Returns null on failure and writes the reason, as
/// zero-terminated UTF-8, into `error`.
///
/// # Safety
/// `config` must point to `config_len` readable bytes and `error` to
/// `error_len` writable bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn clay_create(
    config: *const u8, config_len: u64, seed: u64, threads: u32, error: *mut u8, error_len: u64,
) -> *mut Handle {
    let made = catch_unwind(AssertUnwindSafe(|| {
        // SAFETY: promised by the caller.
        let bytes = unsafe { std::slice::from_raw_parts(config, config_len as usize) };
        let text = std::str::from_utf8(bytes).map_err(|e| e.to_string())?;
        let mut cfg = Config::parse(text)?;
        cfg.world.window_ticks = 1;
        Handle::start(World::new(cfg, seed, threads.clamp(1, 64) as usize)).map_err(|e| e.to_string())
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

/// Asks for one more tick and returns at once. 1 if accepted, 0 if the
/// simulation has failed.
///
/// # Safety
/// `h` must come from `clay_create` and not have been destroyed.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn clay_tick(h: *const Handle) -> i32 {
    // SAFETY: promised by the caller.
    unsafe { h.as_ref() }.is_some_and(Handle::tick) as i32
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
            assert!(h.tick());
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
        h.tick();
        wait(|| h.shared.failed.load(Acquire));
        assert!(!h.tick());
    }

    #[test]
    fn bad_config_gives_a_reason() {
        let mut err = [1u8; 200];
        let text = b"nonsense";
        let h = unsafe { clay_create(text.as_ptr(), text.len() as u64, 1, 1, err.as_mut_ptr(), 200) };
        assert!(h.is_null());
        assert!(err.iter().position(|&b| b == 0).unwrap() > 5);
    }
}
