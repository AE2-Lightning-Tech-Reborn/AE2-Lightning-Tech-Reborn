package com.moakiee.ae2lt.integration.emi;

import com.moakiee.ae2lt.integration.recipeviewer.CrystalCatalyzerDisplay;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.Mode;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeHolder;

final class EmiCrystalCatalyzerRecipe extends EmiBackedRecipe<CrystalCatalyzerRecipe> {
    private static final Identifier TEXTURE =
            EmiRecipeWidgets.texture("guis/crystal_catalyzer.png");
    private static final int WIDTH = 128;

    private final EmiStack fluid;

    EmiCrystalCatalyzerRecipe(RecipeHolder<CrystalCatalyzerRecipe> holder) {
        super(AE2LTEmiCategories.CRYSTAL_CATALYZER, holder, WIDTH, 104);
        fluid = EmiRecipeWidgets.fluid(recipe.fluidInput());
        inputs.add(fluid);
        recipe.catalyst().ifPresent(catalyst ->
                inputs.add(EmiRecipeWidgets.ingredient(catalyst, recipe.catalystCount())));
        if (recipe.requiresMatrix()) catalysts.add(EmiStack.of(ModItems.LIGHTNING_COLLAPSE_MATRIX.get()));
        outputs.add(EmiStack.of(recipe.getOutputTemplate()));
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        widgets.addTexture(TEXTURE, 0, 0, WIDTH, 62, 22, 14);
        var fluidInput = recipe.fluidInput();
        var fluidSlot = widgets.addTank(fluid, 4, 4, 16, 53, Math.max(1, fluidInput.getAmount()))
                .drawBack(false)
                .appendTooltip(Component.translatable(
                        "jei.ae2lt.crystal_catalyzer.fluid_fixed",
                        fluidInput.getAmount()));
        if (recipe.requiresMatrix() || !recipe.isWaterRecipe() || recipe.mode() != Mode.CRYSTAL) {
            fluidSlot.appendTooltip(Component.translatable("jei.ae2lt.crystal_catalyzer.normal_only"));
        }

        if (inputs.size() > 1) {
            int perInstance = Math.max(1, recipe.catalystCount());
            EmiRecipeWidgets.addLargeStackSlot(widgets, inputs.get(1), 34, 16)
                    .drawBack(false)
                    .appendTooltip(Component.translatable("jei.ae2lt.crystal_catalyzer.catalyst_kept"))
                    .appendTooltip(Component.translatable(
                            "jei.ae2lt.crystal_catalyzer.catalyst_parallel",
                            perInstance));
        }

        if (recipe.requiresMatrix()) {
            EmiRecipeWidgets.addSlot(widgets, catalysts.getFirst(), 62, 40).drawBack(false).catalyst(true)
                    .appendTooltip(CrystalCatalyzerDisplay.matrix(recipe));
        }
        EmiRecipeWidgets.addLargeStackSlot(widgets, outputs.getFirst(), 95, 16)
                .drawBack(false)
                .recipeContext(this)
                .appendTooltip(Component.translatable(
                        "jei.ae2lt.crystal_catalyzer.output_parallel"));

        widgets.addAnimatedTexture(
                TEXTURE,
                52,
                19,
                35,
                10,
                176,
                18,
                (int) Math.min(Integer.MAX_VALUE, recipe.durationTicks() * 50L),
                true,
                false,
                false);

        // EMI may clamp a recipe to the available screen height. Keep the four JEI
        // status lines together when that happens instead of letting the last lines
        // spill below the recipe panel.
        boolean compactText = widgets.getHeight() < 104;
        int firstLineY = compactText ? 60 : 64;
        int lineSpacing = compactText ? 8 : 10;

        statusText(
                widgets,
                Component.translatable(
                        "jei.ae2lt.crystal_catalyzer.energy",
                        EmiRecipeWidgets.compactEnergy(recipe.energyPerCycle())),
                firstLineY,
                compactText);
        statusText(
                widgets,
                CrystalCatalyzerDisplay.time(recipe),
                firstLineY + lineSpacing,
                compactText);
        statusText(
                widgets,
                Component.translatable(
                        "jei.ae2lt.crystal_catalyzer.lightning",
                        recipe.lightningCost(),
                        EmiRecipeWidgets.tierName(recipe.lightningTier())),
                firstLineY + lineSpacing * 2,
                compactText);
        statusText(
                widgets,
                CrystalCatalyzerDisplay.matrix(recipe),
                firstLineY + lineSpacing * 3,
                compactText);
    }

    private static void statusText(WidgetHolder widgets, Component text, int y, boolean compact) {
        if (!compact) {
            EmiRecipeWidgets.centeredText(widgets, text, WIDTH / 2, y);
            return;
        }

        widgets.addDrawable(0, y, WIDTH, 8, (graphics, mouseX, mouseY, delta) -> {
            var font = Minecraft.getInstance().font;
            float scale = 0.8f;
            graphics.pose().pushMatrix();
            graphics.pose().scale(scale, scale);
            int x = Math.round((WIDTH / 2f) / scale - font.width(text) / 2f);
            graphics.text(font, text, x, 0, EmiRecipeWidgets.TEXT_COLOR, false);
            graphics.pose().popMatrix();
        });
    }
}
