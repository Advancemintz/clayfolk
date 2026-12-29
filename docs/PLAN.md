# Clayfolk: your five changes

## Context

You asked for five changes: clay people made of real dyed clay, a town that looks alive, walls with natural shapes, wonders with a purpose, and avatars that matter. This plan replaces the old release plan as the next work. Empires, the colossus and the rest of the outline come after it.

**Your answers**
- A crafted group in a colour that already has cities joins that colour.
- Avatars really mine, at the speed of a real player. They go into mineshafts or dig their own to find rare ores.
- An avatar out alone also breaks what you built.
- The city uses the altar, and so do you if they trust you.

**Rule that changes:** until now nothing ever broke a player's builds. From now on, one thing can: an avatar hunting a player its city hates. Everyone else still leaves your blocks alone.

## Who does what

| | Work | Pull requests |
|---|---|---|
| **Me (Maya)** | Merge what is waiting. Lay the groundwork. Lone avatar raids and hunts (5b). Balance, docs, releases | Straight to `main`, as now |
| **Priya** | 1. Looks: dyed clay skins, colours of buildings and flags, dye recipe | 1a skins, 1b town colours and recipe |
| **Nora** | 2. Daily life | 2a walking and streets, 2b work and free time |
| **Leo** | 3. Natural walls | 3a shapes and borders, 3b stepping |
| **Theo** | 4. Wonders and altars | 4a any wonder for any city, 4b altars and crafting |
| **Sam** | 5a. Avatar mining, felling and hauling | One |

Everyone finishes and pushes what they have open first. Then they start on their share, from a `main` with the groundwork in it.

## Step 1: clear the queue (me)

One at a time, each with the full checks: **#24** (soldiers stop short), **#16, #18, #27** (tools, in that order), **#20** (Leo's supply caravans; Sam's #17 is already closed), **#19** then **#23** (alliances, tribute), **#21** (mounts), **#25** (outline), **#22** (tree bridges).
- #19, #23 and #22 have conflicts, which their authors fix.
- #22 also waits until bridges keep a one-block gap from players' blocks.
- Together these add great cities and wonders, so I tune after the last one. Target: about 4 great cities per world by day 400, as now.
- This goes out as **0.15.0**.

## Step 2: groundwork (me)

- **Sixteen factions.** `[[factions]]` in `config/balance.toml` grows from 4 to 16, one per dye. The first four keep their number and nature so old worlds load: Brick becomes red, Terracotta orange, Mud brown, Porcelain white. The other twelve get their own mix of warlike, curious, trading or shy.
- **Colours of new camps** (`found_camp` in `strays.rs`): about one in three takes the colour of a neighbour, the rest any other. With 16 instead of 4, fewer cities would be friends, so this number keeps wars and long walls near today's level. I measure it.
- **`Act::Found`** gets an optional colour, for Priya's recipe.
- **`Placed.java`:** remembers which blocks players place, saved with each chunk. Blocks placed before this version can't be known, so near beds, chests, torches, doors and other made blocks everything counts as built.

## The five changes

### 1. Real clay people (Priya)
- **Shape:** a small player. `SoldierRenderer` drops the big head and uses the player model `AvatarRenderer` already has.
- **Skin:** made when the game starts, like `ClaySkins` does for avatars: Minecraft's own clay texture, stained with the faction's dye, with a pressed-in face and thumb marks. No clothes that look like brick, mud or terracotta. It follows resource packs. Strays are plain unstained clay.
- Brutes, golems, avatars, the item in your hand and the map colours use the same stain.
- **Towns:** four building styles stay (`Faction.java`), spread over the 16 colours. Roof, cloth and flags take the faction's dye, so you can tell whose town it is.
- **Recipe:** clay soldier + any dye = a stained soldier, which keeps its name. Set four down together, as now. A new colour starts a new faction, and a known one makes your camp part of it. In a mixed group the most common colour wins. Undyed groups get a random one.

