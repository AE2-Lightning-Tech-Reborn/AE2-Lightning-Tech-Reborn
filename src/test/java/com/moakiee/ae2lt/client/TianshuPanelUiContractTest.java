package com.moakiee.ae2lt.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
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
        assertTrue(base.contains("ModularUI"));
        assertTrue(base.contains("TextField"));
        assertTrue(base.contains("PanelCheckbox"));
        assertTrue(base.contains("PanelScrollbar"));
        assertFalse(base.contains("AETextField"));
        assertFalse(base.contains("AECheckbox"));

        String button = readPanel("PanelButton.java");
        assertTrue(button.contains("AppEng.makeId(\"button\")"));
        assertTrue(button.contains("AppEng.makeId(\"button_highlighted\")"));
        assertTrue(button.contains("AppEng.makeId(\"button_disabled\")"));
        assertTrue(button.contains("AE2Button.renderButtonText("));
    }

    @Test
    void commonSlotAndRowSpritesMatchAe2Palette() throws Exception {
        BufferedImage slot = ImageIO.read(Path.of("src/main/resources/assets/ae2lt/textures/gui/sprites/common/slot.png").toFile());
        assertEquals(0xFFADB0C4, slot.getRGB(9, 9), "common/slot.png interior must match AE2 #ADB0C4");
        assertEquals(0xFF696D88, slot.getRGB(0, 0), "common/slot.png top-left border must match AE2 #696D88");

        BufferedImage selected = ImageIO.read(Path.of("src/main/resources/assets/ae2lt/textures/gui/sprites/common/slot_selected.png").toFile());
        assertEquals(0xFF9CD3FF, selected.getRGB(10, 10), "common/slot_selected.png interior must match AE2 #9CD3FF");

        BufferedImage rowHover = ImageIO.read(Path.of("src/main/resources/assets/ae2lt/textures/gui/sprites/common/row_hover.png").toFile());
        assertEquals(0xFFA9D6FA, rowHover.getRGB(16, 10), "common/row_hover.png must match AE2 sky highlight");
    }
}
