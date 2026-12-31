package com.moakiee.ae2lt.integration.jei.category;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines.Page;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class ArcProcessingCategory implements IRecipeCategory<Page> {
    public static final RecipeType<Page> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "arc_processing", Page.class);

    private final IDrawable icon;

    public ArcProcessingCategory(IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(ArcRegistration.ARC_DISCHARGER.get()));
    }

    @Override
    public RecipeType<Page> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.ae2lt.arc_processing.title");
    }

    @Override
    public int getWidth() {
        return ArcProcessingDisplayLines.WIDTH;
    }

    @Override
    public int getHeight() {
        return ArcProcessingDisplayLines.HEIGHT;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Page page, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 42, 4).setStandardSlotBackground().addItemStack(page.input());
        if (!page.output().isEmpty()) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, 108, 4).setStandardSlotBackground().addItemStack(page.output());
        }
        for (int i = 0; i < page.columns().size(); i++) {
            var col = page.columns().get(i);
            builder.addSlot(RecipeIngredientRole.INPUT, page.x(i) - 8, 86).setStandardSlotBackground()
                    .addItemStack(ArcProcessingDisplayLines.stack(col.input()));
            var out = ArcProcessingDisplayLines.stack(col.output());
            if (!out.isEmpty()) builder.addSlot(RecipeIngredientRole.OUTPUT, page.x(i) - 8, 117)
                    .setStandardSlotBackground().addItemStack(out);
        }
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, Page page, IFocusGroup focuses) {
        if (!page.output().isEmpty()) builder.addRecipeArrow().setPosition(72, 4);
    }

    @Override
    public void draw(Page page, IRecipeSlotsView slots, GuiGraphicsExtractor gui, double mouseX, double mouseY) {
        page.draw(gui);
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, Page page, IRecipeSlotsView slots, double mouseX, double mouseY) {
        if (mouseX >= Page.WARNING_LEFT && mouseX < Page.WARNING_LEFT + Page.WARNING_WIDTH
                && mouseY >= Page.WARNING_TOP && mouseY < Page.WARNING_TOP + Page.WARNING_HEIGHT) {
            tooltip.addAll(page.warningTooltip());
        }
    }
}
