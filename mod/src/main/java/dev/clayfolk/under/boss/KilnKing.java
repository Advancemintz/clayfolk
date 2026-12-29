package dev.clayfolk.under.boss;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.under.Glazed;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Kiln King: the first who baked himself, and the last of the bosses. He is fought in his hall, which is his home
 * if he was given one with {@link #setHomeTo}: he fights whoever is inside it, never steps out of it, and a blow from
 * outside it does nothing. With no home, the hall is the {@link #HALL} blocks about where he stands.
 *
 * <p>The fight has three parts, and {@link #part} says which.
 *
 * <p><b>Baked.</b> Nothing harms him. He reckons with every {@link VentBlock} in his hall, and looks for them again
 * every {@link #FINDS} ticks. At rest he lights them all. His cracks show how many are out, and when
 * {@link #ENOUGH} of them are out at the same time, six of eight, he is crazed. While one is out he lights one again
 * every {@link #RELIGHTS} ticks, the nearest first, and never one that water stands on. In a hall with no vent at all
 * there is no fire under him, and he is crazed as soon as somebody comes to fight him.
 *
 * <p><b>Crazed.</b> Light shows through his cracks, blows harm him, and the cracks do not close again. Every
 * {@link #CALLS} ticks he calls {@link #CALLED} of the standing legion out of the walls, as long as fewer than
 * {@link #MOST} that he called are in the hall. They appear {@link #WALL} blocks inside its edge. Whoever makes the
 * Legion says how with {@link #calls(BiFunction)}.
 * Until somebody has, he calls nobody.
 *
 * <p><b>Overbaked.</b> When {@link #OVERBAKES} of his health is left he heats the hall: every vent that no water
 * stands on is lit, and one more every {@link #HEATS} ticks. He slumps: {@link #SLOWER} slower, his blows
 * {@link #HARDER} harder. Glaze runs from him. Every {@link #DRIPS} ticks a {@link GlazeRun} lies where he stands, and
 * every {@link #RUNS} ticks a row of {@link #RUN} of them runs across the floor at whoever he is after.
 *
 * <p>In every part he strikes whoever he reaches, and every {@link #STAMPS} ticks, with somebody within
 * {@link #SHAKES} blocks, he lifts his arms and a second later brings them down: whoever stands on the ground that
 * near takes {@link #STAMP} and is thrown. Whoever is in the air then is not touched.
 *
 * <p>When he breaks, every vent of his hall goes out, the glaze is gone, and what {@link #broken(BiConsumer)} was given
 * is called once. He leaves his crown. Left with nobody to fight for {@link #RESTS} ticks he is whole again: baked,
 * with every vent lit.
 */
public final class KilnKing extends PathfinderMob implements Glazed.Unshaken {
    /** The three parts of the fight. */
    public static final int BAKED = 1, CRAZED = 2, OVERBAKED = 3;
    /** With no home, his hall is this many blocks about him. Vents are looked for this far above and below its middle. */
    public static final int HALL = 19, DEEP = 6;
    /** Ticks between two searches of the hall for vents, and between two counts of those that burn. */
    public static final int FINDS = 200, COUNTS = 5;
    /** The part of his vents that has to be out at once for him to craze. */
    public static final float ENOUGH = 0.75f;
    /** Baked: ticks between two vents he lights again. Overbaked: the same, shorter. */
    public static final int RELIGHTS = 200, HEATS = 60;
    /** Ticks before he lights a vent in which it can be seen to smoulder. */
    public static final int SMOULDERS = 30;
    /** Crazed: ticks between two calls, how many come at a call, and how many may be in the hall at once. */
    public static final int CALLS = 300, CALLED = 2, MOST = 6;
    /** How far inside the edge of his hall those he calls appear. */
    public static final double WALL = 1.5;
    /** What marks one that he called. */
    public static final String CALLED_TAG = "clayfolk.called";
    /** The part of his health at which he is overbaked, how much slower he is then, and how much harder his blows are. */
    public static final float OVERBAKES = 1 / 3f;
    public static final double SLOWER = 0.25, HARDER = 6;
    /** Overbaked: ticks between two pools of glaze where he stands, between two rows of them, how many are in a row, and how far apart. */
    public static final int DRIPS = 30, RUNS = 100, RUN = 6;
    public static final double RUN_STEP = 2.2;
    /** Ticks between two stamps, ticks from lifting his arms to bringing them down, how far it reaches, and what it does. */
    public static final int STAMPS = 120, LIFTS = 20;
    public static final double SHAKES = 6;
    public static final float STAMP = 8;
    /** With no player this near, he stands and does nothing. */
    public static final int NEAR = 96;
    /** Ticks with nobody to fight until he is whole again. */
    public static final int RESTS = 600;
    /** How far the cracks of a baked one have spread at the most, for whoever draws him. */
    public static final int CRACKS = 3;

    private static final Identifier SLUMP_SPEED = Identifier.fromNamespaceAndPath("clayfolk", "kiln_king_slump_speed"), SLUMP_BLOW = Identifier.fromNamespaceAndPath("clayfolk", "kiln_king_slump_blow");
    private static final EntityDataAccessor<Integer> PART = SynchedEntityData.defineId(KilnKing.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SPREAD = SynchedEntityData.defineId(KilnKing.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LIFTING = SynchedEntityData.defineId(KilnKing.class, EntityDataSerializers.BOOLEAN);

    private static @Nullable BiFunction<ServerLevel, BlockPos, Mob> caller;
    private static @Nullable BiConsumer<KilnKing, ServerPlayer> then;

    private final ServerBossEvent bar = new ServerBossEvent(Mth.createInsecureUUID(random), getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    /** The vents he reckons with. Looked for again every {@link #FINDS} ticks, and not saved. */
    private final List<BlockPos> vents = new ArrayList<>();
    /** Ticks until he lights a vent, calls, sends a row of glaze, and stamps. A test may shorten them. */
    public int lightsIn = RELIGHTS, callsIn = CALLS / 3, runsIn = RUNS / 2, stampsIn = STAMPS / 2;
    /** Ticks he has had nobody to fight. At {@link #RESTS} he is whole again. */
    public int rested;
    /** Ticks until he looks for vents, drips, and brings his arms down. */
    private int findsIn, dripsIn = DRIPS, liftedFor;
    /** A row of glaze that is still running: where the next pool lies, which way it runs, and how many are still to come. */
    private @Nullable Vec3 runAt, runWay;
    private int runLeft;
    /** Whether he has lit his vents since he last came to rest, whether what follows his breaking was called, and whether he has looked through his hall. */
    private boolean lit, told, found;
    private @Nullable UUID lastStruck;
    /** How far he has slumped and how far his arms are up, from 0 to 1, for whoever draws him. Only the player's own game keeps these. */
    private float slump, slumpBefore, lift, liftBefore;

    public KilnKing(EntityType<? extends KilnKing> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 100;
        // He walks over his own vents.
        setPathfindingMalus(PathType.FIRE, 0);
        setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 0);
        named();
    }

    /**
     * Says how the King calls one of the standing legion: it is asked for one, for this world, to stand at this place
     * by the wall of his hall. If what it gives is not in the world yet, the King puts it there, at that place. With
     * null he calls nobody.
     */
    public static void calls(@Nullable BiFunction<ServerLevel, BlockPos, Mob> how) {
        caller = how;
    }

    /** What was last said with {@link #calls(BiFunction)}. */
    public static @Nullable BiFunction<ServerLevel, BlockPos, Mob> calls() {
        return caller;
    }

    /**
     * Says what follows when the King breaks: it is called once, on the server, with him and the player who struck
     * him last, or null if no player ever did. With null nothing follows.
     */
    public static void broken(@Nullable BiConsumer<KilnKing, ServerPlayer> then) {
        KilnKing.then = then;
    }

    /** What was last said with {@link #broken(BiConsumer)}. */
    public static @Nullable BiConsumer<KilnKing, ServerPlayer> broken() {
        return then;
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 300).add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.ATTACK_DAMAGE, 12).add(Attributes.ARMOR, 10)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ATTACK_KNOCKBACK, 1.5).add(Attributes.FOLLOW_RANGE, 48).add(Attributes.STEP_HEIGHT, 1.1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(PART, BAKED);
        data.define(SPREAD, 0);
        data.define(LIFTING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1, true));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 0.9));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 24));
    }

    /** Which part of the fight it is: {@link #BAKED}, {@link #CRAZED} or {@link #OVERBAKED}. */
    public int part() {
        return entityData.get(PART);
    }

    /** How far the cracks of a baked one have spread, from 0 to {@link #CRACKS}. A crazed one has them all, with light in them. */
    public int cracks() {
        return part() > BAKED ? CRACKS : entityData.get(SPREAD);
    }

    /** Whether his arms are up for a stamp. */
    public boolean lifting() {
        return entityData.get(LIFTING);
    }

    /** How far he has slumped, from 0 to 1, for whoever draws him. */
    public float slump(float partial) {
        return Mth.lerp(partial, slumpBefore, slump);
    }

    /** How far his arms are up, from 0 to 1, for whoever draws him. */
    public float lift(float partial) {
        return Mth.lerp(partial, liftBefore, lift);
    }

    /** The middle of his hall. */
    public BlockPos hall() {
        return hasHome() ? getHomePosition() : blockPosition();
    }

    /** How far his hall reaches from its middle. */
    public int reach() {
        return hasHome() ? getHomeRadius() : HALL;
    }

    private boolean inHall(Entity who) {
        return hasHome() ? isWithinHome(who.blockPosition()) : who.distanceToSqr(this) < HALL * HALL;
    }

    /** The vents he reckons with, as he last found them. */
    public List<BlockPos> vents() {
        return List.copyOf(vents);
    }

    /** How many of his vents burn now. */
    public int burning() {
        int n = 0;
        for (BlockPos at : vents) if (VentBlock.lit(level().getBlockState(at))) n++;
        return n;
    }

    /** How many of his vents have to be out at once for him to craze: {@link #ENOUGH} of them, and one at the least. */
    public int enough() {
        return Math.max(1, Mth.ceil(vents.size() * ENOUGH));
    }

    /** Looks through his hall for vents now. He does so by himself every {@link #FINDS} ticks. */
    public void find(ServerLevel level) {
        BlockPos middle = hall();
        int far = reach();
        // Not while some of the hall is not there: he would take it for a hall with no fire in it.
        if (!level.hasChunksAt(middle.offset(-far, 0, -far), middle.offset(far, 0, far))) return;
        findsIn = FINDS;
        found = true;
        vents.clear();
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-far, -DEEP, -far), middle.offset(far, DEEP, far))) {
            int dx = at.getX() - middle.getX(), dz = at.getZ() - middle.getZ();
            if (dx * dx + dz * dz <= far * far && level.getBlockState(at).getBlock() instanceof VentBlock) vents.add(at.immutable());
        }
    }

    /** Whom he fights: players and their companions that walk about, inside his hall. */
    private boolean foe(LivingEntity who) {
        if (!(who instanceof Player) && !(who instanceof SoldierMob s && s.role == SoldierMob.Role.COMPANION)) return false;
        return who.isAlive() && canAttack(who) && inHall(who);
    }

    /** The nearest of them. It is his hall: he needs not see them. */
    private @Nullable LivingEntity seek(ServerLevel level) {
        LivingEntity best = null;
        BlockPos middle = hall();
        int far = reach();
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(middle).inflate(far, far, far), this::foe)) {
            if (best == null || distanceToSqr(near) < distanceToSqr(best)) best = near;
        }
        return best;
    }

    /** Whether any player is near enough to see him, one who only looks on included. */
    private boolean watched(ServerLevel level) {
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(this) < NEAR * NEAR) return true;
        return false;
    }

    @Override
    protected boolean isImmobile() {
        return lifting() || super.isImmobile();
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            slumpBefore = slump;
            slump = Math.clamp(slump + (part() == OVERBAKED ? 0.03f : -0.03f), 0f, 1f);
            liftBefore = lift;
            lift = Math.clamp(lift + (lifting() ? 0.14f : -0.25f), 0f, 1f);
            if (isAlive()) glow();
            return;
        }
        if (!isAlive()) return;
        // Nobody about: he stands, and nothing of this costs anything. Left so for long enough he is whole again.
        if (!watched(level)) {
            if ((part() > BAKED || getHealth() < getMaxHealth()) && ++rested >= RESTS) rest(level);
            return;
        }
        // Not while some of his hall is not there: he would take a vent he cannot see for one that is out.
        BlockPos middle = hall();
        int far = reach();
        if (!level.hasChunksAt(middle.offset(-far, 0, -far), middle.offset(far, 0, far))) return;
        if (--findsIn <= 0) find(level);
        if (!found) return;
        if (!lit && part() == BAKED) lightAll(level);

        LivingEntity foe = getTarget();
        if (foe != null && !foe(foe)) {
            setTarget(null);
            foe = null;
        }
        if (foe == null && (tickCount + getId()) % 10 == 0) {
            foe = seek(level);
            if (foe != null) setTarget(foe);
        }
        if (foe == null) {
            if ((part() > BAKED || getHealth() < getMaxHealth()) && ++rested >= RESTS) rest(level);
        } else {
            rested = 0;
        }

        int part = part();
        if (part == BAKED) baked(level, foe);
        else {
            if (foe != null && --callsIn <= 0) {
                callsIn = CALLS;
                call(level);
            }
            if (part == OVERBAKED) overbaked(level, foe);
        }
        stamp(level, foe);
        if (tickCount % 10 == 0) bar.setProgress(getHealth() / getMaxHealth());
    }

    /** Baked: counts the vents that are out, lets his cracks spread with them, and lights one again now and then. */
    private void baked(ServerLevel level, @Nullable LivingEntity foe) {
        if ((tickCount + getId()) % COUNTS == 0) {
            int out = vents.size() - burning(), enough = enough();
            // A hall with no vent has no fire under him. He finds that out when somebody comes to fight him there.
            if (vents.isEmpty() ? foe != null : out >= enough) {
                craze(level);
                return;
            }
            int spread = Mth.ceil((float) CRACKS * out / enough);
            if (spread > entityData.get(SPREAD)) {
                playSound(SoundEvents.TURTLE_EGG_CRACK, 3, 0.5f);
                level.sendParticles(ParticleTypes.CLOUD, getX(), getY(0.6), getZ(), 20, getBbWidth() * 0.4, getBbHeight() * 0.3, getBbWidth() * 0.4, 0.03);
            }
            entityData.set(SPREAD, spread);
        }
        relight(level, RELIGHTS);
    }

    /** Lights one vent that is out, the nearest that no water stands on, when it is time. It smoulders first, so that it can be seen coming. */
    private void relight(ServerLevel level, int every) {
        BlockPos next = null;
        for (BlockPos at : vents) {
            if (VentBlock.lit(level.getBlockState(at)) || VentBlock.wet(level, at)) continue;
            if (next == null || at.distToCenterSqr(position()) < next.distToCenterSqr(position())) next = at;
        }
        if (next == null) {
            lightsIn = every;
            return;
        }
        lightsIn--;
        if (lightsIn <= SMOULDERS && lightsIn % 5 == 0) level.sendParticles(ParticleTypes.SMALL_FLAME, next.getX() + 0.5, next.getY() + 1.1, next.getZ() + 0.5, 4, 0.25, 0.1, 0.25, 0.01);
        if (lightsIn > 0) return;
        lightsIn = every;
        if (VentBlock.light(level, next)) {
            swingForAttack(net.minecraft.world.InteractionHand.OFF_HAND);
            playSound(SoundEvents.BLAZE_SHOOT.value(), 2, 0.5f);
        }
    }

    private void lightAll(ServerLevel level) {
        for (BlockPos at : vents) VentBlock.light(level, at);
        lit = true;
    }

    /** His cracks are through. From now on blows harm him. */
    private void craze(ServerLevel level) {
        entityData.set(PART, CRAZED);
        entityData.set(SPREAD, CRACKS);
        callsIn = CALLS / 3;
        named();
        playSound(SoundEvents.TURTLE_EGG_CRACK, 4, 0.4f);
        playSound(SoundEvents.RAVAGER_ROAR, 3, 0.6f);
        level.sendParticles(ParticleTypes.CLOUD, getX(), getY(0.6), getZ(), 60, getBbWidth() * 0.5, getBbHeight() * 0.3, getBbWidth() * 0.5, 0.06);
        level.sendParticles(ParticleTypes.FLAME, getX(), getY(0.6), getZ(), 40, getBbWidth() * 0.4, getBbHeight() * 0.3, getBbWidth() * 0.4, 0.04);
    }

    /** He heats the hall, and begins to slump. */
    private void overbake(ServerLevel level) {
        entityData.set(PART, OVERBAKED);
        slumped();
        named();
        for (BlockPos at : vents) VentBlock.light(level, at);
        lightsIn = HEATS;
        dripsIn = 1;
        runsIn = RUNS / 2;
        playSound(SoundEvents.RAVAGER_ROAR, 3, 0.4f);
        playSound(SoundEvents.FIRECHARGE_USE, 3, 0.4f);
        level.sendParticles(ParticleTypes.LAVA, getX(), getY(0.5), getZ(), 40, getBbWidth() * 0.4, getBbHeight() * 0.3, getBbWidth() * 0.4, 0);
    }

    /** Slower and harder while he is overbaked, and as he was otherwise. */
    private void slumped() {
        AttributeInstance speed = getAttribute(Attributes.MOVEMENT_SPEED), blow = getAttribute(Attributes.ATTACK_DAMAGE);
        speed.removeModifier(SLUMP_SPEED);
        blow.removeModifier(SLUMP_BLOW);
        if (part() != OVERBAKED) return;
        speed.addTransientModifier(new AttributeModifier(SLUMP_SPEED, -SLOWER, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        blow.addTransientModifier(new AttributeModifier(SLUMP_BLOW, HARDER, AttributeModifier.Operation.ADD_VALUE));
    }

    /** Overbaked: he keeps the vents alight, and glaze runs from him. */
    private void overbaked(ServerLevel level, @Nullable LivingEntity foe) {
        relight(level, HEATS);
        if (--dripsIn <= 0) {
            dripsIn = DRIPS;
            glaze(level, position());
        }
        if (runLeft > 0 && runAt != null && runWay != null) {
            if (tickCount % 3 == 0) {
                glaze(level, runAt);
                runAt = runAt.add(runWay.scale(RUN_STEP));
                runLeft--;
            }
        } else if (foe != null && --runsIn <= 0) {
            runsIn = RUNS;
            Vec3 way = new Vec3(foe.getX() - getX(), 0, foe.getZ() - getZ());
            if (way.lengthSqr() < 1.0E-4) return;
            runWay = way.normalize();
            runAt = position().add(runWay.scale(getBbWidth() / 2 + 1));
            runLeft = RUN;
            playSound(SoundEvents.LAVA_POP, 3, 0.5f);
            playSound(SoundEvents.BUCKET_EMPTY_LAVA, 2, 0.6f);
        }
    }

    /** A pool of glaze on the floor here, if there is a floor, and it is in his hall. */
    private void glaze(ServerLevel level, Vec3 at) {
        BlockPos.MutableBlockPos floor = BlockPos.containing(at.x, getY() + 1.5, at.z).mutable();
        // Not into a wall, and not over a pit.
        if (!level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) return;
        for (int i = 0; i < 5 && level.getBlockState(floor).getCollisionShape(level, floor).isEmpty(); i++) floor.move(0, -1, 0);
        BlockState on = level.getBlockState(floor);
        if (on.getCollisionShape(level, floor).isEmpty() || !level.getFluidState(floor.above()).isEmpty()) return;
        if (hasHome() && !isWithinHome(floor)) return;
        GlazeRun pool = Bosses.GLAZE_RUN.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (pool == null) return;
        pool.snapTo(at.x, floor.getY() + on.getCollisionShape(level, floor).max(net.minecraft.core.Direction.Axis.Y) + 0.01, at.z, random.nextInt(4) * 90, 0);
        level.addFreshEntity(pool);
    }

    /** How many of those he called are in his hall. */
    public int called(ServerLevel level) {
        int far = reach();
        return level.getEntitiesOfClass(Mob.class, new AABB(hall()).inflate(far, far, far), m -> m.isAlive() && m.entityTags().contains(CALLED_TAG)).size();
    }

    /** Calls {@link #CALLED} of the standing legion out of the walls now, unless enough are there. Crazed, he does so by himself every {@link #CALLS} ticks. */
    public void call(ServerLevel level) {
        if (caller == null) return;
        int there = called(level);
        boolean any = false;
        for (int i = 0; i < CALLED && there < MOST; i++) {
            BlockPos at = byTheWall(level);
            if (at == null) continue;
            Mob one = caller.apply(level, at);
            if (one == null || one.isRemoved()) continue;
            one.addTag(CALLED_TAG);
            if (level.getEntity(one.getUUID()) != one) {
                one.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, (float) (Mth.atan2(getZ() - at.getZ(), getX() - at.getX()) * Mth.RAD_TO_DEG) - 90, 0);
                if (!level.addFreshEntity(one)) continue;
            }
            if (getTarget() != null) one.setTarget(getTarget());
            level.sendParticles(ParticleTypes.FLAME, one.getX(), one.getY() + 1, one.getZ(), 20, 0.3, 0.6, 0.3, 0.03);
            there++;
            any = true;
        }
        if (any) {
            swingForAttack(net.minecraft.world.InteractionHand.OFF_HAND);
            playSound(SoundEvents.RAVAGER_ROAR, 3, 0.8f);
            playSound(SoundEvents.BELL_BLOCK, 3, 0.5f);
        }
    }

    /** A place to stand at the edge of his hall: on the floor, with room. Null if he finds none. */
    private @Nullable BlockPos byTheWall(ServerLevel level) {
        BlockPos middle = hall();
        double far = Math.max(2, reach() - WALL);
        for (int tries = 0; tries < 12; tries++) {
            double turn = random.nextDouble() * Mth.TWO_PI;
            int x = Mth.floor(middle.getX() + 0.5 + Math.cos(turn) * far), z = Mth.floor(middle.getZ() + 0.5 + Math.sin(turn) * far);
            for (int dy = 3; dy >= -DEEP; dy--) {
                BlockPos at = new BlockPos(x, middle.getY() + dy, z);
                if (hasHome() && !isWithinHome(at)) continue;
                if (level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) continue;
                if (level.getBlockState(at.below()).getBlock() instanceof VentBlock) break;
                if (level.noCollision(new AABB(at).expandTowards(0, 1, 0).deflate(0.1, 0, 0.1)) && level.getFluidState(at).isEmpty()) return at;
                break;
            }
        }
        return null;
    }

    /** Now and then, with somebody near, he lifts his arms, and a second later the floor shakes. */
    private void stamp(ServerLevel level, @Nullable LivingEntity foe) {
        if (lifting()) {
            if (--liftedFor > 0) return;
            entityData.set(LIFTING, false);
            float harm = STAMP + (part() == OVERBAKED ? (float) HARDER / 2 : 0);
            for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SHAKES, 1, SHAKES), e -> e.isAlive() && e.onGround() && foe(e) && e.distanceToSqr(this) < SHAKES * SHAKES)) {
                if (!near.hurtServer(level, damageSources().mobAttack(this), harm)) continue;
                Vec3 away = new Vec3(near.getX() - getX(), 0, near.getZ() - getZ());
                away = away.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize();
                near.push(away.x * 0.9, 0.55, away.z * 0.9);
                near.needsSync = true;
            }
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 0.2, getZ(), 50, SHAKES * 0.45, 0.1, SHAKES * 0.45, 0.01);
            level.sendParticles(ParticleTypes.LAVA, getX(), getY() + 0.2, getZ(), 24, SHAKES * 0.4, 0.1, SHAKES * 0.4, 0);
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 2, 0.5f);
            playSound(SoundEvents.ANVIL_LAND, 2, 0.4f);
            stampsIn = STAMPS;
            return;
        }
        if (foe == null || --stampsIn > 0) return;
        if (foe.distanceToSqr(this) > SHAKES * SHAKES) {
            stampsIn = 10;
            return;
        }
        entityData.set(LIFTING, true);
        liftedFor = LIFTS;
        getNavigation().stop();
        playSound(SoundEvents.RAVAGER_ATTACK, 3, 0.5f);
    }

    /** Left alone, he is whole again: baked, his cracks closed, and nothing of the glaze left. His vents are lit as soon as somebody is near. */
    private void rest(ServerLevel level) {
        rested = 0;
        entityData.set(PART, BAKED);
        entityData.set(SPREAD, 0);
        entityData.set(LIFTING, false);
        setHealth(getMaxHealth());
        slumped();
        named();
        runLeft = 0;
        lightsIn = RELIGHTS;
        stampsIn = STAMPS / 2;
        // He lights his vents the next time somebody is there to see it.
        lit = false;
        findsIn = 0;
        clearGlaze(level);
        bar.setProgress(1);
    }

    private void clearGlaze(ServerLevel level) {
        int far = reach() + 4;
        for (GlazeRun pool : level.getEntitiesOfClass(GlazeRun.class, new AABB(hall()).inflate(far, far, far))) pool.discard();
    }

    private void named() {
        bar.setName(Component.translatable("entity.clayfolk.kiln_king.part_" + part(), getDisplayName()));
    }

    /** Fire in his cracks, and smoke from him as he slumps. Only the player's own game draws them. */
    private void glow() {
        int part = part();
        if (part == BAKED) return;
        if (random.nextInt(part == OVERBAKED ? 2 : 5) == 0) {
            level().addParticle(ParticleTypes.FLAME, getRandomX(0.45), getY() + getBbHeight() * (0.2 + 0.6 * random.nextDouble()), getRandomZ(0.45), 0, 0.02, 0);
        }
        if (part == OVERBAKED && random.nextInt(3) == 0) {
            level().addParticle(ParticleTypes.LARGE_SMOKE, getRandomX(0.4), getY() + getBbHeight() * (0.7 + 0.3 * random.nextDouble()), getRandomZ(0.4), 0, 0.05, 0);
            level().addParticle(ParticleTypes.DRIPPING_LAVA, getRandomX(0.5), getY() + getBbHeight() * (0.3 + 0.4 * random.nextDouble()), getRandomZ(0.5), 0, 0, 0);
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, damage);
        // Fire is what he is made of.
        if (source.is(DamageTypeTags.IS_FIRE)) return false;
        Entity by = source.getEntity();
        // What comes from outside his hall does not reach him.
        if (by != null && !inHall(by)) return false;
        if (by instanceof LivingEntity who && foe(who) && (getTarget() == null || !getTarget().isAlive())) setTarget(who);
        if (part() == BAKED) {
            // Blows ring on him and do nothing.
            if (source.getDirectEntity() != null) playSound(SoundEvents.ANVIL_LAND, 0.5f, 0.4f);
            return false;
        }
        // Kept before the blow lands: it may be the one that breaks him.
        if (by instanceof ServerPlayer p) lastStruck = p.getUUID();
        boolean hit = super.hurtServer(level, source, damage);
        if (hit && isAlive() && part() == CRAZED && getHealth() <= getMaxHealth() * OVERBAKES) overbake(level);
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        bar.setProgress(0);
        if (!(level() instanceof ServerLevel level)) return;
        // His fire goes out.
        if (vents.isEmpty()) find(level);
        for (BlockPos at : vents) if (level.isLoaded(at)) VentBlock.putOut(level, at);
        clearGlaze(level);
        if (told) return;
        told = true;
        if (then != null) then.accept(this, lastStruck != null && level.getPlayerByUUID(lastStruck) instanceof ServerPlayer p ? p : null);
    }

    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        named();
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bar.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bar.removePlayer(player);
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void checkDespawn() {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("part", part());
        output.putBoolean("lit", lit);
        output.putBoolean("told", told);
        output.storeNullable("last_struck", UUIDUtil.CODEC, lastStruck);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        entityData.set(PART, Math.clamp(input.getIntOr("part", BAKED), BAKED, OVERBAKED));
        lit = input.getBooleanOr("lit", false);
        told = input.getBooleanOr("told", false);
        lastStruck = input.read("last_struck", UUIDUtil.CODEC).orElse(null);
        slumped();
        named();
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return part() == BAKED ? null : SoundEvents.BLAZE_BURN;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DECORATED_POT_INSERT_FAIL;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.DECORATED_POT_SHATTER.value();
    }

    @Override
    protected float getSoundVolume() {
        return 3;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.RAVAGER_STEP, 1, 0.4f);
    }
}
