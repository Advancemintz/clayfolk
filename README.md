# Clayfolk

A Minecraft mod about tiny clay people and the unknown giant they live near: you. The design is in `docs/HANDOFF.md`.

**This is the first playable version** (stages 1 to 8), for Fabric on Minecraft 26.4.1. Camps appear by themselves, dig clay, build, fight each other, and make up their minds about you.

![A clay village after about eleven days](docs/images/village.png)

| Folder | What it is |
|---|---|
| `crates/clay-core` | The simulation. Knows nothing about Minecraft |
| `crates/clay-sim` | Command-line tool for testing balance and speed |
| `crates/clay-ffi` | The bridge Java calls |
| `mod` | The Fabric mod |
| `config/balance.toml` | Every balance number, used by both |

## Playing

Put `clayfolk-0.23.1.jar` and Fabric API 0.170.1 or newer in the `mods` folder of a Fabric 26.4.1 game with Java 25. Make a backup before using it in a world you care about. Worlds from older versions open in this one. Don't go back to an older version without that backup: Minecraft removes blocks the old version doesn't have.

If the saved cities can't be read, Clayfolk pauses them, leaves the file as it is, puts a copy called `cities.dat.broken` beside it, and tells the world's owner and admins in red what to do.

The first time a new version opens a world, it keeps a copy of the cities as the older version left them, called for example `cities.dat.before-0.18.0`. The newest three copies stay. To go back to one, close the world, open its folder, go to `dimensions/minecraft/overworld/data/clayfolk`, and rename the copy to `cities.dat` in place of the one there. That brings back only what the clay people know and remember: blocks in the world stay as they are now, so a full backup of the world is still better.

A new world starts with a camp some 60 to 110 blocks from where you begin. Look for a column of smoke.

To start a camp of your own, craft clay soldiers (a clay ball above a clay block), then crouch and right-click the ground to set four of them down close together, at least 90 blocks from any other camp. After about 20 seconds they light a fire.

There are pictures in [docs/visuals](docs/visuals/README.md), and a list of what has been tested in [docs/TESTING.md](docs/TESTING.md).

The quickest look: make a new creative world with cheats, type `/clayfolk goto`, then `/clayfolk skip 5`.

| To do this | Do this |
|---|---|
| See a camp's people, clay, health and opinion of you | Right-click its fire with an empty hand |
| Give it something | Right-click the fire with clay, stone or wood. Stone and wood show up in its next walls |
| Send a companion to live there | Right-click the fire with it |
| Greet them | Crouch twice, quickly |
| Get close without scaring them | Stay crouched |
| Accept a trade | Right-click the mat with what the picture shows |
| Pick up a companion | Right-click a volunteer or a naked stray with an empty hand |
| Snatch a soldier from a camp | The same on any soldier. They will not like it |
| Make a soldier | Craft a clay ball above a clay block |
| Set one down to live its own life | Crouch and right-click the ground. Four together start a camp |
| Throw your companion | Hold right-click, then let go |
| Mend your companion | Hold a clay ball in the other hand and right-click |

A knocked-out companion drops as an item and is never lost. It warns you of monsters behind you, and points to clay while you crouch.

**A soldier pouch holds five companions.** Craft it from two string, a clay ball and five leather. Right-click with it to put in the companion from your other hand, or use it on them in your inventory like a bundle.

| With the pouch | What happens |
|---|---|
| Hold right-click, then let go | They all fly out in a fan, and climb back in when they are done |
| Something hurts you | They jump out and defend you. Nobody fights their own people, and the badly hurt stay inside |
| Hold a clay ball in the other hand and right-click | Mends the one who needs it most |
| Crouch and right-click | Takes one out |

**There are 16 factions, one for each dye.** The people are made of Minecraft's own clay, stained with that dye, so a resource pack with other clay changes them too. Strays are plain clay. A new camp has about one chance in three of taking the colour of the nearest city, and otherwise gets any other. Each colour has its own nature: brown, black, gray and lime go to war easily, light gray, white and pink hardly ever. Worlds from before 0.15.0 keep their four factions: Brick is red now, Terracotta orange, Mud brown and Porcelain white.

![All sixteen colours, and giants](docs/images/clay-people.png)

**Start a faction of your own.** Craft a clay soldier with any dye to stain it. Four stained soldiers set down together found a camp in that colour, with roofs, cloth and flags to match. If the colour already has cities, yours joins them. In a mixed group the most common colour wins, and plain soldiers get any colour.

What each camp does about you depends on its faction and what you have done: keep away, study you, trade, leave gifts, drive you off or try to kill you. If that keeps failing, it tries something else. Large drawings in a village show what it thinks you are. Foxes, ocelots and untamed cats hunt the clay people, and rain slows them down.

Towns and cities raise clay giants when they can spare the clay. They stand guard at home, march on rival cities, and come for players the city wants dead.

| Giant | Raised by | Height | Clay blocks | Health |
|---|---|---|---|---|
| Clay Brute | Towns, up to 2 | 1 block | 8 | 40 |
| Clay Golem | Cities, 1 | 3 blocks | 40 | 150 |
| Clay Avatar | Great cities, 1 | A player's height | 100, and 8 diamonds | 160 |

A giant cracks as it is hurt, and a killed one simply dies, leaving half its clay behind.

They also wall in their cities, at their own size. A better stage brings a better wall, partly made from the old one:

| Stage | Wall | Height |
|---|---|---|
| Settlement | Stick fence | 1/2 block |
| Village | Earth and logs | 3/4 block |
| Town | Stone with towers | 1 1/4 blocks |
| City | Great wall: thick, mostly cobblestone, with a walkway and towers | 1 1/2 blocks |

- A new city starts on its great wall within a couple of days, even if the old wall is not finished. The first third does not wait for a full store of clay. Cobblestone you give makes it go faster.
- Walls have four gates, two blocks wide, and go around anything you built. They never replace your blocks.
- Stone and wood you give at the fire go into the wall first. It gets finished sooner and saves them clay.
- Soldiers of other factions cannot step or jump over a wall or fence, however low it looks. They have to break it. Giants do not step over one either, not even at home: they use the gates.
- City gates are real doors. They open for the city's own people and shut behind them. They open for envoys, and for you too unless the city wants you gone. Long walls between cities have the same gates, every 50 blocks or so and wherever a road or a path of their own people goes through. Gaps in long walls from before this version become gates when you come near.
- Walls help defenders against soldiers but not against giants. Raiders who break in leave a hole, which gets mended. So does any whole block you knock out.
- A city with a finished wall builds long ones to other cities of its faction, up to 3. They appear as you travel along them.

**Cities go to war for a reason:** clay they need, a rich weaker neighbour, or a grudge. They want one of three things: a clay pit, to rule the other city, or to destroy it and carry off its clay.

1. **Getting ready** takes 1 to 7 days. They make weapons, which pile up by the fire, and scouts watch the other side. If it looks too strong or they go hungry, they call it off.
2. **The demand.** The army waits outside with flags and drums while someone says what it wants. The other city has about a minute of play to decide, by how strong each side is and how proud its faction is.
3. **The outcome.** The army may leave again, the city may give in without a blow, or it fights. Some give in halfway through a fight.

![An army waiting outside a town](docs/images/army.png)

- A city that comes under another's rule keeps its people, homes and look. It pays clay now and then, and its gates open for its ruler's people. A strong city can rule several.
- Camps that are out of clay do not wait or ask. They just raid.
- **You count as strength.** Stand with a city that trusts you while an army waits, and the army steps back and may leave.
- A city that trusts you tells you its war plans at the fire.

