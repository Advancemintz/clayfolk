# Handoff: Clayfolk (clay city mod)

Version 3, updated 2026-12-27. **Stages 1 to 8, the first playable version, are built** and live in the private GitHub repo `Advancemintz/clayfolk`. The user asked Claude to make the remaining choices itself and come back with a working prototype. Those choices are in section 18. Nobody but Claude's automated tests has played it yet, so expect to tune it once the user has. Stage 9 has not been started, but the brute and golem from stage 11 are built (section 11), and so are city walls and long walls between cities (section 15).

Labels used here:
- **[User]**: the user asked for or decided this.
- **[Agreed]**: Claude suggested it in the second chat and the user approved it. Exact numbers are still adjustable.
- **[Proposed]**: Claude suggested it. The user said "I like the ideas so far" about the early ideas and did not object to the later ones, but has not approved each detail. Safe to change.

## 1. Goal

Build a new Minecraft mod inspired by Clay Soldiers Reborn. Tiny clay people form factions, search for clay, build miniature villages that grow into cities, fight each other and try to work out what the player is: a mysterious, unexplained giant. The simulation must be very efficient on the server.

## 2. What the user decided

1. Clay people build small villages together in factions and develop their own cities.
2. It must run very efficiently on the server. The user first asked for something that could run on a low-cost server, then said to assume servers have multiple threads.
3. **Write the core in Rust**, even if the performance gain is tiny, because more features will be added later. This overrides Claude's suggestion to start in plain Java.
4. Worlds must not start with thousands of soldiers. Clay is the key resource they search for to grow their empires.
5. Their buildings must not be made only of full-size blocks, because that would not fit tiny people.
6. Advanced factions can make bigger clay soldiers that cost a lot of clay and fight each other or players.
7. **Giants do not break apart. They just die.** No breakable limbs.
8. They need ways to cross water. The user suggested a cannon that shoots them across the world to explore, and riding a rocket.
9. A soldier can ride in the player's hand, be thrown and be helped around.
10. Some fighters are suicide bombers used against other factions.
11. There are normal clay archers.
12. Cities can eventually build something like a Great Wall.
13. Donated full-size blocks are broken down into smaller materials.
14. **Players are a mystery to the clay people, not gods.** They treat a player the way you would treat an unknown giant.
15. Relationships with players are complex. Factions may try to trade with, kill or otherwise deal with a player depending on their disposition, and **can be swayed if their efforts prove futile**.
16. Clay people tame and ride the small creatures that prey on them. **Any city can tame anything, and factions are just better with their favorites.**
17. The name stays "Clayfolk" for now.
18. **Camps spawn over time while the world is active, and only some survive long enough to build cities.**
19. **Naked clay soldiers (strays) spawn like normal mobs.** They can join or fight other groups, start their own, or die out.
20. There should be more war between cities.
21. **Camps should become cities in about the time a player takes to reach endgame, and cities never stop expanding.**
22. **Clay people need endgame projects of their own**, such as a player-sized, very strong clay avatar that the city uses however it wants.
23. **Cities able to do such things should be uncommon without a player's help, but a player who keeps playing should meet one.**

The user also agreed to have a plan written after Claude recommended a fresh Fabric mod on Minecraft 26.4, so treat that as the working platform.

## 3. Platform and versions

Found by web search on 2026-12-27. Recheck before pinning.

| Item | Version |
|---|---|
| Minecraft Java | 26.4 (26.4.1 is out) |
| Java | 25 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.170.0+26.4.1 |
| Loom / Gradle | Loom 1.19 and Gradle 9.8.0 in Fabric's 26.4 post. One project used Loom 1.20.1 with Gradle 9.9.4 |
| Data / resource pack format | 129 / 104 |
| Lithium | 0.27.1 (optional, recommended on servers) |
| Sodium | 0.9.4 (optional, client) |
| GeckoLib | 5.6 for Fabric 26.4.1 (optional, for animated models) |

Porting notes reported by other projects:
- Minecraft 26.x is not obfuscated. One project used the non-remapping `net.fabricmc.fabric-loom` plugin.
- Loom 1.16.3 and 1.17.11 failed on 26.4 with `NumberFormatException: "3-mojang"`.
- Fabric removed `EntityRendererRegistry` and `BlockEntityRendererRegistry`. Block entity renderers now use `Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, id, provider)`.
- `Mth.clamp` is gone. Use `Math.clamp`.

Players and servers both need the mod installed.

## 4. Existing projects

- **Clay Soldiers Reborn** (slainlight): MIT, source at github.com/matthewperiut/clay-soldiers. Listed Minecraft versions go up to about 1.20.6. It has dyeable soldiers, horses, a disruptor, and stick, flint, glowstone, leather and wool upgrades. Plan: start fresh and use it as reference. Keep the MIT notice if any code is copied.
- **Clay Soldiers World**: the closest competitor (Forge 1.20.1). It already has kingdoms, jobs, trade, war and 20 miniature building models. License is CC BY-NC-SA 4.0, so **do not copy its code or art** into an MIT project. Stand out through visible piece-by-piece building, faction personality, player relationships and scale.
- **Calcite**: a separate Minecraft server written in Calx, not a mod. Fabric mods do not run on it, and all its entities tick on one thread.
- **Pumpkin**: a Rust server with its own plugins, before 1.0, with mobs unfinished.
- **Mimic Engine**: a Fabric launcher for a separate native Windows game. No documented mod API, all rights reserved. Not usable as a base.
- **Rust Engine**: a NeoForge mod that copies plain data to Rust and applies results on the game thread. Useful pattern.
- **mcrs-accel**: a Fabric mod calling Rust through JNI, with one jar holding Linux x86_64/ARM64, Windows x86_64 and macOS libraries. Useful packaging example.

## 5. Architecture [Proposed, except that the core is Rust]

### Main rule: send orders, not movement
Ordinary soldiers are **not** Minecraft entities. The server sends something like "soldier 12 takes route 4, starting at tick T". The client animates it. The server calculates a position from time only when it needs one. Soldiers use no server time between task events.

Full entities are used only for:
- giants
- the player's hand companion
- wild predators, which are normal Minecraft mobs until tamed (section 21)
- projectiles aimed at players

Trade-off: other mods will not see ordinary soldiers as mobs.

### Split

| Rust core | Java/Fabric layer |
|---|---|
| Soldiers, jobs, battles | Blocks, items, screens |
| Routes and direction maps | Reading and changing the world |
| City planning, trade, diplomacy | Packets to players |
| Building and save data | Saving and loading with the world |

The Rust core must know nothing about Minecraft, so it can run and be tested alone.

### Tick flow
1. Java writes world changes and player actions to a shared buffer.
2. Java makes one Rust call per tick, then carries on.
3. Rust spreads cities across a worker pool. Only one thread owns a city at a time, so cities need no locks.
4. Cities talk through messages delivered next tick (trade, armies, diplomacy).
5. Java collects finished results a tick later and applies them on the main thread within a time budget.

If Rust runs late, cities lag slightly. The server never waits.

### Technical rules
- Use Java's Foreign Function and Memory API. One benchmark measured about 10 ns per call. Batch data and keep soldier state only in Rust.
- Catch Rust panics at the border and keep unsafe code tiny. A native crash takes down the whole server.
- Bundle Windows, Linux x86, Linux ARM and macOS builds in one jar. If the library cannot load, pause cities safely.
- Results must be identical with 1, 4 or 8 threads. Give each city its own random stream and process messages in a fixed order.
- Use one shared direction map (flow field) per destination and rebuild it only when nearby blocks change.
- Unloaded cities stop, then catch up mathematically when someone returns.
- Split very large cities' route and battle work into smaller jobs.
- Save only changes, together with normal world saves.
- Store soldiers in packed arrays and stockpiles as counts.
- Use a task board. Claims expire so a dead or stuck soldier cannot block work.
- Decide soldier-versus-soldier arrow hits when fired. The visible arrow is only an effect.
- Long flights are just launch time, route and landing time. Do not load the land between.

