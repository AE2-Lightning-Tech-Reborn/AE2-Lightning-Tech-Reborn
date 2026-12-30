/*
 * Derived from Applied Energistics 2's ProcessingEncodingPanel.
 * Copyright (c) Applied Energistics 2 contributors.
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */

package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;

import appeng.client.gui.Icon;
import appeng.api.config.ActionItems;
import appeng.client.gui.WidgetContainer;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import appeng.core.localization.GuiText;
import appeng.menu.SlotSemantics;
import net.minecraft.network.chat.Component;

final class TianshuProcessingEncodingPanel extends TianshuEncodingModePanel {
    private static final SpriteTexture BG = PATTERN_MODES_ATLAS.slice(0, 70, 124, 66);
    private final WidgetContainer widgets;
    private final UIElement cycleOutputButton;
    private final LdlibIntegerRows scrollbar;

    TianshuProcessingEncodingPanel(TianshuPatternEncodingTermScreen<?> screen, WidgetContainer widgets) {
        super(screen, BG);
        this.widgets = widgets;
        actionButton("processingClearPattern", Icon.S_CLEAR, ActionItems.S_CLOSE, menu::clear);
        cycleOutputButton = actionButton("processingCycleOutput", Icon.S_CYCLE,
                ActionItems.S_CYCLE_PROCESSING_OUTPUT, menu::cycleProcessingOutput);
        scrollbar = addControl("processingPatternModeScrollbar", new LdlibIntegerRows(52));
        scrollbar.setRange(0, menu.getProcessingInputSlots().length / 3 - 3, 3);
        scrollWith(scrollbar, 3);
    }

    @Override
    public void updateBeforeRender() {
        screen.repositionSlots(SlotSemantics.PROCESSING_INPUTS);
        screen.repositionSlots(SlotSemantics.PROCESSING_OUTPUTS);
        for (int i = 0; i < menu.getProcessingInputSlots().length; i++) {
            var slot = menu.getProcessingInputSlots()[i];
            var effectiveRow = i / 3 - scrollbar.getCurrentScroll();
            slot.setActive(effectiveRow >= 0 && effectiveRow < 3);
            slot.y -= scrollbar.getCurrentScroll() * 18;
        }
        for (int i = 0; i < menu.getProcessingOutputSlots().length; i++) {
            var slot = menu.getProcessingOutputSlots()[i];
            var effectiveRow = i - scrollbar.getCurrentScroll();
            slot.setActive(effectiveRow >= 0 && effectiveRow < 3);
            slot.y -= scrollbar.getCurrentScroll() * 18;
        }
        updateTooltipVisibility();
    }

    private void updateTooltipVisibility() {
        widgets.setTooltipAreaEnabled("processing-primary-output", visible && scrollbar.getCurrentScroll() == 0);
        widgets.setTooltipAreaEnabled("processing-optional-output1", visible && scrollbar.getCurrentScroll() > 0);
        widgets.setTooltipAreaEnabled("processing-optional-output2", visible);
        widgets.setTooltipAreaEnabled("processing-optional-output3", visible);
    }

    @Override
    Icon getIcon() {
        return Icon.TAB_PROCESSING;
    }

    @Override
    Component getTabTooltip() {
        return GuiText.ProcessingPattern.text();
    }

    @Override
    public void setVisible(boolean visible) {
        super.setVisible(visible);
        cycleOutputButton.setVisible(visible && menu.canCycleProcessingOutputs());
        screen.setSlotsHidden(SlotSemantics.PROCESSING_INPUTS, !visible);
        screen.setSlotsHidden(SlotSemantics.PROCESSING_OUTPUTS, !visible);
        updateTooltipVisibility();
    }
}