**Tools.** Cities make their own shovels, pots and trowels from a clay ball each. Shovels dig faster, pots carry half as much again and fetch water, and trowels build faster. They wear out after 25 to 40 jobs, and the ones not in use lie by the fire. Hit someone who holds one and it drops. You can keep it, or give it to any city at its fire.

![Tools by the fire, a digger, pots on heads and trowels](docs/images/tools.png)

**Mines.** From village size a city digs a tiny mine by its fire. It changes no blocks of your world. The people find flint, then copper, then iron, and each layer needs a pick from the one before. A smith at a tiny anvil makes better tools from them: they work faster, hold more and last longer.

![A tiny mine, and a smith at the anvil](docs/images/mines.png)

**Your tools.** Give a camp a full-size shovel, axe or pickaxe by dropping it at the fire or right-clicking the fire with it. Four people carry it out to work on their heads: the shovel for clay, the axe for wood, the pickaxe for stone. They take no blocks from the world for it. It wears down as they work, and the city likes you better when it has served its time. Crouch and right-click the fire with an empty hand to get it back. Named or enchanted tools are only taken from your hand, never from the ground.

![Four people carry a shovel](docs/images/big-tools.png)

**Fire.** A city that has pots notices a fire inside its wall and within 24 blocks of a hearth. People form a line and pass water along until it is out, or give up for a while after two minutes. Campfires, soul fire and burning netherrack are left alone.

![A bucket line](docs/images/bucket-line.png)

**Animals to ride.** From village size, cities tame small animals that live nearby. Someone lays out bait, gets on and is thrown until it works.

| Animal | Good for |
|---|---|
| Chicken | Keeps hunters away |
| Rabbit | Faster scouts |
| Cat | Fighting, keeps hunters away |
| Fox | Fighting, more loot |
| Frog, spider | Fighting, gets over walls |
| Bee | Flies over walls |
| Axolotl | Digs faster |
| Silverfish | Digs faster, and under walls |

- Every faction has favourites, which are easier for it to tame and eat less. It can tame all the others too.
- They live by the fire and eat clay. Without any, they run away. Raiders who win take some home.
- Pikes stop riders.
- Your animals are safe. They never take wild ones you see, pets, or named or leashed ones. Lead one to the fire if you want to give it to them. Shears cut one of theirs loose, which they count as stealing.

![Raiders on a spider, a frog and a bee](docs/images/riders.png)

**A town at work.** Diggers pile clay beside the pit, haulers carry it to the store, and builders fetch bricks there and lay them where something is really being built. In the morning people sweep their doorsteps and fetch water, at midday they buy at the stalls, and in the evening they sit by the fire. They talk in pairs, turn their heads when you pass, and go inside when it rains.

![A town through the day](docs/images/town-life.png)

**A potion that makes you small.** Dear friends of a town are sometimes brought one. For five minutes you are as small as they are, and can walk their streets and go in at their doors. Curious ones come to look at you. Those who hate you see their chance.

**What you hear.** Small voices when they talk, greet you, are afraid, dance or mourn, hammers and shovels at work, a market's murmur, and the bell of the wonder at dawn and after work. A few at a time, so a great city is a murmur. The slider "Clay People" under Music & Sounds makes them quieter or silent, for you only.

**Something new to see.** The day after a wonder is finished, or something is made at its altar, people come to look at it. When an avatar comes home with a load, children run beside it and haulers carry the things to the store.

**Finding out.** There is an advancements tab for Clayfolk. A book and a ball of clay make a field notebook, which writes down what you have seen of them by itself.

**Streets.** People keep to the right of their streets and walk around houses and each other. Everyone has a pace and a place of their own, by the fire or beside a street.

**Walls that fit the land.** No two cities have the same outline. Where a river, lake or cliff is near enough, the wall ends in a tower and the water or cliff does the rest. A wall that already stands keeps its shape, and the next one gets the new kind.

**Nights and warnings.** Guards walk along the wall at night, and the gates stay shut to strangers until dawn. You can always leave. Fires on long walls warn the cities along them of an army, and rivals' caravans pay to pass.

**Rumors.** Cities tell each other about you and about their rivals, and now and then get it wrong. Somewhere you have never been may already like or fear you.

**Outposts.** Clay too far for a day's walk gets a small camp of its own, where one to four people live, dig and carry it home. Towns also send people for wood or stone while their wall needs it. They fell at most three wild trees or dig up to 12 blocks of natural ground, never anything you made. Rivals may plunder an outpost, and the city sets it up again later.

**Supply caravans.** Two to five people walk to an outpost with food or tools and bring home what was dug there. After a raid on an outpost, up to two stay as guards. A city with clay to spare also sends some to a friend that is short of it, or people if that friend is threatened. Robbers may lie in wait for them.

If you are near a raid on a walled city, you see it happen at the wall. Around a great city, that is the outer wall. Raiders without anything made for it try one of the first four ways in, a little over half the time the gate:

| Way | What happens |
|---|---|
| Gate | They break down the gate nearest to their home |
| Wall | They break a hole a little way along from it |
| Wooden horse | They leave a horse outside. If the city falls for it, it is rolled in and raiders jump out |
| False friends | They come with flowers, or during a truce, and are let in |
| Ladder | They climb over the wall, which stays whole. Defenders may push the ladder off |
| Catapult | It throws stones until there is a hole |
| Fusers | Clay people with creeper masks run at the wall and blow up |

![Raiders climbing a wall](docs/images/ladder.png)

**What armies bring.** Every faction has its own mix of soldiers, and a city takes more of whatever beats what it saw the other side use. Camps have only swords, settlements have bows too, and villages have everything.

| Soldier | Beats |
|---|---|
| Swords | Shields |
| Shields | Bows. They also stop most arrows and blasts |
| Bows | Pikes, and fusers on their way |
| Pikes | Giants |

- Towns make a ladder and cities a catapult, but only against a good wall. You can see it standing near their fire before they leave.
- Towers on stone walls have ballistae, which can shoot an engine to pieces. An army that loses leaves its engine behind, and the city keeps the clay.
- Fusers take 4 clay balls and 1 gunpowder each. Brown, green, gray and lime factions love them. White, light gray, light blue and cyan refuse them. The walls of red, black, purple and blue feel only half the blast. They never harm normal blocks. One going off beside you costs about a heart. Arrows, water, rain and cats stop them.

A trick that works makes the wall useless, but leaves it standing. It works about half the time, more often for a city they had a truce with. After any trick the city trusts no gifts or visitors for 30 days, and it does not make a truce with false friends for 40.

Cities never stop growing. Once its great wall is up and its homes are nearly full, a city opens a new district about 48 blocks away, with its own fire, homes and streets, and an avenue to the old middle. Each costs a third more clay than the last. People move there and still go to work from it.

**A city with three districts beyond its first is a great city.** It builds a second great wall around all of them. Only about one camp in 42 gets that far on its own, so there are one or two in a world after 200 days. Districts past the eighth stand outside the second wall.

![A great city](docs/images/great-city.png)

Where trees grow near the fire, new homes may go in them instead of on the ground. The more trees, the more likely: about 1 in 12 with one to three trees around the fire, and 17 in 20 in a forest. They build:

- A hollow trunk with a door, a porch and a loft.
- A house in the lowest leaves, reached by a ladder, a spiral stair around the trunk, or a string.
- A lookout with a tent and a flag on top of the tree, up a long string.

Homes in trees that stand near each other are joined by bridges: planks up to 5 blocks, rope up to 14. They cost no clay and keep a block away from anything you built. People on the lookout stroll across by day.

People climb up one by one at dusk and come down in the morning, and a few stay up there by day to keep watch. They only use trees that grew by themselves, and cut away a few leaves. They leave a tree alone if you built on it or placed its leaves. A hollowed trunk stays standing if they move away.

