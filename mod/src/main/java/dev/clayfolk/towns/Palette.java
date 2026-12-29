package dev.clayfolk.towns;

import dev.clayfolk.city.Faction;
import dev.clayfolk.under.UnderContent;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/** What a town of the Soft is made of. The clay is the town's own choice, and the colour is its faction's. */
public record Palette(Faction faction, Block wall, Block roof, Block floor) {
    /** Front, then a quarter turn at a time, as {@link Plan.Cell#facing} counts. */
    static final Direction[] WAYS = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};

    public static Palette of(int faction, int style) {
        Faction f = Faction.of(faction);
        Block band = Blocks.DYED_TERRACOTTA.pick(f.dye), mud = block("mud_bricks");
        return switch (Math.floorMod(style, 4)) {
            case 0 -> new Palette(f, Blocks.CLAY, UnderContent.UMBER_BRICKS, mud);
            case 1 -> new Palette(f, UnderContent.UMBER, mud, block("packed_mud"));
            case 2 -> new Palette(f, UnderContent.STREAKED_CLAY, UnderContent.UMBER_BRICKS, mud);
            default -> new Palette(f, block("packed_mud"), band, mud);
        };
    }

    static Block block(String id) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id));
    }

    /** What streets are laid with. */
    public BlockState street() {
        return floor.defaultBlockState();
    }

    /** The block for a letter that is one plain block, or null for those that {@link Raise} has to put together. */
    BlockState plain(Plan.Cell c) {
        return switch (c.kind()) {
            case 'w' -> wall.defaultBlockState();
            case 'r' -> roof.defaultBlockState();
            case 'f' -> floor.defaultBlockState();
            case 'b' -> Blocks.DYED_TERRACOTTA.pick(faction.dye).defaultBlockState();
            case 'h' -> UnderContent.UMBER_BRICKS.defaultBlockState();
            case 'p' -> UnderContent.TAPROOT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
            case 'o' -> UnderContent.COILED_CLAY.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
            case Plan.SLAB -> block("mud_brick_slab").defaultBlockState();
            case Plan.LANTERN -> block("lantern").defaultBlockState();
            case Plan.POT -> block("decorated_pot").defaultBlockState();
            case Plan.CARPET -> Blocks.CARPET.pick(faction.dye).defaultBlockState();
            case Plan.MAT -> dev.clayfolk.folk.FolkContent.TRADE_MAT.defaultBlockState();
            case Plan.FIRE -> block("campfire").defaultBlockState().setValue(CampfireBlock.SIGNAL_FIRE, true);
            case Plan.LADDER -> block("ladder").defaultBlockState().setValue(LadderBlock.FACING, WAYS[c.facing() & 3]);
            case Plan.PANE -> {
                boolean alongX = (c.facing() & 1) == 0;
                yield Blocks.STAINED_GLASS_PANE.pick(faction.dye).defaultBlockState()
                        .setValue(CrossCollisionBlock.EAST, alongX).setValue(CrossCollisionBlock.WEST, alongX)
                        .setValue(CrossCollisionBlock.NORTH, !alongX).setValue(CrossCollisionBlock.SOUTH, !alongX);
            }
            default -> null;
        };
    }
}
