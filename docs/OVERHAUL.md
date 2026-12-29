# Clayfolk overhaul: the plan

Agreed with the owner on 2026-12-29, after the audit at the end of this file. It replaces every older rule it contradicts, above all `HANDOFF.md` sections 5 and 16 ("orders, not movement") and the pacing targets for great cities. How far it has got is in section 12.

## 1. The rules everything follows

1. **If it is loaded, it is real.** Every clay, giant, animal and load near a player is a real mob or item. The simulation covers unloaded land only.
2. **Nothing comes from nothing.** Every material is dug, cut, hunted, traded, stolen or given.
3. **Nothing is decided in advance.** Battles, robberies and buildings turn out as they play out.
4. **Need drives them.** Cities want to survive and grow. Permits, caps and most dice rolls go.
5. **They know only what they have seen,** of other cities and of players.

## 2. Real clays

- A mob made for crowds. Clays share their town's routes and use a light ground check on streets. Full collision only for fights and rough ground.
- Under heavy load, distant clays think less often. They stay real.
- Goal: 600 at once with smooth ticks, and a good frame rate where one computer runs both the world and the graphics. The mod is meant for single player first.
- If the prototype cannot do it, the owner decides what next before anything is built on it.
- Calcite (github.com/ellipog/calcite) was looked at and is out: a separate server that runs no Fabric mods and ticks all entities on one thread.

## 3. Clay and the land

- Cities live on Minecraft's own clay: rivers, lakes, swamps, lush caves. No invented deposits, and no clay from mud.
- The mod adds clay to biomes, in land that has not been generated yet:

| Where | Clay |
|---|---|
| Swamps | Bigger beds |
| Plains, savanna | Lenses just under the grass, with small bare patches |
| Forest, jungle, taiga | Small scattered banks |
| Hills, mountains | Bands in cliffs and slopes |
| Badlands, desert | Rare, deep, very large beds |

- Some regions are rich and some poor. The simulation can know the large beds in advance, as the mod places them. Small vanilla patches are estimated from the biome until the land loads.
- Whatever is dug, mined or cut is gone for good. Clays replant every tree with the same kind, and it has to grow back.
- In unloaded land the simulation counts what they dig, and the holes are made when somebody comes, as for avatars today.
- What a player placed is never taken for its material.

## 4. The vault, the larder and the ledger

- **One ledger for each city.** Every item is in the vault, being carried, built into something, or lost.
- **The fire pit is the vault.** It grows with the city and its piles show how full it is. District fires are small branch stores.
- **Whoever looks sees rough amounts,** such as "plenty of stone", not numbers.
- **Everything is paid from it:** buildings, walls, roads, bridges, tents, tools, statues, avatars, upkeep. Building clay is a raw material like any other.
- **Goods move by hand,** in and out. A carrier who is killed drops the load.
- The Lighthouse takes copper and amethyst instead of glowstone. Books come from sugar cane and leather, gunpowder from creepers.

| City | Vault | Who gets in |
|---|---|---|
| Camp, settlement | Open heap | Anyone |
| Village | Covered and watched | Whoever gets past them |
| Town and up | Locked, once a smith has mined the metal | Key holders, or whoever breaks it open |

- **Keys** are real items, earned by trade, gifts and help. One allows a small share a day, or swaps of equal value. Taking more is theft. After a betrayal they change the lock, which costs metal. Anyone holding a key can use it, and whoever was given it gets the blame.
- **Theft** is held against a player only if somebody saw it. Otherwise they know something is missing and post more guards.
- Breaking in is always possible, slow and loud. Avatars and golems are much faster.

**The larder** is a separate pile of clay at the fire, for eating.

- A meter shows how long it lasts at the present rate, as on the tool cupboard in Rust. Giants eat too.
- Every clay within range of a fire is fed from it by itself.
- It is filled to a safe level before any clay goes into building. When it runs low, building stops and the city looks for clay.
- When it is empty, work slows, people crack, and after some days they leave or crumble. Today's 5 days are the starting point.
- It stays open even when the vault is locked. Players can add to it, which earns trust, or raid it, as rivals can.
- **Out of range they live on what they carry,** about a day's worth. Today one ball lasts 8 days and a clay walks 2,400 blocks a day, so distance costs nothing. The total they eat stays the same.
- **Supply camps** have a small larder, meter and range of their own: at far mines, along roads, on the way to a war. Caravans fill them. Cut off, the people beyond go home or starve. Long wars need them.