### 2. A town that looks alive (Nora)
Today people slide in straight lines, and those with nothing to do circle within three blocks of the fire. Everything stays worked out from the time and each person's number (`Scene.java`), so it costs no network traffic.
- **Walking:** along streets and around houses, each at their own pace, turning before they walk, keeping right and not standing inside each other. New `Streets.java`, built from the paths in `Road.java`.
- **Work you can follow:** diggers fill a heap at the pit, haulers take from it to the store, builders fetch bricks there and work at the wall or house really being built. Each has their own movements, for example swinging, lifting, laying and carrying.
- **Free time:** new `Life.java`. They talk in pairs, sit by the fire, sweep, carry water, trade at a stall, stand guard at the gate, and watch travellers and you go by. Morning, midday and evening look different, and people stay indoors in rain.
- **Limit:** a city of 400 in view must not cost noticeably more frame time than now. It is measured before and after.

### 3. Natural walls (Leo)
Today `Walls.Plan` aims for points on a circle, and `Around` treats every city as a circle.
- **Shape:** each city gets its own outline from its number: bulges, corners and straight runs, always outside its houses. No two are alike.
- **Borders:** the outline is drawn out to a shore, river or cliff that is close enough. There the wall ends in a tower and the water or cliff does the rest. A border counts only if nobody can simply walk around it.
- **Stepping:** the top follows the ground in quarter-block steps, and bigger drops get proper stairs with a tower at a cliff. Nothing floats, and gaps under it are filled.
- `Around.Round`, `Gates`, `Siege` and `Roads` use the real outline rather than a radius.
- Long walls between cities use the same stepping and borders.
- Standing walls keep their shape. A city's next wall gets the new one.

### 4. Wonders with a purpose (Theo)
- **Any wonder for anyone:** a great city picks the one it needs most and can get the rare material for. A threatened one picks the Bell, a warlike one the Colosseum, and so on. Each further three districts allow another, so the greatest cities can own all four.
- **An altar in each,** where the city makes advanced things. New `city/altar.rs` in the core, a new altar block and screen in the mod.
- **Avatars are made only at an altar** of a finished wonder. Their number stays near today's 1 per world, by making the diamonds easier to find.
- **Each wonder has its own specialty:**

| Wonder | Its people get | Made at its altar |
|---|---|---|
| Bell | More defenders | **Listening ear:** set in a wall, it hears raiders early |
| Lighthouse | Farther scouts | **Waking lump:** clay that keeps digging by itself for a while |
| Colosseum | Better fighters | **Champion's clay:** makes one soldier much stronger |
| Library | Easier peace | **Memory tablet:** passes a fallen worker's skill on |

- **You,** if they trust you: right-click the altar, put in clay and materials, and come back when it is done. You get the same things for yourself or your companion, but not an avatar of your own. Without trust they chase you off.
- Raiders who win can loot the altar.
- Priya had planned the ear, lump and tablet. They move to Theo, who takes over any notes on them.

### 5. Avatars that matter
**5a. Mining and hauling (Sam).** New `avatar.rs` in the core, `AvatarWork.java` in the mod.
- It digs for real, at the speed Minecraft gives a player with the same pickaxe or axe, and needs time to walk and unload. It carries as much as a player's full inventory.
- It takes what the city lacks: a hill for stone, whole trees for wood, clay too far or too deep for the others. For iron, gold and diamonds it looks for a cave or mineshaft within reach, or digs its own stairs down with torches.
- It stays 16 blocks away from anything a player built (`Placed.java`) and never takes a protected area such as spawn.
- **When nobody is near,** Minecraft doesn't load that land. The core then counts what it would have dug at the same speed, and the holes are made, a little at a time, when someone comes back. Rare ores then come from the usual amounts at that depth.
- A server setting limits or turns off real digging.

