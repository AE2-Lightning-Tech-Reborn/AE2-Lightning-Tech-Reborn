package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AEBaseScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarAnchor;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import com.moakiee.ae2lt.mixin.client.VerticalButtonBarAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.Button;

/** LDLib-owned controls with position-only slots in AE2's inherited toolbar. */
final class TianshuTerminalToolbar {
    final AEBaseScreen<?> screen;
    final List<Button> buttons;
    ModularUI ui;
    private final List<Slot> slots = new ArrayList<>();

    TianshuTerminalToolbar(AEBaseScreen<?> screen) {
        this.screen = screen;
        buttons = ((VerticalButtonBarAccessor) ((AEBaseScreenAccessor) screen)
                .ae2lt$getVerticalToolbar()).ae2lt$getButtons();
    }

    static TianshuTerminalToolbar find(AEBaseScreen<?> screen) {
        var buttons = ((VerticalButtonBarAccessor) ((AEBaseScreenAccessor) screen)
                .ae2lt$getVerticalToolbar()).ae2lt$getButtons();
        for (var button : buttons) {
            if (button instanceof Slot slot) return slot.owner;
        }
        return null;
    }

    void replace(Button previous, Supplier<UIElement> factory) {
        buttons.set(buttons.indexOf(previous), slot(factory));
    }

    void add(Supplier<UIElement> factory) {
        buttons.add(slot(factory));
    }

    private Slot slot(Supplier<UIElement> factory) {
        var slot = new Slot(factory);
        slots.add(slot);
        return slot;
    }

    void mount(LdlibScreens.WidgetAdder adder) {
        release();
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(layout -> layout.width(screen.getXSize()).height(screen.getYSize()));
        mount(root);
        ui = LdlibScreens.embed(screen, root, adder);
    }

    void mount(UIElement root) {
        for (var slot : slots) {
            var control = slot.factory.get();
            slot.bind(control);
            root.addChild(control);
        }
        // Init.Post can add a slot after AE2 populated the screen; initialize its position once.
        ((AEBaseScreenAccessor) screen).ae2lt$getVerticalToolbar().updateBeforeRender();
    }

    void release() {
        if (ui != null) {
            ui.onRemoved();
            ui = null;
        }
        slots.forEach(slot -> slot.bind(null));
    }

    private final class Slot extends LdlibToolbarAnchor {
        private final TianshuTerminalToolbar owner = TianshuTerminalToolbar.this;
        private final Supplier<UIElement> factory;

        private Slot(Supplier<UIElement> factory) {
            super(screen);
            this.factory = factory;
        }
    }
}
