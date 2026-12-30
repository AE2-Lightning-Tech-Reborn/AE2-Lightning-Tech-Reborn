package com.moakiee.ae2lt.arc.recipe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.moakiee.ae2lt.arc.engine.ArcProgramCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.*;

/** Optional server bridge. Only declarations, never callback objects, enter recipe snapshots. */
public final class ArcScripts {
    private ArcScripts() {}

    public interface Access {
        List<String> test(JsonElement items);
        boolean convert(JsonElement rows, String axis);
    }

    @FunctionalInterface
    public interface Callback {
        JsonElement run(String state, JsonObject arc, Access access, ServerLevel level, BlockPos pos);
    }

    private static final Map<ResourceLocation, Callback> TICKS = new HashMap<>(), COMMITS = new HashMap<>();
    private static final Map<ResourceLocation, JsonObject> DECLARATIONS = new LinkedHashMap<>();
    private static UUID generation = UUID.randomUUID();

    public static void reset() {
        generation = UUID.randomUUID();
        TICKS.clear();
        COMMITS.clear();
        DECLARATIONS.clear();
        ArcRecipeIndex.invalidate();
    }

    public static UUID generation() { return generation; }
    public static boolean hasTick(ResourceLocation id) { return TICKS.get(id) != null; }
    public static boolean hasCommit(ResourceLocation id) { return COMMITS.get(id) != null; }

    public static void register(boolean tick, ResourceLocation id, Callback callback) {
        var hooks = tick ? TICKS : COMMITS;
        if (hooks.containsKey(id)) {
            com.mojang.logging.LogUtils.getLogger().error("Duplicate arc {} callback {}", tick ? "tick" : "commit", id);
            hooks.put(id, null);
        } else hooks.put(id, callback);
    }

    public static Callback get(boolean tick, ResourceLocation id) {
        return Objects.requireNonNull((tick ? TICKS : COMMITS).get(id), "Missing callback " + id);
    }

    public static ResourceLocation declare(ResourceLocation input, JsonObject definition) {
        var id = ResourceLocation.fromNamespaceAndPath("ae2lt", "script/arc/" + input.getNamespace() + "/" + input.getPath());
        var unique = id;
        for (int i = 1; DECLARATIONS.containsKey(unique); i++) unique = id.withSuffix("_" + i);
        DECLARATIONS.put(unique, definition);
        return unique;
    }

    static List<ArcCatalog.Entry> definitions() {
        var entries = new ArrayList<ArcCatalog.Entry>();
        DECLARATIONS.forEach((id, json) -> {
            try {
                entries.add(new ArcCatalog.Entry(id, ArcProgramCodec.parse(json, true)));
            } catch (RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().error("Invalid script arc recipe {} ({})", id, ex.getMessage());
            }
        });
        return entries;
    }
}
