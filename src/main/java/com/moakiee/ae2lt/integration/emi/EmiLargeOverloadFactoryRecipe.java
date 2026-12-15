package com.moakiee.ae2lt.integration.emi;

import java.util.List;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory;
import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipe;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Unified EMI recipe page mirroring {@link LargeOverloadFactoryCategory}. */
final class EmiLargeOverloadFactoryRecipe extends BasicEmiRecipe {
    private static final ResourceLocation TEXTURE = LargeOverloadFactoryCategory.TEXTURE;
    private static final int WIDTH = LargeOverloadFactoryCategory.WIDTH;
    private static final int HEIGHT = LargeOverloadFactoryCategory.HEIGHT;
    private static final int INPUT_START_X = 9;
    private static final int INPUT_START_Y = 6;
    private static final int SLOT_SPACING = 18;
    private static final int MAX_VISIBLE_INPUTS = 9;
    private static final int MAX_VISIBLE_OUTPUTS = 4;

    private final LargeFactoryDisplayRecipe recipe;
    private final List<EmiIngredient> displayInputs;
    private final List<EmiStack> displayOutputs;
    private final EmiIngredient catalystIngredient;
    private final EmiStack requiredCoreStack;

    EmiLargeOverloadFactoryRecipe(LargeFactoryDisplayRecipe recipe) {
        super(
                AE2LTEmiCategories.LARGE_OVERLOAD_FACTORY,
                ResourceLocation.fromNamespaceAndPath(
                        AE2LightningTech.MODID, "/large_factory_recipe/" + recipe.idPath()),
                WIDTH,
                HEIGHT);
        this.recipe = recipe;
        this.displayInputs = recipe.inputs().stream().map(EmiLargeOverloadFactoryRecipe::toInput).toList();
        this.inputs.addAll(this.displayInputs);

        this.displayOutputs = recipe.outputs().stream().map(EmiLargeOverloadFactoryRecipe::toOutput).toList();
        this.outputs.addAll(this.displayOutputs);

        this.catalystIngredient = recipe.catalysts().isEmpty()
                ? EmiStack.EMPTY
                : EmiIngredient.of(recipe.catalysts().stream().map(EmiStack::of).toList());
        if (!catalystIngredient.isEmpty()) {
            this.catalysts.add(catalystIngredient);
        }

        this.requiredCoreStack = recipe.requiredCore().isEmpty()
                ? EmiStack.EMPTY
                : EmiStack.of(recipe.requiredCore());
        if (!requiredCoreStack.isEmpty()) {
            this.catalysts.add(requiredCoreStack);
        }
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        // AE2-styled base panel.
        widgets.addTexture(TEXTURE, 0, 0, WIDTH, HEIGHT, 0, 0);

        // Optional hanging frames and single/multi output frame.
        if (!catalystIngredient.isEmpty()) {
            widgets.addTexture(TEXTURE, 79, 6, 22, 24, 176, 40);
        }
        if (!requiredCoreStack.isEmpty()) {
            widgets.addTexture(TEXTURE, 79, 34, 22, 24, 176, 14);
        }
        boolean multi = displayOutputs.size() > 1;
        if (multi) {
            widgets.addTexture(TEXTURE, 122, 12, 40, 40, 176, 92);
        } else {
            widgets.addTexture(TEXTURE, 127, 20, 24, 24, 176, 66);
        }

        // Animated progress arrow fill.
        widgets.addAnimatedTexture(TEXTURE, 75, 27, 36, 10, 176, 0, 2_000, true, false, false);

        int visibleInputs = Math.min(MAX_VISIBLE_INPUTS, displayInputs.size());
        for (int i = 0; i < visibleInputs; i++) {
            int x = INPUT_START_X + (i % 3) * SLOT_SPACING;
            int y = INPUT_START_Y + (i / 3) * SLOT_SPACING;
            if (recipe.inputs().get(i) instanceof LargeFactoryDisplayRecipe.ItemInput) {
                EmiRecipeWidgets.addLargeStackSlot(widgets, displayInputs.get(i), x, y).drawBack(false);
            } else {
                EmiRecipeWidgets.addSlot(widgets, displayInputs.get(i), x, y).drawBack(false);
            }
        }

        if (!catalystIngredient.isEmpty()) {
            EmiRecipeWidgets.addSlot(widgets, catalystIngredient, 82, 9)
                    .drawBack(false)
                    .catalyst(true)
                    .appendTooltip(Component.translatable("jei.ae2lt.crystal_catalyzer.catalyst_kept")
                            .withStyle(ChatFormatting.GRAY));
        }

        if (!requiredCoreStack.isEmpty()) {
            var hintKey = recipe.isFirmament()
                    ? "jei.ae2lt.large_overload_factory.firmament_core"
                    : "jei.ae2lt.large_overload_factory.core_required";
            EmiRecipeWidgets.addSlot(widgets, requiredCoreStack, 82, 39)
                    .drawBack(false)
                    .catalyst(true)
                    .appendTooltip(Component.translatable(hintKey).withStyle(ChatFormatting.AQUA));
        }

        int visibleOutputs = Math.min(MAX_VISIBLE_OUTPUTS, displayOutputs.size());
        for (int i = 0; i < visibleOutputs; i++) {
            int x = multi ? 125 + (i % 2) * SLOT_SPACING : 131;
            int y = multi ? 15 + (i / 2) * SLOT_SPACING : 24;
            if (recipe.outputs().get(i) instanceof LargeFactoryDisplayRecipe.ItemOutput) {
                EmiRecipeWidgets.addLargeStackSlot(widgets, displayOutputs.get(i), x, y)
                        .drawBack(false)
                        .recipeContext(this);
            } else {
                EmiRecipeWidgets.addSlot(widgets, displayOutputs.get(i), x, y)
                        .drawBack(false)
                        .recipeContext(this);
            }
        }

        EmiRecipeWidgets.centeredText(
                widgets,
                Component.translatable("jei.ae2lt.overload_processing.energy",
                        EmiRecipeWidgets.compactEnergy(recipe.energy())),
                WIDTH / 2,
                68);
        EmiRecipeWidgets.centeredText(
                widgets,
                LargeOverloadFactoryCategory.lightningText(recipe),
                WIDTH / 2,
                79);
    }

