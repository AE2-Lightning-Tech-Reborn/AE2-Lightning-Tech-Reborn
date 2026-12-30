package com.moakiee.ae2lt.client.multiblock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Shared standalone multiblock preview screen opened from any multiblock controller GUI.
 * Uses an LDLib root tree for preview rendering and action buttons while sharing the same
 * interactive 3D/layer/parts guide used by JEI and EMI.
 */
public final class MultiblockPreviewScreen extends Screen implements InteractiveMultiblockPreview.SlotDelegate {
    private static final int TOTAL_WIDTH = InteractiveMultiblockPreview.DEFAULT_WIDTH;
    private static final int TOTAL_HEIGHT = InteractiveMultiblockPreview.DEFAULT_HEIGHT + 24;

    private final Screen parent;
    private final MultiblockStructureRecipe recipe;
    private final BlockPos controller;
    private final Direction facing;
    private final InteractiveMultiblockPreview preview;
    private final Runnable autoBuildAction;
    private ModularUI previewUi;
    private int left;
    private int top;
    private boolean pendingSelection;
    private Block selectedSlotBlock;
    private final Block[] alternativeSlotBlocks = new Block[InteractiveMultiblockPreview.MAX_ALTERNATIVE_SLOTS];

    public MultiblockPreviewScreen(
            Screen parent,
            MultiblockStructureRecipe recipe,
            BlockPos controller,
            Direction facing,
            Runnable autoBuildAction) {
        super(recipe.title());
        this.parent = parent;
        this.recipe = recipe;
        this.controller = controller.immutable();
        this.facing = facing;
        this.autoBuildAction = autoBuildAction;
        this.preview = new InteractiveMultiblockPreview(
                recipe,
                InteractiveMultiblockPreview.DEFAULT_WIDTH,
                InteractiveMultiblockPreview.DEFAULT_HEIGHT,
                this,
                this::toggleWorldProjection);
    }

    private void toggleWorldProjection() {
        MultiblockWorldProjection.toggle(recipe, controller, facing);
        closeToWorld();
    }

    private void triggerAutoBuild() {
        if (autoBuildAction != null) {
            autoBuildAction.run();
        }
        closeToWorld();
    }

