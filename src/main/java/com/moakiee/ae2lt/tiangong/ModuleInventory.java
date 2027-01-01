package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

public final class ModuleInventory {
    private ModuleInventory() {}

    static ItemEnchantments availableBooks(List<ItemStack> stock) {
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (var module : stock) {
            if (!module.is(ModItems.MODULE_ENCHANTMENT)) continue;
            for (var entry : PhaseEnchantments.books(ModuleInventory.contents(module)).entrySet())
                levels.upgrade(entry.getKey(), entry.getIntValue());
        }
        return levels.toImmutable();
    }

    public static boolean mythic(ItemStack stack) {
        return ModItems.MODULE_MYTHIC_ENHANCEMENT != null && stack.is(ModItems.MODULE_MYTHIC_ENHANCEMENT);
    }

    static boolean mythicOption(String key) {
        return key.startsWith("affix/") || key.startsWith("gem/") || key.startsWith("mythic_");
    }

    public static boolean managed(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(ModItems.MODULE_ENCHANTMENT) || mythic(stack));
    }

    public static void syncLinked(ItemStack device, List<ItemStack> stock) {
        if (stock.stream().anyMatch(item -> item.is(ModItems.MODULE_ENCHANTMENT))) PhaseEnchantments.seal(device);
        else PhaseEnchantments.restore(device);
        if (ModItems.MODULE_MYTHIC_ENHANCEMENT == null) return;
        if (stock.stream().anyMatch(ModuleInventory::mythic)) MythicIntegration.seal(device);
        else MythicIntegration.restore(device);
    }

    public static List<ItemStack> contents(ItemStack module) {
        var items = module.getOrDefault(ModDataComponents.MODULE_CONTENTS, ItemContainerContents.EMPTY);
        return items.stream().filter(item -> !item.isEmpty()).map(ItemStack::copy).toList();
    }

    static List<ItemStack> slots(ItemStack module) {
        var contents = module.getOrDefault(ModDataComponents.MODULE_CONTENTS, ItemContainerContents.EMPTY);
        var slots = net.minecraft.core.NonNullList.withSize(Math.max(PhaseStorage.CAPACITY, contents.getSlots()), ItemStack.EMPTY);
        contents.copyInto(slots);
        return slots;
    }

    public static boolean accepts(ItemStack module, ItemStack input) {
        if (input.isEmpty() || input.has(ModDataComponents.MODULE_CONTENTS)) return false;
        if (module.is(ModItems.MODULE_ENCHANTMENT)) return input.is(Items.ENCHANTED_BOOK)
                && !input.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty();
        return mythic(module) && MythicIntegration.isGem(input) && remaining(module, input) > 0;
    }

    static int remaining(ItemStack module, ItemStack input) {
        if (!mythic(module)) return input.getCount();
        String id = MythicIntegration.gemId(input);
        int stored = contents(module).stream().filter(MythicIntegration::isGem)
                .filter(item -> MythicIntegration.gemId(item).equals(id))
                .mapToInt(ItemStack::getCount).sum();
        return Math.max(0, stackLimit(module, input) - stored);
    }

    static int store(List<ItemStack> slots, ItemStack incoming, int start, int size, boolean quick, int amount, int limit) {
        int remaining = Math.min(amount, incoming.getCount());
        int initial = remaining;
        for (int pass = 0; pass < 2 && remaining > 0; pass++) {
            for (int offset = 0; offset < (quick ? size : 1) && remaining > 0; offset++) {
                int index = (start + offset) % size;
                var current = slots.get(index);
                if (current.isEmpty() != (pass == 1)) continue;
                if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, incoming)) continue;
                int put = Math.min(remaining, limit - current.getCount());
                if (put <= 0) continue;
                slots.set(index, incoming.copyWithCount(current.getCount() + put));
                remaining -= put;
            }
        }
        return initial - remaining;
    }

    static int stackLimit(ItemStack module, ItemStack input) {
        if (mythic(module) && MythicIntegration.isGem(input)) return MythicIntegration.gemStorageLimit(module, input);
        return 64;
    }

    public static boolean insert(ItemStack module, ItemStack input) {
        if (!accepts(module, input) || module.getCount() != 1) return false;
        var items = slots(module);
        if (items.size() > PhaseStorage.CAPACITY) return false;
        int limit = stackLimit(module, input);
        int moved = store(items, input, 0, items.size(), true, remaining(module, input), limit);
        if (moved == 0) return false;
        setContents(module, items);
        input.shrink(moved);
        return true;
    }

    public static void setContents(ItemStack module, List<ItemStack> items) {
        if (items.stream().allMatch(ItemStack::isEmpty)) module.remove(ModDataComponents.MODULE_CONTENTS);
        else module.set(ModDataComponents.MODULE_CONTENTS, ItemContainerContents.fromItems(items));
    }

    public static List<ItemStack> expanded(List<ItemStack> originals) {
        var items = new ArrayList<>(originals);
        for (var module : originals) if (mythic(module)) items.addAll(contents(module));
        return items;
    }

    public static List<ItemStack> installed(ItemStack device) {
        if (device.isEmpty()) return List.of();
        if (device.is(ModItems.TIANGONG)) return TiangongModuleStorage.INSTANCE.listEntries(device);
        var modules = new ArrayList<ItemStack>();
        var enchant = enchantmentModule(device);
        if (!enchant.isEmpty()) modules.add(enchant);
        var mythic = device.get(ModDataComponents.EQUIPPED_MYTHIC_MODULE);
        if (mythic != null) modules.add(mythic.copy());
        return modules;
    }

    static ItemStack enchantmentModule(ItemStack device) {
        var original = device.get(ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE);
        var levels = device.get(ModDataComponents.LOCAL_ENCHANTMENTS);
        if (levels == null && original == null) return ItemStack.EMPTY;
        var module = original == null ? ModItems.MODULE_ENCHANTMENT.toStack() : original.copy();
        if (levels != null) module.set(ModDataComponents.LOCAL_ENCHANTMENTS, levels);
        return module;
    }

    public static boolean canInstall(ItemStack device, ItemStack module) {
        var gear = Gear.of(device);
        if (gear == null || !gear.hasCore(device) || device.has(ModDataComponents.PHASE_OWNER) || !managed(module)) return false;
        if (mythic(module)) return installed(device).stream().noneMatch(ModuleInventory::mythic);
        return enchantmentModule(device).isEmpty();
    }

    public static boolean install(ItemStack device, ItemStack module) {
        if (!canInstall(device, module)) return false;
        if (mythic(module) && device.is(ModItems.TIANGONG))
            return TiangongModuleStorage.INSTANCE.installOne(device, module);
        if (module.is(ModItems.MODULE_ENCHANTMENT)) {
            PhaseEnchantments.seal(device);
            device.set(ModDataComponents.LOCAL_ENCHANTMENTS, module.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY));
        } else if (mythic(module)) MythicIntegration.seal(device);
        write(device, module);
        return true;
    }

    public static void write(ItemStack device, ItemStack module) {
        if (device.getItem() == module.getItem()) {
            var slots = module.get(ModDataComponents.MODULE_CONTENTS);
            if (slots == null) device.remove(ModDataComponents.MODULE_CONTENTS);
            else device.set(ModDataComponents.MODULE_CONTENTS, slots);
        } else if (module.is(ModItems.MODULE_ENCHANTMENT)) {
            device.set(ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE, module.copyWithCount(1));
        } else if (mythic(module) && device.is(ModItems.TIANGONG)) {
            var items = device.getOrDefault(ModDataComponents.TIANGONG_MODULES, TiangongModuleEntries.EMPTY).copies();
            device.set(ModDataComponents.TIANGONG_MODULES, new TiangongModuleEntries(items.stream()
                    .map(item -> mythic(item) ? module.copyWithCount(1) : item).toList()));
        } else if (mythic(module)) {
            device.set(ModDataComponents.EQUIPPED_MYTHIC_MODULE, module.copyWithCount(1));
        }
        if (!managed(device)) PhaseRuntime.clear(device);
    }

    public static ItemStack remove(ItemStack device, String id) {
        if (id.equals(PhaseResolver.id(ModItems.MODULE_ENCHANTMENT.toStack()))) {
            var module = enchantmentModule(device);
            device.remove(ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE);
            device.remove(ModDataComponents.LOCAL_ENCHANTMENTS);
            PhaseRuntime.clear(device);
            if (!module.isEmpty()) PhaseEnchantments.restore(device);
            return module;
        }
        if (ModItems.MODULE_MYTHIC_ENHANCEMENT != null && id.equals(PhaseResolver.id(ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack()))) {
            if (device.is(ModItems.TIANGONG)) return TiangongModuleStorage.INSTANCE.uninstallOne(device, id);
            var module = device.getOrDefault(ModDataComponents.EQUIPPED_MYTHIC_MODULE, ItemStack.EMPTY);
            device.remove(ModDataComponents.EQUIPPED_MYTHIC_MODULE);
            PhaseRuntime.clear(device);
            if (!module.isEmpty()) MythicIntegration.restore(device);
            return module.copy();
        }
        return ItemStack.EMPTY;
    }
}
