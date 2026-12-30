package com.moakiee.ae2lt.integration.emi;

import com.moakiee.ae2lt.integration.recipeviewer.CrystalCatalyzerDisplay;
import com.moakiee.ae2lt.integration.recipeviewer.MachineRecipeDecor;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.world.item.crafting.RecipeHolder;

final class EmiCrystalCatalyzerRecipe extends EmiBackedRecipe<CrystalCatalyzerRecipe> {
    private final EmiStack fluid;

    EmiCrystalCatalyzerRecipe(RecipeHolder<CrystalCatalyzerRecipe> holder) {
        super(AE2LTEmiCategories.CRYSTAL_CATALYZER, holder,
                MachineRecipeDecor.CRYSTAL_WIDTH, MachineRecipeDecor.CRYSTAL_HEIGHT);
        fluid = EmiRecipeWidgets.fluid(recipe.fluidInput());
        inputs.add(fluid);
        recipe.catalyst().ifPresent(catalyst ->
                inputs.add(EmiRecipeWidgets.ingredient(catalyst, recipe.catalystCount())));
        if (recipe.requiresMatrix()) catalysts.add(EmiStack.of(ModItems.LIGHTNING_COLLAPSE_MATRIX.get()));
        outputs.add(EmiStack.of(recipe.getOutputTemplate()));
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        EmiRecipeWidgets.addDecor(widgets, MachineRecipeDecor.crystalBackground(EmiRecipeWidgets.decor(widgets)));

        var fluidInput = recipe.fluidInput();
        var fluidSlot = widgets.addTank(fluid, 4, 4, 16, 53, Math.max(1, fluidInput.getAmount()))
                .drawBack(false);
        MachineRecipeDecor.crystalFluidTooltip(recipe).forEach(fluidSlot::appendTooltip);

        if (inputs.size() > 1) {
            var catalystSlot = EmiRecipeWidgets.addLargeStackSlot(widgets, inputs.get(1), 34, 16)
                    .drawBack(false);
            MachineRecipeDecor.crystalCatalystTooltip(recipe).forEach(catalystSlot::appendTooltip);
        }

        if (recipe.requiresMatrix()) {
            EmiRecipeWidgets.addSlot(widgets, catalysts.getFirst(), 62, 40).drawBack(false).catalyst(true)
                    .appendTooltip(CrystalCatalyzerDisplay.matrix(recipe));
        }
        EmiRecipeWidgets.addLargeStackSlot(widgets, outputs.getFirst(), 95, 16)
                .drawBack(false)
                .recipeContext(this)
                .appendTooltip(MachineRecipeDecor.crystalOutputTooltip());

        // Keep the status lines inside the panel when EMI clamps its height.
        var textLayout = widgets.getHeight() < MachineRecipeDecor.CRYSTAL_HEIGHT
                ? new MachineRecipeDecor.TextLayout(60, 8, 0.8f)
                : MachineRecipeDecor.CRYSTAL_TEXT;
        EmiRecipeWidgets.addDecor(widgets,
                MachineRecipeDecor.crystalForeground(EmiRecipeWidgets.decor(widgets), recipe, textLayout));
    }
}
