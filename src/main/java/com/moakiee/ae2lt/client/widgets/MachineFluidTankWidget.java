package com.moakiee.ae2lt.client.widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;

import appeng.client.gui.widgets.ITooltip;
import appeng.core.localization.Tooltips;

import com.moakiee.ae2lt.client.machine.TankFluidRenderer;

/** Shared vertical fluid tank widget supporting left/right/shift bucket interactions and custom tick overlays. */
public class MachineFluidTankWidget extends AbstractWidget implements ITooltip {
    private final Supplier<FluidStack> fluidSupplier;
    private final IntSupplier capacitySupplier;
    private final String tooltipKey;
    private final boolean drawOverlayScale;
    private final Runnable onExtract;
    private final Runnable onInsert;
    private final Runnable onClear;
    @Nullable
    private final BiConsumer<GuiGraphicsExtractor, MachineFluidTankWidget> foregroundOverlay;

    public MachineFluidTankWidget(
            int width,
            int height,
            Supplier<FluidStack> fluidSupplier,
            IntSupplier capacitySupplier,
            String tooltipKey,
            boolean drawOverlayScale,
            Runnable onExtract,
            Runnable onInsert,
            Runnable onClear,
            @Nullable BiConsumer<GuiGraphicsExtractor, MachineFluidTankWidget> foregroundOverlay) {
        super(0, 0, width, height, Component.empty());
        this.fluidSupplier = fluidSupplier;
        this.capacitySupplier = capacitySupplier;
        this.tooltipKey = tooltipKey;
        this.drawOverlayScale = drawOverlayScale;
        this.onExtract = onExtract;
        this.onInsert = onInsert;
        this.onClear = onClear;
        this.foregroundOverlay = foregroundOverlay;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean handled) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (!this.active || !this.visible || !isMouseOver(mouseX, mouseY) || button != 0) {
            return false;
        }
        return handleClick(button);
    }

    /** Called by Screen#mouseClicked to support left/right/shift tank actions before AE2 swallows non-left clicks. */
    public boolean handleClick(int button) {
        if (!this.active || !this.visible) {
            return false;
        }
        if (Minecraft.getInstance().hasShiftDown()) {
            onClear.run();
            playClickSound();
            return true;
        }
        if (button == 0) {
            onExtract.run();
            playClickSound();
            return true;
        }
        if (button == 1) {
            onInsert.run();
            playClickSound();
            return true;
        }
        return false;
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F));
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        TankFluidRenderer.draw(guiGraphics, fluidSupplier.get(), capacitySupplier.getAsInt(),
                getX(), getY(), width, height, drawOverlayScale);
        if (foregroundOverlay != null) {
            foregroundOverlay.accept(guiGraphics, this);
        }
    }

    @Override
    public List<Component> getTooltipMessage() {
        FluidStack fluid = fluidSupplier.get();
        int capacity = capacitySupplier.getAsInt();
        List<Component> lines = new ArrayList<>();
        if (fluid.isEmpty()) {
            lines.add(Component.translatable(tooltipKey, 0, capacity)
                    .withStyle(Tooltips.NUMBER_TEXT));
        } else {
            lines.add(fluid.getHoverName());
            lines.add(Component.empty());
            lines.add(Component.translatable(tooltipKey, fluid.getAmount(), capacity)
                    .withStyle(Tooltips.NUMBER_TEXT));
            lines.add(Component.empty());
            lines.add(Component.literal(getModDisplayName(fluid))
                    .withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        }
        lines.add(Component.empty());
        lines.add(Component.translatable("ae2lt.gui.fluid_tank.action.insert").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("ae2lt.gui.fluid_tank.action.extract").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("ae2lt.gui.fluid_tank.action.clear").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    @Override
    public Rect2i getTooltipArea() {
        return new Rect2i(getX(), getY(), width, height);
    }

    @Override
    public boolean isTooltipAreaVisible() {
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
    }

    private static String getModDisplayName(FluidStack fluid) {
        var key = fluid.getFluid() == Fluids.EMPTY
                ? null
                : fluid.getFluid().builtInRegistryHolder().key().identifier();
        if (key == null) {
            return "Minecraft";
        }

        var namespace = key.getNamespace();
        if ("c".equals(namespace)) {
            return "Common";
        }

        return ModList.get()
                .getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .orElseGet(() -> namespace.replace('_', ' '));
    }
}
