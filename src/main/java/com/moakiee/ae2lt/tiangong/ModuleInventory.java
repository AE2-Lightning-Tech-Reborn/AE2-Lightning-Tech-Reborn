package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

public final class ModuleInventory {
    private ModuleInventory() {}

    static Map<Enchantment, Integer> availableBooks(List<ItemStack> stock) {
        var levels = new LinkedHashMap<Enchantment, Integer>();
        for (var module : stock) {
            if (!module.is(ModItems.ENCHANTMENT_MODULE.get())) continue;
            for (var entry : PhaseEnchantments.books(ModuleInventory.contents(module)).entrySet()) {
                levels.merge(entry.getKey(), entry.getValue(), Math::max);
            }
        }
        return Map.copyOf(levels);
    }

    public static boolean mythic(ItemStack stack) {
        return ModItems.MYTHIC_MODULE != null && stack.is(ModItems.MYTHIC_MODULE.get());
    }

    static boolean mythicOption(String key) {
        return key.startsWith("affix/") || key.startsWith("gem/") || key.startsWith("mythic_");
    }

    public static boolean managed(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(ModItems.ENCHANTMENT_MODULE.get()) || mythic(stack));
    }

    public static void syncLinked(ItemStack device, List<ItemStack> stock) {
        if (stock.stream().anyMatch(item -> item.is(ModItems.ENCHANTMENT_MODULE.get()))) PhaseEnchantments.seal(device);
        else PhaseEnchantments.restore(device);
        if (ModItems.MYTHIC_MODULE == null) return;
        if (stock.stream().anyMatch(ModuleInventory::mythic)) MythicIntegration.seal(device);
        else MythicIntegration.restore(device);
    }

    public static List<ItemStack> contents(ItemStack module) {
        var items = ModDataComponents.MODULE_CONTENTS.getOrDefault(module, List.of());
        return items.stream().filter(item -> !item.isEmpty()).map(ItemStack::copy).toList();
    }

    static List<ItemStack> slots(ItemStack module) {
        var raw = ModDataComponents.MODULE_CONTENTS.getOrDefault(module, List.of());
        var slots = net.minecraft.core.NonNullList.withSize(Math.max(PhaseStorage.CAPACITY, raw.size()), ItemStack.EMPTY);
        for (int i = 0; i < raw.size(); i++) {
            var item = raw.get(i);
            if (!item.isEmpty()) slots.set(i, item.copy());
        }
        return slots;
    }

    public static boolean accepts(ItemStack module, ItemStack input) {
        if (input.isEmpty() || ModDataComponents.MODULE_CONTENTS.has(input)) return false;
        if (module.is(ModItems.ENCHANTMENT_MODULE.get())) return input.is(Items.ENCHANTED_BOOK)
                && !EnchantedBookItem.getEnchantments(input).isEmpty();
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
                if (!current.isEmpty() && !ItemStack.isSameItemSameTags(current, incoming)) continue;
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
        if (items.stream().allMatch(ItemStack::isEmpty)) ModDataComponents.MODULE_CONTENTS.remove(module);
        else ModDataComponents.MODULE_CONTENTS.set(module, items);
    }

    public static List<ItemStack> expanded(List<ItemStack> originals) {
        var items = new ArrayList<>(originals);
        for (var module : originals) if (mythic(module)) items.addAll(contents(module));
        return items;
    }

    public static List<ItemStack> installed(ItemStack device) {
        if (device.isEmpty()) return List.of();
        if (device.is(ModItems.TIANGONG.get())) return TiangongModuleStorage.INSTANCE.listEntries(device);
        var modules = new ArrayList<ItemStack>();
        var enchant = enchantmentModule(device);
        if (!enchant.isEmpty()) modules.add(enchant);
        var mythic = ModDataComponents.EQUIPPED_MYTHIC_MODULE.get(device);
        if (mythic != null && !mythic.isEmpty()) modules.add(mythic.copy());
        return modules;
    }

    static ItemStack enchantmentModule(ItemStack device) {
        var original = ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE.get(device);
        var levels = ModDataComponents.LOCAL_ENCHANTMENTS.get(device);
        if (levels == null && (original == null || original.isEmpty())) return ItemStack.EMPTY;
        var module = original == null || original.isEmpty()
                ? ModItems.ENCHANTMENT_MODULE.get().getDefaultInstance() : original.copy();
        if (levels != null) ModDataComponents.LOCAL_ENCHANTMENTS.set(module, levels);
        return module;
    }

    public static boolean canInstall(ItemStack device, ItemStack module) {
        var gear = Gear.of(device);
        if (gear == null || !gear.hasCore(device) || ModDataComponents.PHASE_OWNER.has(device) || !managed(module)) return false;
        if (mythic(module)) return installed(device).stream().noneMatch(ModuleInventory::mythic);
        return enchantmentModule(device).isEmpty();
    }

    public static boolean install(ItemStack device, ItemStack module) {
        if (!canInstall(device, module)) return false;
        if (mythic(module) && device.is(ModItems.TIANGONG.get()))
            return TiangongModuleStorage.INSTANCE.installOne(device, module);
        if (module.is(ModItems.ENCHANTMENT_MODULE.get())) {
            PhaseEnchantments.seal(device);
            ModDataComponents.LOCAL_ENCHANTMENTS.set(device, ModDataComponents.LOCAL_ENCHANTMENTS.getOrDefault(module, Map.of()));
        } else if (mythic(module)) MythicIntegration.seal(device);
        write(device, module);
        return true;
    }

    public static void write(ItemStack device, ItemStack module) {
        if (device.getItem() == module.getItem()) {
            var slots = ModDataComponents.MODULE_CONTENTS.get(module);
            if (slots == null) ModDataComponents.MODULE_CONTENTS.remove(device);
            else ModDataComponents.MODULE_CONTENTS.set(device, slots);
        } else if (module.is(ModItems.ENCHANTMENT_MODULE.get())) {
            ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE.set(device, module.copyWithCount(1));
        } else if (mythic(module) && device.is(ModItems.TIANGONG.get())) {
            var items = ModDataComponents.TIANGONG_MODULES.getOrDefault(device, TiangongModuleEntries.EMPTY).copies();
            ModDataComponents.TIANGONG_MODULES.set(device, new TiangongModuleEntries(items.stream()
                    .map(item -> mythic(item) ? module.copyWithCount(1) : item).toList()));
        } else if (mythic(module)) {
            ModDataComponents.EQUIPPED_MYTHIC_MODULE.set(device, module.copyWithCount(1));
        }
        if (!managed(device)) PhaseRuntime.clear(device);
    }

    public static ItemStack remove(ItemStack device, String id) {
        if (id.equals(PhaseResolver.id(ModItems.ENCHANTMENT_MODULE.get().getDefaultInstance()))) {
            var module = enchantmentModule(device);
            ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE.remove(device);
            ModDataComponents.LOCAL_ENCHANTMENTS.remove(device);
            PhaseRuntime.clear(device);
            if (!module.isEmpty()) PhaseEnchantments.restore(device);
            return module;
        }
        if (ModItems.MYTHIC_MODULE != null && id.equals(PhaseResolver.id(ModItems.MYTHIC_MODULE.get().getDefaultInstance()))) {
            if (device.is(ModItems.TIANGONG.get())) return TiangongModuleStorage.INSTANCE.uninstallOne(device, id);
            var module = ModDataComponents.EQUIPPED_MYTHIC_MODULE.getOrDefault(device, ItemStack.EMPTY);
            ModDataComponents.EQUIPPED_MYTHIC_MODULE.remove(device);
            PhaseRuntime.clear(device);
            if (!module.isEmpty()) MythicIntegration.restore(device);
            return module.copy();
        }
        return ItemStack.EMPTY;
    }
}