    @Override
    public boolean supportsRecipeTree() {
        return false;
    }

    private static EmiIngredient toInput(LargeFactoryDisplayRecipe.DisplayInput input) {
        if (input instanceof LargeFactoryDisplayRecipe.ItemInput itemInput) {
            if (itemInput.stacks().size() == 1) {
                return EmiStack.of(itemInput.stacks().getFirst()).setAmount(itemInput.amount());
            }
            return EmiIngredient.of(
                    itemInput.stacks().stream().map(s -> EmiStack.of(s, 1)).toList(),
                    itemInput.amount());
        }
        var fluidInput = (LargeFactoryDisplayRecipe.FluidInput) input;
        if (fluidInput.stacks().size() == 1) {
            return EmiRecipeWidgets.fluid(fluidInput.stacks().getFirst()).setAmount(fluidInput.amount());
        }
        return EmiIngredient.of(
                fluidInput.stacks().stream()
                        .map(f -> EmiStack.of(f.getFluid(), f.getComponentsPatch(), 1))
                        .toList(),
                fluidInput.amount());
    }

    private static EmiStack toOutput(LargeFactoryDisplayRecipe.DisplayOutput output) {
        if (output instanceof LargeFactoryDisplayRecipe.ItemOutput itemOutput) {
            return EmiStack.of(itemOutput.stack()).setAmount(itemOutput.amount());
        }
        var fluidOutput = (LargeFactoryDisplayRecipe.FluidOutput) output;
        return EmiRecipeWidgets.fluid(fluidOutput.stack()).setAmount(fluidOutput.amount());
    }
}
