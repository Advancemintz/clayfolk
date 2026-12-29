package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.GlazeBeetle;
import dev.clayfolk.under.beast.LurkingJar;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Glaze on armour: dipped once, fired in the kiln, one glaze for life, and what each of the six does, a piece at a time. */
public final class GlazedTests {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static ItemStack piece(Armour.Set set, int i, Glaze glaze) {
        ItemStack plain = new ItemStack(set.piece(Armour.PIECES[i]));
        return glaze == null ? plain : Glazed.glazed(plain, glaze);
    }

    /** Someone who stands still in a whole set of umber, this many of its pieces glazed. */
    private static Husk wearer(GameTestHelper test, BlockPos at, Glaze glaze, int glazed) {
        test.setBlock(at.below(), Blocks.STONE);
        Husk h = test.spawnWithNoFreeWill(EntityTypes.HUSK, at);
        for (int i = 0; i < 4; i++) h.setItemSlot(SLOTS[i], piece(Armour.UMBER, i, i < glazed ? glaze : null));
        return h;
    }

    private static ItemStack grid(ServerLevel level, ItemStack... in) {
        List<ItemStack> all = new ArrayList<>(List.of(in));
        while (all.size() < 9) all.add(ItemStack.EMPTY);
        CraftingInput input = CraftingInput.of(3, 3, all);
        return level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    private static int lying(GameTestHelper test, Item what) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(0, 1, 0)), test.absolutePos(new BlockPos(8, 6, 8))), e -> e.isAlive() && e.getItem().is(what))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    @GameTest
    public void aPieceIsDippedOnceAndTheKilnGlazesItForGood(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.setBlock(1, 1, 1, Blocks.STONE);
        test.setBlock(1, 2, 1, Baking.KILN);
        KilnEntity kiln = (KilnEntity) level.getBlockEntity(test.absolutePos(new BlockPos(1, 2, 1)));
        for (Armour.Set set : Armour.ALL) {
            for (Glaze glaze : Glaze.values()) {
                int i = glaze.ordinal() % 4;
                ItemStack plain = new ItemStack(set.piece(Armour.PIECES[i]));
                plain.setDamageValue(9);
                plain.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
                ItemStack jar = new ItemStack(glaze.jar());
                test.assertTrue(Glazed.takes(plain) && Glazed.of(plain) == null && Glazed.dipped(plain) == null && !plain.has(DataComponents.DYED_COLOR), plain + " is glazed before it saw a jar");

                // Into the jar: dipped, dull, and no more than that. The piece keeps its wear and its name.
                ItemStack dipped = grid(level, plain, jar);
                test.assertTrue(dipped.is(plain.getItem()) && dipped.getCount() == 1 && Glazed.dipped(dipped) == glaze && Glazed.of(dipped) == null, plain + " and " + jar + " make " + dipped);
                test.assertTrue(dipped.getDamageValue() == 9 && dipped.getHoverName().getString().equals("Mine"), "a dipped piece lost its wear or its name");
                int dull = dipped.get(DataComponents.DYED_COLOR).rgb();
                test.assertTrue(dull != glaze.color && !dipped.has(DataComponents.MOB_VISIBILITY), "a dipped piece has the look or the power of a fired one");
                // The same wherever the two lie in the grid.
                test.assertTrue(Glazed.dipped(grid(level, ItemStack.EMPTY, jar, ItemStack.EMPTY, ItemStack.EMPTY, plain)) == glaze, "a jar before the piece dips nothing");

                // Once only, one piece and one jar only, and clay armour only.
                for (Glaze other : Glaze.values()) test.assertTrue(grid(level, dipped, new ItemStack(other.jar())).isEmpty(), "a dipped piece went into a jar of " + other.key);
                test.assertTrue(grid(level, plain, jar, jar.copy()).isEmpty() && grid(level, plain, plain.copy(), jar).isEmpty() && grid(level, jar).isEmpty() && grid(level, plain).isEmpty(), "more or less than a piece and a jar make something");
                test.assertTrue(grid(level, new ItemStack(Items.IRON_HELMET), jar).isEmpty() && grid(level, new ItemStack(set.clay.tile), jar).isEmpty(), "something that is no clay armour was dipped");

                // The kiln takes what was dipped and nothing else of armour, and a whole firing glazes it for good.
                test.assertTrue(Baking.takes(dipped) && !Baking.takes(plain), "the kiln takes a plain piece, or not a dipped one");
                kiln.clearContent();
                kiln.setItem(KilnEntity.IN, dipped.copy());
                kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 8));
                for (int t = 0; t < Baking.FIRING - 5; t++) kiln.tick(level, kiln.getBlockPos(), level.getBlockState(kiln.getBlockPos()));
                test.assertTrue(kiln.getItem(KilnEntity.OUT).isEmpty() && Glazed.dipped(kiln.getItem(KilnEntity.IN)) == glaze, "a piece was glazed before the firing was over");
                for (int t = 0; t < 7; t++) kiln.tick(level, kiln.getBlockPos(), level.getBlockState(kiln.getBlockPos()));
                ItemStack fired = kiln.getItem(KilnEntity.OUT);
                test.assertTrue(fired.is(plain.getItem()) && fired.getCount() == 1 && Glazed.of(fired) == glaze && Glazed.dipped(fired) == null && kiln.getItem(KilnEntity.IN).isEmpty(), "the kiln made " + fired + " of " + dipped);
                test.assertTrue(fired.get(DataComponents.DYED_COLOR).rgb() == glaze.color && fired.getDamageValue() == 9 && fired.getHoverName().getString().equals("Mine"), "a glazed piece has not the colour of its glaze, or lost its wear or its name");
                test.assertTrue(fired.has(DataComponents.MOB_VISIBILITY) == (glaze == Glaze.ASH), "only ash hides: " + fired);

                // One glaze for life: no second jar, no second firing.
                for (Glaze other : Glaze.values()) test.assertTrue(grid(level, fired, new ItemStack(other.jar())).isEmpty(), "a glazed piece went into a jar of " + other.key);
                test.assertTrue(!Baking.takes(fired) && !Glazed.takes(fired), "the kiln takes a glazed piece again");
                ItemStack same = Glazed.glazed(plain, glaze);
                test.assertTrue(ItemStack.isSameItemSameComponents(same, fired), "glazed at once is not as dipped and fired: " + same.getComponentsPatch() + " and " + fired.getComponentsPatch());
                test.assertTrue(ItemStack.isSameItemSameComponents(Glazed.glazed(fired, Glaze.of(glaze.number() % 6 + 1)), fired), "a glazed piece was glazed again");

                // It mends as it did, and is still glazed. Saved and read again, it is the same.
                ItemStack mended = grid(level, fired, new ItemStack(set.clay.ball));
                test.assertTrue(Glazed.of(mended) == glaze && mended.getDamageValue() == 0, "a mended piece is " + mended);
                var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
                ItemStack read = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, fired).getOrThrow()).getOrThrow();
                test.assertTrue(ItemStack.isSameItemSameComponents(read, fired) && Glazed.of(read) == glaze, "a glazed piece does not come back from a save");
                ItemStack readDipped = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, dipped).getOrThrow()).getOrThrow();
                test.assertTrue(Glazed.dipped(readDipped) == glaze, "a dipped piece does not come back from a save");
            }
        }
        // Pieces that are only dipped do nothing.
        Husk h = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 3));
        for (int i = 0; i < 4; i++) h.setItemSlot(SLOTS[i], Glazed.dip(new ItemStack(Armour.UMBER.piece(Armour.PIECES[i])), Glaze.TENMOKU));
        test.assertTrue(Glazed.worn(h, Glaze.TENMOKU) == 0, "dipped pieces count as glazed");
        float before = h.getHealth();
        h.hurtServer(level, level.damageSources().onFire(), 4);
        test.assertTrue(Math.abs(before - h.getHealth() - 4) < 0.01f, "dipped pieces kept fire off");
        h.discard();
        test.succeed();
    }

    @GameTest(maxTicks = 400)
    public void celadonHealsInWater(GameTestHelper test) {
        // Three stand in a trough of water one deep, one on dry stone.
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 2; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                test.setBlock(x, 2, z, z == 1 && x >= 1 && x <= 5 && x % 2 == 1 ? Blocks.WATER : Blocks.GLASS);
            }
        }
        Husk whole = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(1, 2, 1)), one = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 1)), plain = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 2, 1));
        Husk dry = wearer(test, new BlockPos(3, 2, 5), Glaze.CELADON, 4);
        for (int i = 0; i < 4; i++) {
            whole.setItemSlot(SLOTS[i], piece(Armour.UMBER, i, Glaze.CELADON));
            one.setItemSlot(SLOTS[i], piece(Armour.UMBER, i, i == 2 ? Glaze.CELADON : null));
            plain.setItemSlot(SLOTS[i], Glazed.dip(piece(Armour.UMBER, i, null), Glaze.CELADON));
        }
        for (Husk h : new Husk[] {whole, one, plain, dry}) h.setHealth(4);
        // Four times round: each piece has healed four times, give or take the one that falls on the first or the last tick.
        test.runAfterDelay(Glazed.HEALS_EVERY * 4, () -> {
            float most = whole.getHealth() - 4, least = one.getHealth() - 4;
            test.assertTrue(whole.isInWaterOrRain() && !dry.isInWaterOrRain(), "the trough is dry, or the stone wet");
            test.assertTrue(most >= 16 * Glazed.HEALS - 0.01f && most <= 20 * Glazed.HEALS + 0.01f, "four pieces of celadon healed " + most + " in water");
            test.assertTrue(least >= 4 * Glazed.HEALS - 0.01f && least <= 5 * Glazed.HEALS + 0.01f, "one piece of celadon healed " + least + " in water");
            test.assertTrue(plain.getHealth() == 4 && dry.getHealth() == 4, "celadon healed somebody dry, or dipped pieces healed");
            for (Husk h : new Husk[] {whole, one, plain, dry}) h.discard();
            test.succeed();
        });
    }

    @GameTest
    public void tenmokuKeepsFireOffAndBurnsWhoeverStrikes(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Husk plain = wearer(test, new BlockPos(1, 2, 1), null, 0), two = wearer(test, new BlockPos(3, 2, 1), Glaze.TENMOKU, 2), whole = wearer(test, new BlockPos(5, 2, 1), Glaze.TENMOKU, 4);
        test.setBlock(1, 1, 4, Blocks.STONE);
        var pig = test.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 2, 4));
        // Burning goes past armour, so what is taken off is the glaze's doing.
        float[] lost = new float[3];
        Husk[] all = {plain, two, whole};
        for (int i = 0; i < 3; i++) {
            float before = all[i].getHealth();
            all[i].hurtServer(level, level.damageSources().onFire(), 4);
            lost[i] = before - all[i].getHealth();
            all[i].damageCooldownTime = 0;
        }
        test.assertTrue(Math.abs(lost[0] - 4) < 0.01f && Math.abs(lost[1] - 4 * (1 - 2 * Glazed.FIRE_EASES)) < 0.01f && lost[2] == 0, "fire did " + lost[0] + " to plain umber, " + lost[1] + " in two pieces of tenmoku, " + lost[2] + " in four");
        // Lava too, and somebody in four pieces does not stay alight.
        float before = whole.getHealth();
        whole.igniteForSeconds(8);
        whole.hurtServer(level, level.damageSources().lava(), 4);
        test.assertTrue(whole.getHealth() == before && whole.getRemainingFireTicks() <= 0, "lava did " + (before - whole.getHealth()) + " to four pieces of tenmoku, and they burn for " + whole.getRemainingFireTicks());
        // Other harm is as it was.
        plain.damageCooldownTime = 0;
        whole.damageCooldownTime = 0;
        float a = plain.getHealth(), b = whole.getHealth();
        plain.hurtServer(level, level.damageSources().generic(), 3);
        whole.hurtServer(level, level.damageSources().generic(), 3);
        test.assertTrue(Math.abs((a - plain.getHealth()) - (b - whole.getHealth())) < 0.01f, "tenmoku eased harm that is not fire");
        test.assertTrue(pig.getRemainingFireTicks() <= 0, "a pig burns that struck nobody");
        // Whoever strikes by hand burns, longer for each piece. Whoever throws does not.
        two.damageCooldownTime = 0;
        two.hurtServer(level, level.damageSources().thrown(EntityTypes.SNOWBALL.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED), pig), 2);
        test.assertTrue(pig.getRemainingFireTicks() <= 0, "a pig burns that threw from far off");
        plain.damageCooldownTime = 0;
        plain.hurtServer(level, level.damageSources().mobAttack(pig), 2);
        test.assertTrue(pig.getRemainingFireTicks() <= 0, "a pig burns that struck plain umber");
        two.damageCooldownTime = 0;
        two.hurtServer(level, level.damageSources().mobAttack(pig), 2);
        test.assertTrue(pig.getRemainingFireTicks() == 20 * Glazed.BURNS * 2, "a pig that struck two pieces of tenmoku burns for " + pig.getRemainingFireTicks());
        pig.clearFire();
        whole.damageCooldownTime = 0;
        whole.hurtServer(level, level.damageSources().mobAttack(pig), 2);
        test.assertTrue(pig.getRemainingFireTicks() == 20 * Glazed.BURNS * 4, "a pig that struck four pieces of tenmoku burns for " + pig.getRemainingFireTicks());
        for (Husk h : all) h.discard();
        pig.discard();
        test.succeed();
    }

    @GameTest
    public void cobaltShoutsAndThoseAboutStandStunned(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        for (int x = 0; x <= 14; x++) for (int z = 0; z <= 2; z++) test.setBlock(x, 1, z, Blocks.STONE);
        Husk who = wearer(test, new BlockPos(1, 2, 1), Glaze.COBALT, 2);
        // Two pieces reach five blocks. One husk stands at four, one at nine.
        Husk near = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 2, 1)), far = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(10, 2, 1));
        var striker = test.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 2, 0));
        var other = test.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(2, 2, 2));
        // Harm that nobody did is no cause to shout.
        who.hurtServer(level, level.damageSources().generic(), 1);
        test.assertTrue(!near.hasEffect(MobEffects.SLOWNESS), "the armour shouted at nobody");
        who.damageCooldownTime = 0;
        who.hurtServer(level, level.damageSources().mobAttack(striker), 1);
        int ticks = Glazed.STUNS * 3;
        test.assertTrue(near.hasEffect(MobEffects.SLOWNESS) && near.hasEffect(MobEffects.WEAKNESS) && near.getEffect(MobEffects.SLOWNESS).getDuration() == ticks, "a husk four blocks from the shout is not stunned for " + ticks + " ticks");
        test.assertTrue(striker.hasEffect(MobEffects.SLOWNESS), "the one who struck is not stunned");
        test.assertTrue(!far.hasEffect(MobEffects.SLOWNESS) && !other.hasEffect(MobEffects.SLOWNESS) && !who.hasEffect(MobEffects.SLOWNESS), "the shout stunned a husk nine blocks off, a pig that did nothing, or the wearer");
        // Stunned is: all but rooted, and too weak to hurt with a bare hand.
        test.assertTrue(near.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) < 0.01 && near.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) <= 0.01,
                "a stunned husk walks at " + near.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) + " and strikes for " + near.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
        // It does not shout again while the last still rings.
        near.removeAllEffects();
        who.damageCooldownTime = 0;
        who.hurtServer(level, level.damageSources().mobAttack(striker), 1);
        test.assertTrue(!near.hasEffect(MobEffects.SLOWNESS) && !Glazed.shout(level, who, null, 2), "the armour shouted twice in " + Glazed.SHOUT_EVERY + " ticks");
        // For a player the pieces show when the next can be.
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(12.5, 2, 1.5)));
        ItemStack helmet = piece(Armour.GROG, 0, Glaze.COBALT), boots = piece(Armour.GROG, 3, null);
        p.setItemSlot(EquipmentSlot.HEAD, helmet);
        p.setItemSlot(EquipmentSlot.FEET, boots);
        test.assertTrue(!p.getCooldowns().isOnCooldown(helmet), "a helmet waits before any shout");
        test.assertTrue(Glazed.shout(level, p, null, 1) && p.getCooldowns().isOnCooldown(helmet), "a player's helmet does not show that it has shouted");
        test.assertTrue(far.hasEffect(MobEffects.SLOWNESS) && far.getEffect(MobEffects.SLOWNESS).getDuration() == Glazed.STUNS * 2 && !near.hasEffect(MobEffects.SLOWNESS), "one piece does not reach four blocks, or reaches more");
        Steps.leave(p);
        for (var e : List.of(who, near, far, striker, other)) e.discard();
        test.succeed();
    }

    @GameTest(maxTicks = 200)
    public void ashHidesFromTheBeastsBelow(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 8; z++) test.setBlock(x, 1, z, Blocks.STONE);
        Husk one = wearer(test, new BlockPos(1, 2, 7), Glaze.ASH, 1), whole = wearer(test, new BlockPos(3, 2, 7), Glaze.ASH, 4);
        var hound = test.spawnWithNoFreeWill(Beasts.CRACKHOUND, new BlockPos(7, 2, 7));
        var zombie = test.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(7, 2, 5));
        test.assertTrue(Math.abs(one.getVisibilityPercent(level, hound) - Glazed.UNSEEN) < 0.001 && Math.abs(whole.getVisibilityPercent(level, hound) - Math.pow(Glazed.UNSEEN, 4)) < 0.001,
                "a crackhound sees one piece of ash at " + one.getVisibilityPercent(level, hound) + " and four at " + whole.getVisibilityPercent(level, hound));
        test.assertTrue(whole.getVisibilityPercent(level, zombie) == 1, "ash hides from a zombie, which is no beast of the land below");
        for (var type : Beasts.ALL) test.assertTrue(type.builtInRegistryHolder().is(Glazed.FOOLED), type + " sees through ash");
        for (var e : List.of(one, whole, hound, zombie)) e.discard();

        // A lurking jar wakes for somebody two blocks off. Not for somebody in four pieces of ash, until they take one off and come nearer.
        LurkingJar jar = test.spawn(Beasts.JAR, new BlockPos(2, 2, 2));
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(4.5, 2, 2.5)));
        for (int i = 0; i < 4; i++) p.setItemSlot(SLOTS[i], piece(Armour.UMBER, i, Glaze.ASH));
        test.runAfterDelay(40, () -> {
            test.assertTrue(!jar.awake(), "a jar woke for somebody in four pieces of ash");
            for (int i = 0; i < 4; i++) p.setItemSlot(SLOTS[i], piece(Armour.UMBER, i, null));
            test.runAfterDelay(20, () -> {
                test.assertTrue(jar.awake(), "a jar slept on with somebody in plain umber two blocks off");
                Steps.leave(p);
                jar.discard();
                test.succeed();
            });
        });
    }

    @GameTest
    public void crackleTakesHalfABlastAndSendsSomeBack(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Husk plain = wearer(test, new BlockPos(1, 2, 1), null, 0), two = wearer(test, new BlockPos(3, 2, 1), Glaze.CRACKLE, 2), whole = wearer(test, new BlockPos(5, 2, 1), Glaze.CRACKLE, 4);
        test.setBlock(1, 1, 4, Blocks.STONE);
        var pig = test.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 2, 4));
        float pigHas = pig.getHealth();
        float[] lost = new float[3], back = new float[3];
        Husk[] all = {plain, two, whole};
        for (int i = 0; i < 3; i++) {
            float before = all[i].getHealth();
            all[i].hurtServer(level, level.damageSources().explosion(null, pig), 12);
            lost[i] = before - all[i].getHealth();
            back[i] = pigHas - pig.getHealth();
            pig.setHealth(pigHas);
            pig.damageCooldownTime = 0;
        }
        test.assertTrue(lost[0] > 3 && Math.abs(lost[1] / lost[0] - (1 - 2 * Glazed.BLAST_EASES)) < 0.01f && Math.abs(lost[2] / lost[0] - 0.5f) < 0.01f, "a blast did " + lost[0] + " to plain umber, " + lost[1] + " in two pieces of crackle, " + lost[2] + " in four");
        test.assertTrue(back[0] == 0 && Math.abs(back[1] - lost[0] * 2 * Glazed.BLAST_BACK) < 0.01f && Math.abs(back[2] - lost[0] * 4 * Glazed.BLAST_BACK) < 0.01f, "of a blast of " + lost[0] + ", " + back[1] + " went back from two pieces and " + back[2] + " from four");
        // A blast that nobody set off goes back to nobody, and a blow is a blow.
        for (Husk h : all) h.damageCooldownTime = 0;
        float a = plain.getHealth(), b = whole.getHealth();
        plain.hurtServer(level, level.damageSources().mobAttack(pig), 6);
        whole.hurtServer(level, level.damageSources().mobAttack(pig), 6);
        test.assertTrue(Math.abs((a - plain.getHealth()) - (b - whole.getHealth())) < 0.01f && pig.getHealth() == pigHas, "crackle eased a blow, or sent it back");
        // On grog, which eases blasts by itself, both count.
        Husk grog = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 2, 4)), both = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 4));
        for (int i = 0; i < 4; i++) {
            grog.setItemSlot(SLOTS[i], piece(Armour.GROG, i, null));
            both.setItemSlot(SLOTS[i], piece(Armour.GROG, i, Glaze.CRACKLE));
        }
        float g = grog.getHealth(), c = both.getHealth();
        grog.hurtServer(level, level.damageSources().explosion(null, null), 12);
        both.hurtServer(level, level.damageSources().explosion(null, null), 12);
        test.assertTrue(Math.abs((c - both.getHealth()) / (g - grog.getHealth()) - 0.5f) < 0.01f, "a blast did " + (g - grog.getHealth()) + " to grog and " + (c - both.getHealth()) + " to grog in crackle");
        for (var e : List.of(plain, two, whole, grog, both, pig)) e.discard();
        test.succeed();
    }

    @GameTest
    public void lustreLeavesMoreLoot(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 8; z++) test.setBlock(x, 1, z, Blocks.STONE);
        Husk plain = wearer(test, new BlockPos(1, 2, 1), null, 0), whole = wearer(test, new BlockPos(7, 2, 1), Glaze.LUSTRE, 4);
        // A beetle leaves one shell, always: so what is more is the glaze's doing.
        for (int i = 0; i < 20; i++) {
            GlazeBeetle beetle = test.spawnWithNoFreeWill(Beasts.BEETLE, new BlockPos(4, 2, 4));
            beetle.hurtServer(level, level.damageSources().mobAttack(plain), 100);
        }
        int usual = lying(test, Glazing.BEETLE_SHELL);
        test.assertTrue(usual == 20, "twenty beetles left " + usual + " shells");
        // Four pieces: one kill in two leaves its loot twice.
        for (int i = 0; i < 40; i++) {
            GlazeBeetle beetle = test.spawnWithNoFreeWill(Beasts.BEETLE, new BlockPos(4, 2, 4));
            beetle.hurtServer(level, level.damageSources().mobAttack(whole), 100);
        }
        int more = lying(test, Glazing.BEETLE_SHELL) - usual;
        dev.clayfolk.Clayfolk.LOG.info("Glazed tests: forty beetles left {} shells to somebody in four pieces of lustre", more);
        test.assertTrue(more > 44 && more < 76, "forty beetles left " + more + " shells to somebody in four pieces of lustre");
        // Harm that nobody did leaves the usual.
        for (int i = 0; i < 10; i++) {
            GlazeBeetle beetle = test.spawnWithNoFreeWill(Beasts.BEETLE, new BlockPos(4, 2, 4));
            beetle.hurtServer(level, level.damageSources().generic(), 100);
        }
        test.assertTrue(lying(test, Glazing.BEETLE_SHELL) - usual - more == 10, "beetles that just died left more than a shell each");
        level.getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(0, 1, 0)), test.absolutePos(new BlockPos(8, 6, 8)))).forEach(ItemEntity::discard);
        plain.discard();
        whole.discard();
        test.succeed();
    }
}
