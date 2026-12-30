package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.ArrayList;
import java.util.List;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.Mode;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipe;
import com.moakiee.ae2lt.me.key.LightningKey;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Shared machine artwork and displayed recipe data; ingredient widgets remain viewer-owned. */
public final class MachineRecipeDecor {
    public static final int TEXT_COLOR = 0x404040;
    public static final int CRYSTAL_WIDTH = 128;
    public static final int CRYSTAL_HEIGHT = 104;
    public static final int OVERLOAD_WIDTH = 168;
    public static final int OVERLOAD_HEIGHT = 90;
    public static final int OVERLOAD_FLUID_HEIGHT = 54;
    public static final TextLayout CRYSTAL_TEXT = new TextLayout(64, 10, 1);

    private static final ResourceLocation CRYSTAL_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/crystal_catalyzer.png");
    private static final ResourceLocation OVERLOAD_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/overload_processing_factory.png");
    private static final TextLayout OVERLOAD_TEXT = new TextLayout(70, 10, 1);
    private static final int FIRST_TICK_PIXELS = 5;

    private MachineRecipeDecor() {}

    public static RecipeDecor crystal(CrystalCatalyzerRecipe recipe) {
        return crystalForeground(crystalBackground(RecipeDecor.of(CRYSTAL_WIDTH, CRYSTAL_HEIGHT)),
                recipe, CRYSTAL_TEXT);
    }

    public static RecipeDecor crystalBackground(RecipeDecor decor) {
        return decor.texture(CRYSTAL_TEXTURE, 0, 0, CRYSTAL_WIDTH, 62, 22, 14);
    }

    public static RecipeDecor crystalForeground(RecipeDecor decor, CrystalCatalyzerRecipe recipe, TextLayout text) {
        int cycleSeconds = recipe.mode() == Mode.CRYSTAL ? 1 : 2;
        decor.processArrow(CRYSTAL_TEXTURE, 52, 19, 35, 10, 176, 18, cycleSeconds * 1_000L);
        return text.draw(decor,
                Component.translatable("jei.ae2lt.crystal_catalyzer.energy", compactEnergy(recipe.energyPerCycle())),
                Component.translatable("jei.ae2lt.crystal_catalyzer.time",
                        Component.translatable(recipe.mode().translationKey()), cycleSeconds + "s"),
                Component.translatable("jei.ae2lt.crystal_catalyzer.lightning",
                        recipe.lightningCost(), tierName(recipe.lightningTier())),
                Component.translatable("jei.ae2lt.crystal_catalyzer.matrix_note",
                        CrystalCatalyzerBlockEntity.MATRIX_OUTPUT_MULTIPLIER));
    }

    public static RecipeDecor overload(OverloadProcessingRecipe recipe) {
        return overloadForeground(overloadBackground(RecipeDecor.of(OVERLOAD_WIDTH, OVERLOAD_HEIGHT)), recipe);
    }

    public static RecipeDecor overloadBackground(RecipeDecor decor) {
        return decor.texture(OVERLOAD_TEXTURE, 0, 0, OVERLOAD_WIDTH, 68, 4, 14);
    }

    public static RecipeDecor overloadForeground(RecipeDecor decor, OverloadProcessingRecipe recipe) {
        decor.processArrow(OVERLOAD_TEXTURE, 80, 32, 31, 10, 176, 18, 2_000L);
        return OVERLOAD_TEXT.draw(decor,
                Component.translatable("jei.ae2lt.overload_processing.energy", compactEnergy(recipe.totalEnergy())),
                Component.translatable("jei.ae2lt.overload_processing.lightning",
                        recipe.lightningCost(), tierName(recipe.lightningTier())));
    }

    public static List<Component> crystalFluidTooltip(CrystalCatalyzerRecipe recipe) {
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable("jei.ae2lt.crystal_catalyzer.fluid_fixed", recipe.fluidInput().getAmount()));
        if (!recipe.isWaterRecipe() || recipe.mode() != Mode.CRYSTAL) {
            lines.add(Component.translatable("jei.ae2lt.crystal_catalyzer.normal_only"));
        }
        return lines;
    }

    public static List<Component> crystalCatalystTooltip(CrystalCatalyzerRecipe recipe) {
        return List.of(Component.translatable("jei.ae2lt.crystal_catalyzer.catalyst_kept"),
                Component.translatable("jei.ae2lt.crystal_catalyzer.catalyst_parallel", Math.max(1, recipe.catalystCount())));
    }

    public static Component crystalOutputTooltip() {
        return Component.translatable("jei.ae2lt.crystal_catalyzer.output_parallel");
    }

    public static int overloadFluidCapacity(int amount, int tankCapacity) {
        if (amount <= 0) {
            return Math.max(1, tankCapacity);
        }
        long tickFloorCapacity = Math.max(1L, (long) amount * OVERLOAD_FLUID_HEIGHT / FIRST_TICK_PIXELS);
        return (int) Math.min(tankCapacity, tickFloorCapacity);
    }

    public static Component tierName(LightningKey.Tier tier) {
        return Component.translatable(tier == LightningKey.Tier.EXTREME_HIGH_VOLTAGE
                ? "ae2lt.gui.lightning_simulation.tier.extreme_high_voltage"
                : "ae2lt.gui.lightning_simulation.tier.high_voltage");
    }

    public static String compactEnergy(long energy) {
        if (energy >= 1_000_000L) {
            return compactValue(energy / 1_000_000D, "m");
        }
        if (energy >= 1_000L) {
            return compactValue(energy / 1_000D, "k");
        }
        return Long.toString(energy);
    }

    private static String compactValue(double value, String suffix) {
        double rounded = Math.round(value * 10.0D) / 10.0D;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.0001D) {
            return Long.toString(Math.round(rounded)) + suffix;
        }
        return rounded + suffix;
    }

    public record TextLayout(int firstY, int spacing, float scale) {
        private RecipeDecor draw(RecipeDecor decor, Component... lines) {
            int y = firstY;
            for (var line : lines) {
                if (scale == 1) {
                    decor.centeredText(line, y, TEXT_COLOR);
                } else {
                    decor.scaledCenteredText(line, y, spacing, TEXT_COLOR, scale);
                }
                y += spacing;
            }
            return decor;
        }
    }
}
