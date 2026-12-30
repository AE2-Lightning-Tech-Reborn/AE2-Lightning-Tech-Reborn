package com.moakiee.ae2lt.arc.world;

import com.google.gson.*;
import com.moakiee.ae2lt.arc.engine.*;
import com.moakiee.ae2lt.arc.recipe.ArcScripts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.*;

final class ArcCallbackScope implements ArcScripts.Access {
    private final ArcMaterialLedger ledger;
    private final List<ArcHit> hits;
    private boolean open;
    private boolean commit;

    ArcCallbackScope(ArcMaterialLedger ledger, List<ArcHit> hits) {
        this.ledger = ledger;
        this.hits = hits;
    }

    static String summary(List<ArcHit> hits, Boolean matched) {
        if (hits.isEmpty()) return null;
        JsonObject data = new JsonObject();
        data.addProperty("matched", matched);
        var array = new JsonArray();
        for (var h : hits) {
            var item = new JsonObject();
            item.addProperty("axis", h.axis().name().toLowerCase(Locale.ROOT));
            item.addProperty("length", h.length());
            item.addProperty("age", h.age());
            item.addProperty("surge", h.surge());
            array.add(item);
        }
        data.add("hits", array);
        return data.toString();
    }

    JsonElement call(ResourceLocation id, String state, Boolean matched, String last, ServerLevel level, BlockPos pos) {
        commit = pos != null;
        var arc = hits.isEmpty() ? new JsonObject() : JsonParser.parseString(summary(hits, matched)).getAsJsonObject();
        if (hits.isEmpty()) {
            arc.add("hits", new JsonArray());
            arc.add("matched", JsonNull.INSTANCE);
        }
        arc.add("last", last == null ? JsonNull.INSTANCE : JsonParser.parseString(last));
        open = true;
        try {
            return ArcScripts.get(!commit, id).run(state, arc, this, level, pos);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("callback " + id + " " + ex.getMessage(), ex);
        } finally {
            open = false;
        }
    }

    private static List<ArcProgram.Column> columns(JsonElement rows) {
        JsonObject obj = new JsonObject();
        obj.add("ingredients", rows);
        var columns = ArcProgramCodec.columns(obj);
        for (var c : columns) {
            if (!BuiltInRegistries.ITEM.containsKey(c.input()) || !BuiltInRegistries.ITEM.containsKey(c.output())) {
                throw new IllegalArgumentException("Unknown stand material " + c);
            }
        }
        return columns;
    }

    private List<ArcMatchPlan.Assignment> find(List<ArcProgram.Column> columns, String axis) {
        if (!open) throw new IllegalStateException("Expired arc callback");
        var chosen = "all".equals(axis) ? hits : hits.stream()
                .filter(h -> h.axis().name().equalsIgnoreCase(axis)).toList();
        return ledger.live.allocate(List.of(), columns, chosen);
    }

    @Override public List<String> test(JsonElement inputs) {
        var rows = new JsonArray();
        rows.add(inputs);
        rows.add(new JsonArray());
        var columns = columns(rows);
        List<String> results = new ArrayList<>();
        for (var axis : List.of("x", "y", "z")) if (find(columns, axis) != null) results.add(axis);
        if (results.isEmpty() && find(columns, "all") != null) results.add("all");
        return results;
    }

    @Override public boolean convert(JsonElement rows, String axis) {
        if (!commit || !open) throw new IllegalStateException("Conversion requires an active commit");
        var allocation = find(columns(rows), axis);
        return allocation != null && ledger.commit(allocation, true, () -> true);
    }

    record Decision(boolean reject, boolean reset, boolean consume, String state, String target,
                    boolean explicitTarget, ResourceLocation output) {
        static Decision parse(ArcProgram p, String state, String target, JsonElement value) {
            if (value.isJsonNull()) return new Decision(false, true, false, "null", null, false, null);
            if (value instanceof JsonPrimitive b && b.isBoolean() && !b.getAsBoolean()) {
                return new Decision(true, false, false, state, null, false, null);
            }
            if (!value.isJsonObject()) throw new IllegalArgumentException("Expected commit object, false or null");
            var obj = value.getAsJsonObject();
            for (var key : obj.keySet()) {
                if (!Set.of("state", "next", "consume", "output").contains(key)) throw new IllegalArgumentException("Unknown " + key);
            }
            if (obj.has("consume") && (!(obj.get("consume") instanceof JsonPrimitive v) || !v.isBoolean())) {
                throw new IllegalArgumentException("Expected boolean consume");
            }
            if (obj.has("next")) {
                target = obj.get("next").isJsonNull() ? null : name(obj.get("next"));
                if (target != null && !p.stateMachine()) {
                    throw new IllegalArgumentException("Named next requires a state_machine: " + target);
                }
            }
            if (!p.knownTarget(target)) throw new IllegalArgumentException("Unknown next " + target);
            ResourceLocation output = null;
            if (obj.has("output")) {
                output = ResourceLocation.parse(name(obj.get("output")));
                if (target != null || !BuiltInRegistries.BLOCK.containsKey(output) || output.equals(ArcProgram.AIR)) {
                    throw new IllegalArgumentException("Invalid output " + output + " with next " + target);
                }
            }
            return new Decision(false, false, !obj.has("consume") || obj.get("consume").getAsBoolean(),
                    obj.has("state") ? obj.get("state").toString() : state, target, obj.has("next"), output);
        }

        private static String name(JsonElement value) {
            if (value instanceof JsonPrimitive s && s.isString()) return s.getAsString();
            throw new IllegalArgumentException("Expected a string identifier");
        }
    }
}
