package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import net.minecraft.resources.ResourceLocation;

/**
 * Keeps {@code ae2lt:firmament} isolated from Apotheosis 7.x's contiguous 0..N rarity ladder.
 *
 * <p>Apotheosis 1.20.1 requires all ordered rarities to have contiguous ordinals starting at 0,
 * and {@code Gem.validate()} checks every rarity in {@code RarityRegistry.getValues()} whose
 * ordinal falls inside a gem's {@code [minRarity, maxRarity]} range. Keeping {@code ae2lt:firmament}
 * at a high ordinal above all other rarities while excluding it from {@code RarityRegistry.ordered}
 * avoids collisions with addons such as Apotheotic Additions and Beyond Reforging, and prevents
 * {@code getMaxRarity()} from leaking a module-only tier into gem cutting or JEI.
 */
public final class FirmamentRarities {
    public static final ResourceLocation ID = new ResourceLocation("ae2lt", "firmament");
    public static final int DEFAULT_ORDINAL = 900;

    private FirmamentRarities() {}

    public static Map<ResourceLocation, JsonElement> ensureOrdinalAboveOthers(
            Map<ResourceLocation, JsonElement> entries) {
        var raw = entries.get(ID);
        if (!(raw instanceof JsonObject firmament) || firmament.size() == 0) {
            return entries;
        }
        int maxOther = -1;
        for (var entry : entries.entrySet()) {
            if (ID.equals(entry.getKey())) continue;
            if (entry.getValue() instanceof JsonObject other
                    && other.get("ordinal") instanceof JsonPrimitive ordinal
                    && ordinal.isNumber()) {
                maxOther = Math.max(maxOther, ordinal.getAsInt());
            }
        }
        boolean hasCurrent = firmament.get("ordinal") instanceof JsonPrimitive ordinal && ordinal.isNumber();
        int current = hasCurrent ? firmament.get("ordinal").getAsInt() : Integer.MIN_VALUE;
        if (hasCurrent && current > maxOther) {
            return entries;
        }
        long next = (long) maxOther + 1L;
        int target = next >= Integer.MAX_VALUE ? Integer.MAX_VALUE : Math.max(DEFAULT_ORDINAL, (int) next);
        var updated = firmament.deepCopy();
        updated.addProperty("ordinal", target);
        var copy = new LinkedHashMap<>(entries);
        copy.put(ID, updated);
        return copy;
    }

    public static <T> List<T> excludeFromOrdered(List<T> ordered, Function<T, ResourceLocation> idGetter) {
        boolean containsFirmament = false;
        for (var item : ordered) {
            if (ID.equals(idGetter.apply(item))) {
                containsFirmament = true;
                break;
            }
        }
        if (!containsFirmament) {
            return ordered;
        }
        return ordered.stream()
                .filter(item -> !ID.equals(idGetter.apply(item)))
                .toList();
    }
}
