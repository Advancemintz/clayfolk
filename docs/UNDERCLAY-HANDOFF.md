# Building the Underclay with two pairs of hands

The plan is [UNDERCLAY.md](UNDERCLAY.md). This page splits its building into two lanes that can go on at the same time, says what is there already, and lists what a second builder needs to know. Read sections 5 to 13 and 15 to 16 of the plan first.

## What is built

Both lanes are finished and merged for 0.20.0, for 0.21.0 and for 0.22.0. This page is kept for what it found out about the game and for how the work was split. What follows is as it stood when the lanes began.

On the branch `claude/underclay-plan`, as of 0.19 in the making:

| Part | Where |
|---|---|
| Seeps in the core, strays that start at them, a fourth layer of a city's mine that breaks through | `crates/clay-core/src/doors.rs`, `strays.rs`, `city/mine.rs`, `[doors]` in `config/balance.toml` |
| The land below: eight lands and caves, from the seed alone | `mod/src/main/java/dev/clayfolk/under/Lands.java`, `UnderGenerator.java`, `UnderBiomes.java` |
| Blocks and items so far: umber, baked umber, umber bricks, streaked clay, the seep, the crack and its light, marl, coiled clay, clay turf, leatherhard, bonedry, shards, grog, ironclay, kaolin, taproot, clay reed | `under/UnderContent.java`, and what `mod/tools/underclay_data.py` and `underclay_textures.py` write |
| The door: through a crack small, out below full size, back small with the time that was left, waking at the door after dying below | `under/Travel.java`, `Doors.java`, `CrackBlock.java`, `CrackLightBlock.java` |
| The seep, vein and well in the Overworld, a city's breach, strays and companions that know their seep | `city/Seeps.java`, `Wildlife.java`, `folk/Rider.java`, `SoldierMob.java`, `CompanionItem.java` |
| Brewing the shrinking potion from umber | `data/clayfolk/recipe/brewing/shrinking_potion.json` |

Not there yet: anything alive below, anything to make from the rare clays, kilns, towns, the Legion, the courts, the bosses.

## The two lanes

They are cut so that each owns its files. Lane A is the simulation and everything that hangs on it. Lane B is what the land holds and what a player makes, none of which needs a town to exist.

| | Lane A: people and towns | Lane B: beasts and craft |
|---|---|---|
| **Owns** | `crates/**`, `config/**`, `mod/.../city/**`, `mod/.../folk/**`, `mod/.../net/**`, `under/Travel.java`, `Doors.java`, `Lands.java`, the crack blocks | Everything else in `mod/.../under/**`, new files in `mod/src/client/java/dev/clayfolk/client/under/**`, `mod/tools/underclay_*.py`, the biome files' lists of what lives there |
| **0.19** | Finish: docs, the kept save, the version | Nothing |
| **0.20 Life below** | One `Cities` per world. Towns below at four times the size. Soft towns, their stalls, potter and inn. Soldiers of umber and grog. Sister towns. Towns that herd and tame | The clays as things to build with. Loops. The kiln and baking. The soft animals. Armour of umber and grog |
| **0.21 The Legion** | The Legion and its wars, the Mended as a people, the three bosses' places in the story | Baked animals, the sherdling, the three boss mobs, the other armour |
| **0.22 Courts and colours** | The Kaolin Court, rare clay in trade above, kiln parties | Glazes and their pools, the animals of the grottos, the potter's tools |
| **0.23 The Great Kiln** | The King, the ending, what it does above | The Kiln as a place, the First Pool, first clay |

Where the lanes meet, Lane B leaves a hook and Lane A uses it:

- **Baking people.** The kiln bakes blocks and gear. A companion in a kiln is Lane A's, as it changes `Rider`. Lane B makes the kiln able to take another kind of thing through one small interface, and tells Lane A where it is.
- **Taming and herding.** Animals are complete without towns: they live, eat, flee, hunt and can be tamed or ridden by a player where the plan says so. Towns that keep them come later, from Lane A.
- **Hunters of clay people.** A marsh hound hunts potbellies and lone people. For people it asks `Wildlife.hunts`-style code in `city/`, which is Lane A's. Lane B makes the hound hunt potbellies and players' companions that walk about, and leaves a note.

