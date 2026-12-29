# What has been tested

Last updated for version 0.21.0. Minecraft 26.4.1, Linux, December 2026. "Auto" means a test in this repository plays it. The manual list at the end is for things a machine with no screen cannot judge.

| Question | Result | How it was checked |
|---|---|---|
| A new player finds a camp within minutes | **Pass** | Auto, seeds `clay`, `hills`, `river`. The first camp was 63 to 110 blocks away, about 15 to 26 seconds on foot in a straight line. The test does the walking and does not try to find the way, so someone new should try it |
| A new player can start a camp from clay without docs | **Pass, but not tried by a person** | Auto: picking up clay unlocks the recipe, and four crafted soldiers set down by key press found a camp on all three seeds. The item's tooltip says that four together start a camp. Whether a person actually works it out is on the list below |
| Soldiers get over hills, water, slabs and through open doors | **Pass** | Auto: one real soldier crosses a course with a wall, an open door, a slab, lava and water. In terrain, about 1,500 sightings per seed were checked |
| No deaths in lava, nobody wanders off | **Pass** | Auto: no sighting was in lava. At most 2% may be inside a block or in mid-air |
| Closed doors and caves | **Not supported** | They cannot open doors, and they stay on the surface |
| Cities look for clay and dig it | **Pass** | Auto, core and game |
| Broken homes are rebuilt | **Pass** | Auto, new in 0.9.0: a smashed hut came back block for block within two days and cost the camp its clay. After a lost raid, wrecked homes were being mended a day later. A chest put in a gap stayed |
| Growth stalls when clay runs out | **Pass** | Auto: 40 worlds gained 450 people with clay and lost 65 without it |
| Two factions fight unprompted, and fights end | **Pass** | Simulator: about 210 raids per world in 400 days, 150 won by the attackers. In the game: a raid is watched until it ends |
| The fallen are cleaned up | **Pass** | Auto: the same creatures were there before and after a raid, with no arrows, fighters or loose chickens left. Clay from the fallen stays on purpose |
| Giants: a fair fight, a clean death | **Dies cleanly; fairness not tried by a person** | Auto: the giant game tests fight them and check that they simply die and leave clay. Whether a fight feels fair needs someone to play it |
| Great cities appear, but are rare | **Pass** | Simulator, new in 0.10.0: with nobody playing, 36 of 36 worlds had one by day 400, and about 5 each. On day 100 about a quarter did. See the README |
| A great city builds all of its districts | **Pass** | Auto, new in 0.10.0: four districts, their streets, avenues and the second wall, on flat ground and in the forest of seed `clay`. On seed `hills` the districts were built, but the run was stopped before the wall |
| A great city does not slow the game | **Pass** | Auto: 38,500 pieces, 159 buildings and 5 fires took the mod 0.8 ms of each 50 ms tick once built. The slowest tick was 34 ms, while planning the second wall |
| Avatars appear, but later and more rarely | **Pass** | Simulator, new in 0.11.0: with nobody playing, 9 of 12 worlds had one by day 400, the first typically on day 196 |
| An avatar is shaped, guards a friend, hunts an enemy and dies cleanly | **Pass; fairness not tried by a person** | Auto, new in 0.11.0: the statue grew, stood up as a clay copy of the player, followed them, and killed a monster. Once the city hated them it came for them. A player in plain diamond armour who stood still lost 12 of 20 health in 7 seconds. Only the standard skins were looked at. For downloaded skins, only that they are kept was checked |
| Avatars dig, fell and carry for real | **Pass** | Auto: digging time matches a player's with the same tools, nothing near what a player built is touched, and work the game has shown is not counted twice. `LabourClientTest` in the hills of seed `hills`: it walked out, dug a stair down to iron, and what it did while nobody was near was dug afterwards. Pictures were looked at |
| Great cities build wonders | **Pass** | Simulator, new in 0.13.0: with nobody playing, about 2 finished in each world by day 400. Auto: all four were built, damaged and mended, and pictures were looked at |
| Cities trade, and caravans can be robbed | **Pass** | Simulator, new in 0.13.0: about 290 caravans per world in 400 days, 15 of them robbed. Auto: a caravan goes there and back, and robbers fight it for the load |
| Sixteen factions keep the balance | **Pass** | Simulator, new in 0.15.0: 120 worlds of 400 days had about 4.3 great cities, 1.1 avatars and 2.1 wonders each, and war a tenth of the time. The first four factions keep their number, so older worlds load |
| Clay people are made of clay in sixteen colours | **Pass** | Auto, new in 0.15.0: all sixteen side by side, and strays of plain clay. Pictures were looked at |
| Friends form alliances and send help, and the weak can pay for peace | **Pass** | Simulator and auto, new in 0.15.0: help on its way to a city under attack, and clay changing hands instead of a siege |
| Caravans supply outposts, and soldiers ride small animals | **Pass** | Auto, new in 0.15.0 |
| Tree homes are joined by bridges | **Pass** | Auto, new in 0.15.0: in three woods. Bridges keep a block away from anything a player placed. In a city of over 100 homes in trees, looking for the next one takes a few ms |
| Camps dig tiny mines and make better tools | **Pass** | Auto, new in 0.15.0: a camp made tools by itself and took others from a player. You can lend them real tools, and they put out fires |
| A crafted colour joins or starts a faction | **Pass** | Auto, new in 0.16.0: stained soldiers set down together, and a town in that colour |
| People walk on streets, not through houses | **Pass** | Auto, new in 0.16.0: the same people followed for a day on the server and in the game |
| Rumors travel, and change what strangers think | **Pass** | Simulator and auto, new in 0.16.0. With them there are fewer truces and letters than before: about 70 and 290 per world, from 180 and 680 |
| The new walls, streets and rumors keep the balance | **Pass** | Simulator, new in 0.16.0: 60 worlds of 400 days had about 4.1 great cities, 0.9 avatars and 1.8 wonders each, and war a tenth of the time |
| Letters arrive, or are lost, once each | **Pass** | Auto, new in 0.13.0: a runner's letter, one that a player carries, reads or takes back, and an offer of peace with its answer |
| Walls and fences keep rivals out | **Pass** | Auto: for every kind of wall, enemy soldiers and all three kinds of giant told to get inside never did, until a hole was made |
| Long walls have gates | **Pass** | Auto: every gap is a gate, shut to rivals even if there is no way round, and open to envoys and the city's own faction. Walls from older saves got gates in the same places |
| Travellers do not walk through walls | **Pass** | Auto: 360 scouts and 360 moving camps of each of two sides, followed step by step past two walled cities and a long wall. Camps go round the end of a rival's wall |
| People shut in behind a rival's wall join it or die | **Pass** | Auto: `boxed.rs` for the rules and that no clay is lost, `ShutClientTest` for real workers shut in at their pit, let out, and shut in again |
| Gates open for the right people | **Pass** | Auto: they open for the city's own people and for guests it has let in, stay shut for rivals, and shut again. Walls from older saves get gates too |
| Living walls | **Pass** | Auto: a few guards walk along the wall at night and are home by dawn. Gates stay shut for strangers at night, with a message, and let anyone out. Warnings pass along finished long walls, and rivals' caravans pay there. `NightClientTest` takes pictures of the patrol, the gate and the fires |
| Walls fit the country | **Pass** | Auto: 300 cities get 300 shapes, all outside their houses. Walls end in towers at rivers and cliffs, with no way around on foot, also on an island, in rough hills and with a path up the cliff. Rivals find no way in over the water. `OutlineClientTest` takes pictures and walls 16 places in natural country: none had a way in, against 14 of 16 for the round walls before |
| Walls go up and down with the ground | **Pass** | Auto: over 400 made-up landscapes the top goes in steps of a quarter block, with a tower at the top and foot of every cliff. No holes, nothing floats, and walls on flat land and from older saves look as before. `OutlineClientTest` takes pictures of the steepest places |
| Holes in walls are paid for | **Pass** | Auto: each hole weakens the wall and costs its city stone, wood or clay once, also after saving. It is filled bit by bit as builders bring that. Holes from a raid are not counted twice. The same goes for long walls between cities that are kept up, after those around the city; abandoned ones are left to crumble. `WallClientTest` knocks one, gives stone and takes pictures before and after |
| Raids happen at the wall | **Pass** | Auto: every way in, won and lost, played until the right side is left and the horse or engine is gone. Ladders, catapults and fusers are new in 0.14.0. Pictures of each were looked at |
| Weapons matter | **Pass** | Auto, new in 0.14.0: an army carrying only what beats the other side won 87% of even fights, and none the other way round. Real armies are mixed, so they differ less. Fusers broke no block |
| Soldiers leave player builds alone | **Pass** | Auto: 345 blocks of huts, a chest, torches and fences in and around a camp, one hut right on top of clay. None changed after nine days, a raid and a war party |
| Saving and reopening keeps everything | **Pass** | Auto: core saves carry on exactly the same; the city, its patrol and opinions survive reopening the world |
| Leaving mid-fight loses or copies nobody | **Pass** | Auto: 9 fighters out, player leaves, area unloads, player returns. Same number of people before and after |
| Two players see the same tiny buildings | **Pass over LAN** | Auto: two games on one world. Every piece matched between the server and both players in four rounds, including after one was broken. On a dedicated server, `duoTest` compares camps, soldiers and pieces through fighting, travel, relogging and the core failing. It passed 73 checks. It needs Minecraft's EULA accepted |
| A cheap host copes | **Pass** | Auto, see below |
| Safe without the Rust library | **Pass** | Auto: the server test suite passes with it missing. Cities pause and the log says why |
| Strays come from seeps, and the balance holds | **Pass** | Simulator, new in 0.19.0: 60 worlds of 400 days with seeps had 11,256 camps founded, 4.65 great cities and war 10.4% of the time. Without seeps it was 11,144, 4.65 and 10.2%. Auto, core: every world has a seep within 1,000 blocks of its start, and strays near one begin there |
| A seep leads down to a well | **Pass** | Auto, new in 0.19.0: `SeepTests` follows the vein block by block from the seep to the well, 40 to 80 blocks down, with room to stand before the crack. A floor that somebody built 36 blocks under it was not touched. No seep came up 18 blocks from a torch, or beside a city. `SeepClientTest` in seed `clay`: the nearest seep was 437 blocks from the start and was in the ground when the player got there. Pictures of the seep, its strays, the well and the crack in the dark were looked at |
| Strays and companions know their seep | **Pass; the pointing not tried by a person** | Auto, new in 0.19.0: a band that came up at a seep walked away from it, and remembered it as a mob, in the hand and as an item. What a companion shows while you crouch, and the line on a city's screen, have no test |
| A city's mine breaks through | **Pass** | Auto, new in 0.19.0: core for the fourth layer, `SeepTests` for the pit by the mouth of the mine with a crack in its side and the mine left whole, `SeepClientTest` for a real camp. Pictures were looked at |
| Only the small get through a crack, and they come back | **Pass** | Auto, new in 0.19.0: `UnderTests` for the rules: at full size nobody fits, with the game rule off the crack is shut, a small player comes out below at full size at the same place on the map, the time left to be small waits and is given back, one door has one root, and dying below wakes you above at the crack. `UnderClientTest` plays it: too big, then small, in through the crack, back through the light small again. It failed once, when the player did not walk onto the door's step, and passed unchanged the next two times, so it may fail now and then |
| The land below is the same for a seed, and every land is there | **Pass** | Auto, new in 0.19.0: the land follows the seed, wet land lies where people arrive, the Great Kiln is where the seed puts it, every land is passed once on the way in, umber is in the ground and caves are open. `UnderClientTest` found each of the eight lands and a cave within 6,500 blocks in seed `clay`. Pictures of all of them were looked at |
| Towns below grow by a simulation of their own | **Pass** | Auto, new in 0.20.0. Core, `doors`: the world below has numbers of its own, and a town takes its sister's word for a giant. `TownTests`: every building plan stands with its door, bed and lamp; over 40 days the biggest town grows as its simulation says, builds round a block somebody placed, and is the same after the world is saved and started again. `TownClientTest` goes to a town of about 210 people on day 45, with some 70 buildings, at 1 to 2 ms a tick while it builds. Pictures of the square, a home inside and out, each kind of building, the keepers, people and the town at night were looked at. In some worlds the picture of the stall is taken from inside a tree, and a tree stands in the paved square: towns do not clear trees. Simulator: 20 worlds below over 400 days end with about 20 towns and 3,000 people each, at war 10.4% of the time. Before `[below.war]` was turned down it was 16.4% |
| Stalls, the potter and the inn | **Pass; not tried by a person** | Auto, new in 0.20.0, in `TownTests` with a real player below: a stall refuses dirt and takes its price, and the town trusts the buyer more; the potter says the price, shapes a clay person of the town's colour for 8 balls, mends a hurt one, shapes one again in umber for 4 balls in the other hand, does nothing for someone baked, and shapes one of grog; the keeper of the inn shows a bed and then news; anyone else shows the town's banner. Restocking after a sale, and theft of a mat, have no test |
| A city that broke through has a sister town | **Pass** | Auto, new in 0.20.0. `TownTests`: a breach 300 blocks from a town founds a sister of the city's colour 16 to 80 blocks from the foot of the door, it trusts a player as its city does, and a gift at the city counts there and not at the other town. `SisterClientTest` plays it with a real camp: gifts, a mine, the breach, down through the camp's own crack, out on the land in daylight, and the same trust above and below. Its pictures were looked at once. In this run the picture of door and town was taken from inside the haze of the root |
| A town keeps potbellies | **Pass** | Auto, new in 0.20.0, in `TownTests`: a town with a storehouse has potbellies of its own that stay near, and when a player kills one the town trusts them less and the herd is not full again at once. No picture |
| Rare clays, loops, the kiln, armour and animals | **Pass** | Auto, new in 0.20.0, built by the second lane: `ClayTests` (2), `LoopTests` (1), `KilnTests` (5), `ArmourTests` (4), `BeastTests` (8), and the play tests `BuildClientTest`, `LoopClientTest`, `KilnClientTest`, `ArmourClientTest` and `BeastClientTest`. All passed on the merged branch. Of their pictures the kiln's screen, the row of animals and armour worn by a player were looked at again after merging; the rest were looked at by the second lane |
| Clay people of umber and grog, and baked ones | **Pass; not tried by a person** | Auto, new in 0.20.0. `ClayPeopleTests`: a ball over a block of umber or grog makes someone of that clay with 15 health and a name of their own; the clay is kept in an item, reaches a client, and an item from before reads as plain clay; staining keeps the clay; a full firing bakes whoever is in the kiln and ten seconds do not; someone baked is refused by the kiln, a ball of clay, dye and champion's clay; baked or out cold they are whole at dawn and not before; hit for 4, clay loses 4 and baked clay 3; a blast of 8 takes 8 from umber and 4 from grog, and a fall of 6 takes 3 from grog. `PeopleClientTest`: pictures of all twelve kinds standing and in the pack were looked at, and each can be told from the others. A thrown one of grog hitting harder has no test |
| Crazing, the baked animals and the sherdling | **Pass; not tried by a person** | Auto, new in 0.21.0, built by the second lane. `CrazingTests` (5): fire or a hot block beside it makes a baked one hot, it does it no harm, and it cools by itself; water crazes a hot one and does nothing to a cold one; a crazed one takes three times the harm; a splash and a lingering bottle of water reach four blocks and a bottle of something else does nothing; a soft one is never crazed. `BakedTests` (8): whom they go for; a pack of crackhounds turns on a player and crazing breaks one; a steamer spits from far off and water alone cracks it; a kiln ox walks where it is told, is not moved by a blow and goes only for who hit it; a gargoyle comes down on a player from above; a sherdling falls into a heap, gets up, and water takes it; eight hours of tries in the Kilnlands give 15 animals and no more, none within 48 blocks of a bed or a town's fire. `BakedClientTest`: a real bottle thrown by hand crazes a crackhound that stands in a fire, and takes a sherdling's heap in; a pack, steam, a gargoyle and an ox act on a real player; the Kilnlands bring forth their own. Its pictures were looked at: the row beside the soft ones, hot and crazed by day and night, each fight, and a steamer in the Kilnlands. Rain as water has no test. Nothing can hurt the people of towns yet, so that the baked go for them is only tested as far as "they do when those can be hurt". The gargoyle does not carry anyone off |
| Old Crazing and its lair | **Pass; not tried by a person** | Auto, new in 0.21.0, built by the second lane. `OldCrazingTests` (5): it grows seven lengths; nothing harms the head while one is left; a length struck down lies, is moved by a blow away from it, gets up whole, and water takes it for good; the bar shows what is left; left alone it is whole but for what water took; with no body the head falls, gets up, and water ends it and it leaves one shard cone; it bites and its body cuts; the head knows its length when the world is opened again; the lair is one place in the Shardwastes with a flat floor and five still pools, and it wakes there once. `OldCrazingClientTest`: a spectator does not wake it, a player does; a length is knocked into a pool in three blows; a bucket poured by hand takes another; the head is ended, the world knows, and it does not wake again. Its pictures were looked at: whole, a length down, by night, the lair from afar, from above and from inside, the bar, and the heaps going. In the play test the blows are dealt by the server from where the player stands, not by a sword swung with the mouse, and nobody has fought the whole fight. A world whose Shardwastes were made before 0.21 has no hollow: that has no test |
| The Legion's forts and their captives | **Pass; not tried by a person** | Auto, new in 0.21.0. `LegionTests` (7 in all): where forts stand follows from the seed alone, all in the Kilnlands with their gates away from the Great Kiln; a fort is built once and saved, with a captain, six guards, eight who stand and four captives; blocks a player placed are left; those who stand wake together when a player comes near; fire does one of the Legion no harm and makes them hot, water on a hot one crazes them and a blow then does three times the harm; using a captive frees them and the towns of their colour trust the player more; opening the pen frees the others; the captain's fall breaks the fort and nobody new comes for three days. `LegionClientTest` takes pictures of the gate, the fort from above, the ranks, a legionary, the pen, the kiln, the captain, the freed captives running and the fort at night. They were looked at |
| Drying towers and marches | **Pass; not tried by a person** | Auto, new in 0.21.0. `LegionTests`: where towers stand follows from the seed, all in the Slipmarsh; a tower dries the slip round it and has three guards; with its fire out it is out for good, and the nearest town hears of it. `TownTests`: a lit tower sends five to a town where a player is; one of the town's people is taken and the town has one fewer; a led captive is not freed by asking; striking down the one who leads brings them home and the town trusts the player more; the others walk out and are gone. `MarchClientTest` plays it in the biggest town and takes pictures of a tower and of the march. In one of six runs no march set out, and the test now waits until one can; it has passed four times since. Its pictures were looked at: the tower with its smoke, its fire and its dried ground, the march setting out, and one of them leading somebody off, seen from above |
| The Unshaped | **Pass; not tried by a person** | Auto, new in 0.21.0. `LegionTests`: it rises once, by the first tower a player comes near; wet, a blow does nothing; by a campfire it stiffens and a blow counts; in water it does not stiffen; it swallows a player and they come out hurt; at each quarter it sheds wild lumps; it leaves the wet cone and the warden, and does not rise again. `MarchClientTest` has pictures of it wet and stiff, and they were looked at |
| The Mended and their monastery | **Pass; not tried by a person** | Auto, new in 0.21.0. `LegionTests`: the monastery is one place in the Shardwastes that follows from the seed, more than 250 blocks from the lair of Old Crazing; it is built once with six of the Mended; they cannot be hurt; they say how far and which way Old Crazing lies; a gold ingot gets 6 balls of grog. `LegionClientTest` has pictures of it from outside, from above and in the yard |
| The Bottle Kiln | **Pass; not tried by a person** | Auto, new in 0.21.0, built by the second lane. `BottleKilnTests` (3): while it burns neither a blow nor fire nor lava harms it, and it knows who struck; a bottle of something else does nothing and a bottle of water puts its fire out; then a blow harms it and fire still does not; it remembers that its fire is out when the world is opened again; it lights itself, and not while it stands in water; struck down it leaves one ember cone; it spits nothing until somebody has said what, then one at a time, none with its fire out, and no more than four; it tramples a player and sets them alight. `BottleKilnClientTest`: it spits a real Legionary, a bottle thrown by hand puts it out, and it falls. Its pictures were looked at: alight and out by day and night, from behind, spitting, put out, struck with the bar gone down, alight again, and what it leaves. The blows are dealt by the server from where the player stands. It swallows nobody, and nobody has fought it by hand. `LegionTests`: it walks in the fort nearest the Great Kiln, one of them however often the fort is manned; every one of 30 seeds has such a fort; what it spits is a legionary of no fort; when it falls there the world knows it is out, the pen is empty, and it does not come back. Rain as water has no test |
| Worlds from 0.18.0, 0.19.0 and 0.20.0 open | **Pass** | Auto: `SaveTests` with saves that 0.18.0, 0.19.0 and 0.20.0 themselves made, kept in `old/`. Nothing of the Legion is in a world from 0.20.0, and it is put up when someone first comes near. A world from 0.19.0 has no towns below saved, and gets them when someone first goes down. That has no test of its own |
| Tests that fail now and then | **Known** | `alliance_tests_an_ally_sends_soldiers` failed once in a full run while another build was using the machine ("no alliance yet"), and does not pass when run alone. `seep_tests_a_vein_joins_aseep_to_its_well` failed once in four runs ("they stayed by the seep"). Both passed unchanged when run again. The commands `/clayfolk below`, `seep` and `breach` have no test |

