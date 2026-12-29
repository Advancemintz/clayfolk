//! Runs the city core without Minecraft, to test balance and speed.
use clay_core::{Config, World, city::{STAGES, wonder::Marvel}};
use std::time::Instant;

const HELP: &str = "clay-sim [--seed N] [--seeds COUNT] [--days N] [--threads N] [--config FILE] [--below] [--stress]

  --seed N      first world seed (default 1)
  --seeds N     run N worlds and print one line each
  --days N      in-game days (default 200)
  --threads N   worker threads (default: all cores)
  --config F    balance file (default config/balance.toml)
  --camps N     as if the world was set to this many percent of new camps
  --wars N      the same for wars: 0 is peaceful, 300 fierce
  --acts N      as if a player had beaten this many bosses below, from 0 to 5: the Legion comes up from the first on,
                and with the fifth, the King, it stays below and clay comes back near seeps
  --great       with --seeds, how many cities grow great, and when
  --below       the world below, with the numbers that [below] in the balance file lays over the others
  --stress      time 5,000 and 10,000 active soldiers instead";

struct Args { seed: u64, seeds: u64, days: u64, threads: usize, config: String, stress: bool, great: bool, below: bool, camps: i64, wars: i64, acts: i64 }

fn args() -> Result<Args, String> {
    let cores = std::thread::available_parallelism().map_or(1, |n| n.get());
    let mut a = Args { seed: 1, seeds: 1, days: 200, threads: cores, config: "config/balance.toml".into(), stress: false, great: false, below: false, camps: 100, wars: 100, acts: 0 };
    let mut it = std::env::args().skip(1);
    while let Some(k) = it.next() {
        if k == "--stress" { a.stress = true; continue; }
        if k == "--great" { a.great = true; continue; }
        if k == "--below" { a.below = true; continue; }
        if k == "--help" || k == "-h" { println!("{HELP}"); std::process::exit(0); }
        let v = it.next().ok_or(format!("{k} needs a value\n\n{HELP}"))?;
        let n = || v.parse::<u64>().map_err(|_| format!("{k} needs a number, not {v}"));
        match k.as_str() {
            "--seed" => a.seed = n()?,
            "--seeds" => a.seeds = n()?.max(1),
            "--days" => a.days = n()?.max(1),
            "--threads" => a.threads = n()?.clamp(1, 256) as usize,
            "--config" => a.config = v,
            "--camps" => a.camps = n()?.min(1000) as i64,
            "--wars" => a.wars = n()?.min(1000) as i64,
            "--acts" => a.acts = n()?.min(5) as i64,
            _ => return Err(format!("unknown option {k}\n\n{HELP}")),
        }
    }
    Ok(a)
}

fn cpu() -> String {
    let name = std::fs::read_to_string("/proc/cpuinfo").ok()
        .and_then(|t| t.lines().find(|l| l.starts_with("model name")).and_then(|l| l.split(": ").nth(1).map(String::from)));
    let cores = std::thread::available_parallelism().map_or(1, |n| n.get());
    format!("{}, {cores} cores", name.unwrap_or("unknown CPU".into()))
}

struct Summary { end: [usize; 5], collapsed: usize, merged: usize, grew: usize, stalled: usize, moved: usize, fought: usize }

fn summarize(w: &World) -> Summary {
    let mut s = Summary { end: [0; 5], collapsed: 0, merged: 0, grew: 0, stalled: 0, moved: 0, fought: 0 };
    for c in &w.cities {
        let alive = c.collapsed_at.is_none();
        if alive { s.end[c.stage] += 1 } else { s.collapsed += 1 }
        s.merged += c.totals.merged as usize;
        s.grew += (c.peak_stage > 0) as usize;
        s.stalled += (alive && c.peak_stage < 4 && c.peak_at + 50 * w.map.cfg.world.day_ticks < w.now) as usize;
        s.moved += (c.totals.moves > 0) as usize;
        s.fought += (c.totals.raids_sent + c.totals.raids_suffered > 0) as usize;
    }
    s
}