**A great city can shape an avatar: a clay person your own size.** It goes up in the open near the first fire, over 12 days. If the city likes or hates a player enough, it copies that player's skin in clay. Otherwise it looks like the city's own people.

![An avatar being shaped, and walking](docs/images/avatar.png)

- It is made at the altar of a finished wonder, from 100 blocks of clay and 8 diamonds. A great city comes across a diamond now and then, takes some from cities it raids, and takes yours at the fire. The city's screen shows how far along it is.
- It is about a match for a player in diamond armour.
- What it does depends on what the city thinks of you. It walks with a player the city trusts, fights monsters near them, and now and then has a present. It hunts one the city hates.
- The rest of the time it guards the city and goes along on raids. It leaves creepers alone.
- **It digs for real,** as fast as you would with the same tools, and carries as much as your whole inventory. It fells trees and plants them again, digs stone out of hills, and for iron, gold and diamonds digs its own stairs down with torches in them. It stays 16 blocks away from anything a player built.
- **It may go out alone,** without an army or a warning, and wipe out a camp, a village or a town that has clay worth taking. Great cities can beat it.
- **It may come for you** if its city hates you. A horn sounds at night, about three minutes before. It comes as far as 512 blocks and breaks through walls and doors at a player's speed, also yours. The blocks drop. It never touches chests or beds, and never comes while you are offline, in creative or on peaceful. Hurt it badly, get 72 blocks away, or hold out until dawn, and it goes home and rests for days.
- You can knock pieces off the statue, but they are put back, and the city minds.
- **To protect your land:** `/gamerule clayfolk:avatar_breaks_blocks false` stops it breaking anything on a hunt, and `/gamerule clayfolk:avatar_digging 0` stops it digging. With `mob_griefing` off it does neither.
- A city that loses its avatar waits 30 days before starting another, and needs the clay and diamonds again. Raiders who win while one is being shaped set it back 3 days.

**The capital of an empire may raise a colossus:** 8 blocks tall, with 400 health. That is rare: in 120 test worlds without a player, 26 had one by day 400.

![People around the colossus in its pit](docs/images/colossus-pit.png)

- It takes a great city with a finished wonder and an avatar, at peace. There is only one in an empire.
- It lies on its back in a ring of earth for 20 days or more, while up to 20 people shape it and the whole empire sends clay, 150 blocks in all. Then it stands up.
- You can break clay out of it while it lies there. That clay is lost to them, and they will hold it against you.
- It steps over houses and walls and never breaks a block. It guards its city, and goes along when the empire wants another city to bow. Most small ones do, when they see it.
- Its foot comes down for up to 9 hearts, a moment after you see it rise. From further off it throws clay. Killed, it leaves half its clay and its heart.
- **If its city trusts you** with 40 or more, right-click it with an empty hand and it carries you on its shoulder. Crouch to get off.
- Archers ride too: two on a golem, four on a colossus.

![A ride on its shoulder](docs/images/shoulder-ride.png)

**Great cities build wonders.** One goes up in the open over about 20 days, takes 160 clay blocks, and needs 16 of a rare thing. The city comes across one every two days or so. You can hurry it by giving some at the fire (crouch to give a whole stack).

Any city can build any wonder. It picks the one it needs most: a threatened one the bell, a warlike one the colosseum. With 5, 8 and 11 districts it may add another, so the greatest can have all four.

| Wonder | Needs | What it does once finished |
|---|---|---|
| Great Bell | Copper ingots | Rings when raiders come, so more people defend the city |
| Lighthouse | Glowstone dust | Its scouts look farther. At night its beam shows you the way from up to 400 blocks |
| Colosseum | Gold ingots | Better fighters. By day two of them fight for practice while you watch |
| Library | Books | Readier to make peace. Use an empty book on it for a copy of the chronicle of your world |

![The four wonders](docs/images/wonders.png)

- A city works on its avatar or its wonder, never on both at once.
- Raiders who win knock some of it down, and so can you. It gets mended. With less than half of it standing it stops working.
- The chronicle tells of towns and cities, raids, truces, avatars and wonders, starting from this version.

**Every finished wonder has an altar.** Avatars are shaped there, and each wonder has one thing of its own that is made on it:

| Wonder | Thing | For the city | For you |
|---|---|---|---|
| Bell | Listening ear | Hears raiders early, so more people turn out | Put it on a wall. It tells you about monsters within 40 blocks and gives a redstone signal |
| Lighthouse | Waking lump | Digs clay by itself for 4 days | Digs a clay ball every 20 seconds into a chest beside it, for about 4 days |
| Colosseum | Champion's clay | Makes one soldier much stronger | Makes your companion bigger, tougher and stronger, for good |
| Library | Memory tablet | New people are ready in half the time | Keeps your experience if you die carrying it. Read it to get that back |

![A city makes a memory tablet on its altar, and its avatar beside it](docs/images/altar.png)

If the city trusts you (25 or more), right-click the altar with 4 clay and 4 of what its wonder needs, and come back after 20 minutes. If it doesn't, you are chased off. Raiders who win carry off what the city has made there, but never what is yours.

**Golems can have a heart.** Give a town a blaze rod, an echo shard or a heart of the sea. A heart of fire burns whoever it hits, one of echo shouts, and both fire and sea stay strong in the rain. Without one, rain and water make giants slow and weak. A golem that falls leaves its heart.

![Golems with no heart, fire, echo and sea](docs/images/giant-hearts.png)

**Empires.** A city that is taken over answers to its new ruler and flies its flag. It grows unhappy when it is hungry, neglected, beaten or ruled by strangers, and one day it may break away, and others with it. If an unhappy one trusts you, give it a banner at its fire: the ruler's colour asks it to stay, any other tells it to go.

**The Great Wall.** An empire of three or more cities walls its whole border in one line, mostly of cobblestone, with gates for friends. It keeps 6 blocks away from anything you built. When an empire falls, its wall slowly crumbles.

**Feasts and quiet days.** The day after a won war, a new district or a peace, people dance around the fires until late. The day after a lost raid nobody trades, and people clear the rubble.

![A feast after dark](docs/images/feast.png)

**A hole in a wall weakens it,** and mending it takes stone, wood or clay.

Broken homes get rebuilt piece by piece, as they were, and it costs the camp the clay that was lost. Raiders who win wreck up to a fifth of the homes, and those are rebuilt too. Whatever you put in a gap stays there.

Every city keeps an eye on how it is doing. Its fire shows its health, made up of five scores: people, clay in store, clay it can still dig, homes, and safety since the last lost raid. Once a day it picks a plan from them:

| Plan | When | What changes |
|---|---|---|
| Growing | It is healthy | It may start wars of its own |
| Getting by | Nothing is wrong | Nothing special |
| Looking for clay | Its store or supply is low | More scouts, and no new giants |
| Recovering | It lost a raid in the last 5 days | It stays home and mends its walls faster |
| Looking for friends | It is failing, for 2 days or right after a lost raid | It moves in with the nearest healthy city of its faction with room |

A camp that knows of better clay goes there first. Movers take their giants and what clay they can carry. If their friends are gone or full when they arrive, they camp nearby.

They wear paths into the ground, from the fire to every door and out to their clay pits:

| Stage | Streets |
|---|---|
| Camp, settlement | Trampled earth |
| Village | Gravel with earth at the edges |
| Town, city | Raised stone on a gravel bed, in their own stone |

