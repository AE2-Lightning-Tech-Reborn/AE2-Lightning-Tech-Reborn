package com.moakiee.ae2lt.machine.overloadfactory.recipe;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class ExactItemTemplateIngredientTest {
    @Test
    void exactMatchingIncludesDefaultsAndRejectsAdditionalComponents() {
        var ingredient = ExactItemTemplateIngredient.of(new ItemStackTemplate(Items.DIAMOND));
        var stack = new ItemStack(Items.DIAMOND, 4);
        assertTrue(ingredient.test(stack));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Extra component"));
        assertFalse(ingredient.test(stack));
        assertFalse(ingredient.test(new ItemStack(Items.EMERALD)));
    }

    @Test
    void templatePatchCombinesWithDefaultsForExactMatching() {
        var patch = DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("Required")).build();
        var ingredient = ExactItemTemplateIngredient.of(new ItemStackTemplate(Items.DIAMOND, patch));
        assertFalse(ingredient.test(new ItemStack(Items.DIAMOND)));
        var matching = new ItemStack(Items.DIAMOND);
        matching.applyComponents(patch);
        assertTrue(ingredient.test(matching));
        matching.set(DataComponents.CUSTOM_NAME, Component.literal("Different"));
        assertFalse(ingredient.test(matching));
    }
}
