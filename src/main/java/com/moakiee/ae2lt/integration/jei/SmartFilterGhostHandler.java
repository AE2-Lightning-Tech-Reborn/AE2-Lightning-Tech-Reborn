package com.moakiee.ae2lt.integration.jei;

import com.moakiee.ae2lt.client.tianshu.SmartFilterSamplePanel;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import appeng.api.stacks.*;
import net.minecraftforge.fluids.FluidStack;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;

final class SmartFilterGhostHandler implements IGhostIngredientHandler<SmartFilterSamplePanel> {
    private record Layout(Class<? extends Screen> screenClass, int guiLeft, int guiTop, int guiXSize, int guiYSize,
                          int screenWidth, int screenHeight) implements IGuiProperties {
        @Override public Class<? extends Screen> getScreenClass() { return screenClass; }
        @Override public int getGuiLeft() { return guiLeft; }
        @Override public int getGuiTop() { return guiTop; }
        @Override public int getGuiXSize() { return guiXSize; }
        @Override public int getGuiYSize() { return guiYSize; }
        @Override public int getScreenWidth() { return screenWidth; }
        @Override public int getScreenHeight() { return screenHeight; }
    }

    static IGuiProperties layout(SmartFilterSamplePanel screen) {
        if (screen.width <= 1 || screen.height <= 1) return null;
        var bounds = screen.bounds();
        return new Layout(screen.getClass(), bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight(),
                screen.width, screen.height);
    }

    @Override public <I> List<Target<I>> getTargetsTyped(SmartFilterSamplePanel screen, ITypedIngredient<I> ingredient, boolean start) {
        var stack = mark(ingredient.getIngredient());
        if (!screen.acceptsMark(stack)) return List.of();
        return List.of(new Target<>() {
            @Override public Rect2i getArea() { return screen.target(); }
            @Override public void accept(I value) { screen.mark(mark(value)); }
        });
    }

    static ItemStack mark(Object value) {
        if (value instanceof ItemStack stack) return stack.copy();
        if (value instanceof FluidStack fluid && !fluid.isEmpty()) return GenericStack.wrapInItemStack(AEFluidKey.of(fluid), 1);
        if (value instanceof GenericStack generic) return GenericStack.wrapInItemStack(generic);
        if (value instanceof AEKey key) return GenericStack.wrapInItemStack(key, 1);
        return ItemStack.EMPTY;
    }
    @Override public void onComplete() {}
}
