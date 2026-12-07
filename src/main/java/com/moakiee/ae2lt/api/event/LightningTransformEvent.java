package com.moakiee.ae2lt.api.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import net.minecraftforge.eventbus.api.Event;

/** Fired on the Forge bus once per server lightning bolt before LT transforms dropped items. */
public final class LightningTransformEvent extends Event {
    private final ServerLevel level;
    private final LightningBolt lightning;

    public LightningTransformEvent(ServerLevel level, LightningBolt lightning) {
        this.level = level;
        this.lightning = lightning;
    }

    public ServerLevel level() {
        return level;
    }

    public LightningBolt lightning() {
        return lightning;
    }
}
