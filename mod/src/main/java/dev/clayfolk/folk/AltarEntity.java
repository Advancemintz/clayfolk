package dev.clayfolk.folk;

import dev.clayfolk.city.Marvel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Whose altar it is, what a player has ordered there, and what lies on it. */
public final class AltarEntity extends BlockEntity {
    /** Blocks of clay, and of the rare thing, for one of what it makes. The city pays as much. */
    public static final int CLAY = 4, RARE = 4;
    /** Ticks until a player's is done. */
    public static final int TAKES = 24_000;

    private int city = -1;
    private Marvel kind = Marvel.BELL;
    /** The player who put something there, or null. */
    private UUID owner;
    private int clay, rare;
    /** Game time when theirs is done, or 0 before everything is there. */
    private long doneAt;
    /** What people see, as the clock is the server's. */
    private ItemStack shown = ItemStack.EMPTY;

    public AltarEntity(BlockPos pos, BlockState state) {
        super(FolkContent.ALTAR_ENTITY, pos, state);
    }

    public void set(int city, Marvel kind) {
        this.city = city;
        this.kind = kind;
        changed();
    }

    public int city() {
        return city;
    }

    public Marvel kind() {
        return kind;
    }

    public UUID owner() {
        return owner;
    }

    public int clay() {
        return clay;
    }

    public int rare() {
        return rare;
    }

    /** Everything is there, and it takes its time. */
    public boolean making() {
        return doneAt > 0;
    }

    /** Ticks left, or 0. */
    public long left(long now) {
        return Math.max(0, doneAt - now);
    }

    public ItemStack shown() {
        return shown;
    }

    /** Takes as much as is missing, and returns how much that was. */
    public int put(UUID player, ItemStack stack, long now) {
        if (making()) return 0;
        int n = 0;
        if (stack.is(Items.CLAY)) clay += n = Math.min(CLAY - clay, stack.getCount());
        else if (stack.is(kind.gift)) rare += n = Math.min(RARE - rare, stack.getCount());
        if (n == 0) return 0;
        owner = player;
        if (clay == CLAY && rare == RARE) doneAt = now + TAKES;
        changed();
        return n;
    }

    /** What a player would get back: the thing if it is done, or else what they put in. */
    public List<ItemStack> contents() {
        if (making() && level != null && left(level.getGameTime()) == 0) return List.of(new ItemStack(FolkContent.thing(kind)));
        List<ItemStack> out = new ArrayList<>();
        if (clay > 0) out.add(new ItemStack(Items.CLAY, clay));
        if (rare > 0) out.add(new ItemStack(kind.gift, rare));
        return out;
    }

    /** Hands all of it out. */
    public List<ItemStack> empty() {
        List<ItemStack> out = contents();
        owner = null;
        clay = rare = 0;
        doneAt = 0;
        changed();
        return out;
    }

    /** What the city has lying there. A player's own comes first. */
    public void show(boolean theirs) {
        ItemStack now = clay > 0 || rare > 0
                ? making() ? new ItemStack(FolkContent.thing(kind)) : new ItemStack(clay > 0 ? Items.CLAY : kind.gift)
                : theirs ? new ItemStack(FolkContent.thing(kind)) : ItemStack.EMPTY;
        if (ItemStack.matches(now, shown)) return;
        shown = now;
        changed();
    }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }

    /** For tests: as if it had been lying there all along. */
    public void hurry() {
        if (making()) doneAt = 1;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        out.putInt("city", city);
        out.putString("kind", kind.id());
        if (owner != null) out.putString("owner", owner.toString());
        out.putInt("clay", clay);
        out.putInt("rare", rare);
        out.putLong("done_at", doneAt);
        out.store("shown", ItemStack.OPTIONAL_CODEC, shown);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        city = in.getIntOr("city", -1);
        kind = Marvel.named(in.getStringOr("kind", "bell"));
        String who = in.getStringOr("owner", "");
        owner = who.isEmpty() ? null : UUID.fromString(who);
        clay = in.getIntOr("clay", 0);
        rare = in.getIntOr("rare", 0);
        doneAt = in.getLongOr("done_at", 0);
        shown = in.read("shown", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