### Targets (not measured)

| Test | Target |
|---|---|
| Default world soldier limit | 5,000, adjustable |
| Stress test | 10,000 |
| Work on Minecraft's main thread | Under 1 ms per tick |
| Combined city budget | 2 ms per tick |
| Soldier traffic per player | Under 5 KB/s |
| City memory | Under 50 MB |
| 100 unloaded cities | Almost 0 ms |

Reference low-cost server: 2 vCPU, 4 GB RAM, 2.5-3 GB heap, G1, compact object headers on, Lithium, pre-generated world, simulation distance 5-6.

## 6. Mini building system

**[User]** Structures must suit tiny people. The details are **[Proposed]**.

- One normal block holds a 4x4x4 grid of pieces, so 64 pieces, each 1/4 block wide.
- A soldier is about 0.4 blocks tall, or 1.6 pieces.
- Piece shapes: cube, stair, slab, fence, window, door.
- A 16-entry palette per block needs 32 bytes of index data. **Watch out:** each material and shape combination needs a palette entry, so allow more than 16 or a wider index. **Built in stage 3:** one byte per piece (64 bytes), so all 64 can differ.
- Merge a block's pieces into one model and rebuild it only on change.
- Buildings have real interiors. Soldiers place pieces one at a time. Blueprints are data files listing pieces in build order.
- Players get a chisel for single pieces. Normal tools break the whole section.
- Cities build only inside their border and never break player blocks.

| Structure | Size in normal blocks |
|---|---|
| Doorway | 0.5 tall |
| Hut | 2x2, 1.5 tall |
| Barracks | 4x3, 2 tall |
| Watchtower | 1.5x1.5, 4 tall |
| Village of 30 | About 12x12 |
| City of 120 | About 30x30, keep 6-8 tall |

Existing full-size objects can become landmarks: pumpkin homes, hollow stumps, an abandoned chest as a town hall.

## 7. Materials

**[User]** Donated blocks are broken down. The conversions are **[Proposed]**.

| Given | Becomes | Use |
|---|---|---|
| 1 cobblestone | 64 stone pieces | Walls, towers, roads |
| 1 log | 256 plank pieces (4 planks x 64) | Houses, ships, siege machines |
| 1 dirt | 64 dirt pieces | Early walls, farms |
| 1 glass | 64 window pieces | Windows, lighthouse |
| 1 wool | 64 cloth pieces | Beds, banners, sails |
| 1 clay block | 4 clay balls (16 pieces per ball) | Soldiers, repairs, building |
| 1 iron ingot | 9 nuggets | 9 pikes, tools, gates |

- Workers chip the block apart, and haulers carry about 8 pieces per trip.
- 64 matching pieces turn back into 1 block. There must be no duplication.
- Donated fancy blocks keep their look. Obsidian needs iron tools and takes days.
- Diamonds, music discs and mob heads stay whole as treasures.

## 8. Clay economy and population

**[User]** Start small, with clay as the growth resource. The numbers are **[Proposed]** guesses for the simulation to correct.

| Stage | Soldiers | Total clay blocks | Driver |
|---|---|---|---|
| Camp | 5 | Starter supply | Find the first deposit |
| Settlement | 12 | 15 | Steady digging |
| Village | 30 | 50 | Storage and haulers |
| Town | 60 | 105 | Second deposit |
| City | 120 | 320 | Five deposits, trade, war |
| Each district after that | 50 | 70, then 35% more each time | A finished great wall |

- A new soldier costs 4 balls (1 clay block).
- Upkeep is 1 ball per soldier every 4 in-game days. A village of 30 uses about 2 blocks a day. **Probably too high:** 12 soldiers would use about 150 blocks in 200 days but cost only 15 to establish. Start the simulator at about half this rate and tune.
- A hauler carrying 8 pieces moves only half a clay ball per trip. Decide whether that is intended.
- A fallen soldier leaves 2 balls. Fusers leave none.
- With no clay, growth stops first. Then soldiers crack and slow down, and the city considers moving (below).
- **Tested in the simulator:** see `README.md` and `config/balance.toml`. Those numbers replace the ones here where they differ.
- Camps can be as close as 250 blocks, so they compete for clay. After the first 3, all are founded by strays.
- New world: 1-3 camps nearby, 5-15 soldiers. Typical server: about 25 sites and 600 soldiers. Old server: about 100 sites and 3,000 soldiers.
- Most camps should stall at settlement or village. Cities are rare.

Finding clay: scouts search rivers, swamps and lush caves. Cities know only what scouts found. They rate deposits by size, distance and danger, then build outposts and roads. Factions finding the same deposit share, trade or fight. Late towns make renewable clay from mud and dripstone.

Digging removes real clay blocks, but never inside player builds or claims. A server option can use virtual deposits instead.

### Moving when clay runs out
**[Agreed]** Camps that run out of clay pack up and move, leaving ruins. The details are **[Proposed]**.

1. **Warning signs:** digging slows, soldiers crack, scouts go out more often.
2. **Decision:** move if scouts know a better deposit. Otherwise search again, raid a neighbor or ask the player for help.
3. **March:** a slow, exposed caravan carries clay, banners and treasures. Players can guard, rob or carry it.
4. **Ruins:** empty huts, belongings and perhaps soldiers who refused to leave. Another faction can move in.

Camps and settlements move easily. Villages move only as a last resort. Towns stay, because they can make renewable clay.

### Strays
**[User]** Soldiers with no faction spawn like mobs and may join, fight, found a camp or die out. **[Proposed]** details, all in the simulator:
- They appear only in land players have explored, in packs of 1 to 3.
- They ask to join a nearby city, or attack it if it is small. Hungry or full cities turn them away.
- Bands that meet either merge or brawl. Four together near unclaimed clay can found a camp.
- They die to predators, or crumble after about 10 days alone.
- Deserters and people from failed camps become strays.
- In Minecraft, wandering strays near players could be real mobs that join the simulation when they join a city. Decide this in stage 2.

## 9. Factions [Proposed]

How each one treats players is in section 14. Favorite mounts are in section 21.

**[User]** One faction for each Minecraft dye. New camps get different colours, and a group crafted in a new colour starts a new faction.

**Built:** 16 factions in `[[factions]]` of `config/balance.toml`, each with its own nature. The order never changes, because saves hold the number. The first four are the old ones: red (Brick, defensive), orange (Terracotta, traders), brown (Mud, raiders), white (Porcelain, diplomats). `config::style` (the number modulo 4) says which of the four building styles, mixes of weapons, wonders and favourite animals a faction has. `kin_percent` is how many new camps take the colour of the nearest city. In the mod, `Faction.java` has the dyes.

Where this document names Brick, Terracotta, Mud or Porcelain, read it as one of these four styles.

They can ally, trade, fight over clay, split in civil wars and leave ruins. First jobs: gatherer, hauler, builder. Later: scout, guard, farmer.

## 10. Units and weapons

**Archers [User]; details [Proposed]:** available from settlement stage. Stick and string bow; 1 flint makes about 16 shots; range 8 blocks, or 12 from a tower. A shot at a player does about a quarter heart. Special arrows: fire, slime, glowstone, water. Upgrades: crossbow, longbow, mounted archer, volley captain.

**Suicide bombers [User]; name "Fusers" and details [Proposed]:** creeper mask and gunpowder barrel. Cost 4 clay balls plus 1 gunpowder. They damage groups and mini buildings, but not normal blocks by default. About 1 heart and strong knockback to players. Variants: slime, dye, firework, honey (heals allies) and dud. Countered by archers, water, cats and shields.