## Load

Dedicated server limited to 2 processors and 2 GB, 3 players, each at a large village or town of a different faction, 639 to 1,015 people in all. A tick has 50 ms.

| | Average tick | 99 in 100 under |
|---|---|---|
| Three cities in view | 8.4 to 10.6 ms | 11 to 21 ms |
| The same, each with a war party out | 9.5 to 11.3 ms | 14 to 18 ms |

In a profile, Clayfolk was in about 5% of the time used. The rest was Minecraft's own mobs and chunks. A virtual machine's processors are not the same as your host's.

**The most there can be in one place** (`CLAYFOLK_ONLY=GreatCity`): a great city of 643 people and 313 buildings with all four wonders, homes in trees, bridges, and a long wall to its subjects. One player, 4 processors, flat ground. Clayfolk's own part was 1.2 to 1.4 ms a tick with it in view and 2 to 3 ms while arriving, 26 ms at most. Coming there takes about 210 KB of packed chunks, against 48 KB for empty country, and 13 KB for the people and streets. Drawing was measured without a graphics card, so the times say little: Clayfolk's own code was 8 to 9% of the drawing thread, and smoke a fifth to a quarter.

**Known hitch:** now and then a single tick takes 0.1 to 0.2 seconds as a city first loads. In two early runs one took 0.7 and 1.1 seconds. Likely causes have since been fixed: waiting for chunks still being made, and doing path finding, clay pits and placing cities in one go. In a later run the slowest tick with cities in view was 52 ms. On 2 processors and 2 GB, Java itself also stops everything for 30 to 70 ms now and then to free memory, and that time is blamed on whatever step was running. Any tick over 0.1 seconds is now logged as "A tick took ..." with the step that was slow.

