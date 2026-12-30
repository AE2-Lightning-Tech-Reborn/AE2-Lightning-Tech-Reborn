package com.moakiee.ae2lt.ui.machine;

import appeng.menu.interfaces.IProgressProvider;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.LightningCollectorBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.item.ElectroChimeCrystalItem;
import com.moakiee.ae2lt.machine.lightningcollector.LightningCollectorInventory;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeMachineButtons;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Lightning Collector GUI on LDLib's native menu; layout comes from {@code /screens/lightning_collector.json}. */
public final class LightningCollectorUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_collector.png");

    private LightningCollectorUi() {
    }

    public static ModularUI create(LightningCollectorBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 168)
                .style("/screens/lightning_collector.json")
                .outlinedSlotHover()
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var catalysis = ui.syncInt(host::getCatalysisValue);
        var perfect = ui.syncBoolean(
                () -> host.getInstalledCrystal().is(ModItems.PERFECT_ELECTRO_CHIME_CRYSTAL.get()));
        var highMin = ui.syncInt(() -> host.getPreview(com.moakiee.ae2lt.me.key.LightningKey.Tier.HIGH_VOLTAGE).min());
        var highMax = ui.syncInt(() -> host.getPreview(com.moakiee.ae2lt.me.key.LightningKey.Tier.HIGH_VOLTAGE).max());
        var extremeMin = ui.syncInt(
                () -> host.getPreview(com.moakiee.ae2lt.me.key.LightningKey.Tier.EXTREME_HIGH_VOLTAGE).min());
        var extremeMax = ui.syncInt(
                () -> host.getPreview(com.moakiee.ae2lt.me.key.LightningKey.Tier.EXTREME_HIGH_VOLTAGE).max());

        ui.slotAt("AE2LT_LIGHTNING_COLLECTOR_CRYSTAL", 0, host.getInventory(),
                LightningCollectorInventory.SLOT_CRYSTAL, Ae2ltSlotBackgrounds.ELECTRO_CHIME_CRYSTAL);
        ui.playerInventory();

        NativeMachineButtons.frequency(ui, player, host);

        int max = Math.max(1, ElectroChimeCrystalItem.getMaxCatalysis());
        IProgressProvider progress = new IProgressProvider() {
            @Override
            public int getCurrentProgress() {
                return perfect.get() ? max : catalysis.get();
            }

            @Override
            public int getMaxProgress() {
                return max;
            }
        };
        ui.gauge("progressBar", images -> MachineGauges.verticalFilledProgress(images.apply("progressBar"), progress,
                () -> List.of(Component.literal(progress.getCurrentProgress() * 100L
                        / Math.max(1, progress.getMaxProgress()) + "%"))));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                Component.translatable("gui.ae2lt.lightning_collector.high_output",
                        formatRange(highMin.get(), highMax.get())),
                Component.translatable("gui.ae2lt.lightning_collector.extreme_output.simple",
                        formatRange(extremeMin.get(), extremeMax.get())))));

        return ui.build();
    }

    private static String formatRange(int min, int max) {
        return min == max ? Integer.toString(min) : min + "~" + max;
    }
}