| Type | Good against | Weak against |
|---|---|---|
| Archer | Fusers, pikes, fliers | Shields, cavalry |
| Shield bearer | Archers, Fusers | Crossbows, slime |
| Pike | Cavalry | Archers |
| Cavalry (mounts in section 21) | Archers | Pikes |
| Fuser | Tight groups, walls | Archers, water |

**Other weapons [Proposed]:** needle pike (iron nugget), cactus club, bee lancer, slime flail, ender sling (swaps places), echo horn (stuns).

**Siege [Proposed]:** spoon catapult, dispenser fortress, pufferfish mine, armor-stand titan crewed by 30 soldiers, tower ballistae.

## 11. Giants

**[User]** Bigger soldiers that cost a lot of clay, fight each other and players, and simply die. Stats are **[Proposed]**.

| Giant | Height | Clay blocks | Health | Role |
|---|---|---|---|---|
| Brute | 1 block | 8 | 40 | Breaks lines, hauls |
| Golem | 3 blocks | 40 | 150 | Smashes walls, fights players |
| Avatar | A player's height | 100, and 8 diamonds | 160 | One per great city, used as it sees fit |
| Colossus | 8 blocks | 150 | 400 | Siege and roaming boss |

**Built:** the brute and the golem, in `city/golems.rs` (core) and `folk/GolemMob.java` (mod). The code says "golem" for all clay giants, because "giant" there means the player. Towns raise brutes, cities raise golems, and both stand guard, go along on raids and hunt players the city wants dead. They crack as health drops, then simply die and leave half their clay. **Not built:** the colossus, hearts, riders, throwing, healing by absorbing, and water weakness. Balance numbers have defaults in `config.rs` until `[golems]` is added to `balance.toml`.

- One health bar, one normal boss-style mob, no separate hit zones. Cracks spread as health drops.
- On death it hardens and collapses into a clay pile. It drops half its clay and its heart.
- Hearts set powers: blaze rod (fire), echo shard (sonic), heart of the sea (water).
- Water weakens raw clay. Fired clay resists it.
- Riders are part of the giant's attacks, not separate fighters.
- Giants punch, grab and throw. The winner heals by absorbing clay.
- One colossus per city, built visibly in a pit that can be sabotaged.
- Golems hunt only serious enemies. A colossus gives warnings: drums, scouts, then a tribute demand.
- By default a colossus does not attack offline players or break their builds.
- A city that trusts or worships a player may build one in the player's likeness and let them pilot it once.
- Build the golem first and reuse its code.

## 12. Water, exploration and flight

**[User]** Water crossing, exploration cannon and rocket riding. The rest is **[Proposed]**.

- **Water:** shallow wading with slow damage, lily pads and leaf rafts, bridges, honeycomb waterproofing, glass-bottle diving bell, ships, turtle ferry. Much good clay is underwater, so this is an early technology race.
- **Explorer cannon:** fires a scout in a padded clay ball, 200-2,000 blocks depending on gunpowder. Scouts can miss or splash down. Survivors map clay and lead to outposts. If the landing area has not been generated, the report waits. It can also launch raiders.
- **Flight:** firework rocket (fast, no steering), feather parachute, glider, bees, hot-air balloon, phantom-skin airship.

## 13. Hand companion

**[User]** Rides in the hand, can be thrown and helped around. Details are **[Proposed]**.

- One named companion at a time. He can also sit on a shoulder or hat, warns of mobs and points toward clay, ores or home.
- Hold to aim, release to throw. He walks back or answers a whistle. Bad landings knock him out instead of killing him, and a clay ball heals him.

| Gear | Throw effect |
|---|---|
| None | Distracts a mob |
| Needle pike | Sticks and stabs |
| Slime boots | Bounces between enemies |
| String | Grapples light items |
| Feather | Glides and scouts |
| Gunpowder pack | Drops a bomb and runs |

- He can pass through small gaps, pull levers, fetch items, act as a diplomat or spy, and found a city at a new deposit.
- He is the first one brave enough to approach you. His city may call him a hero, a madman or a kidnapping victim. He can later act as a biased interpreter.
- He gains skills from how you treat him. He never becomes a Fuser.
- A pouch of five soldiers. **Built** in 0.18.0.
- He is in the first playable version (section 18).

## 14. Player relationships

**[User]** The player is an unknown giant. Factions act on their disposition and change course when their efforts are futile. The details below were well received but are mostly **[Proposed]**.

### First meeting
1. **Alarm:** horns sound and everyone hides. Archers watch but hold fire.
2. **Watching:** scouts trail the player and scatter if noticed.
3. **Testing:** they leave something small, or a brave one pokes the player's boot and flees.
4. **A theory:** the city settles on an explanation and acts on it.

### Theories

| What they saw | What they decide | How they act |
|---|---|---|
| Player left clay or blocks | It feeds us | Leave out empty bowls, follow the player |
| Player stepped on someone | It's a disaster | Watchtowers, drills, evacuations |
| Player fought off a monster | It guards this land | Build closer to the player's home |
| Player took their clay | It's a thief | Hide stockpiles, set traps |
| Player ignored them | It's like weather | Carry on, keep a lookout |

Theories can be wrong, and cities can disagree. The player is never fully explained.

### Approaches

| Approach | What it looks like | It's working if |
|---|---|---|
| Avoid | Hide, camouflage, move away | The player stops finding them |
| Study | Trail, test, take notes | They learn something new |
| Trade | Lay out goods for a swap | The player leaves something fair |
| Recruit | Lead the player to an enemy or deposit | The player helps |
| Exploit | Steal, or trick the player into work | They profit and are not caught |
| Drive off | Warning shots, traps, blocked paths | The player leaves |
| Kill | Ambushes, siege weapons, golems | The player dies or stays away |

| Faction | Tries first | Then |
|---|---|---|
| Brick | Avoid | Drive off if the player comes too close |
| Terracotta | Trade | Exploit a careless player |
| Mud | Kill | Bigger weapons, then tribute, hiding or recruiting |
| Porcelain | Study | Recruit |

### Being swayed
- Each city keeps a confidence score per approach for each player. Each attempt changes it, weighted by what it cost.
- When confidence runs out, the city switches to the next approach that suits its faction. Success makes it bolder.
- Stubbornness varies: Mud needs many failures, Porcelain needs one.
- Changes are visible, such as a white flag or dismantled siege weapons.
- Grudges fade slowly. A divided city can split. Other cities can learn from the news.
- Scores update only on events and are stored per city, not per soldier, so this stays cheap.

### Danger [Agreed]
A village is a nuisance. A town is a threat to a careless player. A city with golems can kill a well-geared player.

### Other ideas kept from the first plan
- Titles such as The Rain Bringer, The Foot and The Clay Thief.
- Observation posts, warning signs, footprint museums and bad drawings of the player replace prayers and shrines. Worship is only a rare, strange theory.
- Bidding for help in battles, statues, a trophy museum and a library that records real world events.
- Friendly house guests, thieves who leave ransom notes, and roping down hated players (always escapable).
- A rare shrinking potion for walking their streets.
- Servers can disable theft and roping. Thieves never take named or enchanted gear.
- Other structures: kiln, snail-mail post, rail lines and one wonder per city (lighthouse, library or colosseum).

## 14b. City status

**[User]** Each city counts its people, resources, buildings and so on to judge its overall health, and uses that to decide what to do. One that was just raided or has no new supplies tries to travel to another city of its faction and join it.

**Built:** `city/status.rs` in the core. `City::status` gives the scores, `decide` picks the plan each day, and `Msg::Refuge` and `Msg::Merge` in `world.rs` find the friend and move everyone in. The game reads it from the city view. Numbers have defaults in `config.rs` (`StatusCfg`) until `[status]` is added to `balance.toml`.

## 14c. Diplomacy

