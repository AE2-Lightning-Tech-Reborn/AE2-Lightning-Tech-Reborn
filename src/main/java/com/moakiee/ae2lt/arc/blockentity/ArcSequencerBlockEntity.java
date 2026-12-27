package com.moakiee.ae2lt.arc.blockentity;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.block.ArcSequencerBlock;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/**
 * Arc Sequencer (stepped redstone emitter): follows the global Arc Tick clock,
 * outputs standard vanilla redstone on selected faces (6-bit mask) according to
 * an ALWAYS, CYCLE or CYCLE_PULSE (2..16 steps) schedule.
 */
public class ArcSequencerBlockEntity extends BlockEntity implements MenuProvider {
    public static final int ALL_FACES_MASK = 0b111111;

    private ArcSchedule schedule = ArcSchedule.cycle(6, 0b001111); // Default 6-step cycle (steps 0..3 ON, 4..5 OFF)
    private int outputFaceMask = ALL_FACES_MASK;
    private boolean currentOutputActive;

    public ArcSequencerBlockEntity(BlockPos pos, BlockState state) {
        super(ArcRegistration.ARC_SEQUENCER_BE.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            ArcTopologyHooks.notifySequencerLoaded(level, worldPosition);
            if (schedule.mode() == ArcSchedule.Mode.CYCLE_PULSE) {
                endPulse();
            }
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide()) {
            ArcTopologyHooks.notifySequencerUnloaded(level, worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && !level.isClientSide()) {
            ArcTopologyHooks.notifySequencerUnloaded(level, worldPosition);
        }
    }

    public ArcSchedule getSchedule() {
        return schedule;
    }

    public void setSchedule(ArcSchedule schedule) {
        if (schedule == null) return;
        ArcSchedule.Mode safeMode = ArcSchedule.Mode.sequencerMode(schedule.mode().getSerializedName());
        int safePeriod = Math.max(ArcSchedule.MIN_DEVICE_PERIOD, Math.min(ArcSchedule.MAX_DEVICE_PERIOD, schedule.period()));
        int safeMask = schedule.bitMask() & ((1 << safePeriod) - 1);
        boolean enteringPulse = safeMode == ArcSchedule.Mode.CYCLE_PULSE && this.schedule.mode() != safeMode;
        this.schedule = new ArcSchedule(safeMode, safePeriod, safeMask, 0L);
        if (enteringPulse) {
            setOutput(false);
        }
        setChanged();
        syncToClient();
    }

    public int getOutputFaceMask() {
        return outputFaceMask;
    }

    public boolean isFaceEnabled(Direction dir) {
        return ((outputFaceMask >>> dir.get3DDataValue()) & 1) != 0;
    }

    public void setOutputFaceMask(int mask) {
        int safe = mask & ALL_FACES_MASK;
        if (this.outputFaceMask != safe) {
            this.outputFaceMask = safe;
            setChanged();
            notifyNeighbors();
            syncToClient();
        }
    }

    public void toggleFace(Direction dir) {
        setOutputFaceMask(outputFaceMask ^ (1 << dir.get3DDataValue()));
    }

    public boolean isCurrentOutputActive() {
        return currentOutputActive;
    }

    /**
     * Called by WorldArcTickManager at each global Arc Tick boundary.
     * Updates BlockState ACTIVE and notifies redstone neighbors only when state changes.
     */
    public boolean advanceArcTick(long arcTick) {
        boolean next = schedule.isActive(arcTick);
        setOutput(next);
        return next && schedule.mode() == ArcSchedule.Mode.CYCLE_PULSE;
    }

    public void endPulse() {
        setOutput(false);
    }

    private void setOutput(boolean next) {
        if (next != currentOutputActive) {
            currentOutputActive = next;
            setChanged();
            if (level != null && !level.isClientSide()) {
                BlockState state = getBlockState();
                if (state.getValue(ArcSequencerBlock.ACTIVE) != next) {
                    level.setBlock(worldPosition, state.setValue(ArcSequencerBlock.ACTIVE, next), Block.UPDATE_ALL);
                }
                notifyNeighbors();
                syncToClient();
            }
        }
    }

    public void notifyNeighbors() {
        if (level != null && !level.isClientSide()) {
            Block block = getBlockState().getBlock();
            level.updateNeighborsAt(worldPosition, block);
            for (Direction dir : Direction.values()) {
                level.updateNeighborsAt(worldPosition.relative(dir), block);
            }
        }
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
        tag.putString("ScheduleMode", schedule.mode().getSerializedName());
        tag.putInt("Period", schedule.period());
        tag.putInt("BitMask", schedule.bitMask());
        tag.putInt("OutputFaceMask", outputFaceMask);
        tag.putBoolean("CurrentOutputActive", currentOutputActive);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        super.loadAdditional(input);
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        ArcSchedule.Mode mode = ArcSchedule.Mode.sequencerMode(tag.getStringOr("ScheduleMode", ""));
        int period = tag.contains("Period") ? Math.max(ArcSchedule.MIN_DEVICE_PERIOD, Math.min(ArcSchedule.MAX_DEVICE_PERIOD, tag.getIntOr("Period", 0))) : 6;
        int mask = tag.contains("BitMask") ? tag.getIntOr("BitMask", 0) : 0b001111;
        schedule = new ArcSchedule(mode, period, mask & ((1 << period) - 1), 0L);
        outputFaceMask = tag.contains("OutputFaceMask") ? (tag.getIntOr("OutputFaceMask", ALL_FACES_MASK) & ALL_FACES_MASK) : ALL_FACES_MASK;
        currentOutputActive = tag.getBooleanOr("CurrentOutputActive", false);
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
        return Component.translatable("block.ae2lt.arc_sequencer");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return ArcRegistration.createSequencerMenu(containerId, playerInventory, this);
    }
}
