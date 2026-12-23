package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.menu.ArcDischargerMenu;
import com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Clean, single-panel diagnostic & redstone-mode configuration screen for ArcDischarger.
 */
public class ArcDischargerScreen extends AbstractContainerScreen<ArcDischargerMenu> {
    private Button redstoneBtn;

    public ArcDischargerScreen(ArcDischargerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 228;
        this.imageHeight = 148;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;
        redstoneBtn = addRenderableWidget(Button.builder(Component.empty(), btn ->
                PacketDistributor.sendToServer(new ArcDeviceConfigPacket(
                        menu.getBlockPos(), ArcDeviceConfigPacket.Action.CYCLE_REDSTONE_MODE, 0)))
                .bounds(x + 12, y + 112, 204, 22)
                .build());
        refreshButtonLabel();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refreshButtonLabel();
    }

    private void refreshButtonLabel() {
        ArcDischargerBlockEntity be = menu.getBlockEntity();
        if (be == null || redstoneBtn == null) return;
        String key = "gui.ae2lt.arc.redstone." + be.getRedstoneMode().getSerializedName();
        redstoneBtn.setMessage(Component.translatable("gui.ae2lt.arc.discharger.redstone_btn", Component.translatable(key)));
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        gui.fill(x, y, x + imageWidth, y + imageHeight, 0xEE0F172A);
        gui.renderOutline(x, y, imageWidth, imageHeight, 0xFF38BDF8);
        gui.fill(x + 1, y + 1, x + imageWidth - 1, y + 22, 0xFF1E293B);

        ArcDischargerBlockEntity be = menu.getBlockEntity();
        if (be == null) return;

        // Energy bar
        int barX = x + 12, barY = y + 50, barW = 204, barH = 12;
        gui.fill(barX, barY, barX + barW, barY + barH, 0xFF020617);
        int maxE = Math.max(1, be.getEffectiveMaxEnergy());
        int fillW = (int) ((long) barW * Math.min(be.getEnergy(), maxE) / maxE);
        int barColor = be.isLastShorted() ? 0xFFEF4444 : (be.isInSurge() ? 0xFFF8FAFC : 0xFF38BDF8);
        gui.fill(barX, barY, barX + fillW, barY + barH, barColor);
        gui.renderOutline(barX, barY, barW, barH, 0xFF475569);
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
        gui.drawString(font, title, 10, 7, 0xFFE2E8F0, false);
        ArcDischargerBlockEntity be = menu.getBlockEntity();
        if (be == null) return;

        // Status & surge badge row
        Component statusText;
        int statusColor;
        if (be.isLastShorted()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.shorted");
            statusColor = 0xFFF87171;
        } else if (be.isLastPartialUnloaded()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.unloaded");
            statusColor = 0xFFFBBF24;
        } else if (be.isInSurge()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.surge", be.getLastAge(), ArcConstants.SURGE_MAX_AGE);
            statusColor = 0xFFFFFFFF;
        } else if (be.isArcActive()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.steady", be.getLastAge());
            statusColor = 0xFF7DD3FC;
        } else {
            statusText = Component.translatable("hud.ae2lt.arc.status."
                    + be.getLastStatus().name().toLowerCase(java.util.Locale.ROOT),
                    be.getLastDetailRequired(), be.getLastDetailLimit());
            statusColor = 0xFF94A3B8;
        }
        gui.drawString(font, statusText, 12, 30, statusColor, false);

        // Energy & power readout
        gui.drawString(font, Component.translatable("gui.ae2lt.arc.discharger.energy",
                be.getEnergy(), be.getEffectiveMaxEnergy(), be.getLastMatrixCount()), 12, 66, 0xFFCBD5E1, false);
        gui.drawString(font, Component.translatable("gui.ae2lt.arc.discharger.power",
                be.getEffectiveMaxPower(), be.getChargeRate(), be.getLastTickCost()), 12, 80, 0xFF94A3B8, false);
        if (be.getRedstoneMode() == ArcDischargerBlockEntity.RedstoneMode.SINGLE_PULSE) {
            gui.drawString(font, Component.translatable("gui.ae2lt.arc.discharger.pulse_hint",
                    be.getPulseRemainingTicks()), 12, 95, 0xFFFDE047, false);
        } else {
            gui.drawString(font, Component.translatable("gui.ae2lt.arc.discharger.fe_buffer",
                    be.getFeBuffer()), 12, 95, 0xFF64748B, false);
        }
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        renderTooltip(gui, mouseX, mouseY);
    }
}
