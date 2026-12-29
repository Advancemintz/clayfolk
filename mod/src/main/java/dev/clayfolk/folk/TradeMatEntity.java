package dev.clayfolk.folk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** What is offered, what is wanted, and by whom. */
public final class TradeMatEntity extends BlockEntity {
    private ItemStack offer = ItemStack.EMPTY, want = ItemStack.EMPTY;
    private int city = -1;
    private boolean done;
    /** One in a stall of a town below. It is not rolled up after a while: the stall lays out something new. */
    private boolean lasting;

    public TradeMatEntity(BlockPos pos, BlockState state) {
        super(FolkContent.TRADE_MAT_ENTITY, pos, state);
    }

    public void lay(int city, ItemStack offer, ItemStack want) {
        this.city = city;
        this.offer = offer;
        this.want = want;
        done = false;
        lasting = false;
        changed();
        if (level != null) level.scheduleTick(worldPosition, getBlockState().getBlock(), TradeMatBlock.LASTS);
    }

    /** Laid out in a stall, to stay until the stall has something else. */
    public void stock(int city, ItemStack offer, ItemStack want) {
        this.city = city;
        this.offer = offer;
        this.want = want;
        done = false;
        lasting = true;
        changed();
    }

    public boolean lasting() {
        return lasting;
    }

    /** Shows the payment where the offer was. */
    void finish() {
        done = true;
        changed();
    }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }

    public ItemStack offer() {
        return offer;
    }

    public ItemStack want() {
        return want;
    }

    public int city() {
        return city;
    }

    public boolean done() {
        return done;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        out.store("offer", ItemStack.OPTIONAL_CODEC, offer);
        out.store("want", ItemStack.OPTIONAL_CODEC, want);
        out.putInt("city", city);
        out.putBoolean("done", done);
        out.putBoolean("lasting", lasting);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        offer = in.read("offer", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        want = in.read("want", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        city = in.getIntOr("city", -1);
        done = in.getBooleanOr("done", false);
        lasting = in.getBooleanOr("lasting", false);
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
