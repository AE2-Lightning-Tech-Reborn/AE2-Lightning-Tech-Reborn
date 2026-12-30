package com.moakiee.ae2lt.client.compat;

import java.util.Set;
import java.util.TreeSet;

import appeng.menu.SlotSemantics;
import com.illusivesoulworks.polymorph.api.client.widgets.PlayerRecipesWidget;
import com.illusivesoulworks.polymorph.api.common.base.IRecipePair;
import com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuRecipeSelection;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Optional recipe-data and selection adapter; the terminal root owns every button. */
final class TianshuPatternTerminalWidget extends PlayerRecipesWidget {
    private final TianshuPatternEncodingTermScreen<?> screen;

    TianshuPatternTerminalWidget(TianshuPatternEncodingTermScreen<?> screen) {
        super(screen, screen.getMenu().getSlots(SlotSemantics.CRAFTING_RESULT).getFirst());
        this.screen = screen;
    }

    @Override
    public void initChildWidgets() {
        // Do not create Polymorph's separate selector or output widgets.
        screen.recipeSelection().resetRecipes();
    }

    @Override
    public void setRecipesList(Set<IRecipePair> recipes, ResourceLocation selected) {
        var choices = new TreeSet<>(recipes).stream()
                .filter(recipe -> !recipe.getOutput().isEmpty())
                .map(recipe -> new TianshuRecipeSelection.Recipe(recipe.getResourceLocation(), recipe.getOutput()))
                .toList();
        screen.recipeSelection().setRecipes(choices, selected, recipes.size() > 1, this::selectRecipe);
    }

    @Override
    public void highlightRecipe(ResourceLocation id) {
        screen.recipeSelection().highlight(id);
    }

    @Override
    public void selectRecipe(ResourceLocation id) {
        super.selectRecipe(id);
        screen.getMenu().getPlayer().level().getRecipeManager().byKey(id)
                .ifPresent(recipe -> screen.getMenu().refreshPolymorphRecipe());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Rendered once by the terminal's existing LDLib tree.
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false; // Input is handled once by the terminal tree, including modal dismissal.
    }
}
