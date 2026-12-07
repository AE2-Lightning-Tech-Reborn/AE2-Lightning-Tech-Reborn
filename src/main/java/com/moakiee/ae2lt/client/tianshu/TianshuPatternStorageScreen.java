package com.moakiee.ae2lt.client.tianshu;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.client.gui.Icon;
import appeng.client.gui.style.BackgroundGenerator;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.StyleManager;
import appeng.menu.SlotSemantics;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.menu.TianshuPatternStorageMenu;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class TianshuPatternStorageScreen extends AbstractContainerScreen<TianshuPatternStorageMenu> {
    private static final int GRID_WIDTH = 162;
    private static final int ROW_HEIGHT = 18;

    private record IngredientPreview(ItemStack pattern, AEKey ingredient) {}

    private final int labelColor = StyleManager.loadStyleDoc("/screens/common/palette.json")
            .getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
    private final Map<Slot, IngredientPreview> ingredientPreviews = new HashMap<>();

    public TianshuPatternStorageScreen(TianshuPatternStorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = TianshuPatternStorageMenu.ROWS * 18 + 114;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        BackgroundGenerator.draw(imageWidth, imageHeight, graphics, leftPos, topPos);
        var patternSlots = menu.getSlots(SlotSemantics.ENCODED_PATTERN);
        var firstPattern = patternSlots.getFirst();
        var terminal = Blitter.texture("guis/terminal.png");
        int gridX = leftPos + firstPattern.x - 1;
        int gridY = topPos + firstPattern.y - 1;
        for (int row = 0; row < TianshuPatternStorageMenu.ROWS; row++) {
            int textureRow = row == 0 ? 17 : row == TianshuPatternStorageMenu.ROWS - 1 ? 53 : 35;
            terminal.src(7, textureRow, GRID_WIDTH, ROW_HEIGHT)
                    .dest(gridX, gridY + row * ROW_HEIGHT).blit(graphics);
        }
        var firstInventory = menu.getSlots(SlotSemantics.PLAYER_INVENTORY).getFirst();
        terminal.src(7, 85, GRID_WIDTH, 76)
                .dest(leftPos + firstInventory.x - 1, topPos + firstInventory.y - 1).blit(graphics);

        var patternWatermark = Icon.BACKGROUND_BLANK_PATTERN.getBlitter();
        for (var slot : patternSlots) {
            if (!slot.hasItem()) {
                patternWatermark.dest(leftPos + slot.x, topPos + slot.y).blit(graphics);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, labelColor, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, labelColor, false);
    }

    @Override
    public void renderSlot(GuiGraphics graphics, Slot slot) {
        if (menu.getSlotSemantic(slot) == SlotSemantics.ENCODED_PATTERN) {
            var stack = slot.getItem();
            if (!stack.isEmpty() && stack.getItem() instanceof ClosedLoopPatternItem item) {
                var preview = ingredientPreviews.get(slot);
                if (preview == null || preview.pattern() != stack) {
                    var payload = item.readPayload(stack, minecraft.level).orElse(null);
                    var ingredient = payload == null ? null : (payload.externalInputs().isEmpty()
                            ? payload.seeds() : payload.externalInputs()).getFirst().what();
                    preview = new IngredientPreview(stack, ingredient);
                    ingredientPreviews.put(slot, preview);
                }
                if (preview.ingredient() != null) {
                    AEKeyRendering.drawInGui(minecraft, graphics, slot.x, slot.y, preview.ingredient());
                    return;
                }
            } else {
                ingredientPreviews.remove(slot);
            }
        }
        super.renderSlot(graphics, slot);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