- Each settlement also has a road to the nearest one of its own faction within 1,000 blocks. Rivals only get one while they have a truce, and what was laid stays if they fall out. A road already begun also stays if one end changes hands. It appears as you travel along it, and is as good as the poorer of the two can manage.
- Paths lie on top of the ground and never replace it or anything you built. If you dig a bit up or change it, they leave it that way. Other holes, for example from a creeper, get filled.
- They cross water on lily pads at first, and later on floating wooden bridges. Boats cannot pass a bridge, but you can break a piece out and they leave the gap.
- Paths cost no clay. Trails to clay pits stay gravel at best.

Rivals fight over clay, but they can also make peace:

- A city sometimes sends envoys to a rival it has fought, or that wants the same clay. You can see them walking there and back, two together, with a white flag over the first one's head. They follow the road if there is one.
- Nothing is agreed until one of them is home. If you kill both on the way, there is no truce, and their city holds it against you. You can also pick them up.
- Envoys who are turned away put the flag down and walk home.
- The peaceful colours are the readiest to talk and the warlike ones the least. Any city is readier when it is short of clay or was just beaten.
- During a truce neither side raids the other, and a road can join them. It lasts 9 days unless they renew it.
- A city that has run out of clay may break a truce. The other side then turns its envoys away for 40 days.
- You see a message when you are near, and the city's fire shows who it has a truce with.

**Alliances.** Rivals who have renewed a truce twice become allies for 60 days. When an army sets out openly against one of them, the others send up to 12 soldiers, if they can be there in time. They stand by the fire, fight, and walk home. Without a player around this is rare.

![Soldiers on their way to an ally](docs/images/allies.png)

**Tribute.** A city that sees a far stronger rival getting ready for war may send envoys with clay, to stay in peace. The more they bring, the likelier it is taken. Then the war is off and there is a truce. You can stop them on the way, and they drop the clay.

![Envoys with a flag and clay](docs/images/tribute.png)

Friends trade, and so do rivals during a truce. Each city finds more stone or wood than it needs, and a little of one rare thing.

- Three people carry a load to the other city and bring something back. They swap clay, stone, wood, gunpowder, glowstone, books, gold and copper.
- Stone and wood go into the wall. A city that still needs a rare thing for its wonder buys it.
- Rivals without a truce may lie in wait on the open road, up to six of them. Whoever is left after the fight takes the load.
- If you kill or pick up a carrier, their share drops on the ground.

They also write to each other. A runner brings a friend news of free clay, or of a rival to look out for.

![A letter for you to carry](docs/images/letter.png)

**Someone may learn to read your hands.** Once a city has known you for 8 days and trusts you with 40, somebody there watches you for 3 days. From then on they bring you a note now and then: "Giant. Bring clay. We give shiny." The notes are true, but a warlike city writes worse of its neighbours than a gentle one. A companion who has been with you for 3 days writes about other cities you visit, seen through their own city's eyes. It never gets further than a few broken words.

**A city that trusts you may give you a letter to carry.** Someone walks up to you with it. It may be news, or an offer of peace for a rival.

| With a letter | What happens |
|---|---|
| Hold it | It points the way, and tells you how far |
| Right-click the fire it is for | They read it, and both cities like you more for it |
| Crouch and right-click | You break the seal and read it. They will notice, and an opened offer of peace is only half as likely to be believed |
| Right-click the fire it came from | They take it back |
| Keep it more than 4 days | The city gives up on it and trusts you less |

If a rival takes the offer, it gives you its answer to bring home. Without that there is no truce. You can also take a runner's letter by killing or catching them.

**The Underclay.** From 0.19.0 there is a land under the world, where the clay people came from. The whole design is in [docs/UNDERCLAY.md](docs/UNDERCLAY.md). What is in the game so far is the way there, the land, the towns of the Soft, their animals, the kiln, and clay people of better clay.

- Wandering clay people now mostly come from a few fixed places and walk away from them. One you pick up remembers where it came up: hold it and crouch, and it points back there, by turns with the nearest clay. A city that has come to trust you says on its fire's screen where the nearest such place lies.
- The place is a **seep**: a patch of clay with red-brown streaks and a wisp of steam. Every world has one within about 1,000 blocks of where it starts.
- Under the seep a **vein** of clay winds down through the stone, 40 to 80 blocks. It gets redder on the way and ends in **umber**. Dig along it. It only ever takes the place of natural ground, never of anything you built, and no seep comes up within 32 blocks of what you built.
- At the bottom is a **well**, a small room of clay, and in its wall a glowing **crack** that nothing can break. It is half a block wide. You do not fit.
- A ball of umber in an awkward potion brews the shrinking potion. Drink it and walk into the crack.
- You come out below at your own size, at the foot of a root that comes down from the sky. One piece of their world up here is one block down there. The time you had left to be small waits for you. Walk back into the light in the root and you step out of the crack small again, with that time, and grow when there is room.
- Everything soft below has the blue-grey of the clay you know from above, darker where it is wet and paler where it dries. What is baked has the colour of terracotta.
- The land near where you arrive is wet: the **Slipmarsh** and the **Coil Downs**, with caves under them. Umber lies in the ground there, and any shovel digs it. Far off, in a direction that depends on the world, the land dries out ring by ring: steppe, flats, wastes of shards, the Kilnlands, and at the heart of them the Great Kiln, with white heights behind it. Grog, ironclay and kaolin lie out there and cannot be dug yet.
- A bed works below. Without one, dying there wakes you above, at the crack you went in by.
- A city whose mine has gone below iron breaks through in the end. Then there is a small pit by the mouth of its mine, with a crack in its side.
- A superflat world is too shallow for a vein, so it has no seeps. Its cities can still break through.

**Life below**, from 0.20.0.

- **Towns.** The wet lands have towns of the Soft. They start as a fire and two shelters and grow by the same rules as cities above, in a world of their own that goes on whether you are there or not. They are built at your size, of whole blocks: round houses like jars and pots with a door, a bed and a lamp, a storehouse, a tower of coiled clay, and a paved square round the fire. Their people are as tall as you. Nothing a town builds takes the place of a block you placed.
- **Stalls.** Goods lie on a mat, and the keeper holds up what they want for them. Use the mat with that in your hand. A while later something new lies there. Taking the mat is theft, and they know who did it.
- **The potter** sits behind a wheel. For 8 balls of clay, umber or grog you get a clay person of that clay in the town's colour. Hold out a hurt one and it is mended. Hold one out with 4 balls of a better clay in your other hand and it is shaped again in that clay.
- **The inn** is the teapot. Its keeper tells you, in pictures, whether there is a bed, who the town is at war with or friends with, whether it is hungry, and whether it has a sister above.
- **Sister towns.** A city above that broke through gets a town of its own colour near the foot of its door. It thinks of you what its city does, and what you do for one counts with the other.
- **Rare clay to build with.** Umber, grog, ironclay and kaolin each come as a ball, a soft block, a baked block, bricks and tiles, with stairs, slabs and walls. A soft block bakes where it stands when fire, lava, magma or a lit campfire touches one of its sides. **Loops** are the tool for clay: an umber loop digs grog, a grog loop digs ironclay, and so on.
- **The kiln** is eight umber bricks round a furnace. It bakes a whole stack in one firing of three minutes, and it is the only way to make tiles and to bake grog, ironclay and kaolin. Umber also bakes in a furnace.
- **Armour** of umber and of grog is made from baked tiles. It guards as iron does and wears out sooner. The cracks show, and a ball of its clay mends it in any crafting grid. Grog eases falls and blasts.
- **Clay people of umber and grog.** A ball of the clay over a block of it, as with plain clay. Both have half as much health again. One of grog takes half from blasts and falls, and hits harder when thrown. Their clay shows through any dye.
- **Baking a clay person.** Put one in the kiln and fire it. Baked, rain is nothing to them, they are harder to hurt and hit harder. Nothing changes them again: no dye, no potter, no champion's clay, and no ball of clay mends them. They are whole again at dawn, also one that was knocked out. There is no way back, and gold mending is not in the game yet.
- **Animals.** Slipworms, potbellies, urnbacks, clay pigeons, marsh hounds and wild lumps live in the wet lands. A full potbelly fills a bucket with water. A town with a storehouse keeps three potbellies, and killing one is worse than theft.
- Not there yet: towns on stilts, the kiln master, glazier, smith, board, colosseum and library below, glazes, and people of ironclay and kaolin. Wars between towns below happen in their world, and you hear of them at the inn, but armies and sieges are not shown there.