## 5. How cities grow

A city that is short of something takes the cheapest way to get it: work what is near, develop it (tools, deeper mines, roads, outposts), trade, raid, conquer and take in the people and stores, or move there.

- Scouts, traders and travellers bring home what they saw of other vaults, and that goes out of date.
- A great city is the normal end for any city that survives.
- Still limited: work per tick, for speed, and one avatar at a time per great city. Giants eat every day.
- Balance comes last, from what things cost, how fast clays gather and what their city eats.

## 6. Battles

- Decided by the clays still standing, their gear, training, walls and mounts. Better ore means better gear.
- Not tactical: melee runs at the nearest enemy, archers stay back. A badly beaten side runs.
- Players, golems and avatars swing a fight by their real health and damage, with no bonus.
- Clays do not know which side a player is on. They remember who was hit, and survivors carry that home. Hitting both sides is remembered by both.
- If the player leaves, the simulation goes on from that moment with the same strengths.
- Raiders carry off what they can hold, and whoever stops them on the way home can take it back.

## 7. Walls

| Wall | Height | Players and avatars |
|---|---|---|
| Fence, earth, stone | Up to 1 1/4 blocks | Jump over |
| Great wall | 1 1/2 blocks, as now | Build over it or break through |

- To other clays every wall is a barrier: a gate, a ladder or a hole.
- Jumping in is trespassing to a guard who sees it. Building over or breaking a great wall is an attack. Friends are welcome.
- An avatar alone climbs or breaks in, whichever is quicker. Leading a raid it always breaks a gap for its soldiers. Golems smash through, and the colossus steps over. The invisible tall wall for giants goes.
- Holes cost real material. Gates always open from the inside.

## 8. Stealing from players

- A game rule, on by default. Off, they never touch a player's builds or containers.
- They come if they need something, a scout has seen that the player has it, and they do not value the player enough to trade first.
- **Thieves** come quietly at night, through gaps or a half-block tunnel cut in small pieces, and take a few items each.
- **An avatar** comes openly after a horn, through the wall at a player's mining speed, and takes all it can carry.
- Harder blocks take longer, by the game's own rules for tools. Walls, light, hidden chests, animals, golems and traps all work, as it is played out for real. Allies may warn the player or post guards.
- What is taken lies in their vault until they use it.
- If the player is elsewhere, the base is loaded and the robbery happens there. Never while the world is closed.
- On a server with this rule on, new players must accept a short agreement before they can play. Its text can be edited.

## 9. Existing worlds

- They keep opening, and each step is tested with saves of every version since 0.10.0.
- Cities keep their people and buildings. Their stores move into the vault. Pits dug or in use stay.
- New clay appears only in land not generated yet, so a fresh world shows it best.

## 10. Order of work

| Step | What | Done when |
|---|---|---|
| 1 | Prototype of 600 real clays | Smooth on the load test's weak server and in single player |
| 2 | Bugs from the audit that nothing below replaces | Each has a test |
| 3 | Clay in world generation | It is known how much a world holds |
| 4 | Ledger, vault, larder, locks and keys | Every item is accounted for |
| 5 | Real mining, hauling, building, replanting | Nothing appears without someone doing it |
| 6 | Live battles, vault raids, breaches | Fights always end. Watched and unwatched ones turn out alike |
| 7 | Stealing from players, and the agreement | A strong base holds and a weak one does not |
| 8 | Real scouts, caravans, supply camps, armies | One can be followed between cities |
| 9 | Growth by need, limits removed | Surviving cities become great by themselves |
| 10 | Balance, and explaining it to new players | The owner has played it and likes it |

The owner gets a playable build after each step from step 2 on. Duplicated code is merged as a step reaches it, see "Systems" below. Other feature work should pause from step 2 on, as it touches the same files.

## 11. Risks