Files both lanes have to touch, and how:

| File | Rule |
|---|---|
| `mod/src/main/resources/assets/clayfolk/lang/en_us.json` | Add lines at the very end only, in one block. Never reorder or reformat it |
| `mod/src/gametest/resources/fabric.mod.json` | Add your test classes right after the last one of your own |
| `under/UnderContent.java` | Lane B's. Lane A adds nothing here without saying so |
| `mod/src/main/java/dev/clayfolk/Clayfolk.java`, `client/ClayfolkClient.java` | One line each to call a `register()` of your own, no more |
| `docs/UNDERCLAY.md` | Lane B changes only sections 7, 9, 10 and 12, and only to say what was built or what had to differ |

Rebase on `claude/underclay-plan` before you hand anything back, and sort out what clashes yourself.

## Lane B, in order

Each step is done when its tests pass, you have looked at pictures of it in the real game, and it is committed.

1. **Clays to build with.** For umber, grog, ironclay and kaolin: the ball, the block, bricks, tiles, and stairs, slabs and walls of bricks and tiles, like clay has. Umber has some of this already. A raw block next to a lit kiln, lava or fire slowly bakes hard. Recipes, loot, tags, advancements for recipes.
2. **Loops.** A potter's digging tool of each clay. Any shovel digs umber. Grog needs an umber loop, ironclay a grog loop, kaolin an ironclay loop: the tags `clayfolk:needs_umber_loop` and so on exist and are empty of tools. A loop digs every clay fast.
3. **The kiln.** One block. It takes fuel and several minutes, where a furnace takes seconds. It bakes raw clay things of any tier into baked ones, and tiles into armour pieces if that is how you choose to make armour. It gives light and smoke while lit. Hoppers work with it as with a furnace. Leave the hook for people (above).
4. **Armour of umber and grog**, as section 12 has it: about iron, cheap to mend with raw clay of its tier, cracks that show as it wears. Then ironclay and porcelain when 1 to 3 are solid.
5. **Soft animals of the wet lands:** slipworm, potbelly, urnback, clay pigeon, marsh hound, wild lump. Real mobs with models of their own, sounds from what the game has, drops, and places where they live. They must not flood the land or the server: say how many there are per chunk and test it.
6. **The rest of section 7** in the order the releases need them: sherd crab, lurking jar, kiln moth, glaze beetle, then the baked animals and the sherdling.
7. **Bosses as mobs** (section 13), once 5 is solid: one health bar, no parts to break off, each beatable with the gear of its own act. `GolemMob` and `Colossus` show how big things are done here.

Do them in this order, and do fewer well. A step that is half done is worth less than no step.

## Lane B for 0.21, in order

