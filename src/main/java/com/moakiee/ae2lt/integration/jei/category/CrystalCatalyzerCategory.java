package com.moakiee.ae2lt.integration.jei.category;

import com.moakiee.ae2lt.integration.jei.JeiRecipeDecor;
import com.moakiee.ae2lt.integration.recipeviewer.MachineRecipeDecor;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.integration.recipeviewer.CrystalCatalyzerDisplay;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.integration.jei.LargeStackJeiItemRenderer;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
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

public class CrystalCatalyzerCategory implements IRecipeCategory<CrystalCatalyzerRecipe> {
    public static final RecipeType<CrystalCatalyzerRecipe> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "crystal_catalyzer", CrystalCatalyzerRecipe.class);

    private static final int FLUID_X = 4;
    private static final int FLUID_Y = 4;
    private static final int FLUID_WIDTH = 16;
    private static final int FLUID_HEIGHT = 53;
    private static final int CATALYST_X = 34;
    private static final int CATALYST_Y = 16;
    private static final int OUTPUT_X = 95;
    private static final int OUTPUT_Y = 16;

    private final IDrawable icon;
    private final JeiRecipeDecor<CrystalCatalyzerRecipe> decor = new JeiRecipeDecor<>(MachineRecipeDecor::crystal);

    public CrystalCatalyzerCategory(mezz.jei.api.helpers.IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(ModBlocks.CRYSTAL_CATALYZER.toStack());
    }

    @Override
    public RecipeType<CrystalCatalyzerRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public int getWidth() {
        return MachineRecipeDecor.CRYSTAL_WIDTH;
    }

    @Override
    public int getHeight() {
        return MachineRecipeDecor.CRYSTAL_HEIGHT;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.ae2lt.crystal_catalyzer.title");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, CrystalCatalyzerRecipe recipe, IFocusGroup focuses) {
        var fluid = recipe.fluidInput();
        int fluidDisplayCapacity = Math.max(1, fluid.getAmount());
        builder.addSlot(RecipeIngredientRole.INPUT, FLUID_X, FLUID_Y)
                .setFluidRenderer(fluidDisplayCapacity, false, FLUID_WIDTH, FLUID_HEIGHT)
                .addIngredient(NeoForgeTypes.FLUID_STACK, fluid)
                .addRichTooltipCallback((slotView, tooltip) ->
                        MachineRecipeDecor.crystalFluidTooltip(recipe).forEach(tooltip::add));

        recipe.catalyst().ifPresent(catalyst -> {
            int perInstance = Math.max(1, recipe.catalystCount());
            var catalystSlot = builder.addSlot(RecipeIngredientRole.INPUT, CATALYST_X, CATALYST_Y);
            LargeStackJeiItemRenderer.configureSlot(catalystSlot, perInstance, catalyst.getItems());
            catalystSlot.addRichTooltipCallback((recipeSlotView, tooltip) ->
                    MachineRecipeDecor.crystalCatalystTooltip(recipe).forEach(tooltip::add));
        });

        if (recipe.requiresMatrix()) {
            builder.addSlot(RecipeIngredientRole.CATALYST, 62, 40)
                    .addItemStack(new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get()))
                    .addRichTooltipCallback((slot, tooltip) -> tooltip.add(CrystalCatalyzerDisplay.matrix(recipe)));
        }
        var baseOutput = recipe.getOutputTemplate();
        int baseCount = baseOutput.getCount();
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, OUTPUT_Y)
                .setCustomRenderer(VanillaTypes.ITEM_STACK, LargeStackJeiItemRenderer.INSTANCE)
                .addItemStack(baseOutput)
                .addRichTooltipCallback((recipeSlotView, tooltip) -> {
                    LargeStackCountRenderer.appendCountTooltip(tooltip, baseCount);
                    tooltip.add(MachineRecipeDecor.crystalOutputTooltip());
                });
    }

    @Override
    public void draw(
            CrystalCatalyzerRecipe recipe,
            IRecipeSlotsView recipeSlotsView,
            GuiGraphics guiGraphics,
            double mouseX,
            double mouseY) {
        decor.draw(recipe, guiGraphics, mouseX, mouseY);
    }
}
