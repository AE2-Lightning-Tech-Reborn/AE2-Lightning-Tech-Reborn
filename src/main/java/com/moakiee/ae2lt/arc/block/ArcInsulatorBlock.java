package com.moakiee.ae2lt.arc.block;

import net.minecraft.world.level.material.PushReaction;

/**
 * Static arc insulator block (PushReaction.NORMAL so vanilla sticky pistons can push/pull it).
 */
public class ArcInsulatorBlock extends ArcTopologyBlock {
    public ArcInsulatorBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.NORMAL));
    }
}
