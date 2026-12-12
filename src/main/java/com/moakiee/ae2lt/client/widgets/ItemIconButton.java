package com.moakiee.ae2lt.client.widgets;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;

/** AE2-style toolbar button that renders an item stack as its icon. */
public final class ItemIconButton extends IconButton {

    private final Item item;

    public ItemIconButton(Item item, Component tooltip, OnPress onPress) {
        super(onPress);
        this.item = item;
        setMessage(tooltip);
        setDisableBackground(true);
    }

    @Override
    protected Icon getIcon() {
        // AE2 15 draws this icon before the item overlay.
        return Icon.TOOLBAR_BUTTON_BACKGROUND;
    }

    @Override
    protected Item getItemOverlay() {
        return item;
    }
}
