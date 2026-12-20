package com.moakiee.ae2lt.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import appeng.api.networking.IManagedGridNode;

import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModBlocks;

/**
 * Advanced Wireless Overloaded Controller: supports cross-dimension links and
 * unlimited per-receiver channel capacity (INF edge in max-flow).
 */
public class AdvancedWirelessOverloadedControllerBlockEntity extends WirelessOverloadedControllerBlockEntity {

    private static final String FE_TO_AE_ENABLED = "FeToAeEnabled";
    private boolean feToAeEnabled = true;

    public boolean isFeToAeEnabled() { return feToAeEnabled; }

    public void setFeToAeEnabled(boolean enabled) {
        if (feToAeEnabled == enabled) return;
        feToAeEnabled = enabled;
        setChanged();
    }

    @Override
    public void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putBoolean(FE_TO_AE_ENABLED, feToAeEnabled);
    }

    @Override
    public void loadTag(ValueInput input) {
        super.loadTag(input);
        feToAeEnabled = input.getBooleanOr(FE_TO_AE_ENABLED, true);
    }

    public AdvancedWirelessOverloadedControllerBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.ADVANCED_WIRELESS_OVERLOADED_CONTROLLER.get(), pos, blockState);
    }

    @Override
    public boolean isAdvanced() {
        return true;
    }

    @Override
    protected IManagedGridNode createMainNode() {
        return super.createMainNode()
                .setTagName("advanced_wireless_overloaded_controller")
                .setVisualRepresentation(ModBlocks.ADVANCED_WIRELESS_OVERLOADED_CONTROLLER.get());
    }

    @Override
    protected net.minecraft.world.item.Item getItemFromBlockEntity() {
        return ModBlocks.ADVANCED_WIRELESS_OVERLOADED_CONTROLLER.get().asItem();
    }

    public static void advancedWirelessServerTick(Level level, BlockPos pos, BlockState state,
                                                   AdvancedWirelessOverloadedControllerBlockEntity be) {
        OverloadedControllerBlockEntity.serverTick(level, pos, state, be);
    }
}
