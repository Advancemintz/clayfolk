package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** The animals clay people tame and ride, in the core's order. */
public enum Critter {
    CHICKEN(EntityTypes.CHICKEN, Items.WHEAT_SEEDS),
    RABBIT(EntityTypes.RABBIT, Items.CARROT),
    CAT(EntityTypes.CAT, Items.COD),
    FOX(EntityTypes.FOX, Items.SWEET_BERRIES),
    FROG(EntityTypes.FROG, Items.SLIME_BALL),
    SPIDER(EntityTypes.SPIDER, Items.ROTTEN_FLESH),
    BEE(EntityTypes.BEE, Items.POPPY),
    AXOLOTL(EntityTypes.AXOLOTL, Items.TROPICAL_FISH),
    SILVERFISH(EntityTypes.SILVERFISH, Items.COBBLESTONE);

    /** Marks those that belong to the clay people, so nothing takes them for wild ones. */
    private static final String TAG = "clayfolk_mount";

    final EntityType<? extends Mob> type;
    final Item bait;

    Critter(EntityType<? extends Mob> type, Item bait) {
        this.type = type;
        this.bait = bait;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Critter of(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }

    static List<Critter> all(JsonArray ids) {
        List<Critter> out = new ArrayList<>();
        for (JsonElement e : ids) out.add(of(e.getAsString()));
        return out;
    }

    /** What kind of mount this could be, or null. */
    static Critter of(Entity e) {
        for (Critter k : values()) if (e.getType() == k.type) return k;
        return null;
    }

    /** Monsters cannot stay in a peaceful world. */
    boolean monster() {
        return type.getCategory() == MobCategory.MONSTER;
    }

    /** Whether it gets its rider past a wall. These have {@code climbers} in the core's balance. */
    boolean crosses() {
        return this == FROG || this == SPIDER || this == BEE || this == SILVERFISH;
    }

    Component title() {
        return type.getDescription();
    }

    /** One of theirs, whether tame or being broken in. */
    static boolean kept(Entity e) {
        return e.entityTags().contains(TAG);
    }

    /** Anything that goes away with its rider. Older saves have chickens without a mark. */
    public static boolean mount(Entity e) {
        return e instanceof Chicken || kept(e);
    }

    /** Makes one that does only what it is told, and puts it in the world. Null if that did not work. */
    Mob spawn(ServerLevel level, Vec3 at, float turn) {
        Mob m = make(level);
        m.snapTo(at.x, at.y, at.z, turn, 0);
        // For the looks. Spiders would only bring a skeleton or a potion.
        if (!monster()) m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), EntitySpawnReason.EVENT, null);
        if (m instanceof AgeableMob a) a.setBaby(false);
        m.addTag(TAG);
        m.setPersistenceRequired();
        m.removeFreeWill();
        return level.addFreshEntity(m) ? m : null;
    }

    /** Frogs move as if they always swam, and then the last step after a path is never taken. On land they walk like others. */
    private static final class Hops extends SmoothSwimmingMoveControl {
        private final MoveControl land;

        Hops(Mob m) {
            super(m, 85, 10, 0.02f, 0.1f, true);
            land = new MoveControl(m);
        }

        @Override
        public void setWantedPosition(double x, double y, double z, double speed) {
            super.setWantedPosition(x, y, z, speed);
            land.setWantedPosition(x, y, z, speed);
        }

        @Override
        public void tick() {
            if (mob.isInWater()) super.tick();
            else land.tick();
        }
    }

    /** Not in the world yet. They are only saved under a rider who is saved. The core knows about the rest. */
    Mob make(ServerLevel level) {
        return switch (this) {
            case CHICKEN -> new Chicken(EntityTypes.CHICKEN, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
            case RABBIT -> new Rabbit(EntityTypes.RABBIT, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
            case CAT -> new Cat(EntityTypes.CAT, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
            case FOX -> new Fox(EntityTypes.FOX, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
            case FROG -> new Frog(EntityTypes.FROG, level) {
                {
                    moveControl = new Hops(this);
                }

                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
            case SPIDER -> new Spider(EntityTypes.SPIDER, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
            case BEE -> new Bee(EntityTypes.BEE, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
            case AXOLOTL -> new Axolotl(EntityTypes.AXOLOTL, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }

                /** They keep it wet, or it would dry up in the stable. */
                @Override
                protected void handleAirSupply(ServerLevel level, int before) {
                    setAirSupply(getMaxAirSupply());
                }
            };
            case SILVERFISH -> new Silverfish(EntityTypes.SILVERFISH, level) {
                @Override
                public boolean shouldBeSaved() {
                    return isVehicle() && super.shouldBeSaved();
                }
            };
        };
    }
}