**Asking the core for a tick** used to take up to 6 ms on an overloaded processor, because waking the simulation's thread could cost the game its turn. The simulation now looks for work itself every 5 ms, and asking took at most 0.014 ms in 20,000 tries on 2 processors shared with 4 busy programs. To measure it: `cargo test --release -p clay-ffi -- --ignored --nocapture`.

The play tests above were run on 0.8.1. 0.8.2 changes only this, and was checked with the core, server and packaged tests, and the load test. 0.9.0 brings repairs, faster growth and more raids. The load test was run again with walls that stop rivals, gates, avatars and tree homes: a mean of 9.4 ms a tick with three cities in view and 10.7 with a war party out of each, against 7.1 with no cities near. The clay people's own part was 0.6 ms on average and 49 ms at most, for building. With three cities loading at once the slowest tick was 53 ms, mostly for planning a leg of road.

0.12.0 (walls, sieges and tree homes) was checked with the core and server tests, the packaged jar, the two-player test, and the Siege, Wall, Avatar, Folk, Tree, Repair, District, Envoy, Road and Start client tests. The War, Visuals and Mini client tests were not run again.

0.13.0 (small pieces, wonders, gates that shut to rivals, trade and letters) was checked with the core and server tests, the packaged jar, the two-player test, the load test, and the Letter, Wonder, Trade, War, Mini, Repair, Avatar and Visuals client tests. The District test was run by itself on the letters branch. Wall, Siege, Folk, Road and Start were last run on earlier versions of this code. In the load test Clayfolk used 0.5 to 0.7 ms a tick. Single ticks took up to 45 ms in the first seconds after three cities appeared at once, each time in another step.