- **Speed.** Hills, forests, crowds and frame rate.
- **Clay may run short.** At today's rate 600 people eat about 19 blocks a day. If the world cannot bear that, the rate comes down. No clay is made up.
- **Stuck clays.** Three of six test fights of 30 against 30 did not end in two minutes.
- **Watched and unwatched drift apart.** Compared by a test at each step.

## 12. Progress

- Step 1: **done, and it works.** Off by default behind the game rule `clayfolk:real_people`. The battles only run in tests so far.

Measured on two processors and 2 GB. A tick may take 50 ms.

| | Mean | 99% under |
|---|---|---|
| A town of 190, all pictures | 3.9 ms | 9.9 ms |
| 632 real people out, about 550 of them walking | 8.8 ms | 16.9 ms |
| The same, and 300 more in a battle | 10.9 ms | 20.6 ms |
| The same, and 600 more in a battle | 13.8 ms | 28.6 ms (slowest 84) |
| For comparison, before: 600 of the old mobs walking | 32.6 ms | 96.9 ms |

- Client: some 525 on show cost the same as real mobs as they do as pictures, 26.9 ms a frame against 26.4 (drawn without a graphics card, in a tiny window, so this is only good for comparing). The client's own tick went from 3.6 to 4.9 ms. Not yet tried on a computer with a graphics card.
- Real land (seeds `hills` and `river`): at any moment at most 4% were more than two blocks from where they meant to be.
- Battles: 30 against 30 and 150 against 150, on open ground, over hills and through a thick wood. All of them ended, the longest after 35 seconds, and with equal weapons neither side is better off (20 won against 22).

How: `Feet` walks by looking only at the ground under the next step, `Bodies` gives everyone near a player a body and sends it where `Scene` says, and `Crowd` lets fighters find each other. After a blow or a fall the game's own physics take over for a moment.

Left for later steps:

- The core still says who works where, and what comes of it. The bodies only follow (step 5).
- Where the core sends people up a cliff, they climb it slowly. In a river with steep banks some get trapped and are put back on their way after 30 seconds, 5 times in a run of about two minutes. Real work needs routes that can be walked (step 5).
- A battle against someone behind a wall that cannot be passed does not end by itself: they give up on that one for ten seconds and try again (step 6).
- Archers have 12 arrows, made from nothing for now (step 6).
- One blow with a stone sword kills, so battles are short (step 10).

- Step 2: **done.** Eleven of the bugs in part C are fixed, each with a test: `audit.rs` in the core, and `AuditTests`, `StainTests`, `NightTests` and `MendTests` in the mod.

Looking closer at some of them:

- Only small blocks near a fire ever cost trust, not grass. Small blocks that a player put there are free now, unless they are inside a house or wall of the city.
- A stretch of a long wall that nobody could see being built was put up later, but the city paid for it twice.
- With the diamond setting as it is, a great city without an avatar finds one on 3 days in 4. Until step 4 they still come from nowhere.
- An army now needs exactly as long as the way to the city, there and back.

Over 20 worlds of 250 days as many cities are alive as before (924 against 926) and about as many fights happen (1,306 against 1,275). Raiders win 47% instead of 52%.

The other six wait for the step that replaces what is wrong:

| Bug | Step |
|---|---|
| Found stone lies unused. Putting it straight into walls was tried, and trade nearly stopped, as nobody had any left to sell | 4 |
| Tents and drawings are mended for free, and an outpost's heap costs the city nothing | 4 |
| Food caravans to outposts have no effect | 4 |
| An avatar brings home hundreds of blocks from far away at once | 5 |
| A city without room for its next house goes on paying for it | 5 |

---

# The audit

Written 2026-12-29 against 0.18.0 in development (`9f096a1`), before the plan above. `main` has changed since. The core and the server side were read almost completely, apart from a few building files that were only skimmed (`Marvel`, `TreeHome`, `Outline`, `Crowns`, and parts of `Bridges`, `Loans`, `Blueprint` and `Trees`). Nobody played the game for it. Problems marked † were found by reading only, by one reader.

## A. What is real, and what it costs

### What is real today

