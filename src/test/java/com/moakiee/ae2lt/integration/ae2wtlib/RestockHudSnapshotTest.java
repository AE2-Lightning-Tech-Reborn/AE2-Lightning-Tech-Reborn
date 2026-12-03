package com.moakiee.ae2lt.integration.ae2wtlib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RestockHudSnapshotTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void capturedTerminalAndAmountsDoNotShareMutableState() {
        var terminal = new ItemStack(Items.COMPASS);
        terminal.getOrCreateTag().putBoolean("restock", true);
        var amounts = new HashMap<Item, Long>();
        amounts.put(Items.STONE, 128L);
        var view = new RestockHudSnapshot(terminal, amounts);
        terminal.getOrCreateTag().putBoolean("restock", false);
        amounts.put(Items.STONE, 256L);
        view.terminal().getOrCreateTag().putBoolean("restock", false);

        assertTrue(view.terminal().getOrCreateTag().getBoolean("restock"));
        assertEquals(130, view.accessibleAmount(new ItemStack(Items.STONE, 2)));
    }

    @Test
    void withdrawingAndReplacingSelectionDoesNotRetainOldCounts() {
        var bagStone = new ItemStack(Items.STONE, 2);
        var bagDirt = new ItemStack(Items.DIRT, 3);
        var old = new RestockHudSnapshot(new ItemStack(Items.COMPASS), Map.of(Items.STONE, 128L, Items.DIRT, 8L));
        var current = new RestockHudSnapshot(new ItemStack(Items.COMPASS), Map.of(Items.STONE, 256L));

        assertTrue(old.isRestockable(bagDirt));
        assertFalse(RestockHudSnapshot.EMPTY.available());
        assertFalse(RestockHudSnapshot.EMPTY.isRestockable(bagStone));
        assertEquals(2, RestockHudSnapshot.EMPTY.accessibleAmount(bagStone));
        assertTrue(current.isRestockable(bagStone));
        assertEquals(258, current.accessibleAmount(bagStone));
        assertFalse(current.isRestockable(bagDirt));
        assertEquals(3, current.accessibleAmount(bagDirt));
    }
}
