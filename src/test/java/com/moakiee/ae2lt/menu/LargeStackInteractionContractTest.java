package com.moakiee.ae2lt.menu;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class LargeStackInteractionContractTest {
    @Test
    void nativeMachineStackSlotOwnsBoundedExtractionAndClickGuard() throws Exception {
        String slot = Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/ui/NativeMachineStackSlot.java"));
        String mixin = Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/mixin/NativeMachineStackClickMixin.java"));
        String mixinConfig = Files.readString(Path.of("src/main/resources/ae2lt.mixins.json"));

        assertTrue(slot.contains("Math.min(amount, getItem().getMaxStackSize())"),
                "Generic slot extraction must return at most one native stack");
        assertTrue(slot.contains("click == ClickType.SWAP && stored.getCount() > directLimit"));
        assertTrue(slot.contains("click == ClickType.PICKUP && stored.getCount() > directLimit"));
        assertTrue(slot.contains("click == ClickType.PICKUP_ALL"));
        assertTrue(mixin.contains("slot instanceof NativeMachineStackSlot stack && stack.clicked("));
        assertTrue(mixinConfig.contains("\"NativeMachineStackClickMixin\""));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/menu/LargeStackAppEngSlot.java")));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/mixin/AEBaseMenuManagedSlotClickMixin.java")));
        assertFalse(mixinConfig.contains("\"AEBaseMenuManagedSlotClickMixin\""));
    }

    @Test
    void overloadedProviderMenuRejectsOffhandSwapOnReturnSlots() throws Exception {
        String provider = Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/menu/OverloadedPatternProviderMenu.java"));

        assertTrue(provider.contains("public void clicked(int slotId, int button, ClickType clickType, Player player)"));
        assertTrue(provider.contains("clickType == ClickType.SWAP && button == 40"));
        assertTrue(provider.contains("getSlotSemantic(getSlot(slotId)) == SlotSemantics.STORAGE"));
    }
}
