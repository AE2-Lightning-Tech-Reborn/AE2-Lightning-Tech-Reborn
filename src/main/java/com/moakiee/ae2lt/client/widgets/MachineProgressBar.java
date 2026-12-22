package com.moakiee.ae2lt.client.widgets;

import java.util.function.DoubleSupplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import appeng.client.gui.style.Blitter;

/** Shared textured progress overlay widget supporting horizontal and staged split-vertical fills. */
public class MachineProgressBar extends AbstractWidget {
    private static final int STAGED_STEP_COUNT = 20;

    public enum FillMode {
        HORIZONTAL_CEIL,
        HORIZONTAL_ROUND,
        SPLIT_VERTICAL_STAGED
    }

    private final DoubleSupplier progressSupplier;
    private final Blitter overlay;
    private final FillMode fillMode;

    public MachineProgressBar(DoubleSupplier progressSupplier, Blitter overlay) {
        this(progressSupplier, overlay, FillMode.HORIZONTAL_CEIL);
    }

    public MachineProgressBar(DoubleSupplier progressSupplier, Blitter overlay, FillMode fillMode) {
        super(0, 0, overlay.getSrcWidth(), overlay.getSrcHeight(), Component.empty());
        this.progressSupplier = progressSupplier;
        this.overlay = overlay.copy();
        this.fillMode = fillMode;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        double progress = progressSupplier.getAsDouble();
        if (progress <= 0.0D) {
            return;
        }

        switch (fillMode) {
            case HORIZONTAL_CEIL -> renderHorizontal(guiGraphics, Mth.clamp((int) Math.ceil(width * progress), 0, width));
            case HORIZONTAL_ROUND -> renderHorizontal(guiGraphics, Mth.clamp((int) Math.round(width * progress), 0, width));
            case SPLIT_VERTICAL_STAGED -> renderSplitVertical(guiGraphics, progress);
        }
    }

    private void renderHorizontal(GuiGraphicsExtractor guiGraphics, int filled) {
        if (filled <= 0) {
            return;
        }
        overlay.copy()
                .src(overlay.getSrcX(), overlay.getSrcY(), filled, height)
                .dest(getX(), getY(), filled, height)
                .blit(guiGraphics);
    }

    private void renderSplitVertical(GuiGraphicsExtractor guiGraphics, double progress) {
        int stage = Mth.clamp((int) Math.ceil(progress * STAGED_STEP_COUNT), 1, STAGED_STEP_COUNT);
        int rows = Mth.clamp(Mth.ceil(height * stage / (float) STAGED_STEP_COUNT), 0, height);
        int topRows = rows / 2;
        int bottomRows = rows - topRows;

        if (topRows > 0) {
            overlay.copy()
                    .src(overlay.getSrcX(), overlay.getSrcY(), width, topRows)
                    .dest(getX(), getY(), width, topRows)
                    .blit(guiGraphics);
        }

        if (bottomRows > 0) {
            int srcY = overlay.getSrcY() + height - bottomRows;
            int destY = getY() + height - bottomRows;
            overlay.copy()
                    .src(overlay.getSrcX(), srcY, width, bottomRows)
                    .dest(getX(), destY, width, bottomRows)
                    .blit(guiGraphics);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean handled) {
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return false;
    }
}
