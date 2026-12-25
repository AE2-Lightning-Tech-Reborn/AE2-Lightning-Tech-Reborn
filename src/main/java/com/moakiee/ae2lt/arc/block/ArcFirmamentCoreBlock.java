package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;

/**
 * T4 Firmament Arc Core formed block: acts as a phase-transformed 45-degree arc prism oriented by lock axis
 * (X -> '/', Z -> '\\', Y -> 'XU'). Mining always drops a plain orientation-less item via loot table.
 */
public class ArcFirmamentCoreBlock extends ArcTopologyBlock {
    public static final EnumProperty<ArcPrismKind> PRISM_KIND = ArcPrismBlock.PRISM_KIND;

    public ArcFirmamentCoreBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.PUSH_PULL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(PRISM_KIND, ArcPrismKind.SLASH));
    }

    @Override
    protected boolean affectsArcTopology(BlockState oldState, BlockState newState) {
        return oldState.getValue(PRISM_KIND) != newState.getValue(PRISM_KIND);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PRISM_KIND);
    }
}
