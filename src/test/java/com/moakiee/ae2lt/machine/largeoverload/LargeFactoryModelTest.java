package com.moakiee.ae2lt.machine.largeoverload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class LargeFactoryModelTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/ae2lt");
    private static final Set<Double> VALID_ROTATION_ANGLES = Set.of(-45.0, -22.5, 0.0, 22.5, 45.0);
    private static final Set<String> VALID_AXES = Set.of("x", "y", "z");

    private record Face(String side, int plane, int u0, int v0, int u1, int v1) {
        boolean overlaps(Face other) {
            return side.equals(other.side) && plane == other.plane
                    && u0 < other.u1 && other.u0 < u1 && v0 < other.v1 && other.v0 < v1;
        }
    }

    private record ModelReport(Set<Face> baseSurfaces, Set<Face> arcSurfaces, boolean hasArcs) {}

    @Test
    void allStatesRespectBoundsRotationsNoZFightingAndOneTexelPerModelUnit() throws IOException {
        var off = checkModel("off");
        var standby = checkModel("standby");
        var on = checkModel("on");

        assertFalse(off.hasArcs(), "factory_off must not render active arcs");
        assertFalse(standby.hasArcs(), "factory_standby must not render active arcs");
        assertTrue(on.hasArcs(), "factory_on must render active overload arcs");

        assertEquals(off.baseSurfaces(), standby.baseSurfaces(),
                "factory_standby base/energy/window geometry must match factory_off");
        assertEquals(off.baseSurfaces(), on.baseSurfaces(),
                "factory_on base/energy/window geometry must match factory_off");
    }

    private static ModelReport checkModel(String state) throws IOException {
        var path = ASSETS.resolve("models/block/large_overload_factory/factory_" + state + ".json");
        var model = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        var visibility = model.has("visibility") ? model.getAsJsonObject("visibility") : null;
        if (!model.has("children")) {
            assertEquals("ae2lt:block/large_overload_factory/factory_off", model.get("parent").getAsString());
            model = JsonParser.parseString(Files.readString(path.resolveSibling("factory_off.json"))).getAsJsonObject();
        }

        assertEquals("forge:composite", model.get("loader").getAsString());
        // Verify multiblock root transform aligns [-16, 32] onto the 3x3x3 footprint
        var transform = model.getAsJsonObject("transform");
        assertNotNull(transform, "Missing root transform in factory_" + state);
        var translation = transform.getAsJsonArray("translation");
        assertEquals(0, translation.get(0).getAsInt());
        assertEquals(0, translation.get(1).getAsInt());
        assertEquals(1, translation.get(2).getAsInt());

        // Verify translucent window layer is rendered last in item_render_order
        var renderOrder = model.getAsJsonArray("item_render_order");
        assertNotNull(renderOrder, "Missing item_render_order in factory_" + state);
        assertEquals("window", renderOrder.get(renderOrder.size() - 1).getAsString(),
                "window translucent layer must be last in item_render_order");

        var baseSurfaces = new HashSet<Face>();
        var arcSurfaces = new HashSet<Face>();
        var allAxisAlignedSurfaces = new HashSet<Face>();
        boolean hasArcs = false;

        for (var child : model.getAsJsonObject("children").entrySet()) {
            String layerName = child.getKey();
            if (visibility != null && visibility.has(layerName) && !visibility.get(layerName).getAsBoolean()) {
                continue;
            }
            var resolved = resolveChildLayer(child.getValue().getAsJsonObject());
            String renderType = resolved.renderType();
            if (layerName.equals("window")) {
                assertEquals("translucent", renderType, "window layer must use translucent render_type");
            } else {
                assertEquals("cutout", renderType, layerName + " layer must use cutout render_type");
            }
            if (layerName.equals("arcs")) {
                hasArcs = true;
            }

            String texture = resolved.textures().get("atlas");
            assertNotNull(texture, "Missing #atlas texture on layer " + layerName);
            assertTrue(texture.startsWith("ae2lt:"), texture);
            Path texPath = ASSETS.resolve("textures/" + texture.substring("ae2lt:".length()) + ".png");
            assertTrue(Files.exists(texPath), "Missing texture file: " + texPath);
            var image = ImageIO.read(texPath.toFile());
            int size = image.getWidth();
            assertTrue(size > 0 && (size & (size - 1)) == 0, "Texture width must be power of 2: " + texture);
            assertEquals(0, image.getHeight() % size, "Texture height must be multiple of width: " + texture);

            int frames = image.getHeight() / size;
            Path mcmetaPath = Path.of(texPath.toString() + ".mcmeta");
            if (frames > 1) {
                assertTrue(Files.exists(mcmetaPath), "Animated texture missing .mcmeta: " + texPath);
            } else {
                assertFalse(Files.exists(mcmetaPath), "Static texture should not have .mcmeta: " + texPath);
            }

            boolean expectEmissive = layerName.equals("emissive") || layerName.equals("arcs");
            boolean allowThinSheets = layerName.equals("arcs");

            for (var element : resolved.elements()) {
                var box = element.getAsJsonObject();
                if (expectEmissive) {
                    assertTrue(box.has("shade") && !box.get("shade").getAsBoolean(),
                            "Emissive element must set shade=false: " + box);
                    var faceData = box.getAsJsonObject("forge_data");
                    assertNotNull(faceData, "Emissive element missing forge_data: " + box);
                    assertEquals(15, faceData.get("block_light").getAsInt(), box::toString);
                    assertEquals(15, faceData.get("sky_light").getAsInt(), box::toString);
                }

                JsonArray from = box.getAsJsonArray("from"), to = box.getAsJsonArray("to");
                int zeroAxes = 0;
                int zeroAxisIndex = -1;
                double[] loArr = new double[3];
                double[] hiArr = new double[3];
                for (int axis = 0; axis < 3; axis++) {
                    double lo = from.get(axis).getAsDouble(), hi = to.get(axis).getAsDouble();
                    loArr[axis] = lo;
                    hiArr[axis] = hi;
                    assertTrue(-16.0 <= lo && lo <= hi && hi <= 32.0, "Out of [-16, 32] bounds: " + box);
                    assertTrue(lo == Math.rint(lo) && hi == Math.rint(hi), "Non-integer box coord: " + box);
                    if (lo == hi) {
                        zeroAxes++;
                        zeroAxisIndex = axis;
                    }
                }
                if (allowThinSheets) {
                    assertTrue(zeroAxes <= 1, "At most one zero-thickness axis allowed: " + box);
                } else {
                    assertEquals(0, zeroAxes, "Solid element must have positive thickness on all axes: " + box);
                }

                JsonObject rotation = null;
                if (box.has("rotation")) {
                    rotation = box.getAsJsonObject("rotation");
                    String axis = rotation.get("axis").getAsString();
                    double angle = rotation.get("angle").getAsDouble();
                    assertTrue(VALID_AXES.contains(axis), "Invalid rotation axis: " + box);
                    assertTrue(VALID_ROTATION_ANGLES.contains(angle), "Illegal Minecraft rotation angle: " + box);
                    if (rotation.has("rescale")) {
                        assertFalse(rotation.get("rescale").getAsBoolean(),
                                "rescale=true breaks 1:1 texel density: " + box);
                    }
                    // Verify all 8 rotated corners stay strictly inside [-16, 32]
                    checkRotatedBounds(loArr, hiArr, rotation, box.toString());
                }

                for (var entry : box.getAsJsonObject("faces").entrySet()) {
                    String side = entry.getKey();
                    int normal = switch (side) {
                        case "east", "west" -> 0;
                        case "up", "down" -> 1;
                        case "north", "south" -> 2;
                        default -> throw new AssertionError(side);
                    };
                    if (zeroAxes == 1) {
                        assertEquals(zeroAxisIndex, normal,
                                "Zero-thickness sheet may only expose faces along its thin axis: " + box);
                    }
                    int uAxis = normal == 0 ? 2 : 0;
                    int vAxis = normal == 1 ? 2 : 1;
                    int du = (int) (hiArr[uAxis] - loArr[uAxis]);
                    int dv = (int) (hiArr[vAxis] - loArr[vAxis]);
                    assertTrue(du > 0 && dv > 0, "Degenerate face: " + box);

                    if (rotation == null) {
                        boolean positive = side.equals("east") || side.equals("up") || side.equals("south");
                        int plane = (int) (positive ? hiArr[normal] : loArr[normal]);
                        var face = new Face(side, plane, (int) loArr[uAxis], (int) loArr[vAxis],
                                (int) hiArr[uAxis], (int) hiArr[vAxis]);
                        assertFalse(allAxisAlignedSurfaces.stream().anyMatch(face::overlaps),
                                "Overlapping Z-fighting face in factory_" + state + ": " + face);
                        allAxisAlignedSurfaces.add(face);
                        if (layerName.equals("arcs")) {
                            arcSurfaces.add(face);
                        } else {
                            baseSurfaces.add(face);
                        }
                    }

                    var data = entry.getValue().getAsJsonObject();
                    assertEquals("#atlas", data.get("texture").getAsString());
                    assertFalse(data.has("rotation"), "Face UV rotation not allowed: " + box);
                    assertFalse(data.has("cullface"), "Multiblock face must not set cullface: " + box);

                    var uv = data.getAsJsonArray("uv");
                    for (var coordinate : uv) {
                        double pixel = coordinate.getAsDouble() * size / 16.0;
                        assertTrue(pixel >= 0.0 && pixel <= size && Math.abs(pixel - Math.rint(pixel)) < 1e-6,
                                "UV not aligned to integer texel grid: " + uv + " on " + box);
                    }
                    double uvW = Math.abs(uv.get(2).getAsDouble() - uv.get(0).getAsDouble()) * size / 16.0;
                    double uvH = Math.abs(uv.get(3).getAsDouble() - uv.get(1).getAsDouble()) * size / 16.0;
                    assertEquals(du, uvW, 1e-6, "Horizontal texel density != 1:1 on " + side + " of " + box);
                    assertEquals(dv, uvH, 1e-6, "Vertical texel density != 1:1 on " + side + " of " + box);
                }
            }
        }
        return new ModelReport(baseSurfaces, arcSurfaces, hasArcs);
    }

    private record ResolvedLayer(String renderType, Map<String, String> textures, List<JsonObject> elements) {}

    private static ResolvedLayer resolveChildLayer(JsonObject child) throws IOException {
        Map<String, String> textures = new HashMap<>();
        List<JsonObject> elements = new ArrayList<>();
        String renderType = child.has("render_type") ? child.get("render_type").getAsString() : null;

        if (child.has("parent")) {
            String parentRef = child.get("parent").getAsString();
            assertTrue(parentRef.startsWith("ae2lt:"), parentRef);
            Path parentPath = ASSETS.resolve("models/" + parentRef.substring("ae2lt:".length()) + ".json");
            assertTrue(Files.exists(parentPath), "Missing parent model: " + parentPath);
            var parentObj = JsonParser.parseString(Files.readString(parentPath)).getAsJsonObject();
            if (parentObj.has("textures")) {
                for (var e : parentObj.getAsJsonObject("textures").entrySet()) {
                    textures.put(e.getKey(), e.getValue().getAsString());
                }
            }
            if (parentObj.has("elements")) {
                for (var el : parentObj.getAsJsonArray("elements")) {
                    elements.add(el.getAsJsonObject());
                }
            }
            if (renderType == null && parentObj.has("render_type")) {
                renderType = parentObj.get("render_type").getAsString();
            }
        }

        if (child.has("textures")) {
            for (var e : child.getAsJsonObject("textures").entrySet()) {
                textures.put(e.getKey(), e.getValue().getAsString());
            }
        }
        if (child.has("elements")) {
            elements.clear();
            for (var el : child.getAsJsonArray("elements")) {
                elements.add(el.getAsJsonObject());
            }
        }
        assertNotNull(renderType, "Layer missing render_type");
        return new ResolvedLayer(renderType, textures, elements);
    }

    private static void checkRotatedBounds(double[] lo, double[] hi, JsonObject rotation, String desc) {
        JsonArray origin = rotation.getAsJsonArray("origin");
        double ox = origin.get(0).getAsDouble();
        double oy = origin.get(1).getAsDouble();
        double oz = origin.get(2).getAsDouble();
        double rad = Math.toRadians(rotation.get("angle").getAsDouble());
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        String axis = rotation.get("axis").getAsString();

        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                for (int iz = 0; iz < 2; iz++) {
                    double x = (ix == 0 ? lo[0] : hi[0]) - ox;
                    double y = (iy == 0 ? lo[1] : hi[1]) - oy;
                    double z = (iz == 0 ? lo[2] : hi[2]) - oz;
                    double rx = x, ry = y, rz = z;
                    switch (axis) {
                        case "x" -> { ry = y * cos - z * sin; rz = y * sin + z * cos; }
                        case "y" -> { rx = x * cos + z * sin; rz = -x * sin + z * cos; }
                        case "z" -> { rx = x * cos - y * sin; ry = x * sin + y * cos; }
                    }
                    double wx = rx + ox, wy = ry + oy, wz = rz + oz;
                    assertTrue(wx >= -16.0001 && wx <= 32.0001
                                    && wy >= -16.0001 && wy <= 32.0001
                                    && wz >= -16.0001 && wz <= 32.0001,
                            "Rotated vertex out of [-16, 32] bounds: (" + wx + "," + wy + "," + wz + ") on " + desc);
                }
            }
        }
    }
}
