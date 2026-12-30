/*
 * Derived from Applied Energistics 2's CraftingEncodingPanel.
 * Copyright (c) Applied Energistics 2 contributors.
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */

package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.Icon;
import appeng.api.config.ActionItems;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import appeng.core.localization.ButtonToolTips;
import appeng.core.localization.GuiText;
import appeng.menu.SlotSemantics;
import java.util.List;
import net.minecraft.network.chat.Component;

final class TianshuCraftingEncodingPanel extends TianshuEncodingModePanel {
    private static final SpriteTexture BG =
            PATTERN_MODES_ATLAS.slice(0, 0, 124, 66);
    private static final ColorRectTexture FLUID_SUBSTITUTION_HIGHLIGHT = new ColorRectTexture(0xFF7AC25F);

    private final UIElement clearButton;
    private final UIElement substitutionsButton;
    private final UIElement fluidSubstitutionsButton;
    private final UIElement[] fluidHighlights;

    TianshuCraftingEncodingPanel(TianshuPatternEncodingTermScreen<?> screen) {
        super(screen, BG);
        fluidHighlights = new UIElement[menu.getCraftingGridSlots().length];
        for (int i = 0; i < fluidHighlights.length; i++) {
            var highlight = new UIElement().setAllowHitTest(false).setVisible(false)
                    .style(style -> style.background(FLUID_SUBSTITUTION_HIGHLIGHT));
            fluidHighlights[i] = highlight;
            panelRoot.addChild(LdlibScreens.at(highlight, 0, 0, 16, 16));
        }

        clearButton = actionButton("craftingClearPattern", Icon.S_CLEAR, ActionItems.S_CLOSE, menu::clear);

        substitutionsButton = createItemSubstitutionButton("craftingSubstitutions");
        fluidSubstitutionsButton = createCraftingFluidSubstitutionButton();
    }

    @Override
    Icon getIcon() {
        return Icon.TAB_CRAFTING;
    }

    @Override
    Component getTabTooltip() {
        return GuiText.CraftingPattern.text();
    }

    private UIElement createCraftingFluidSubstitutionButton() {
        var label = ButtonToolTips.FluidSubstitutions.text();
        var enabled = List.<Component>of(label, ButtonToolTips.FluidSubstitutionsDescEnabled.text());
        var disabled = List.<Component>of(label, ButtonToolTips.FluidSubstitutionsDescDisabled.text());
        return addControl("craftingFluidSubstitutions", TianshuEncodingControls.icon(
                () -> menu.substituteFluids ? Icon.S_FLUID_SUBSTITUTION_ENABLED : Icon.S_FLUID_SUBSTITUTION_DISABLED,
                () -> menu.setSubstituteFluids(!menu.substituteFluids),
                () -> menu.substituteFluids ? enabled : disabled));
    }

    @Override
    public void updateBeforeRender() {
        boolean showHighlights = menu.substituteFluids && fluidSubstitutionsButton.isHover();
        var slots = menu.getCraftingGridSlots();
        for (int i = 0; i < fluidHighlights.length; i++) {
            var highlight = fluidHighlights[i];
            boolean show = showHighlights && menu.slotsSupportingFluidSubstitution.contains(i);
            highlight.setVisible(show);
            if (show) {
                var slot = slots[i];
                highlight.layout(layout -> layout.left(slot.x - x).top(slot.y - y));
            }
        }
    }

    @Override
    public void setVisible(boolean visible) {
        super.setVisible(visible);
        clearButton.setVisible(visible);
        substitutionsButton.setVisible(visible);
        fluidSubstitutionsButton.setVisible(visible);
        screen.setSlotsHidden(SlotSemantics.CRAFTING_GRID, !visible);
        screen.setSlotsHidden(SlotSemantics.CRAFTING_RESULT, !visible);
    }
}
