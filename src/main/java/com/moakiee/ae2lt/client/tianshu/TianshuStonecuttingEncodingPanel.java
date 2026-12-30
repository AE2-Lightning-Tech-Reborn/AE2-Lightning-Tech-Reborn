/*
 * Derived from Applied Energistics 2's StonecuttingEncodingPanel.
 * Copyright (c) Applied Energistics 2 contributors.
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */

package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;

import java.util.Objects;

import appeng.client.gui.Icon;
import appeng.core.localization.GuiText;
import appeng.menu.SlotSemantics;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.StonecutterRecipe;

final class TianshuStonecuttingEncodingPanel extends TianshuEncodingModePanel {
    private static final SpriteTexture BG =
            PATTERN_MODES_ATLAS.slice(0, 140, 124, 66);
    private static final int COLUMNS = 4;
    private static final int GRID_X = 26;
    private static final int GRID_Y = 12;

    private final LdlibIntegerRows scrollbar;
    private final TianshuStonecuttingRecipeGrid recipeGrid;

    TianshuStonecuttingEncodingPanel(TianshuPatternEncodingTermScreen<?> screen) {
        super(screen, BG);
        scrollbar = addControl("stonecuttingPatternModeScrollbar", new LdlibIntegerRows(52));
        scrollbar.setRange(0, 0, TianshuStonecuttingRecipeGrid.VISIBLE_ROWS);
        scrollWith(scrollbar, TianshuStonecuttingRecipeGrid.VISIBLE_ROWS);
        recipeGrid = new TianshuStonecuttingRecipeGrid(this::recipeCell);
        panelRoot.addChild(LdlibScreens.at(recipeGrid.element(), GRID_X, GRID_Y,
                COLUMNS * TianshuStonecuttingRecipeGrid.CELL_WIDTH,
                TianshuStonecuttingRecipeGrid.VISIBLE_ROWS * TianshuStonecuttingRecipeGrid.CELL_HEIGHT));
    }

    @Override
    public void updateBeforeRender() {
        scrollbar.setRange(0, recipeGrid.update(menu.getStonecuttingRecipes(), COLUMNS,
                scrollbar.getCurrentScroll()), TianshuStonecuttingRecipeGrid.VISIBLE_ROWS);
    }

    private RegistryAccess getRegistryAccess() {
        return Objects.requireNonNull(Minecraft.getInstance().level).registryAccess();
    }

    private TianshuStonecuttingRecipeGrid.Cell recipeCell(TianshuStonecuttingRecipeGrid.Entry entry) {
        var recipe = entry.recipe();
        var cell = new TianshuStonecuttingRecipeGrid.Cell(() -> recipe.value().getResultItem(getRegistryAccess()),
                () -> recipe.id().equals(menu.getStonecuttingRecipeId()), null);
        LdlibScreens.tooltip(cell, () -> screen.getTooltipFromContainerItem(
                recipe.value().getResultItem(getRegistryAccess())));
        cell.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            menu.setStonecuttingRecipeId(recipe.id());
            UISoundUtils.playSound(SoundEvents.UI_STONECUTTER_SELECT_RECIPE);
            event.stopPropagation();
        });
        return cell;
    }

    @Override
    Icon getIcon() {
        return Icon.TAB_STONECUTTING;
    }

    @Override
    Component getTabTooltip() {
        return GuiText.StonecuttingPattern.text();
    }

    @Override
    public void setVisible(boolean visible) {
        super.setVisible(visible);
        scrollbar.setVisible(visible);
        screen.setSlotsHidden(SlotSemantics.STONECUTTING_INPUT, !visible);
    }
}
