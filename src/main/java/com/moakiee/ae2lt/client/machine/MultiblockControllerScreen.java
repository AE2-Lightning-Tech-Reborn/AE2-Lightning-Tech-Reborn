package com.moakiee.ae2lt.client.machine;

import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;

import com.moakiee.ae2lt.logic.compute.ComputeTier;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;

public abstract class MultiblockControllerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected static final int BLUE = 221, RED = 228, AMBER = 235, GREEN = 242;
    private static final int BAR_WIDTH = 150;
    private final Identifier atlas;
    private final int machineIconV;

    protected MultiblockControllerScreen(T menu, Inventory inventory, Component title, String atlasName, int machineIconV) {
        super(menu, inventory, title);
        atlas = Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/" + atlasName + ".png");
        this.machineIconV = machineIconV;
        imageWidth = 186;
        imageHeight = 220;
    }

    protected static int textColor() {
        return AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, atlas, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

    }

    protected void drawHeader(GuiGraphicsExtractor graphics, ComputeTier tier, Block core, Component name, boolean formed, boolean warning) {
        text(graphics, title.getString(), 28, 8, 145);
        if (tier != null && core != null) {
            int frameV = switch (tier) {
                case BASELINE -> 105;
                case QUANTUM -> 71;
                case OVERLOAD -> 37;
                case MULTIDIMENSIONAL -> 3;
            };
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, atlas, 20, 36, 188, frameV, 22, 32, 256, 256);
            var sprite = minecraft.getModelManager().getBlockStateModelSet().getParticleMaterial(core.defaultBlockState()).sprite();
            graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, sprite, 23, 44, 16, 16);
        }
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, atlas, 110, 44, 215, machineIconV, 16, 16, 256, 256);
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, atlas, 56, 56, 216, !formed ? 40 : warning ? 50 : 60, 8, 8, 256, 256);
        text(graphics, name.getString(), 55, 42, 46);
        String state = !formed ? "unformed" : warning ? "warning" : "ready";
        text(graphics, Component.translatable("ae2lt.controller." + state).getString(), 67, 56, 35);
    }

    protected void metric(GuiGraphicsExtractor graphics, int row, String label, String value, double fraction, int barV) {
        int offset = row * 39;
        text(graphics, Component.translatable(label).getString(), 31, 82 + offset, 136);
        int valueWidth = Math.min(150, font.width(value));
        text(graphics, value, 168 - valueWidth, 94 + offset, 150);
        int barY = 104 + offset;
        if (fraction == Double.POSITIVE_INFINITY) {
            for (int start = 0; start < BAR_WIDTH; start += 12) {
                graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, atlas, 18 + start, barY, 1 + start, barV, Math.min(6, BAR_WIDTH - start), 5, 256, 256);
            }
        } else if (fraction > 0) {
            int width = Math.clamp(Math.round(BAR_WIDTH * fraction), 1, BAR_WIDTH);
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, atlas, 18, barY, 1, barV, width, 5, 256, 256);
        }
    }

    protected void markHeatRange(GuiGraphicsExtractor graphics, double low, double high) {
        for (double edge : new double[] {low, high}) {
            int marker = 18 + (int) Math.round(BAR_WIDTH * edge);
            graphics.fill(marker, 103, marker + 1, 110, 0xFFF2F2F2);
        }
    }

    protected void text(GuiGraphicsExtractor graphics, String value, int x, int y, int width) {
        float scale = Math.min(1F, (float) width / Math.max(1, font.width(value)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.text(font, value, 0, 0, textColor(), false);
        graphics.pose().popMatrix();
    }

protected void drawUnformed(GuiGraphicsExtractor graphics, Component issue) {
        var lines = font.split(issue, 135);
        int linesPerPanel = Math.max(2, Math.ceilDiv(lines.size(), 3));
        float step = 21F / linesPerPanel;
        float scale = Math.min(1F, step / font.lineHeight);
        for (int index = 0; index < lines.size(); index++) {
            float y = 82 + (index / linesPerPanel) * 39 + (index % linesPerPanel) * step;
            graphics.pose().pushMatrix();
            graphics.pose().translate(31, y);
            graphics.pose().scale(scale, scale);
            graphics.text(font, lines.get(index), 0, 0, textColor(), false);
            graphics.pose().popMatrix();
        }
        text(graphics, Component.translatable("ae2lt.matrix.gui.hint_unformed").getString(), 16, 195, 154);
    }

    protected static String formatCount(long value) {
        return value == Long.MAX_VALUE ? "∞" : String.format(Locale.ROOT, "%,d", value);
    }

    protected static String percent(double value) {
        return String.format(Locale.ROOT, "%.1f%%", value * 100.0D);
    }
}
