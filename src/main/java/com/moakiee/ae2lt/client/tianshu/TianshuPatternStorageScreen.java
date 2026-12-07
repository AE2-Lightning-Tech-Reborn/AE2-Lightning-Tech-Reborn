package com.moakiee.ae2lt.client.tianshu;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.client.gui.Icon;
import appeng.client.gui.style.BackgroundGenerator;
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
    private record IngredientPreview(ItemStack pattern, AEKey ingredient) {}

    private final Map<Slot, IngredientPreview> ingredientPreviews = new HashMap<>();

    public TianshuPatternStorageScreen(TianshuPatternStorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = TianshuPatternStorageMenu.ROWS * 18 + 114;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        BackgroundGenerator.draw(imageWidth, imageHeight, graphics, leftPos, topPos);
        var slotBackground = Icon.SLOT_BACKGROUND.getBlitter();
        for (var slot : menu.slots) {
            slotBackground.dest(leftPos + slot.x - 1, topPos + slot.y - 1).blit(graphics);
        }
        var patternWatermark = Icon.BACKGROUND_ENCODED_PATTERN.getBlitter();
        for (var slot : menu.getSlots(SlotSemantics.ENCODED_PATTERN)) {
            if (!slot.hasItem()) {
                patternWatermark.dest(leftPos + slot.x, topPos + slot.y).blit(graphics);
            }
        }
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