**The Legion**, from 0.21.0.

- **Crazing** is how anything baked is fought. First heat it: fire, lava, or a hot block beside it, such as magma or a lit campfire or kiln. It glows, and fire does it no harm. Then get water on it within fifteen seconds: a bottle of water thrown within four blocks, a bucket poured where it stands, rain, or a pool. For ten seconds light shows through its cracks and every blow does three times the harm. Water on a cold one does nothing.
- **Animals of the dry lands.** Crackhounds hunt in packs in the Kilnlands and the Shardwastes. Steamers keep their distance and spit steam, which slows an unbaked clay person. A kiln ox is slow, very hard to hurt, and goes only for whoever hits it. Gargoyles come down on you from above. Sherdlings walk the Shardwastes and the Bonedry Flats: struck down, one falls into a heap and gets up twenty seconds later, unless water reaches the heap. None of them is born within 48 blocks of a bed or of a town's fire.
- **Legionaries** are baked people, pale orange, as tall as you, with 24 health and iron's worth of armour. They go for you and for your clay people who walk about. Many stand in rows and do nothing until you come within five blocks or strike one. Then all who stand near wake together.
- **Forts** stand in the Kilnlands: a square of baked brick round a bottle kiln, every one the same, with the gate looking away from the Great Kiln. A fort has a captain, six guards, eight who stand in their rows, and four of the Soft in a pen of iron bars. Open the gate of the pen, or use one of them, and they are free. The towns of their colour hear of it. One in three comes with you as a clay person, and the others leave a few balls of umber. A fort is broken when its captain falls. He leaves a grog loop and some ironclay. Three days later the fort has people again.
- **Drying towers** stand in the Slipmarsh: a chimney with a fire at its foot, three guards, and the slip round it dried to dust. While the fire burns, the tower sends five of the Legion to the nearest town within 320 blocks every three days, if you are in that town to see it. You hear a horn. Each of them takes one of the town's people and leads them off, and the town has that many fewer. Strike down one who leads somebody and that one goes home. Put the fire out, with water or a shovel or by breaking it, and the tower is out for good.
- **The Unshaped** is all the clay of the marsh that should have become people. It rises by the first drying tower you come within 40 blocks of. Wet, it cannot be cut, and it swallows whoever it reaches for three seconds. Within seven blocks of a fire it stiffens in five seconds and stays stiff for fifteen, and only then can you strike it. Standing in slip it never stiffens. At each quarter of its health it sheds two wild lumps. It leaves the wet cone, and the warden it swallowed: a champion of umber who comes with you.
- **Old Crazing** lies in a hollow with five pools in the Shardwastes, about 1,700 blocks from the Great Kiln on the side of the middle of the map. It is a head and seven lengths. Nothing harms the head while a length is left. A length that is struck down gets up again after fifteen seconds unless water takes it: knock the heap into a pool, or pour a bucket on it. It leaves the shard cone.
- **The Bottle Kiln** is a kiln on four legs that walks in the fort nearest the Great Kiln. While its fire burns nothing harms it, it sets alight whoever it tramples, and every ten seconds it spits out one of the Legion. Water puts its fire out for ten seconds: a bottle thrown within four blocks, a bucket poured where it stands, rain, or water it walks into. Strike it then. When it falls the pen of its fort opens, and every town below hears who did it. It leaves the ember cone.
- **The Mended** are baked people who broke and were joined with gold. They keep one monastery in the Shardwastes, not far from Old Crazing: a round wall of shards joined with gold, and a great urn with a bell in it. Use one with an empty hand and they talk, and tell you how far and which way Old Crazing lies and the Bottle Kiln walks. For a gold ingot they give 6 balls of grog. They cannot mend anyone yet.
- `/clayfolk below fort`, `tower`, `monastery` and `kiln` take whoever runs the world to the nearest one.
- Not there yet: the kiln wagon, the Legion coming up into the Overworld, the kiln golem, towns that fight back, the Bottle Kiln swallowing anyone, gargoyles carrying anyone off, and the Mended's mending. Those who are led off are gone: they do not turn up in a fort's pen.

**Courts and colours**, from 0.22.0.

- **Clay people of ironclay and kaolin.** A ball of the clay over a block of it, as with the others. One of ironclay hits twice as hard and walks a fifth slower. One of kaolin is thin: 8 health, and 12 once baked into porcelain. It walks a quarter faster, carries a bow, and shoots from 24 blocks.
- **Glazed people.** Put a baked clay person and a jar of glaze in a crafting grid, and they are dipped. Dipped is dull and does nothing. Fire them in the kiln once more and the glaze is on them for good. One glaze in a life. Celadon mends them in water and rain. Tenmoku: fire is nothing to them, and what they hit burns. Cobalt: when a fight is close they shout, and what stands within six blocks is stunned for three seconds. Ash: beasts take no notice of them. Crackle: blasts do half, and some of every blow goes back to whoever dealt it. Lustre: what they strike down leaves what it leaves once more.
- **The Kaolin Court** stands on the Kaolin Heights, behind the Great Kiln as you come from the middle of the map, 900 to 1,800 blocks beyond it. There is one. It is a white terrace with a rail, a gate with steps down, a hall of mirrors under a roof of glass, and four spires. Eight courtiers of porcelain live there. They run from you and say what they think. One who is broken does not come back, and the court does not forget it.
- **Raw glaze** lies in pools in halls of the caves below, about one to every eighteen squares of 96 blocks, in a bowl of calcite, and glows a little. It does not run, and wading in it is slow. A glass bottle takes up one block of it, and what is taken is gone.
- **Jars of glaze.** A bottle of raw glaze and one more thing make a jar, in any crafting grid: a blaze rod for tenmoku, an echo shard for cobalt, the ash of a kiln moth for ash, shards and gunpowder for crackle, the shell of a glaze beetle and a gold ingot for lustre. A heart of the sea with four bottles makes four jars of celadon.
- **Animals of the caves.** Glaze beetles feed at the pools and leave a shell. Kiln moths circle the nearest fire or lamp, so following one leads to a kiln, a camp or a torch; they leave ash. Sherd crabs are shy, fetch blocks of shards that lie about and grind each into two balls of grog. A lurking jar looks like any jar until you come near without sneaking: then it hops after you and bites. Its lid shifts now and then, which gives it away.
- **Armour of ironclay and of porcelain.** Ironclay guards as diamond does and wears out sooner, slows you by 3 in 100 a piece, and you are thrown less far. Porcelain is light: 3 in 100 quicker a piece, guards between iron and diamond, breaks soonest of all, and whoever strikes you by hand is cut by its shards.
- **Glazed armour.** A piece of baked clay armour and a jar in a crafting grid make a dipped piece. Fire it in the kiln and it is glazed for good, with one glaze in its life. Every power is by the piece, and four pieces do four times what one does. Celadon heals you in water and rain. Tenmoku takes a quarter of fire's harm a piece, and whoever strikes you by hand burns. Cobalt shouts when you are harmed, and what stands near is stunned. Ash lets the beasts below see you from less far: with four pieces, a tenth. Crackle eases blasts and sends some back. Lustre gives one chance in eight a piece that what you kill leaves its loot twice.
- **The Empress of Kaolin** waits in the hall of mirrors: a duellist of white porcelain with a blade, 60 health and iron's worth of armour. When she has somebody to fight she steps apart, and she and her likenesses stand in a ring about you. Only a blow to the right one counts. A likeness breaks at one blow, and holds its blade in the left hand where she holds hers in the right. She turns aside what is shot at her, and a likeness breaks from it, so an arrow tells which is which. She is fought in three bouts, with two, three and four likenesses, each quicker and harder. Between bouts she kneels and nothing harms her. Heat and water do nothing to her. She does not leave her hall, and left alone for half a minute she is whole again.
- **How it ends with her.** If you have killed none of her Court, she does not die at the end of the third bout: she kneels to you and holds out the white cone, and is no danger from then on. If you have, she fights to the end and leaves the cone when she breaks. Either way the towns below hear of it.
- **The Wire and the Sponge** are the first two of the potter's tools. The Wire is two sticks with an iron ingot between them: a thin sword, quicker and weaker than iron, that does twice the harm to anything of clay. That is everyone and everything this mod brings, your own clay people too. The Sponge is four blocks of wool. Used on water or slip it takes up the block and holds three squeezes. Squeezed out, it wets what is before you: a hot baked thing crazes, a heap of shards does not get up again, the Bottle Kiln's fire is out, and whatever burns stops burning.
- **Umber goes by caravan.** A town with a kiln sells the umber it has no more use for, at four to a block of clay. A town without one buys it until it has enough for a kiln of its own. Robbers leave it on the ground like anything else.
- **Kilns above.** A town from village size that has 16 umber builds a kiln by its fire: bricks of umber with a fire in them. From then on its soldiers are baked. They fight better by 15 in 100, rain does not slow them at home, and a blast does half as much to their wall. Umber comes from a mine that broke through, or from a caravan.
- **Kiln parties.** Once you have beaten one of the great ones below, the Legion starts to come up: about every eight days a dozen baked soldiers and an ox with a kiln on its back come up at a seep that has a town within 600 blocks, and walk to that town. If they win, half of its people are baked and gone. Six more come for each further one you beat. You see them as people of the size of clay people. Break one and the party has one fewer. Break the ox and the rest go back down, as they have nothing left to bake anybody in. They change no block. A town that saw a kiln party is readier for a truce for ten days.
- `/clayfolk below court` takes whoever runs the world to the Court. `/clayfolk kilnparty` brings a party up for the nearest camp at once, and `/clayfolk kilnparty kiln` gives that camp a kiln.

