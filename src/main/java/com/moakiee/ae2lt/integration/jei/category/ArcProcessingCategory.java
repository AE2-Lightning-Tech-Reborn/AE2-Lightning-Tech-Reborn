package com.moakiee.ae2lt.integration.jei.category;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.engine.ArcPreheatSpec;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * JEI category automatically rendering ae2lt:arc_processing datapack recipes:
 * input blank -> output product (+ optional scorched waste), arc length tier,
 * surge pulse, orthogonal axes, preheat/hold timing, and formed topological behavior.
 */
public class ArcProcessingCategory implements IRecipeCategory<ArcProcessingRecipe> {
    public static final RecipeType<ArcProcessingRecipe> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "arc_processing", ArcProcessingRecipe.class);

    private static final int WIDTH = 172;
    private static final int HEIGHT = 82;

    private final IDrawable icon;

    public ArcProcessingCategory(IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(ArcRegistration.ARC_DISCHARGER.get()));
    }

    @Override
    public RecipeType<ArcProcessingRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.ae2lt.arc_processing.title");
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
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ArcProcessingRecipe recipe, IFocusGroup focuses) {
        Block inBlock = recipe.resolveInputBlock();
        Block outBlock = recipe.resolveOutputBlock();
        if (inBlock != null) {
            builder.addSlot(RecipeIngredientRole.INPUT, 10, 10)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(inBlock));
        }
        if (outBlock != null) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, 144, 10)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(outBlock));
        }
        Block scorched = recipe.resolveScorchedBlock();
        if (scorched != null) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, 144, 58)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(scorched));
        }
    }

    @Override
    public void draw(ArcProcessingRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics gui, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        // Subtle dark arc header strip & arrow
        gui.fill(34, 16, 136, 20, 0xFF38BDF8);
        gui.drawString(font, ">>>", 76, 8, 0xFF0284C7, false);

        int y = 32;
        Component lenLine = Component.translatable("jei.ae2lt.arc_processing.length",
                recipe.minLength(),
                recipe.minAxes(),
                recipe.requireSurge() ? Component.translatable("jei.ae2lt.arc_processing.surge_yes") : Component.empty());
        gui.drawString(font, lenLine, 6, y, 0xFF202020, false);
        y += 12;

        ArcPreheatSpec preheat = recipe.preheat();
        if (preheat != null) {
            gui.drawString(font, Component.translatable("jei.ae2lt.arc_processing.preheat",
                    preheat.minLength(), preheat.maxLength(), preheat.ticks(), preheat.maxHold()),
                    6, y, 0xFF7C2D12, false);
            y += 12;
        } else if (recipe.coldGapExempt()) {
            gui.drawString(font, Component.translatable("jei.ae2lt.arc_processing.cold_exempt"),
                    6, y, 0xFF0369A1, false);
            y += 12;
        }

        if (recipe.allowSteppedAxes()) {
            gui.drawString(font, Component.translatable("jei.ae2lt.arc_processing.stepped_axes"),
                    6, y, 0xFF047857, false);
            y += 12;
        }

        Component behavior = Component.translatable("jei.ae2lt.arc_processing.behavior."
                + recipe.productBehavior().getSerializedName());
        gui.drawString(font, behavior, 6, Math.min(y, 68), 0xFF4338CA, false);
    }
}