0.20.0 is out with both lanes in it. For 0.21, The Legion, the lanes are cut again. Lane A now also owns `mod/.../towns/**`, a new package `mod/.../legion/**` (the Legion's people, their forts, captives and marches, and the Mended) and `under/Cones.java`. Lane B owns the rest of `under/**` as before, `UnderGenerator.java` included. `Lands.java` stays Lane A's: read it, do not change it.

Read sections 4 (who is down there, the four cones), 6, 7 and 13 of the plan first. Each step is done when its tests pass, you have looked at pictures of it in the real game, and it is committed.

1. **Crazing.** The plan's one rule for fighting the baked: heat them, then hit them with cold water, and they crack. Make it one small class, `under/Crazing.java`, that any baked mob can use, yours and Lane A's:
   - `Crazing.tick(LivingEntity mob)`, called from the mob's server tick, keeps how hot it is. Fire, lava and standing by a `Heat` block make it hot. It cools by itself in a while.
   - Water on a hot one crazes it for some seconds: a splash or lingering water bottle, rain, standing in water, a bucket poured on its block. `Crazing.crazed(mob)` says so, on both sides, so a renderer can show cracks of light.
   - `Crazing.harm(mob, source, damage)`, called from `hurtServer`, gives back the damage to deal: more while crazed.
   - A soft clay person or animal is never crazed. Say in the class comment what the numbers are.
2. **Baked animals**, as section 7 has them: crackhound, steamer, kiln ox, gargoyle. Each was a soft animal, and should look like that animal baked: the same shape, pale orange, hard edged. They live in the Kilnlands, crackhounds in the Shardwastes too. They go for players, for players' companions that walk about, and for the people of towns (`dev.clayfolk.towns.Dweller`). None can be tamed. Rain does nothing to them, and all of them use Crazing. The steamer spits steam from far off. The kiln ox is slow, is very hard to stop, and attacks only what attacks it: Lane A will hitch wagons to it later, so leave a way to tell it where to walk. The gargoyle swoops, and carries off something small if you can make that solid; if not, it only swoops.
3. **The sherdling**, in the Shardwastes and on the Bonedry Flats: shards of someone baked, that walk and cut. Killed, it falls into a heap and gets up again after a while, unless the heap lies in water or is doused, which takes it in for good. Then it leaves shards or grog.
4. **Where they live.** Give the dry lands their animals in `Beasts`, with limits as the wet lands have, and say in section 7 how many there can be. These are hostile, so a player must be able to sleep and to stand in a town: none is born within 48 blocks of a bed or of a town's fire (`Clayfolk.towns()` knows the towns; ask Lane A's code, do not copy it).
5. **Old Crazing**, the boss of the Shardwastes (section 13): a serpent made of everyone who broke and was never mended. One health bar. Each part that is struck down gets up again unless it is knocked into a slip pool, which is water here. Its lair is one place per world, picked from the seed, a hollow in the Shardwastes with pools: lay it in the generator, never over anything, and give a public method that says where it is, so that the Mended can point the way. It leaves `Cones.SHARD`. It must be beatable with armour of grog, a loop, water buckets and companions of umber and grog.
6. **The Bottle Kiln**, if 1 to 5 are solid: a kiln on legs that swallows the unbaked and spits out Legion. Put its fire out with water, then strike. Make the mob and its fight only. It leaves `Cones.EMBER`. What it spits comes from Lane A: take a `Function<ServerLevel, Mob>` through a static setter and spit nothing while there is none. Lane A puts it in a fort.

Not yours in 0.21: the Legion's people, forts, captives, marches on towns, the Mended, the Unshaped and the drying towers.

The same rules as before hold for shared files and for rebasing. The lists in the first table of this page are out of date where this section says otherwise.

## What every change here has to keep

- **Nothing a player placed is ever replaced or broken** by anything of ours. `Placed.is` and `Placed.near` in `city/` say what is somebody's.
- **Worlds from older versions open.** Anything new that is saved has a default. `SaveTests` opens a save of every version.
- **Time.** Under 2 ms a tick for everything the mod does. Nothing that grows with the size of the world runs every tick.
- **The Overworld game stays as it is** for someone who never goes down.
- **If the core cannot load**, the land below still works.
- **Words.** Comments, messages and docs are in plain, short sentences. Say what a thing is for, not how clever it is. `[User]`, `[Agreed]` and `[Proposed]` mark who decided what in the design docs.
- **Art** is made by a script that is kept, so it can be made again: see `mod/tools/README.md`.

## Tests

Server tests are in `mod/src/gametest/java`, next to what they test, and are listed in `mod/src/gametest/resources/fabric.mod.json`. Play tests drive a real game and take pictures. Somebody has to look at the pictures.

```sh
cd mod
./gradlew compileJava compileGametestJava --offline              # does it build
JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Dfabric-api.gametest.filter=clayfolk-test:under_tests_*" ./gradlew runGameTest --offline
./gradlew build --offline                                        # everything on the server, about 15 minutes
tools/play-headless.sh UnderClientTest                           # one play test, with no screen
```

