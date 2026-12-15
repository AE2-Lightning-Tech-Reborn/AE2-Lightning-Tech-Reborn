package com.moakiee.ae2lt.integration.emi;

import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.me.key.LightningKey;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.TextWidget;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fluids.FluidStack;

final class EmiRecipeWidgets {
    static final int TEXT_COLOR = 0x404040;

    private EmiRecipeWidgets() {
    }

    static ResourceLocation texture(String path) {
        return new ResourceLocation(AE2LightningTech.MODID, "textures/" + path);
    }

    static ResourceLocation syntheticId(String path) {
        // EMI uses a leading slash to distinguish synthetic recipes from recipes
        // that are expected to exist in Minecraft's RecipeManager.
        return new ResourceLocation(AE2LightningTech.MODID, "/emi/" + path);
    }

    static EmiIngredient ingredient(Ingredient ingredient, long count) {
        return EmiIngredient.of(ingredient, count);
    }

    static EmiStack fluid(FluidStack stack) {
        return EmiStack.of(stack.getFluid(), stack.getTag(), stack.getAmount());
    }

    static void centeredText(WidgetHolder widgets, Component text, int centerX, int y) {
        widgets.addText(text, centerX, y, TEXT_COLOR, false)
                .horizontalAlign(TextWidget.Alignment.CENTER);
    }

    static SlotWidget addLargeStackSlot(
            WidgetHolder widgets, EmiIngredient ingredient, int x, int y) {
        return widgets.add(new EmiLargeStackSlotWidget(ingredient, x - 1, y - 1));
    }

    static SlotWidget addLargeStackSlot(
            WidgetHolder widgets, EmiIngredient ingredient, int x, int y, AEKey displayKey, long amount) {
        return widgets.add(new EmiLargeStackSlotWidget(ingredient, x - 1, y - 1, displayKey, amount));
    }

    static SlotWidget addSlot(
            WidgetHolder widgets, EmiIngredient ingredient, int x, int y) {
        return widgets.addSlot(ingredient, x - 1, y - 1);
    }

    static Component tierName(LightningKey.Tier tier) {
        return Component.translatable(tier == LightningKey.Tier.EXTREME_HIGH_VOLTAGE
                ? "ae2lt.gui.lightning_simulation.tier.extreme_high_voltage"
                : "ae2lt.gui.lightning_simulation.tier.high_voltage");
    }

    static String processTime(int ticks) {
        double seconds = ticks / 20.0D;
        if (seconds == Math.floor(seconds)) {
            return (int) seconds + "s";
        }
        return String.format(java.util.Locale.ROOT, "%.1fs", seconds);
    }

}
