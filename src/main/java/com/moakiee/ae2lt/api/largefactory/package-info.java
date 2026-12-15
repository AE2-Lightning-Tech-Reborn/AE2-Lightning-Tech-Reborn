/**
 * Public API for extending the Large Overload Processing Factory with custom process cores,
 * whole {@link net.minecraft.world.item.crafting.RecipeType} adapters, and process-bound custom recipes.
 *
 * <p>All entry points are safe to call from Java addons (typically during {@code FMLCommonSetupEvent})
 * and KubeJS scripts ({@code StartupEvents} for process cores, {@code StartupEvents} or
 * {@code ServerEvents.recipes} for recipe adapters and custom recipes).
 */
package com.moakiee.ae2lt.api.largefactory;
