package com.moakiee.ae2lt.integration.emi;

import com.moakiee.ae2lt.arc.engine.ArcPreheatSpec;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;

/**
 * Native EMI recipe card mirroring ArcProcessingCategory.
 */
final class EmiArcProcessingRecipe extends BasicEmiRecipe {
    private final ArcProcessingRecipe recipe;

    EmiArcProcessingRecipe(RecipeHolder<ArcProcessingRecipe> holder) {
        super(AE2LTEmiCategories.ARC_PROCESSING, holder.id(), 172, 82);
        this.recipe = holder.value();
        Block in = recipe.resolveInputBlock();
        Block out = recipe.resolveOutputBlock();
        if (in != null) {
            this.inputs.add(EmiIngredient.of(net.minecraft.world.item.crafting.Ingredient.of(in)));
        }
        if (out != null) {
            this.outputs.add(EmiStack.of(out));
        }
        Block scorched = recipe.resolveScorchedBlock();
        if (scorched != null) {
            this.outputs.add(EmiStack.of(scorched));
        }
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        if (!inputs.isEmpty()) {
            widgets.addSlot(inputs.get(0), 10, 10);
        }
        widgets.addFillingArrow(72, 10, 2000);
        if (!outputs.isEmpty()) {
            widgets.addSlot(outputs.get(0), 144, 10).recipeContext(this);
        }
        if (outputs.size() > 1) {
            widgets.addSlot(outputs.get(1), 144, 58).recipeContext(this);
        }

        int y = 32;
        widgets.addText(Component.translatable("jei.ae2lt.arc_processing.length",
                recipe.minLength(),
                recipe.minAxes(),
                recipe.requireSurge() ? Component.translatable("jei.ae2lt.arc_processing.surge_yes") : Component.empty()),
                6, y, 0xFF202020, false);
        y += 12;

        ArcPreheatSpec preheat = recipe.preheat();
        if (preheat != null) {
            widgets.addText(Component.translatable("jei.ae2lt.arc_processing.preheat",
                    preheat.minLength(), preheat.maxLength(), preheat.ticks(), preheat.maxHold()),
                    6, y, 0xFF7C2D12, false);
            y += 12;
        } else if (recipe.coldGapExempt()) {
            widgets.addText(Component.translatable("jei.ae2lt.arc_processing.cold_exempt"),
                    6, y, 0xFF0369A1, false);
            y += 12;
        }

        if (recipe.allowSteppedAxes()) {
            widgets.addText(Component.translatable("jei.ae2lt.arc_processing.stepped_axes"),
                    6, y, 0xFF047857, false);
            y += 12;
        }

        widgets.addText(Component.translatable("jei.ae2lt.arc_processing.behavior."
                + recipe.productBehavior().getSerializedName()),
                6, Math.min(y, 68), 0xFF4338CA, false);
    }
}