fn check(w: &World) -> Result<(), String> {
    let (got, want) = (w.ledger().implied_start(), w.starting_clay());
    if got == want { Ok(()) } else { Err(format!("CLAY NOT CONSERVED: started with {want} pieces, accounted for {got}")) }
}

fn single(a: &Args, cfg: Config) -> Result<(), String> {
    let day = cfg.world.day_ticks;
    let mut w = World::new(cfg, a.seed, a.threads);
    println!("Seed {}, {} days, {} threads, {}\n", a.seed, a.days, a.threads, cpu());
    println!("  day   people   camps settle village  town  city  gone");
    let t = Instant::now();
    let every = (a.days / 10).max(1);
    for d in 1..=a.days {
        w.run_until(d * day);
        if d % every == 0 || d == a.days {
            let s = summarize(&w);
            println!("{d:>5} {:>8}   {:>5} {:>6} {:>7} {:>5} {:>5} {:>5}", w.population(),
                s.end[0], s.end[1], s.end[2], s.end[3], s.end[4], s.collapsed);
        }
    }
    let took = t.elapsed();
    let s = summarize(&w);
    let sum = |f: fn(&clay_core::city::Totals) -> u32| w.cities.iter().map(|c| f(&c.totals)).sum::<u32>();
    println!("\nOf {} camps founded: {} grew, {} stalled, {} moved, {} fought, {} collapsed",
        w.cities.len(), s.grew, s.stalled, s.moved, s.fought, s.collapsed);
    println!("Best stage ever reached: {}", (0..5).map(|g| format!("{} {}",
        w.cities.iter().filter(|c| c.peak_stage == g).count(), STAGES[g])).collect::<Vec<_>>().join(", "));
    let pace = (1..5).filter_map(|g| {
        let mut days: Vec<u64> = w.cities.iter().filter_map(|c| c.reached[g].map(|t| (t - c.founded_at) / day)).collect();
        days.sort();
        let n = days.len();
        (n > 0).then(|| format!("{} day {} (earliest {}, {n} camps)", STAGES[g], days[n / 2], days[0]))
    });
    println!("Typical age on reaching: {}", pace.collect::<Vec<_>>().join(", "));
    println!("Born {}, eaten by predators {}, raids {} ({} won), moves {}",
        sum(|t| t.births), sum(|t| t.eaten), sum(|t| t.raids_sent), sum(|t| t.raids_won), sum(|t| t.moves));
    println!("Truces: {} made, {} broken, {} in force", sum(|t| t.truces) / 2, sum(|t| t.truces_broken), w.truces().len());
    println!("Moved in with friends: {} cities, {} people", sum(|t| t.merged), sum(|t| t.sheltered));
    let t = w.strays.totals;
    println!("Strays: {} appeared, {} left cities, {} asked in and joined, {} founded {} camps, {} died, {} still wandering",
        t.appeared, t.turned_out, sum(|t| t.joined), t.founders, t.camps, t.died,
        w.strays.bands.iter().map(|b| b.members).sum::<i64>());
    println!("  {} brawls between strays, {} attacks on cities", t.fights, t.attacks);
    let k = w.strays.legion.totals;
    println!("Kilns: {} cities have one, with {} umber between all cities", w.cities.iter().filter(|c| c.kiln.is_some()).count(),
        w.cities.iter().map(|c| c.goods.count(clay_core::city::goods::Good::Umber)).sum::<i64>());
    println!("After the King: {} blocks of clay came back near seeps, {} strays went home", t.refilled / 64, t.home);
    println!("Kiln parties: {} came up with {} soldiers, {} took nobody, {} people were baked, {} of the Legion fell", k.parties, k.soldiers, k.broken, k.baked, k.fell);
    let l = w.ledger();
    let b = |p: i64| p / 64;
    println!("\nClay in blocks: started {}, made {}, brought by strays {}", b(w.starting_clay()), b(l.made), b(l.arrived));
    println!("  ground {}, claimed {}, stock {}, soldiers {}, buildings {}, ruins {}, strays {}, moving {}",
        b(l.ground), b(l.held), b(l.stock), b(l.soldiers), b(l.buildings), b(l.ruins), b(l.strays), b(l.carried + l.transit));
    println!("  used: upkeep {}, fallen {}", b(l.used_upkeep), b(l.used_fallen));
    check(&w)?;
    println!("  every piece accounted for");
    println!("\n{} events in {:.2?}. Fingerprint {:016x}", w.events, took, w.fingerprint());
    Ok(())
}

