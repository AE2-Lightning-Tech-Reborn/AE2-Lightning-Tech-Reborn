package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public record TiangongModuleEntries(List<ItemStack> entries) {
    public static final TiangongModuleEntries EMPTY = new TiangongModuleEntries(List.of());

    public TiangongModuleEntries {
        entries = compact(entries);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (ItemStack stack : entries) {
            list.add(stack.save(new CompoundTag()));
        }
        tag.put("entries", list);
        return tag;
    }

    public static TiangongModuleEntries load(CompoundTag tag) {
        List<ItemStack> stacks = new ArrayList<>();
        ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ItemStack stack = ItemStack.of(list.getCompound(i));
            if (!stack.isEmpty()) {
                stacks.add(stack);
            }
        }
        return new TiangongModuleEntries(stacks);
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
