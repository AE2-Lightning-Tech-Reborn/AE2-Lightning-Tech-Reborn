package com.moakiee.ae2lt.tiangong;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

public final class FirmamentAffixes {
    public static final String ID = "ae2lt:firmament";
    private static final String MYTHIC = "apotheosis:mythic";

    private FirmamentAffixes() {}

    public static JsonElement extend(String path, JsonElement source) {
        if (!source.isJsonObject()) return source;
        var original = source.getAsJsonObject();
        if (original.get("rarities") instanceof JsonArray rarities && rarities.contains(new JsonPrimitive(MYTHIC))
                && !rarities.contains(new JsonPrimitive(ID))) {
            var result = original.deepCopy();
            result.getAsJsonArray("rarities").add(ID);
            return result;
        }
        if (!(original.get("values") instanceof JsonObject values) || !values.has(MYTHIC) || values.has(ID)) return source;
        var result = original.deepCopy();
        var upgraded = values.get(MYTHIC).deepCopy();
        if (upgraded instanceof JsonObject value) {
            if (value.has("min") && value.has("max")) {
                adjustRange(path, value);
            } else if (value.has("duration") && value.has("amplifier")) {
                scale(value.get("duration"), 3);
                scale(value.get("amplifier"), 2);
                if (value.has("cooldown") && value.get("cooldown").isJsonPrimitive()) {
                    value.addProperty("cooldown", Math.max(1, value.get("cooldown").getAsInt() / 2));
                }
            } else if (path.equals("melee/cleaving")) {
                value.add("chance", range(0.4, 0.7, 0.05));
                value.add("targets", range(3, 10, 1));
            } else if (path.equals("melee/festive")) {
                value.add("chance", range(0.03, 0.18, 0.005));
            } else if (path.equals("breaker/ability/supermassive")) {
                value.addProperty("x", 9);
                value.addProperty("y", 9);
            }
        } else if (upgraded instanceof JsonArray areas && path.equals("breaker/ability/supermassive")) {
            for (var area : areas) {
                if (!(area instanceof JsonObject size)) continue;
                size.addProperty("x", 9);
                size.addProperty("y", 9);
            }
        } else if (upgraded instanceof JsonArray areas && path.equals("breaker/effect/radial")) {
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

    private static void adjustRange(String path, JsonObject value) {
        double min = value.get("min").getAsDouble();
        double max = value.get("max").getAsDouble();
        if (path.equals("melee/executing")) {
            value.addProperty("min", 0.4);
            value.addProperty("max", 0.625);
            value.addProperty("step", 0.005);
            return;
        }
        if (path.startsWith("armor/dmg_reduction/")) {
            value.addProperty("max", Math.min(max * 3, (0.95 + min) / 2));
            return;
        }
        double ceiling = switch (path) {
            case "melee/attribute/violent", "armor/attribute/ironforged" -> 20;
            case "melee/attribute/giant_slaying", "melee/attribute/vampiric" -> 0.45;
            case "melee/attribute/intricate", "ranged/spectral", "armor/attribute/stalwart" -> Math.floor(50 * (1 + min)) / 100;
            case "armor/attribute/gravitational" -> -0.6;
            case "armor/attribute/fireproof", "armor/attribute/elastic", "breaker/ability/enlightened" -> max;
            case "armor/attribute/timekeeping" -> 0.25;
            default -> max * 3;
        };
        value.addProperty("max", ceiling);
    }

    private static void scale(JsonElement field, int factor) {
        if (field instanceof JsonObject range && range.has("max")) {
            range.addProperty("max", range.get("max").getAsDouble() * factor);
        }
    }

    private static JsonObject range(double min, double max, double step) {
        var value = new JsonObject();
        value.addProperty("min", min);
        value.addProperty("max", max);
        value.addProperty("step", step);
        return value;
    }
}
