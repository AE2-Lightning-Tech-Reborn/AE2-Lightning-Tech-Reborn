package com.moakiee.ae2lt.integration.emi;

import com.moakiee.ae2lt.blockentity.OverloadProcessingFactoryBlockEntity;
import com.moakiee.ae2lt.integration.recipeviewer.MachineRecipeDecor;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipe;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.world.item.crafting.RecipeHolder;

final class EmiOverloadProcessingRecipe extends EmiBackedRecipe<OverloadProcessingRecipe> {
    private final EmiStack fluidInput;
    private final EmiStack fluidOutput;

    EmiOverloadProcessingRecipe(RecipeHolder<OverloadProcessingRecipe> holder) {
        super(AE2LTEmiCategories.OVERLOAD_PROCESSING, holder,
                MachineRecipeDecor.OVERLOAD_WIDTH, MachineRecipeDecor.OVERLOAD_HEIGHT);
        recipe.itemInputs().forEach(input -> inputs.add(EmiRecipeWidgets.ingredient(input.ingredient(), input.count())));
        fluidInput = recipe.fluidInput().isEmpty()
                ? EmiStack.EMPTY
                : EmiRecipeWidgets.fluid(recipe.fluidInput());
        if (!fluidInput.isEmpty()) {
            inputs.add(fluidInput);
        }
        recipe.itemResults().forEach(result -> outputs.add(EmiStack.of(result)));
        fluidOutput = recipe.fluidResult().isEmpty()
                ? EmiStack.EMPTY
                : EmiRecipeWidgets.fluid(recipe.fluidResult());
        if (!fluidOutput.isEmpty()) {
            outputs.add(fluidOutput);
        }
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        EmiRecipeWidgets.addDecor(widgets, MachineRecipeDecor.overloadBackground(EmiRecipeWidgets.decor(widgets)));

        for (int index = 0; index < recipe.itemInputs().size(); index++) {
            EmiRecipeWidgets.addLargeStackSlot(
                            widgets,
                            inputs.get(index),
                            25 + index % 3 * 18,
                            10 + index / 3 * 18)
                    .drawBack(false);
        }
        if (!fluidInput.isEmpty()) {
            widgets.addTank(
                            fluidInput,
                            5,
                            9,
                            16,
                            MachineRecipeDecor.OVERLOAD_FLUID_HEIGHT,
                            MachineRecipeDecor.overloadFluidCapacity(
                                    recipe.fluidInput().getAmount(),
                                    OverloadProcessingFactoryBlockEntity.INPUT_TANK_CAPACITY))
                    .drawBack(false);
        }
        if (!recipe.itemResults().isEmpty()) {
            EmiRecipeWidgets.addLargeStackSlot(
                            widgets,
                            EmiStack.of(recipe.itemResults().getFirst()),
                            114,
                            28)
                    .drawBack(false)
                    .recipeContext(this);
        }
        if (!fluidOutput.isEmpty()) {
            widgets.addTank(
                            fluidOutput,
                            147,
                            9,
                            16,
                            MachineRecipeDecor.OVERLOAD_FLUID_HEIGHT,
                            MachineRecipeDecor.overloadFluidCapacity(
                                    recipe.fluidResult().getAmount(),
                                    OverloadProcessingFactoryBlockEntity.OUTPUT_TANK_CAPACITY))
                    .drawBack(false)
                    .recipeContext(this);
        }

        EmiRecipeWidgets.addDecor(widgets,
                MachineRecipeDecor.overloadForeground(EmiRecipeWidgets.decor(widgets), recipe));
    }
}