Not there yet: tools from an act, the other potter's tools, the Mended's mending, towns that fight over a seep, baked giants, and smiths who work rare clay. The Wire does not split blocks. Raw glaze does not come again once a pool is empty.

**The Great Kiln**, from 0.23.0.

- **The Great Kiln** stands in the middle of the baked lands, about 6,000 blocks from where the world starts. `/clayfolk below great` takes whoever runs the world there. It is a round hall 41 blocks across under a cone, with a stack on top, 47 blocks high in all, and embers burn in its walls and floor. Nobody breaks its brick, its floor or its door, with any tool. Twelve of the Legion stand in hollows in the wall and sleep. Walk up to one and nothing happens.
- **The door and the four cones.** Beside the door are four seats. Turn to a seat with a cone in your hand and it is set in: the wet cone of the Unshaped, the shard cone of Old Crazing, the ember cone of the Bottle Kiln and the white cone of the Empress. Each goes in once, in any seat. With the fourth the door is gone, for good and for everyone.
- **The Kiln King** stands in the middle of the hall: five and a half blocks tall, of dark baked clay, crowned, with 300 health. He lights the eight vents in the floor, and a lit vent burns whoever stands on it. While he is whole nothing harms him. Water puts a vent out: a bucket poured over it, a bottle of water that breaks by it, the Sponge squeezed out over it. He lights one again every ten seconds, but never one that water stands on. When six of the eight are out at once he is crazed: light shows through his cracks, blows harm him from then on, and every fifteen seconds he calls two of the Legion out of the wall. With a third of his health left he is overbaked: he heats the hall again, hits harder, walks slower, and glaze runs from him across the floor at you and burns whoever stands in it. All through the fight he stamps: he lifts his arms for a second, and then whoever stands on the ground within six blocks is hurt and thrown. Whoever is in the air is not. He never leaves his hall, and a blow from outside it does nothing. Left alone for half a minute he is whole again. He leaves his crown, which you can wear.
- **When the King is broken,** his fire goes out, and with it the fire in every one of the Legion, above and below. They stand where they are and nothing wakes them. No fort is manned again and whoever is in a pen walks out of it. The fires of the drying towers go out and nobody marches on a town. Every baked animal turns to a grey statue where it stands: crackhounds, steamers, kiln oxen, gargoyles, sherdlings, and Old Crazing and the Bottle Kiln if they still stood. A statue does nothing and can be broken for what it would have left, the two bosses for their cones. Every town below hears of it. The Great Kiln goes dark, what shut its stack falls in, and daylight comes down the stack onto the floor, which cracks over the First Pool.
- **Opening the First Pool** takes many hands and no fighting. People come in by the door and stand round the cracked floor: two whatever anyone thinks of you, and one more for every town below and city above that trusts you as a friend, up to sixteen. While you are in the hall they break the floor up from the top down, and then carry slip in until the pool is full. Two take about forty minutes, sixteen about five. You can break the cracked floor yourself as well.
- **First clay** lies at the bottom of the pool: 21 blocks, nearly black, with small lights in it. Only a loop of kaolin gets it out. It is all there is in a world.
- **Armour of first clay** is the best there is below. Lay a piece of ironclay armour and four balls of first clay in a crafting grid, and the piece comes out as first clay, with its wear, glaze, name and enchantments as they were. A set takes 16 balls, four of the pool's 21 blocks. It guards as diamond does, weighs nothing, and a piece you wear mends itself, one point a second, while you stand on clay or mud or in water or slip. A ball of first clay mends a quarter of a piece.
- **Clay people rise from the open pool** again, one every half minute while you are there, and walk out by the door into the land.
- **Someone of first clay** rises for you when you come to the open pool, once for each player. They are dark with lights in them, have 20 health, and are never baked. They walk up to you and hop into your hand like any companion. Set them down, crouch and turn to them, and they take up the next of sword, bow, shield and pike. They push a note into your hand that says, in their few words, what really happened below. Above, they write to you about a city on the first day, and take nobody's side.
- **Above, after the King:** no more kiln parties come up. Clay comes back to the ground near open seeps, a little each day, so towns near one do not run out. By a seep you stand at, one block of clay wells up every minute, where you dug or where the ground is earth. About half of the strays who come up and find nobody go home again.
- `/clayfolk below ending` makes it as if the King had been broken, for whoever runs the world.

Not there yet: mending anything with gold, and with it the other way to end it. The Rib and the Needle, the last two potter's tools. The kiln wind does not drop and no slip rain comes back. Dried land does not soak soft again. The Great Kiln cannot be seen from far off.

**Rules for your world.** These are on Minecraft's own game rules screen, and work in a world that is already running. With the usual values nothing is different.

