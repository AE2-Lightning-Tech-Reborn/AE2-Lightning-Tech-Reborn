package com.moakiee.ae2lt.integration.jei.category;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.integration.jei.LargeStackJeiItemRenderer;
import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipe;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRegistration;
import com.moakiee.ae2lt.me.key.LightningKey;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Unified JEI recipe page for all recipes executable by the Large Overload Processing Factory. */
public final class LargeOverloadFactoryCategory implements IRecipeCategory<LargeFactoryDisplayRecipe> {
    public static final RecipeType<LargeFactoryDisplayRecipe> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "large_overload_factory", LargeFactoryDisplayRecipe.class);

    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/large_overload_factory_jei.png");
    public static final int TEXTURE_SIZE = 256;

    public static final int WIDTH = 168;
    public static final int HEIGHT = 96;
    private static final int INPUT_START_X = 9;
    private static final int INPUT_START_Y = 6;
    private static final int SLOT_SPACING = 18;
    private static final int MAX_VISIBLE_INPUTS = 9;
    private static final int MAX_VISIBLE_OUTPUTS = 4;

    private static final int PROGRESS_X = 75;
    private static final int PROGRESS_Y = 27;
    private static final int PROGRESS_W = 36;
    private static final int PROGRESS_H = 10;
    private static final long PROGRESS_CYCLE_MS = 2_000L;

    private static final int CATALYST_FRAME_X = 82;
    private static final int CATALYST_FRAME_Y = 3;
    private static final int CATALYST_SLOT_X = 85;
    private static final int CATALYST_SLOT_Y = 6;

    private static final int CORE_FRAME_X = 82;
    private static final int CORE_FRAME_Y = 34;
    private static final int CORE_SLOT_X = 85;
    private static final int CORE_SLOT_Y = 42;

    private static final int SINGLE_OUTPUT_FRAME_X = 127;
    private static final int SINGLE_OUTPUT_FRAME_Y = 20;
    private static final int SINGLE_OUTPUT_SLOT_X = 131;
    private static final int SINGLE_OUTPUT_SLOT_Y = 24;

    private static final int MULTI_OUTPUT_FRAME_X = 122;
    private static final int MULTI_OUTPUT_FRAME_Y = 12;
    private static final int MULTI_OUTPUT_SLOT_X = 125;
    private static final int MULTI_OUTPUT_SLOT_Y = 15;

    private static final int ENERGY_TEXT_Y = 68;
    private static final int LIGHTNING_TEXT_Y = 79;
    private static final int TEXT_COLOR = 0xFF404040;

    private final IDrawable icon;

    public LargeOverloadFactoryCategory(IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(
                new ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER)));
    }

    @Override
    public RecipeType<LargeFactoryDisplayRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.ae2lt.large_overload_factory.title");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, LargeFactoryDisplayRecipe recipe, IFocusGroup focuses) {
        var inputs = recipe.inputs();
        for (int i = 0; i < inputs.size(); i++) {
            var input = inputs.get(i);
            if (i < MAX_VISIBLE_INPUTS) {
                int x = INPUT_START_X + (i % 3) * SLOT_SPACING;
                int y = INPUT_START_Y + (i / 3) * SLOT_SPACING;
                var slot = builder.addSlot(RecipeIngredientRole.INPUT, x, y);
                if (input instanceof LargeFactoryDisplayRecipe.ItemInput itemInput) {
                    slot.setCustomRenderer(VanillaTypes.ITEM_STACK, LargeStackJeiItemRenderer.INSTANCE)
                            .addItemStacks(itemInput.stacks())
                            .addRichTooltipCallback((view, tooltip) ->
                                    LargeStackCountRenderer.appendCountTooltip(tooltip, itemInput.amount()));
                } else if (input instanceof LargeFactoryDisplayRecipe.FluidInput fluidInput) {
                    slot.setFluidRenderer(Math.max(1, (int) Math.min(Integer.MAX_VALUE, fluidInput.amount())), false, 16, 16)
                            .addIngredients(NeoForgeTypes.FLUID_STACK, fluidInput.stacks());
                }
            } else {
                var hidden = builder.addInvisibleIngredients(RecipeIngredientRole.INPUT);
                if (input instanceof LargeFactoryDisplayRecipe.ItemInput itemInput) {
                    hidden.addItemStacks(itemInput.stacks());
                } else if (input instanceof LargeFactoryDisplayRecipe.FluidInput fluidInput) {
                    hidden.addIngredients(NeoForgeTypes.FLUID_STACK, fluidInput.stacks());
                }
            }
        }

        if (!recipe.catalysts().isEmpty()) {
            builder.addSlot(RecipeIngredientRole.CATALYST, CATALYST_SLOT_X, CATALYST_SLOT_Y)
                    .addItemStacks(recipe.catalysts())
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable("jei.ae2lt.large_overload_factory.crystal_hatch_catalyst")
                                    .withStyle(ChatFormatting.GRAY)));
        }

        if (!recipe.requiredCore().isEmpty()) {
            var hintKey = recipe.isFirmament()
                    ? "jei.ae2lt.large_overload_factory.firmament_core"
                    : "jei.ae2lt.large_overload_factory.core_required";
            builder.addSlot(RecipeIngredientRole.CATALYST, CORE_SLOT_X, CORE_SLOT_Y)
                    .addItemStack(recipe.requiredCore())
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable(hintKey).withStyle(ChatFormatting.AQUA)));
        }

        var outputs = recipe.outputs();
        boolean multi = outputs.size() > 1;
        for (int i = 0; i < outputs.size(); i++) {
            var output = outputs.get(i);
            if (i < MAX_VISIBLE_OUTPUTS) {
                int x = multi ? MULTI_OUTPUT_SLOT_X + (i % 2) * SLOT_SPACING : SINGLE_OUTPUT_SLOT_X;
                int y = multi ? MULTI_OUTPUT_SLOT_Y + (i / 2) * SLOT_SPACING : SINGLE_OUTPUT_SLOT_Y;
                var slot = builder.addSlot(RecipeIngredientRole.OUTPUT, x, y);
                if (output instanceof LargeFactoryDisplayRecipe.ItemOutput itemOutput) {
                    slot.setCustomRenderer(VanillaTypes.ITEM_STACK, LargeStackJeiItemRenderer.INSTANCE)
                            .addItemStack(itemOutput.stack())
                            .addRichTooltipCallback((view, tooltip) ->
                                    LargeStackCountRenderer.appendCountTooltip(tooltip, itemOutput.amount()));
                } else if (output instanceof LargeFactoryDisplayRecipe.FluidOutput fluidOutput) {
                    slot.setFluidRenderer(Math.max(1, (int) Math.min(Integer.MAX_VALUE, fluidOutput.amount())), false, 16, 16)
                            .addIngredient(NeoForgeTypes.FLUID_STACK, fluidOutput.stack());
                }
            } else {
                var hidden = builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT);
                if (output instanceof LargeFactoryDisplayRecipe.ItemOutput itemOutput) {
                    hidden.addItemStack(itemOutput.stack());
                } else if (output instanceof LargeFactoryDisplayRecipe.FluidOutput fluidOutput) {
                    hidden.addIngredient(NeoForgeTypes.FLUID_STACK, fluidOutput.stack());
                }
            }
        }
    }

    @Override
    public void draw(
            LargeFactoryDisplayRecipe recipe,
            IRecipeSlotsView recipeSlotsView,
            GuiGraphics guiGraphics,
            double mouseX,
            double mouseY) {
        // AE2-styled base panel.
        guiGraphics.blit(TEXTURE, 0, 0, 0, 0, WIDTH, HEIGHT, TEXTURE_SIZE, TEXTURE_SIZE);

        // Optional hanging slots & single/multi output frames.
        if (!recipe.catalysts().isEmpty()) {
            guiGraphics.blit(TEXTURE, CATALYST_FRAME_X, CATALYST_FRAME_Y, 176, 43, 22, 27, TEXTURE_SIZE, TEXTURE_SIZE);
        }
        if (!recipe.requiredCore().isEmpty()) {
            guiGraphics.blit(TEXTURE, CORE_FRAME_X, CORE_FRAME_Y, 176, 14, 22, 27, TEXTURE_SIZE, TEXTURE_SIZE);
        }
        if (recipe.outputs().size() > 1) {
            guiGraphics.blit(TEXTURE, MULTI_OUTPUT_FRAME_X, MULTI_OUTPUT_FRAME_Y, 176, 98, 40, 40,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        } else {
            guiGraphics.blit(TEXTURE, SINGLE_OUTPUT_FRAME_X, SINGLE_OUTPUT_FRAME_Y, 176, 72, 24, 24,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        }

        // Animated progress arrow fill.
        float progress = (Util.getMillis() % PROGRESS_CYCLE_MS) / (float) PROGRESS_CYCLE_MS;
        int fillWidth = Mth.clamp(Math.round(progress * PROGRESS_W), 0, PROGRESS_W);
        if (fillWidth > 0) {
            guiGraphics.blit(TEXTURE, PROGRESS_X, PROGRESS_Y, 176, 0, fillWidth, PROGRESS_H,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        }

        var font = Minecraft.getInstance().font;
        if (recipe.inputs().size() > MAX_VISIBLE_INPUTS) {
            String badge = "+" + (recipe.inputs().size() - MAX_VISIBLE_INPUTS);
            guiGraphics.drawString(font, badge, 66, 52, 0xFF2A5B84, false);
        }
        if (recipe.outputs().size() > MAX_VISIBLE_OUTPUTS) {
            String badge = "+" + (recipe.outputs().size() - MAX_VISIBLE_OUTPUTS);
            guiGraphics.drawString(font, badge, 142 - font.width(badge) / 2, 54, 0xFF2A5B84, false);
        }

        Component energyText = Component.translatable(
                "jei.ae2lt.overload_processing.energy", compactEnergy(recipe.energy()));
        guiGraphics.drawString(font, energyText, (WIDTH - font.width(energyText)) / 2, ENERGY_TEXT_Y, TEXT_COLOR, false);

        Component lightningText = lightningText(recipe);
        guiGraphics.drawString(font, lightningText, (WIDTH - font.width(lightningText)) / 2, LIGHTNING_TEXT_Y, TEXT_COLOR, false);
    }

    @Override
    public void getTooltip(
            ITooltipBuilder tooltip,
            LargeFactoryDisplayRecipe recipe,
            IRecipeSlotsView recipeSlotsView,
            double mouseX,
            double mouseY) {
        if (recipe.inputs().size() > MAX_VISIBLE_INPUTS && mouseX >= 64 && mouseX <= 81 && mouseY >= 49 && mouseY <= 62) {
            tooltip.add(Component.translatable("jei.ae2lt.large_overload_factory.extra_inputs",
                    recipe.inputs().size() - MAX_VISIBLE_INPUTS).withStyle(ChatFormatting.AQUA));
            for (int i = MAX_VISIBLE_INPUTS; i < recipe.inputs().size(); i++) {
                tooltip.add(describeInput(recipe.inputs().get(i)));
            }
        } else if (recipe.outputs().size() > MAX_VISIBLE_OUTPUTS && mouseX >= 122 && mouseX <= 162 && mouseY >= 52 && mouseY <= 63) {
            tooltip.add(Component.translatable("jei.ae2lt.large_overload_factory.extra_outputs",
                    recipe.outputs().size() - MAX_VISIBLE_OUTPUTS).withStyle(ChatFormatting.AQUA));
            for (int i = MAX_VISIBLE_OUTPUTS; i < recipe.outputs().size(); i++) {
                tooltip.add(describeOutput(recipe.outputs().get(i)));
            }
        }
    }

    private static Component describeInput(LargeFactoryDisplayRecipe.DisplayInput input) {
        if (input instanceof LargeFactoryDisplayRecipe.ItemInput item) {
            return Component.literal("• ").append(item.stacks().getFirst().getHoverName())
                    .append(" ×" + item.amount()).withStyle(ChatFormatting.GRAY);
        }
        var fluid = (LargeFactoryDisplayRecipe.FluidInput) input;
        return Component.literal("• ").append(fluid.stacks().getFirst().getHoverName())
                .append(" " + fluid.amount() + " mB").withStyle(ChatFormatting.GRAY);
    }

    private static Component describeOutput(LargeFactoryDisplayRecipe.DisplayOutput output) {
        if (output instanceof LargeFactoryDisplayRecipe.ItemOutput item) {
            return Component.literal("• ").append(item.stack().getHoverName())
                    .append(" ×" + item.amount()).withStyle(ChatFormatting.GRAY);
        }
        var fluid = (LargeFactoryDisplayRecipe.FluidOutput) output;
        return Component.literal("• ").append(fluid.stack().getHoverName())
                .append(" " + fluid.amount() + " mB").withStyle(ChatFormatting.GRAY);
    }

    public static Component lightningText(LargeFactoryDisplayRecipe recipe) {
        long hv = recipe.highVoltage();
        long ehv = recipe.extremeHighVoltage();
        if (hv > 0 && ehv > 0) {
            return Component.translatable("jei.ae2lt.large_overload_factory.lightning_mixed", hv, ehv);
        }
        if (ehv > 0) {
            return Component.translatable("jei.ae2lt.overload_processing.lightning",
                    ehv, tierName(LightningKey.Tier.EXTREME_HIGH_VOLTAGE));
        }
        return Component.translatable("jei.ae2lt.overload_processing.lightning",
                hv, tierName(LightningKey.Tier.HIGH_VOLTAGE));
    }

    private static Component tierName(LightningKey.Tier tier) {
        return Component.translatable(tier == LightningKey.Tier.EXTREME_HIGH_VOLTAGE
                ? "ae2lt.gui.lightning_simulation.tier.extreme_high_voltage"
                : "ae2lt.gui.lightning_simulation.tier.high_voltage");
    }

    private static String compactEnergy(long energy) {
        if (energy >= 1_000_000_000L) return compactValue(energy / 1_000_000_000D, "G");
        if (energy >= 1_000_000L) return compactValue(energy / 1_000_000D, "M");
        if (energy >= 1_000L) return compactValue(energy / 1_000D, "k");
        return Long.toString(energy);
    }

    private static String compactValue(double value, String suffix) {
        double rounded = Math.round(value * 10.0D) / 10.0D;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.0001D) {
            return Long.toString(Math.round(rounded)) + suffix;
        }
        return rounded + suffix;
    }
}
