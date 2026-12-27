package com.moakiee.ae2lt.integration.jei;

import com.moakiee.ae2lt.client.tianshu.SmartFilterSamplePanel;
import java.util.List;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;

final class SmartFilterGhostHandler implements IGhostIngredientHandler<SmartFilterSamplePanel> {
    private record Layout(Class<? extends Screen> screenClass, int guiLeft, int guiTop, int guiXSize, int guiYSize,
                          int screenWidth, int screenHeight) implements IGuiProperties {}

    static IGuiProperties layout(SmartFilterSamplePanel screen) {
        if (screen.width <= 1 || screen.height <= 1) return null;
        var bounds = screen.bounds();
        return new Layout(screen.getClass(), bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight(),
                screen.width, screen.height);
    }

    @Override public <I> List<Target<I>> getTargetsTyped(SmartFilterSamplePanel screen, ITypedIngredient<I> ingredient, boolean start) {
        var stack = TianshuCraftingGhostHandler.mark(ingredient.getIngredient());
        if (!screen.acceptsMark(stack)) return List.of();
        return List.of(new Target<>() {
            @Override public Rect2i getArea() { return screen.target(); }
            @Override public void accept(I value) { screen.mark(TianshuCraftingGhostHandler.mark(value)); }
        });
    }

    @Override public void onComplete() {}
}