**[User]** Rivals may make truces, and only then share a road. There should still be more war between cities, not less. The rest is **[Proposed]**.

**Built: truces.** `city/truce.rs` in the core. A city remembers rivals it fought, or that wanted the same clay. Now and then it sends one of them envoys (see below). Each side is as ready to talk as its faction is slow to raid (100 less `raid_percent`), and more so when worn down. During a truce neither raids the other. It lasts 9 days unless renewed. A city with no clay of its own may break one to take a partner's clay, and is not believed again for 40 days. Numbers have defaults in `config.rs` (`Diplomacy`) until `[diplomacy]` is added to `balance.toml`. Truces cost about 5% of all raids (227 to 215 a world over 200 days), so there is still plenty of war.

**Built: envoys you can see.** Two soldiers leave their work (`Job::Envoy`) and walk to the rival, stay for `talk_ticks`, and walk home. `Mission` in `city/truce.rs` holds the trip and who is on it. The rival hears of them only if one arrives, and the answer counts at home only once one is back, so killing both stops it. A rival who said yes is told that it is off when they should have been home (`Lapsed`), and raiders who set out after a truce was agreed are fought and not sent home (`turns_back`). A city sends nobody with fewer than 6 people, while raiding or moving, or while others are away, and does not raid a city its envoys are visiting. Older saves load.

In the mod, `View.envoys` lists trips near players. `Envoys.java` finds the way in legs of 24 blocks, only near players and at most 1 ms a tick, and takes over finished legs of a `Highway`. `Trip` works out where each one is, on the server and on every client, as `Scene` does for soldiers in a city, so movement is never sent. They are pictures: a hit or an empty hand goes through `Cities.touch`. `/clayfolk envoys` tries it out.

**Built in 0.15.0: alliances and tribute.** `city/alliance.rs` and `city/tribute.rs` in the core, `[alliances]` and `[tribute]` in the balance file. A truce renewed twice is an alliance. When an army marches openly, `Msg::Rally` asks the allies, who send people if they can be there in time. A city whose scouts see a much stronger rival prepare may send envoys with clay (`Mission.gift`).

**Built in 0.16.0: rumors.** `city/rumors.rs`, `[rumors]` in the balance file. Truces, envoys and caravans pass on what a city knows about players and rivals, a few steps at most and sometimes the wrong way round.

**Built in 0.16.0: daily life.** Java only. `Streets.java` is a map of a town with ways through it, `Life.java` is free time, `Errand.java` joins several walks into one, and `Works.java` holds where the store, water and gate posts are. Everyone's place is worked out from the time and their number on the server and on every client, and never sent. On the client, `Moves.java` has the movements and `Props.java` the heaps and stalls.

