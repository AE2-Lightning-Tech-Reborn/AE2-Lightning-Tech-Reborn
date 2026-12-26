package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.widgets.AE2Button;
import appeng.core.AppEng;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Native AE2 9-slice button with optional accent indicator, tab selection state, and rich tooltips. */
class PanelButton extends Button {
    private static final Identifier NORMAL = AppEng.makeId("button");
    private static final Identifier HIGHLIGHTED = AppEng.makeId("button_highlighted");
    private static final Identifier DISABLED = AppEng.makeId("button_disabled");
    private static final int TEXT_NORMAL = 0xfff2f2f2;
    private static final int TEXT_HOVER = 0xff517497;
    private static final int TEXT_DISABLED = 0xff413f54;
    private static final int TEXT_TAB_ACTIVE = 0xff1f426e;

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
    public void extractContents(GuiGraphicsExtractor g, int mx, int my, float t) {
        boolean selected = tabSelected != null && tabSelected.getAsBoolean();
        boolean hover = active && isHovered();
        boolean lit = selected || hover;
        var sprite = !active && !selected ? DISABLED : lit ? HIGHLIGHTED : NORMAL;
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, sprite, getX(), getY(), width, height);

        GuiSprite bar = selected ? GuiSprite.COMMON_ACCENT_BLUE : (accent == null ? null : accent.get());
        if (bar != null && width > 6 && height >= 12) {
            bar.draw(g, getX() + 2, getY() + height - 3, width - 4, 2);
        }

        int textColor = selected ? TEXT_TAB_ACTIVE
                : !active ? TEXT_DISABLED
                : hover ? TEXT_HOVER : TEXT_NORMAL;
        int yOffset = (!active && !selected) ? -1 : lit ? 0 : 1;
        var font = Minecraft.getInstance().font;
        AE2Button.renderButtonText(g, font, getMessage(),
                getX() + 2, getY(), getX() + width - 2, getY() + height, yOffset, textColor);
    }
}
