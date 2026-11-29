package com.moakiee.ae2lt.machine.overloadfactory.recipe;

import java.util.Collection;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.crafting.*;

/** Installs a native RecipeMap, as the data reload does, without a running server. */
final class TestRecipeManager extends RecipeManager {
    TestRecipeManager() { super(new RegistryAccess.ImmutableRegistryAccess(java.util.List.of(
            new net.minecraft.core.MappedRegistry<>(net.minecraft.core.registries.Registries.RECIPE, com.mojang.serialization.Lifecycle.stable()).freeze()))); }
    void replaceRecipes(Collection<? extends RecipeHolder<?>> recipes) {
        try {
            var field = RecipeManager.class.getDeclaredField("recipes");
            field.setAccessible(true);
            field.set(this, RecipeMap.createClient(new java.util.ArrayList<RecipeHolder<?>>(recipes)));
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
}
