package com.moakiee.ae2lt.integration.recipeviewer;

import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public final class ArcProcessingDisplayLines {
    private ArcProcessingDisplayLines() {}

    public static List<Component> build(ArcProcessingRecipe recipe) {
        List<Component> lines = new ArrayList<>();
        recipe.program().states().forEach((name, stage) -> {
            for (var t : stage.transitions()) {
                var lengths = t.groups().stream().map(g -> g.min() + "–" + g.max()).toList();
                lines.add(Component.literal(name + " " + lengths + " ×" + t.ticks() + " → " + (t.next() == null ? "∅" : t.next())));
            }
        });
        return List.copyOf(lines);
    }
}
