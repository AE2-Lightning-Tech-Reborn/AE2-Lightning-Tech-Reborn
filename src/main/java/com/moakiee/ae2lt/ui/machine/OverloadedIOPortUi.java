package com.moakiee.ae2lt.ui.machine;

import appeng.api.config.FullnessMode;
import appeng.api.config.OperationMode;
import appeng.api.config.RedstoneMode;
import appeng.api.config.Settings;
import appeng.api.inventories.ISegmentedInventory;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.localization.ButtonToolTips;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.blockentity.OverloadedIOPortBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibMachineButtons;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeSettings;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Overloaded IO Port GUI on LDLib's native menu; layout comes from {@code /screens/overloaded_io_port.json}. */
public final class OverloadedIOPortUi {
    // The style's "guis/io_port.png" has no namespace, so it is AE2's own IO port texture.
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath("ae2",
            "textures/guis/io_port.png");

    private OverloadedIOPortUi() {
    }

    public static ModularUI create(OverloadedIOPortBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 168)
                .outlinedSlotHover()
                .style("/screens/overloaded_io_port.json")
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var config = host.getConfigManager();
        var fullness = ui.syncInt(() -> config.getSetting(Settings.FULLNESS_MODE).ordinal());
        var operation = ui.syncInt(() -> config.getSetting(Settings.OPERATION_MODE).ordinal());
        var redstone = ui.syncInt(() -> config.getSetting(Settings.REDSTONE_CONTROLLED).ordinal());
        var status = ui.syncInt(() -> host.getStatus().ordinal());
        var transferCap = ui.syncLong(host::getTransferCap);
        var redstoneCard = ui.syncBoolean(() -> host.getUpgrades().isInstalled(AEItems.REDSTONE_CARD));

        // Decorations first: the frames and icons sit under the slots, as the AE2 screen drew them.
        ui.decorateImage("filterSlotFrame", 65, 52);
        ui.decorateImage("filterSlotFrame", 91, 52);
        ui.decorateItem(() -> AEItems.ITEM_CELL_1K.stack(), 58, 17);
        ui.decorateItem(() -> AEBlocks.DRIVE.stack(), 102, 17);

        // Cells in and out, the filter component and the matrices, then the upgrades.
        var cells = InternalInventoryHandler.of(host.getSubInventory(ISegmentedInventory.CELLS));
        for (int i = 0; i < 6; i++) {
            ui.slotAtIcon("MACHINE_INPUT", i, cells, i, "BACKGROUND_STORAGE_CELL");
        }
        for (int i = 0; i < 6; i++) {
            // Output cells are taken from, never placed into, as AE2's OutputSlot.
            ui.slotAtIcon("MACHINE_OUTPUT", i, cells, 6 + i, "BACKGROUND_STORAGE_CELL",
                    slot -> slot.setCanPlace(stack -> false));
        }
        ui.slotAt("AE2LT_OVERLOADED_IO_FILTER", 0, InternalInventoryHandler.of(host.getFilterInventory()), 0,
                Ae2ltSlotBackgrounds.FILTER_COMPONENT);
        ui.slotAt("AE2LT_OVERLOADED_IO_MATRIX", 0, InternalInventoryHandler.of(host.getMatrixInventory()), 0,
                Ae2ltSlotBackgrounds.LIGHTNING_COLLAPSE_MATRIX);
        var upgrades = host.getUpgrades();
        ui.upgrades(InternalInventoryHandler.of(upgrades), upgrades.size(),
                () -> LightningMachineUi.upgradeTooltip(host));
        ui.toolbox();
        ui.playerInventory();

        // Left column: fullness, and redstone while a redstone card is installed.
        ui.toolbarButton(() -> LdlibAe2Icons.texture(LdlibMachineButtons.fullnessIcon(
                        value(FullnessMode.values(), fullness.get()))), () -> false,
                backwards -> NativeSettings.cycle(config, Settings.FULLNESS_MODE, backwards),
                () -> List.of(ButtonToolTips.OperationMode.text(), LdlibMachineButtons.fullnessDescription(
                        value(FullnessMode.values(), fullness.get())).text()), () -> true);
        ui.toolbarButton(() -> LdlibAe2Icons.texture(LdlibMachineButtons.redstoneIcon(
                        value(RedstoneMode.values(), redstone.get()))), () -> false,
                backwards -> NativeSettings.cycle(config, Settings.REDSTONE_CONTROLLED, backwards),
                () -> List.of(ButtonToolTips.RedstoneMode.text(), LdlibMachineButtons.redstoneDescription(
                        value(RedstoneMode.values(), redstone.get())).text()), redstoneCard::get);
        ui.widgetButton("operationMode", () -> LdlibAe2Icons.texture(LdlibMachineButtons.transferDirectionIcon(
                        value(OperationMode.values(), operation.get()))), () -> false,
                backwards -> NativeSettings.cycle(config, Settings.OPERATION_MODE, backwards),
                () -> List.of(ButtonToolTips.TransferDirection.text(), LdlibMachineButtons
                        .transferDirectionDescription(value(OperationMode.values(), operation.get())).text()));

        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                Component.translatable("ae2lt.gui.status.label", Component.translatable(
                        "ae2lt.gui.overloaded_io_port.status." + value(OverloadedIOPortBlockEntity.Status.values(),
                                status.get()).name().toLowerCase(Locale.ROOT))),
                Component.translatable("ae2lt.gui.overloaded_io_port.cap",
                        String.format("%,d", transferCap.get())))));

        return ui.build();
    }

    private static <T> T value(T[] values, int ordinal) {
        return values[Math.max(0, Math.min(ordinal, values.length - 1))];
    }
}
