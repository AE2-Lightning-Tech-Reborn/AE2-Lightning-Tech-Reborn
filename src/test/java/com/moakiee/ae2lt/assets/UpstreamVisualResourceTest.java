package com.moakiee.ae2lt.assets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class UpstreamVisualResourceTest {
    @Test
    void miningFactoryGuiArtworkMatchesItsLayout() throws Exception {
        Path layout = Path.of("src/main/resources/assets/ae2/screens/mining_factory.json");
        var document = JsonParser.parseString(Files.readString(layout)).getAsJsonObject();
        assertEquals("ae2lt:textures/guis/mining_factory.png",
                document.getAsJsonObject("background").get("texture").getAsString());
        assertTrue(document.getAsJsonObject("images").has("miningOverlay"));
        var image = ImageIO.read(Path.of("src/main/resources/assets/ae2lt/textures/guis/mining_factory.png").toFile());
        assertTrue(image.getWidth() >= 227);
        assertTrue(image.getHeight() >= 183);
    }

}
