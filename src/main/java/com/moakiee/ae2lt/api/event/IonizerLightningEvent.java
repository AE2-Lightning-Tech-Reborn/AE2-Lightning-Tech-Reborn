package com.moakiee.ae2lt.api.event;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LightningBolt;
import net.minecraftforge.eventbus.api.Event;

/** Fired on the Forge bus before an ionizer adds its generated lightning to the world. */
public final class IonizerLightningEvent extends Event {
    private final LightningBolt lightning;
    private final BlockPos ionizerPos;

    public IonizerLightningEvent(LightningBolt lightning, BlockPos ionizerPos) {
        this.lightning = lightning;
        this.ionizerPos = ionizerPos.immutable();
    }

    public LightningBolt lightning() {
        return lightning;
    }

    public BlockPos ionizerPos() {
        return ionizerPos;
    }
}
