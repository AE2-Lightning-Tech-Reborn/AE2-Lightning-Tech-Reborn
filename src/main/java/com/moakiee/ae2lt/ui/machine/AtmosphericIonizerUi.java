package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.AtmosphericIonizerBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.item.WeatherCondensateItem;
import com.moakiee.ae2lt.machine.atmosphericionizer.AtmosphericIonizerInventory;
import com.moakiee.ae2lt.machine.atmosphericionizer.AtmosphericIonizerStatus;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeMachineButtons;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Atmospheric Ionizer GUI on LDLib's native menu; layout comes from {@code /screens/atmospheric_ionizer.json}. */
public final class AtmosphericIonizerUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_collector.png");

    private AtmosphericIonizerUi() {
    }

    public static ModularUI create(AtmosphericIonizerBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 168)
                .style("/screens/atmospheric_ionizer.json")
                .outlinedSlotHover()
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var consumed = ui.syncLong(host::getConsumedEnergy);
        var total = ui.syncLong(host::getTotalEnergy);
        var status = ui.syncInt(() -> host.getStatus().ordinal());
        var type = ui.syncInt(() -> {
            WeatherCondensateItem.Type selected = host.getSelectedType();
            return selected == null ? -1 : selected.ordinal();
        });

        ui.slotAt("AE2LT_ATMOSPHERIC_IONIZER_CONDENSATE", 0, host.getInventory(),
                AtmosphericIonizerInventory.SLOT_CONDENSATE, null);
        ui.playerInventory();

        NativeMachineButtons.frequency(ui, player, host);

        ui.gauge("energyBar", images -> MachineGauges.energyBar(images.apply("energyBar"),
                consumed::get, total::get, "ae2lt.gui.atmospheric_ionizer.energy.tooltip"));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> {
            WeatherCondensateItem.Type selected = type.get() < 0 ? null
                    : WeatherCondensateItem.Type.fromOrdinal(type.get());
            Component weatherName = selected == null
                    ? Component.translatable("ae2lt.gui.atmospheric_ionizer.target.none")
                    : selected.getWeatherName();
            double progress = total.get() <= 0L ? 0.0D
                    : Math.min(1.0D, (double) consumed.get() / (double) total.get());
            return List.of(
                    LightningStatusLines.title(),
                    Component.translatable("ae2lt.gui.atmospheric_ionizer.status.label",
                            Component.translatable(AtmosphericIonizerStatus.fromOrdinal(status.get()).translationKey())),
                    LightningStatusLines.progress(progress),
                    Component.translatable("ae2lt.gui.atmospheric_ionizer.target_weather", weatherName),
                    Component.translatable("ae2lt.gui.atmospheric_ionizer.energy_need",
                            selected == null ? 0L : selected.totalEnergy()));
        }));

        return ui.build();
    }
}