- The test server has no worlds from datapacks. `under/Below.java` in the tests opens the Underclay on it.
- A test's own place is millions of blocks out and different every run, and the world's seed is fixed. Build your own ground if you need ground: `city/SeepTests.java` does.
- Play tests start in a superflat world unless they ask for another. `under/UnderClientTest.java` asks for a real one.
- A command a play test sends runs in the Overworld, wherever the player is. To move a player who is below, use `execute in clayfolk:underclay run tp ...` or `execute as @a at @s run tp @s ...`.
- When the machine is busy, things that depend on a player walking can fail. Run a failed play test once more by itself before you believe it.

## What we found out about Minecraft 26.4.1

The game's code is not obfuscated any more and a lot has moved. Look things up in the decompiled game before you write against them. What cost us time:

- Coloured blocks come from collections: `Blocks.DYED_TERRACOTTA.orange()`, `Blocks.CONCRETE.pick(DyeColor.BLACK)`. There is no `ORANGE_TERRACOTTA`.
- Blocks need no `codec()`. Sounds for blocks are `BlockSoundSets.GRAVEL` and the like.
- A block's render layer is chosen from its texture: a texture with see-through pixels is drawn cut out.
- Model elements can have `light_emission`.
- Loot tables say `"condition"` and `"modifier"`. Recipe advancements here say `"conditions": {"recipes": ...}`.
- Brewing is data: `data/clayfolk/recipe/brewing/*.json`.
- `entityInside` is handed a position that the game changes afterwards. Keep `pos.immutable()`.
- `Entity.applyEffectsFromBlocks(from, to)` is public, and is how a test walks a pretend player into a block.
- `PushReaction` has `PUSH_PULL`, `PUSH`, `POPPED`, `IMMOVEABLE`, `IGNORE_ENTITY`.
- Game rules: `GameRuleBuilder.forBoolean(...).category(GameRuleCategory.MISC).buildAndRegister(id)`, read with `level.getGameRules().get(rule)`.
- Saved data: `new SavedDataType<>(id, Supplier, Codec, DataFixTypes.SAVED_DATA_COMMAND_STORAGE)`.
- Entities save with `out.putInt`, `out.storeNullable(name, codec, value)` and read with `in.getIntOr`, `in.read(name, codec)`.
- After a player dies, inside `ServerPlayerEvents.AFTER_RESPAWN` the connection still belongs to the one who died. Move the new one a tick later.
- `ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL` in `Shrinking` takes the shrinking away on every change of world. `Travel` puts it back.

## Lane B for 0.22, in order

All seven steps below are built and merged, and 0.22.0 has them. This is how the lanes were cut for it. 0.21.0 was out with both lanes in it. For 0.22, Courts and colours, the lanes were cut once more. Lane A owns `crates/**`, `config/**`, `mod/.../city/**`, `folk/**`, `towns/**`, `legion/**`, a new package `mod/.../court/**` (the Kaolin Court, its people and its hall) and `under/Cones.java`, `Lands.java`, `Travel.java` and `Doors.java`. Lane B owns the rest of `under/**`, `UnderGenerator.java` and `Glaze.java` included, `client/under/**` and `mod/tools/underclay_*.py`.

Read sections 6, 7, 10, 12 and 13 of the plan first, and the "As built" notes in them. Each step is done when its tests pass, you have looked at pictures of it in the real game, and it is committed.