fn many(a: &Args, cfg: Config) -> Result<(), String> {
    println!(" seed  people  camps settle village town city gone | grew stalled moved fought joined");
    let mut tot = [0usize; 11];
    for seed in a.seed..a.seed + a.seeds {
        let mut w = World::new(cfg.clone(), seed, a.threads);
        w.run_until(a.days * cfg.world.day_ticks);
        check(&w)?;
        let s = summarize(&w);
        let v = [s.end[0], s.end[1], s.end[2], s.end[3], s.end[4], s.collapsed, s.grew, s.stalled, s.moved, s.fought, s.merged];
        for i in 0..11 { tot[i] += v[i]; }
        row(&seed.to_string(), w.population().to_string(), v.map(|x| x as f64));
    }
    row("mean", String::new(), tot.map(|x| x as f64 / a.seeds as f64));
    Ok(())
}

fn median(v: &mut [u64]) -> String {
    v.sort();
    if v.is_empty() { "-".into() } else { v[v.len() / 2].to_string() }
}

/// How many cities grow great with no player to help them, and how hard they
/// are to find. Worlds run side by side, each on one thread.
fn great(a: &Args, cfg: Config) -> Result<(), String> {
    const EVERY: u64 = 20;
    let day = cfg.world.day_ticks;
    // For each world and time: people, settled places, cities, great cities, most
    // districts, largest city, and blocks from the start to the nearest great one.
    type Look = [i64; 7];
    let run = |seed: u64| -> Result<(Vec<Look>, World, [u64; 2]), String> {
        let mut w = World::new(cfg.clone(), seed, 1);
        let mut looks = Vec::new();
        // Days lived by villages and bigger, and how many of those at war.
        let mut war = [0, 0];
        for d in 1..=a.days {
            w.run_until(d * day);
            for c in w.cities.iter().filter(|c| c.stage >= 2 && c.collapsed_at.is_none()) {
                war[0] += 1;
                war[1] += c.at_war() as u64;
            }
            if d % EVERY != 0 {
                continue;
            }
            let live = || w.cities.iter().filter(|c| c.collapsed_at.is_none());
            let great = |c: &&clay_core::city::City| c.districts >= cfg.districts.great;
            let mid = cfg.world.size / 2;
            looks.push([w.population(), live().filter(|c| c.stage > 0).count() as i64, live().filter(|c| c.stage == 4).count() as i64,
                live().filter(great).count() as i64, live().map(|c| c.districts).max().unwrap_or(0) as i64,
                live().map(|c| c.population()).max().unwrap_or(0),
                live().filter(great).map(|c| clay_core::world::distance((mid, mid), c.pos)).min().unwrap_or(-1)]);
        }
        check(&w)?;
        Ok((looks, w, war))
    };
    let next = std::sync::atomic::AtomicU64::new(0);
    let mut worlds: Vec<(u64, Vec<Look>, World, [u64; 2])> = std::thread::scope(|s| {
        let hands: Vec<_> = (0..a.threads).map(|_| s.spawn(|| {
            let mut mine = Vec::new();
            loop {
                let i = next.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
                if i >= a.seeds { return Ok(mine); }
                let (l, w, war) = run(a.seed + i)?;
                mine.push((i, l, w, war));
            }
        })).collect();
        hands.into_iter().map(|h| h.join().expect("a world crashed")).collect::<Result<Vec<_>, String>>()
    })?.into_iter().flatten().collect();
    worlds.sort_by_key(|w| w.0);
    let n = worlds.len() as f64;
    println!("{} worlds of {} days. Great means {} districts beyond the first. Averages, except where it says", a.seeds, a.days, cfg.districts.great);
    println!("  day  people settled cities  great  worlds with one  most districts  largest  nearest great one (median blocks)");
    for t in 0..(a.days / EVERY) as usize {
        let mean = |k: usize| worlds.iter().map(|w| w.1[t][k] as f64).sum::<f64>() / n;
    let with = worlds.iter().filter(|w| w.1[t][3] > 0).count();
        let mut near: Vec<u64> = worlds.iter().filter(|w| w.1[t][6] >= 0).map(|w| w.1[t][6] as u64).collect();
        println!("{:>5} {:>7.0} {:>7.1} {:>6.1} {:>6.2} {:>13} {:>15.1} {:>8.0} {:>8}", (t as u64 + 1) * EVERY,
            mean(0), mean(1), mean(2), mean(3), format!("{with}/{}", a.seeds), mean(4), mean(5), median(&mut near));
    }
    let all = || worlds.iter().flat_map(|w| w.2.cities.iter());
    let (camps, cities, ever) = (all().count(), all().filter(|c| c.peak_stage == 4).count(), all().filter(|c| c.great_at.is_some()).count());
    println!("Of {camps} camps ever founded, {cities} became cities ({:.1}%) and {ever} great cities ({:.1}%)",
        100.0 * cities as f64 / camps as f64, 100.0 * ever as f64 / camps as f64);
    for (what, g) in [("town", 3), ("city", 4)] {
        let mut first: Vec<u64> = worlds.iter().filter_map(|w| w.2.cities.iter().filter_map(|c| c.reached[g]).min()).map(|t| t / day).collect();
        let mut age: Vec<u64> = all().filter_map(|c| Some((c.reached[g]? - c.founded_at) / day)).collect();
        println!("First {what} on day {}, typical age of a new {what} {} days (medians)", median(&mut first), median(&mut age));
    }
    let mut first: Vec<u64> = worlds.iter().filter_map(|w| w.2.cities.iter().filter_map(|c| c.great_at).min()).map(|t| t / day).collect();
    let made: u32 = all().map(|c| c.totals.avatars).sum();
    let fell: u32 = all().map(|c| c.totals.avatars_fallen).sum();
    let standing = all().filter(|c| c.avatar().is_some()).count();
    let mut soon: Vec<u64> = worlds.iter().filter_map(|w| w.2.cities.iter().filter_map(|c| c.first_avatar_at).min()).map(|t| t / day).collect();
    println!("Avatars per world: {:.2} made, {:.2} fallen, {:.2} at home at the end. First on day {} in {} of {} worlds",
        made as f64 / a.seeds as f64, fell as f64 / a.seeds as f64, standing as f64 / a.seeds as f64, median(&mut soon), soon.len(), a.seeds);
    let mut lain: Vec<u64> = worlds.iter().flat_map(|w| w.2.cities.iter().filter_map(|c| Some((w.2.now - c.pit()?.since) / day))).collect();
    let (raised, lost, pits) = all().fold((0, 0, 0), |(a, b, c), x| (a + x.totals.colossi, b + x.totals.colossi_fallen, c + x.pit().is_some() as u32));
    let with = worlds.iter().filter(|w| w.2.cities.iter().any(|c| c.totals.colossi > 0)).count();
    println!("Colossi: {raised} raised in {with} of {} worlds, {lost} fallen, {pits} in the pit at the end, for {} days (median). Members gave {} blocks for them, and they led {} armies",
        a.seeds, median(&mut lain), all().map(|c| c.totals.levied).sum::<i64>() / clay_core::BLOCK, all().map(|c| c.totals.colossi_led).sum::<u32>());
    let mut done: Vec<u64> = worlds.iter().filter_map(|w| w.2.cities.iter().flat_map(|c| c.wonders()).filter_map(|w| w.finished).min()).map(|t| t / day).collect();
    let mut took: Vec<u64> = all().flat_map(|c| c.wonders()).filter_map(|w| Some((w.finished? - w.since) / day)).collect();
    println!("Wonders standing per world: {:.2} finished, {:.2} begun. First on day {} in {} of {} worlds, built in {} days (medians)",
        took.len() as f64 / n, all().flat_map(|c| c.wonders()).filter(|w| w.finished.is_none()).count() as f64 / n, median(&mut done), done.len(), a.seeds, median(&mut took));
    let kinds: Vec<String> = Marvel::ALL.iter().map(|k| format!("{:.2} {k:?}", all().flat_map(|c| c.wonders()).filter(|w| w.kind == *k).count() as f64 / n)).collect();
    println!("Wonders by kind, per world: {}. {:.2} cities have more than one, and the most is {}", kinds.join(", "),
        all().filter(|c| c.wonders().len() > 1).count() as f64 / n, all().map(|c| c.wonders().len()).max().unwrap_or(0));
    println!("Made at altars per world: {:.2} ears, champions and tablets, and {:.2} lumps woken",
        all().map(|c| c.totals.things).sum::<u32>() as f64 / n, all().map(|c| c.totals.woken).sum::<u32>() as f64 / n);
    let mut age: Vec<u64> = all().filter_map(|c| Some((c.great_at? - c.founded_at) / day)).collect();
    println!("First great city on day {}, typical age {} days, in {} of {} worlds", median(&mut first), median(&mut age), first.len(), a.seeds);
    let sum = |f: fn(&clay_core::city::Totals) -> u32| all().map(|c| f(&c.totals)).sum::<u32>() as f64 / n;
    println!("Raids per world {:.0} ({:.0} won)", sum(|t| t.raids_sent), sum(|t| t.raids_won));
    println!("Wars per world: {:.0} prepared, {:.0} called off, {:.0} armies left without a fight, {:.0} cities gave in, {:.0} came to answer to another, {:.1} destroyed",
        sum(|t| t.campaigns), sum(|t| t.called_off), sum(|t| t.faced_down), sum(|t| t.yielded), sum(|t| t.bowed), sum(|t| t.destroyed));
    println!("Sieges per world: {:.1} with ladders, {:.1} with a catapult, {:.1} engines shot down, {:.0} fusers",
        sum(|t| t.ladders), sum(|t| t.catapults), sum(|t| t.wrecked), sum(|t| t.fusers));
    let ruled = all().filter(|c| c.overlord.is_some()).count();
    let mut most: Vec<u64> = worlds.iter().map(|w| w.2.cities.iter().map(|c| w.2.vassals(c.id).count()).max().unwrap_or(0) as u64).collect();
    println!("Answering to another at the end: {:.1} cities per world. The biggest ruler has {} (median)", ruled as f64 / n, median(&mut most));
    let capitals = worlds.iter().map(|w| (0..w.2.cities.len() as u32).filter(|&c| w.2.capital(c)).count()).sum::<usize>() as f64;
    println!("Empires per world: {:.1} at the end. {:.1} cities broke away, and {:.1} rulers were followed by one of their own", capitals / n, sum(|t| t.rebelled), sum(|t| t.inherited));
    let borders: Vec<_> = worlds.iter().flat_map(|w| (0..w.2.cities.len() as u32).map(|c| w.2.border_wall(c))).filter(|b| b.all > 0).collect();
    println!("Great Walls per world: {:.2} finished. At the end {} of {} stretches along the borders stand", sum(|t| t.great_walls), borders.iter().map(|b| b.done).sum::<usize>(), borders.iter().map(|b| b.all).sum::<usize>());
    let days = |k: usize| worlds.iter().map(|w| w.3[k]).sum::<u64>() as f64;
    println!("Villages and bigger are at war {:.1}% of the time", 100.0 * days(1) / days(0).max(1.0));
    println!("Truces per world {:.0}, of which {:.0} became alliances. Allies sent help {:.1} times, and {:.1} of them fell",
        sum(|t| t.truces) / 2.0, sum(|t| t.alliances) / 2.0, sum(|t| t.rescues), sum(|t| t.rescuers_fallen));
    println!("Clay offered for peace {:.1} times per world, and taken {:.1} times", sum(|t| t.offers), sum(|t| t.bought_off));
    println!("Tolls paid per world {:.0}. Warnings by signal fire {:.0}", sum(|t| t.tolls), sum(|t| t.warnings));
    println!("Caravans per world {:.0}, of which {:.0} came home with what they wanted and {:.0} were robbed", sum(|t| t.caravans), sum(|t| t.trades), sum(|t| t.robbed));
    println!("Avatars went out alone {:.1} times per world, and ended {:.1} places", sum(|t| t.lone_raids), sum(|t| t.lone_won));
    println!("Letters per world {:.0} sent, {:.0} read", sum(|t| t.letters), sum(|t| t.letters_read));
    let kept = |k| all().flat_map(|c| c.beasts()).filter(|b| b.kind == k).count() as f64 / n;
    println!("Animals per world: {:.0} tamed. At home at the end: {}", sum(|t| t.tamed),
        clay_core::city::animals::ALL.map(|k| format!("{:.1} {k:?}", kept(k))).join(", ").to_lowercase());
    println!("Tools per world {:.0} made, {:.0} pieces of clay worn away", sum(|t| t.tools), sum(|t| t.worn as u32));
    let picks = |g: usize| all().filter(|c| c.collapsed_at.is_none() && c.mine().pick >= g).count() as f64 / n;
    println!("Lumps woken per world: {:.1}", sum(|t| t.woken));
    println!("Better tools per world: {:.0} made. {:.1} cities have flint picks, {:.1} copper and {:.1} iron", sum(|t| t.fine), picks(1), picks(2), picks(3));
    let posts = |clay: bool| all().filter(|c| c.collapsed_at.is_none()).flat_map(|c| &c.posts().list).filter(|p| p.open() && p.dep.is_some() == clay).count() as f64 / n;
    println!("Outposts standing per world: {:.1} for clay and {:.1} for stone or wood. {:.0} were plundered", posts(true), posts(false), sum(|t| t.posts_lost));
    println!("Supply caravans per world {:.0}. Friends brought help {:.0} times", sum(|t| t.supplies), sum(|t| t.aided));
    Ok(())
}

