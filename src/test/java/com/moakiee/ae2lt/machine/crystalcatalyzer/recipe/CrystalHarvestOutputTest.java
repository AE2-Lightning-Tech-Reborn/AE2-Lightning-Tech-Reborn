package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CrystalHarvestOutputTest {
    private static final ResourceLocation CLUSTER = new ResourceLocation("minecraft:amethyst_cluster");

    @BeforeAll
    static void bootstrap() {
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
        assertTrue(scaled.singleProduct(List.of(drops.get(0), new ItemStack(Items.DIAMOND))).isEmpty());
        assertTrue(CrystalHarvestOutput.scaled(CLUSTER, Integer.MAX_VALUE).singleProduct(drops).isEmpty());
    }

    @Test
    void multiplierAndFixedCountAreExclusive() {
        var json = JsonParser.parseString("{\"harvestBlock\":\"minecraft:amethyst_cluster\"}").getAsJsonObject();
        var drops = List.of(new ItemStack(Items.AMETHYST_SHARD, 2));
        assertEquals(1, ((CrystalHarvestOutput) CrystalCatalyzerOutput.fromJson(json)).singleProduct(drops).getCount());
        json.addProperty("harvestMultiplier", 0);
        assertThrows(IllegalArgumentException.class, () -> CrystalCatalyzerOutput.fromJson(json));
        json.addProperty("harvestMultiplier", 4);
        var output = ((CrystalHarvestOutput) CrystalCatalyzerOutput.fromJson(json));
        assertEquals(8, output.singleProduct(drops).getCount());
        json.addProperty("count", 16);
        assertThrows(com.google.gson.JsonSyntaxException.class, () -> CrystalCatalyzerOutput.fromJson(json));
    }
}
