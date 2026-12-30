package com.moakiee.ae2lt.integration.recipeviewer;

import com.moakiee.ae2lt.arc.engine.ArcPreheatSpec;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Viewer-neutral condition summary lines shared by JEI and EMI without coupling their classpaths.
 */
public final class ArcProcessingDisplayLines {
    private ArcProcessingDisplayLines() {
    }

    public static List<Component> build(ArcProcessingRecipe recipe) {
        List<Component> lines = new ArrayList<>(4);
        Component surgePart = recipe.requireSurge()
                ? Component.translatable("jei.ae2lt.arc_processing.surge_yes")
                : Component.empty();
        if (recipe.minAxes() > 1) {
            lines.add(Component.translatable(recipe.allowSteppedAxes()
                            ? "jei.ae2lt.arc_processing.length_multi" : "jei.ae2lt.arc_processing.simultaneous",
                    recipe.minLength(), recipe.minAxes(), surgePart));
        } else {
            lines.add(Component.translatable("jei.ae2lt.arc_processing.length_single",
                    recipe.minLength(), surgePart));
        }

        ArcPreheatSpec preheat = recipe.preheat();
        if (preheat != null) {
            lines.add(Component.translatable("jei.ae2lt.arc_processing.preheat",
                    preheat.minLength(), preheat.maxLength(), preheat.ticks(), preheat.maxHold()));
        } else if (recipe.coldGapExempt()) {
            lines.add(Component.translatable("jei.ae2lt.arc_processing.cold_exempt"));
        }

        if (recipe.allowSteppedAxes()) {
            lines.add(Component.translatable("jei.ae2lt.arc_processing.stepped_axes"));
        }

        lines.add(Component.translatable("jei.ae2lt.arc_processing.behavior."
                + recipe.productBehavior().getSerializedName()));
        return lines;
    }
}
