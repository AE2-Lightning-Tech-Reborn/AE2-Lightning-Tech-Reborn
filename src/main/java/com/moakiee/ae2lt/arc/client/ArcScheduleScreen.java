package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.ArcProcessingConfig;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Shared base screen for schedule-based arc devices (Sequencer, Programmable Electrode, Arc Deflector).
 * Renders mode toggle (ALWAYS / CYCLE), period +/- controls (2..16), and a 16-slot beat bar
 * with a live global Arc Tick cursor highlight.
 */
public abstract class ArcScheduleScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    private Button modeBtn;
    private Button periodMinusBtn;
    private Button periodPlusBtn;
    private final Button[] stepButtons = new Button[ArcSchedule.MAX_DEVICE_PERIOD];

    protected ArcScheduleScreen(M menu, Inventory inv, Component title, int width, int height) {
        super(menu, inv, title);
        this.imageWidth = width;
        this.imageHeight = height;
    }

    protected abstract BlockPos getDevicePos();

    protected abstract ArcSchedule getSchedule();

    protected abstract Component getFooterHint();

    protected int getExtraControlsY() {
        return topPos + 108;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos, y = topPos;

        modeBtn = addRenderableWidget(Button.builder(Component.empty(), b ->
                sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_SCHEDULE_MODE, 0))
                .bounds(x + 12, y + 30, 108, 20).build());

        periodMinusBtn = addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            ArcSchedule s = getSchedule();
            sendConfig(ArcDeviceConfigPacket.Action.SET_PERIOD, Math.max(ArcSchedule.MIN_DEVICE_PERIOD, s.period() - 1));
        }).bounds(x + 128, y + 30, 22, 20).build());

        periodPlusBtn = addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            ArcSchedule s = getSchedule();
            sendConfig(ArcDeviceConfigPacket.Action.SET_PERIOD, Math.min(ArcSchedule.MAX_DEVICE_PERIOD, s.period() + 1));
        }).bounds(x + 214, y + 30, 22, 20).build());

        // 2 rows of 8 step buttons (indices 0..15)
        for (int i = 0; i < ArcSchedule.MAX_DEVICE_PERIOD; i++) {
            final int step = i;
            int col = i % 8;
            int row = i / 8;
            int bx = x + 12 + col * 28;
            int by = y + 58 + row * 22;
            stepButtons[i] = addRenderableWidget(Button.builder(Component.literal(String.valueOf(i)), b ->
                    sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_STEP_BIT, step))
                    .bounds(bx, by, 25, 19).build());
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
        if (modeBtn != null) {
            modeBtn.setMessage(Component.translatable(isCycle
                    ? "gui.ae2lt.arc.schedule.mode_cycle"
                    : "gui.ae2lt.arc.schedule.mode_always"));
        }
        if (periodMinusBtn != null) periodMinusBtn.active = isCycle && sched.period() > ArcSchedule.MIN_DEVICE_PERIOD;
        if (periodPlusBtn != null) periodPlusBtn.active = isCycle && sched.period() < ArcSchedule.MAX_DEVICE_PERIOD;

        for (int i = 0; i < ArcSchedule.MAX_DEVICE_PERIOD; i++) {
            Button btn = stepButtons[i];
            if (btn == null) continue;
            boolean inRange = isCycle && i < sched.period();
            btn.visible = i < sched.period();
            btn.active = inRange;
            boolean enabled = sched.isStepEnabled(i);
            btn.setMessage(Component.literal(enabled ? ("[" + i + "]") : String.valueOf(i)));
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
        int x = leftPos, y = topPos;
        gui.fill(x, y, x + imageWidth, y + imageHeight, 0xEE0F172A);
        gui.renderOutline(x, y, imageWidth, imageHeight, 0xFF38BDF8);
        gui.fill(x + 1, y + 1, x + imageWidth - 1, y + 22, 0xFF1E293B);

        // Highlight active steps & live global arc-tick cursor behind step buttons
        ArcSchedule sched = getSchedule();
        if (sched.mode() != ArcSchedule.Mode.ALWAYS) {
            int curStep = sched.currentStep(currentGlobalArcTick());
            for (int i = 0; i < sched.period(); i++) {
                int col = i % 8;
                int row = i / 8;
                int bx = x + 11 + col * 28;
                int by = y + 57 + row * 22;
                if (sched.isStepEnabled(i)) {
                    gui.fill(bx, by, bx + 27, by + 21, 0x5538BDF8);
                }
                if (i == curStep) {
                    gui.renderOutline(bx - 1, by - 1, 29, 23, 0xFFFDE047);
                }
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
        gui.drawString(font, title, 10, 7, 0xFFE2E8F0, false);
        ArcSchedule sched = getSchedule();
        gui.drawString(font,
                Component.translatable("gui.ae2lt.arc.schedule.period", sched.period()),
                156, 36, 0xFFCBD5E1, false);
        Component footer = getFooterHint();
        if (footer != null) {
            gui.drawWordWrap(font, footer, 12, imageHeight - 28, imageWidth - 24, 0xFF94A3B8);
        }
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        renderTooltip(gui, mouseX, mouseY);
    }
}