**5b. The lone raider (me).** In `city/war.rs` and `Director.java`.
- **Against cities:** a warlike great city may send its avatar alone, with no army and no demand. It can wipe out camps, villages and many towns. Great cities with walls, giants and pikes can beat it. It then drops clay and gems.
- **Against you:** if a city hates you, its avatar may come for you, wherever you are within its reach. You hear a horn first and have some minutes.
- **It breaks blocks** in its way at the speed of a player: walls, doors and fences you built. Broken blocks drop as items.
- **My limits:** only while you are online and in survival. Never chests or other containers, beds or anything it can't mine. It gives up when badly hurt, when you get away or at the end of the night, and then rests for days. The game rule `mob_griefing` and a setting of our own turn block breaking off.
- About as tough as a strong mini-boss: hard in iron, fair in diamond.

## What touches the same files
- Priya and Theo both use the avatar's look: Priya's 1a goes first.
- Sam's 5a and my 5b share `GolemMob.java`: Sam's work goes in new files, and I merge first.
- Nora's streets use Leo's gates: Leo changes `Around` in 3a, and Nora only reads from it.
- One owner per file otherwise, small additions only in `Cities.java`, `Director.java`, `config.rs` and `city/mod.rs`. Version, README, HANDOFF, `balance.toml` and natives stay mine.

## Releases
- **0.15.0:** the queue from step 1.
- **0.16.0:** groundwork, colours, natural walls and daily life.
- **0.17.0:** wonders, altars and avatars.
- A late part moves to the next release. You get each jar with pictures and what was and wasn't tested.
- Then empires and rebellion, the rest of living walls, and the colossus. Leo's living walls, Nora's second half of mounts and Theo's rumors pause unless they are nearly done.

## What approving this allows
- I send Leo, Priya, Sam, Nora and Theo their share, answer their questions, and put this plan in `docs/PLAN.md`. I start no other sessions.
- I merge what passes my review and tests, as you already said.

## Verification
1. **Core:** same result on 1, 4 and 8 threads, the clay ledger balances, Clippy clean, a test for each new rule. A 0.14 world still loads, with its four factions in their new colours.
2. **Server tests** normally, with the core missing and from the finished jar. New ones: crafted colours join or start a faction; no wall crosses a house or floats, and none leaves a walkable gap at a border; an avatar's digging time matches a player's; it never mines near placed blocks; a hunt breaks a placed wall but no chest, and stops when the player logs off.
3. **Play tests with pictures I look at:** all 16 colours side by side; a town in the morning, at noon and in the evening; walls on flat land, at a river, on a hill and at a cliff; an altar in use by a city and by a player; a mine an avatar dug; a hunt through a wooden house.
4. **Surveys** of 60 worlds over 400 days before and after: great cities about 4, avatars about 1 per world, wars at least 10% of the time.
5. **Speed:** under 2 ms a tick for 5,000 soldiers, the load test, and frame time with 400 people in view.
6. **Not testable here:** Windows, Mac and real players.

---

# The earlier plan, for what comes after

Its split and its release numbers are out of date. What it says about empires, living walls and the colossus still holds.

## The features

### Walls (0.12)
- Wait for PR #8 to leave draft, review it, run every test, then merge it. It isn't my branch, so I won't rewrite it.
- In the groundwork, put `[golems]`, `[walls]`, `[status]` and `[siege]` into `config/balance.toml`. The test `the_balance_section_is_optional` splits the file at `[golems]`, so it changes too.

### Pieces and wonders (0.13)
**Pieces first.** Add stair (4 directions, upright or upside down), window pane and door to `mini/Shape.java`, after the existing three so saves still load.
- A shape becomes a list of boxes. `PieceGrid.buildShape`, `MiniBlockModel.drawSmallShapes` and `PieceItemModel` draw that list, and `Blueprint.turned` turns the shape with the building.
- The chisel cycles through the new shapes. Huts, towers and workshops get real windows, doors and stepped roofs. Doors stand ajar and do not move.
- Buildings already standing keep their old plan, so repairs don't scramble them.

