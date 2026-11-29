package com.moakiee.ae2lt.integration.jade;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.FirmamentConversionCoreBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

public class FirmamentConversionCoreJadeProvider implements IBlockComponentProvider {
    private static final Identifier UID =
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "firmament_conversion_core");
    private static final String TAG_INSIDE_STARSHIP = "InsideStarship";
    private static final String TAG_INACTIVE_CORE_OUTPUT = "InactiveCoreOutput";
    private static final String TAG_PROGRESS = "Progress";
    private static final String TAG_PROCESS_TIME = "ProcessTime";
    private static final String TAG_ADVANCED = "Advanced";
    private static final String TAG_BATCH_SIZE = "BatchSize";
    private static final String TAG_INPUT_LIMIT = "InputLimit";

    @Override
    public Identifier getUid() {
        return UID;
    }

    public static final class DataProvider implements IServerDataProvider<BlockAccessor> {
        @Override
        public Identifier getUid() {
            return UID;
        }

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof FirmamentConversionCoreBlockEntity core) {
                data.putBoolean(TAG_INSIDE_STARSHIP, core.isInsideFirmamentStarship());
                data.putBoolean(TAG_INACTIVE_CORE_OUTPUT, core.hasInactiveSpiritCoreOutput());
                data.putInt(TAG_PROGRESS, core.getProgress());
                data.putInt(TAG_PROCESS_TIME, core.getProcessTime());
                data.putBoolean(TAG_ADVANCED, core.isAdvanced());
                data.putInt(TAG_BATCH_SIZE, core.getBatchSize());
                data.putInt(TAG_INPUT_LIMIT, core.getInventory().getSlotLimit(0));
            }
        }
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (!accessor.getBlockState().is(ModBlocks.FIRMAMENT_CONVERSION_CORE.get())) {
            return;
        }

        CompoundTag data = accessor.getServerData();
        if (data.contains(TAG_INSIDE_STARSHIP) && !data.getBooleanOr(TAG_INSIDE_STARSHIP, false)) {
            tooltip.add(Component.translatable("jade.ae2lt.firmament_conversion_core.invalid_structure"));
            return;
        }

        if (data.getBooleanOr(TAG_INACTIVE_CORE_OUTPUT, false)) {
            tooltip.add(Component.translatable("jade.ae2lt.firmament_conversion_core.inactive_core_output"));
        }
        tooltip.add(Component.translatable(data.getBooleanOr(TAG_ADVANCED, false)
                ? "jade.ae2lt.firmament_conversion_core.advanced"
                : "jade.ae2lt.firmament_conversion_core.upgrade_hint"));
        tooltip.add(Component.translatable("jade.ae2lt.firmament_conversion_core.capacity",
                data.getIntOr(TAG_INPUT_LIMIT, 0), 64));
        tooltip.add(Component.translatable("jade.ae2lt.firmament_conversion_core.batch",
                data.getIntOr(TAG_BATCH_SIZE, 1)));

        int processTime = data.getIntOr(TAG_PROCESS_TIME, 0);
        if (processTime <= 0) {
            tooltip.add(Component.translatable("jade.ae2lt.firmament_conversion_core.idle"));
            return;
        }

        int progress = data.getIntOr(TAG_PROGRESS, 0);
        int percent = Math.min(100, progress * 100 / processTime);
        tooltip.add(Component.translatable("jade.ae2lt.firmament_conversion_core.progress", percent));
    }
}
