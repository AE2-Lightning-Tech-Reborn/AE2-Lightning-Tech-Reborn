package com.moakiee.ae2lt.client.machine;

import appeng.client.gui.style.FluidBlitter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.fluids.FluidStack;

public final class TankFluidRenderer {
    private static final int TILE = 16;

    private TankFluidRenderer() {}

    public static void draw(GuiGraphicsExtractor graphics, FluidStack stack, int capacity, int x, int y,
                            int width, int height, boolean blend) {
        if (stack.isEmpty()) return;
        int filled = (int) Math.min(height, Math.round((double) height * stack.getAmount() / Math.max(1, capacity)));
        if (filled <= 0) return;

        var blitter = FluidBlitter.create(stack).blending(blend);
        int bottom = y + height;
        for (; filled >= TILE; filled -= TILE) {
            bottom -= TILE;
            blitter.dest(x, bottom, width, TILE).blit(graphics);
        }
        if (filled > 0) {
            // The surface shows the bottom of the next tile; source pixels can be HD pack pixels.
            int srcHeight = blitter.getSrcHeight();
            int visible = Math.max(1, Math.round((float) srcHeight * filled / TILE));
            blitter.src(blitter.getSrcX(), blitter.getSrcY() + srcHeight - visible, blitter.getSrcWidth(), visible)
                    .dest(x, bottom - filled, width, filled).blit(graphics);
        }
    }
}
