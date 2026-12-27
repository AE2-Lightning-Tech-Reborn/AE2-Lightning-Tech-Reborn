package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.jetbrains.annotations.Nullable;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.conditions.ICondition;

/** Expand permanent budding families once per datapack load, before recipe scripts. */
public final class BuddingCrystalRecipeLoader {
    private static final TagKey<Block> PERMANENT = TagKey.create(Registries.BLOCK,
            Identifier.parse("ae2lt:permanent_budding_blocks"));

    private BuddingCrystalRecipeLoader() { }

    public static void addRecipes(Map<Identifier, JsonElement> json, DynamicOps<JsonElement> ops,
            ICondition.IContext context) {
        // Only explicit opt-ins from the pending block tag. c:budding_blocks includes decaying grades.
        var candidates = new TreeSet<Identifier>();
        context.getTag(PERMANENT).forEach(holder -> candidates.add(BuiltInRegistries.BLOCK.getKey(holder.value())));
        if (candidates.isEmpty()) return;

        var covered = existingCatalysts(json, ops, context);
        int added = 0;
        for (var id : candidates) {
            var recipeId = Identifier.fromNamespaceAndPath("ae2lt",
                    "crystal_catalyzer/" + id.getNamespace() + "/" + id.getPath());
            // Even a disabled datapack entry reserves its ID. This also preserves conditional AE2CS drops.
            if (json.containsKey(recipeId)) continue;
            var block = BuiltInRegistries.BLOCK.getValue(id);
            if (!(block.asItem() instanceof BlockItem item) || item.getBlock() != block || covered.contains(item)) continue;
            var cluster = clusterId(id);
            if (cluster == null || !BuiltInRegistries.BLOCK.containsKey(cluster)) continue;
            boolean geore = id.getNamespace().equals("geore");
            var recipe = new com.google.gson.JsonObject();
            recipe.addProperty("type", "ae2lt:crystal_catalyzer");
            recipe.addProperty("catalyst", id.toString());
            recipe.addProperty("catalystCount", 1);
            recipe.addProperty("energyPerCycle", 100_000);
            recipe.addProperty("requiresMatrix", geore);
            recipe.addProperty("minProcessTicks", geore ? 160 : 40);
            var output = new com.google.gson.JsonObject();
            output.addProperty("harvestBlock", cluster.toString());
            output.addProperty(geore ? "count" : "harvestMultiplier", 4);
            recipe.add("output", output);
            json.put(recipeId, recipe);
            added++;
        }
        if (added > 0) LogUtils.getLogger().info("Generated {} budding crystal recipes before recipe scripts", added);
    }

    // A pack may already supply a differently named recipe, including one with a custom fluid cost.
    private static Set<Item> existingCatalysts(Map<Identifier, JsonElement> json, DynamicOps<JsonElement> ops,
            ICondition.IContext context) {
        var covered = new HashSet<Item>();
        for (var entry : json.entrySet()) {
            if (entry.getKey().getPath().startsWith("_") || !entry.getValue().isJsonObject()) continue;
            var type = entry.getValue().getAsJsonObject().get("type");
            if (type == null || !type.isJsonPrimitive() || !"ae2lt:crystal_catalyzer".equals(type.getAsString())) continue;
            var decoded = net.neoforged.neoforge.common.conditions.ConditionalOps.createConditionalCodec(net.minecraft.world.item.crafting.Recipe.DIRECT_CODEC).parse(ops, entry.getValue()).result().orElse(java.util.Optional.empty());
            if (decoded.isEmpty() || !(decoded.get() instanceof CrystalCatalyzerRecipe recipe)
                    || recipe.mode() != Mode.CRYSTAL || recipe.catalyst().isEmpty()) continue;
            var ingredient = recipe.catalyst().get();
            if (ingredient.getCustomIngredient() != null) continue;
            var values = ingredient.getValues();
            var tag = values.unwrapKey();
            if (tag.isPresent()) context.getTag(tag.get()).forEach(h -> covered.add(h.value()));
            else values.forEach(h -> covered.add(h.value()));
        }
        return covered;
    }

    @Nullable
    static Identifier clusterId(Identifier id) {
        String path = id.getPath();
        if (path.startsWith("budding_")) return id.withPath(path.substring("budding_".length()) + "_cluster");
        if (path.endsWith("_budding")) return id.withPath(path.substring(0, path.length() - "_budding".length()) + "_cluster");
        if (path.endsWith("_budding_rock")) return id.withPath(path.substring(0, path.length() - "_budding_rock".length()) + "_crystal_cluster");
        if (path.endsWith("_mother_rock")) return id.withPath(path.substring(0, path.length() - "_mother_rock".length()) + "_crystal_cluster");
        return null;
    }
}
