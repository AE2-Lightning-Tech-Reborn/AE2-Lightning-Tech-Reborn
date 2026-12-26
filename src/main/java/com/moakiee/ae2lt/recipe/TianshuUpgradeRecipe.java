package com.moakiee.ae2lt.recipe;

import appeng.api.ids.AEComponents;
import appeng.core.definitions.AEBlocks;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.moakiee.ae2lt.registry.*;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.serialization.Codec;
import de.mari_023.ae2wtlib.api.AE2wtlibComponents;
import de.mari_023.ae2wtlib.api.registration.WTDefinition;
import de.mari_023.ae2wtlib.api.terminal.ItemWUT;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

public final class TianshuUpgradeRecipe extends ShapelessRecipe {
    private final boolean pattern, universal;

    public TianshuUpgradeRecipe(boolean pattern, boolean universal) {
        super(new Recipe.CommonInfo(true), new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
                output(pattern, universal),
                ingredients(pattern, universal));
        this.pattern = pattern;
        this.universal = universal;
    }

    private static String module(boolean pattern) { return pattern ? "pattern_encoding" : "crafting"; }

    private static Item terminal(boolean pattern, boolean universal) {
        if (universal) return BuiltInRegistries.ITEM.getValue(Identifier.parse("ae2wtlib:wireless_universal_terminal"));
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(pattern
                ? "ae2wtlib:wireless_pattern_encoding_terminal" : "ae2:wireless_crafting_terminal"));
    }

    private static Item upgraded(boolean pattern) {
        return pattern ? ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get()
                : ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get();
    }

    // Recipe loading precedes component binding. Only instantiate stacks during crafting.
    private static ItemStackTemplate output(boolean pattern, boolean universal) {
        if (!universal) return new ItemStackTemplate(upgraded(pattern));
        var definition = WTDefinition.of("tianshu_" + module(pattern));
        var patch = DataComponentPatch.builder()
                .set(definition.componentType(), Unit.INSTANCE)
                .set(AE2wtlibComponents.CURRENT_TERMINAL, definition)
                .build();
        return new ItemStackTemplate(terminal(pattern, true), patch);
    }

    private static NonNullList<Ingredient> ingredients(boolean pattern, boolean universal) {
        var list = NonNullList.<Ingredient>create();
        list.add(Ingredient.of(terminal(pattern, universal)));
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
        return super.matches(input, level) && !assemble(input).isEmpty();
    }

    @Override public ItemStack assemble(CraftingInput input) {
        for (var stack : input.items()) {
            if (!(stack.getItem() instanceof WirelessTerminalItem source) || !stack.is(terminal(pattern, universal))) continue;
            var result = universal ? stack.copyWithCount(1) : stack.transmuteCopy(upgraded(pattern), 1);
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

    @Override public RecipeSerializer<ShapelessRecipe> getSerializer() { return ModRecipeTypes.TIANSHU_UPGRADE.get(); }

    public static final RecipeSerializer<ShapelessRecipe> SERIALIZER = new RecipeSerializer<>(
            RecordCodecBuilder.mapCodec(i -> i.group(
                    Codec.BOOL.fieldOf("pattern").forGetter(r -> ((TianshuUpgradeRecipe) r).pattern),
                    Codec.BOOL.fieldOf("universal").forGetter(r -> ((TianshuUpgradeRecipe) r).universal)
            ).apply(i, TianshuUpgradeRecipe::new)),
            StreamCodec.of((buf, r) -> {
                var upgrade = (TianshuUpgradeRecipe) r;
                buf.writeBoolean(upgrade.pattern);
                buf.writeBoolean(upgrade.universal);
            }, buf -> new TianshuUpgradeRecipe(buf.readBoolean(), buf.readBoolean())));
}