**Then wonders.** Each great city builds one, in the open, over about 20 days. It costs about 160 clay blocks and a rare material. The city slowly finds that material itself, and you can speed it up by giving some at the fire.

| Faction | Wonder | Rare material | What it does |
|---|---|---|---|
| Terracotta | Lighthouse | Glowstone | Scouts see further, and its light guides you |
| Porcelain | Library | Books | Truces come easier, and it holds a readable book of real events in your world |
| Mud | Colosseum | Gold | Trains better fighters, with bouts you can watch |
| Brick | Great Bell | Copper | Warns of attacks early, so more defenders turn out |

- A city works on a wonder or an avatar, never both at once.
- Winning attackers damage it. It is mended like other buildings, and it makes a city a bigger prize.
- Core: new `city/wonder.rs`, following the avatar in `city/golems.rs` (`avatar_day`, `hoard`, `spoil_avatar`).
- Mod: plans in `resources/clayfolk/buildings/`, raised in steps like `Builder.statue`.
- `Site.CODEC` has no free fields, so new city data goes in one nested record.

### War with a purpose (0.14)
Today a village can start a raid by a daily dice roll (`quarrel_percent`), 60% of its people leave at once, and winning only gains a deposit and loot. I replace that with campaigns in a new `city/campaign.rs`.

1. **Reason.** No reason, no war. It is one of: clay they need, a rich weaker neighbor, a grudge, or (from 0.15) an empire's ambition.
2. **Goal.** Take a deposit, take the city over, or destroy it for its clay.
3. **Preparation, about 3 to 10 days.** Scouts size up the target. The city sets aside clay, trains troops and stacks equipment by the fire, where you can see it. It calls the war off if it goes hungry or the target grows too strong.
4. **Show of force.** The army arrives with flags and drums and demands surrender. The answer depends on the difference in strength, faction pride, walls, health and nearby friends.
5. **Outcome.**
   - *Joins:* nobody dies. The city keeps its look and homes, and answers to the winner.
   - *Fights, then yields:* once it has lost enough people, it may still give in.
   - *Falls:* it is taken over, or destroyed. If destroyed, its clay is carried off, survivors become strays and ruins remain.
   - *Holds:* the attackers go home weaker, and their own city was poorly guarded meanwhile.

- **Your part:** the fire's screen shows war plans to people who trust you. Standing with the defenders counts as strength, so you can stop a war without a blow.
- **Desperate camps:** small camps out of clay still fight for a deposit, with little preparation.
- **Core:** `march_on`, `defend` and `battle` in `city/war.rs` stay as the fighting step. `Msg::Rival` in `world.rs` picks targets by value and strength. It uses the `overlord` field and friend check from the groundwork.
- **Mod:** the walls branch's `Siege.java` gets a demand stage before the fight.
- **Balance:** there will be fewer attacks but bigger ones. You asked for more war, so I'll measure how often a village or larger place is preparing, marching or fighting, and keep that at least as high as now.

### Arms (0.14)
- **Soldiers:** shield bearers stop arrows and blasts, pikes beat riders, and archers beat pikes. Cities choose their mix by faction and by what they saw the enemy bring.
- **Fusers:** expendable, made during preparation from 4 clay balls and 1 gunpowder. They break walls, gates and groups, never normal blocks or your builds. Mud loves them, Porcelain refuses them, and Brick builds blast walls. Water and cats stop them.
- **Siege weapons:** spoon catapult, ladders, and ballistae on defenders' towers. They are built before the march, pulled along, and can be captured or wrecked. Each is a new way into a walled city, beside the four in the walls branch's `siege.rs`.
- Equipment costs clay and is counted in the clay ledger.

