package com.moakiee.ae2lt.arc.block;

import net.minecraft.world.level.material.PushReaction;

/**
 * Scorched detuned waste block (permanent insulator).
 * Blocks arcs and stalls automation lines, but can be mined or annihilated and annealed 100% back into its original blank.
 */
public class ArcScorchedBlock extends ArcTopologyBlock {
    public ArcScorchedBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.PUSH_PULL));
    }
}
