package dev.clayfolk.mini;

import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

/** Registers mini blocks, pieces and the chisel. */
public final class MiniContent {
    public static final DataComponentType<Piece> PIECE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("piece"),
            DataComponentType.<Piece>builder().persistent(Piece.CODEC).networkSynchronized(Piece.STREAM_CODEC).build());

    public static final Block MINI_BLOCK = Registry.register(BuiltInRegistries.BLOCK, id("mini_block"),
            new MiniBlock(BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK, id("mini_block")))
                    .strength(1).sound(BlockSoundSets.STONE).noOcclusion().dynamicShape()
                    .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p, box) -> false)
                    .pushReaction(PushReaction.IMMOVEABLE)));

    public static final BlockEntityType<MiniBlockEntity> MINI_BLOCK_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            id("mini_block"), new BlockEntityType<>(MiniBlockEntity::new, Set.of(MINI_BLOCK)));

    public static final Item PIECE_ITEM = item("piece", PieceItem::new, new Item.Properties().component(PIECE, PieceItem.DEFAULT));
    public static final Item CHISEL = item("chisel", ChiselItem::new, new Item.Properties().stacksTo(1));

    private MiniContent() {}

    public static void register() {
        AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> ChiselItem.hit(player, level, hand, pos));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.accept(CHISEL));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(out -> {
            for (Block b : new Block[] {Blocks.CLAY, Blocks.TERRACOTTA, Blocks.BRICKS, Blocks.COBBLESTONE, Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.DIRT, Blocks.GLASS}) {
                out.accept(PieceItem.stack(new Piece(b, Shape.CUBE), 1));
            }
        });
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("clayfolk", path);
    }

    private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
    }
}
