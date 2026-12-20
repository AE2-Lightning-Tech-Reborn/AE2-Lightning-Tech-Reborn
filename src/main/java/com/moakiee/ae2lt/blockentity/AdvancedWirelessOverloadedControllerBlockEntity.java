package com.moakiee.ae2lt.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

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
    public void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        super.saveAdditional(output);
        tag.putBoolean(FE_TO_AE_ENABLED, feToAeEnabled);
    }

    @Override
    public void loadTag(net.minecraft.world.level.storage.ValueInput input) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        super.loadTag(input);
        feToAeEnabled = !tag.contains(FE_TO_AE_ENABLED) || tag.getBooleanOr(FE_TO_AE_ENABLED, true);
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
