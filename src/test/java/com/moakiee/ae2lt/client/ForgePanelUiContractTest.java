package com.moakiee.ae2lt.client;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ForgePanelUiContractTest {
    private static final Path PANELS = Path.of("src/main/java/com/moakiee/ae2lt/client/tianshu");

    @Test
    void forgePanelsDrawBackgroundBeforeWidgetsAndReuseNativeControls() throws IOException {
        var panel = Files.readString(PANELS.resolve("TerminalPanel.java"));
        int background = panel.indexOf("renderBackground(g, mx, my, t);");
        assertTrue(background >= 0 && background < panel.indexOf("super.render(g, mx, my, t);"));
        assertTrue(panel.contains("new AETextField("));
        assertTrue(panel.contains("new AECheckbox("));
        assertTrue(panel.contains("0xffc6c6c6"));
        assertTrue(panel.contains("0xff8b8b8b"));
        var button = Files.readString(PANELS.resolve("PanelButton.java"));
        assertTrue(button.contains("super.renderWidget(g, mx, my, t);"));
    }
}
