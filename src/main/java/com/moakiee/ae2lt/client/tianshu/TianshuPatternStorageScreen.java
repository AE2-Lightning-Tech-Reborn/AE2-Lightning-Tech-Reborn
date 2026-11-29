package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.menu.TianshuPatternStorageMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public final class TianshuPatternStorageScreen extends AbstractContainerScreen<TianshuPatternStorageMenu> {
    private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");

    public TianshuPatternStorageScreen(TianshuPatternStorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = TianshuPatternStorageMenu.ROWS * 18 + 114;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        int patternHeight = TianshuPatternStorageMenu.ROWS * 18 + 17;
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BACKGROUND, leftPos, topPos, 0, 0, imageWidth, patternHeight, 256, 256);
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BACKGROUND, leftPos, topPos + patternHeight, 0, 126, imageWidth, 96, 256, 256);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

    }
}
