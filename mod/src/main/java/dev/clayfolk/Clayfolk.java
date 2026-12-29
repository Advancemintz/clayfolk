package dev.clayfolk;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.clayfolk.bridge.ClayCore;
import dev.clayfolk.city.Cargo;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.Critter;
import dev.clayfolk.city.Marvel;
import dev.clayfolk.city.Notes;
import dev.clayfolk.city.Placed;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.TradeMatEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.SampleVillage;
import dev.clayfolk.net.Packets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.feline.Ocelot;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Clayfolk implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("clayfolk");
    private static final String[] APPROACHES = {"avoid", "study", "trade", "drive_off", "kill", "appease"};
    /** Two quick crouches within this many ticks are a greeting. */
    private static final int WAVE_TICKS = 14;

    private static final Cities CITIES = new Cities();
    private static final dev.clayfolk.towns.Towns TOWNS = new dev.clayfolk.towns.Towns();
    /** When each player last crouched. Negative while still down. */
    private static final Map<UUID, Integer> CROUCHED = new HashMap<>();

    public static Cities cities() {
        return CITIES;
    }

    /** The towns of the land below. */
    public static dev.clayfolk.towns.Towns towns() {
        return TOWNS;
    }

    /** For tests. Null while cities are paused. */
    public static ClayCore.Status status() {
        return CITIES.status();
    }

    @Override
    public void onInitialize() {
        MiniContent.register();
        FolkContent.register();
        dev.clayfolk.under.UnderContent.register();
        dev.clayfolk.towns.TownContent.register();
        dev.clayfolk.folk.CompanionItem.kiln();
        dev.clayfolk.legion.LegionContent.register();
        dev.clayfolk.court.CourtContent.register();
        dev.clayfolk.great.GreatContent.register();
        dev.clayfolk.city.AvatarWork.register();
        dev.clayfolk.city.WorldRules.register();
        Found.register();
        ServerPlayConnectionEvents.JOIN.register((net, out, server) -> Found.joined(net.player));
        ServerPlayConnectionEvents.JOIN.register((net, out, server) -> {
            boolean admin = server.isSingleplayerOwner(net.player.nameAndId()) || Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS).test(net.player.createCommandSourceStack());
            if (admin && CITIES.paused()) net.player.sendSystemMessage(Component.literal(CITIES.describe()).withStyle(ChatFormatting.RED));
        });
        Packets.register();
        Placed.register();
        Notes.register();
        dev.clayfolk.folk.Shrinking.register();
        dev.clayfolk.city.Visitors.register();
        ServerLifecycleEvents.SERVER_STARTED.register(CITIES::start);
        ServerLifecycleEvents.SERVER_STARTED.register(TOWNS::start);
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> CITIES.store());
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> TOWNS.store());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            CITIES.stop();
            TOWNS.stop();
            CROUCHED.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!server.tickRateManager().runsNormally()) return;
            dev.clayfolk.folk.Shrinking.tick(server);
            dev.clayfolk.under.Travel.tick(server);
            CITIES.tick();
            TOWNS.tick();
            watchForWaves(server);
        });
        ServerPlayNetworking.registerGlobalReceiver(Packets.Touch.TYPE, (packet, context) -> CITIES.touch(context.player(), packet));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> player instanceof ServerPlayer p && CITIES.copy(p, hit.getBlockPos(), p.getItemInHand(hand))
                ? InteractionResult.SUCCESS : InteractionResult.PASS);
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> player instanceof ServerPlayer p && !p.isSpectator() && entity instanceof LivingEntity e
                && CITIES.handle(p, e, p.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.PASS);
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            if (!(player instanceof ServerPlayer p)) return;
            TradeMatEntity mat = entity instanceof TradeMatEntity m ? m : null;
            boolean clay = state.is(Blocks.CLAY);
            if (state.is(Blocks.LILY_PAD)) CITIES.dug(p.level(), pos);
            if (mat != null && mat.lasting()) {
                TOWNS.stolen(p, mat);
                return;
            }
            if (mat != null || clay || state.is(MiniContent.MINI_BLOCK) || state.is(FolkContent.HEARTH) || state.is(FolkContent.ALTAR)) CITIES.broken(p, pos, clay, mat);
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer p && !p.level().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) dev.clayfolk.folk.TabletItem.fallen(p);
            return true;
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof net.minecraft.server.level.ServerPlayer p && source.getEntity() instanceof net.minecraft.world.entity.LivingEntity foe) dev.clayfolk.folk.PouchItem.defend(p, foe);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer p) CITIES.playerDied(p);
            else if (CITIES.beastFell(entity, source.getEntity() instanceof ServerPlayer p ? p : null)) return;
            else if (CITIES.partyFell(entity)) return;
            else if (TOWNS.herdFell(entity, source.getEntity() instanceof ServerPlayer p ? p : null)) return;
            else if (dev.clayfolk.legion.Forts.fell(entity, source.getEntity() instanceof ServerPlayer p ? p : null)) return;
            else if (dev.clayfolk.court.Court.fell(entity, source.getEntity() instanceof ServerPlayer p ? p : null)) return;
            else if ((entity instanceof Monster || entity instanceof Fox || entity instanceof Ocelot) && source.getEntity() instanceof ServerPlayer p) {
                CITIES.hunterKilled(p, entity);
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            Predicate<CommandSourceStack> admin = Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS);
            var attempts = Commands.literal("try").requires(admin);
            for (String a : APPROACHES) {
                attempts.then(Commands.literal(a).executes(c -> CITIES.attempt(c.getSource().getPlayerOrException(), a)
                        ? say(c.getSource(), "The nearest camp will try: " + a)
                        : fail(c.getSource(), "No camp within 64 blocks has the people for that")));
            }
            var giants = Commands.literal("giant").requires(admin);
            for (GolemMob.Kind k : GolemMob.Kind.values()) {
                String name = k.name().toLowerCase(java.util.Locale.ROOT);
                giants.then(Commands.literal(name).executes(c -> CITIES.mould(c.getSource().getPosition().x, c.getSource().getPosition().z, k)
                        ? say(c.getSource(), "The nearest camp now has a " + name) : fail(c.getSource(), "There is no camp within 200 blocks")));
            }
            giants.then(Commands.literal("shape").executes(c -> CITIES.shape(c.getSource().getPosition().x, c.getSource().getPosition().z)
                    ? say(c.getSource(), "The nearest camp starts on its avatar") : fail(c.getSource(), "There is no camp within 200 blocks")));
            giants.then(Commands.literal("pit").then(Commands.argument("percent", IntegerArgument.integer(0, 100)).executes(c ->
                    CITIES.pit(c.getSource().getPosition().x, c.getSource().getPosition().z, IntegerArgument.getInteger(c, "percent"))
                            ? say(c.getSource(), "The nearest camp works on a colossus") : fail(c.getSource(), "There is no camp within 200 blocks"))));
            var animals = Commands.literal("animal").requires(admin);
            var tame = Commands.literal("tame");
            for (Critter k : Critter.values()) {
                animals.then(Commands.literal(k.id()).executes(c -> CITIES.animal(c.getSource().getPosition().x, c.getSource().getPosition().z, k, false)
                        ? say(c.getSource(), "The nearest camp gets a " + k.id() + " if it has room") : fail(c.getSource(), "There is no camp within 200 blocks")));
                tame.then(Commands.literal(k.id()).executes(c -> CITIES.animal(c.getSource().getPosition().x, c.getSource().getPosition().z, k, true)
                        ? say(c.getSource(), "The nearest camp tries to tame a " + k.id()) : fail(c.getSource(), "There is no camp within 200 blocks")));
            }
            animals.then(tame);
            var marvel = marvel("wonder", true, "The nearest camp has its wonder").requires(admin)
                    .then(marvel("start", false, "The nearest camp starts on its wonder"));
            var craft = Commands.literal("craft").requires(admin);
            for (Marvel m : Marvel.values()) craft.then(Commands.literal(m.id()).executes(c -> CITIES.craft(c.getSource().getPosition().x, c.getSource().getPosition().z, m)
                    ? say(c.getSource(), "The nearest camp has what is made at that altar") : fail(c.getSource(), "There is no camp within 200 blocks")));
            var walls = Commands.literal("wall").requires(admin);
            for (String w : List.of("fence", "earth", "stone", "great", "long")) {
                int tier = Math.min(4, List.of("fence", "earth", "stone", "great", "long").indexOf(w) + 1);
                walls.then(Commands.literal(w).executes(c -> CITIES.wall(c.getSource().getPosition().x, c.getSource().getPosition().z, tier, w.equals("long"))
                        ? say(c.getSource(), "The nearest camp puts up its wall") : fail(c.getSource(), "There is no camp within 200 blocks")));
            }
            var grow = Commands.literal("grow").requires(admin).then(Commands.argument("districts", IntegerArgument.integer(0, 10)).executes(c ->
                    CITIES.grow(c.getSource().getPosition().x, c.getSource().getPosition().z, IntegerArgument.getInteger(c, "districts"))
                            ? say(c.getSource(), "The nearest camp is a city now, and builds its districts") : fail(c.getSource(), "There is no camp within 200 blocks")));
            var trees = Commands.literal("tree").requires(admin);
            for (String w : List.of("hollow", "ladder", "stairs", "string", "lookout")) {
                trees.then(Commands.literal(w).executes(c -> CITIES.nest(c.getSource().getPosition().x, c.getSource().getPosition().z, w)
                        ? say(c.getSource(), "The nearest camp has a new home in a tree") : fail(c.getSource(), "There is no camp nearby, or no tree by its fire that would do")));
            }
            trees.then(Commands.literal("bridge").executes(c -> CITIES.bridge(c.getSource().getPosition().x, c.getSource().getPosition().z)
                    ? say(c.getSource(), "The nearest camp has a new bridge between two trees") : fail(c.getSource(), "There is no camp nearby, or no two homes in trees that a bridge would join")));
            var streets = Commands.literal("streets").requires(admin);
            for (String w : List.of("trail", "gravel", "stone")) {
                int tier = List.of("trail", "gravel", "stone").indexOf(w) + 1;
                streets.then(Commands.literal(w).executes(c -> CITIES.pave(c.getSource().getPosition().x, c.getSource().getPosition().z, tier)
                        ? say(c.getSource(), "The nearest camp mends its streets") : fail(c.getSource(), "There is no camp within 200 blocks")));
            }
            var raids = Commands.literal("raid").requires(admin).executes(c -> raid(c.getSource(), null));
            for (String w : List.of("gate", "wall", "gift", "guests", "ladder", "catapult", "fuse")) raids.then(Commands.literal(w).executes(c -> raid(c.getSource(), w)));
            var demands = Commands.literal("demand").requires(admin).executes(c -> demand(c.getSource(), "rule"));
            var wars = Commands.literal("war").requires(admin).executes(c -> war(c.getSource(), "rule"));
            for (String goal : List.of("deposit", "rule", "destroy")) {
                demands.then(Commands.literal(goal).executes(c -> demand(c.getSource(), goal)));
                wars.then(Commands.literal(goal).executes(c -> war(c.getSource(), goal)));
            }
            var outposts = Commands.literal("outpost").requires(admin).executes(c -> outpost(c.getSource(), Cargo.Good.CLAY))
                    .then(Commands.literal("raid").executes(c -> CITIES.foray(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "A rival looks for an outpost of the nearest camp") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")));
            for (Cargo.Good g : List.of(Cargo.Good.CLAY, Cargo.Good.STONE, Cargo.Good.WOOD)) {
                outposts.then(Commands.literal(g.name().toLowerCase(java.util.Locale.ROOT)).executes(c -> outpost(c.getSource(), g)));
            }
            dispatcher.register(Commands.literal("clayfolk").executes(c -> say(c.getSource(), CITIES.describe()))
                    .then(Commands.literal("goto").requires(admin).executes(c -> visit(c.getSource().getPlayerOrException(), c.getSource())))
                    .then(Commands.literal("skip").requires(admin).then(Commands.argument("days", IntegerArgument.integer(1, 60)).executes(c -> {
                        int days = IntegerArgument.getInteger(c, "days");
                        return CITIES.skip(days) ? say(c.getSource(), days + " days pass for the clay people") : fail(c.getSource(), CITIES.describe());
                    })))
                    .then(raids).then(demands).then(wars)
                    .then(Commands.literal("truce").requires(admin).executes(c -> CITIES.truce(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp makes peace with a rival") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")))
                    .then(Commands.literal("lone").requires(admin).executes(c -> CITIES.lone(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "An avatar is on its way to the nearest camp, all alone") : fail(c.getSource(), "There is nobody nearby to go for, or no clay pit to fight over yet")))
                    .then(Commands.literal("hunt").requires(admin).executes(c -> CITIES.hunt(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The avatar of the nearest city comes for you at night, in half a minute") : fail(c.getSource(), "The nearest city has no avatar at home, or does not hate you")))
                    .then(Commands.literal("ally").requires(admin).executes(c -> CITIES.ally(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp has an ally now") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")))
                    .then(Commands.literal("empire").requires(admin).executes(c -> CITIES.swear(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp answers to a rival now") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")))
                    .then(Commands.literal("rebel").requires(admin).executes(c -> CITIES.rebel(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest city that answers to another has had enough. It breaks away within a day, if it dares") : fail(c.getSource(), "No city answers to another")))
                    .then(Commands.literal("help").requires(admin).executes(c -> CITIES.help(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "An ally sends soldiers to the nearest camp") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")))
                    .then(Commands.literal("envoys").requires(admin).executes(c -> CITIES.envoys(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp sends envoys to a rival") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")))
                    .then(Commands.literal("offer").requires(admin).executes(c -> CITIES.offer(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp offers a rival clay for peace") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")))
                    .then(Commands.literal("caravan").requires(admin).executes(c -> CITIES.caravan(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp sends a caravan to its neighbors") : fail(c.getSource(), "There is no camp nearby, or it has nobody to trade with")))
                    .then(Commands.literal("supply").requires(admin).executes(c -> CITIES.supply(c.getSource().getPosition().x, c.getSource().getPosition().z)
                                    ? say(c.getSource(), "The nearest camp sends a caravan to one of its outposts, if it has any") : fail(c.getSource(), "There is no camp nearby"))
                            .then(Commands.literal("clay").executes(c -> aid(c.getSource(), false))).then(Commands.literal("people").executes(c -> aid(c.getSource(), true))))
                    .then(Commands.literal("runner").requires(admin).executes(c -> CITIES.runner(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp sends a runner to its neighbors") : fail(c.getSource(), "There is no camp nearby, or it has nobody to write to")))
                    .then(Commands.literal("tools").requires(admin).executes(c -> CITIES.tools(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp has some new tools") : fail(c.getSource(), "There is no camp nearby")))
                    .then(Commands.literal("mine").requires(admin).executes(c -> CITIES.mine(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp has dug deeper") : fail(c.getSource(), "There is no camp nearby")))
                    .then(Commands.literal("breach").requires(admin).executes(c -> CITIES.breach(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The mine of the nearest camp has broken through to the land below") : fail(c.getSource(), "There is no camp nearby")))
                    .then(Commands.literal("below").requires(admin).executes(c -> say(c.getSource(), TOWNS.describe(c.getSource().getPlayerOrException())))
                            .then(Commands.literal("goto").executes(c -> {
                                ServerPlayer p = c.getSource().getPlayerOrException();
                                net.minecraft.core.BlockPos to = TOWNS.way(p.getX(), p.getZ());
                                if (to == null) return fail(c.getSource(), TOWNS.describe(p));
                                p.teleportTo(TOWNS.level(), to.getX() + 0.5, to.getY(), to.getZ() + 0.5, java.util.Set.of(), 180, 0, false);
                                return say(c.getSource(), "This is the nearest town below. It is built as you watch");
                            }))
                            .then(Commands.literal("fort").executes(c -> {
                                ServerPlayer p = c.getSource().getPlayerOrException();
                                if (TOWNS.level() == null || !(TOWNS.level().getChunkSource().getGenerator() instanceof dev.clayfolk.under.UnderGenerator g)) return fail(c.getSource(), "There is no land below in this world");
                                // From where they stand if they are below, and else from the middle of the Kilnlands.
                                boolean there = p.level() == TOWNS.level();
                                int x = there ? p.getBlockX() : (int) (g.lands().kilnX * 0.87), z = there ? p.getBlockZ() : (int) (g.lands().kilnZ * 0.87);
                                net.minecraft.core.BlockPos to = dev.clayfolk.legion.Forts.nearest(g.lands(), x, z, 6);
                                if (to == null) return fail(c.getSource(), "There is no fort of the Legion within 2,500 blocks of there");
                                net.minecraft.core.BlockPos out = to.offset(0, 12, dev.clayfolk.legion.Fort.REACH + 30);
                                p.teleportTo(TOWNS.level(), out.getX() + 0.5, out.getY(), out.getZ() + 0.5, java.util.Set.of(), 180, 20, false);
                                return say(c.getSource(), "A fort of the Legion stands at " + to.getX() + ", " + to.getY() + ", " + to.getZ() + ". It is put up as you watch");
                            }))
                            .then(Commands.literal("kiln").executes(c -> {
                                ServerPlayer p = c.getSource().getPlayerOrException();
                                if (TOWNS.level() == null || !(TOWNS.level().getChunkSource().getGenerator() instanceof dev.clayfolk.under.UnderGenerator g)) return fail(c.getSource(), "There is no land below in this world");
                                net.minecraft.core.BlockPos to = dev.clayfolk.legion.Forts.kilnFort(g.lands());
                                if (to == null) return fail(c.getSource(), "The Kilnlands of this world have no fort for the Bottle Kiln");
                                net.minecraft.core.BlockPos out = to.offset(0, 12, dev.clayfolk.legion.Fort.REACH + 30);
                                p.teleportTo(TOWNS.level(), out.getX() + 0.5, out.getY(), out.getZ() + 0.5, java.util.Set.of(), 180, 20, false);
                                return say(c.getSource(), (dev.clayfolk.legion.Forts.kilnOut(TOWNS.level()) ? "The Bottle Kiln walked in the fort at " : "The Bottle Kiln walks in the fort at ") + to.getX() + ", " + to.getY() + ", " + to.getZ());
                            }))
                            .then(Commands.literal("great").executes(c -> {
                                ServerPlayer p = c.getSource().getPlayerOrException();
                                if (TOWNS.level() == null || !(TOWNS.level().getChunkSource().getGenerator() instanceof dev.clayfolk.under.UnderGenerator g)) return fail(c.getSource(), "There is no land below in this world");
                                net.minecraft.core.BlockPos to = dev.clayfolk.great.Great.site(g.lands());
                                p.teleportTo(TOWNS.level(), to.getX() + 0.5, to.getY() + 10, to.getZ() + dev.clayfolk.great.Great.REACH + 24.5, java.util.Set.of(), 180, 10, false);
                                return say(c.getSource(), "The Great Kiln stands at " + to.getX() + ", " + to.getY() + ", " + to.getZ() + ". It is put up as you watch");
                            }))
                            .then(Commands.literal("ending").executes(c -> {
                                if (TOWNS.level() == null) return fail(c.getSource(), "There is no land below in this world");
                                return dev.clayfolk.great.Ending.broke(TOWNS.level(), c.getSource().getPlayer()) ? say(c.getSource(), "It is as if the Kiln King had been broken") : fail(c.getSource(), "The Kiln King is broken already");
                            }))
                            .then(Commands.literal("court").executes(c -> {
                                ServerPlayer p = c.getSource().getPlayerOrException();
                                if (TOWNS.level() == null || !(TOWNS.level().getChunkSource().getGenerator() instanceof dev.clayfolk.under.UnderGenerator g)) return fail(c.getSource(), "There is no land below in this world");
                                net.minecraft.core.BlockPos to = dev.clayfolk.court.Court.site(g.lands());
                                if (to == null) return fail(c.getSource(), "The Kaolin Heights of this world have no room for the Court");
                                p.teleportTo(TOWNS.level(), to.getX() + 0.5, to.getY() + 12, to.getZ() + 34.5, java.util.Set.of(), 180, 20, false);
                                return say(c.getSource(), "The Kaolin Court stands at " + to.getX() + ", " + to.getY() + ", " + to.getZ() + ". It is put up as you watch");
                            }))
                            .then(Commands.literal("monastery").executes(c -> {
                                ServerPlayer p = c.getSource().getPlayerOrException();
                                if (TOWNS.level() == null || !(TOWNS.level().getChunkSource().getGenerator() instanceof dev.clayfolk.under.UnderGenerator g)) return fail(c.getSource(), "There is no land below in this world");
                                net.minecraft.core.BlockPos to = dev.clayfolk.legion.Monastery.site(g.lands());
                                if (to == null) return fail(c.getSource(), "The Shardwastes of this world have no room for the monastery");
                                p.teleportTo(TOWNS.level(), to.getX() + 0.5, to.getY() + 10, to.getZ() + 30.5, java.util.Set.of(), 180, 20, false);
                                return say(c.getSource(), "The monastery of the Mended stands at " + to.getX() + ", " + to.getY() + ", " + to.getZ() + ". It is put up as you watch");
                            }))
                            .then(Commands.literal("tower").executes(c -> {
                                ServerPlayer p = c.getSource().getPlayerOrException();
                                if (TOWNS.level() == null || !(TOWNS.level().getChunkSource().getGenerator() instanceof dev.clayfolk.under.UnderGenerator g)) return fail(c.getSource(), "There is no land below in this world");
                                boolean there = p.level() == TOWNS.level();
                                net.minecraft.core.BlockPos to = dev.clayfolk.legion.Towers.nearest(g.lands(), there ? p.getBlockX() : 0, there ? p.getBlockZ() : 0, 8);
                                if (to == null) return fail(c.getSource(), "There is no drying tower within 3,500 blocks of there");
                                p.teleportTo(TOWNS.level(), to.getX() + 0.5, to.getY() + 10, to.getZ() + 30.5, java.util.Set.of(), 180, 20, false);
                                return say(c.getSource(), "A drying tower of the Legion stands at " + to.getX() + ", " + to.getY() + ", " + to.getZ() + ". It is put up as you watch");
                            }))
                            .then(Commands.literal("skip").then(Commands.argument("days", IntegerArgument.integer(1, 60)).executes(c -> {
                                int days = IntegerArgument.getInteger(c, "days");
                                return TOWNS.skip(days) ? say(c.getSource(), days + " days pass for the towns below") : fail(c.getSource(), TOWNS.describe(c.getSource().getPlayerOrException()));
                            }))))
                    .then(Commands.literal("kilnparty").requires(admin).executes(c -> CITIES.kilnParty(c.getSource().getPosition().x, c.getSource().getPosition().z)
                            ? say(c.getSource(), "A kiln party of the Legion comes up at the nearest seep, and makes for the nearest camp") : fail(c.getSource(), "There is no camp nearby"))
                            .then(Commands.literal("kiln").executes(c -> CITIES.kiln(c.getSource().getPosition().x, c.getSource().getPosition().z)
                                    ? say(c.getSource(), "The nearest camp has a kiln") : fail(c.getSource(), "There is no camp nearby"))))
                    .then(Commands.literal("seep").requires(admin).executes(c -> {
                        String where = CITIES.seep(c.getSource().getPlayerOrException());
                        return where != null ? say(c.getSource(), where) : fail(c.getSource(), "This world has no seeps. See the game rule clayfolk:new_seeps");
                    }))
                    .then(Commands.literal("wake").requires(admin).executes(c -> CITIES.wake(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "A lump of clay gets up in the nearest camp") : fail(c.getSource(), "There is no camp nearby")))
                    .then(Commands.literal("gear").requires(admin).executes(c -> CITIES.gear(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp has your shovel, axe and pickaxe") : fail(c.getSource(), "There is no camp nearby")))
                    .then(Commands.literal("letter").requires(admin).executes(c -> CITIES.letter(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "The nearest camp has a letter for you to carry") : fail(c.getSource(), "There is no camp nearby")))
                    .then(Commands.literal("note").requires(admin).executes(c -> CITIES.note(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "Someone in the nearest camp writes you a note") : fail(c.getSource(), "There is no camp nearby")))
                    .then(Commands.literal("robbers").requires(admin).executes(c -> CITIES.rob(c.getSource().getPlayerOrException())
                            ? say(c.getSource(), "A rival looks for the nearest camp's caravan") : fail(c.getSource(), "There is no camp nearby, or it has no rivals")))
                    .then(outposts)
                    .then(giants).then(animals).then(marvel).then(craft)
                    .then(walls)
                    .then(streets)
                    .then(trees).then(grow)
                    .then(attempts)
                    .then(Commands.literal("village").requires(admin).executes(c -> {
                        BlockPos at = BlockPos.containing(c.getSource().getPosition()).offset(2, 0, 2);
                        return say(c.getSource(), "Built a sample village from " + SampleVillage.build(c.getSource().getLevel(), at) + " pieces");
                    })));
        });
    }

    private static int raid(CommandSourceStack from, String way) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return CITIES.raid(from.getPlayerOrException(), way) ? say(from, "A war party is on its way") : fail(from, "There is nobody nearby to raid or to do the raiding, or no clay pit to fight over yet");
    }

    private static int demand(CommandSourceStack from, String goal) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return CITIES.demand(from.getPlayerOrException(), goal) ? say(from, "An army is on its way, and will say what it wants") : fail(from, "There is no camp nearby, or it has no rivals, or no clay pit to fight over yet");
    }

    private static int war(CommandSourceStack from, String goal) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return CITIES.war(from.getPlayerOrException(), goal, 3) ? say(from, "The nearest camp gets ready for war") : fail(from, "There is no camp nearby, or it has no rivals");
    }

    private static int aid(CommandSourceStack from, boolean people) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return CITIES.aid(from.getPlayerOrException(), people) ? say(from, "The nearest camp sends " + (people ? "people" : "clay") + " to help its neighbor") : fail(from, "There is no camp nearby, or it has no neighbors");
    }

    private static int outpost(CommandSourceStack from, Cargo.Good ware) {
        return CITIES.outpost(from.getPosition().x, from.getPosition().z, ware)
                ? say(from, "The nearest camp sets up an outpost for " + ware.name().toLowerCase(java.util.Locale.ROOT) + ", if it can") : fail(from, "There is no camp nearby");
    }

    private static int say(CommandSourceStack to, String text) {
        to.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /** While cities are paused, the reason why says more than whatever a command could not find. */
    private static int fail(CommandSourceStack to, String wrong) {
        String text = CITIES.paused() ? CITIES.describe() : wrong;
        to.sendFailure(Component.literal(text));
        return 0;
    }

    private static int visit(ServerPlayer p, CommandSourceStack source) {
        BlockPos at = CITIES.nearestCity(p.getX(), p.getZ());
        if (at == null) return fail(source, "No clay people are alive right now");
        ServerLevel level = source.getServer().overworld();
        BlockPos beside = at.offset(9, 0, 9);
        level.getChunk(beside);
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, beside);
        p.teleportTo(level, top.getX() + 0.5, top.getY(), top.getZ() + 0.5, java.util.Set.of(), 135, 15, true);
        return say(source, "The nearest camp is close by");
    }

    private static void watchForWaves(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean down = p.isShiftKeyDown();
            Integer last = CROUCHED.get(p.getUUID());
            boolean wasDown = last != null && last < 0;
            if (down && !wasDown) {
                if (last != null && p.tickCount - last < WAVE_TICKS && p.tickCount >= last) CITIES.wave(p);
                CROUCHED.put(p.getUUID(), -p.tickCount - 1);
            } else if (!down && wasDown) {
                CROUCHED.put(p.getUUID(), -last - 1);
            }
        }
    }

    /** With or without the name of one of them. */
    private static LiteralArgumentBuilder<CommandSourceStack> marvel(String word, boolean whole, String done) {
        var out = Commands.literal(word).executes(c -> marvel(c.getSource(), whole, null, done));
        for (Marvel m : Marvel.values()) out.then(Commands.literal(m.id()).executes(c -> marvel(c.getSource(), whole, m, done)));
        return out;
    }

    private static int marvel(CommandSourceStack from, boolean whole, Marvel kind, String done) {
        return CITIES.marvel(from.getPosition().x, from.getPosition().z, whole, kind) ? say(from, done) : fail(from, "There is no camp within 200 blocks");
    }
}