0.14.0 (wars for a reason, weapons, siege engines and outposts) was checked with 149 core tests, 111 server tests, the packaged jar, the two-player test, the load test, and the Siege, Host, War, Letter, Wonder, Outpost, Trade, Road, Repair, Folk, Avatar, Visuals and District client tests. The Wall test passed before outposts were merged. Mini, Tree, Envoy, Shut and Start were last run on earlier versions of this code. In the load test Clayfolk used 0.44 ms a tick on average and 46 ms at most.

0.16.0 (daily life, natural walls, colours, streets, rumors) was checked with 224 core tests, 179 server tests in the normal, packaged and paused modes, the two-player test, the load test, and the Street, Folk, Road, Tree, Bridge, Trade, Wall, Siege, Letter, Rumor, Visuals, Host, Repair, Outpost, Supply, Mini, Wild, Loan, Shut, Night and Outline client tests. Stain, Animal, War, District, Envoy, Start and Mine passed just before daily life was merged. In the load test the mean was 9.9 ms a tick with three cities in view and 11.0 with war parties out. Clayfolk used 1.3 ms a tick on average, up from about 0.5 in 0.14.0, and 47 ms at most.

0.17.0 (avatars that dig, raid and hunt, altars, hearts, empires and their Great Wall, advancements, the field notebook, the shrinking potion, feasts) was checked with 283 core tests, 255 server tests in the normal, packaged and paused modes, the load test, the two-player test and 31 play tests. Real worlds made by each version from 0.10.0 to 0.16.0 were opened in it, played for 20 days, saved and opened again. Version 0.16.0 itself replaces the cities of a world from 0.15.0 or older that has two or more walls. In 60 worlds of 400 days there were 4.4 great cities, 0.9 avatars and 2.5 finished wonders each, and war a tenth of the time. In the load test the mean was 10.2 ms a tick with three cities and 1,035 people in view and 11.9 with war parties out. Clayfolk used 1.4 ms a tick on average and 59 ms at most, for planning a long wall.

