package com.moakiee.ae2lt.integration.jei.category;

import com.moakiee.ae2lt.integration.jei.JeiRecipeDecor;
import com.moakiee.ae2lt.integration.recipeviewer.MachineRecipeDecor;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.OverloadProcessingFactoryBlockEntity;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.integration.jei.LargeStackJeiItemRenderer;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipe;
import com.moakiee.ae2lt.registry.ModBlocks;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;

public class OverloadProcessingCategory implements IRecipeCategory<OverloadProcessingRecipe> {
    public static final RecipeType<OverloadProcessingRecipe> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "overload_processing", OverloadProcessingRecipe.class);

    private static final int INPUT_START_X = 25;
    private static final int INPUT_START_Y = 10;
    private static final int SLOT_SPACING = 18;

    private static final int OUTPUT_X = 114;
    private static final int OUTPUT_Y = 28;

    private static final int FLUID_INPUT_X = 5;
    private static final int FLUID_INPUT_Y = 9;
    private static final int FLUID_OUTPUT_X = 147;
    private static final int FLUID_OUTPUT_Y = 9;
    private static final int FLUID_WIDTH = 16;
    private static final int FLUID_HEIGHT = MachineRecipeDecor.OVERLOAD_FLUID_HEIGHT;

    private final IDrawable icon;
    private final JeiRecipeDecor<OverloadProcessingRecipe> decor = new JeiRecipeDecor<>(MachineRecipeDecor::overload);

    public OverloadProcessingCategory(mezz.jei.api.helpers.IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(ModBlocks.OVERLOAD_PROCESSING_FACTORY.toStack());
    }

    @Override
    public RecipeType<OverloadProcessingRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public int getWidth() {
        return MachineRecipeDecor.OVERLOAD_WIDTH;
    }

    @Override
    public int getHeight() {
        return MachineRecipeDecor.OVERLOAD_HEIGHT;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.ae2lt.overload_processing.title");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, OverloadProcessingRecipe recipe, IFocusGroup focuses) {
        for (int index = 0; index < recipe.itemInputs().size(); index++) {
            var input = recipe.itemInputs().get(index);
            int col = index % 3;
            int row = index / 3;
            LargeStackJeiItemRenderer.configureSlot(
                    builder.addSlot(RecipeIngredientRole.INPUT,
                            INPUT_START_X + col * SLOT_SPACING, INPUT_START_Y + row * SLOT_SPACING),
                    input.count(), input.ingredient().getItems());
        }

        if (!recipe.fluidInput().isEmpty()) {
            var fluidInput = recipe.fluidInput();
            builder.addSlot(RecipeIngredientRole.INPUT, FLUID_INPUT_X, FLUID_INPUT_Y)
                    .setFluidRenderer(
                            MachineRecipeDecor.overloadFluidCapacity(fluidInput.getAmount(),
                                    OverloadProcessingFactoryBlockEntity.INPUT_TANK_CAPACITY),
                            false,
                            FLUID_WIDTH,
                            FLUID_HEIGHT)
                    .addIngredient(NeoForgeTypes.FLUID_STACK, fluidInput);
        }

        if (!recipe.itemResults().isEmpty()) {
            var result = recipe.itemResults().getFirst();
            builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, OUTPUT_Y)
                    .setCustomRenderer(VanillaTypes.ITEM_STACK, LargeStackJeiItemRenderer.INSTANCE)
                    .addItemStack(result)
                    .addRichTooltipCallback((recipeSlotView, tooltip) ->
                            LargeStackCountRenderer.appendCountTooltip(tooltip, result.getCount()));
        }

        if (!recipe.fluidResult().isEmpty()) {
            var fluidResult = recipe.fluidResult();
            builder.addSlot(RecipeIngredientRole.OUTPUT, FLUID_OUTPUT_X, FLUID_OUTPUT_Y)
                    .setFluidRenderer(
                            MachineRecipeDecor.overloadFluidCapacity(fluidResult.getAmount(),
                                    OverloadProcessingFactoryBlockEntity.OUTPUT_TANK_CAPACITY),
                            false,
                            FLUID_WIDTH,
                            FLUID_HEIGHT)
                    .addIngredient(NeoForgeTypes.FLUID_STACK, fluidResult);
        }
    }

    @Override
    public void draw(
            OverloadProcessingRecipe recipe,
            IRecipeSlotsView recipeSlotsView,
            GuiGraphics guiGraphics,
            double mouseX,
            double mouseY) {
        decor.draw(recipe, guiGraphics, mouseX, mouseY);
    }

}
