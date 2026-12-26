package com.moakiee.ae2lt.recipe;

import appeng.api.ids.AEComponents;
import appeng.core.definitions.AEBlocks;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.moakiee.ae2lt.registry.*;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.serialization.Codec;
import de.mari_023.ae2wtlib.api.AE2wtlibComponents;
import de.mari_023.ae2wtlib.api.registration.WTDefinition;
import de.mari_023.ae2wtlib.api.terminal.ItemWUT;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

public final class TianshuUpgradeRecipe extends ShapelessRecipe {
    private final boolean pattern, universal;

    public TianshuUpgradeRecipe(boolean pattern, boolean universal) {
        super("", CraftingBookCategory.MISC, display(pattern, universal, true), ingredients(pattern, universal));
        this.pattern = pattern;
        this.universal = universal;
    }

    private static String module(boolean pattern) { return pattern ? "pattern_encoding" : "crafting"; }

    private static ItemStack display(boolean pattern, boolean universal, boolean upgraded) {
        if (universal) {
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2wtlib:wireless_universal_terminal")));
            var definition = WTDefinition.of((upgraded ? "tianshu_" : "") + module(pattern));
            stack.set(definition.componentType(), Unit.INSTANCE);
            stack.set(AE2wtlibComponents.CURRENT_TERMINAL, definition);
            return stack;
        }
        if (upgraded) return new ItemStack(pattern ? ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get()
                : ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(pattern
                ? "ae2wtlib:wireless_pattern_encoding_terminal" : "ae2:wireless_crafting_terminal")));
    }

    private static NonNullList<Ingredient> ingredients(boolean pattern, boolean universal) {
        var list = NonNullList.<Ingredient>create();
        list.add(Ingredient.of(display(pattern, universal, false)));
        list.add(Ingredient.of(ModItems.OVERLOAD_PROCESSOR.get()));
        if (!pattern) {
            list.add(Ingredient.of(ModBlocks.OVERLOAD_ALLOY_ANVIL.get()));
            list.add(Ingredient.of(Items.SMITHING_TABLE));
            list.add(Ingredient.of(Items.STONECUTTER));
            list.add(Ingredient.of(AEBlocks.CELL_WORKBENCH.block()));
        }
        return list;
    }

    @Override public boolean matches(CraftingInput input, Level level) {
        return super.matches(input, level) && !assemble(input, level.registryAccess()).isEmpty();
    }

    @Override public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        for (var stack : input.items()) {
            if (!(stack.getItem() instanceof WirelessTerminalItem source) || !getIngredients().getFirst().test(stack)) continue;
            var result = universal ? stack.copyWithCount(1) : stack.transmuteCopy(display(pattern, false, true).getItem(), 1);
            if (universal) {
                var old = WTDefinition.of(module(pattern));
                var next = WTDefinition.of("tianshu_" + module(pattern));
                if (!stack.has(old.componentType()) || stack.has(next.componentType())) return ItemStack.EMPTY;
                result.remove(old.componentType());
                result.set(next.componentType(), Unit.INSTANCE);
                if (old.equals(stack.get(AE2wtlibComponents.CURRENT_TERMINAL))) result.set(AE2wtlibComponents.CURRENT_TERMINAL, next);
            }
            var target = (WirelessTerminalItem) result.getItem();
            double energy = source.getAECurrentPower(stack);
            result.remove(AEComponents.ENERGY_CAPACITY);
            result.remove(AEComponents.STORED_ENERGY);
            result.remove(AEComponents.UPGRADES);
            var upgrades = target.getUpgrades(result);
            for (var card : source.getUpgrades(stack.copy())) {
                if (!card.isEmpty() && !upgrades.addItems(card.copy()).isEmpty()) return ItemStack.EMPTY;
            }
            if (target instanceof ItemWUT wut) wut.onUpgradesChanged(result, upgrades);
            if (!Double.isFinite(energy) || energy < 0 || energy > target.getAEMaxPower(result)) return ItemStack.EMPTY;
            result.set(AEComponents.STORED_ENERGY, energy);
            return result;
        }
        return ItemStack.EMPTY;
    }

    @Override public RecipeSerializer<?> getSerializer() { return ModRecipeTypes.TIANSHU_UPGRADE.get(); }

    public static final class Serializer implements RecipeSerializer<TianshuUpgradeRecipe> {
        private static final MapCodec<TianshuUpgradeRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.BOOL.fieldOf("pattern").forGetter(r -> r.pattern),
                Codec.BOOL.fieldOf("universal").forGetter(r -> r.universal)).apply(i, TianshuUpgradeRecipe::new));
        @Override public MapCodec<TianshuUpgradeRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, TianshuUpgradeRecipe> streamCodec() {
            return StreamCodec.of((buf, r) -> { buf.writeBoolean(r.pattern); buf.writeBoolean(r.universal); },
                    buf -> new TianshuUpgradeRecipe(buf.readBoolean(), buf.readBoolean()));
        }
    }
}
