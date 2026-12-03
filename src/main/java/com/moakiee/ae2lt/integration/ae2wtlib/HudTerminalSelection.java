package com.moakiee.ae2lt.integration.ae2wtlib;

import java.util.Map;

import net.minecraft.world.item.Item;

public interface HudTerminalSelection {
    void ae2lt$checkHudSelection();

    void ae2lt$publishHudAmounts(Map<Item, Long> amounts);
}
