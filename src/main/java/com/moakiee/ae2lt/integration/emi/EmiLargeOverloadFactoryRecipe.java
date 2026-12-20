package com.moakiee.ae2lt.integration.emi;

import java.util.List;

import appeng.api.integrations.emi.EmiStackConverters;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory;
import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipe;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.TextWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Unified EMI recipe page mirroring {@link LargeOverloadFactoryCategory}, extending slot grids seamlessly by rows. */
final class EmiLargeOverloadFactoryRecipe extends BasicEmiRecipe {
    private static final Identifier TEXTURE = LargeOverloadFactoryCategory.TEXTURE;
    private static final int WIDTH = LargeOverloadFactoryCategory.WIDTH;
    private static final int BASE_HEIGHT = LargeOverloadFactoryCategory.HEIGHT;
    private static final int INPUT_COLS = 3;
    private static final int OUTPUT_COLS = 2;
    private static final int BASE_ROWS = 3;
    private static final int SLOT_SPACING = 18;

    private static final int AE2_BG = 0xFFCBCCD4;
    private static final int AE2_SLOT_BG = 0xFFADB0C4;
    private static final int AE2_HI = 0xFFF2F2F2;
    private static final int AE2_FRAME = 0xFF878FA5;
    private static final int AE2_BORDER = 0xFF413F54;
    private static final int AE2_SHADOW = 0xFF696D88;

    private final LargeFactoryDisplayRecipe recipe;
    private final List<EmiIngredient> displayInputs;
    private final List<EmiStack> displayOutputs;
    private final EmiIngredient catalystIngredient;
    private final EmiStack requiredCoreStack;
    private final int inputRows;
    private final int outputRows;
    private final int gridRows;

    EmiLargeOverloadFactoryRecipe(LargeFactoryDisplayRecipe recipe) {
        super(
                AE2LTEmiCategories.LARGE_OVERLOAD_FACTORY,
                Identifier.fromNamespaceAndPath(
                        AE2LightningTech.MODID, "/large_factory_recipe/" + recipe.idPath()),
                WIDTH,
                computeHeight(recipe.inputs().size(), recipe.outputs().size()));
        this.recipe = recipe;
        this.inputRows = inputGridRows(recipe.inputs().size());
        this.outputRows = outputGridRows(recipe.outputs().size());
        this.gridRows = Math.max(BASE_ROWS, Math.max(inputRows, outputRows));

        this.displayInputs = recipe.inputs().stream().map(EmiLargeOverloadFactoryRecipe::toInput).toList();
        this.inputs.addAll(this.displayInputs);

        this.displayOutputs = recipe.outputs().stream().map(EmiLargeOverloadFactoryRecipe::toOutput).toList();
        this.outputs.addAll(this.displayOutputs);

        this.catalystIngredient = recipe.catalysts().isEmpty()
                ? EmiStack.EMPTY
                : EmiIngredient.of(recipe.catalysts().stream().map(EmiStack::of).toList());
        if (!catalystIngredient.isEmpty()) {
            this.catalysts.add(catalystIngredient);
        }

        this.requiredCoreStack = recipe.requiredCore().isEmpty()
                ? EmiStack.EMPTY
                : EmiStack.of(recipe.requiredCore());
        if (!requiredCoreStack.isEmpty()) {
            this.catalysts.add(requiredCoreStack);
        }
    }

    static int inputGridRows(int inputCount) {
        return Math.max(BASE_ROWS, (Math.max(1, inputCount) + INPUT_COLS - 1) / INPUT_COLS);
    }

    static int outputGridRows(int outputCount) {
        if (outputCount <= 1) return 1;
        return Math.max(2, (outputCount + OUTPUT_COLS - 1) / OUTPUT_COLS);
    }

