/*
 * Derived from Applied Energistics 2's encoding mode panels.
 * Copyright (c) Applied Energistics 2 contributors.
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */

package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import appeng.client.gui.Icon;
import appeng.core.localization.ButtonToolTips;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

abstract class TianshuEncodingModePanel {
    static final LdlibStyleSprite PATTERN_MODES_ATLAS = new LdlibStyleSprite(
            ResourceLocation.parse("ae2:textures/guis/pattern_modes.png"), 256, 256);
    private static final int WIDTH = 124;
    private static final int HEIGHT = 66;

    protected final TianshuPatternEncodingTermScreen<?> screen;
    protected final TianshuPatternEncodingTermMenu menu;
    protected final UIElement panelRoot = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
    private final UIElement controlsRoot = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
    private final Map<String, UIElement> controls = new LinkedHashMap<>();
    private final UIElement background;
    protected boolean visible;
    protected int x;
    protected int y;

    TianshuEncodingModePanel(TianshuPatternEncodingTermScreen<?> screen, SpriteTexture texture) {
        this.screen = screen;
        this.menu = screen.getMenu();
        background = new UIElement().setAllowHitTest(false).style(style -> style.background(texture));
        panelRoot.addChild(LdlibScreens.at(background, 0, 0, WIDTH, HEIGHT));
    }

    final void mount(UIElement parent, Rect2i bounds, String widgetId) {
        var position = screen.getStyle().getWidget(widgetId).resolve(bounds);
        x = position.getX();
        y = position.getY();
        background.layout(layout -> layout.left(8 - x).top(bounds.getHeight() - 165 - y));
        parent.addChild(LdlibScreens.at(panelRoot, x, y, WIDTH, HEIGHT));
        parent.addChild(LdlibScreens.at(controlsRoot, 0, 0, bounds.getWidth(), bounds.getHeight()));
        controls.forEach((id, control) -> LdlibScreens.at(controlsRoot, screen.getStyle(), bounds,
                id, control, control instanceof LdlibIntegerRows rows ? rows.thumbWidth() : 8,
                control instanceof LdlibIntegerRows ? 52 : 8));
        panelRoot.setVisible(visible);
        controlsRoot.setVisible(visible);
    }

    final void unmount() {
        controls.values().forEach(UIElement::removeSelf);
        panelRoot.removeSelf();
        controlsRoot.removeSelf();
    }

    protected final <T extends UIElement> T addControl(String id, T control) {
        controls.put(id, control);
        return control;
    }

    protected final void scrollWith(LdlibIntegerRows scrollbar, int pageSize) {
        // A wheel target has no mouse-down handler: native slots beneath it retain their clicks.
        panelRoot.setAllowHitTest(true);
        panelRoot.addEventListener(UIEvents.MOUSE_WHEEL, event -> scrollbar.scrollRows(event, pageSize));
    }

    abstract Icon getIcon();

    abstract Component getTabTooltip();

    protected final UIElement actionButton(String id, Icon glyph, appeng.api.config.ActionItems action,
            Runnable press) {
        var tooltip = switch (action) {
            case S_CLOSE -> ButtonToolTips.Clear.text().copy().append("\n").append(ButtonToolTips.ClearSettings.text());
            case S_CYCLE_PROCESSING_OUTPUT -> ButtonToolTips.CycleProcessingOutput.text().copy()
                    .append("\n").append(ButtonToolTips.CycleProcessingOutputTooltip.text());
            default -> throw new IllegalArgumentException("Unsupported encoding action: " + action);
        };
        return addControl(id, com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton.smallButton(glyph, press, tooltip));
    }

    protected final UIElement createItemSubstitutionButton(String widgetId) {
        var enabled = List.<Component>of(ButtonToolTips.SubstitutionsOn.text(),
                ButtonToolTips.SubstitutionsDescEnabled.text());
        var disabled = List.<Component>of(ButtonToolTips.SubstitutionsOff.text(),
                ButtonToolTips.SubstitutionsDescDisabled.text());
        return addControl(widgetId, TianshuEncodingControls.icon(
                () -> menu.substitute ? Icon.S_SUBSTITUTION_ENABLED : Icon.S_SUBSTITUTION_DISABLED,
                () -> menu.setSubstitute(!menu.substitute), () -> menu.substitute ? enabled : disabled));
    }

    public void updateBeforeRender() {}

    public final boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
        panelRoot.setVisible(visible);
        controlsRoot.setVisible(visible);
    }
}