| Thing | Today |
|---|---|
| Battle | The core picks the winner on arrival. The game then shows 2 to 6 a side, and gives the side that must win 40 health and the other 3 (8 and 3 in the open). Nothing you do in the fight counts |
| Giants in a battle | Only the biggest attacker is shown. Blows from the show do no harm to the city's own giants |
| Building | The core finishes a job on a timer, and the game adds pieces until the total fits |
| Digging and hauling | The same: blocks vanish to match the core's count |
| Walls | A whole column at a time. Long walls and roads have no workers at all |
| Caravans, envoys, runners, robbers | Pictures that walk a real path |
| Armies on the road | Not shown. They appear at the gate |
| Avatar digging | **Real.** A mob breaks real blocks and reports to the core. This is the pattern to copy |
| Avatar in a war, or raiding alone | Acted out, like any battle |
| Strays | Two separate populations: the core's bands, which are never seen, and mobs made up next to players |
| Foxes and cats | Real ones hunt, but the core also kills people by dice and then puts a fox there to explain it |

### What the mob of 0.18 costs

Measured on a test server held to 2 processors at 2.3 GHz and 2 GB, on flat ground, with three cities loaded. A tick may take 50 ms. Two runs, 160 ticks each. "Slow ticks" is the time that 99 in 100 stay under.

| Real mobs at one city | Average tick | Slow ticks |
|---|---|---|
| None, only pictures as now | 10.4 and 11.0 ms | 20 and 19 ms |
| 100 walking to and fro | 11.3 and 14.0 ms | 23 and 27 ms |
| 200 walking | 13.6 and 17.5 ms | 31 and 48 ms |
| 400 walking | 20.2 and 22.9 ms | 55 and 66 ms |
| 100 fighting | 12.0 and 15.8 ms | 21 and 31 ms |
| 200 fighting | 17.2 and 17.3 ms | 40 and 34 ms |

- One real mob costs about 0.02 to 0.04 ms a tick. Averages are fine even at 400, but slow ticks then go over 50 ms, which players feel as a hitch.
- That is with today's untuned mob, where everyone looks for a path in the same tick. Spreading this out and using the streets the city already knows should help. How much is not known yet.
- **Not measured:** hills and forests, frame rate on a player's computer, network traffic, and several players at different cities.
- **Fighting needs work.** Of six fights of 30 against 30, three were over in 8 to 13 seconds. The other three still had people on both sides after two minutes, probably because some never reached each other. Morale and a way out for the stuck are part of the job.

In a later run of 400 ticks each, 400 walking took 26 ms on average (99 in 100 under 82), 600 walking 33 (97) and 300 fighting 20 (33), against 11 (17) with none. Of what a walking mob costs, about three quarters was collision, finding paths and being pushed by others.

## B. Why there are limits

They come from four places:

1. **Pacing.** You asked for camps that take until endgame to become cities, and for great cities to be uncommon without a player. Earlier work reached that by adding gates and caps until the averages fitted, not by making growth hard for a reason. **Most limits are of this kind.**
2. **Shortcuts in the code.** "One army", "one caravan" and "one foray" at a time are there because the city has room for one of each.
3. **Speed and safety.** Time budgets, distances and packet sizes. These should stay.
4. **Protecting players.** Distance kept from your builds, no hunts while you are offline. These should stay too.

### What happens without them

Each row removes one limit and leaves the rest. Average of 8 worlds after 300 days with nobody playing.

| Removed | People | Cities | Great cities | In the largest city |
|---|---|---|---|---|
| Nothing (today) | 5,916 | 12.2 | 2.8 | 331 |
| 100 camps per world | 5,916 | 12.2 | 2.8 | 331 |
| Clay deposits a city may hold | 6,060 | 13.1 | 3.1 | 341 |
| Cities one ruler may have | 6,139 | 14.0 | 3.0 | 338 |
| Three days' rest between raids | 5,606 | 12.2 | 2.9 | 378 |
| Two brutes and one golem per city | 6,050 | 13.9 | 1.9 | 298 |
| People who can live off mud | 6,766 | 2.1 | 1.4 | 452 |
| Checking that clay will last before growing | 8,370 | 4.6 | 0 | 170 |
| Deposits and outposts needed to be a town or city | 7,686 | 27.9 | 8.6 | 454 |
| **All of these at once** | 17,878 | 58.6 | 30.5 | 672 |

