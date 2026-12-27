# Clayfolk

A planned Minecraft mod about tiny clay people and the unknown giant they live near: you. The design is in `docs/HANDOFF.md`.

**Stages 1 to 3 are done:** the city simulation in Rust, a Fabric mod that runs it inside Minecraft 26.4.1, and mini blocks to build with. The clay people themselves are not in the world yet.

![A sample village made of quarter-size pieces](docs/images/sample-village.png)

| Folder | What it is |
|---|---|
| `crates/clay-core` | The simulation. Knows nothing about Minecraft |
| `crates/clay-sim` | Command-line tool for testing balance and speed |
| `crates/clay-ffi` | The bridge Java calls |
| `mod` | The Fabric mod |
| `config/balance.toml` | Every balance number, used by both |

## The mod

Put `clayfolk-0.3.0.jar` and Fabric API 0.170.1 or newer in the `mods` folder of a Fabric 26.4.1 game with Java 25. Then type `/clayfolk` to see how the simulation is doing.

- The simulation runs on its own thread, so slow cities cannot hold up the game.
- If the core cannot load or fails, cities pause, the log says why, and the game carries on.
- **Cities are not saved yet.** They start again from day 0 each time the world opens. Saving is planned for stage 5.

### Mini blocks

One block can hold 64 pieces, each a quarter of a block wide. Any ordinary full block can become pieces.

| To do this | Do this |
|---|---|
| Make a chisel | Craft an iron ingot diagonally above a stick |
| Split a block into 64 pieces | Chisel in main hand, block in the other, right-click |
| Change shape (cube, slab, post) | The same, with pieces in the other hand |
| Turn 64 pieces back into a block | The same, while sneaking |
| Place a piece | Right-click with it |
| Remove one piece | Hit it with the chisel |
| Remove everything in that block | Break it with anything else. All pieces drop |
| Build the sample village | `/clayfolk village` (needs cheats). It only fills empty air |

To build it (needs JDK 25, plus the tools listed in `build-natives.sh`):

```
./build-natives.sh                    # Rust core for every platform
cd mod
./gradlew build bridgeCheck           # the jar goes in build/libs
./gradlew runGameTest                 # tests inside a real server
./gradlew runGameTestPaused           # the same with the core missing
./gradlew runClientGameTest           # plays the real game and takes screenshots
./gradlew build gametestJar && ./run-packaged.sh   # finished jar on a Fabric server
```

On a machine with no screen, run `runClientGameTest` under `xvfb-run` with `SDL_VIDEO_FORCE_EGL=1` and `SDL_VIDEO_X11_FORCE_EGL=1` set.

Tested on Linux x86-64 only. The Windows, Mac and Linux ARM cores are built and have the right functions, but have not been run.

## Running the simulator

Needs Rust 1.88 or newer. Run from this folder.

```
cargo run --release -p clay-sim -- --seed 1       # one world, full report
cargo run --release -p clay-sim -- --seeds 10     # ten worlds, one line each
cargo run --release -p clay-sim -- --stress       # time 5,000 and 10,000 soldiers
cargo test --release
```

## Measured results

Measured on a 4-core Intel Xeon at 2.10 GHz.

**Balance.** A new world starts with 3 camps. Every later camp is founded by strays. Average of 20 worlds (seeds 500-519, not used for tuning) after 200 days, with about 116 camps founded in each:

| Died out | Camp | Settlement | Village | Town | City |
|---|---|---|---|---|---|
| 70 | 5 | 11 | 19 | 7 | 4 |

All 20 worlds had at least one city on day 200. Each world averaged 35 raids, about half of them won, and 21 camps saw fighting. In seed 1, a camp that became a settlement typically did so at 7 days old, and a village at 20 days old.

**Strays.** Average per world: 3,197 appeared and 670 left cities. 1,262 joined a city, 546 founded 113 camps and 1,584 died.

**Speed.** One thread, one tick at a time, over a full day, with up to 200 bands of strays:

| Soldiers | Mean | 99% of ticks under | Slowest tick |
|---|---|---|---|
| 5,000 | 0.6 us | 1.8 us | 553 us |
| 10,000 | 1.2 us | 3.3 us | 569 us |

The slowest ticks are probably when every stray moves at once, four times a day. Spreading that out should remove the spike.

The target is 2,000 us (2 ms). This covers city and stray logic only. It does **not** include Minecraft, finding routes around terrain, placing blocks or sending packets.

**Drawing.** The sample village is 265 blocks holding 3,247 pieces. It draws 4,859 faces instead of 19,482, because hidden faces are skipped and touching ones are merged. Working them all out takes 4 to 8 ms, and only happens when something changes.

| View | Frame time, average of 4 runs |
|---|---|
| Empty field | 31.6 ms |
| Same view with the village | 34.4 ms |

The village added 6-11% in each run. This machine has no graphics card, so the processor drew everything. A real graphics card has not been tested.

## Changes from the design's starting numbers

- Soldiers with no city (strays) appear in explored land, like mobs. They join cities, fight, die out, or found a camp once 4 gather near clay. City deserters become strays too.
- Explored land is a square around the middle of the map that grows each day, standing in for players.
- Camps can be 250 blocks apart, not 1,000, and factions raid more often, so they fight over clay.
- No new camps start while 100 are alive.
- Small camps are fragile. Hunters visit at night, some spots are wilder than others, and a camp with fewer than 3 soldiers gives up.
- Raiders send 60% of their soldiers and defenders field 40%, because raids almost never worked before.
- Upkeep is 1 ball per soldier every 8 days, not 4.
- Cities grow only if known clay will last: 30 days for a camp, 100 for a settlement, 150 after that. Without this, almost every camp became a town.
- A town needs 3 deposits claimed over its lifetime, not 2.
- Work is split across threads only when a step has at least 1,000 events. Below that, extra threads made it slower.

## Simplified for now

- Pieces come in three shapes. Stairs, windows and doors come later.
- The outline around a mini block shows the whole block, not the piece you are aiming at.
- Pieces of logs always stand upright.
- Soldiers walk in straight lines. Terrain, water and roads are ignored.
- Only clay is tracked, not wood, stone or other materials.
- Predators are a chance of loss per trip and per night. There is no weather, trade, giants or players.
- Battles are quick dice rolls with one soldier type.
- Factions differ only in how often they raid and how well they fight.
