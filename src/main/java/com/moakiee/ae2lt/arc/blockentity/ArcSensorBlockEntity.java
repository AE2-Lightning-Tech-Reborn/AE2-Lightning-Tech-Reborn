package com.moakiee.ae2lt.arc.blockentity;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The reading is transient and never restored from chunk data. */
public final class ArcSensorBlockEntity extends BlockEntity {
    private int signal;

    public ArcSensorBlockEntity(BlockPos pos, BlockState state) {
        super(ArcRegistration.ARC_SENSOR_BE.get(), pos, state);
    }

    public int signal() {
        return signal;
    }

    public boolean setSignal(int value) {
        if (signal == value) return false;
        signal = value;
        return true;
    }

    private void clearReading() {
        if (setSignal(0) && level instanceof ServerLevel server) {
            WorldArcTickManager.forgetSensor(server, worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
        clearReading();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        clearReading();
        super.setRemoved();
    }
}
