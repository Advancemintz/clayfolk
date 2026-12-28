package dev.clayfolk.mini;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A block made of up to 64 quarter-size pieces. */
public final class MiniBlock extends BaseEntityBlock {
    /** Part of a road the clay people laid, which they may build over. Off as soon as a player changes it. */
    public static final BooleanProperty PATH = BooleanProperty.create("path");

    /** What a block does in a city wall. Off as soon as the city that built it is gone. */
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    /** What small outsiders bump into: too tall to jump, however low the wall looks. */
    private static final VoxelShape TALL = Block.box(0, 0, 0, 16, 24, 16);
    /** The same for giants, who take higher steps. */
    private static final VoxelShape TALLER = Block.box(0, 0, 0, 16, 32, 16);
    /** What is left of a gate for those it opens to. */
    private static final VoxelShape SILL = Block.box(0, 0, 0, 16, 2, 16);

    public enum Part implements StringRepresentable {
        NONE, WALL, GATE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Anyone who cares whose wall it is. */
    public interface Walker {
        /** Whether the gates of this faction open for them. */
        boolean welcome(int faction);

        /** Whether they could simply step over a wall. They do not: they use the gates, even at home. */
        boolean giant();
    }

    public MiniBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PATH, false).setValue(PART, Part.NONE));
    }

    public static Part part(BlockState s) {
        return s.getBlock() instanceof MiniBlock ? s.getValue(PART) : Part.NONE;
    }

    /** Whether the wall at a spot belongs to someone who would let {@code w} through. */
    public static boolean friend(BlockGetter level, BlockPos pos, Walker w) {
        return level.getBlockEntity(pos) instanceof MiniBlockEntity m && (m.guard() < 0 || w.welcome(m.guard()));
    }

    /** Whoever rides decides, or a cat would carry its rider over any fence. */
    private static Entity walker(Entity e) {
        return e == null || e instanceof Walker || !e.isVehicle() ? e : e.getFirstPassenger();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PATH, PART);
    }

    /** A player has changed it, so it is theirs now. */
    static void claim(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof MiniBlock)) return;
        BlockState own = s.setValue(PATH, false);
        if (own.getValue(PART) == Part.GATE) own = own.setValue(PART, Part.NONE); // it would only swing back
        if (own != s) level.setBlock(pos, own, Block.UPDATE_ALL);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MiniBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof MiniBlockEntity mini && !mini.grid().isEmpty()
                ? mini.grid().shape() : Shapes.block();
    }

    /** Walls stop clay folk who do not belong there, and gates let in those who do. Everyone else meets what they see. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Part part = state.getValue(PART);
        if (part != Part.NONE && context instanceof EntityCollisionContext e && walker(e.getEntity()) instanceof Walker w) {
            boolean friend = friend(level, pos, w);
            if (friend && part == Part.GATE) return level.getBlockState(pos.below()).getBlock() instanceof MiniBlock ? Shapes.empty() : SILL;
            if (w.giant()) return TALLER;
            if (!friend) return TALL;
        }
        return super.getCollisionShape(state, level, pos, context);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    /** Breaking the whole section returns every piece. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MiniBlockEntity mini
                ? stacks(mini.grid()) : List.of();
    }

    public static List<ItemStack> stacks(PieceGrid grid) {
        Map<Piece, Integer> counts = new LinkedHashMap<>();
        for (Piece p : grid.pieces()) counts.merge(p.loose(), 1, Integer::sum);
        List<ItemStack> out = new ArrayList<>();
        counts.forEach((piece, n) -> out.add(PieceItem.stack(piece, n)));
        return out;
    }

    @Override
    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return level.getBlockEntity(pos) instanceof MiniBlockEntity mini && !mini.grid().isEmpty()
                ? PieceItem.stack(mini.grid().pieces().getFirst(), 1) : ItemStack.EMPTY;
    }
}
