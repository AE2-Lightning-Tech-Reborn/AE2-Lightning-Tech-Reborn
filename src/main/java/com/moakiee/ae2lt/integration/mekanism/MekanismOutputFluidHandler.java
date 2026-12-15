package com.moakiee.ae2lt.integration.mekanism;

import java.util.function.Supplier;
import com.moakiee.ae2lt.util.OutputResourceHandler;
import appeng.api.storage.MEStorage;
import appeng.me.storage.ExternalStorageFacade;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.interfaces.ISideConfiguration;

/** Filters explicit product groups using the native proxy's physical container order. */
public final class MekanismOutputFluidHandler extends OutputResourceHandler<FluidResource> {
    private final Supplier<ConfigInfo> config;

    MekanismOutputFluidHandler(Supplier<? extends ResourceHandler<FluidResource>> delegate, Supplier<ConfigInfo> config) {
        super(delegate, FluidResource.EMPTY);
        this.config = config;
    }

    public static MEStorage restrict(BlockEntity blockEntity, Direction face, MEStorage fallback) {
        if (!(blockEntity instanceof ISideConfiguration configuration)
                || configuration.getConfig() == null
                || configuration.getConfig().getConfig(TransmissionType.FLUID) == null) return fallback;
        return ExternalStorageFacade.ofFluidHandler(new MekanismOutputFluidHandler(
                () -> {
                    var level = blockEntity.getLevel();
                    return level == null || blockEntity.isRemoved() ? null : level.getCapability(Capabilities.Fluid.BLOCK,
                            blockEntity.getBlockPos(), blockEntity.getBlockState(), blockEntity, face);
                },
                () -> configuration.getConfig().getConfig(TransmissionType.FLUID)));
    }

    @Override protected boolean isOutput(ResourceHandler<FluidResource> current, int index) {
        var slots = MekanismNativeContainers.view(current, mekanism.api.fluid.IFluidTank.class);
        var currentConfig = config.get();
        if (currentConfig == null || slots.size() != current.size()) return false;
        var container = slots.get(index);
        return MekanismOutputRoles.isProductTank(currentConfig, container);
    }

}
