package com.moakiee.ae2lt.client.widgets;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;

/** Generic AE2 IconButton backed by a fixed AE2 Icon and tooltip lines. */
public class IconActionButton extends IconButton {
    private final Icon icon;
    private final List<Component> tooltip;
    private boolean borderless;

    public IconActionButton(Icon icon, Component label, Runnable action) {
        this(icon, label, List.of(label), ignored -> action.run());
    }

    public IconActionButton(Icon icon, Component label, OnPress onPress) {
        this(icon, label, List.of(label), onPress);
    }

    public IconActionButton(Icon icon, Component label, List<Component> tooltip, OnPress onPress) {
        super(onPress);
        this.icon = icon;
        this.tooltip = List.copyOf(tooltip);
        setMessage(label);
    }

    public IconActionButton borderless() {
        this.borderless = true;
        setDisableBackground(true);
        return this;
    }

    @Override
    public void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partial) {
        if (!borderless) {
            super.renderWidget(guiGraphics, mouseX, mouseY, partial);
            return;
        }
        if (!visible) {
            return;
        }
        int yOffset = active && isHovered() ? 1 : 0;
        var blitter = icon.getBlitter();
        if (!active) {
            blitter.opacity(0.35f);
        } else if (!isHovered()) {
            blitter.opacity(0.85f);
        }
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(0, 0, 3);
        blitter.dest(getX(), getY() + 1 + yOffset).blit(guiGraphics);
        guiGraphics.pose().popPose();
    }

    @Override
    protected Icon getIcon() {
        return icon;
    }

    @Override
    public List<Component> getTooltipMessage() {
        return tooltip;
    }
}
