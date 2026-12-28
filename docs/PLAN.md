<!-- Approved by the user on 2026-12-28. "Me" is the lead agent. -->
# Clayfolk: plan for everything in the outline that isn't built yet

## Context

You asked for a plan covering every unbuilt item in "Clayfolk: everything the mod has". `main` has 0.11.0 plus tree homes (PR #7). The walls work (PR #8) is still a draft.

Your answers shape the plan:
- **Order:** small features are mixed in, each before the big feature that needs it. Wonders, then empires, then the colossus stays.
- **War:** an attack must have a purpose. A civilization prepares expendable forces and equipment to take over or destroy another for its resources. A great enough force can convince a smaller one to join, sometimes only after a fight.
- **Pace:** I keep going from release to release and send you each jar with pictures.
- **Team:** the work is split between me and your two other agents, who work at the same time.

## Who does what, and when

Three can work at once, so eight steps become five releases. Each agent gets the parts closest to what it already built.

| Release | Me (lead) | Platforms agent | Content agent |
|---|---|---|---|
| **0.12** | Review and merge PR #8, then lay the groundwork below | Finish the walls | Read this plan, prepare trade |
| **0.13** | Wonders | Stair, window and door pieces, then automatic tests | Trade, letters, you as messenger |
| **0.14** | War with a purpose, including takeovers | Shields, pikes, Fusers, siege weapons | Alliances, tribute, rumors, then the first five mounts |
| **0.15** | Empires and rebellion | Living walls: patrols, signal fires, night gates, tolls | Bee, axolotl and silverfish |
| **0.16** | The colossus | Water and raw clay, repairs, platform checks | Giants' hearts and riders, tree bridges and bent trees |

**Why this split:** the platforms agent wrote the gates, the sieges and the two-player and platform tests. The content agent wrote truces, envoys, giants and tree homes. I keep the parts that touch everything: war, empires and merging.

### Waiting on each other
- **0.13:** I start with the wonder rules in the core, which need no new pieces. The wonder buildings follow once the pieces are merged.
- **0.14:** first I merge the campaign's basic types: preparation, equipment and the demand. The platforms agent then plugs its weapons into them. Tribute uses `overlord` from the groundwork.
- **0.15 and 0.16:** patrols and tolls need only the shared friend check. Hearts and riders are built on the golem first, and I reuse them for the colossus.
- Anyone who finishes early takes the next item in their own column. If one part is late, the release goes out without it.

### Groundwork, right after PR #8
One small commit from me, so the three of us rarely edit the same lines:
- one shared "are they friends" check in the core and the mod, and the new `overlord` field
- one nested record for new city data, since `Site.CODEC` is full
- the missing sections in `config/balance.toml`

### Rules for working at the same time
| Rule | Detail |
|---|---|
| Own files | New features go in new files. Each of us owns our own area: war, wonders and empires (me); `Shape`, `PieceGrid`, `Siege`, `Gates`, `Wall*` (platforms); `truce.rs`, `Envoys`, `Trip`, trade, animals, trees (content) |
| Shared files | `city/mod.rs`, `config.rs`, `Cities.java`, `Director.java`: small additions only, no tidying or moving code |
| Mine only | Version number, README, handoff document, release jar. The others put their notes in the pull request |
| Branches | One branch and one pull request per feature, updated from `main` before review. Only I merge. Nobody rewrites another's branch |
| Tests | The author runs the full checks on their branch. I review, and run them again on `main` with everything together |
| Balance | Each pull request shows the 12-world survey before and after. I do the final tuning, because features that are fine alone can upset the balance together |

**What approving this allows:** I may send the two agents their tasks and answer their questions. They open pull requests, and I merge those that pass review and tests without asking you each time. They may ask you to confirm in their own chats, since a message from me isn't the same as one from you. I start no other sessions.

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

## Left out on purpose
- The outline lists caves, other dimensions and opening full-size doors as limits, not as unbuilt features, so I leave them.
- Ideas only in the handoff document: explorer cannon, boats, flight, companion gear, shrinking potion.

## My choices you may want to change
- One wonder per faction, as in the table.
- Cities that join keep their own faction, look and homes.
- One colossus per empire. The handoff document said one per city.

## How each release is made
- My own work goes straight to `main`, as now. The other agents' work arrives by pull request. Old worlds must still load: new core fields use `#[serde(default)]`, and new balance sections are optional.
- `Cities.java` (1,291 lines) and `Director.java` (700) are large, so new features go in their own classes.
- README, handoff and testing notes are updated each time.

## Verification for each release
1. Core tests: same result on 1, 4 and 8 threads, the clay ledger balances, and there are new tests for each rule. Clippy stays clean.
2. In-game server tests, run normally, with the core missing and from the finished jar.
3. A client test that plays the new feature and takes pictures, which I look at. Then the older client tests it could affect, and the two-player test.
4. A survey of 12 worlds over 400 days (`clay-sim --great`) before and after. Great cities, now 4.4 per world, should stay rare but findable. From 0.14 on it also counts wars by reason and outcome, takeovers and empires.
5. Speed: the core stays under 2 ms a tick with 5,000 soldiers.
6. You get the jar, pictures, what was tested and what wasn't.

**First steps after approval:** send both agents their part of this plan, review and merge PR #8 once it is ready, commit the groundwork, then start on wonders.
