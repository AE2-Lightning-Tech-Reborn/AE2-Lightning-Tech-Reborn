package com.moakiee.ae2lt.tiangong;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

public final class FirmamentAffixes {
    public static final String ID = "ae2lt:firmament";
    private static final String MYTHIC_SHORT = "mythic";
    private static final String MYTHIC_FULL = "apotheosis:mythic";

    private FirmamentAffixes() {}

    public static JsonElement extend(String path, JsonElement source) {
        if (!source.isJsonObject()) return source;
        var original = source.getAsJsonObject();
        if (original.get("rarities") instanceof JsonArray rarities
                && (rarities.contains(new JsonPrimitive(MYTHIC_SHORT)) || rarities.contains(new JsonPrimitive(MYTHIC_FULL)))
                && !rarities.contains(new JsonPrimitive(ID))) {
            var result = original.deepCopy();
            result.getAsJsonArray("rarities").add(ID);
            return result;
        }
        if (!(original.get("values") instanceof JsonObject values) || values.has(ID)) return source;
        String sourceKey = values.has(MYTHIC_SHORT) ? MYTHIC_SHORT : values.has(MYTHIC_FULL) ? MYTHIC_FULL : null;
        if (sourceKey == null) return source;
        var result = original.deepCopy();
        var upgraded = values.get(sourceKey).deepCopy();
        if (upgraded instanceof JsonObject value) {
            if (isStepFunction(value)) {
                adjustStep(path, value);
            } else if (value.has("duration") && value.has("amplifier")) {
                scaleStep(value.get("duration"), 3);
                scaleStep(value.get("amplifier"), 2);
                if (value.has("cooldown") && value.get("cooldown").isJsonPrimitive()) {
                    value.addProperty("cooldown", Math.max(1, value.get("cooldown").getAsInt() / 2));
                }
            } else if (path.equals("heavy_weapon/special/cleaving")) {
                value.add("chance", stepRange(0.4, 0.7, 0.05));
                value.add("targets", stepRange(3, 10, 1));
            }
        } else if (upgraded instanceof JsonArray areas && path.equals("breaker/special/radial")) {
            for (var area : areas) {
                if (!(area instanceof JsonObject size)) continue;
                for (String axis : new String[] {"x", "y"}) {
                    if (size.has(axis)) size.addProperty(axis, Math.min(9, size.get(axis).getAsInt() + 4));
                }
            }
        }
        result.getAsJsonObject("values").add(ID, upgraded);
        return result;
    }

    private static boolean isStepFunction(JsonObject value) {
        return value.has("min") && value.has("steps") && value.has("step");
    }

    private static void adjustStep(String path, JsonObject value) {
        double min = value.get("min").getAsDouble();
        int steps = value.get("steps").getAsInt();
        double step = value.get("step").getAsDouble();
        double max = min + steps * step;
        if (path.equals("heavy_weapon/special/executing")) {
            value.addProperty("min", 0.4);
            value.addProperty("steps", 45);
            value.addProperty("step", 0.005);
            return;
        }
        if (path.equals("sword/special/festive")) {
            value.addProperty("min", 0.03);
            value.addProperty("steps", 30);
            value.addProperty("step", 0.005);
            return;
        }
        if (path.startsWith("armor/dmg_reduction/")) {
            setMax(value, min, step, Math.min(max * 3, (0.95 + min) / 2));
            return;
        }
        double ceiling = switch (path) {
            case "sword/attribute/violent", "armor/attribute/ironforged", "shield/attribute/ironforged" -> 20;
            case "heavy_weapon/attribute/giant_slaying", "sword/attribute/vampiric" -> 0.45;
            case "sword/attribute/intricate", "ranged/special/spectral",
                 "armor/attribute/stalwart", "shield/attribute/stalwart" -> Math.floor(50 * (1 + min)) / 100;
            case "armor/attribute/gravitational" -> -0.6;
            case "armor/attribute/elastic", "breaker/special/enlightened" -> max;
            default -> max * 3;
        };
        setMax(value, min, step, ceiling);
    }

    private static void scaleStep(JsonElement field, int factor) {
        if (field instanceof JsonObject range && isStepFunction(range)) {
            double min = range.get("min").getAsDouble();
            int steps = range.get("steps").getAsInt();
            double step = range.get("step").getAsDouble();
            double max = min + steps * step;
            setMax(range, min, step, max * factor);
        }
    }

    private static void setMax(JsonObject value, double min, double step, double targetMax) {
        if (step == 0) {
            if (targetMax != min) {
                value.addProperty("steps", 1);
                value.addProperty("step", targetMax - min);
            }
            return;
        }
        int computed = Math.max(1, (int) Math.round((targetMax - min) / step));
        value.addProperty("steps", computed);
    }

    private static JsonObject stepRange(double min, double max, double step) {
        var value = new JsonObject();
        value.addProperty("min", min);
        value.addProperty("steps", Math.max(1, (int) Math.round((max - min) / step)));
        value.addProperty("step", step);
        return value;
    }
}
