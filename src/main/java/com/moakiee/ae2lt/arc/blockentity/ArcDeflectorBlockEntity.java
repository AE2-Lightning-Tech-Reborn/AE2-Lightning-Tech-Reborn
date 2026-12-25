package com.moakiee.ae2lt.arc.blockentity;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class ArcDeflectorBlockEntity extends BlockEntity implements MenuProvider {
    private ArcPrismKind mirror = ArcPrismKind.SLASH;
    private ArcSchedule schedule = ArcSchedule.always();

    public ArcDeflectorBlockEntity(BlockPos pos, BlockState state) {
        super(ArcRegistration.ARC_DEFLECTOR_BE.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        ArcTopologyHooks.notifyDeflectorPresence(level, worldPosition, true);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        ArcTopologyHooks.notifyDeflectorPresence(level, worldPosition, false);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        ArcTopologyHooks.notifyDeflectorPresence(level, worldPosition, false);
    }

    public ArcSchedule getSchedule() {
        return schedule;
    }

    public void setSchedule(ArcSchedule schedule) {
        if (schedule == null) return;
        ArcSchedule.Mode safeMode = schedule.mode() == ArcSchedule.Mode.ALWAYS ? ArcSchedule.Mode.ALWAYS : ArcSchedule.Mode.CYCLE;
        int safePeriod = Math.max(ArcSchedule.MIN_DEVICE_PERIOD, Math.min(ArcSchedule.MAX_DEVICE_PERIOD, schedule.period()));
        int safeMask = schedule.bitMask() & ((1 << safePeriod) - 1);
        this.schedule = new ArcSchedule(safeMode, safePeriod, safeMask, 0L);
        setChanged();
        syncToClient();
    }

    public ArcPrismKind getMirror() {
        return mirror;
    }

    public @Nullable ArcPrismKind activeMirror(long arcTick) {
        return schedule.isActive(arcTick) ? mirror : null;
    }

    public ArcPrismKind cycleMirror() {
        mirror = mirror.next();
        setChanged();
        syncToClient();
        return mirror;
    }

    public void syncToClient() {
        if (level != null && !level.isClientSide()) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        tag.putString("Mirror", mirror.getSerializedName());
        tag.putString("ScheduleMode", schedule.mode().getSerializedName());
        tag.putInt("Period", schedule.period());
        tag.putInt("BitMask", schedule.bitMask());
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        super.loadAdditional(input);
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        mirror = ArcPrismKind.SLASH;
        String mirrorName = tag.getStringOr("Mirror", "");
        for (ArcPrismKind kind : ArcPrismKind.VALUES) {
            if (kind.getSerializedName().equals(mirrorName)) {
                mirror = kind;
                break;
            }
        }
        ArcSchedule.Mode mode = "cycle".equals(tag.getStringOr("ScheduleMode", "")) ? ArcSchedule.Mode.CYCLE : ArcSchedule.Mode.ALWAYS;
        int period = tag.contains("Period") ? Math.max(ArcSchedule.MIN_DEVICE_PERIOD, Math.min(ArcSchedule.MAX_DEVICE_PERIOD, tag.getIntOr("Period", 8))) : 8;
        int mask = tag.contains("BitMask") ? tag.getIntOr("BitMask", 0xFF) : 0xFF;
        schedule = new ArcSchedule(mode, period, mask & ((1 << period) - 1), 0L);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.ae2lt.arc_deflector");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return ArcRegistration.createDeflectorMenu(containerId, playerInventory, this);
    }
}
