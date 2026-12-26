package com.moakiee.ae2lt.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

final class TianshuPanelUiContractTest {
    private static final List<String> PANEL_FILES = List.of(
            "TerminalPanel.java",
            "PanelButton.java",
            "ExperienceWorkPage.java",
            "VacuumPanel.java",
            "SupplyPanel.java",
            "SmartFilterPanel.java",
            "WaitDisplay.java");

    private static String readPanel(String file) throws Exception {
        return Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/client/tianshu/" + file), StandardCharsets.UTF_8);
    }

    @Test
    void panelsUseSpritesAndAe2WidgetsWithoutCodeDrawnRectangles() throws Exception {
        for (String file : PANEL_FILES) {
            String src = readPanel(file);
            assertFalse(src.contains(".fill("), file + " must use GuiSprite textures instead of code-drawn fill()");
            assertFalse(src.contains(".renderOutline("), file + " must use GuiSprite textures instead of renderOutline()");
            assertFalse(src.contains("new EditBox("), file + " must reuse AE2 AETextField instead of vanilla EditBox");
            assertFalse(src.contains("src(9, 88, 1, 1)"), file + " must use 9-slice GuiSprite instead of 1px crafting.png stretching");
        }

        String base = readPanel("TerminalPanel.java");
        assertTrue(base.contains("GuiSprite.COMMON_FRAME"));
        assertTrue(base.contains("GuiSprite.COMMON_RULE"));
        assertTrue(base.contains("GuiSprite.COMMON_PANEL"));
        assertTrue(base.contains("guis/pattern_modes.png"));
        assertTrue(base.contains("guis/crafting.png"));
        assertTrue(base.contains("AETextField"));
        assertTrue(base.contains("box.move("));
        assertTrue(base.contains("box.resize("));

        String button = readPanel("PanelButton.java");
        assertTrue(button.contains("AppEng.makeId(\"button\")"));
        assertTrue(button.contains("AppEng.makeId(\"button_highlighted\")"));
        assertTrue(button.contains("AppEng.makeId(\"button_disabled\")"));
        assertTrue(button.contains("AE2Button.renderButtonText("));
    }
}