| Game rule | Values | What it does |
|---|---|---|
| `clayfolk:new_camps` | `none`, `few`, `usual`, `many` | How many wandering clay people turn up. Camps you make always work |
| `clayfolk:clay_wars` | `peaceful`, `usual`, `fierce` | Peaceful: no wars, no robberies and no avatar that hunts you. Small places move in with bigger ones instead, so great cities still come about |
| `clayfolk:avatar_hunts` | `true`, `false` | Whether avatars may come for players |
| `clayfolk:avatar_breaks_blocks` | `true`, `false` | Whether one may break what you built on the way |
| `clayfolk:avatar_digging` | a number, 0 for none | How much avatars dig for real |
| `clayfolk:clay_giants`, `clayfolk:clay_avatars` | `true`, `false` | Whether they make new ones. Those that live stay. The colossus counts as a giant |
| `clayfolk:most_camps` | 0 to 100 | No new camps while so many are alive |
| `clayfolk:camp_distance` | 200 to 5000 | How far out new camps start, in blocks |
| `clayfolk:underclay` | `true`, `false` | Whether cracks let anyone through. Off, they are shut, and nothing else changes |
| `clayfolk:new_seeps` | `none`, `few`, `usual` | How many seeps there are. Those already in the ground stay |
| `clayfolk:kiln_parties` | `none`, `few`, `usual` | How often the Legion comes up to bake a camp. `few` is half as often. None come before you have beaten one of the great ones below, and none with `clay_wars` on `peaceful` |

| Command | What it does |
|---|---|
| `/clayfolk` | Shows the camps near you and how much game time the mod uses |
| `/clayfolk goto` | Takes you to the nearest camp |
| `/clayfolk skip <days>` | Lets days pass for the clay people only |
| `/clayfolk raid` | Sends raiders to the nearest camp. Add `gate`, `wall`, `gift` (the horse), `guests`, `ladder`, `catapult` or `fuse` to choose how they get in |
| `/clayfolk war <goal>` | The nearest camp prepares a war on a rival, for a `deposit`, to `rule` it or to `destroy` it |
| `/clayfolk tools` | The nearest camp gets five of each tiny tool |
| `/clayfolk mine` | The nearest camp's mine gets down to the next ore |
| `/clayfolk breach` | The nearest camp's mine breaks through to the land below |
| `/clayfolk seep` | Says where the nearest seep is |
| `/clayfolk kilnparty` | A kiln party of the Legion comes up at the seep nearest the nearest camp, and makes for it |
| `/clayfolk kilnparty kiln` | The nearest camp has a kiln |
| `/clayfolk gear` | The nearest camp gets a shovel, an axe and a pickaxe from you |
| `/clayfolk animal <kind>` | The nearest camp gets an animal, if it has room. `animal tame <kind>` has it try to tame one |
| `/clayfolk supply` | The nearest camp sends a caravan to an outpost. Add `clay` or `people` to help a friend instead |
| `/clayfolk outpost` | The nearest camp gets a finished outpost, and says where. Add `clay`, `stone` or `wood` to choose what for, or `raid` to have a rival go after one |
| `/clayfolk demand <goal>` | A rival's army comes to the nearest camp and says what it wants |
| `/clayfolk try <approach>` | Makes the nearest camp try `avoid`, `study`, `trade`, `drive_off`, `kill` or `appease` |
| `/clayfolk giant <brute, golem, avatar or colossus>` | Has the nearest camp raise a clay giant |
| `/clayfolk craft <wonder>` | Gives the nearest city what is made at the altar of the `bell`, `lighthouse`, `colosseum` or `library` |
| `/clayfolk hunt` | The avatar of the nearest city comes for you, if that city hates you |
| `/clayfolk lone` | An avatar comes to raid the nearest camp, all alone |
| `/clayfolk empire` | The nearest camp answers to a rival |
| `/clayfolk rebel` | The nearest city that answers to another breaks away, if it dares |
| `/clayfolk wonder` | Gives the nearest camp its finished wonder. Add `start` to have it begin instead |
| `/clayfolk giant shape` | The nearest camp starts shaping an avatar, whatever its size. Follow with `skip` to see it grow |
| `/clayfolk giant pit <percent>` | The nearest camp has a colossus that is finished so far |
| `/clayfolk truce` | The nearest camp makes a truce with a rival |
| `/clayfolk ally` | The nearest camp and a rival become allies |
| `/clayfolk help` | The same, and the ally sends soldiers |
| `/clayfolk offer` | The nearest camp brings a rival clay for peace |
| `/clayfolk envoys` | The nearest camp sends envoys to a rival, who may say no. It needs at least 6 people |
| `/clayfolk caravan` | The nearest camp sends a caravan to its neighbour |
| `/clayfolk robbers` | A rival lies in wait for the nearest camp's caravan |
| `/clayfolk runner` | The nearest camp sends a runner with a letter to its neighbour |
| `/clayfolk letter` | The nearest camp gives you a letter to carry |
| `/clayfolk wall <kind>` | Gives the nearest camp a finished `fence`, `earth`, `stone` or `great` wall. `long` adds one to its nearest neighbour |
| `/clayfolk grow <districts>` | Makes the nearest camp a city with up to 10 more districts, and the people and clay for them |
| `/clayfolk tree <kind>` | The nearest camp makes a home in a tree by its fire: `hollow`, `ladder`, `stairs`, `string` or `lookout`. `tree bridge` joins two of them |
| `/clayfolk streets <kind>` | Gives the nearest camp at least `trail`, `gravel` or `stone` streets until the world is closed |
| `/clayfolk village` | Builds the sample village |

All but the first need cheats.

## The mod

- The simulation runs on its own thread, so slow cities cannot hold up the game.
- Cities, soldiers and opinions are saved with the world.
- If the core cannot load or fails, cities pause, `/clayfolk` and the log say why, and the game carries on. Saved cities are kept.

### Mini blocks

One block can hold 64 pieces, each a quarter of a block wide. Any ordinary full block can become pieces.

| To do this | Do this |
|---|---|
| Make a chisel | Craft an iron ingot diagonally above a stick |
| Split a block into 64 pieces | Chisel in main hand, block in the other, right-click |
| Change shape (cube, slab, post, stairs, pane, door) | The same, with pieces in the other hand |
| Turn 64 pieces back into a block | The same, while sneaking |
| Place a piece | Right-click with it |
| Remove one piece | Hit it with the chisel |
| Remove everything in that block | Break it with anything else. All pieces drop |

To build it (needs JDK 25, plus the tools listed in `build-natives.sh`):

```
./build-natives.sh                    # Rust core for every platform
cd mod
./gradlew build bridgeCheck           # the jar goes in build/libs
./gradlew runGameTest                 # tests inside a real server
./gradlew runGameTestPaused           # the same with the core missing
./gradlew runClientGameTest           # plays the real game and takes screenshots
CLAYFOLK_EULA=true ./gradlew duoTest  # a dedicated server and two real players, about 2 minutes
CLAYFOLK_EULA=true CLAYFOLK_BENCH=crowd ./gradlew bench   # server tick times with three cities; run nothing else meanwhile
CLAYFOLK_SEEDS=a,b ./gradlew runClientGameTest   # the terrain part on seeds you choose
./gradlew build gametestJar && ./run-packaged.sh   # finished jar on a Fabric server
```

The longer play tests, the two-player test and the load test are described in [docs/TESTING.md](docs/TESTING.md).