**Built in 0.17.0.** In the core: `avatar.rs` (what an avatar digs and owes), `lone.rs` (avatars that raid alone), `altar.rs` and `waking.rs` (things made at a wonder's altar), `hearts.rs` (golems' hearts, rain), `empire.rs` (unrest, rebellion, heirs, taking a side) and the Great Wall along an empire's border. In the mod: `AvatarWork.java` and `Breaker.java` (real digging at a player's speed), `Hunts.java` (an avatar after a player, the only thing that breaks a player's blocks), `Altars.java`, `Heart.java`, `Shrinking.java` and `Visitors.java` (a player as small as they are), `Found.java`, `Sights.java` and `Notes.java` (advancements and the field notebook).

**Built in 0.18.0.** In the core: `colossus.rs` (the pit, clay from the empire, at the head of an army), `settings.rs` (the world's game rules), `gather.rs` (peaceful worlds grow together) and holes in long walls. In the mod: `Colossus.java`, `Cradle.java` (the pit), `Shoulders.java` (who rides on giants), `PouchItem.java`, `Interpreters.java` and `Note.java`, `WorldRules.java`, `LongMend.java`, `Sight.java` and `Escort.java` (crowds, and helpers for an avatar with a load), `Murmur.java` and `Loudness.java` (sounds of a town).

**Built in 0.19.0: the way to the Underclay.** The design is [UNDERCLAY.md](UNDERCLAY.md), and who builds which part of the rest is in [UNDERCLAY-HANDOFF.md](UNDERCLAY-HANDOFF.md). In the core: `doors.rs` (where seeps are, from the seed, and which are open), strays that start at a seep, and a fourth layer of the mine in `city/mine.rs` that ends in a breach. In the mod: the package `under` (`Lands.java` is the map of the land below from the seed alone, `UnderGenerator.java` and `UnderBiomes.java` turn it into a world, `UnderContent.java` has the blocks, `Travel.java` and `Doors.java` are the way through a crack and back), and in `city`, `Seeps.java` (a seep, its vein and its well, laid when a player comes near, and a city's breach). `Rider` and `SoldierMob` remember the seep someone came up at.

**Built in 0.20.0: life below.** Two lanes built it at the same time; [UNDERCLAY-HANDOFF.md](UNDERCLAY-HANDOFF.md) says which did what.

- **A second world is a second core.** `ClayCore.start` takes `below`, and the core then reads `config/balance.toml` with every `[below.*]` section laid over it (`Config::parse_below`). The two cores know nothing of each other. What passes between them goes through the mod: a breach above becomes a `found` act below, a city's trust in players becomes `heard` acts (`Game`, `city/giants.rs: take_word`), and deeds are echoed both ways (`Cities.echo`, `Towns.echo`). `clay-sim --below` surveys the world below alone.
- **Towns below are not `Cities` at another scale**, which is what the plan said. They have a presentation of their own, the package `towns`: `Towns.java` (the second core, the acts, stalls, potter, inn, sisters, herds), `Town.java` and `TownSave.java` (lots round a hearth, saved as `clayfolk:towns` in the Underclay's data), `Plan.java`, `Jars.java`, `Palette.java` and `Raise.java` (round buildings drawn in code and raised block by block), `Wares.java` (what stalls sell), `Dweller.java` (the people). One unit of the core's map is four blocks. Walls, sieges, armies, giants, wonders and the screen of the fire are not shown below. Whoever builds the Legion in 0.21 has to add armies there.
- **Clays, loops, kiln, armour, animals** are in `under`: `Clays.java`, `RawClayBlock.java`, `Heat.java`, `Baking.java` with `KilnBlock`, `KilnEntity`, `KilnMenu`, `Armour.java` with `ClayArmourItem` and `MendRecipe`, and `under/beast` with its own spawner `Beasts.java`. The kiln bakes what is no recipe through `Baking.guest`.
- **Clay people of a clay, and baked ones.** `Rider` has `clay` and `baked` at its end, both optional in an item, so older items read as plain soft clay. `SoldierMob` keeps them in one synced number, `made_of`. `Rider.most()` is the health someone can have, and `Rider.rested` is what time does for someone carried. `CompanionItem.kiln()` is the kiln's guest. `ClaySkins.person(faction, look, clay, baked)` paints them.
- **The land's blocks are in the tag `minecraft:blocks_motion_no_leaves`.** Without that the game's height maps do not see them, and whoever arrives below comes out at the bottom of the world. `Travel.ground` no longer trusts a height map either.

**Built in 0.21.0: the Legion.** Two lanes again; [UNDERCLAY-HANDOFF.md](UNDERCLAY-HANDOFF.md) has the cut.

- **The package `legion`** is the Legion and everything it does to the land below. Nothing of it is in the core. `Legionary.java` is the one mob for guards, captains, those who stand in rows and those on a march. `Captive.java` is someone in a pen or someone who is led off. `LegionSave.java` keeps what a player has come near, as `clayfolk:legion` in the Underclay's data: forts, towers, the monastery, and whether the Unshaped is beaten.
- **Forts, towers and the monastery are not structures of the game.** Each has a plan worked out in code from where it stands (`Fort.block`, `Tower.block`, `Monastery.block`), and a place worked out from the seed (`Forts.site`, `Towers.site`, `Monastery.site`). They are put up column by column when a player comes near, as seeps are above, and they skip every block that `Placed.is`. So they also appear in land that was made by an older version.
- **A march** is in `Towers.march` and in the goal `Legionary.March`. It tells the towns' core `borrow` when someone is taken and `join` when they are brought back, so a town really has fewer people. A march only happens where a player is: nothing of the Legion is simulated far away.
- **Crazing** (`under/Crazing.java`, the second lane's) is one rule for everything baked: the baked animals, Old Crazing, and the Legion, whose `Legionary` calls `Crazing.tick` and `Crazing.harm`.
- **The bosses** are in two places. Old Crazing and the Bottle Kiln are mobs in `under/boss`, the second lane's, and `under/Lair.java` is Old Crazing's hollow, laid by the generator. `legion/Forts.java` puts the Bottle Kiln in the fort nearest the Great Kiln (`Forts.kilnFort`), says what it spits (`BottleKiln.spits`), and keeps whether it is out. `Lair.at` must never ask where the monastery is: `Monastery.site` asks `Lair.at`.
- **The Unshaped** is `legion/Unshaped.java`. It asks `Heat.is` for what is hot, as the kiln and the wild lump do.
- **One new block**, mended shards, is drawn by `mod/tools/legion_art.py`.

**Built in 0.22.0: courts and colours.** Two lanes once more.

- **Kiln parties are in the core**, which the Legion below is not. `crates/clay-core/src/legion.rs` keeps them with the strays (`World.strays.legion`): a party comes up at an open seep with a town within `[legion] range`, walks `walk` blocks each time strays move, and when it arrives the town gets the event `Kind::Kiln`, fought in `city/war.rs` (`kilned`). They only come when `settings.acts` is above 0, which is how many of the four great ones below a player has beaten. The mod counts them in `court/Acts.java` and sends the number with the other settings, to the world above only (`WorldRules.tell`). The towns below never hear of it.
- **Kilns above** are `city/kiln.rs` in the core: `City.kiln` is when it was built. A town builds one in `kiln_day` when it has `[kilns] umber`. `baked()` is what it does for soldiers, and `arms.rs` and `war.rs` ask `kiln.is_some()` for the wall and the rain.
- **Umber is the ninth ware**, `Ware::Umber`, added at the end so that saved caravans read as before. `spare` and `lacks` in `city/trade.rs` say who sells and who buys. What a block of clay buys of it is `[kilns] umber_per_block`, copied into the trade numbers when the balance file is read.
- **A party is shown by `city/KilnParties.java`**, and a town's kiln by `city/Kilns.java`. Neither saves anything. The soldiers are `Legionary.small`, the ox is the second lane's `KilnOx` at a third of its size, and each carries a tag with the number of its party, by which they are found again after a restart. `KilnParties.Core` is all it knows of the core, so that a test can stand in for it.
- **The package `court`** is the Kaolin Court: `Court.java` finds the one place for it from the seed (`Court.site`) and puts it up column by column like a fort, `Courtier.java` is its people, `CourtSave.java` keeps whether one of them was harmed and what became of the Empress, as `clayfolk:court`.
- **The Empress is the second lane's mob and the Court's to place.** `under/boss/Empress.java` is her and her fight. `court/Throne.java` puts her in the hall once (`CourtSave.throned`), gives her the hall as her home, tells her whether her Court was harmed (`Empress.courtHarmed`) and says what follows when she yields (`Empress.yields`). `Court.fell` is asked when anything dies. `CourtSave.empress` is `WAITS`, `YIELDED` or `FELL`, and `court/Acts.count` counts the last two as a boss beaten.
- **Glaze, the second lane's.** `under/Glaze.java` is the six glazes and their jars, `Glazing.java` what a jar is made of, `Grottos.java` where the pools lie (asked by the generator, from the seed alone), `RawGlazeBlock.java` the glaze in a pool. `Glazed.java` is glaze on armour: the component `clayfolk:glaze` on a piece, dipped or fired, and every power. `Glazed.worn(who, glaze)` counts pieces. The tag `clayfolk:ash_glaze_fools` is who ash glaze hides its wearer from.
- **The animals of the caves** are in `under/beast` with the others: `GlazeBeetle`, `KilnMoth`, `SherdCrab`, `LurkingJar`. `Beasts.grotto` brings them forth under the ground, counted apart from the animals of the land.
- **Armour of ironclay and porcelain** are two more `Armour.Set`s. Porcelain's ids say `kaolin_`.
- **The Wire and the Sponge** are `under/Tools.java`. `Tools.ofClay` says what the Wire harms twice: every living thing whose type is in this mod's namespace. The Sponge wets through `Crazing.Doused`, as a bottle of water does.
- **Clay people of ironclay and kaolin, and glazes on people.** `Rider` has `glaze` at its end: 0 for none, the glaze's number once it is fired on, and the same below zero while someone is only dipped. `DipRecipe` dips, and the kiln fires through `CompanionItem.kiln()` as it bakes. `SoldierMob` keeps clay, baked and glaze in the one synced number `made_of`.

**Built in 0.23.0: the Great Kiln.** Two lanes once more.

- **The ending is a fifth act.** `Settings.acts` goes to 5 and `Settings::ended()` says so. Then `step_legion` sends every kiln party away, `World::step_seeps` in `doors.rs` gives each deposit within `[doors] refill_range` of an open seep `refill` pieces a day back up to what it began with (`strays.totals.refilled`), and a stray who runs out of patience goes home at `home_percent` instead of crumbling (`strays.totals.home`). `tests/ending.rs` has it. `clay-sim --acts 5` prints what came of it.
- **The mod tells the core** through `court/Acts.count`, which is 5 once `Great.ended` holds, whoever of the four still stands.
- **The package `great`** is the Great Kiln. `Great.java` finds its place (`Great.site`: where `Lands` has it, on the highest ground under it), puts it up column by column like the Court, and keeps the door: `Great.seat` sets a cone into a `ConeSeatBlock`, and the fourth unseals it. `GreatContent.java` has its six blocks, drawn by `mod/tools/legion_art.py`. `GreatSave.java` keeps everything with the world as `clayfolk:great_kiln`.
- **The Kiln King is the second lane's mob and the Great Kiln's to place.** `under/boss/KilnKing.java` is him and his fight, `VentBlock.java` the vent in the floor, `GlazeRun.java` the glaze that runs from him. `great/Hall.java` puts him in the hall once (`GreatSave.throned`), gives him the hall as his home, and sets his two hooks: `KilnKing.calls` wakes the nearest who sleeps in the wall, or makes one more of the Legion when none is left, and `KilnKing.broken` is `Ending.broke`. A test of the King that lets him break swaps the hook for its own King, as `KilnKingTests` does, or the whole test world is after the ending.
- **Twelve of the Legion sleep in its wall.** A `Legionary` has `deep`: one who sleeps deep is woken by nobody's coming near, only by a blow or by `rouse()`, which the King's call uses.
- **`Ending.broke`** is the one place where the King is broken. It writes it down, thanks every town, and tells everyone. What follows is asked for through `Great.ended(level)`, which is true in every level of the world: `Legionary.out` is set to it, so each of the Legion stands and cannot be woken; `Forts.tick` mans nothing and opens the pens; `Towers.tick` puts the fires out and sends no march; a `Captive` who is led turns round. The second lane's `Baked.out` is set to it as well, in `GreatContent.register`: where it holds, everything baked that is an animal or one of the two baked bosses stands as a statue (`Baked.cold`, `Baked.still`), and `Beasts` brings forth none in the dry lands.
- **`Ending.darken`** runs once when a player is next at the Great Kiln: embers out, the stack opened to the sky (`Great.flue`), and the floor over the pool turned to cracked floor, which can be dug.
- **`Pool.java`** opens the First Pool. `Pool.CELLS` is every place of it in the order of the work. `Pool.work` takes work and breaks or fills blocks for it, six to a block; the tick gives one for each hand each second while a player is there. `Pool.count` asks every 200 ticks which towns in sight trust a player and keeps them in `GreatSave.friends`, as `b` or `a` and the town's number. `Hand.java` is one of those who work, and one who has risen: neither is saved or counted.
- **Someone of first clay** is `Rider.FIRST`, the sixth clay, with `Rider.arms` at the record's end for what they have taken up. `SoldierMob` keeps the arms in two more bits of `MADE_OF`, and `rearm` goes to the next. `Pool.first` lets one rise for a player, once (`GreatSave.risen`). `Interpreters.FIRST` stands in for the city they are not from, and skips the days of learning.
- **First clay, the second lane's.** `Clays.FIRST` is the fifth clay, beside `Clays.ALL` and not in it, so nothing that loops over the four builds or bakes with it. `Armour.FIRST` is its armour, beside `Armour.ALL` in the same way: a `crafting_transmute` recipe from the ironclay piece, and `Armour.mend` for a worn piece on a block of the tag `clayfolk:mends_first_clay`.
- **By a seep above**, `Seeps.wellUp` puts one block of clay every `WELLS_UP` ticks while the core's acts are 5.
- **The colours below**, since 0.23.1, are worked out from the clay above: `CLAY` and the lines under it at the top of `mod/tools/underclay_textures.py` for the blocks of the land, and `SLIP` and the biomes in `mod/tools/underclay_data.py` for water, sky and haze. Both scripts write the same files again from those numbers, so a change of colour is a change there and one run of each. The map colours of the blocks are in `UnderContent`.
- **The order of the tests is fixed** by `test/mixin/BatchOrderMixin` in the test mod: the usual environment first, then the others by name. Without it the game runs the environments in no fixed order, and the tests of the cities, which go by the time of day at which the run began, fail when something ran before them.
- **A test that breaks the King** runs in its own batch: `@GameTest(environment = "clayfolk-test:after_the_king")`, from `src/gametest/resources/data/clayfolk-test/test_environment`. While it runs the whole test world is after the ending, and it puts everything back.

## 14d. Trade, letters and wonders

Built in 0.13.0. The rules are in the core: `city/trade.rs`, `city/letters.rs` and `city/wonder.rs`. The numbers are in `[trade]`, `[letters]` and `[wonders]` of `config/balance.toml`.

- **Goods** (`city/goods.rs`) hold what a city has besides clay. What comes from outside is counted as arrived, so the clay ledger still balances.
- **Everyone on the road** is a `Trip` in the mod: envoys, caravans, robbers and runners. Server and clients work out where they are from the same few numbers.
- **A letter** is only paper in the mod. The core keeps the list of letters that are out, so none counts twice and none can be made up.
- **Wonders:** one kind per faction, one per great city, and never at the same time as an avatar.

## 14e. Wars

The rules are in `city/campaign.rs`, the fighting in `city/war.rs`, the numbers in `[campaigns]`. In the mod, `Host.java` is the army outside, `Arms.java` the weapons by the fire, and `Siege.java` the fight, which takes over the soldiers who already stood there.

- **Reasons:** needs clay, a grudge, or riches. **Goals:** a deposit, to rule, to destroy.
- **Rule** is one field, `overlord`. `liege()` is who a city answers to, and `friends_with` covers everyone under the same ruler.
- Clay in weapons is part of the ledger and comes back if a war is called off.

**What armies carry** is in `city/arms.rs` and `[arms]`. `Kit` is everything an army takes along, and `Kit::clay` must count all of it.

- `Mix` is swords, bows, shields and pikes in percent. `BEATS` says who beats whom, `edge` turns that into skill, and `reach` is pikes against giants. A city leans towards the answer to `Foe`: what its scouts saw, or what last attacked it (`faced`).
- `open_with` plays engines and fusers before the fight and gives an `Opening`, which goes into the news as it is.
- In the mod, `Troops` turns a mix into soldiers, `Rig` is anything big made of wood, and `Shot` a stone or bolt in the air. `Siege.work` runs them. The outcome is always the core's.

## 14f. Outposts

The rules are in `city/outpost.rs` and `[posts]`, the world side in `Outposts.java`. Those who live there have `Job::Post`, raiders `Job::Foray`, and everyone away from home is covered by `AWAY`. A half-built wonder holds up the next district, but only for twice as long as it should take. `city/supply.rs` and `[supply]` are the caravans to outposts and to friends in need, which use the same fight on the road as trade caravans.

## 14g. Tiny tools
`city/tools.rs` in the core, `Tool.java` and `Rack.java` in the mod, and `[tools]` in `config/balance.toml`. A tool is one ball of clay. People borrow one when a job starts and put it back when it ends, so nothing moves when there is none. Whoever makes one is a builder whose target number comes just after the wall's. With tools, 60 worlds of 400 days had 4.2 great cities each instead of 3.7.

- **Players' tools:** `city/gear.rs`, `Loans.java`, `BigTools.java`, `[gear]`. One of each kind, carried by four.
- **Mines:** `city/mine.rs`, `[mines]`. Flint, copper and iron, and the smith.
- **Bucket lines:** `city/callup.rs`, `Brigade.java`, `BucketLine.java`. `Act::Call` keeps people at home for a while.
- `Placed.java` remembers which blocks players place, from 0.15.0 on. `Placed.near` also counts beds, chests, torches and the like as built.

## 15. Walls

**[User]** Something like a Great Wall eventually. Details are **[Proposed]**.

**Built:** `city/walls.rs` in the core counts how much of a wall is up and what it is made of. The mod decides where it stands: `Wall.java` (looks and pathfinding), `Ring.java` (one city's wall), `Walls.java` (building it) and `LongWall.java`. Long walls are built in 24-block legs, only near players. **[User]** A developed city must at least be starting on a small Great Wall around its base when it has the materials, mostly cobblestone: a new city switches to it at once, and `start_percent` of it goes up without waiting for a full store. Heights are lower than proposed below: 1/2, 3/4, 1 1/4 and 1 1/2 blocks, about three soldiers tall at most. **[User]** Walls must stop other factions from jumping over unless they are destroyed, gates open only for members, and in war others go for the gates, but not always (Trojan horse, false diplomacy, backdoors). Built: wall blocks are mini blocks with the `part` state (`wall` or `gate`) and the owner's faction in the block entity. `MiniBlock.getCollisionShape` makes them 1.5 blocks tall for soldiers who do not belong there and 2 for all giants, and `WallPaths` keeps both from planning a way over. `Gates.java` swings gates. **[User]** They open for the city's own people, envoys, harmless strays, companions and any player the city is not hostile to, and stay shut to rivals. Long walls have the same gates (`LongWall.Stretch`, saved with the world). **[User]** A long wall's gates are shut to rivals too, and people boxed in with no way home join the city that owns the wall or die. `Boxed.java` finds out who that is, since only the mod knows where walls stand, and `city/boxed.rs` decides (`[boxed]`): they wait half a day at the gate, always join under a truce, and otherwise by how stubborn their faction is. `Route.Pass` says whose gates a path may use. Soldiers who are only drawn do not have a path to everywhere, so `Around` works out a way past walls from their positions alone, the same on the server and every client. Where a soldiers' path or a road crosses a ring, the column becomes a gate. `city/siege.rs` in the core picks the way in and whether the city falls for it (`[siege]` has defaults in `config.rs`), and `Siege.java` acts it out. **Not built:** signal fires, patrols, tolls, ladders, and siege tools other than giants. Balance numbers have defaults in `config.rs` until `[walls]` is added to `balance.toml`.

**Districts, also built:** a city whose great wall is whole and whose homes are nearly full opens districts without end (`[districts]` in `balance.toml`, `city/growth.rs`). Three make it a great city, which is the gate for the endgame projects. In the mod, `Site.quarters` holds the fires of the extra districts, `Site.fire` says which one a place belongs to, and `Site.outer` is the second wall. `distanceTo` is to the nearest fire, and `fromCenter` to the first one. `Scene.Home` gives each soldier a fire to live at. The core's `--great` survey counts how many worlds get great cities.

**The avatar, also built:** the third kind of golem (`AVATAR` in `city/golems.rs`). Its extra rules are there too: `gems`, `likeness` (chosen when shaping begins), `avatar_after` (the rest after losing one) and `avatar_day` (diamonds found, clay hauled). `Act::Gems` takes diamonds and `Act::Shape` starts one for testing. In the mod, `Builder.statue` puts up `buildings/avatar.json` as shaping goes on (counted as a drawing, so it costs no clay), and `Director.duty` decides what it does: hunt, walk with a friend, fight monsters or make its rounds. The client makes players' skins over in clay in `ClaySkins`, and the mod's only mixin keeps a copy of each skin as it is downloaded. The mixin is optional: without it, downloaded skins fall back to the makers' look.

**What is left, who builds it and in which order:** `docs/PLAN.md`.

**Wonders, also built:** one kind per faction (**[Proposed]**, in the plan the user approved). `city/wonder.rs` in the core holds clay, the rare thing and what a wonder does. `Goods` in `city/goods.rs` is the store for anything a city keeps besides clay; stone and wood go through `donate` instead. In the mod, `Marvel.java` draws the four buildings in code, `Wonders.java` raises them piece by piece as the core says and shows what they do, and `Chronicle.java` keeps the history that a library copies into a book. A wonder is a building in `Site.buildings` that counts as art, so it is neither paid for nor mended like a home: missing pieces are told to the core with `Act::Chip`.

**Groundwork for what comes next:** `City::friends_with` (core) and `CoreView.Brief.friend` (mod) are the one place that says who stands together: the same faction, or the same `overlord`. Nothing sets `overlord` yet. New saved data about a site goes into `Site.More`, as `Site.CODEC` is full. Every section of `config.rs` is now in `balance.toml`, and a test checks that they agree.

**Agreed order from here:** ~~the avatar~~ (done:player-sized, a copy of the player if they know them well, one per great city, built in public over many days for a lot of clay and rare materials, about a match for a player in diamond armour, used as the city's opinion suggests, never breaking player builds or attacking while they are offline), then one wonder per city, then empires, then the colossus.

**[User]** Clay people can carve out the inside of trees for a base, or live in tree houses in the leaves or on top, reached by ladders, spiral stairs or a string. **Built:** Java only. `Trees.java` finds a tree and decides whether it may be used, and `TreeHome.java` works out the plan from a few numbers, which are also the building's name in the save (`tree/stairs/3/1/minecraft:oak_log`: kind, height in blocks, trunk width, wood). **[User]** There is no cap on tree homes: each new home rolls between a tree and the ground, and forest camps mostly pick trees. The odds are in `Trees.chance`, by trees around the fire: 1 to 3 give 8%, 4 to 7 give 30%, 8 to 14 give 65%, 15 or more give 85%. A tree home takes the place of a hut or tower in the town plan, so clay, repairs and raids treat it like any other building. A `Blueprint` may now have a `way` in, which `Scene` follows in the open (`CLIMB`, `WATCH`) with exact heights. Only natural trees count: a trunk on soil, leaves that are not `persistent`, nothing else touching it. **Not built:** bridges between trees, and homes in branching trees such as acacia.

**Streets and roads, also built:** Java only, since they cost no clay. `Road.java` is one stretch (looks and laying), `Roads.java` decides where they go, and `Highway.java` saves the road between two settlements in 24-block legs. Road blocks are mini blocks with the `path` block state, which goes off when a player edits one. Buildings avoid them, and walls leave an opening for them. **[User]** Roads join settlements of one faction only, except that a road already begun stays when one end is taken over. The core has no takeovers yet, so only a test covers that. **[User]** Rivals who make a truce are joined by road too (section 14c). If they fall out, what was laid stays but nobody adds to it. **[User]** Water is crossed on lily pads (trails) or simple floating wooden bridges. These sit on the water, which never changes.

| Stage | Wall | Height |
|---|---|---|
| Settlement | Stick fence | 0.5 block |
| Village | Dirt and logs | 1 |
| Town | Stone, gates, towers | 2 |
| City | Thick wall with walkway | 3 |
| Empire | The Great Wall, linking several cities | 3-4 |

- A city wall needs about 250 blocks, mostly dirt and stone. Clay is only for gates, towers and repairs.
- Signal fires, patrols, tolls and night closing. Old inner walls are reused, and abandoned ones decay.
- Walls go around player builds, never through them.
- Attackers use ladders, siege towers, tunnels, Fusers, catapults, drains, bribes or golems.
- Finished sections have no ongoing server cost.

## 16. Ideas that were replaced

Do not follow these if they turn up in old notes:
- Plain Java core first: replaced by Rust.
- 50,000-soldier target: replaced by a 5,000 limit and 10,000 stress test.
- Ordinary soldiers as real entities near players: replaced by orders sent to clients.
- Giants with breakable limbs and pull-out hearts: replaced by one health bar.
- Players as gods, with prayers and shrines as the normal relationship: replaced by the unknown giant.
- A camp becoming a village within 30 minutes: replaced by the pacing in section 18.
- Prototype starting with 10 soldiers and reaching village at 20: replaced by the growth table in section 8.

## 17. Unfinished and open

The first playable version runs on Minecraft 26.4.1. It has been tested on Linux only, by automated tests.

Still to decide, now that there is something to look at:
1. Combat feel and art style. The current look is Claude's.
2. Server settings.

To settle by testing:
- Whether the clay costs and upkeep produce the intended mix of stalled, growing and collapsed camps.
- How long a camp takes to become a village. The aim is several in-game days.
- Whether moving camps prevents mass starvation without making cities common.
- Whether predator losses slow small camps without wiping them out.
- How players select and hit soldiers that are not entities. The server should check hits against the calculated position.
- Drawing speed with thousands of mini pieces.
- Native library loading on real game hosts, and Java 25's native-access settings.

## 18. First playable version and build order [Built]

Choices Claude made while building stages 4 to 8:
- All four factions are in, not only Terracotta and Mud.
- Drive off and appease were added to avoid, study, trade and kill.
- Ordinary soldiers are drawn by the client. A real mob is borrowed from the city when it has to deal with a player, and returned afterwards.
- Staying crouched lets a player get close without a panic. Crouching twice quickly is a greeting.
- A companion comes from a volunteer or a naked stray. A snatched soldier also works but costs trust.
- A city's theory about a player appears as a large drawing in the village.
- Chickens carried patrols from village size up. Since 0.15.0 there are nine animals, see section 21.
- Broken homes are mended from the camp's own clay (`Repair.java` in the mod, `damage` in the core), and won raids wreck homes. The user asked for this and for faster towns and wars, so camps look 60 to 90 days ahead for clay instead of 100 to 150, rest 3 days between raids, and villages start wars without needing clay.

The first version is one small story: *you find a camp, they notice you, and what you do changes how they treat you.*

| Include | Save for later |
|---|---|
| One camp that can grow into a village | Towns, cities and the Great Wall |
| Finding, digging and hauling clay | Outposts and trade between cities |
| Huts built piece by piece | Large buildings and wonders |
| Terracotta and Mud | Brick and Porcelain |
| Avoid, study, trade and kill | Recruit, exploit and drive off |
| Gestures, picture signs, trade mats | Interpreters, letters and rumors |
| Basic soldiers and archers | Fusers, siege weapons and giants |
| Hand companion, with throwing | His gear and skills |
| Foxes, cats and rain as dangers | Other predators |
| Chicken as the only mount | Other mounts |

| Time | First session |
|---|---|
| 0-10 min | Player finds footprints, a dug-out clay patch or a small fire |
| 10-20 min | Player finds the camp, and they panic and hide |
| 20-40 min | First hut goes up. A trade mat or an arrow appears |
| 1-2 hours | They settle on a theory. One may climb into the player's hand |
| Several in-game days | It becomes a village, or packs up and leaves |

### Build order

1. Rust core and balance simulation, without Minecraft.
2. Java-to-Rust bridge in a Fabric 26.4 mod.
3. Mini block prototype: place, break, save, render. This is a high-risk part, so test it early.
4. One soldier shown on the client from server orders, plus the hand companion.
5. One full loop: find clay, dig, haul, build a hut.
6. Growth from camp to village, moving camps, city screen and donations.
7. Player theories and approaches, gestures, picture signs and trade mats.
8. Archers, basic faction fights, foxes, cats, rain and the chicken mount. **First playable version ends here.**
9. Shields, pikes, more predators and mounts.
10. Rafts, bridges and the explorer cannon.
11. Fusers, catapult and golem.
12. Diplomacy, letters and rumors, walls, wonders, rockets and the colossus.

## 19. Stage 1: the simulator (done)

This was the original brief. Results are in `README.md`. Stages 2 to 8 are also done. Next is stage 9.

Create a Rust workspace with a Minecraft-free core library and a command-line simulator. Suggested names: `clay-core` and `clay-sim`.

The simulator should:
- Place 100 camps of 5 soldiers across a 10,000x10,000 block map with random clay deposits.
- Run 200 in-game days (24,000 ticks each), driven by events rather than by updating every soldier each tick.
- Model scouting, digging, hauling, births, upkeep, building, outposts, moving camps, a simple predator loss rate and simple clay wars.
- Read every number in section 8 from a config file.
- Take a random seed and thread count.
- Report how many camps stalled, grew, moved, fought or collapsed, plus population over time and clay use.
- Time 5,000 and 10,000 active soldiers separately.

Done when:
- The same seed gives identical results with 1, 4 and 8 threads.
- Clay is conserved: starting clay equals clay in the ground, stock, soldiers and buildings, plus clay used up. Count any renewable clay as added.
- Most camps finish as settlements or villages, and cities are rare.
- Results are reported as measured, with the machine's CPU and core count.

Tune the balance numbers from those results before starting the Fabric mod.

## 20. Communication [Agreed]

**With each other:** news travels physically, so players can see it, stop it or carry it.

| Method | Range | Used for |
|---|---|---|
| Chatter and gestures | Same street | Gossip, warnings |
| Horns and drums | Whole city | Alarms, musters |
| Signal fires | City to city | Giant, attack, help |
| Runners and snail mail | Any distance, slow | Trade offers, treaties, rumors |

Rumors drift as they spread. "The giant took a clay block" can become "the giant eats houses".

**With players:**
- Body language: cowering, waving, pointing, shaking spears, a white flag.
- Picture signs over heads or on boards.
- Arranged objects: goods on a mat are an offer, a line of sticks means "don't cross", a broken clay figure of the player is a threat.
- Mumbling voices with different tones for fear, anger and curiosity.

**Players answer with normal actions, not a dialogue menu:** placing or taking items, crouching, putting a weapon away, holding out an open hand. Clay people can misread them.

**Learning:** signs start out strange and become understandable with contact. A trusted city may train an interpreter who writes short, broken notes ("Giant. Bring clay. We give shiny."). That is the limit: no fluent conversation.

Each message is one small server event. The client draws signs and plays sounds.

## 21. Predators and mounts

### Predators [Proposed]

| Predator | What it does | How they cope |
|---|---|---|
| Cat, ocelot | Stalks lone soldiers | Groups, fish as a bribe |
| Fox | Snatches one and runs | Night watch, rescue parties |
| Chicken | Pecks and scatters supplies | Fences, taming |
| Spider | Climbs walls at night | Torches, tower archers |
| Frog | Swallows scouts near swamps | Decoys, longer routes |
| Axolotl | Hunts in water | Rafts, bridges |
| Silverfish | Tunnels into stores | Stone floors, guards |

- Rain softens unfired clay and floods can wreck a camp.
- A predator takes one or two soldiers and leaves. It should not wipe out a camp alone.
- In unloaded areas, attacks are only a small loss rate. Nearby, only a few real animals hunt at once.
- Players can earn trust by chasing predators off, or cause disaster by bringing a cat. Persistent predators get names, warning signs and bounties.
- Mud hunts them for trophies, Terracotta pays players to remove them, Brick walls them out, Porcelain befriends them.

### Mounts
**Built in 0.15.0:** `city/animals.rs` and `[animals]` in the core, `Riders.java` in the mod. All nine below, but without names, special moves, trade in animals or underwater digging.

**[User]** Clay people ride tamed small creatures. Any city can tame anything, and factions are better with their favorites. The details are **[Proposed]**.

| Mount | Good at | Drawback |
|---|---|---|
| Chicken | Cheap, flutters down from heights | Panics |
| Rabbit | Fast scouting and messages | Hard to steer, carries little |
| Fox | Night raids, stealing | May wander off with loot |
| Cat | Elite cavalry, scares creepers | Obeys when it feels like it |
| Frog | Swamps, leaping walls | Slow on dry land |
| Axolotl | Underwater clay digging | Useless on land |
| Spider | Climbing city walls | Hard to control in daylight |
| Silverfish | Tunneling under walls | May attract more |
| Bee | Flying scouts and lancers | Dies after one sting |

| Faction | Favorites | Special move |
|---|---|---|
| Mud | Frog, spider | Tongue grab, dropping from ceilings |
| Terracotta | Rabbit, chicken | Long caravans, gliding deliveries |
| Brick | Cat, silverfish | Guard patrols, tunnels under attackers |
| Porcelain | Bee, axolotl | Aerial scouting, underwater digging |

- Foxes are nobody's favorite.
- Taming steps: study it, catch it with bait and a pit, break it in, then keep it in a stable with food. Riders bond with mounts and get names.
- Favorites take fewer attempts, injure fewer riders and eat less. Only that faction gets the special move.
- Local animals limit what a city can tame, so mounts can be traded, stolen or fought over. Skills can spread through riders who join or are captured.
- Players can gift or free animals. Clay people may try to tame the player's cat, or the player.
- **Technical rule:** a wild animal is a normal mob. A tamed one becomes part of the simulation, like soldiers, and can turn wild again if its rider dies. Never permanently take pets or named animals.

## 22. Sources

- https://www.curseforge.com/minecraft/mc-mods/clay-soldiers-reborn
- https://www.curseforge.com/minecraft/mc-mods/clay-soldiers-world
- https://fabricmc.net/2026/12/08/264.html
- https://www.linenide.com/docs/guides/minecraft-26-4-for-modders
- https://www.linenide.com/docs/porting/26-3-to-26-4
- https://github.com/ellipog/calcite/releases/tag/v1.0.0
- https://github.com/Pumpkin-MC/Pumpkin
- https://github.com/harryoconnor/mimic-engine
- https://www.curseforge.com/minecraft/mc-mods/rust-engine
- https://github.com/riyadmondol2006/minecraft-server-rust-rewrite (mcrs-accel)
- https://modrinth.com/mod/pathweaver (async pathfinding results)
- https://github.com/unknown-wq/minecolonies (colony scaling: 8x citizens cost 11.5x tick time)
- https://www.redblobgames.com/blog/2024-04-27-flow-field-pathfinding/
- https://www.javacodegeeks.com/2026/12/foreign-function-and-memory-api-vs-jni-vs-jextract-safety-speed-and-a-real-example.html
