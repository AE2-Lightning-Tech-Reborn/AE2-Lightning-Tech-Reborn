package com.moakiee.ae2lt.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class NetworkManagementIconTest {
    @Test
    void navigationUsesTheNetworkTexture() throws Exception {
        var source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/gui/FrequencyNavigation.java"));

        assertTrue(source.contains("case TAB_DEVICES -> \"network_management\";"));
        assertFalse(source.contains("AEBlocks.DRIVE"));
    }

    @Test
    void iconIsWhiteWithTransparentMarginsAndCrispPixels() throws Exception {
        var icon = ImageIO.read(Path.of(
                "src/main/resources/assets/ae2lt/textures/gui/buttons/network_management.png").toFile());
        assertNotNull(icon);
        assertEquals(16, icon.getWidth());
        assertEquals(16, icon.getHeight());
        int visible = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int pixel = icon.getRGB(x, y);
                int alpha = pixel >>> 24;
                if (x == 0 || x == 15 || y == 0 || y == 15) {
                    assertEquals(0, alpha, "icon must fit inside the tab");
                }
                if (alpha != 0) {
                    assertEquals(0xffffffff, pixel, "visible pixels must be opaque white");
                    visible++;
                }
            }
        }
        assertTrue(visible > 0 && visible < 16 * 16);
    }
}
