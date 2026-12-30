package com.moakiee.ae2lt.client.machine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ControllerLdlibTreeContractTest {
    private static String read(String path) throws Exception {
        return Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/ui/machine/" + path));
    }

    @Test
    void controllerScreensDrawAndHandleControlsThroughTheLdlibRoot() throws Exception {
        String base = read("MultiblockControllerUi.java");
        String matrix = read("MatrixControllerUi.java");
        String tianshu = read("TianshuSupercomputerControllerUi.java");

        assertTrue(base.contains("new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT)"));
        assertTrue(base.contains("addServerEventListener(UIEvents.MOUSE_DOWN"));
        for (String ui : new String[] {matrix, tianshu}) {
            assertTrue(ui.contains("MultiblockControllerUi.create("));
            assertTrue(ui.contains("MultiblockControllerUi.sideButton("));
        }
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/menu/MatrixControllerMenu.java")));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/menu/TianshuSupercomputerControllerMenu.java")));
    }

    @Test
    void controllersKeepTheirActionsAndSideLayout() throws Exception {
        String matrix = read("MatrixControllerUi.java");
        String migration = read("MatrixMigrationUi.java");
        String tianshu = read("TianshuSupercomputerControllerUi.java");

        assertTrue(matrix.contains("sideButton(ui, \"autoBuild\", -18, 0, () -> \"quick_build\""));
        assertTrue(matrix.contains("previewButton(ui, \"structurePreview\", -18, 22"));
        assertTrue(matrix.contains("sideButton(ui, \"structureScan\", -18, 44, () -> \"structure_scan\""));
        assertTrue(matrix.contains("sideButton(ui, \"upgradePatternStorage\", -18, 66, () -> \"pattern_storage_upgrade\""));
        assertTrue(matrix.contains("MatrixMigrationUi.install(ui, () -> host, -18, 88"));
        assertTrue(migration.contains("sideButton(ui, \"migration\", buttonX, buttonY"));
        assertTrue(matrix.contains("host::autoBuild"));
        assertTrue(matrix.contains("host::diagnose"));
        assertTrue(matrix.contains("host::upgradePatternStorage"));
        assertTrue(tianshu.contains("sideButton(ui, \"autoBuild\", -18, 0, () -> \"quick_build\""));
        assertTrue(tianshu.contains("sideButton(ui, \"algorithmSelection\", -18, 22, () -> \"algorithm_settings\""));
        assertTrue(tianshu.contains("previewButton(ui, \"structurePreview\", -18, 44"));
        assertTrue(tianshu.contains("sideButton(ui, \"structureScan\", -18, 66, () -> \"structure_scan\""));
        assertTrue(tianshu.contains("host::diagnose"));
        assertTrue(tianshu.contains("openAlgorithmSelection(host, serverPlayer)"));
        assertTrue(tianshu.contains("NativeInterfaceClient.priorityTab("));
        assertTrue(tianshu.contains("settings.priorityButton(priority)"));
        assertFalse(tianshu.contains("PriorityMenu.TYPE"));
    }
}