- **The first five rows do almost nothing.** The 100 camp cap is never even reached. Those can go. With 8 worlds, small differences are chance.
- **The town and city gate is the one that keeps cities rare.** It is also the least natural: it counts outposts, which exist only for clay more than 300 blocks off. A town with rich clay next door can never be a city.
- **Checking that clay will last is common sense, not a limit.** Without it everyone grows until they starve, and nothing great is ever built. It stays.
- **With everything gone the world does not run away,** but great cities are eleven times as common.

### What takes their place

| Limit today | Natural limit instead |
|---|---|
| Stage gates, homes per stage, great city counts | Houses that stand and food for those in them. Stage becomes a name, not a permit |
| 40 people live off mud, and 32 more per district | Mud that is really there: water and dirt nearby, which can run low |
| Deposits per stage, digging reach per stage | How far people can walk and carry in a day. A deposit nobody works is lost |
| One army, caravan, foray, runner or envoy at a time | Free hands, and food for the road |
| Rest after raids, caravans, robberies, forays, aid (3 to 10 days each) | The time to walk home, heal, arm and refill the store |
| 30 days before another avatar, 12 before it raids again | 100 blocks of clay, 8 diamonds and 12 days of shaping. Wounds that heal |
| 2 brutes and 1 golem | Clay they eat every day. Today giants eat nothing |
| Cities a ruler may have | Unrest, which exists already but is hidden behind the cap |
| 12 soldiers of help from an ally, raiders in parties of 2 to 6 | What the ally can spare, and what the target is worth |
| Ten different reaches, from 800 to 2,500 blocks | One travel cost in food and time |
| Dice each day for war, robbery and forays | Need, greed and grudges that build up until they act. Some luck stays, so cities do not move in step |
| Dice for diamonds, rare goods, stone, wood and wonder materials | Mining, quarrying, trade, war and players |
| Risk from hunters by stage, at most 2 eaten a day | Walls and guards that stand, and the animals of that land |
| Outposts safe for 8 days after a raid | Guards |
| Camps and strays only within a square that grows 15 blocks a day | Land that players have really visited |
| 45 buildings per district, 26 blocks around a fire, 8 districts inside the wall | Room on the land. The wall is planned again when the city outgrows it |
| 3 long walls, 4 gates | Stone, and one gate for each road |
| Bridges, roads, tents and statues for free | Wood, stone and labour |
| Stores that quietly lose what is over the top | Nobody fetches what there is no room for |

### What stays, and why

| Kept | Why |
|---|---|
| Time budgets per tick, drawing distances, packet sizes, a ceiling on real mobs | Speed. They become settings |
| 200 bands of strays, and a very high ceiling on camps | Speed only, as a safety net |
| Growing only when clay will last | It is what a sensible city does |
| Desertion after 5 hungry days, sides that break when beaten, tricks that work once | Natural already. Sharp edges become gradual |
| Distance from players' builds, no hunts while offline, creative or peaceful | Fairness |
| Weapons that need know-how, trust for altars and letters | These are gameplay, but the game should tell you |
| The 10,000 block map | Large work to lift. Today no clay people exist more than 5,000 blocks from the middle, and nothing says so |

## C. What is wrong today

### Bugs