0.20.0 (life below: towns of the Soft, stalls, potter and inn, sister towns, rare clays, loops, the kiln, armour, six animals, clay people of umber and grog, baking) was checked with 320 core tests, 342 server tests in one full run, and 17 play tests: the ten of the land below (Under, Seep, Sister, Town, People, Build, Loop, Kiln, Armour, Beast) and seven that use companions (Folk, Stain, Pouch, Heart, Trade, Altar, Shoulder). The other play tests, the load test, the two-player test and the packaged and paused modes were not run for this version. The survey of 60 worlds above was not run again: nothing in it changed. Nobody has played 0.20.0 by hand.

0.21.0 (the Legion: forts and captives, drying towers and marches, the Unshaped, the Mended and their monastery, crazing, the baked animals, the sherdling, Old Crazing and the Bottle Kiln) was checked with 320 core tests, 370 server tests in one full run, and 6 play tests on the finished version: Legion, March, Town, Under, Baked and OldCrazing. BottleKiln passed three commits earlier, before the Bottle Kiln was put in a fort, and its run on the finished version was spoilt by files being changed under it; it was not run again for this version. The other play tests, the load test, the two-player test and the packaged and paused modes were not run. The core did not change, so `clay-sim` was not run again. Nobody has played 0.21.0 by hand, and nobody has fought any of the three bosses by hand.