fn row(name: &str, people: String, v: [f64; 11]) {
    let v = v.map(|x| if x.fract() == 0.0 { format!("{x}") } else { format!("{x:.1}") });
    println!("{name:>5} {people:>7}  {:>5} {:>6} {:>7} {:>4} {:>4} {:>4} | {:>4} {:>7} {:>5} {:>6} {:>6}",
        v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10]);
}

/// Steps one tick at a time, as the game will, through one full day.
fn stress(a: &Args, cfg: Config) -> Result<(), String> {
    println!("Time per game tick over one full day, {}", cpu());
    println!("soldiers threads  busy at noon  events/tick    mean     p99    p99.9      max");
    for soldiers in [5_000, 10_000] {
        let mut counts = vec![1, a.threads];
        counts.dedup();
        for threads in counts {
            let mut w = World::stress(cfg.clone(), a.seed, soldiers, threads);
            let day = cfg.world.day_ticks;
            w.run_until(day); // let the first morning settle
            let before = w.events;
            let (mut times, mut busy) = (Vec::with_capacity(day as usize), 0);
            for tick in 0..day {
                if tick == cfg.world.work_ticks / 2 {
                    busy = w.cities.iter().map(|c| c.working()).sum();
                }
                let t = Instant::now();
                w.step();
                times.push(t.elapsed().as_nanos() as f64 / 1000.0);
            }
            check(&w)?;
            let mean = times.iter().sum::<f64>() / times.len() as f64;
            times.sort_by(f64::total_cmp);
            let at = |p: f64| times[((times.len() - 1) as f64 * p) as usize];
            println!("{soldiers:>8} {threads:>7} {busy:>13} {:>12.1} {mean:>6.1}us {:>5.1}us {:>6.1}us {:>6.1}us",
                (w.events - before) as f64 / day as f64, at(0.99), at(0.999), at(1.0));
        }
    }
    Ok(())
}

fn main() {
    let go = || {
        let a = args()?;
        let text = std::fs::read_to_string(&a.config).map_err(|e| format!("cannot read {}: {e}", a.config))?;
        let mut cfg = if a.below { Config::parse_below(&text)? } else { Config::parse(&text)? };
        (cfg.settings.camps, cfg.settings.wars, cfg.settings.acts) = (a.camps, a.wars, a.acts);
        if a.stress { stress(&a, cfg) } else if a.great { great(&a, cfg) } else if a.seeds > 1 { many(&a, cfg) } else { single(&a, cfg) }
    };
    if let Err(e) = go() {
        eprintln!("{e}");
        std::process::exit(1);
    }
}