| Problem | Where |
|---|---|
| **Fixed.** A great city without an avatar finds a diamond every single day. The setting says one in 4 days, and rounding makes it a certainty | `golems.rs:166` |
| **Fixed.** Armies take as long as the walk to a clay deposit, but fight at the city | `war.rs:120,134` |
| **Fixed.** An army that arrives only checks for a truce, so it attacks a city that has joined its own ruler meanwhile | `war.rs:142` |
| **Fixed.** People away on trips still count as defenders, and as part of an army | `campaign.rs:134`, `war.rs:113` |
| An avatar brings home hundreds of blocks from 2,500 away at once, but at most 4 from the city's own pit | `avatar.rs:162` |
| A city spends clay on its wall and buys stone while its own found stone lies unused | `walls.rs:128`, `trade.rs:313` |
| **Fixed.** Breaking your own blocks within 26 blocks of a fire costs trust, even grass | `Cities.java:1392` |
| **Fixed.** Diamond, gold and other valuable blocks given at the fire are taken as plain stone | `Cities.java:1323` |
| **Fixed.** Dyeing a champion removes the champion's clay | `Rider.java:34` |
| **Fixed.** "You can always leave" is untrue at a gate if the city distrusts or hunts you | `Gates.java:179` |
| **Fixed.** Nothing checks for a player's builds when a city picks a spot for a house | `Builder.java:346` |
| **Fixed.** Someone killed in a raid leaves half their clay. In a robbery or outpost fight all of it is gone | `outpost.rs:519`, `trade.rs:567` |
| † Tents and drawings are mended for free, so they can be broken for endless pieces | `Repair.java:35` |
| **Fixed.** † A long wall keeps a hole for good if its land was not loaded when that stretch was built | `Walls.java:793` |
| † Taking an outpost's heap costs the city nothing | `Outposts.java:399` |
| † If a city finds no room for its next house, it stops building but goes on paying clay | `Builder.java:209` |
| † Food caravans to outposts have no effect. Nobody there needs them | `outpost.rs:304` |

### For someone who has not read the README

- **News gets lost.** Some 42 messages share the line above the hotbar and overwrite each other. A war, a rebellion or a great wall can pass unseen. Holding a letter hides all of it.
- **You are punished without being told why.** The usual answer is that a city "has changed its mind about you". Trust has no number and no next step.
- **The fire does about 13 things on one click,** in a fixed order. Lead a cow and offer clay, and they take the cow. Refusals mostly say nothing.
- **Crouching has more than eight meanings.**
- **Wars look small and rigged:** 80 soldiers look like 6, and your help in the fight does nothing.
- **Outposts, supplies, rumors, tolls, signal fires and lending tools** are never explained in the game.
- **Owners of servers can change almost nothing:** two game rules, and the balance file is locked inside the jar.

### Papers that contradict the mod

README says raiders send 60% (it is 50), that empires, wall patrols and stairs are still to come (they are in), that avatars' work happens out of sight (it is real) and that walls mend for free (they do not). HANDOFF says one wonder per city and nothing sets a ruler. Several numbers from `balance.toml` are copied by hand into Java, so changing the file makes the picture and the simulation disagree.

## D. Systems to bring together

| System | Takes over from | Side |
|---|---|---|
| **Party**: people who leave, carry, arrive and return | Army, envoys, caravan, robbers, runner, foray, supply, allies, outpost crew, lone avatar, movers | Core |
| **Battle**: one strength formula, one loop, one rule for the clay of the dead | Four fight loops | Core |
| **Relations**: one answer to "how do we stand with them?" | Truces, allies, rulers, grudges, wars, betrayals | Core |
| **Memory**: things that fade | About 18 cooldown clocks | Core |
| **Store**: one store with one size | Ten stores, two of stone and wood, two of copper | Core |
| **Budget**: what clay goes to first | The same check written nine times | Core |
| **Tickets**: a job with a worker, a load and a place | Magic target numbers, and seven ways to add pieces | Both |
| **Bodies**: who is real, for how long, and what became of them | Fighters on loan, hosts, sieges, guards, tamers, hunts | Mod |
| **Watching**: who sees what | 19 separate distance checks | Mod |
| **Land rules**: natural, built or free | Seven versions, some of which ignore players' builds | Mod |
| **Paths** and **one time budget per tick** | Three path finders and many budgets | Mod |
| **Notices and trust**: what players are told, by importance, kept in the notebook | About 46 separate messages, trust numbers spread over a dozen files | Mod |
| **Rules from the core** | Copied balance numbers. Also makes a server's own balance file possible | Both |

`Cities.java`, 2,266 lines, is split along these lines: the link to the core, the tick loop, the map of places, news, the fire, the city card, founding, and test commands.

**Old worlds must keep opening.** New saved fields get defaults, old queued events are converted once on loading, and `SaveTests` opens a save of every version since 0.10.0. The plans of standing buildings are never changed.