## Running them

`CLAYFOLK_ONLY` picks play tests, with or without `ClientTest` at the end. A name that does not exist fails.

```
cd mod
CLAYFOLK_ONLY=StartClientTest CLAYFOLK_SEEDS=clay,hills,river ./gradlew runClientGameTest   # new player, terrain
CLAYFOLK_ONLY=DistrictClientTest CLAYFOLK_SEEDS=clay ./gradlew runClientGameTest   # a great city; leave the seed out for flat ground
CLAYFOLK_ONLY=WarClientTest ./gradlew runClientGameTest       # fights, leaving, builds, reopening
CLAYFOLK_ONLY=SiegeClientTest ./gradlew runClientGameTest     # gates, and each kind of raid at a wall
CLAYFOLK_ONLY=OutpostClientTest ./gradlew runClientGameTest   # outposts by day, at night, and raided
CLAYFOLK_ONLY=BridgeClientTest ./gradlew runClientGameTest    # bridges between trees, and people on them
CLAYFOLK_ONLY=SupplyClientTest ./gradlew runClientGameTest    # caravans to an outpost and to a friend
CLAYFOLK_ONLY=LabourClientTest CLAYFOLK_SEEDS=hills ./gradlew runClientGameTest   # an avatar at work in real land
CLAYFOLK_ONLY=OreClientTest CLAYFOLK_SEEDS=hills,clay CLAYFOLK_MINES=8 ./gradlew runClientGameTest   # how much ore an avatar really finds
CLAYFOLK_ONLY=VisualsClientTest ./gradlew runClientGameTest   # the pictures
./gradlew runGameTestLoad                                     # server load

# Two players: start both at about the same time.
CLAYFOLK_ONLY=TwoClientTest CLAYFOLK_TWO=host ./gradlew runClientGameTest
CLAYFOLK_ONLY=TwoClientTest CLAYFOLK_TWO=guest ./gradlew runClientGameTestB
```

