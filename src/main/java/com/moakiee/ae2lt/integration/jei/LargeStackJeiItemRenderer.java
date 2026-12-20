package com.moakiee.ae2lt.integration.jei;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;

import mezz.jei.api.ingredients.IIngredientRenderer;

public class LargeStackJeiItemRenderer implements IIngredientRenderer<ItemStack> {
    public static final LargeStackJeiItemRenderer INSTANCE = new LargeStackJeiItemRenderer(0);

    private final long amount;

    private LargeStackJeiItemRenderer(long amount) {
        this.amount = amount;
    }

    /** Factory amounts can exceed the int count stored in a JEI ItemStack. */
    public static LargeStackJeiItemRenderer forAmount(long amount) {
        return new LargeStackJeiItemRenderer(amount);
    }

    @Override
    public void render(GuiGraphicsExtractor guiGraphics, ItemStack ingredient) {
        render(guiGraphics, ingredient, 0, 0);
    }

    @Override
    public void render(GuiGraphicsExtractor guiGraphics, ItemStack ingredient, int posX, int posY) {
        if (ingredient == null || ingredient.isEmpty()) {
            return;
        }

        guiGraphics.item(ingredient, posX, posY);
        var font = getFontRenderer(Minecraft.getInstance(), ingredient);
        LargeStackCountRenderer.renderCountAt(guiGraphics, font, posX, posY, amount > 0 ? amount : ingredient.getCount());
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
