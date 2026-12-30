package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.Icon;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.AE2LightningTech;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/**
 * AE2-styled side controls built directly as LDLib elements, for screens whose whole UI lives in
 * one LDLib root. Positions are GUI-local, so they may lie outside the root's own bounds.
 */
public final class LdlibToolbarButton {
    private LdlibToolbarButton() {
    }

    /** Like {@link Press}, but reports whether the click did anything, so the click sound can be skipped. */
    @FunctionalInterface
    public interface Handled {
        boolean press(boolean backwards);
    }

    /** A press handler; {@code backwards} is true for a right click, as AE2 forwards it for cycling buttons. */
    @FunctionalInterface
    public interface Press {
        void press(boolean backwards);
    }

    /** A 16x16 glyph from {@code textures/gui/buttons/<name>.png}. */
    public static IGuiTexture glyph(String name) {
        return new LdlibStyleSprite(ResourceLocation.fromNamespaceAndPath(
                AE2LightningTech.MODID, "textures/gui/buttons/" + name + ".png"), 16, 16).full();
    }

    /** The 16x16 toolbar button, left click only: framed glyph that drops one pixel while hovered. */
    public static UIElement toolbar(int x, int y, Supplier<IGuiTexture> glyph, Runnable action,
            Supplier<List<Component>> tooltip) {
        return control(x, y, 16, toolbarFace(glyph, () -> false), event -> event.button == 0,
                backwards -> action.run(), tooltip);
    }

    /**
     * A 16x16 toolbar button that reacts to both mouse buttons like AE2's, which forwards right clicks as
     * presses. {@code selected} draws AE2's focus frame. The button is not positioned; a toolbar places it.
     */
    public static UIElement sideButton(Supplier<IGuiTexture> glyph, BooleanSupplier selected, Press press,
            Supplier<List<Component>> tooltip) {
        return control(0, 0, 16, toolbarFace(glyph, selected), event -> event.button == 0 || event.button == 1,
                press, tooltip);
    }

    /** The 20x20 AE2 box-tab button with an icon glyph. */
    public static UIElement tab(int x, int y, Icon glyph, Runnable action, Component tooltip) {
        return control(x, y, 20, tabFace(glyph), event -> event.button == 0, backwards -> action.run(),
                () -> List.of(tooltip));
    }

    /** A side button that only clicks (and plays its sound) when {@code handler} reports it did something. */
    public static UIElement sideButtonIf(Supplier<IGuiTexture> glyph, BooleanSupplier selected, Handled handler,
            Supplier<List<Component>> tooltip) {
        return control(0, 0, 16, toolbarFace(glyph, selected), event -> event.button == 0 || event.button == 1,
                handler, tooltip, true);
    }

    /** The 20x20 box tab of AE2 sub-screens; like AE2's buttons it also reacts to a right click. */
    public static UIElement sideTab(Icon glyph, Runnable action, Component tooltip) {
        return control(0, 0, 20, tabFace(glyph), event -> event.button == 0 || event.button == 1, backwards -> action.run(),
                () -> List.of(tooltip));
    }

    /** The same 16x16 glyph drawn half transparent, for a disabled button. */
    public static IGuiTexture dimmedGlyph(String name) {
        return new LdlibStyleSprite(ResourceLocation.fromNamespaceAndPath(
                AE2LightningTech.MODID, "textures/gui/buttons/" + name + ".png"), 16, 16).full().setColor(0x7FFFFFFF);
    }

    /** The face of AE2's 20x20 box tab with {@code glyph}. */
    public static IGuiTexture tabFace(Icon glyph) {
        var frame = LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND);
        var icon = LdlibAe2Icons.texture(glyph);
        return (graphics, mouseX, mouseY, left, top, width, height, ticks) -> {
            frame.draw(graphics, mouseX, mouseY, left, top, 20, 20, ticks);
            icon.draw(graphics, mouseX, mouseY, left + 2, top + 1, 16, 16, ticks);
        };
    }

    /** The 8x8 icon-only button, such as AE2's clear button. */
    public static UIElement smallButton(Icon glyph, Runnable action, Component tooltip) {
        var icon = LdlibAe2Icons.texture(glyph);
        return control(0, 0, 8, icon, event -> event.button == 0 || event.button == 1, backwards -> action.run(),
                () -> List.of(tooltip));
    }

    /** The AE2 toolbar button face for {@code glyph}; {@code selected} draws the focus frame. */
    public static IGuiTexture face(Supplier<IGuiTexture> glyph, BooleanSupplier selected) {
        return toolbarFace(glyph, selected);
    }

    private static IGuiTexture toolbarFace(Supplier<IGuiTexture> glyph, BooleanSupplier selected) {
        var normalFrame = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND);
        var focusFrame = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS);
        var hoverFrame = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER);
        return (graphics, mouseX, mouseY, left, top, width, height, ticks) -> {
            boolean hovered = mouseX >= left && mouseX < left + 16 && mouseY >= top && mouseY < top + 16;
            int offset = hovered ? 1 : 0;
            var frame = hovered ? hoverFrame : selected.getAsBoolean() ? focusFrame : normalFrame;
            frame.draw(graphics, mouseX, mouseY, left - 1, top + offset, 18, 20, ticks);
            glyph.get().draw(graphics, mouseX, mouseY, left, top + 1 + offset, 16, 16, ticks);
        };
    }

    private static UIElement control(int x, int y, int size, IGuiTexture face,
            java.util.function.Predicate<com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent> accepts, Press press,
            Supplier<List<Component>> tooltip) {
        return control(x, y, size, face, accepts, backwards -> {
            press.press(backwards);
            return true;
        }, tooltip, false);
    }

    private static UIElement control(int x, int y, int size, IGuiTexture face,
            java.util.function.Predicate<com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent> accepts, Handled handler,
            Supplier<List<Component>> tooltip, boolean quiet) {
        var element = new UIElement();
        element.style(s -> s.background(face));
        element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (accepts.test(event)) {
                event.stopPropagation();
                if (handler.press(event.button == 1)) {
                    Minecraft.getInstance().getSoundManager().play(
                            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                }
            }
        });
        LdlibScreens.tooltip(element, tooltip);
        return LdlibScreens.at(element, x, y, size, size);
    }
}
