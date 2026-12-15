package com.moakiee.ae2lt.machine.largeoverload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import javax.imageio.ImageIO;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class LargeFactoryModelTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/ae2lt");

    private record Face(String side, int plane, int u0, int v0, int u1, int v1) {
        boolean overlaps(Face other) {
            return side.equals(other.side) && plane == other.plane
                    && u0 < other.u1 && other.u0 < u1 && v0 < other.v1 && other.v0 < v1;
        }
    }

    @Test
    void allStatesUseTheSameSurfacesAndOneTexelPerModelUnit() throws IOException {
        var offline = checkModel("off");
        assertEquals(offline, checkModel("standby"));
        assertEquals(offline, checkModel("on"));
    }

    private static Set<Face> checkModel(String state) throws IOException {
        var path = ASSETS.resolve("models/block/large_overload_factory/factory_" + state + ".json");
        var model = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        if (model.has("children")) assertEquals("forge:composite", model.get("loader").getAsString());
        var visibility = model.getAsJsonObject("visibility");
        if (!model.has("children")) {
            assertEquals("ae2lt:block/large_overload_factory/factory_off", model.get("parent").getAsString());
            model = JsonParser.parseString(Files.readString(path.resolveSibling("factory_off.json"))).getAsJsonObject();
        }
        var surfaces = new HashSet<Face>();
        for (var child : model.getAsJsonObject("children").entrySet()) {
            if (visibility != null && visibility.has(child.getKey()) && !visibility.get(child.getKey()).getAsBoolean()) continue;
            var layer = child.getValue().getAsJsonObject();
            var texture = layer.getAsJsonObject("textures").get("atlas").getAsString();
            var image = ImageIO.read(ASSETS.resolve("textures/" + texture.substring("ae2lt:".length()) + ".png").toFile());
            int size = image.getWidth();
            assertEquals(size * (child.getKey().equals("emissive") ? 16 : 1), image.getHeight(), texture);
            for (var element : layer.getAsJsonArray("elements")) {
                var box = element.getAsJsonObject();
                assertFalse(box.has("rotation"), box::toString);
                JsonArray from = box.getAsJsonArray("from"), to = box.getAsJsonArray("to");
                for (int axis = 0; axis < 3; axis++) {
                    double lo = from.get(axis).getAsDouble(), hi = to.get(axis).getAsDouble();
                    assertTrue(-16 <= lo && lo < hi && hi <= 32, box::toString);
                    assertTrue(lo == Math.rint(lo) && hi == Math.rint(hi), box::toString);
                }
                for (var entry : box.getAsJsonObject("faces").entrySet()) {
                    String side = entry.getKey();
                    int normal = switch (side) {
                        case "east", "west" -> 0;
                        case "up", "down" -> 1;
                        case "north", "south" -> 2;
                        default -> throw new AssertionError(side);
                    };
                    int u = normal == 0 ? 2 : 0, v = normal == 1 ? 2 : 1;
                    boolean positive = side.equals("east") || side.equals("up") || side.equals("south");
                    var face = new Face(side, (positive ? to : from).get(normal).getAsInt(),
                            from.get(u).getAsInt(), from.get(v).getAsInt(),
                            to.get(u).getAsInt(), to.get(v).getAsInt());
                    assertFalse(surfaces.stream().anyMatch(face::overlaps), face::toString);
                    surfaces.add(face);
                    var data = entry.getValue().getAsJsonObject();
                    assertEquals("#atlas", data.get("texture").getAsString());
                    assertFalse(data.has("rotation"), face::toString);
                    assertFalse(data.has("cullface"), face::toString);
                    var uv = data.getAsJsonArray("uv");
                    for (var coordinate : uv) {
                        double pixel = coordinate.getAsDouble() * size / 16;
                        assertTrue(pixel >= 0 && pixel <= size && pixel == Math.rint(pixel), uv::toString);
                    }
                    assertEquals(face.u1 - face.u0, Math.abs(uv.get(2).getAsDouble() - uv.get(0).getAsDouble()) * size / 16);
                    assertEquals(face.v1 - face.v0, Math.abs(uv.get(3).getAsDouble() - uv.get(1).getAsDouble()) * size / 16);
                }
            }
        }
        return surfaces;
    }
}
