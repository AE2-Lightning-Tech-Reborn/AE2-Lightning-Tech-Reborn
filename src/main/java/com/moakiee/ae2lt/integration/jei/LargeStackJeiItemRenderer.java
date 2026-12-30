package com.moakiee.ae2lt.integration.jei;

import java.util.Arrays;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.ingredients.IIngredientRenderer;

public final class LargeStackJeiItemRenderer implements IIngredientRenderer<ItemStack> {
    public static final LargeStackJeiItemRenderer INSTANCE = new LargeStackJeiItemRenderer(0);

    private final long amountOverride;

    // Factory recipes may exceed the int count stored in JEI's ItemStack.
    public LargeStackJeiItemRenderer(long amountOverride) {
        this.amountOverride = amountOverride;
    }

    /** Adds counted candidates, their renderer and the exact-count tooltip to an existing JEI slot. */
    public static void configureSlot(IRecipeSlotBuilder slot, int count, ItemStack... candidates) {
        slot.setCustomRenderer(VanillaTypes.ITEM_STACK, INSTANCE)
                .addItemStacks(Arrays.stream(candidates).map(stack -> stack.copyWithCount(count)).toList())
                .addRichTooltipCallback((slotView, tooltip) ->
                        LargeStackCountRenderer.appendCountTooltip(tooltip, count));
    }

    @Override
    public void render(GuiGraphics guiGraphics, ItemStack ingredient) {
        render(guiGraphics, ingredient, 0, 0);
    }

    @Override
    public void render(GuiGraphics guiGraphics, ItemStack ingredient, int posX, int posY) {
        if (ingredient == null || ingredient.isEmpty()) {
            return;
        }

        guiGraphics.renderFakeItem(ingredient, posX, posY);
        long amount = amountOverride > 0 ? amountOverride : ingredient.getCount();
        LargeStackCountRenderer.renderCountAt(
                guiGraphics, getFontRenderer(Minecraft.getInstance(), ingredient), posX, posY, amount);
    }

    @Override
    public List<Component> getTooltip(ItemStack ingredient, TooltipFlag tooltipFlag) {
        Minecraft minecraft = Minecraft.getInstance();
        Item.TooltipContext tooltipContext = Item.TooltipContext.of(minecraft.level);
        return ingredient.getTooltipLines(tooltipContext, minecraft.player, tooltipFlag);
    }

    @Override
    public Font getFontRenderer(Minecraft minecraft, ItemStack ingredient) {
        return minecraft.font;
    }
}
