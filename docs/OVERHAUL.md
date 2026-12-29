# Audit and overhaul plan

Written 2026-12-29 against 0.18.0 in development (`9f096a1`). **A proposal: nothing in it has been built, and no game code has changed.** The decisions it waits for are in section 7.

How it was checked: the core and the server side were read almost completely, apart from a few building files that were only skimmed (`Marvel`, `TreeHome`, `Outline`, `Crowns`, and parts of `Bridges`, `Loans`, `Blueprint` and `Trees`). The core's tests pass. The limits were tested in the simulator and real mobs were timed on a server. Nobody played the game for this. Problems marked † were found by reading only, by one reader. The others were checked twice in the code.

## 1. The short version

- **The simulation is sound, but much of what you see is not what happens.** Battles are decided first and acted out afterwards. House pieces and clay blocks appear and vanish on a counter, with a drawn worker nearby for show. Only avatars digging, and fights with players and wild animals, are real.
- **Real mobs near players are feasible.** Some 150 to 200 at once per server is comfortable even on a weak machine, and villages and towns fit in that one for one. A great city of 300 to 600 people does not fit whole.
- **Most limits are not there for speed.** They were pacing numbers, chosen to keep great cities rare. Many of them have no reason written down at all.
- **The code repeats itself.** There are eight ways to send people somewhere, four fight loops, about 18 cooldown clocks and ten separate stores.

## 2. Seeing it really happen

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

### What real mobs cost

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

### How it would work

1. **The core stays in charge of the books.** It decides who lives in a city, what they own and what they want. That keeps clay from being lost or doubled, and the world goes on where nobody is.
2. **Near a player, a person becomes a real mob,** in the same spot and with the same number, tool and load. Picture and mob already share one model and the core already knows each person's place, so the swap should not show. They turn back when the player is well away.
3. **Work is handed out as a ticket:** take 16 pieces from the store, lay these 16 in that wall. The piece appears when the mob lays it, and the core counts it then. A killed carrier drops what they had. If a mob is stuck or its chunk unloads, the ticket goes back to the core's timer.
4. **A battle near a player is opened, not decided.** The real numbers come, up to the budget, and more follow from behind as people fall. The game reports the dead to the core, which ends the battle when a side breaks or surrenders. If everyone leaves, the core finishes it from the numbers at that moment.
5. **Avatars, giants, mounts, strays, caravans, envoys and armies on the road** use the same rule.
6. **Who gets to be real first:** anyone in a fight or dealing with a player, then carriers, builders and diggers close by, then everyone else. Past the budget, people are drawn as now and look the same.
7. **Watched and unwatched places must grow and win alike,** or cities would do better or worse for having you near. A test compares the two.

This replaces the rule in `HANDOFF.md` sections 5 and 16 that ordinary soldiers are never real mobs. Nothing about the core's speed or its fixed results changes.

## 3. Why there are limits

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
- **With everything gone the world does not run away,** but great cities are eleven times as common. That is the real choice: see question 3.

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
| Bridges, roads, tents and statues for free | Wood, stone and labour, if you want that (question 4) |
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

## 4. What is wrong today

### Bugs

| Problem | Where |
|---|---|
| A great city without an avatar finds a diamond every single day. The setting says one in 4 days, and rounding makes it a certainty | `golems.rs:166` |
| Armies take as long as the walk to a clay deposit, but fight at the city | `war.rs:120,134` |
| An army that arrives only checks for a truce, so it attacks a city that has joined its own ruler meanwhile | `war.rs:142` |
| People away on trips still count as defenders, and as part of an army | `campaign.rs:134`, `war.rs:113` |
| An avatar brings home hundreds of blocks from 2,500 away at once, but at most 4 from the city's own pit | `avatar.rs:162` |
| A city spends clay on its wall and buys stone while its own found stone lies unused | `walls.rs:128`, `trade.rs:313` |
| Breaking your own blocks within 26 blocks of a fire costs trust, even grass | `Cities.java:1392` |
| Diamond, gold and other valuable blocks given at the fire are taken as plain stone | `Cities.java:1323` |
| Dyeing a champion removes the champion's clay | `Rider.java:34` |
| "You can always leave" is untrue at a gate if the city distrusts or hunts you | `Gates.java:179` |
| Nothing checks for a player's builds when a city picks a spot for a house | `Builder.java:346` |
| Someone killed in a raid leaves half their clay. In a robbery or outpost fight all of it is gone | `outpost.rs:519`, `trade.rs:567` |
| † Tents and drawings are mended for free, so they can be broken for endless pieces | `Repair.java:35` |
| † A long wall keeps a hole for good if its land was not loaded when that stretch was built | `Walls.java:793` |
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

## 5. Systems to bring together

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

## 6. Order of work

Each step ends in something playable, and is finished only when its check passes.

| Step | What | Finished when |
|---|---|---|
| 0. Repairs | The bugs in section 4, the fire's refusals, notices, the papers | Each has a test. Old saves open |
| 1. Bring together | Party, Battle, Relations, Memory, Store, Bodies, Watching, Land rules, and the split of `Cities.java` | The simulator gives exactly the same worlds as before |
| 2. Real battles | Raids, sieges, giants, avatars and strays fought by real mobs, with real numbers | Watched and unwatched battles are won equally often. Leaving halfway loses nobody. Fights end |
| 3. Real work | Diggers first and timed again, then haulers, builders, wall builders, menders | No piece or block changes near a player without someone doing it. Same growth, watched or not |
| 4. Real roads | Armies, caravans, envoys, robbers, runners and movers. One population of strays. Hunters that are really there | You can follow an army from one city to the other |
| 5. Natural limits | Section 3, one group at a time, each measured in the simulator | As rare as you choose in question 3, for natural reasons |
| 6. New player pass | What the game explains, settings for servers | Someone who has not read anything finds a camp and understands what it wants |

- Step 1 has to come first: today an army has no people in it, only a number, so there is nobody to turn into mobs.
- Step 5 comes after the real mobs, because it makes cities larger, and by then it is known how many can be real.
- **Largest risks:** hills, forests and crowds may cost more than the flat test. Mobs get stuck where pictures do not. Watched and unwatched results may drift apart.

## 7. Decisions needed

1. **How many are real?** Recommended: everyone near a player, up to about 150 per player and 300 per server, both adjustable. Past that, people are drawn as now. The other choice is no ceiling, which means hitches at great cities.
2. **May a player decide a battle by fighting in it?** Recommended: yes, as the fight would be real. A strong player could then save or doom a city.
3. **How rare should great cities be?** You asked for them to be uncommon without a player's help, and now for nature to run its course. Recommended: remove the gates, and then make land, mud, food and giants' upkeep scarce enough that they stay uncommon, at about 3 to 5 in a world after 300 days. The other choice is to take whatever comes, perhaps 30.
4. **Should everything cost real material?** Today roads, bridges, tents and statues are free, half of each house comes from nowhere, and clay deposits are swapped into the ground near you. Recommended: yes to materials, in step 5. Deposits become real clay already in the ground only in land not yet explored, so that old worlds keep theirs.

Unless you say otherwise: a great city still has one avatar at a time, any city may build any wonder, and animals must really exist nearby to be tamed.
