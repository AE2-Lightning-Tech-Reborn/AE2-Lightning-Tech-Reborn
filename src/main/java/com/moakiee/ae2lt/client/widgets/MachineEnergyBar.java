package com.moakiee.ae2lt.client.widgets;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.ITooltip;

/** Shared vertical energy bar widget backed by an AE2 style Blitter image. */
public class MachineEnergyBar extends AbstractWidget implements ITooltip {
    private final LongSupplier currentEnergy;
    private final LongSupplier maxEnergy;
    private final Blitter fill;
    private final String tooltipKey;
    private final BooleanSupplier visibleSupplier;

    public MachineEnergyBar(
            LongSupplier currentEnergy,
            LongSupplier maxEnergy,
            Blitter fill,
            String tooltipKey) {
        this(currentEnergy, maxEnergy, fill, tooltipKey, () -> true);
    }

    public MachineEnergyBar(
            LongSupplier currentEnergy,
            LongSupplier maxEnergy,
            Blitter fill,
            String tooltipKey,
            BooleanSupplier visibleSupplier) {
        super(0, 0, fill.getSrcWidth(), fill.getSrcHeight(), Component.empty());
        this.currentEnergy = currentEnergy;
        this.maxEnergy = maxEnergy;
        this.fill = fill.copy();
        this.tooltipKey = tooltipKey;
        this.visibleSupplier = visibleSupplier;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (!visibleSupplier.getAsBoolean()) {
            return;
        }
        fill.copy().opacity(0.2f).dest(getX(), getY(), width, height).blit(guiGraphics);

        long capacity = Math.max(1L, maxEnergy.getAsLong());
        long stored = Math.min(Math.max(0L, currentEnergy.getAsLong()), capacity);
        int filled = Mth.clamp((int) Math.round(height * (double) stored / (double) capacity), 0, height);
        if (filled <= 0) {
            return;
        }

        int srcY = fill.getSrcY() + height - filled;
        int destY = getY() + height - filled;
        fill.copy()
                .src(fill.getSrcX(), srcY, width, filled)
                .dest(getX(), destY, width, filled)
                .blit(guiGraphics);
    }

    @Override
    public List<Component> getTooltipMessage() {
        return List.of(Component.translatable(
                tooltipKey,
                currentEnergy.getAsLong(),
                maxEnergy.getAsLong()));
    }

    @Override
    public Rect2i getTooltipArea() {
        return new Rect2i(getX() - 2, getY() - 2, width + 4, height + 4);
    }

    @Override
    public boolean isTooltipAreaVisible() {
        return visibleSupplier.getAsBoolean();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
    }
}