`CLAYFOLK_TWO=dedicated` hosts on a dedicated server instead. It needs `eula=true` in `mod/build/run/clientGameTest/eula.txt`, which means you accept Minecraft's EULA. This variant has not been run.

Until 0.15.0 a short name such as `Avatar` picked nothing, and the run still passed. Play tests of the changes merged on 28 December 2026 were therefore only really run at the end, all together. They turned up one fault: an avatar rarely came for a player its city hated.

## With every release: keep its save

`SaveTests` opens a real save of every version since 0.10.0. Whatever a version saved must still be there, and its cities must go on. That caught 0.17.0 refusing all worlds from before 0.16.0. So once a version is final, and before the version number goes up, keep a save made by it:

```sh
cd mod
CLAYFOLK_KEEP=$PWD/src/gametest/resources/old CLAYFOLK_ONLY=KeepSaveClientTest ./gradlew runClientGameTest   # about 3 minutes
```

That plays a world with a bit of everything and writes `<version>.dat`, about 40 KB. Commit it: `SaveTests` takes every file in that folder. Never replace or change one that is there, even if a test fails on it, as players have worlds like it.

- When something new is saved, add a command for it to `BUILD` or `BUSY` in `KeepSaveClientTest`, or the kept save will not hold it.
- A field that is new needs a default for older saves. The default must not be a stream, an iterator or anything else that is used up or changed.
- If something is meant to change on opening, let `SaveTests.kept` allow just that, and say why there.

