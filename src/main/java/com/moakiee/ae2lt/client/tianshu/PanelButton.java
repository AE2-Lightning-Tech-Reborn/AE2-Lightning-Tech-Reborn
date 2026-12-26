package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Vanilla button with optional accent indicator, tab selection state, and rich tooltips. */
class PanelButton extends Button {

    private final Supplier<Component> label;
    private Supplier<GuiSprite> accent;
    private BooleanSupplier tabSelected;
    private Supplier<List<Component>> tooltip;

    PanelButton(int x, int y, int width, int height, Supplier<Component> label, Runnable action) {
        super(x, y, width, height, Component.empty(), ignored -> action.run(), DEFAULT_NARRATION);
        this.label = label;
    }

    PanelButton accent(Supplier<GuiSprite> accent) {
        this.accent = accent;
        return this;
    }

    PanelButton tab(BooleanSupplier selected) {
        this.tabSelected = selected;
        return this;
    }

    PanelButton tip(Supplier<List<Component>> tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    List<Component> tooltipLines() {
        return tooltip == null ? List.of() : tooltip.get();
    }

    @Override
    public Component getMessage() {
        return label.get();
    }

    @Override
    public void renderWidget(GuiGraphics g, int mx, int my, float t) {
        boolean selected = tabSelected != null && tabSelected.getAsBoolean();
        super.renderWidget(g, mx, my, t);
        GuiSprite bar = selected ? GuiSprite.COMMON_ACCENT_BLUE : (accent == null ? null : accent.get());
        if (bar != null && width > 6 && height >= 12) {
            bar.draw(g, getX() + 2, getY() + height - 3, width - 4, 2);
        }

    }
}
