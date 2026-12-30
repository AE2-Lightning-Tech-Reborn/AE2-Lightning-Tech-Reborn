package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.AEBaseScreen;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Position-only AE2 toolbar slot: LDLib owns rendering, tooltips and input of the bound element. */
public class LdlibToolbarAnchor extends Button {
    private final AEBaseScreen<?> screen;
    private @Nullable UIElement control;

    public LdlibToolbarAnchor(AEBaseScreen<?> screen) {
        super(Button.builder(Component.empty(), ignored -> {}).size(16, 16));
        this.screen = screen;
        active = false;
    }

    public final void bind(@Nullable UIElement element) {
        control = element;
        if (control != null) {
            control.setVisible(visible);
            LdlibScreens.at(control, getX() - screen.getGuiLeft(), getY() - screen.getGuiTop(), 16, 16);
        }
    }

    public final @Nullable UIElement control() {
        return control;
    }

    public final void setVisibility(boolean visible) {
        this.visible = visible;
        if (control != null) {
            control.setVisible(visible);
        }
    }

    @Override
    public void setX(int x) {
        if (control != null && getX() != x) {
            control.layout(layout -> layout.left(x - screen.getGuiLeft()));
        }
        super.setX(x);
    }

    @Override
    public void setY(int y) {
        if (control != null && getY() != y) {
            control.layout(layout -> layout.top(y - screen.getGuiTop()));
        }
        super.setY(y);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return false;
    }
}