1. **Jars of glaze.** `under/Glaze.java` has the six glazes, their order and their colours, and nothing else yet. It is yours from now on. Give each a jar, an item, and add `Item jar()` and `static Glaze of(ItemStack jar)` (null for anything that is no jar). Do this first and commit it by itself: Lane A paints glazed people from `Glaze.color` and takes jars through these two methods. Do not change the order or `number()`.
2. **Glaze pools and the Glaze Grottos.** Section 6 has caves under every land with pools of coloured glaze. Make raw glaze something that lies in pools in halls of the caves, lit a little, in a few colours, rare enough that finding one matters: say in section 6 how many halls have one. Lay them in the generator, never over the lair of Old Crazing (`Lair`) and never where slip stands. A glass bottle takes raw glaze from a pool. A jar of each glaze is that bottle with what section 10's table names: heart of the sea, blaze rod, echo shard, kiln moth ash, shards with gunpowder, beetle shell with gold. Land made before 0.22 has no pools: say so, as the lair's note does.
3. **The animals of the grottos** (section 7): glaze beetle, kiln moth, sherd crab, lurking jar. The beetle leaves the shell and the moth the ash that two glazes need. They live in the caves, the sherd crab in the Shardwastes too. Limits as for the others: say how many there can be, and test it.
4. **Armour of ironclay and of porcelain** (section 12), made as umber and grog armour is. Ironclay guards about as diamond does, is heavy: a little slower, hard to push. Porcelain is between iron and diamond, light and fast, and shards fly at whoever hits you.
5. **Glazed armour.** The rule for glazing is the same for gear and for people: dip it, then fire it. A piece of baked clay armour and a jar in a crafting grid give the piece dipped, which looks dull and does nothing more. A dipped piece fired in the kiln is glazed for good: it shows the glaze's colour and has its power, one glaze for life. Powers on a wearer, by piece or by set as you judge best, in the spirit of section 10's table: celadon and water, tenmoku and fire, cobalt and a shout that stuns, ash and beasts, crackle and blasts, lustre and loot. Lane A does the same for clay people with `Rider`, through `Baking.guest`, and does not need anything from this step.
6. **The Empress of Kaolin**, the boss of the Kaolin Heights (section 13), as a mob with her fight: a duellist of white porcelain, fast, with doubles of herself that break at one blow. Only a blow to the right one counts. She is fought in three bouts. When her health is gone in the first and the second she kneels, cannot be harmed for a moment, and rises whole and harder: more doubles, quicker. What happens at the end of the third is Lane A's to say, so leave these: a public field `courtHarmed` that Lane A sets, and a static setter `Empress.yields(BiConsumer<Empress, ServerPlayer> then)`. If `courtHarmed` is false and a `then` is set, she does not die: she kneels for good, cannot be harmed, and `then` is called once with the player who struck last. Otherwise she dies and leaves `Cones.WHITE`. One health bar that shows the bout. She does not leave where she is put: Lane A puts her in her hall and gives her a home with `setHomeTo`. Crazing does not apply to her: she was never baked by the King. Type in `Bosses`, a spawn egg.
7. **The Sponge and the Wire**, if 1 to 6 are solid. Two of the potter's tools of section 12. The Sponge takes up water or slip from a block and is squeezed over what is in front of you: that is water for `Crazing`, for a sherdling's heap, for Old Crazing's lengths and for the Bottle Kiln's fire, and it puts fires out. The Wire is a sword that does more harm to anything of clay, soft or baked.

Not yours in 0.22: the Kaolin Court as a place and a people, clay people of ironclay and kaolin, glazed clay people, rare clay in trade above, kilns in cities above, kiln parties and the kiln wagon.

Worth knowing from 0.21, in your own words from your last report: `Steps.survivor` players never run their own tick, so a test that needs two hits must call `p.doTick()`; `test.spawn` makes a mob persistent; a static that tests set (as `BottleKiln.spits`) is seen by every test running at that moment, so put back what was there. Forts, towers and the monastery are put up by `legion/` when a player comes near, not by the generator: a hall of the caves may lie under one, which is fine, but nothing of yours should need the ground above it.

The same rules as before hold for shared files and for rebasing.

## Lane B for 0.23, in order

0.22.0 is out with both lanes in it. 0.23 is the Great Kiln: the Kiln King, the ending where he is broken, the First Pool and first clay. The lanes are cut as for 0.22, with one more package for Lane A: `mod/.../great/**`, the Great Kiln as a place, its door, its hall, the First Pool and how the world ends. Lane B owns `under/**` but for `Cones.java`, `Lands.java`, `Travel.java` and `Doors.java`, and `client/under/**` and `mod/tools/underclay_*.py`.