    static int computeHeight(int inputCount, int outputCount) {
        int rows = Math.max(BASE_ROWS, Math.max(inputGridRows(inputCount), outputGridRows(outputCount)));
        return BASE_HEIGHT + (rows - BASE_ROWS) * SLOT_SPACING;
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        int totalHeight = getDisplayHeight();
        int extraHeight = totalHeight - BASE_HEIGHT;
        int midShiftY = extraHeight / 2;
        boolean multiOutput = displayOutputs.size() > 1;

        if (extraHeight == 0) {
            // Standard 3x3 input & up to 2x2 output: exact static AE2 panel.
            widgets.addTexture(TEXTURE, 0, 0, WIDTH, BASE_HEIGHT, 0, 0);
            if (!catalystIngredient.isEmpty()) {
                widgets.addTexture(TEXTURE, 82, 3, 22, 27, 176, 43);
            }
            if (!requiredCoreStack.isEmpty()) {
                widgets.addTexture(TEXTURE, 82, 34, 22, 27, 176, 14);
            }
            if (multiOutput) {
                widgets.addTexture(TEXTURE, 122, 12, 40, 40, 176, 98);
            } else {
                widgets.addTexture(TEXTURE, 127, 20, 24, 24, 176, 72);
            }
            widgets.addAnimatedTexture(TEXTURE, 75, 27, 36, 10, 176, 0, 2_000, true, false, false);
        } else {
            // Seamlessly extended AE2 panel: draw outer frame, 3xN input grid, centered arrow & hanging slots, 2xM output grid, bottom info bar.
            widgets.addDrawable(0, 0, WIDTH, totalHeight, (graphics, mouseX, mouseY, delta) -> {
                drawAe2Panel(graphics, WIDTH, totalHeight);
                drawAe2SlotGrid(graphics, 6, 3, INPUT_COLS, inputRows);
                if (multiOutput) {
                    int outGridH = outputRows * SLOT_SPACING + 4;
                    int outFrameY = 3 + (gridRows * SLOT_SPACING + 4 - outGridH) / 2;
                    drawAe2SlotGrid(graphics, 122, outFrameY, OUTPUT_COLS, outputRows);
                }
            });
            // Arrow base track + animated fill, centered vertically in the extended work area.
            widgets.addTexture(TEXTURE, 75, 27 + midShiftY, 36, 10, 75, 27);
            widgets.addAnimatedTexture(TEXTURE, 75, 27 + midShiftY, 36, 10, 176, 0, 2_000, true, false, false);
            if (!catalystIngredient.isEmpty()) {
                widgets.addTexture(TEXTURE, 82, 3 + midShiftY, 22, 27, 176, 43);
            }
            if (!requiredCoreStack.isEmpty()) {
                widgets.addTexture(TEXTURE, 82, 34 + midShiftY, 22, 27, 176, 14);
            }
            if (!multiOutput) {
                widgets.addTexture(TEXTURE, 127, 20 + midShiftY, 24, 24, 176, 72);
            }
            // Bottom info bar stays anchored at the bottom.
            widgets.addTexture(TEXTURE, 6, totalHeight - 32, 156, 27, 6, 64);
        }

        // Input slots: seamlessly fill 3xN grid.
        for (int i = 0; i < displayInputs.size(); i++) {
            int x = 9 + (i % INPUT_COLS) * SLOT_SPACING;
            int y = 6 + (i / INPUT_COLS) * SLOT_SPACING;
            addDisplayInputSlot(widgets, i, x, y);
        }

        if (!catalystIngredient.isEmpty()) {
            EmiRecipeWidgets.addSlot(widgets, catalystIngredient, 85, 6 + midShiftY)
                    .drawBack(false)
                    .catalyst(true)
                    .appendTooltip(Component.translatable("jei.ae2lt.large_overload_factory.crystal_hatch_catalyst")
                            .withStyle(ChatFormatting.GRAY));
        }

        if (!requiredCoreStack.isEmpty()) {
            var hintKey = recipe.isFirmament()
                    ? "jei.ae2lt.large_overload_factory.firmament_core"
                    : "jei.ae2lt.large_overload_factory.core_required";
            EmiRecipeWidgets.addSlot(widgets, requiredCoreStack, 85, 42 + midShiftY)
                    .drawBack(false)
                    .catalyst(true)
                    .appendTooltip(Component.translatable(hintKey).withStyle(ChatFormatting.AQUA));
        }

        // Output slots: single centered frame or seamlessly extended 2xM grid.
        int outStartY;
        if (!multiOutput) {
            outStartY = 24 + midShiftY;
        } else if (extraHeight == 0) {
            outStartY = 15;
        } else {
            int outGridH = outputRows * SLOT_SPACING + 4;
            outStartY = 3 + (gridRows * SLOT_SPACING + 4 - outGridH) / 2 + 3;
        }
        for (int i = 0; i < displayOutputs.size(); i++) {
            int x = multiOutput ? 125 + (i % OUTPUT_COLS) * SLOT_SPACING : 131;
            int y = multiOutput ? outStartY + (i / OUTPUT_COLS) * SLOT_SPACING : outStartY;
            addDisplayOutputSlot(widgets, i, x, y);
        }

        int infoY = totalHeight - 28;
        int textColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
        var energy = Component.translatable("jei.ae2lt.overload_processing.energy",
                EmiRecipeWidgets.compactEnergy(recipe.energy()));
        widgets.addText(energy, WIDTH / 2, infoY, textColor, false)
                .horizontalAlign(TextWidget.Alignment.CENTER);
        widgets.addText(LargeOverloadFactoryCategory.lightningText(recipe), WIDTH / 2, infoY + 11, textColor, false)
                .horizontalAlign(TextWidget.Alignment.CENTER);
    }

