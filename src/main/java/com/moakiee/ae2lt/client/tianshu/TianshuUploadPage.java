package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.core.localization.ButtonToolTips;
import appeng.items.tools.GuideItem;
import appeng.menu.me.common.MEStorageMenu;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LeftToolbar;
import guideme.GuidesCommon;
import guideme.PageAnchor;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The upload pages share the terminal menu and navigation, and own their controls in one LDLib tree. */
abstract class TianshuUploadPage<M extends MEStorageMenu> extends LdlibAeSubScreen<M, AEBaseScreen<M>> {
    private UIElement root;

    TianshuUploadPage(AEBaseScreen<M> parent, String stylePath) {
        super(parent, stylePath);
    }

    @Override
    protected final boolean shouldAddToolbar() {
        return false;
    }

    @Override
    protected final void init() {
        releaseMountedUi();
        sizePage();
        super.init();
        hideSlots();
        root = new UIElement().setOverflowVisible(true);
        root.style(style -> style.background((g, mx, my, x, y, w, h, partialTicks) -> {
            var pose = g.pose();
            pose.pushPose();
            try {
                pose.translate(Math.round(x), Math.round(y), 0);
                drawPage(g, (int) mx - leftPos, (int) my - topPos);
            } finally {
                pose.popPose();
            }
        }));
        buildPage(root);
        setFocused(mountWidgetUi(root).getWidget());
        focusPage();
    }

    protected abstract void sizePage();

    protected abstract void buildPage(UIElement root);

    protected abstract void drawPage(GuiGraphics graphics, int mouseX, int mouseY);

    protected void focusPage() {
    }

    @Override
    public final void drawFG(GuiGraphics g, int x, int y, int mx, int my) {
        LdlibScreens.renderForeground(mountedUi(), g, leftPos, topPos, mx, my);
    }

    @Override
    protected final void updateBeforeRender() {
        super.updateBeforeRender();
        hideSlots();
    }

    private void hideSlots() {
        for (var slot : menu.slots) {
            slot.x = -10_000;
            slot.y = -10_000;
        }
    }

    protected final void place(UIElement root, UIElement control, String name) {
        var widget = style.getWidget(name);
        var position = widget.resolve(new Rect2i(0, 0, imageWidth, imageHeight));
        root.addChild(LdlibScreens.at(control.setId(name), position.getX(), position.getY(),
                widget.getWidth(), widget.getHeight()));
    }

    @Override
    protected final PageAnchor getHelpTopic() {
        return null;
    }

    protected final LeftToolbar leftToolbar() {
        var toolbar = new LeftToolbar();
        var anchor = style.getWidget("verticalToolbar").resolve(new Rect2i(0, 0, imageWidth, imageHeight));
        toolbar.setAnchor(anchor.getX(), anchor.getY());
        var help = super.getHelpTopic();
        if (help != null) {
            toolbar.add(LdlibToolbarButton.sideButton(() -> LdlibAe2Icons.texture(Icon.HELP),
                    () -> false, backwards -> GuidesCommon.openGuide(menu.getPlayer(), GuideItem.GUIDE_ID, help),
                    () -> List.of(ButtonToolTips.OpenGuide.text(), ButtonToolTips.OpenGuideDetail.text())), () -> true);
        }
        return toolbar;
    }

    protected final TextField field(int height, int maxLength, Component placeholder) {
        var field = new TextField().setAnyString();
        LdlibForm.styleField(field, height, () -> true);
        field.setTextValidator(value -> value.length() <= maxLength);
        field.textFieldStyle(s -> s.placeholder(placeholder.copy().withColor(
                style.getColor(PaletteColor.TEXTFIELD_PLACEHOLDER).toARGB() & 0xFFFFFF)));
        return field;
    }

    protected final Button button(String id, Supplier<Component> label, Runnable action) {
        return button(id, label, action, 0);
    }

    protected final Button button(String id, Supplier<Component> label, Runnable action, int labelOffsetY) {
        var button = new Button();
        button.setId(id);
        LdlibForm.styleButton(button, label, action, labelOffsetY);
        button.setFocusable(true);
        button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (button.isActive() && event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                UISoundUtils.playButtonClickSound();
                action.run();
            }
        });
        button.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (button.isActive() && (event.keyCode == GLFW.GLFW_KEY_ENTER
                    || event.keyCode == GLFW.GLFW_KEY_KP_ENTER || event.keyCode == GLFW.GLFW_KEY_SPACE)) {
                UISoundUtils.playButtonClickSound();
                action.run();
                event.stopPropagation();
            }
        });
        return button;
    }

    protected final Button button(String id, Component label, Runnable action) {
        return button(id, () -> label, action);
    }

    protected final void addScrollBar(UIElement root, LdlibIntegerRows scrollbar, int x, int y, int height) {
        scrollbar.setGeometry(x, y, height);
        root.addChild(scrollbar.setId("scrollbar"));
        root.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (scrollbar.isVisible() && scrollbar.canScroll()) scrollbar.onScrollWheel(event);
        });
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        var ui = mountedUi();
        ui.refreshHoveredElement((float) x, (float) y);
        if (ui.getLastHoveredElement() != null) {
            setFocused(ui.getWidget());
            ui.getWidget().mouseClicked(x, y, button);
            return true;
        }
        ui.clearFocus();
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        var ui = mountedUi();
        ui.refreshHoveredElement((float) x, (float) y);
        return ui.getWidget().mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return mountedUi().getWidget().mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        var ui = mountedUi();
        ui.refreshHoveredElement((float) x, (float) y);
        return ui.getWidget().mouseScrolled(x, y, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        var ui = mountedUi();
        if (key == GLFW.GLFW_KEY_TAB) {
            var controls = focusOrder();
            if (!controls.isEmpty()) {
                int direction = hasShiftDown() ? -1 : 1;
                int index = controls.indexOf(ui.getFocusedElement());
                int next = index < 0 && direction < 0 ? controls.size() - 1
                        : Math.floorMod(index + direction, controls.size());
                controls.get(next).focus();
                return true;
            }
        }
        if (ui.getFocusedElement() instanceof TextField) {
            ui.getWidget().keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    protected List<? extends UIElement> focusOrder() {
        return List.of();
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    @Override
    protected void releaseMountedUi() {
        if (mountedUi() != null && !mountedUi().isRemoved() && root != null) {
            for (var child : List.copyOf(root.getChildren())) root.removeChild(child);
        }
        super.releaseMountedUi();
    }
}
