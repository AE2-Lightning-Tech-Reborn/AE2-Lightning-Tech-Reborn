package com.moakiee.ae2lt.integration.mekanism;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.moakiee.ae2lt.test.MinecraftComponentsTestBase;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MekanismProtectionRecipesTest extends MinecraftComponentsTestBase {
    @ParameterizedTest
    @CsvSource({
            "module_laser_protection, laser_dissipation_unit, radiation_shielding_unit",
            "module_radiation_protection, radiation_shielding_unit, laser_dissipation_unit"
    })
    void nativeModuleTypeSelectsTheRequiredProtectionIngredient(String recipe, String required, String other)
            throws Exception {
        var json = JsonParser.parseString(Files.readString(Path.of(
                "src/main/resources/data/ae2lt/recipe/lightning_assembly/" + recipe + ".json"))).getAsJsonObject();
        var ingredient = Ingredient.CODEC.parse(JsonOps.INSTANCE,
                json.getAsJsonArray("inputs").get(1).getAsJsonObject().get("ingredient")).getOrThrow();
        var matching = module(required);
        assertTrue(ingredient.test(matching));
        matching.set(DataComponents.CUSTOM_NAME, Component.literal("Named module"));
        assertTrue(ingredient.test(matching));
        assertFalse(ingredient.test(module(other)));
        assertFalse(ingredient.test(ItemStack.EMPTY));
    }

    private static ItemStack module(String type) {
        return ItemStackTemplate.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"id":"mekanism:module","components":{"mekanism:module_type":"mekanism:%s"}}
                """.formatted(type))).getOrThrow().create();
    }
}
