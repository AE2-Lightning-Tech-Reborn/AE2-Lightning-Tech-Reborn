package com.moakiee.ae2lt.integration.mekanism;

import java.util.function.Supplier;
import com.moakiee.ae2lt.util.OutputResourceHandler;
import appeng.api.storage.MEStorage;
import appeng.me.storage.ExternalStorageFacade;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;

/** Filters explicit product groups using the native proxy's physical container order. */
public final class MekanismOutputItemHandler extends OutputResourceHandler<ItemResource> {
    private final Supplier<ConfigInfo> config;

    MekanismOutputItemHandler(Supplier<? extends ResourceHandler<ItemResource>> delegate, Supplier<ConfigInfo> config) {
        super(delegate, ItemResource.EMPTY);
        this.config = config;
    }

    public static MEStorage restrict(BlockEntity blockEntity, Direction face, MEStorage fallback) {
        if (!(blockEntity instanceof ISideConfiguration configuration)
                || configuration.getConfig() == null
                || configuration.getConfig().getConfig(TransmissionType.ITEM) == null) return fallback;
        return ExternalStorageFacade.ofItemHandler(new MekanismOutputItemHandler(
                () -> {
                    var level = blockEntity.getLevel();
                    return level == null || blockEntity.isRemoved() ? null : level.getCapability(Capabilities.Item.BLOCK,
                            blockEntity.getBlockPos(), blockEntity.getBlockState(), blockEntity, face);
                },
                () -> configuration.getConfig().getConfig(TransmissionType.ITEM)));
    }

    @Override protected boolean isOutput(ResourceHandler<ItemResource> current, int index) {
        var slots = MekanismNativeContainers.view(current, IInventorySlot.class);
        var currentConfig = config.get();
        if (currentConfig == null || slots.size() != current.size()) return false;
        var container = slots.get(index);
        return contains(currentConfig, DataType.OUTPUT, container)
                || contains(currentConfig, DataType.OUTPUT_1, container)
                || contains(currentConfig, DataType.OUTPUT_2, container);
    }

    private static boolean contains(ConfigInfo config, DataType type, IInventorySlot slot) {
        return config.getSlotInfo(type) instanceof InventorySlotInfo info && info.hasSlot(slot);
    }
}
