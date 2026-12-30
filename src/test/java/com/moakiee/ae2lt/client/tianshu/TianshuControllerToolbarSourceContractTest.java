package com.moakiee.ae2lt.client.tianshu;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class TianshuControllerToolbarSourceContractTest {
    @Test
    void autoBuildAndAlgorithmSelectionRemainAvailableTogether() throws Exception {
        String ui = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/machine/TianshuSupercomputerControllerUi.java"));

        int buildButton = ui.indexOf("\"quick_build\"");
        int selectionButton = ui.indexOf("\"algorithm_settings\"");

        assertTrue(buildButton >= 0);
        assertTrue(selectionButton > buildButton);
        assertTrue(ui.contains("sideButton(ui, \"autoBuild\", -18, 0, () -> \"quick_build\""));
        assertTrue(ui.contains("sideButton(ui, \"algorithmSelection\", -18, 22, () -> \"algorithm_settings\""));
        assertTrue(ui.contains("host::autoBuild"));
        assertTrue(ui.contains("openAlgorithmSelection(host, serverPlayer)"));
    }
}
