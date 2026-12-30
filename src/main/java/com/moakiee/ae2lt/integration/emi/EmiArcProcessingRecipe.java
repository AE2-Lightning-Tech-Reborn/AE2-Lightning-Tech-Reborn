package com.moakiee.ae2lt.integration.emi;

import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * Clean, standard-styled native EMI recipe card mirroring ArcProcessingCategory.
 * Uses native EMI slots and filling arrow with symmetric layout and centered condition lines.
 */
final class EmiArcProcessingRecipe extends BasicEmiRecipe {
    private static final int WIDTH = 168;
    private static final int HEIGHT = 80;

    private final ArcProcessingRecipe recipe;

    EmiArcProcessingRecipe(RecipeHolder<ArcProcessingRecipe> holder) {
        super(AE2LTEmiCategories.ARC_PROCESSING, holder.id(), WIDTH, HEIGHT);
        this.recipe = holder.value();
        Block in = recipe.resolveInputBlock();
        Block out = recipe.resolveOutputBlock();
        if (in != null) {
            this.inputs.add(EmiIngredient.of(Ingredient.of(in)));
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
        boolean hasScorched = outputs.size() > 1;
        int inX = hasScorched ? 24 : 42;
        int arrowX = hasScorched ? 52 : 72;
        int outX = hasScorched ? 86 : 108;

        if (!inputs.isEmpty()) {
            EmiRecipeWidgets.addSlot(widgets, inputs.get(0), inX, 8);
        }
        widgets.addFillingArrow(arrowX, 8, 1_600);
        if (!outputs.isEmpty()) {
            EmiRecipeWidgets.addSlot(widgets, outputs.get(0), outX, 8).recipeContext(this);
        }
        if (hasScorched) {
            widgets.addText(Component.literal("/"), 113, 13, 0x6E6E6E, false);
            EmiRecipeWidgets.addSlot(widgets, outputs.get(1), 126, 8)
                    .recipeContext(this)
                    .appendTooltip(Component.translatable("jei.ae2lt.arc_processing.scorched_tip")
                            .withStyle(ChatFormatting.GRAY));
        }

        List<Component> lines = ArcProcessingDisplayLines.build(recipe);
        int lineStep = 11;
        int blockH = lines.size() * lineStep - 2;
        int startY = 32 + Math.max(0, (46 - blockH) / 2);
        var decor = EmiRecipeWidgets.decor(widgets);
        for (int i = 0; i < lines.size(); i++) {
            decor.centeredText(lines.get(i), startY + i * lineStep, EmiRecipeWidgets.TEXT_COLOR);
        }
        EmiRecipeWidgets.addDecor(widgets, decor);
    }
}