    private void closeToWorld() {
        var mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.closeContainer();
        } else {
            onClose();
        }
    }

    private Component projectionLabel() {
        boolean active = MultiblockWorldProjection.isActiveFor(recipe, controller, facing);
        return Component.translatable(
                active ? "ae2lt.multiblock.projection.button_off" : "ae2lt.multiblock.projection.button_on");
    }

    @Override
    protected void init() {
        releaseUi();
        left = (width - TOTAL_WIDTH) / 2;
        top = (height - TOTAL_HEIGHT) / 2;

        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(l -> l.width(TOTAL_WIDTH).height(TOTAL_HEIGHT));

        var canvas = new UIElement().setAllowHitTest(false);
        canvas.style(s -> s.background((graphics, mouseX, mouseY, x, y, w, h, partial) -> {
            selectedSlotBlock = null;
            Arrays.fill(alternativeSlotBlocks, null);
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0);
            preview.drawWidget(graphics, mouseX - x, mouseY - y);
            graphics.pose().popPose();
        }));
        root.addChild(LdlibScreens.at(canvas, 0, 0,
                InteractiveMultiblockPreview.DEFAULT_WIDTH, InteractiveMultiblockPreview.DEFAULT_HEIGHT));

        int buttonY = InteractiveMultiblockPreview.DEFAULT_HEIGHT + 4;
        if (autoBuildAction != null) {
            addButton(root, "projection", 4, buttonY, 108, 20, this::projectionLabel, this::toggleWorldProjection);
            addButton(root, "autoBuild", 116, buttonY, 104, 20,
                    () -> Component.translatable("ae2lt.multiblock.gui.auto_build"), this::triggerAutoBuild);
            addButton(root, "back", 224, buttonY, 72, 20,
                    () -> Component.translatable("gui.back"), this::onClose);
        } else {
            addButton(root, "projection", 20, buttonY, 126, 20, this::projectionLabel, this::toggleWorldProjection);
            addButton(root, "back", 154, buttonY, 126, 20,
                    () -> Component.translatable("gui.back"), this::onClose);
        }

        previewUi = LdlibScreens.embed(this, root, this::addRenderableWidget);
    }

    private static void addButton(UIElement root, String id, int x, int y, int width, int height,
            java.util.function.Supplier<Component> label, Runnable action) {
        var button = new Button();
        button.setId(id);
        LdlibForm.styleButton(button, label, action);
        root.addChild(LdlibScreens.at(button, x, y, width, height));
    }

    private void releaseUi() {
        if (previewUi != null && !previewUi.isRemoved()) {
            previewUi.onRemoved();
        }
        previewUi = null;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        var tooltip = preview.getTooltip(mouseX - left, mouseY - top);
        if (!tooltip.isEmpty()) {
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        } else {
            renderSlotTooltip(graphics, mouseX, mouseY);
        }
    }

    private void renderSlotTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        var slot = preview.getSlotUnderMouse(mouseX - left, mouseY - top).orElse(null);
        if (slot == null) {
            return;
        }
        switch (slot.kind()) {
            case MATERIAL -> {
                if (slot.index() >= 0 && slot.index() < recipe.materials().size()) {
                    var material = recipe.materials().get(slot.index());
                    var stack = new ItemStack(material.block());
                    List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, stack));
                    lines.add(Component.translatable("jei.ae2lt.multiblock.total", material.count()));
                    if (!material.note().getString().isEmpty()) {
                        lines.add(material.note());
                    }
                    graphics.renderTooltip(font, lines, stack.getTooltipImage(), mouseX, mouseY);
                }
            }
            case SELECTED -> {
                if (selectedSlotBlock != null) {
                    graphics.renderTooltip(font, new ItemStack(selectedSlotBlock), mouseX, mouseY);
                }
            }
            case ALTERNATIVE -> {
                if (slot.index() >= 0 && slot.index() < alternativeSlotBlocks.length
                        && alternativeSlotBlocks[slot.index()] != null) {
                    graphics.renderTooltip(font, new ItemStack(alternativeSlotBlocks[slot.index()]), mouseX, mouseY);
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        double localX = x - left;
        double localY = y - top;
        boolean handled = preview.handleMouseClick(localX, localY, button, true);
        pendingSelection = button == 0 && preview.inViewport(localX, localY);
        if (pendingSelection) {
            return handled;
        }
        if (handled) {
            return preview.handleMouseClick(localX, localY, button, false);
        }
        if (previewUi != null) {
            previewUi.refreshHoveredElementAtScreen((float) x, (float) y);
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && pendingSelection) {
            pendingSelection = false;
            double localX = x - left;
            double localY = y - top;
            if (preview.inViewport(localX, localY)) {
                return preview.handleMouseClick(localX, localY, 0, false);
            }
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return preview.handleMouseDragged(x - left, y - top, button, dx, dy)
                || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        return preview.handleMouseScrolled(x - left, y - top, dx, dy)
                || super.mouseScrolled(x, y, dx, dy);
    }

    @Override
    public void tick() {
        preview.tick();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void removed() {
        releaseUi();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public int materialSlotCount() {
        return recipe.materials().size();
    }

    @Override
    public int alternativeSlotCount() {
        return InteractiveMultiblockPreview.MAX_ALTERNATIVE_SLOTS;
    }

    @Override
    public void drawMaterialSlot(GuiGraphics graphics, int index, int x, int y) {
        if (index < 0 || index >= recipe.materials().size()) {
            return;
        }
        drawSlot(graphics, recipe.materials().get(index).block(), x, y);
    }

    @Override
    public void drawSelectedBlockSlot(GuiGraphics graphics, Block block, int x, int y) {
        selectedSlotBlock = block;
        drawSlot(graphics, block, x, y);
    }

    @Override
    public void drawAlternativeSlot(GuiGraphics graphics, int index, Block block, int x, int y) {
        if (index >= 0 && index < alternativeSlotBlocks.length) {
            alternativeSlotBlocks[index] = block;
        }
        drawSlot(graphics, block, x, y);
    }

    private void drawSlot(GuiGraphics graphics, Block block, int x, int y) {
        GuiSprite.COMMON_SLOT.draw(graphics, x, y, 18, 18);
        graphics.renderItem(new ItemStack(block), x + 1, y + 1);
    }
}
