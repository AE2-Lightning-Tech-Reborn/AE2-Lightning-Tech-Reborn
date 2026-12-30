package com.moakiee.ae2lt.client.machine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class MatrixPortBatchRenderingContractTest {
    @Test
    void portControlsRunInNativeLdlibUiWithSharedMigrationSync() throws Exception {
        String portUi = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/machine/MatrixPortUi.java"));
        String migrationUi = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/machine/MatrixMigrationUi.java"));

        assertTrue(portUi.contains("new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT)"));
        assertTrue(portUi.contains("UIEvents.MOUSE_WHEEL"));
        assertTrue(portUi.contains("LdlibScreens.thumbScroller("));
        assertTrue(portUi.contains("if (event.button == 1) field.setText(\"\")"));
        assertTrue(portUi.contains("MatrixMigrationUi.install("));
        assertTrue(migrationUi.contains("MultiblockControllerUi.sideButton(ui, \"migration\""));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/client/machine/MatrixPortScreen.java")));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/menu/MatrixPortMenu.java")));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/network/MatrixPatternMigrationActionPacket.java")));
    }

    @Test
    void clientDisplayIsLimitedToTheVisiblePatternWindow() throws Exception {
        String portUi = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/machine/MatrixPortUi.java"));

        assertTrue(portUi.contains("visiblePatternIndices ="));
        assertTrue(portUi.contains("element.setDisplay(false)"));
        assertTrue(portUi.contains("element.setDisplay(true)"));
        assertTrue(portUi.contains("slot.setClientActive(false)"));
        assertTrue(portUi.contains("slot.setClientActive(true)"));
    }

    @Test
    void scrollingAndSearchChangeDetectionDoNotScanEveryPatternEachTick() throws Exception {
        String portUi = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/machine/MatrixPortUi.java"));

        assertTrue(portUi.contains("contentRevision.incrementAndGet()"));
        assertTrue(portUi.contains("contentRevision.get()"));
        assertFalse(portUi.contains("contentFingerprint()"));
    }
}
