package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.jetbrains.annotations.Nullable;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.crafting.conditions.ICondition;

/** Expand permanent budding families once per datapack load, before recipe scripts. */
public final class BuddingCrystalRecipeLoader {
    private static final TagKey<Block> PERMANENT = TagKey.create(Registries.BLOCK,
            new ResourceLocation("ae2lt:permanent_budding_blocks"));

    private BuddingCrystalRecipeLoader() { }

    public static void addRecipes(Map<ResourceLocation, JsonElement> json, ICondition.IContext context) {
        // Only explicit opt-ins from the pending block tag. c:budding_blocks includes decaying grades.
        var candidates = new TreeSet<ResourceLocation>();
        context.getTag(PERMANENT).forEach(holder -> candidates.add(BuiltInRegistries.BLOCK.getKey(holder.value())));
        if (candidates.isEmpty()) return;

        var covered = existingCatalysts(json, context);
        int added = 0;
        for (var id : candidates) {
            var recipeId = new ResourceLocation("ae2lt",
                    "crystal_catalyzer/" + id.getNamespace() + "/" + id.getPath());
            // Even a disabled datapack entry reserves its ID. This also preserves conditional AE2CS drops.
            if (json.containsKey(recipeId)) continue;
            var block = BuiltInRegistries.BLOCK.get(id);
            if (!(block.asItem() instanceof BlockItem item) || item.getBlock() != block || covered.contains(item)) continue;
            var cluster = clusterId(id);
            if (cluster == null || !BuiltInRegistries.BLOCK.containsKey(cluster)) continue;
            boolean geore = id.getNamespace().equals("geore");
            var recipe = new com.google.gson.JsonObject();
            recipe.addProperty("type", "ae2lt:crystal_catalyzer");
            var catalyst = new com.google.gson.JsonObject();
            catalyst.addProperty("item", id.toString());
            recipe.add("catalyst", catalyst);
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
    private static Set<Item> existingCatalysts(Map<ResourceLocation, JsonElement> json, ICondition.IContext context) {
        var covered = new HashSet<Item>();
        for (var entry : json.entrySet()) {
            if (entry.getKey().getPath().startsWith("_") || !entry.getValue().isJsonObject()) continue;
            var type = entry.getValue().getAsJsonObject().get("type");
            if (type == null || !type.isJsonPrimitive() || !"ae2lt:crystal_catalyzer".equals(type.getAsString())) continue;
            var data = entry.getValue().getAsJsonObject();
            try {
                if (!net.minecraftforge.common.crafting.CraftingHelper.processConditions(data, "conditions", context)) continue;
                if (net.minecraft.world.item.crafting.RecipeManager.fromJson(entry.getKey(), data, context)
                        instanceof CrystalCatalyzerRecipe recipe && recipe.mode() == Mode.CRYSTAL) {
                    recipe.catalyst().ifPresent(ingredient -> collect(ingredient.toJson(), context, covered));
                }
            } catch (RuntimeException ignored) {
                // RecipeManager reports malformed entries with their source ID.
            }
        }
        return covered;
    }

    private static void collect(JsonElement value, ICondition.IContext context, Set<Item> items) {
        if (value.isJsonArray()) {
            value.getAsJsonArray().forEach(element -> collect(element, context, items));
        } else if (value.isJsonObject()) {
            var ingredient = value.getAsJsonObject();
            if (ingredient.has("item")) items.add(BuiltInRegistries.ITEM.get(new ResourceLocation(ingredient.get("item").getAsString())));
            if (ingredient.has("tag")) context.getTag(TagKey.create(Registries.ITEM,
                    new ResourceLocation(ingredient.get("tag").getAsString()))).forEach(h -> items.add(h.value()));
        }
    }

    @Nullable
    static ResourceLocation clusterId(ResourceLocation id) {
        String path = id.getPath();
        if (path.startsWith("budding_")) return id.withPath(path.substring("budding_".length()) + "_cluster");
        if (path.endsWith("_budding")) return id.withPath(path.substring(0, path.length() - "_budding".length()) + "_cluster");
        if (path.endsWith("_budding_rock")) return id.withPath(path.substring(0, path.length() - "_budding_rock".length()) + "_crystal_cluster");
        if (path.endsWith("_mother_rock")) return id.withPath(path.substring(0, path.length() - "_mother_rock".length()) + "_crystal_cluster");
        return null;
    }
}