    private void addDisplayInputSlot(WidgetHolder widgets, int index, int x, int y) {
        var input = recipe.inputs().get(index);
        EmiRecipeWidgets.addLargeStackSlot(
                        widgets, displayInputs.get(index), x, y, input.keys().getFirst(), input.amount())
                .drawBack(false);
    }

    private void addDisplayOutputSlot(WidgetHolder widgets, int index, int x, int y) {
        var output = recipe.outputs().get(index);
        EmiRecipeWidgets.addLargeStackSlot(
                        widgets, displayOutputs.get(index), x, y, output.key(), output.amount())
                .drawBack(false)
                .recipeContext(this);
    }

    private static void drawAe2Panel(GuiGraphicsExtractor graphics, int w, int h) {
        graphics.fill(0, 0, w, h, AE2_BORDER);
        graphics.fill(1, 1, w - 1, h - 1, AE2_BG);
        graphics.fill(1, 1, w - 1, 2, AE2_HI);
        graphics.fill(1, 1, 2, h - 1, AE2_HI);
        graphics.fill(2, h - 2, w - 1, h - 1, AE2_SHADOW);
        graphics.fill(w - 2, 2, w - 1, h - 1, AE2_SHADOW);
    }

    private static void drawAe2SlotGrid(GuiGraphicsExtractor graphics, int ox, int oy, int cols, int rows) {
        int w = cols * SLOT_SPACING + 4;
        int h = rows * SLOT_SPACING + 4;
        graphics.fill(ox, oy, ox + w, oy + h, AE2_FRAME);
        graphics.fill(ox + 1, oy + 1, ox + w - 1, oy + h - 1, AE2_HI);
        graphics.fill(ox + 2, oy + 2, ox + w - 2, oy + h - 2, AE2_BG);
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int sx = ox + 3 + c * SLOT_SPACING;
                int sy = oy + 3 + r * SLOT_SPACING;
                graphics.fill(sx, sy, sx + 16, sy + 16, AE2_SLOT_BG);
            }
        }
    }

    @Override
    public boolean supportsRecipeTree() {
        return false;
    }

    private static EmiIngredient toInput(LargeFactoryDisplayRecipe.DisplayInput input) {
        if (input.keys().size() == 1) {
            return toEmiStack(input.keys().getFirst(), input.amount());
        }
        var stacks = input.keys().stream()
                .map(key -> toEmiStack(key, 1))
                .filter(stack -> !stack.isEmpty())
                .toList();
        return stacks.isEmpty() ? EmiStack.EMPTY : EmiIngredient.of(stacks, input.amount());
    }

    private static EmiStack toOutput(LargeFactoryDisplayRecipe.DisplayOutput output) {
        return toEmiStack(output.key(), output.amount());
    }

    static EmiStack toEmiStack(AEKey key, long amount) {
        var generic = new GenericStack(key, amount);
        for (var converter : EmiStackConverters.getConverters()) {
            var converted = converter.toEmiStack(generic);
            if (converted != null && !converted.isEmpty()) {
                // Some addon converters (e.g. Applied Mekanistics) create a unit-sized stack;
                // copy and apply the requested amount explicitly.
                return converted.copy().setAmount(amount);
            }
        }
        if (key instanceof AEItemKey itemKey) {
            return EmiStack.of(itemKey.toStack(1)).setAmount(amount);
        }
        if (key instanceof AEFluidKey fluidKey) {
            return EmiRecipeWidgets.fluid(fluidKey.toStack(1)).setAmount(amount);
        }
        return EmiStack.of(GenericStack.wrapInItemStack(key, amount)).setAmount(amount);
    }
}
