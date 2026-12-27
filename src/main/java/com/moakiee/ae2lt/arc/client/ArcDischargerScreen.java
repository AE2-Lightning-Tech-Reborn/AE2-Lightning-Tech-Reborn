package com.moakiee.ae2lt.arc.client;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.widgets.IconButton;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.menu.ArcDischargerMenu;
import com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.FittingText;
import com.moakiee.ae2lt.client.gui.SideButtonBar;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;

/**
 * AE2-styled diagnostic & redstone-mode configuration screen for ArcDischarger.
 * Backed entirely by textures/guis/arc_discharger.png and AE2's SideButtonBar + IconButton.
 */
public class ArcDischargerScreen extends AbstractContainerScreen<ArcDischargerMenu> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_discharger.png");

    private static final int BAR_X = 10;
    private static final int BAR_Y = 42;
    private static final int BAR_W = 156;
    private static final int BAR_H = 6;
    private static final int BAR_V_NORMAL = 120;
    private static final int BAR_V_SURGE = 130;
    private static final int BAR_V_SHORT = 140;

    private static final int LED_Y = 156;
    private static final int LED_GREEN_U = 0;
    private static final int LED_SURGE_U = 10;
    private static final int LED_RED_U = 20;
    private static final int LED_AMBER_U = 30;
    private static final int LED_GRAY_U = 40;

    private SideButtonBar sideBar;
    private RedstoneModeSideButton redstoneBtn;

    public ArcDischargerScreen(ArcDischargerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 160;
    }

    @Override
    protected void init() {
        super.init();
        this.sideBar = new SideButtonBar(leftPos, topPos);
        this.redstoneBtn = addRenderableWidget(sideBar.add(new RedstoneModeSideButton()));
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        // Extend the flat center of the readout well without stretching the frame or bar.
        gui.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, 56, 256, 256);
        gui.blit(TEXTURE, leftPos, topPos + 56, imageWidth, imageHeight - 68, 0, 56,
                imageWidth, 40, 256, 256);
        gui.blit(TEXTURE, leftPos, topPos + imageHeight - 12, 0, 96, imageWidth, 12, 256, 256);
        if (sideBar != null) {
            sideBar.renderBackground(gui);
        }

        ArcDischargerBlockEntity be = menu.getBlockEntity();
        if (be == null) {
            return;
        }

        // Status LED sprite inside the status well
        int ledU;
        if (be.isLastShorted()) {
            ledU = LED_RED_U;
        } else if (be.isLastPartialUnloaded()) {
            ledU = LED_AMBER_U;
        } else if (be.isInSurge()) {
            ledU = LED_SURGE_U;
        } else if (be.isArcActive()) {
            ledU = LED_GREEN_U;
        } else {
            ledU = LED_GRAY_U;
        }
        gui.blit(TEXTURE, leftPos + 12, topPos + 25, ledU, LED_Y, 8, 8, 256, 256);

        // Energy bar fill sprite
        int maxE = Math.max(1, be.getEffectiveMaxEnergy());
        int fillW = (int) ((long) BAR_W * Math.min(be.getEnergy(), maxE) / maxE);
        if (fillW > 0) {
            int barV = be.isLastShorted() ? BAR_V_SHORT : (be.isInSurge() ? BAR_V_SURGE : BAR_V_NORMAL);
            gui.blit(TEXTURE, leftPos + BAR_X, topPos + BAR_Y, 0, barV, fillW, BAR_H, 256, 256);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
        int textColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
        gui.drawString(font, FittingText.fit(title.getString(), 160, font::width), 8, 6, textColor, false);

        ArcDischargerBlockEntity be = menu.getBlockEntity();
        if (be == null) {
            return;
        }

        Component statusText;
        int statusColor = textColor;
        if (be.isLastShorted()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.shorted");
            statusColor = 0xFFB91C1C;
        } else if (be.isLastPartialUnloaded()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.unloaded");
            statusColor = 0xFFB45309;
        } else if (be.isInSurge()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.surge", be.getLastAge(), ArcConstants.SURGE_MAX_AGE);
            statusColor = 0xFF0369A1;
        } else if (be.isArcActive()) {
            statusText = Component.translatable("hud.ae2lt.arc.status.steady", be.getLastAge());
            statusColor = 0xFF15803D;
        } else {
            statusText = Component.translatable("hud.ae2lt.arc.status."
                    + be.getLastStatus().name().toLowerCase(Locale.ROOT),
                    be.getLastDetailRequired(), be.getLastDetailLimit());
        }
        gui.drawString(font, FittingText.fit(statusText.getString(), 140, font::width), 24, 25, statusColor, false);

        Component energyLine = be.getLastMatrixCount() > 0
                ? Component.translatable("gui.ae2lt.arc.discharger.energy_matrix",
                        be.getEnergy(), be.getEffectiveMaxEnergy(), be.getLastMatrixCount())
                : Component.translatable("gui.ae2lt.arc.discharger.energy",
                        be.getEnergy(), be.getEffectiveMaxEnergy());
        drawLine(gui, 59, energyLine, textColor);
        drawLine(gui, 72, Component.translatable("gui.ae2lt.arc.discharger.power",
                be.getEffectiveMaxPower(), be.getLastTickCost()), textColor);
        drawLine(gui, 85, Component.translatable("gui.ae2lt.arc.discharger.recharge",
                be.getLastRecharge(), be.getChargeRate()), textColor);
        drawLine(gui, 98, Component.translatable("gui.ae2lt.arc.discharger.fe_buffer", be.getFeBuffer()), textColor);
        drawLine(gui, 111, Component.translatable("gui.ae2lt.arc.discharger.credit", be.getLightningCredit()), textColor);
        drawLine(gui, 124, Component.translatable(be.isMeOnline()
                ? "gui.ae2lt.arc.discharger.online" : "gui.ae2lt.arc.discharger.offline"),
                be.isMeOnline() ? 0xFF166534 : 0xFF92400E);
        if (be.isMissingFe() || be.isMissingLightning()) {
            String key = be.isMissingFe() && be.isMissingLightning() ? "missing_both"
                    : be.isMissingFe() ? "missing_fe" : "missing_lightning";
            drawLine(gui, 137, Component.translatable("gui.ae2lt.arc.discharger." + key), 0xFF991B1B);
        } else if (be.getRedstoneMode() == ArcDischargerBlockEntity.RedstoneMode.SINGLE_PULSE) {
            drawLine(gui, 137, Component.translatable("gui.ae2lt.arc.discharger.pulse_hint",
                    be.getPulseRemainingTicks()), textColor);
        }
    }

    private void drawLine(GuiGraphics gui, int y, Component line, int color) {
        gui.drawString(font, FittingText.fit(line.getString(), 152, font::width), 12, y, color, false);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        renderBackground(gui, mouseX, mouseY, partialTick);
        super.render(gui, mouseX, mouseY, partialTick);
        renderTooltip(gui, mouseX, mouseY);
        if (redstoneBtn != null && redstoneBtn.isHovered()) {
            gui.renderComponentTooltip(font, redstoneBtn.getTooltipMessage(), mouseX, mouseY);
        }
    }

    private final class RedstoneModeSideButton extends IconButton {
        RedstoneModeSideButton() {
            super(btn -> PacketDistributor.sendToServer(new ArcDeviceConfigPacket(
                    menu.getBlockPos(), ArcDeviceConfigPacket.Action.CYCLE_REDSTONE_MODE, 0)));
        }

        @Override
        protected Icon getIcon() {
            ArcDischargerBlockEntity be = menu.getBlockEntity();
            if (be == null) {
                return Icon.REDSTONE_HIGH;
            }
            return switch (be.getRedstoneMode()) {
                case HIGH -> Icon.REDSTONE_HIGH;
                case LOW -> Icon.REDSTONE_LOW;
                case ALWAYS -> Icon.REDSTONE_IGNORE;
                case SINGLE_PULSE -> Icon.REDSTONE_PULSE;
            };
        }

        @Override
        public List<Component> getTooltipMessage() {
            ArcDischargerBlockEntity be = menu.getBlockEntity();
            ArcDischargerBlockEntity.RedstoneMode mode = be != null
                    ? be.getRedstoneMode() : ArcDischargerBlockEntity.RedstoneMode.HIGH;
            Component modeLabel = Component.translatable("gui.ae2lt.arc.redstone." + mode.getSerializedName());
            Component modeText = Component.translatable("gui.ae2lt.arc.discharger.redstone_btn", modeLabel);
            return mode == ArcDischargerBlockEntity.RedstoneMode.SINGLE_PULSE
                    ? List.of(modeText, Component.translatable("gui.ae2lt.arc.discharger.pulse_hint", be.getPulseRemainingTicks()))
                    : List.of(modeText);
        }
    }
}
