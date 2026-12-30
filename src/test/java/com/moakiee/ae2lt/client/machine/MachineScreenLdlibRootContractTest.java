package com.moakiee.ae2lt.client.machine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class MachineScreenLdlibRootContractTest {
    private static String read(String name) throws Exception {
        return Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/ui/machine/" + name + ".java"));
    }

    @Test
    void machineScreensDescribeTheirControlsForTheLdlibRoot() throws Exception {
        String ui = read("OverloadedIOPortUi");
        assertTrue(ui.contains("new MachineUiBuilder("));
        assertTrue(ui.contains("ui.widgetButton(\"operationMode\""));
        assertFalse(ui.contains("LdlibAe2Button"));
    }

    @Test
    void fluidTanksKeepShiftClearAndLeftRightButtons() throws Exception {
        String tank = Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/ui/NativeFluidTank.java"));

        assertFalse(tank.contains("extends LdlibAe2Widget"));
        assertTrue(tank.contains("event.isShiftDown()"));
        assertTrue(tank.contains("event.button == 0"));
        assertTrue(tank.contains("event.button == 1"));
    }

    @Test
    void interfaceKeepsItsToolbarOrderPagingAndAmountActions() throws Exception {
        String screen = read("OverloadedInterfaceUi");
        String settings = Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/ui/NativeInterfaceSettings.java"));

        assertFalse(screen.contains("addToLeftToolbar("));
        assertFalse(screen.contains("TextureToggleButton"));
        assertFalse(screen.contains("class SetAmountButton"));
        // Original column: frequency, fuzzy, page, mode, export, import, speed.
        int[] order = {
                screen.indexOf("NativeMachineButtons.frequency("),
                screen.indexOf("LdlibMachineButtons.fuzzyIcon("),
                screen.indexOf("glyph(\"page_navigation\")"),
                screen.indexOf("glyph(interfaceMode"),
                screen.indexOf("auto_export_off"),
                screen.indexOf("glyph(importGlyphs"),
                screen.indexOf("glyph(ioSpeed")};
        for (int i = 1; i < order.length; i++) {
            assertTrue(order[i - 1] >= 0 && order[i] > order[i - 1], "toolbar button " + i + " is out of order");
        }
        assertTrue(settings.contains("host.toggleSlotUnlimited(index)"));
        assertTrue(screen.contains("settings.amountButton(cog, index, cellPage)"));
        assertTrue(screen.contains("AMOUNT_BUTTON_ID + index"));
        assertTrue(screen.contains("NativeInterfaceClient.decorateAmountButton"));
        assertTrue(screen.contains("ui.onServerRootEvent(UIEvents.MOUSE_WHEEL"));
    }
}
