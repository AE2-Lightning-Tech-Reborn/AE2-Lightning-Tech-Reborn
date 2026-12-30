package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import com.mojang.serialization.Codec;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

public record TiangongModuleEntries(List<ItemStack> entries) {
    public static final TiangongModuleEntries EMPTY = new TiangongModuleEntries(List.of());
    public static final Codec<TiangongModuleEntries> CODEC = ItemStack.OPTIONAL_CODEC.listOf()
            .xmap(TiangongModuleEntries::new, TiangongModuleEntries::entries);
    public static final StreamCodec<RegistryFriendlyByteBuf, TiangongModuleEntries> STREAM_CODEC =
            StreamCodec.composite(
                    ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()),
                    TiangongModuleEntries::entries,
                    TiangongModuleEntries::new);

    public TiangongModuleEntries {
        entries = compact(entries);
    }

    public int getCount(String itemId) {
        return entries.stream().filter(stack -> itemId.equals(id(stack))).mapToInt(ItemStack::getCount).sum();
    }

    public List<ItemStack> copies() {
        return entries.stream().map(ItemStack::copy).toList();
    }

    public static String id(ItemStack stack) {
        return stack == null || stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static List<ItemStack> compact(List<ItemStack> source) {
        if (source == null || source.isEmpty()) return List.of();
        var merged = new LinkedHashMap<String, ItemStack>();
        for (var stack : source) {
            if (stack == null || stack.isEmpty()) continue;
            String id = id(stack);
            var existing = merged.get(id);
            if (existing == null) merged.put(id, stack.copy());
            else existing.grow(stack.getCount());
        }
        return List.copyOf(new ArrayList<>(merged.values()));
    }
}
