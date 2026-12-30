package com.moakiee.ae2lt.ui.machine;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.FittingText;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibText;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** Native LDLib diagnostic and redstone-mode UI for {@link ArcDischargerBlockEntity}. */
public final class ArcDischargerUi {
    public static final int GUI_WIDTH = 176;
    public static final int GUI_HEIGHT = 160;
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_discharger.png");

    private ArcDischargerUi() {
    }

    public static ModularUI create(ArcDischargerBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT);
        ui.toolbarButton(
                () -> Client.redstoneIcon(host),
                () -> false,
                backwards -> host.setRedstoneMode(host.getRedstoneMode().next()),
                () -> Client.redstoneTooltip(host),
                () -> true).setId("redstoneMode");
        if (ui.isClient()) {
            Client.mount(ui, host);
        }
        return ui.build();
    }

    private static final class Client {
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

        private static IGuiTexture redstoneIcon(ArcDischargerBlockEntity host) {
            return LdlibAe2Icons.texture(switch (host.getRedstoneMode()) {
                case HIGH -> Icon.REDSTONE_HIGH;
                case LOW -> Icon.REDSTONE_LOW;
                case ALWAYS -> Icon.REDSTONE_IGNORE;
                case SINGLE_PULSE -> Icon.REDSTONE_PULSE;
            });
        }

        private static List<Component> redstoneTooltip(ArcDischargerBlockEntity host) {
            var mode = host.getRedstoneMode();
            Component modeLabel = Component.translatable("gui.ae2lt.arc.redstone." + mode.getSerializedName());
            Component modeText = Component.translatable("gui.ae2lt.arc.discharger.redstone_btn", modeLabel);
            return mode == ArcDischargerBlockEntity.RedstoneMode.SINGLE_PULSE
                    ? List.of(modeText, Component.translatable("gui.ae2lt.arc.discharger.pulse_hint",
                            host.getPulseRemainingTicks()))
                    : List.of(modeText);
        }

        private static void mount(MachineUiBuilder ui, ArcDischargerBlockEntity host) {
            Component title = host.getBlockState().getBlock().getName();
            var canvas = new UIElement().setAllowHitTest(false).style(s -> s.background(
                    (gui, mouseX, mouseY, x, y, w, h, ticks) -> draw(gui, (int) x, (int) y, title, host)));
            ui.place(canvas, 0, 0, GUI_WIDTH, GUI_HEIGHT);
        }

        private static void draw(GuiGraphics gui, int left, int top, Component title, ArcDischargerBlockEntity be) {
            // Extend the flat center of the readout well without stretching the frame or bar.
            gui.blit(TEXTURE, left, top, 0, 0, GUI_WIDTH, 56, 256, 256);
            gui.blit(TEXTURE, left, top + 56, GUI_WIDTH, GUI_HEIGHT - 68, 0, 56, GUI_WIDTH, 40, 256, 256);
            gui.blit(TEXTURE, left, top + GUI_HEIGHT - 12, 0, 96, GUI_WIDTH, 12, 256, 256);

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
            gui.blit(TEXTURE, left + 12, top + 25, ledU, LED_Y, 8, 8, 256, 256);

            int maxE = Math.max(1, be.getEffectiveMaxEnergy());
            int fillW = (int) ((long) BAR_W * Math.min(be.getEnergy(), maxE) / maxE);
            if (fillW > 0) {
                int barV = be.isLastShorted() ? BAR_V_SHORT : (be.isInSurge() ? BAR_V_SURGE : BAR_V_NORMAL);
                gui.blit(TEXTURE, left + BAR_X, top + BAR_Y, 0, barV, fillW, BAR_H, 256, 256);
            }

            var font = Minecraft.getInstance().font;
            int textColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            LdlibText.drawString(gui, font, FittingText.fit(title.getString(), 160, font::width),
                    left + 8, top + 6, textColor, false);

            Component statusText;
            int statusColor = textColor;
            if (be.isLastShorted()) {
                statusText = Component.translatable("hud.ae2lt.arc.status.shorted");
                statusColor = 0xFFB91C1C;
            } else if (be.isLastPartialUnloaded()) {
                statusText = Component.translatable("hud.ae2lt.arc.status.unloaded");
                statusColor = 0xFFB45309;
            } else if (be.isInSurge()) {
                statusText = Component.translatable("hud.ae2lt.arc.status.surge",
                        be.getLastAge(), ArcConstants.SURGE_MAX_AGE);
                statusColor = 0xFF0369A1;
            } else if (be.isArcActive()) {
                statusText = Component.translatable("hud.ae2lt.arc.status.steady", be.getLastAge());
                statusColor = 0xFF15803D;
            } else {
                statusText = Component.translatable("hud.ae2lt.arc.status."
                        + be.getLastStatus().name().toLowerCase(Locale.ROOT),
                        be.getLastDetailRequired(), be.getLastDetailLimit());
            }
            LdlibText.drawString(gui, font, FittingText.fit(statusText.getString(), 140, font::width),
                    left + 24, top + 25, statusColor, false);

            Component energyLine = be.getLastMatrixCount() > 0
                    ? Component.translatable("gui.ae2lt.arc.discharger.energy_matrix",
                            be.getEnergy(), be.getEffectiveMaxEnergy(), be.getLastMatrixCount())
                    : Component.translatable("gui.ae2lt.arc.discharger.energy",
                            be.getEnergy(), be.getEffectiveMaxEnergy());
            drawLine(gui, left, top + 59, energyLine, textColor);
            drawLine(gui, left, top + 72, Component.translatable("gui.ae2lt.arc.discharger.power",
                    be.getEffectiveMaxPower(), be.getLastTickCost()), textColor);
            drawLine(gui, left, top + 85, Component.translatable("gui.ae2lt.arc.discharger.recharge",
                    be.getLastRecharge(), be.getChargeRate()), textColor);
            drawLine(gui, left, top + 98, Component.translatable("gui.ae2lt.arc.discharger.fe_buffer",
                    be.getFeBuffer()), textColor);
            drawLine(gui, left, top + 111, Component.translatable("gui.ae2lt.arc.discharger.credit",
                    be.getLightningCredit()), textColor);
            drawLine(gui, left, top + 124, Component.translatable(be.isMeOnline()
                    ? "gui.ae2lt.arc.discharger.online" : "gui.ae2lt.arc.discharger.offline"),
                    be.isMeOnline() ? 0xFF166534 : 0xFF92400E);
            if (be.isMissingFe() || be.isMissingLightning()) {
                String key = be.isMissingFe() && be.isMissingLightning() ? "missing_both"
                        : be.isMissingFe() ? "missing_fe" : "missing_lightning";
                drawLine(gui, left, top + 137, Component.translatable("gui.ae2lt.arc.discharger." + key), 0xFF991B1B);
            } else if (be.getRedstoneMode() == ArcDischargerBlockEntity.RedstoneMode.SINGLE_PULSE) {
                drawLine(gui, left, top + 137, Component.translatable("gui.ae2lt.arc.discharger.pulse_hint",
                        be.getPulseRemainingTicks()), textColor);
            }
        }

        private static void drawLine(GuiGraphics gui, int left, int y, Component line, int color) {
            var font = Minecraft.getInstance().font;
            LdlibText.drawString(gui, font, FittingText.fit(line.getString(), 152, font::width),
                    left + 12, y, color, false);
        }
    }
}
