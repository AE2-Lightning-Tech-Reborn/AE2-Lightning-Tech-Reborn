package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.Icon;
import appeng.menu.AEBaseMenu;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibCheckbox;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Owns the LDLib foreground tree for a maintenance or reserve sub-screen. */
abstract class TianshuMaintenanceSubScreen<M extends AEBaseMenu, P extends AEBaseScreen<M>>
        extends LdlibAeSubScreen<M, P> {
    private UIElement foregroundRoot;
    private final Map<String, UIElement> controls = new LinkedHashMap<>();

    protected TianshuMaintenanceSubScreen(P parent, String stylePath) {
        super(parent, stylePath);
    }

    protected final void setForeground(UIElement root) {
        boolean newContent = root != foregroundRoot;
        releaseMountedUi();
        root.setAllowHitTest(false).setOverflowVisible(true);
        for (var entry : controls.entrySet()) {
            var bounds = widgetBounds(entry.getKey());
            root.addChild(LdlibScreens.at(entry.getValue(), bounds.getX(), bounds.getY(),
                    bounds.getWidth(), bounds.getHeight()));
        }
        foregroundRoot = root;
        if (newContent) installBackground(root);
        mountWidgetUi(root);
    }

    private <T extends UIElement> T control(String id, T element) {
        controls.put(id, element);
        return element;
    }

    protected final void backButton(Runnable action) {
        control("back", LdlibToolbarButton.tab(0, 0, Icon.BACK, action, Component.translatable("gui.back")));
    }

    protected final FormButton textButton(String id, Component label, Runnable action) {
        return textButton(id, () -> label, action);
    }

    protected final FormButton textButton(String id, Supplier<Component> label, Runnable action) {
        return control(id, new FormButton(label, action));
    }

    protected final TextField textField(String id) {
        var editor = new TextField();
        editor.setTextValidator(value -> value.length() <= 25);
        LdlibForm.styleField(editor, 12, () -> true);
        return control(id, editor);
    }

    protected final Toggle checkbox(String id, Component label) {
        return control(id, LdlibCheckbox.create(style, label));
    }

    protected final Rect2i widgetBounds(String id) {
        var bounds = style.getWidget(id);
        var position = bounds.resolve(new Rect2i(0, 0, imageWidth, imageHeight));
        int size = id.equals("back") ? 22 : 0;
        return new Rect2i(position.getX(), position.getY(),
                bounds.getWidth() == 0 ? size : bounds.getWidth(),
                bounds.getHeight() == 0 ? size : bounds.getHeight());
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        var ui = mountedUi();
        return (ui != null && ui.getWidget().mouseDragged(x, y, button, dx, dy))
                || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            returnToParent();
            return true;
        }
        var ui = mountedUi();
        if (ui != null && keyCode != org.lwjgl.glfw.GLFW.GLFW_KEY_TAB
                && controls.values().stream().anyMatch(control ->
                        control instanceof TextField && control.isVisible() && control.isFocused())) {
            ui.getWidget().keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    protected final class FormButton extends Button {
        FormButton(Supplier<Component> label, Runnable action) {
            LdlibForm.styleButton(this, label, action);
        }
    }

    @Override
    public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        super.drawFG(graphics, offsetX, offsetY, mouseX, mouseY);
        LdlibScreens.renderForeground(mountedUi(), graphics, leftPos, topPos, mouseX, mouseY);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        if (foregroundRoot instanceof TianshuReserveEditorDetails details) {
            var lines = details.tooltipTextsAt(x - leftPos, y - topPos);
            if (!lines.isEmpty()) {
                drawTooltip(graphics, x, y, lines);
                return;
            }
        }
        super.renderTooltip(graphics, x, y);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        var ui = mountedUi();
        if (ui != null && !ui.isRemoved()) {
            ui.refreshHoveredElement((float) mouseX, (float) mouseY);
            if (ui.getWidget().mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void releaseMountedUi() {
        if (mountedUi() != null && !mountedUi().isRemoved() && foregroundRoot != null) {
            controls.values().forEach(foregroundRoot::removeChild);
        }
        super.releaseMountedUi();
    }
}
