package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CrystalHarvestOutputTest {
    private static final ResourceLocation CLUSTER = ResourceLocation.parse("minecraft:amethyst_cluster");

    @BeforeAll
    static void bootstrap() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void scaledHarvestSumsMatchingStacksAndKeepsLegacyFixedCounts() {
        var drops = List.of(new ItemStack(Items.AMETHYST_SHARD, 2), ItemStack.EMPTY, new ItemStack(Items.AMETHYST_SHARD, 3));
        var scaled = CrystalHarvestOutput.scaled(CLUSTER, 4);
        assertEquals(20, scaled.singleProduct(drops).getCount());
        assertEquals(4, new CrystalHarvestOutput(CLUSTER, 4).singleProduct(drops).getCount());
        assertTrue(scaled.singleProduct(List.of()).isEmpty());
        assertTrue(scaled.singleProduct(List.of(drops.getFirst(), new ItemStack(Items.DIAMOND))).isEmpty());
        assertTrue(CrystalHarvestOutput.scaled(CLUSTER, Integer.MAX_VALUE).singleProduct(drops).isEmpty());
    }

    @Test
    void multiplierAndFixedCountAreExclusiveAndRoundTripWithoutChangingQuantity() {
        var codec = CrystalHarvestOutput.CODEC;
        var json = JsonParser.parseString("{\"harvestBlock\":\"minecraft:amethyst_cluster\"}").getAsJsonObject();
        var drops = List.of(new ItemStack(Items.AMETHYST_SHARD, 2));
        assertEquals(1, codec.parse(JsonOps.INSTANCE, json).getOrThrow().singleProduct(drops).getCount());
        json.addProperty("harvestMultiplier", 0);
        assertTrue(codec.parse(JsonOps.INSTANCE, json).error().isPresent());
        json.addProperty("harvestMultiplier", 4);
        var output = codec.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(8, output.singleProduct(drops).getCount());
        assertEquals(json, codec.encodeStart(JsonOps.INSTANCE, output).getOrThrow());
        json.addProperty("count", 16);
        assertTrue(codec.parse(JsonOps.INSTANCE, json).error().isPresent());
    }
}