`duoTest` and `bench` start a real Minecraft server, so they need `CLAYFOLK_EULA=true`, which means you accept [Minecraft's EULA](https://aka.ms/MinecraftEULA).

On a machine with no screen, run `runClientGameTest` under `xvfb-run` with `SDL_VIDEO_FORCE_EGL=1` and `SDL_VIDEO_X11_FORCE_EGL=1` set. If Minecraft's asset servers are blocked, add `-x downloadAssets`: it runs without sounds.

The same finished jar has been started on real Windows, macOS (Apple silicon and Intel) and Linux x86-64 servers, both with its core and with the core missing: see `.github/workflows/platforms.yml`. The game window has only been run on Linux, and the Linux ARM core has not been run.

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

**Balance.** A new world starts with 3 camps. Every later camp is founded by strays. Average of 20 worlds (seeds 900-919, not used for tuning) after 200 days, with nobody playing:

| Died out | Camp | Settlement | Village | Town | City |
|---|---|---|---|---|---|
| 75 | 4 | 5 | 6 | 21 | 7 |

**How rare great cities are.** Average of 60 worlds (seeds 900-959) of 400 days, with nobody playing:

| Day | Cities | Great cities | Worlds with a great city | Soldiers in the largest city |
|---|---|---|---|---|
| 40 | 0.3 | 0 | 0 of 60 | 134 |
| 100 | 2.5 | 0.5 | 25 of 60 | 255 |
| 160 | 5.0 | 1.1 | 41 of 60 | 303 |
| 200 | 7.5 | 1.6 | 48 of 60 | 324 |
| 300 | 12.6 | 3.3 | 60 of 60 | 370 |
| 400 | 16.6 | 4.4 | 60 of 60 | 408 |

By day 400:

- The first great city came on day 110 (median).
- 45 had an avatar, the first typically on day 235. There were 1.1 per world.
- 53 had begun or finished a wonder, with 2.1 finished per world.
- Cities prepared 316 wars per world and called off 4 in 10 of them. 90 cities gave in and 25 were destroyed. Villages and bigger places are at war a tenth of the time.
- 14 sieges per world used ladders and 4 or 5 a catapult, and 38 fusers ran at a wall.
- There were 190 truces per world, 36 of which became alliances. Allies sent help 2 or 3 times.
- 264 animals were tamed per world, and cities sent 1,570 supply caravans.

To repeat it: `cargo run --release -p clay-sim -- --great --seed 900 --seeds 60 --days 400`.

**Walls.** Raids now leave more walls broken than before version 0.9. In a sample of worlds, 44 of 77 great walls were whole on day 200, and 111 of 183 on day 400. The rest were being built or mended. Of 142 long walls begun by day 400, 15 were finished.

**Speed.** One thread, one tick at a time, over a full day, with up to 200 bands of strays:

| Soldiers | Mean | 99% of ticks under | Slowest tick |
|---|---|---|---|
| 5,000 | 1.5 us | 3.8 us | 696 us |
| 10,000 | 2.4 us | 5.9 us | 745 us |

The slowest ticks are probably when every stray moves at once, four times a day. Spreading that out should remove the spike.

The target is 2,000 us (2 ms). This covers city and stray logic only. The next table covers the rest.

**Inside Minecraft.** Measured on a dedicated server with stand-in players, on a 4-core 2.1 GHz Xeon, one run each. The mod's share of each server tick, with one player and one camp growing into a village over 7 skipped days (`CLAYFOLK_BENCH=arrive`):

| World seed | Mean | 99% of ticks under | Slowest tick |
|---|---|---|---|
| clay (forest) | 0.9 ms | 8.6 ms | 22 ms |
| hills (forest) | 0.7 ms | 10.6 ms | 17 ms |
| river (mountain) | 0.8 ms | 7.3 ms | 22 ms |

Three cities of three factions, 345 soldiers and 31,542 pieces, with a player at each (`CLAYFOLK_BENCH=crowd`, seed clay):

| | Mean | 99% of ticks under | Slowest tick |
|---|---|---|---|
| The mod, all three cities appearing at once | 2.1 ms | 13.0 ms | 21 ms |
| The mod, once settled | 0.3 ms | 2.0 ms | 4 ms |
| The whole server tick, once settled | 34.4 ms | 76.4 ms | 104 ms |
| The whole server tick with the core missing | 33.1 ms | 69.4 ms | 97 ms |

A whole tick is 50 ms. Most of it here is Minecraft itself, which has three separate places loaded on a slow machine. `/clayfolk` says what the slowest tick was mostly spent on.

That was before walls and giants. Two runs of the clay seed with a thick wall and a long one built as well gave a mean of 0.7 and 0.8 ms and a slowest tick of 15 and 33 ms, none of the slow ticks spent on walls. On flat ground, planning and building a wall took 2 to 11 ms in its slowest tick, and most ticks took under 1 ms. Finished walls are ordinary blocks and cost nothing more. With streets and roads as well, one run of the clay seed gave a mean of 1.0 ms and a slowest tick of 23 ms. Planning a leg of road took up to 18 ms there.

**Drawing.** The sample village is 265 blocks holding 3,247 pieces. It draws 3,575 faces instead of 19,482, because hidden faces are skipped and touching ones are merged, rows of slabs and posts too. Working them all out takes 4 to 8 ms, and only happens when something changes.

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
- Cities also build when their store is nearly full, not only when homes are full. Otherwise a camp losing people to hunters sat on its clay for days.
- Factions raid more often than first planned, and rest 3 days between raids instead of 8.
- Raiders send 60% of their soldiers and defenders field 40%, because raids almost never worked before.
- Upkeep is 1 ball per soldier every 8 days, not 4.
- Cities grow only if known clay will last: 30 days for a camp, 60 for a settlement, 90 for a village, 120 for a town and 90 for a city. Without this, almost every camp became a town.
- A city needs 320 blocks of clay and 5 claimed deposits, not 220 and 2, so cities come late in a player's own progress and stay special.
- Only 40 people in a town or city can live by making clay from mud, and 32 more for each district. More than that need real clay. Without this limit, one camp in six became a great city.
- A city shows more pieces for its clay than a town does, and the same number for every district however dear it was.
- A town needs 3 deposits claimed over its lifetime, not 2.
- Villages and larger places sometimes go to war with their most serious rival within 1,500 blocks, even with clay to spare. Those with a giant do so more often and take on anyone.
- Work is split across threads only when a step has at least 1,000 events. Below that, extra threads made it slower.

## Simplified for now

- Ordinary soldiers are drawn by each player's game and are not real mobs. Only ones dealing with a player, strays and companions are, which is what keeps large villages cheap.
- When a camp has no player nearby, its buildings catch up quickly once someone arrives.
- Roads between cities are not repaired. A wall only gets whole missing blocks back, for free.
- A raid is decided by the simulation. The fight you see is a show of it.
- Towns, cities and their districts use the same buildings as villages, only more of them.
- In a thick forest a colossus walks through trunks if there is no way around. A pit more than 4 deep holds it.
- An avatar copies a skin only while that player is or has been online with you. Until then it wears one of the game's standard skins.
- An avatar cannot trade, and its work (bringing clay, going to war) happens in the simulation, not before your eyes.
- Pieces come in three shapes. Stairs, windows and doors come later.
- Only clay limits how many houses a camp can build. Stone and wood you give save it clay on its wall, and show up in houses, but it does not need any.
- Raids on a city without a finished gate are shown near the fire. Nobody patrols the walls yet.
- Most soldiers you see are only pictures of the simulation and walk where it says. They use gates, go around other cities, and stop where a rival's long wall is in the way. Its gates stay shut to them. People who are boxed in with no way home wait half a day for somebody to open the wall, and then join the city that built it or die.
- Envoys who meet an enemy on the way do not fight.
- Boats come later. Defenders at a wall fight on foot, and digging with an axolotl or silverfish gains little.
- The 16 colours share four styles of building. Only roofs, cloth and flags differ.
- The stalls in a town are for its own people. You trade by the fire, as before.
- Clay people live in the Overworld only, and walk on the surface. They do not go into caves.
- They cannot open doors, only their own city gates.
- If the country between a camp and its clay is not loaded, they are drawn walking straight there until it is, apart from any walls. They may pass through a tree then.
