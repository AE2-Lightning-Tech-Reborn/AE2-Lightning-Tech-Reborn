package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.OverloadedPowerSupplyBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.logic.energy.OverloadedPowerSupplyLogic;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeMachineButtons;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Overloaded Power Supply GUI on LDLib's native menu; layout from {@code /screens/overloaded_power_supply.json}. */
public final class OverloadedPowerSupplyUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/overload_power_supply.png");

    private static final class ModeIcons {
        private static final IGuiTexture NORMAL = LdlibToolbarButton.glyph("overloaded_off");
        private static final IGuiTexture OVERLOAD = LdlibToolbarButton.glyph("overloaded_on");
    }

    private OverloadedPowerSupplyUi() {
    }

    public static ModularUI create(OverloadedPowerSupplyBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 166)
                .outlinedSlotHover()
                .style("/screens/overloaded_power_supply.json")
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var capacity = ui.syncLong(host::getBufferCapacity);
        var buffered = ui.syncLong(() -> host.getSupplyLogic().getBufferedEnergy());
        var connections = ui.syncInt(() -> host.getConnections().size());
        var mode = ui.syncInt(() -> host.getMode().ordinal());
        var tickets = ui.syncInt(() -> host.getSupplyLogic().getActiveTicketCount());
        var status = ui.syncInt(() -> host.getSupplyLogic().getLastStatus().ordinal());
        var lastTransfer = ui.syncLong(() -> host.getSupplyLogic().getLastTransferAmount());

        ui.slotAt("AE2LT_OVERLOADED_POWER_SUPPLY_CELL", 0, InternalInventoryHandler.of(host.getCellInventory()), 0,
                null);
        ui.playerInventory();

        NativeMachineButtons.frequency(ui, player, host);
        ui.toolbarButton(
                () -> overload(mode.get()) ? ModeIcons.OVERLOAD : ModeIcons.NORMAL, () -> false,
                backwards -> host.cycleMode(),
                () -> List.of(Component.translatable(overload(mode.get())
                        ? "ae2lt.gui.overloaded_power_supply.mode.overload"
                        : "ae2lt.gui.overloaded_power_supply.mode.normal")),
                () -> true);

        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                statusMessage(status.get(), lastTransfer.get()),
                Component.translatable(capacity.get() > 0L
                        ? "ae2lt.gui.overloaded_power_supply.cell_present"
                        : "ae2lt.gui.overloaded_power_supply.no_cell"),
                Component.translatable("ae2lt.gui.overloaded_power_supply.connections", connections.get()),
                Component.translatable("ae2lt.gui.overloaded_power_supply.tickets", tickets.get()),
                Component.translatable("ae2lt.gui.overloaded_power_supply.buffer",
                        Long.toString(buffered.get()), Long.toString(capacity.get())))));

        return ui.build();
    }

    private static boolean overload(int modeOrdinal) {
        var modes = OverloadedPowerSupplyBlockEntity.PowerMode.values();
        return modeOrdinal >= 0 && modeOrdinal < modes.length
                && modes[modeOrdinal] == OverloadedPowerSupplyBlockEntity.PowerMode.OVERLOAD;
    }

    private static Component statusMessage(int statusOrdinal, long lastTransferAmount) {
        var values = OverloadedPowerSupplyLogic.Status.values();
        var status = statusOrdinal >= 0 && statusOrdinal < values.length
                ? values[statusOrdinal] : OverloadedPowerSupplyLogic.Status.IDLE;
        return switch (status) {
            case APPFLUX_UNAVAILABLE ->
                    Component.translatable("ae2lt.gui.overloaded_power_supply.status.appflux_unavailable");
            case NO_CELL -> Component.translatable("ae2lt.gui.overloaded_power_supply.status.no_cell");
            case NO_GRID -> Component.translatable("ae2lt.gui.overloaded_power_supply.status.no_grid");
            case NO_CONNECTIONS -> Component.translatable("ae2lt.gui.overloaded_power_supply.status.no_connections");
            case NO_VALID_TARGETS ->
                    Component.translatable("ae2lt.gui.overloaded_power_supply.status.no_valid_targets");
            case NO_NETWORK_FE -> Component.translatable("ae2lt.gui.overloaded_power_supply.status.no_network_fe");
            case TARGET_UNSUPPORTED ->
                    Component.translatable("ae2lt.gui.overloaded_power_supply.status.target_unsupported");
            case TARGET_BLOCKED -> Component.translatable("ae2lt.gui.overloaded_power_supply.status.target_blocked");
            case ACTIVE -> Component.translatable("ae2lt.gui.overloaded_power_supply.status.active",
                    Long.toString(lastTransferAmount));
            case IDLE -> Component.translatable("ae2lt.gui.overloaded_power_supply.status.idle");
        };
    }
}
