package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.Critter;
import dev.clayfolk.city.Faction;
import dev.clayfolk.city.Ground;
import dev.clayfolk.mini.MiniBlock;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A clay soldier. Most are only pictures: the client makes them from the
 * city's orders and calls {@link #puppet}. Real ones exist on the server for
 * anyone dealing with a player: scouts, envoys, war parties, strays and
 * companions.
 */
public final class SoldierMob extends PathfinderMob implements MiniBlock.Walker {
    public enum Role { STRAY, COMPANION, SCOUT, ENVOY, WARRIOR, ARCHER, GUARD, SHIELD, PIKE, FUSER,
        /** Somebody of a city who goes about their day, see {@link dev.clayfolk.city.Bodies}. */
        FOLK }

    private static final EntityDataAccessor<Integer> FACTION = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> BUBBLE = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.ITEM_STACK);

    public Role role = Role.STRAY;
    public int city = -1;
    /** Taken out of the simulation, so it must be given back or mourned. */
    public boolean counted;
    /** Shoots near, not at. */
    public boolean warning;
    /** Where a scout or envoy should stand, or a raider before the fight. */
    public Vec3 post;
    /** Part of a wall to beat on from there. */
    public BlockPos batter;
    /** In a siege: stays until it is over, and an archer does not back away. */
    public boolean holds;
    /** The faction that takes this one for a guest, or -1. */
    public int guestOf = -1;
    public UUID owner;
    /** Came out of a {@link PouchItem}, and goes back there. */
    boolean pouched;
    /** A volunteer waits to be picked up instead of jumping into a hand. */
    private boolean waiting;
    private boolean goingHome;
    private LivingEntity foe;
    private int leaveAt = -1;
    /** How near a companion has come on its way back, and when. After this long without getting nearer it is stuck. */
    private double closest = Double.MAX_VALUE;
    private int closerAt;
    private static final int STUCK = 160;
    private int nextBlow;
    /** Has champion's clay on. */
    private boolean champion;
    private static final double CHAMPION_BLOW = 6, CHAMPION_BIGGER = 1.35;
    private String name = "Pip";

    /** Which person of their city this is, as in {@link dev.clayfolk.city.Soldier#key}, for {@link Role#FOLK}. */
    private static final EntityDataAccessor<Long> PERSON = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> CITY = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.INT);
    /** For those who walk by {@link Feet} instead of the game's own way, or null. */
    private Feet feet;
    /** Ticks left to the game's own way of moving, after a blow or a fall. */
    private int loose;
    /** In a {@link Crowd}. */
    boolean crowded;
    /** The army they are in, or 0. Two of them fight on sight. */
    private int army;
    /** Someone there was no way to, and until when they are left alone. */
    private int unreachable = -1, forget;
    /** Around something that is in the way. */
    private final java.util.ArrayDeque<Vec3> detour = new java.util.ArrayDeque<>();
    private final double[] apart = new double[2];

    /** Client only: this one is a picture, moved from outside. */
    public boolean puppet;
    /** What a picture is shown doing, whether there is something in both its hands, and whether it is its turn to talk. */
    public dev.clayfolk.city.Scene.Act act = dev.clayfolk.city.Scene.Act.IDLE;
    public boolean carries, speaks;
    /** How far a picture has turned its head. */
    public float glance;

    public SoldierMob(EntityType<? extends SoldierMob> type, Level level) {
        super(type, level);
        name = Rider.nameFor(random.nextInt(1000));
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 4).add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.ATTACK_DAMAGE, 1).add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.FOLLOW_RANGE, 40)
                .add(Attributes.SAFE_FALL_DISTANCE, 12);
    }

    /** Sends out a real soldier. Null if there is no room. */
    public static SoldierMob send(ServerLevel level, Vec3 at, Role role, int faction, int city, boolean counted) {
        SoldierMob m = FolkContent.SOLDIER.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
        if (m == null) return null;
        m.snapTo(at.x, Ground.feet(level, at.x, at.z, at.y), at.z, level.getRandom().nextFloat() * 360, 0);
        m.role = role;
        m.city = city;
        m.counted = counted;
        m.setFaction(faction);
        m.equip();
        if (role != Role.STRAY) m.setPersistenceRequired();
        return level.addFreshEntity(m) ? m : null;
    }

    public static SoldierMob companion(ServerLevel level, Vec3 at, Rider rider, UUID owner) {
        SoldierMob m = send(level, at, Role.COMPANION, rider.faction(), rider.city(), false);
        if (m == null) throw new IllegalStateException("could not put " + rider.name() + " down");
        m.name = rider.name();
        m.owner = owner;
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(Rider.MAX_HEALTH);
        m.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(2);
        m.setHealth(Math.max(1, rider.health()));
        m.setCustomName(Component.literal(rider.name()));
        if (rider.champion()) m.crown();
        return m;
    }

    /** Much stronger, a head taller, and half as easy to hurt. */
    private void crown() {
        champion = true;
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(CHAMPION_BLOW);
        getAttribute(Attributes.SCALE).setBaseValue(CHAMPION_BIGGER);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.32);
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
    }

    /** One made by a player and set down to live its own life. */
    public static SoldierMob free(ServerLevel level, Vec3 at, Rider rider) {
        SoldierMob m = send(level, at, Role.STRAY, rider.faction(), -1, false);
        if (m == null) return null;
        m.name = rider.name();
        m.setHealth(Math.clamp(rider.health(), 1, m.getMaxHealth()));
        m.setPersistenceRequired();
        return m;
    }

    /** Someone brave steps forward and waits to be picked up. */
    public void volunteer(UUID player) {
        role = Role.COMPANION;
        owner = player;
        waiting = true;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(Rider.MAX_HEALTH);
        setHealth(Rider.MAX_HEALTH);
        setCustomName(Component.literal(name));
    }

    /** Takes up arms, or lays them down. */
    public void arm(boolean armed) {
        if (armed) equip();
        else for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) setItemSlot(slot, ItemStack.EMPTY);
    }

    private void equip() {
        ItemStack hand = switch (role) {
            case WARRIOR -> new ItemStack(getFaction() >= 0 && Faction.of(getFaction()).style() == Faction.Style.MUD ? Items.STICK : Items.STONE_SWORD);
            case ARCHER -> new ItemStack(Items.BOW);
            case GUARD -> new ItemStack(Items.WOODEN_SPEAR);
            case SHIELD -> new ItemStack(Items.WOODEN_SWORD);
            case PIKE -> new ItemStack(Items.STONE_SPEAR);
            case FUSER -> new ItemStack(Items.TNT);
            case SCOUT -> new ItemStack(Items.SPYGLASS);
            case COMPANION -> new ItemStack(Items.STICK);
            default -> ItemStack.EMPTY;
        };
        setItemSlot(EquipmentSlot.MAINHAND, hand);
        if (role == Role.SHIELD) {
            setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            setDropChance(EquipmentSlot.OFFHAND, 0);
        }
        if (role == Role.FUSER) setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CREEPER_HEAD));
        setDropChance(EquipmentSlot.MAINHAND, 0);
        setDropChance(EquipmentSlot.HEAD, 0);
    }

    public Rider rider() {
        return new Rider(name, getFaction(), city, Math.clamp(Math.round(getHealth()), 0, Rider.MAX_HEALTH), champion);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(FACTION, -1);
        data.define(BUBBLE, ItemStack.EMPTY);
        data.define(PERSON, -1L);
        data.define(CITY, -1);
    }

    /** -1 is unfired clay. */
    public int getFaction() {
        return entityData.get(FACTION);
    }

    public void setFaction(int f) {
        entityData.set(FACTION, f);
    }

    /** A picture held up over the head. */
    public ItemStack getBubble() {
        return entityData.get(BUBBLE);
    }

    public void setBubble(ItemStack stack) {
        entityData.set(BUBBLE, stack);
    }

    // ---- Walls ----

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WallPaths(this, level);
    }

    /** Their own people, players' companions, guests, and strays who come to join. */
    @Override
    public boolean welcome(int faction) {
        return getFaction() == faction || guestOf == faction || role == Role.COMPANION || role == Role.STRAY && !bold() && foe == null;
    }

    @Override
    public boolean giant() {
        return false;
    }

    // ---- Client pictures ----

    @Override
    public void tick() {
        if (puppet) {
            baseTick();
        } else if (level() instanceof ServerLevel level) {
            // All of it is only needed now and then by someone who just walks about.
            if (feet == null || !calm() || (tickCount + getId()) % WHOLE == 0) {
                super.tick();
                if (loose > 0 && onGround()) loose--;
            } else {
                customServerAiStep(level);
                if (feet != null && !isRemoved()) feet.step();
                if (damageCooldownTime > 0) damageCooldownTime--;
            }
        } else if (getRole() == Role.FOLK) {
            baseTick();
            calculateEntityAnimation(false);
            if (Float.isNaN(turned)) face(getYRot(), 0.5f);
            else face(turned, 0.4f);
        } else {
            super.tick();
        }
    }

    /** Every so many ticks someone on {@link Feet} notices water, fire and what they have in their hands. */
    private static final int WHOLE = 10;
    /** Client only: the way somebody looks who stands there, or NaN. */
    public float turned = Float.NaN;

    /** On both sides. */
    public Role getRole() {
        return person() >= 0 ? Role.FOLK : role;
    }

    public long person() {
        return entityData.get(PERSON);
    }

    public int personOf() {
        return entityData.get(CITY);
    }

    /** From now on they walk by the short rules for crowds. */
    public Feet feet() {
        if (feet == null) feet = new Feet(this);
        return feet;
    }

    /** Makes this a person of a city, who is there as long as somebody might see them and is never saved. */
    public void person(int city, long key) {
        this.city = city;
        role = Role.FOLK;
        entityData.set(PERSON, key);
        entityData.set(CITY, city);
        feet();
    }

    /** Joins a fight on this side. They look for enemies by themselves. */
    public void enlist(int army) {
        this.army = army;
        post = position(); // nobody loses the others for good
        feet();
        Crowd.of(level()).add(this);
    }

    boolean against(SoldierMob o) {
        return army != 0 && o.army != 0 && army != o.army;
    }

    boolean gaveUpOn(SoldierMob o) {
        return o.getId() == unreachable && tickCount < forget;
    }

    /** Left to the game's own way of moving for a moment. */
    void loose() {
        loose = 5;
    }

    /** Nothing has just happened to them that the short rules know nothing about. */
    private boolean calm() {
        Vec3 v = getDeltaMovement();
        return loose <= 0 && hurtTime <= 0 && getRemainingFireTicks() <= 0 && (isInWater() || v.y < 0.05 && v.x * v.x + v.z * v.z < 1e-3) && !isPassenger() && !isVehicle() && !isDeadOrDying()
                && getActiveEffects().isEmpty();
    }

    @Override
    public void travel(Vec3 input) {
        if (feet == null || level().isClientSide() || !calm()) {
            super.travel(input);
            return;
        }
        setDeltaMovement(Vec3.ZERO);
        feet.step();
    }

    @Override
    protected void pushEntities() {
        if (feet == null && getRole() != Role.FOLK) super.pushEntities();
    }

    @Override
    public boolean shouldBeSaved() {
        return role != Role.FOLK && super.shouldBeSaved();
    }

    /** Puts a picture in its place for this tick. */
    public void pose(double x, double y, double z, boolean face) {
        double dx = x - getX(), dz = z - getZ();
        if (face && dx * dx + dz * dz > 1e-5) face((float) Math.toDegrees(Math.atan2(-dx, dz)), 0.4f);
        setPos(x, y, z);
        calculateEntityAnimation(false);
    }

    /** Turns some of the way to look there. */
    public void face(float yaw, float share) {
        yBodyRot += net.minecraft.util.Mth.wrapDegrees(yaw - yBodyRot) * share;
        yHeadRot = yBodyRot;
        setYRot(yBodyRot);
    }

    @Override
    public boolean isPushable() {
        return !puppet && super.isPushable();
    }

    // ---- Life on the server ----

    public void goHome() {
        if (goingHome) return;
        goingHome = true;
        foe = null;
        setAggressive(false);
        setBubble(ItemStack.EMPTY);
        leaveAt = tickCount + 1200;
    }

    public boolean isGoingHome() {
        return goingHome;
    }

    public void fight(LivingEntity target) {
        foe = target;
        nextBlow = tickCount + 5;
        if (role == Role.COMPANION) leaveAt = tickCount + 200;
    }

    public boolean isFighting() {
        return foe != null && foe.isAlive();
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (role == Role.FUSER) {
            // A wet fuse does not burn, and nobody made of clay and gunpowder goes near a cat.
            if (isInWaterOrRain() || tickCount % 10 == 0 && !level.getEntitiesOfClass(net.minecraft.world.entity.animal.feline.Cat.class, getBoundingBox().inflate(3)).isEmpty()) {
                fizzle(level);
                return;
            }
        } else if (role != Role.FOLK && tickCount % 20 == 0) {
            boolean wet = level.isRainingAt(blockPosition().above());
            if (wet != getItemBySlot(EquipmentSlot.HEAD).is(FolkContent.LEAF_HAT)) {
                setItemSlot(EquipmentSlot.HEAD, wet ? new ItemStack(FolkContent.LEAF_HAT) : ItemStack.EMPTY);
            }
        }
        if (getVehicle() instanceof GolemMob g && !g.isFighting()) stopRiding();
        if (foe != null && (!foe.isAlive() || foe.level() != level || distanceToSqr(foe) > 60 * 60)) foe = null;
        if (army != 0) {
            fray(level);
            return;
        }
        switch (role) {
            case FOLK -> {} // see Bodies
            case STRAY -> stray(level);
            case COMPANION -> companion(level);
            default -> duty(level);
        }
    }

    private void duty(ServerLevel level) {
        BlockPos home = Clayfolk.cities().center(city);
        if (home == null) {
            // The city is gone, or this is a show fight that is over.
            if (foe != null) battle(level);
            else if (post != null) stand(level);
            else if (!holds && tickCount % 100 == 0) leave(level);
            return;
        }
        if (goingHome) {
            if (tickCount % 10 == 0) walk(Vec3.atBottomCenterOf(home), 1.1);
            boolean unseen = level.getNearestPlayer(this, 48) == null;
            if (home.closerToCenterThan(position(), 4.5) || unseen || tickCount > leaveAt) leave(level);
        } else if (foe != null) {
            battle(level);
        } else if (role == Role.GUARD) {
            patrol(home);
        } else if (post != null) {
            stand(level);
        } else if (tickCount % 20 == 0) {
            goHome();
        }
    }

    /** Goes to the post and waits there, or beats on whatever is in the way. */
    private void stand(ServerLevel level) {
        double left = distanceToSqr(post);
        if (left > 4 && tickCount % 10 == 0) {
            walk(post, 1.2);
        } else if (left > 4 && (left > 9 || !getNavigation().isDone())) {
            // On the way.
        } else if (left > 0.1) {
            // Paths end in the middle of a block, often the one before. The last blocks are on foot.
            getNavigation().stop();
            getMoveControl().setWantedPosition(post.x, post.y, post.z, 0.8);
        } else {
            getNavigation().stop();
        }
        if (batter != null) {
            getLookControl().setLookAt(Vec3.atCenterOf(batter));
            BlockState s = level.getBlockState(batter);
            if (left > 2.5 || tickCount < nextBlow || MiniBlock.part(s) == MiniBlock.Part.NONE) return;
            nextBlow = tickCount + 16 + random.nextInt(10);
            swingForAttack(InteractionHand.MAIN_HAND);
            level.playSound(null, batter, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.25f, 1.7f);
            level.sendParticles(ParticleTypes.CRIT, batter.getX() + 0.5, batter.getY() + 0.4, batter.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.05);
            return;
        }
        Player near = level.getNearestPlayer(this, 24);
        if (near != null) getLookControl().setLookAt(near);
    }

    private void walk(Vec3 to, double speed) {
        getNavigation().moveTo(to.x, to.y, to.z, speed);
    }

    private void patrol(BlockPos home) {
        if (tickCount % 40 != 0) return;
        double a = tickCount / 200.0 + city;
        walk(new Vec3(home.getX() + Math.cos(a) * 9, home.getY(), home.getZ() + Math.sin(a) * 9), 1);
    }

    /** Runs up and blows itself to pieces. Hurts people and giants who are not its own, and never a block. */
    public void blow(ServerLevel level) {
        level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.3, getZ(), 2, 0.2, 0.1, 0.2, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.3, getZ(), 12, 0.3, 0.2, 0.3, 0.02);
        level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.6f, 1.7f);
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.6))) {
            boolean soldier = near instanceof SoldierMob m && m.getFaction() != getFaction() && m.role != Role.FUSER, giant = near instanceof GolemMob g && g.city != city;
            if (!soldier && !giant && !(near instanceof Player)) continue;
            near.hurtServer(level, damageSources().explosion(this, this), giant ? 4 : near instanceof Player ? 2 : 1);
            near.knockback(0.5, getX() - near.getX(), getZ() - near.getZ(), damageSources().explosion(this, this), 1);
        }
        crumble(level, position());
        discard();
    }

    /** It came to nothing. */
    public void fizzle(ServerLevel level) {
        level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.5, getZ(), 8, 0.1, 0.1, 0.1, 0.01);
        level.playSound(null, blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.3f, 1.8f);
        crumble(level, position());
        discard();
    }

    private void battle(ServerLevel level) {
        setAggressive(true);
        getLookControl().setLookAt(foe, 30, 30);
        double d = distanceTo(foe);
        if (role == Role.ARCHER) {
            if (tickCount % 10 == 0) {
                // Or somewhere with nothing in between.
                if (d > 11 || !hasLineOfSight(foe)) getNavigation().moveTo(foe, 1.2);
                else if (d < 5 && !holds) walk(position().add(position().subtract(foe.position()).multiply(1, 0, 1).normalize().scale(4)), 1.2);
                else getNavigation().stop();
            }
            if (d < (getVehicle() instanceof GolemMob ? 24 : 16) && tickCount >= nextBlow && hasLineOfSight(foe)) {
                nextBlow = tickCount + 35 + random.nextInt(15);
                shoot(level);
            }
            return;
        }
        if (d < 2.5 && getNavigation().isDone()) {
            // Paths end a block short. The last step is on foot.
            getMoveControl().setWantedPosition(foe.getX(), foe.getY(), foe.getZ(), 1.35);
        } else if (tickCount % 5 == 0) {
            getNavigation().moveTo(foe, 1.35);
        }
        if (role == Role.FUSER) {
            if (d < 1 + foe.getBbWidth() / 2) blow(level);
            return;
        }
        // A pike reaches further. Whoever rides leans down past the animal, and so do those who fight a rider.
        double between = foe.getBbWidth() / 2 + (getVehicle() == null ? 0 : getVehicle().getBbWidth() / 2) + (foe.getVehicle() == null ? 0 : foe.getVehicle().getBbWidth() / 2);
        if (d < (role == Role.PIKE ? 1.1 : 0.7) + between && Math.abs(foe.getY() - getY()) < 1.5 && tickCount >= nextBlow) {
            nextBlow = tickCount + 20;
            swingForAttack(InteractionHand.MAIN_HAND);
            doHurtTarget(level, foe);
        }
    }

    /** Blocks a tick, for those who run at someone, and how far off an archer wants to be. */
    private static final double RUN = 0.17, FAR = 11, NEAR = 5, HEARD = 48;
    /** Ticks without getting any nearer before they look for a way around, and how long they leave someone alone they cannot get at. */
    private static final int BLOCKED = 25, LEAVE = 200;
    /** For how many ticks an archer gives way to those who come too near. */
    private static final int BACKS = 60;
    private int backed, arrows = 12;

    /** One of many in a fight: at the nearest enemy, whoever that is. Archers stay back and shoot. */
    private void fray(ServerLevel level) {
        Crowd crowd = Crowd.of(level);
        setAggressive(true);
        if (foe == null || (tickCount + getId()) % 10 == 0) {
            SoldierMob o = crowd.foe(this, HEARD);
            if (o != foe) detour.clear();
            foe = o;
        }
        crowd.apart(this, apart);
        if (apart[0] != 0 || apart[1] != 0) {
            double most = Math.max(1, Math.hypot(apart[0], apart[1]));
            feet.nudge(apart[0] / most * 0.07, apart[1] / most * 0.07);
        }
        if (foe == null) {
            if (post == null) feet.stop();
            else feet.to(post, RUN);
            return;
        }
        double d = distanceTo(foe), reach = (role == Role.PIKE ? 1.1 : 0.7) + foe.getBbWidth() / 2;
        boolean archer = role == Role.ARCHER && arrows > 0; // without any left they have to go nearer
        if (follow(RUN)) {
            if (d < reach) detour.clear();
        } else if (archer) {
            if ((tickCount + getId()) % 5 == 0) {
                if (d > FAR || !hasLineOfSight(foe)) feet.to(foe.position(), RUN);
                else if (d < NEAR && backed < BACKS) feet.to(position().add(position().subtract(foe.position()).multiply(1, 0, 1).normalize().scale(3)), RUN * 0.8);
                else feet.stop();
                // Nobody backs away for ever. After that they stand their ground, and hit back with whatever they hold.
                if (d < NEAR) backed = Math.min(backed + 5, BACKS);
                else if (d > FAR) backed = 0;
            }
        } else if (d > reach * 0.8 || Math.abs(foe.getY() - getY()) > 1) {
            feet.to(foe.position(), RUN);
        } else {
            feet.stop();
        }
        if (feet.stuck() > BLOCKED && detour.isEmpty() && crowd.search(level.getGameTime())) around();
        if (!feet.going()) {
            float yaw = (float) Math.toDegrees(Math.atan2(getX() - foe.getX(), foe.getZ() - getZ()));
            setYRot(yaw);
            setYHeadRot(yaw);
        }
        if (tickCount < nextBlow) return;
        if (archer && (d >= reach || backed < BACKS)) {
            if (d >= 16 || !hasLineOfSight(foe)) return;
            nextBlow = tickCount + 35 + random.nextInt(15);
            arrows--;
            shoot(level);
        } else if (d < reach && Math.abs(foe.getY() - getY()) < 1.5) {
            nextBlow = tickCount + 18 + random.nextInt(5);
            swingForAttack(InteractionHand.MAIN_HAND);
            doHurtTarget(level, foe);
        }
    }

    /** Looks for a way there that is not straight, with the game's own path finding. False if there is none. */
    public boolean detour(BlockPos to) {
        detour.clear();
        setOnGround(true);
        var way = getNavigation().createPath(to, 1);
        getNavigation().stop();
        feet.stop();
        if (way == null || !way.canReach()) return false;
        for (int i = 1; i < way.getNodeCount(); i++) detour.add(Vec3.atBottomCenterOf(way.getNodePos(i)));
        return true;
    }

    /** Goes on along the last {@link #detour}. False once it is over. */
    public boolean follow(double speed) {
        while (!detour.isEmpty() && Math.hypot(detour.peek().x - getX(), detour.peek().z - getZ()) < 0.35) detour.poll();
        if (feet.stuck() > BLOCKED) detour.clear();
        if (detour.isEmpty()) return false;
        feet.to(detour.peek(), speed);
        return true;
    }

    /** To the enemy some other way, or leaves that one alone for a while. */
    private void around() {
        if (!detour(foe.blockPosition())) {
            unreachable = foe.getId();
            forget = tickCount + LEAVE;
            foe = null;
        }
    }

    private void shoot(ServerLevel level) {
        double miss = warning ? 1.3 : 0;
        double side = random.nextBoolean() ? miss : -miss;
        double dx = foe.getX() - getX(), dz = foe.getZ() - getZ(), flat = Math.max(0.1, Math.hypot(dx, dz));
        double dy = warning ? foe.getY() - getEyeY() : foe.getY(0.6) - getEyeY();
        // An arrow drops with the square of the way. Down here they come close enough for that not to matter.
        double lift = army != 0 || getVehicle() instanceof GolemMob ? Math.max(flat * 0.12, flat * flat * 0.0143) : flat * 0.12;
        Vec3 aim = new Vec3(dx - dz / flat * side, dy + lift, dz + dx / flat * side);
        Projectile.spawnProjectile(new TinyArrow(level, this), level, new ItemStack(Items.ARROW), a -> a.shoot(aim.x, aim.y, aim.z, 1.1f, 3));
        swingForAttack(InteractionHand.MAIN_HAND);
        level.playSound(null, blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.35f, 1.9f);
    }

    /** Hops and waves back. */
    public void wave(ServerLevel level) {
        swingForAttack(InteractionHand.MAIN_HAND);
        if (onGround()) setDeltaMovement(getDeltaMovement().add(0, 0.3, 0));
        level.sendParticles(ParticleTypes.HEART, getX(), getY() + 0.7, getZ(), 1, 0.1, 0.1, 0.1, 0);
        level.playSound(null, blockPosition(), Voices.GREET, SoundSource.NEUTRAL, 1, 1);
    }

    /** Back into the simulation. */
    private void leave(ServerLevel level) {
        if (counted) Clayfolk.cities().join(city, 1);
        discard();
    }

    private void companion(ServerLevel level) {
        if (isFighting() && tickCount < leaveAt) {
            battle(level);
            return;
        }
        if (foe != null) {
            foe = null;
            closest = Double.MAX_VALUE;
        }
        Player to = owner == null ? null : level.getPlayerByUUID(owner);
        if (to == null) return;
        double d = distanceTo(to);
        getLookControl().setLookAt(to);
        if (d < closest - 1) {
            closest = d;
            closerAt = tickCount;
        }
        // Too far, or stuck: behind a wall, or down a hole.
        if ((d > 28 || !waiting && d > 1.6 && tickCount - closerAt > STUCK) && to.onGround()) {
            snapTo(to.getX(), to.getY(), to.getZ());
            closest = Double.MAX_VALUE;
        } else if (d > (waiting ? 2.5 : 1)) {
            if (tickCount % 10 == 0) getNavigation().moveTo(to, 1.45);
        } else {
            getNavigation().stop();
        }
        if (waiting && tickCount % 60 == 0) wave(level);
        if (!waiting && d < 1.6 && tickCount > 30 && to.isAlive()) hopInto(to);
    }

    private void hopInto(Player player) {
        if (pouched && PouchItem.back(player, rider())) {
            level().playSound(null, blockPosition(), SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 0.8f, 1.2f);
            discard();
            return;
        }
        ItemStack stack = CompanionItem.stack(rider());
        if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        else player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
        level().playSound(null, blockPosition(), Voices.GREET, SoundSource.PLAYERS, 1, 1);
        discard();
    }

    private void stray(ServerLevel level) {
        Cities cities = Clayfolk.cities();
        if (foe != null) {
            battle(level);
            return;
        }
        if (tickCount % 20 != 0) return;
        BlockPos camp = cities.nearestCamp(getX(), getZ(), 48);
        // Someone stained is for a camp of that colour, or starts one.
        if (camp != null && getFaction() >= 0 && cities.factionOf(cities.cityAt(camp)) != getFaction()) camp = null;
        if (camp != null) {
            if (camp.closerToCenterThan(position(), 3.5)) {
                cities.join(cities.cityAt(camp), 1);
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.4, getZ(), 5, 0.2, 0.2, 0.2, 0);
                discard();
            } else if (getFaction() < 0 && bold() && camp.closerToCenterThan(position(), cities.edge(camp))) {
                foe = cities.defend(level, camp, this, 1);
                if (foe == null) walk(Vec3.atBottomCenterOf(camp), 1);
            } else {
                walk(Vec3.atBottomCenterOf(camp), 1);
            }
            return;
        }
        boolean made = isPersistenceRequired(); // by a player, so not afraid of them
        Player giant = level.getNearestPlayer(this, 5);
        if (!made && giant != null && !Shrinking.small(giant) && !giant.isShiftKeyDown() && !giant.isSpectator()) {
            walk(position().add(position().subtract(giant.position()).multiply(1, 0, 1).normalize().scale(6)), 1.4);
            return;
        }
        var band = level.getEntitiesOfClass(SoldierMob.class, getBoundingBox().inflate(16, 6, 16), m -> m.role == Role.STRAY && m.isAlive());
        if (band.size() >= 4 && tickCount > 400 && tickCount % 200 == 0 || band.size() >= 4 && tickCount == 400) {
            if (cities.found(getX(), getZ(), band.size(), made, colour(band))) {
                if (made && colour(band) != null && level.getNearestPlayer(this, 24) instanceof ServerPlayer p) Found.mark(p, "colour");
                band.forEach(Entity::discard);
                return;
            }
            // Whoever made them should know why nothing is happening.
            if (made && level.getNearestPlayer(this, 24) instanceof ServerPlayer p) {
                p.sendOverlayMessage(Component.translatable("message.clayfolk.crowded"));
            }
        }
        if (random.nextInt(4) != 0 || !getNavigation().isDone()) return;
        SoldierMob friend = band.stream().filter(m -> m != this && m.getId() < getId()).findFirst().orElse(null);
        Vec3 around = friend != null && distanceTo(friend) > 4 ? friend.position() : position();
        int roam = made ? 3 : 6;
        walk(around.add(random.nextInt(roam * 2 + 1) - roam, 0, random.nextInt(roam * 2 + 1) - roam), 0.8);
    }

    /** The colour most of them have. Plain ones have no say, and if all are plain it is null, and anything can come of it. */
    static Faction colour(java.util.Collection<SoldierMob> band) {
        int[] votes = new int[Faction.values().length];
        for (SoldierMob m : band) if (m.getFaction() >= 0) votes[m.getFaction() % votes.length]++;
        int best = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        return votes[best] == 0 ? null : Faction.of(best);
    }

    /** About a third of strays would rather take than ask. */
    private boolean bold() {
        return Math.floorMod(getUUID().getLeastSignificantBits(), 100) < 30;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        boolean mine = role == Role.COMPANION && player.getUUID().equals(owner);
        if (held.isEmpty() && !Shrinking.small(player) && (mine || role == Role.STRAY)) {
            if (level() instanceof ServerLevel) {
                if (role == Role.STRAY) setHealth(Rider.MAX_HEALTH);
                player.setItemInHand(hand, CompanionItem.stack(role == Role.STRAY ? rider().withHealth(Rider.MAX_HEALTH) : rider()));
                playSound(SoundEvents.ITEM_PICKUP, 0.6f, 1.6f);
                discard();
            }
            return InteractionResult.SUCCESS;
        }
        if (held.isEmpty() && getRole() == Role.FOLK) {
            return player instanceof ServerPlayer p && !Clayfolk.cities().take(p, this) ? InteractionResult.PASS : InteractionResult.SUCCESS;
        }
        if (held.is(Items.CLAY_BALL) && player instanceof ServerPlayer p) {
            if (role == Role.COMPANION && getHealth() < getMaxHealth()) {
                heal(5);
            } else if (city >= 0) {
                Clayfolk.cities().gift(p, city, 16);
            } else {
                return InteractionResult.PASS;
            }
            held.consume(1, p);
            wave((ServerLevel) level());
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (source.getEntity() instanceof SoldierMob other && other.role != Role.STRAY && other.city == city && city >= 0) return false;
        if (source.getEntity() instanceof GolemMob g && g.city == city && city >= 0) return false;
        if (source.getEntity() instanceof SoldierMob other && army != 0 && other.army == army) return false;
        if (role == Role.COMPANION && source.getEntity() instanceof Player p && p.getUUID().equals(owner)) return false;
        if (role == Role.SHIELD && source.getEntity() != null && (source.getDirectEntity() instanceof TinyArrow || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) && random.nextInt(4) > 0) {
            level.playSound(null, blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.NEUTRAL, 0.4f, 1.8f);
            return false;
        }
        boolean hurt = super.hurtServer(level, source, champion ? damage / 2 : damage);
        if (hurt && isAlive() && source.getEntity() instanceof ServerPlayer p && city >= 0) Clayfolk.cities().deed(p, city, "punch", 1);
        if (hurt && role == Role.STRAY && source.getEntity() instanceof SoldierMob m) foe = m;
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level) {
            if (role == Role.FOLK) Clayfolk.cities().fell(this);
            else crumble(level, position());
            if (role == Role.COMPANION) {
                // Never lost for good: it needs new clay.
                var drop = spawnAtLocation(level, CompanionItem.stack(rider().withHealth(0)));
                if (drop != null) drop.setUnlimitedLifetime();
                discard();
                return;
            }
            if (source.getEntity() instanceof ServerPlayer p && city >= 0) Clayfolk.cities().deed(p, city, "kill", 1);
            dismount(level, true);
        }
        super.die(source);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel level) dismount(level, false);
        super.remove(reason);
    }

    /** The mount goes with its rider, or every lost patrol would leave one behind. One from a stable goes back there. */
    private void dismount(ServerLevel level, boolean fell) {
        if (!(getVehicle() instanceof net.minecraft.world.entity.Mob m) || !Critter.mount(m)) return;
        stopRiding();
        if (Clayfolk.cities().stabled(m)) return;
        if (fell) level.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 0.3, m.getZ(), 8, 0.2, 0.2, 0.2, 0.02);
        m.discard();
    }

    /** A puff of clay dust. */
    public static void crumble(ServerLevel level, Vec3 at) {
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.CLAY.defaultBlockState()),
                at.x, at.y + 0.25, at.z, 14, 0.1, 0.15, 0.1, 0.05);
        level.playSound(null, BlockPos.containing(at), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.NEUTRAL, 0.6f, 1.6f);
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        if (counted || role == Role.STRAY) spawnAtLocation(level, new ItemStack(Items.CLAY_BALL, 2));
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DECORATED_POT_SHATTER.value();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.DECORATED_POT_SHATTER.value();
    }

    /** Small things normally vanish at some 25 blocks. That is too soon to tell whose soldiers are coming. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 48 * 48 * getViewScale() * getViewScale();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return role == Role.STRAY;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putString("role", role.name());
        out.putInt("faction", getFaction());
        out.putInt("city", city);
        out.putBoolean("counted", counted);
        out.putBoolean("waiting", waiting);
        out.putBoolean("champion", champion);
        out.putBoolean("pouched", pouched);
        out.putString("folk_name", name);
        out.storeNullable("owner", UUIDUtil.CODEC, owner);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        try {
            role = Role.valueOf(in.getStringOr("role", "STRAY"));
        } catch (IllegalArgumentException e) {
            role = Role.STRAY;
        }
        setFaction(in.getIntOr("faction", -1));
        city = in.getIntOr("city", -1);
        counted = in.getBooleanOr("counted", false);
        waiting = in.getBooleanOr("waiting", false);
        // It was not saved up to 0.18.0, but how big they are was.
        champion = in.getBooleanOr("champion", role == Role.COMPANION && getAttributeBaseValue(Attributes.SCALE) > 1.2);
        pouched = in.getBooleanOr("pouched", false);
        name = in.getStringOr("folk_name", name);
        owner = in.read("owner", UUIDUtil.CODEC).orElse(null);
        // Whatever they were doing was forgotten, so they head back.
        if (role == Role.GUARD) goHome();
    }
}