## Play tests with no screen

A cloud container has no screen, no sound and often no way to the server that the game's sounds and translations come from. Play tests run there all the same:

```sh
apt-get install -y xvfb mesa-utils libegl1 x11-utils     # once
mod/tools/play-headless.sh UnderClientTest              # one test, see the script for what it sets
```

- The game asks for a kind of window that Xvfb does not offer through GLX. `SDL_VIDEO_FORCE_EGL=1` gets round that. The screen has to be 24 bits deep.
- The script skips Gradle's `downloadAssets`. If the game then stops while loading with `NoSuchFileException` for a file under `~/.gradle/caches/fabric-loom/assets/objects`, its list of sounds and translations names files that are not there. Keep a copy of `~/.gradle/caches/fabric-loom/assets/indexes/<version>.json` and take every entry out of `objects` whose file is missing. The game then starts without sound and in English, which is all a play test needs.
- Drawing is done by the processor, so a test takes two or three times as long as on a real machine, and pictures are the same.

## By hand

Not done yet. Tick them off as you go.

| # | Do this | It passes if |
|---|---|---|
| 1 | Give a new world to someone who has not read anything | They notice the smoke and reach the camp within 5 minutes |
| 2 | Let the same person find some clay | They craft a soldier and work out how to start a camp |
| 3 | Play for 20 minutes with sound on | Horns, digging and breaking pottery fit and do not grate |
| 4 | Let a camp try to kill you: `/clayfolk try kill` | It feels like a fight you can win or run from |
| 5 | Stand 16 blocks from two camps' soldiers | You can tell the factions apart |
| 6 | Start the game on Windows, and on a Mac | `/clayfolk` lists camps and does not say they are paused |
| 7 | Join a dedicated server with a friend, build and break near a village | You both see the same houses |
| 8 | Fly over a large village on an ordinary graphics card | It stays smooth |

## Trying bridges

`/clayfolk tree bridge` joins two homes in trees at the nearest camp at once, if any two are near enough. Make some first with `/clayfolk tree ladder`, `stairs`, `string` or `lookout`. Cities also build them by themselves, one at a time, within half a minute of a second home being done.

## Trying outposts

`/clayfolk outpost` gives the nearest camp a finished outpost at the nearest clay, with people in it, and says where. `/clayfolk outpost stone` and `/clayfolk outpost wood` do the same for a small quarry or a few trees. `/clayfolk outpost raid` sends the nearest rival after one. Stand by the outpost to see them arrive, which can take a few minutes from far away.

`/clayfolk supply` sends a caravan from the nearest camp to one of its outposts, with food or tools, and it brings home what has been dug. `/clayfolk supply clay` and `/clayfolk supply people` send help to the nearest neighbor. After `/clayfolk robbers`, rivals may go for these caravans too.

## Tests that start by themselves

`.github/workflows/checks.yml` runs on every pull request that is ready for review: clippy and the core's tests (only if the core, its settings or the check itself changed), `bridgeCheck`, `runGameTest` and `runGameTestPaused`, on Linux. Drafts and changes to documents only are skipped, and a new push stops the run for the one before. Everything else here is still run by hand.
