package com.moakiee.ae2lt.client.multiblock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Shared standalone multiblock preview screen opened from any multiblock controller GUI.
 * Embeds the same interactive 3D/layer/parts guide used by JEI and EMI and binds world projection
 * directly to the controller's anchor position and facing.
 */
public final class MultiblockPreviewScreen extends Screen implements InteractiveMultiblockPreview.SlotDelegate {
    private final Screen parent;
    private final MultiblockStructureRecipe recipe;
    private final BlockPos controller;
    private final Direction facing;
    private final InteractiveMultiblockPreview preview;
    private final Runnable autoBuildAction;
    private Button projectionButton;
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
                this);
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

    private void updateButtonLabels() {
        if (projectionButton != null) {
            boolean active = MultiblockWorldProjection.isActiveFor(recipe, controller, facing);
            projectionButton.setMessage(Component.translatable(
                    active ? "ae2lt.multiblock.projection.button_off" : "ae2lt.multiblock.projection.button_on"));
        }
    }

    @Override
    protected void init() {
        left = (width - InteractiveMultiblockPreview.DEFAULT_WIDTH) / 2;
        top = (height - InteractiveMultiblockPreview.DEFAULT_HEIGHT - 24) / 2;
        int buttonY = top + InteractiveMultiblockPreview.DEFAULT_HEIGHT + 4;
        if (autoBuildAction != null) {
            projectionButton = addRenderableWidget(Button.builder(
                            Component.translatable("ae2lt.multiblock.projection.button_on"),
                            ignored -> toggleWorldProjection())
                    .bounds(left + 4, buttonY, 108, 20)
                    .build());
            addRenderableWidget(Button.builder(
                            Component.translatable("ae2lt.multiblock.gui.auto_build"),
                            ignored -> triggerAutoBuild())
                    .bounds(left + 116, buttonY, 104, 20)
                    .build());
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.back"),
                            ignored -> onClose())
                    .bounds(left + 224, buttonY, 72, 20)
                    .build());
        } else {
            projectionButton = addRenderableWidget(Button.builder(
                            Component.translatable("ae2lt.multiblock.projection.button_on"),
                            ignored -> toggleWorldProjection())
                    .bounds(left + 20, buttonY, 126, 20)
                    .build());
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.back"),
                            ignored -> onClose())
                    .bounds(left + 154, buttonY, 126, 20)
                    .build());
        }
        updateButtonLabels();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        int right = left + InteractiveMultiblockPreview.DEFAULT_WIDTH;
        int bottom = top + InteractiveMultiblockPreview.DEFAULT_HEIGHT;
        graphics.fill(left - 3, top - 4, right + 3, bottom + 27, 0xff161616);
        graphics.fill(left - 2, top - 3, right + 2, bottom + 26, 0xffc6c6c6);
        graphics.fill(left, top - 1, right, top + 13, 0xff373737);
        super.render(graphics, mouseX, mouseY, partialTick);
        selectedSlotBlock = null;
        Arrays.fill(alternativeSlotBlocks, null);
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        preview.drawWidget(graphics, mouseX - left, mouseY - top);
        graphics.pose().popPose();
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
        pendingSelection = button == 0 && preview.handleMouseClick(localX, localY, 2, true);
        if (pendingSelection) {
            return handled;
        }
        if (handled) {
            return preview.handleMouseClick(localX, localY, button, false);
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && pendingSelection) {
            pendingSelection = false;
            double localX = x - left;
            double localY = y - top;
            if (preview.handleMouseClick(localX, localY, 2, true)) {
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
    public boolean mouseScrolled(double x, double y, double dy) {
        return preview.handleMouseScrolled(x - left, y - top, 0, dy)
                || super.mouseScrolled(x, y, dy);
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
        graphics.fill(x, y, x + 18, y + 18, 0xff8b8b8b);
        graphics.renderOutline(x, y, 18, 18, 0xff373737);
        graphics.renderItem(new ItemStack(block), x + 1, y + 1);
    }
}
