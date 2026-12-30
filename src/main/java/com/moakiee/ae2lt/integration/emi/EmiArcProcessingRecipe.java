package com.moakiee.ae2lt.integration.emi;

import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines.Page;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;

final class EmiArcProcessingRecipe extends BasicEmiRecipe {
    private final Page page;

    EmiArcProcessingRecipe(Page page) {
        super(AE2LTEmiCategories.ARC_PROCESSING, page.id(), ArcProcessingDisplayLines.WIDTH, ArcProcessingDisplayLines.HEIGHT);
        this.page = page;
        inputs.add(EmiStack.of(page.input()));
        if (!page.output().isEmpty()) outputs.add(EmiStack.of(page.output()));
        for (var col : page.columns()) {
            inputs.add(EmiStack.of(ArcProcessingDisplayLines.stack(col.input())));
            var output = ArcProcessingDisplayLines.stack(col.output());
            if (!output.isEmpty()) outputs.add(EmiStack.of(output));
        }
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        widgets.addDrawable(0, 0, getDisplayWidth(), getDisplayHeight(), (gui, x, y, delta) -> page.draw(gui));
        if (!page.factoryWarning().isEmpty()) {
            widgets.addTooltipText(page.warningTooltip(), Page.WARNING_LEFT, Page.WARNING_TOP, Page.WARNING_WIDTH, Page.WARNING_HEIGHT);
        }
        EmiRecipeWidgets.addSlot(widgets, inputs.getFirst(), 42, 4);
        int next = 0;
        if (!page.output().isEmpty()) {
            widgets.addFillingArrow(72, 4, 1600);
            EmiRecipeWidgets.addSlot(widgets, outputs.get(next++), 108, 4).recipeContext(this);
        }
        for (int i = 0; i < page.columns().size(); i++) {
            EmiRecipeWidgets.addSlot(widgets, inputs.get(i + 1), page.x(i) - 8, 86);
            if (!page.columns().get(i).output().equals(com.moakiee.ae2lt.arc.engine.ArcProgram.AIR))
                EmiRecipeWidgets.addSlot(widgets, outputs.get(next++), page.x(i) - 8, 117).recipeContext(this);
        }
    }
}