Read sections 4 (the endings), 9, 11, 12 and 13 of the plan first. Each step is done when its tests pass, you have looked at pictures of it in the real game, and it is committed.

1. **First clay, as a clay.** Section 9: dark, with slow moving lights, so its picture moves. Add `Clays.FIRST` with a ball and a soft block of four balls, and nothing baked, no bricks and no tiles: there is a handful in a world. It is not in `Clays.ALL` if that would give it what the others have; say which you chose. A block of it gives its balls only to a loop of kaolin, as section 9 has it. Do this first and commit it by itself: Lane A lays the blocks in the First Pool and makes the companion of first clay from the ball and the block.
2. **The floor vent.** A block for the floor of the King's hall, `Bosses.VENT`, with the game's `LIT`. Lit, it is hot (`Heat`), glows and burns whoever stands on it. Water puts it out: a bucket poured on it, a bottle of water that breaks by it, the Sponge, rain, and slip, which is water. It does not light itself; the King does that (step 3). It cannot be dug by hand in survival and is not moved by pistons. Commit it with step 3 or before: Lane A sets vents in the floor of the hall.
3. **The Kiln King**, the last boss (section 13), as a mob with his fight in three parts. He is big: the hall is 15 blocks high and 41 across, and Lane A gives him its middle as his home with `setHomeTo`, as the Empress has hers. He keeps to it.
   - **Baked.** Nothing harms him. He counts the lit vents within his home. While any burns he is whole. Each vent that is put out spreads his cracks, and when all are out, or enough of them (say how many), he is crazed. He lights vents again, slowly, so that it is a race and not a chore. Say in section 13 how many vents he reckons with: Lane A sets eight, in a ring.
   - **Crazed.** Light shows through his cracks, and now blows harm him. He calls the standing legion out of the walls: leave `static void calls(BiFunction<ServerLevel, BlockPos, Mob> how)`, as `BottleKiln.spits` is, and say how many he calls and how often. Until somebody has said how, he calls nobody.
   - **Overbaked.** Below some part of his health he heats the hall and begins to slump: slower, harder blows, and glaze runs across the floor. The glaze must harm and hinder without changing blocks, since nothing of ours breaks what a player placed: make it something that lies on the floor for a time and goes.
   - **The end.** Leave `static void broken(BiConsumer<KilnKing, ServerPlayer> then)`, called once on the server when he breaks, with the player who struck last, or null. Lane A makes the ending of it. He leaves his crown, an item that is worn as a helmet and does little: it is a keepsake. He is not mended in 0.23, so leave nothing for gold.
   - Public, as for the Empress: `Bosses.KILN_KING`, `int part()`, and whatever a test in the hall needs.
4. **Where the fire goes out.** At the ending the fire in every one of the Legion goes out, people and animals, and they stand where they are for good. Lane A keeps whether the world has ended and does it for the Legion's people. For the animals you made (`Baked` and what extends it, the sherdling, the Bottle Kiln, Old Crazing if it still lies) leave one switch, `Baked.out(Predicate<ServerLevel> when)`: where it holds, they do not move, do not harm, cannot be pushed about, are not hot, and no new ones are born. They are still there, as statues, and can be broken for what they leave. Say what a gargoyle in the air does.
5. **Armour of first clay** (section 12): just under netherite, and it mends itself while its wearer stands on clay or mud, raw clay of any tier and slip included. A world has little first clay, so say what a piece costs; Lane A puts sixteen blocks in the First Pool, and a companion takes five balls of it. It takes glaze as the others do if that is no work, and not otherwise.
6. **The Rib and the Needle**, if 1 to 5 are solid. Section 12 has them.

Not yours in 0.23: the Great Kiln as a building, its door and the four cones in it, the First Pool and the many hands, the companion of first clay, what the ending does to the Legion's people, to kiln parties and to seeps above.

The same rules as before hold for shared files. Merge, do not rebase, when you take in the other lane.
