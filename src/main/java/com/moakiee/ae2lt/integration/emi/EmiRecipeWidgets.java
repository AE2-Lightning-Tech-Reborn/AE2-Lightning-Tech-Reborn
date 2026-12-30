package com.moakiee.ae2lt.integration.emi;

import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.integration.recipeviewer.RecipeDecor;
import com.moakiee.ae2lt.integration.recipeviewer.MachineRecipeDecor;
import com.moakiee.ae2lt.me.key.LightningKey;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.fluids.FluidStack;

final class EmiRecipeWidgets {
    static final int TEXT_COLOR = MachineRecipeDecor.TEXT_COLOR;

    private EmiRecipeWidgets() {
    }

    static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/" + path);
    }

    static ResourceLocation syntheticId(String path) {
        return ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "emi/" + path);
    }

    static EmiIngredient ingredient(Ingredient ingredient, long count) {
        return EmiIngredient.of(ingredient, count);
    }

    static EmiStack fluid(FluidStack stack) {
        return EmiStack.of(stack.getFluid(), stack.getComponentsPatch(), stack.getAmount());
    }

    /** Page decoration (machine art, process overlay, captions) sized to the widget holder. */
    static RecipeDecor decor(WidgetHolder widgets) {
        return RecipeDecor.forEmi(widgets.getWidth(), widgets.getHeight());
    }

    /** Paints LDLib2 textures at EMI's native widget and buffer boundaries. */
    static void addDecor(WidgetHolder widgets, RecipeDecor decor) {
        for (var drawable : decor.drawables()) {
            widgets.addDrawable(drawable.x(), drawable.y(), drawable.width(), drawable.height(),
                    (graphics, mouseX, mouseY, delta) -> drawable.texture().draw(
                            graphics, mouseX, mouseY, 0, 0, drawable.width(), drawable.height(), delta));
        }
    }

    static void addFillingArrow(WidgetHolder widgets, int x, int y, int millis) {
        widgets.addFillingArrow(x, y, millis);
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
        return MachineRecipeDecor.tierName(tier);
    }

    static String compactEnergy(long energy) {
        return MachineRecipeDecor.compactEnergy(energy);
    }

    static String processTime(int ticks) {
        double seconds = ticks / 20.0D;
        if (seconds == Math.floor(seconds)) {
            return (int) seconds + "s";
        }
        return String.format(java.util.Locale.ROOT, "%.1fs", seconds);
    }

}
