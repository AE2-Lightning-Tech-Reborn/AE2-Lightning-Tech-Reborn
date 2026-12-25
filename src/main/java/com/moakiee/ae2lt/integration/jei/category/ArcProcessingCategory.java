package com.moakiee.ae2lt.integration.jei.category;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * Clean, standard-styled JEI category for ae2lt:arc_processing recipes.
 * Uses native JEI slots and recipe arrow with symmetric layout and centered condition lines.
 */
public class ArcProcessingCategory implements IRecipeCategory<ArcProcessingRecipe> {
    public static final RecipeType<ArcProcessingRecipe> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "arc_processing", ArcProcessingRecipe.class);

    private static final int WIDTH = 168;
    private static final int HEIGHT = 80;
    private static final int TEXT_COLOR = 0xFF404040;
    private static final int MUTED_COLOR = 0xFF6E6E6E;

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
        Block scorched = recipe.resolveScorchedBlock();
        boolean hasScorched = scorched != null;
        int inputX = hasScorched ? 24 : 42;
        int outputX = hasScorched ? 86 : 108;

        Block blank = recipe.resolveInputBlock();
        Block product = recipe.resolveOutputBlock();
        if (blank != null) {
            builder.addSlot(RecipeIngredientRole.INPUT, inputX, 8)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(blank));
        }
        if (product != null) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, outputX, 8)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(product));
        }
        if (hasScorched) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, 126, 8)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(scorched))
                    .addRichTooltipCallback((slotView, tooltip) -> tooltip.add(
                            Component.translatable("jei.ae2lt.arc_processing.scorched_tip")
                                    .withStyle(ChatFormatting.GRAY)));
        }
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, ArcProcessingRecipe recipe, IFocusGroup focuses) {
        int arrowX = recipe.resolveScorchedBlock() != null ? 52 : 72;
        builder.addRecipeArrow().setPosition(arrowX, 8);
    }

    @Override
    public void draw(
            ArcProcessingRecipe recipe,
            IRecipeSlotsView recipeSlotsView,
            GuiGraphicsExtractor gui,
            double mouseX,
            double mouseY
    ) {
        Font font = Minecraft.getInstance().font;
        if (recipe.resolveScorchedBlock() != null) {
            gui.text(font, "/", 113, 13, MUTED_COLOR, false);
        }

        List<Component> lines = ArcProcessingDisplayLines.build(recipe);
        int lineStep = 11;
        int blockH = lines.size() * lineStep - 2;
        int y = 32 + Math.max(0, (46 - blockH) / 2);
        for (Component line : lines) {
            int w = font.width(line);
            gui.text(font, line, (WIDTH - w) / 2, y, TEXT_COLOR, false);
            y += lineStep;
        }
    }
}
