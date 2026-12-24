package com.moakiee.ae2lt.arc.client;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.widgets.IconButton;
import com.moakiee.ae2lt.arc.ArcProcessingConfig;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.FittingText;
import com.moakiee.ae2lt.client.gui.SideButtonBar;
import com.moakiee.ae2lt.client.widgets.IconActionButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared AE2-styled base screen for schedule-based arc devices
 * (Arc Sequencer, Programmable Arc Electrode, Arc Deflector).
 * Uses PNG atlas sprites, AE2 SideButtonBar, IconActionButton, and textured beat tiles with zero code-drawn panels.
 */
public abstract class ArcScheduleScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    protected static final int TILE_W = 20;
    protected static final int TILE_H = 20;
    protected static final int SPRITE_Y = 152;
    protected static final int SPRITE_OFF_U = 0;
    protected static final int SPRITE_OFF_HOVER_U = 24;
    protected static final int SPRITE_ON_U = 48;
    protected static final int SPRITE_ON_HOVER_U = 72;
    protected static final int SPRITE_DISABLED_U = 96;
    protected static final int SPRITE_EMPTY_U = 120;
    protected static final int SPRITE_CURSOR_U = 144;

    private final ResourceLocation texture;
    private SideButtonBar sideBar;
    private ScheduleModeSideButton modeSideBtn;
    private IconActionButton periodMinusBtn;
    private IconActionButton periodPlusBtn;
    private final List<StepTileButton> stepButtons = new ArrayList<>(ArcSchedule.MAX_DEVICE_PERIOD);

    protected ArcScheduleScreen(M menu, Inventory inv, Component title, ResourceLocation texture, int width, int height) {
        super(menu, inv, title);
        this.texture = texture;
        this.imageWidth = width;
        this.imageHeight = height;
    }

    protected abstract BlockPos getDevicePos();

    protected abstract ArcSchedule getSchedule();

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;

        this.sideBar = new SideButtonBar(x, y);
        this.modeSideBtn = addRenderableWidget(sideBar.add(new ScheduleModeSideButton()));

        this.periodMinusBtn = new IconActionButton(
                Icon.ARROW_LEFT,
                Component.translatable("gui.ae2lt.arc.schedule.period_dec"),
                btn -> {
                    ArcSchedule s = getSchedule();
                    sendConfig(ArcDeviceConfigPacket.Action.SET_PERIOD,
                            Math.max(ArcSchedule.MIN_DEVICE_PERIOD, s.period() - 1));
                });
        this.periodMinusBtn.setPosition(x + 99, y + 20);
        addRenderableWidget(this.periodMinusBtn);

        this.periodPlusBtn = new IconActionButton(
                Icon.ARROW_RIGHT,
                Component.translatable("gui.ae2lt.arc.schedule.period_inc"),
                btn -> {
                    ArcSchedule s = getSchedule();
                    sendConfig(ArcDeviceConfigPacket.Action.SET_PERIOD,
                            Math.min(ArcSchedule.MAX_DEVICE_PERIOD, s.period() + 1));
                });
        this.periodPlusBtn.setPosition(x + 161, y + 20);
        addRenderableWidget(this.periodPlusBtn);

        // 2 rows x 8 columns of AE2-styled 20x20 beat tiles inside the (8, 42, 180, 54) recessed tray
        stepButtons.clear();
        for (int i = 0; i < ArcSchedule.MAX_DEVICE_PERIOD; i++) {
            int col = i % 8;
            int row = i / 8;
            int bx = x + 11 + col * 22;
            int by = y + 48 + row * 24;
            stepButtons.add(addRenderableWidget(new StepTileButton(i, bx, by)));
        }

        initExtraWidgets();
        refreshWidgets();
    }

    protected void initExtraWidgets() {
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refreshWidgets();
    }

    protected void refreshWidgets() {
        ArcSchedule sched = getSchedule();
        boolean isCycle = sched.mode() != ArcSchedule.Mode.ALWAYS;
        if (periodMinusBtn != null) {
            periodMinusBtn.active = isCycle && sched.period() > ArcSchedule.MIN_DEVICE_PERIOD;
        }
        if (periodPlusBtn != null) {
            periodPlusBtn.active = isCycle && sched.period() < ArcSchedule.MAX_DEVICE_PERIOD;
        }
        for (int i = 0; i < stepButtons.size(); i++) {
            StepTileButton btn = stepButtons.get(i);
            btn.visible = true;
            btn.active = isCycle && i < sched.period();
        }
    }

    protected void sendConfig(ArcDeviceConfigPacket.Action action, int arg) {
        PacketDistributor.sendToServer(new ArcDeviceConfigPacket(getDevicePos(), action, arg));
    }

    protected long currentGlobalArcTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 0L;
        return mc.level.getGameTime() / ArcProcessingConfig.arcTickInterval();
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        gui.blit(texture, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        if (sideBar != null) {
            sideBar.renderBackground(gui);
        }
    }

    protected int centeredTextX(int boxX, int boxW, int textWidth) {
        // Minecraft font.width() includes a 1px trailing spacing after the last glyph.
        int inkWidth = Math.max(1, textWidth - 1);
        return boxX + (boxW - inkWidth) / 2;
    }

    protected Component scheduleTitle() {
        return title;
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
        int textColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
        gui.drawString(font, FittingText.fit(scheduleTitle().getString(), imageWidth - 16, font::width), 8, 6, textColor, false);

        ArcSchedule sched = getSchedule();
        boolean isCycle = sched.mode() != ArcSchedule.Mode.ALWAYS;
        Component modeLabel = Component.translatable(isCycle
                ? "gui.ae2lt.arc.schedule.mode_cycle"
                : "gui.ae2lt.arc.schedule.mode_always");
        gui.drawString(font, FittingText.fit(modeLabel.getString(), 78, font::width), 12, 26, textColor, false);

        Component periodLabel = Component.translatable("gui.ae2lt.arc.schedule.period", sched.period());
        gui.drawString(font, periodLabel, centeredTextX(118, 40, font.width(periodLabel)), 26, textColor, false);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        renderBackground(gui, mouseX, mouseY, partialTick);
        super.render(gui, mouseX, mouseY, partialTick);

        renderTooltip(gui, mouseX, mouseY);
        renderExtraTooltips(gui, mouseX, mouseY);
        if (modeSideBtn != null && modeSideBtn.isHovered()) {
            gui.renderComponentTooltip(font, modeSideBtn.getTooltipMessage(), mouseX, mouseY);
        } else if (periodMinusBtn != null && periodMinusBtn.isHovered()) {
            gui.renderComponentTooltip(font, periodMinusBtn.getTooltipMessage(), mouseX, mouseY);
        } else if (periodPlusBtn != null && periodPlusBtn.isHovered()) {
            gui.renderComponentTooltip(font, periodPlusBtn.getTooltipMessage(), mouseX, mouseY);
        }
    }

    protected void renderExtraTooltips(GuiGraphics gui, int mouseX, int mouseY) {
    }

    private final class ScheduleModeSideButton extends IconButton {
        ScheduleModeSideButton() {
            super(btn -> sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_SCHEDULE_MODE, 0));
        }

        @Override
        protected Icon getIcon() {
            return getSchedule().mode() == ArcSchedule.Mode.ALWAYS
                    ? Icon.REDSTONE_IGNORE
                    : Icon.REDSTONE_PULSE;
        }

        @Override
        public List<Component> getTooltipMessage() {
            boolean isCycle = getSchedule().mode() != ArcSchedule.Mode.ALWAYS;
            return List.of(
                    Component.translatable(isCycle
                            ? "gui.ae2lt.arc.schedule.mode_cycle"
                            : "gui.ae2lt.arc.schedule.mode_always")
            );
        }
    }

    private final class StepTileButton extends AbstractButton {
        private final int step;

        StepTileButton(int step, int x, int y) {
            super(x, y, TILE_W, TILE_H, Component.literal(String.valueOf(step)));
            this.step = step;
        }

        @Override
        public void onPress() {
            sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_STEP_BIT, step);
        }

        @Override
        protected void renderWidget(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
            ArcSchedule sched = getSchedule();
            if (step >= sched.period()) {
                gui.blit(texture, getX(), getY(), SPRITE_EMPTY_U, SPRITE_Y, TILE_W, TILE_H, 256, 256);
                return;
            }

            boolean enabled = sched.isStepEnabled(step);
            boolean pressed = active && isHovered();
            int yOffset = pressed ? 1 : 0;
            int u;
            if (!active) {
                u = SPRITE_DISABLED_U;
            } else if (enabled) {
                u = pressed ? SPRITE_ON_HOVER_U : SPRITE_ON_U;
            } else {
                u = pressed ? SPRITE_OFF_HOVER_U : SPRITE_OFF_U;
            }
            gui.blit(texture, getX(), getY() + yOffset, u, SPRITE_Y, TILE_W, TILE_H, 256, 256);

            // Overlay crisp AE2-styled live beat indicator synced with button press offset
            if (active && sched.mode() != ArcSchedule.Mode.ALWAYS && sched.period() > 0
                    && sched.currentStep(currentGlobalArcTick()) == step) {
                gui.blit(texture, getX(), getY() + yOffset, SPRITE_CURSOR_U, SPRITE_Y, TILE_W, TILE_H, 256, 256);
            }

            String label = String.valueOf(step);
            int color = !active ? 0xFF686D82
                    : (enabled ? 0xFF1A3A5C : AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR));
            gui.drawString(font, label, centeredTextX(getX(), TILE_W, font.width(label)),
                    getY() + 5 + yOffset, color, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narration) {
            defaultButtonNarrationText(narration);
        }
    }
}
