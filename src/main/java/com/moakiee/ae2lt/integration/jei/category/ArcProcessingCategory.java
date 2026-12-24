package com.moakiee.ae2lt.integration.jei.category;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * Clean, standard-styled JEI category for ae2lt:arc_processing recipes.
 * Matches AE2LT's TeslaCoilCategory aesthetics with symmetric top slots, animated progress arrow,
 * and centered concise condition lines without overlap.
 */
public class ArcProcessingCategory implements IRecipeCategory<ArcProcessingRecipe> {
    public static final RecipeType<ArcProcessingRecipe> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "arc_processing", ArcProcessingRecipe.class);

    private static final int WIDTH = 168;
    private static final int HEIGHT = 76;
    private static final int TEXT_COLOR = 0x404040;
    private static final int MUTED_COLOR = 0x6E6E6E;

    private static final ResourceLocation ARROW_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/crystal_catalyzer.png");
    private static final int ARROW_U = 176;
    private static final int ARROW_V = 18;
    private static final int ARROW_W = 35;
    private static final int ARROW_H = 10;
    private static final long PROCESS_CYCLE_MS = 1600L;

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
        Block scorched = recipe.resolveScorchedBlock();
        boolean hasScorched = scorched != null;

        int inX = hasScorched ? 16 : 34;
        int outX = hasScorched ? 92 : 116;

        if (inBlock != null) {
            builder.addSlot(RecipeIngredientRole.INPUT, inX, 8)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(inBlock));
        }
        if (outBlock != null) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, outX, 8)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(outBlock));
        }
        if (hasScorched) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, 134, 8)
                    .setStandardSlotBackground()
                    .addItemStack(new ItemStack(scorched))
                    .addRichTooltipCallback((view, tooltip) ->
                            tooltip.add(Component.translatable("jei.ae2lt.arc_processing.scorched_tip")
                                    .withStyle(ChatFormatting.GRAY)));
        }
    }

    @Override
    public void draw(ArcProcessingRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics gui, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        boolean hasScorched = recipe.resolveScorchedBlock() != null;

        int arrowX = hasScorched ? 45 : 66;
        drawAnimatedArrow(gui, arrowX, 11);

        if (hasScorched) {
            gui.drawString(font, "/", 119, 12, MUTED_COLOR, false);
        }

        List<Component> lines = ArcProcessingDisplayLines.build(recipe);
        int lineStep = 11;
        int blockH = lines.size() * lineStep - 2;
        int startY = 30 + Math.max(0, (44 - blockH) / 2);
        for (int i = 0; i < lines.size(); i++) {
            Component line = lines.get(i);
            int x = (WIDTH - font.width(line)) / 2;
            gui.drawString(font, line, Math.max(4, x), startY + i * lineStep, TEXT_COLOR, false);
        }
    }

    private static void drawAnimatedArrow(GuiGraphics gui, int x, int y) {
        long elapsed = Util.getMillis() % PROCESS_CYCLE_MS;
        int fillW = Mth.clamp((int) Math.ceil((elapsed / (double) PROCESS_CYCLE_MS) * ARROW_W), 0, ARROW_W);
        if (fillW > 0) {
            gui.blit(ARROW_TEXTURE, x, y, ARROW_U, ARROW_V, fillW, ARROW_H, 256, 256);
        }
    }
}