### Dealings (trade and letters 0.13, the rest 0.14)
- **Trade:** caravans swap clay for what a city lacks (stone, wood, gunpowder, rare materials). They walk the roads, and can be guarded or robbed.
- **Tribute:** cities that gave in pay clay every few days. A weak city may offer it to avoid a war.
- **Alliances:** a truce renewed several times can become one. Allies share scouts' news, send help and count as strength during a show of force.
- **Letters and rumors:** runners carry news from city to city, and rumors change on the way. Your reputation travels like this too.
- **You as messenger:** a city that trusts you may hand you a letter or a peace offer. You can deliver it, lose it or read it, as pictures.
- Built on `city/truce.rs`, `Envoys.java` and `Trip.java`, which already move visible travellers cheaply.

### Empires (0.15)
- A great city that rules two or more others becomes a **capital**. Cities join by yielding, being conquered or choosing an alliance. Mud and Brick lean to conquest, Porcelain and Terracotta to persuasion.
- Members pay tribute, send troops, get protection and fly the empire's flag. They keep their own faction and buildings.
- **Rebellion and civil war:** unhappy members (heavy tribute, no protection, lost wars) break away, and big empires strain more. You can support either side.
- **The Great Wall:** long walls link members of one empire, whatever their faction. An abandoned wall slowly decays.
- **Living walls:** patrols walk them, signal fires pass a warning along, gates shut at night, and rivals pay tolls.
- Core: new `city/empire.rs`. The screen and `/clayfolk` show who rules whom.

### Mounts (0.14 and 0.15)
- Any city can tame any small creature, and factions are better with favorites: Mud frog and spider, Terracotta rabbit and chicken, Brick cat and silverfish, Porcelain bee and axolotl. Foxes are nobody's favorite.
- First rabbit, cat, fox, frog and spider, which cover riders, scouts and wall climbing. Then bee, axolotl and silverfish, which add flying, underwater digging and tunneling.
- You see them bait, catch and train the animal, then keep it in a stable. You can give or free animals. They never take pets or named animals.
- Core: new `animals.rs`. Mod: the chicken patrol in `Director.patrol` becomes general.

### Colossus (0.16)
- **Water and raw clay:** rain and water weaken unfired giants and soldiers. Fired clay resists.
- **Hearts:** a blaze rod gives fire, an echo shard a sonic blast, and a heart of the sea resistance to water. A dead giant drops its heart.
- **Riders:** archers on a giant's shoulders, as part of its attack.
- **The colossus:** 8 blocks tall, 150 clay blocks, 400 health. Only an empire's capital with a finished wonder can build one, so there is one per empire.
  - It rises in a pit over many days, and enemies or you can sabotage it.
  - It leads the greatest shows of force. Drums and a tribute demand always come first.
  - It never breaks your builds or attacks you while you are offline.
  - It may carry a player the city trusts on its shoulder.
- It is a fourth kind in `city/golems.rs` and `GolemMob.java`.

### Loose ends (0.16, automatic tests in 0.13)
- Bridges between tree homes, and homes in bent trees such as acacia.
- Repairs for pits, streets and drawings, and walls that use up material when mended.
- The outline shows the piece you aim at, not the whole block.
- Tests that start by themselves on pull requests: Linux only, and only the quick ones, to save paid minutes.
- Try the game window on Windows and macOS, and the Linux ARM build. This needs you or another machine for part of it.

### The Underclay (0.19 to 0.23)
- A land under the world that only someone the size of a clay person can enter. The design, the story and the order of building are in [UNDERCLAY.md](UNDERCLAY.md), and the split of the work in [UNDERCLAY-HANDOFF.md](UNDERCLAY-HANDOFF.md).
- 0.19 is the door: seeps, veins, wells and cracks above, the land below, umber, and cities that break through.

## Left out on purpose
- The outline lists caves, other dimensions and opening full-size doors as limits, not as unbuilt features, so I leave them.
- Ideas only in the handoff document: explorer cannon, boats, flight, companion gear, shrinking potion.

