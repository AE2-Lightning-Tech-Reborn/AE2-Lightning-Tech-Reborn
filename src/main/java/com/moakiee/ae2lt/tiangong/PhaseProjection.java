package com.moakiee.ae2lt.tiangong;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.ArmorEnergyModuleItem;
import com.moakiee.ae2lt.celestweave.ArmorMitigationRules;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.registry.ModItems;

final class PhaseProjection {
    private PhaseProjection() {}

    static int bankLimit(ItemStack stack) {
        if (!(stack.getItem() instanceof OverloadDeviceModuleItem module)) return 1;
        int max = 0;
        for (var kind : module.acceptableDevices()) max = Math.max(max, module.installLimit(stack, kind));
        return Math.min(max, PhaseStorage.CAPACITY);
    }

    static boolean validDemand(Gear gear, Item item, int count) {
        return count > 0 && item instanceof OverloadDeviceModuleItem module
                && count <= module.installLimit(item.getDefaultInstance(), gear.deviceKind());
    }

    static boolean validRequirements(Gear gear, Map<String, Integer> requirements) {
        var groups = new HashSet<String>();
        for (var entry : requirements.entrySet()) {
            var id = ResourceLocation.tryParse(entry.getKey());
            if (id == null) return false;
            var item = BuiltInRegistries.ITEM.get(id);
            if (!validDemand(gear, item, entry.getValue())) return false;
            var module = (OverloadDeviceModuleItem) item;
            if (!groups.add(family(module.moduleTypeId(item.getDefaultInstance())))) return false;
        }
        return true;
    }

    private static long priority(ItemStack stack) {
        if (stack.getItem() instanceof ArmorEnergyModuleItem energy) return energy.armorCapacityFe();
        if (stack.is(ModItems.CELESTWEAVE_SUBMODULE_PHASE_FLIGHT)
                || stack.is(ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION)) return 2;
        if (stack.is(ModItems.CELESTWEAVE_SUBMODULE_FLIGHT)
                || stack.is(ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION)) return 1;
        if (stack.getItem() instanceof OverloadDeviceModuleItem module)
            return ArmorMitigationRules.priority(module.moduleTypeId(stack));
        return 0;
    }

    static boolean satisfies(ItemStack candidate, Item required) {
        if (candidate == null || candidate.isEmpty() || required == null) return false;
        if (candidate.is(required)) return true;
        if (candidate.getItem() instanceof OverloadDeviceModuleItem candMod
                && required instanceof OverloadDeviceModuleItem reqMod) {
            var requiredStack = required.getDefaultInstance();
            return family(candMod.moduleTypeId(candidate)).equals(family(reqMod.moduleTypeId(requiredStack)))
                    && priority(candidate) >= priority(requiredStack);
        }
        return false;
    }

    static String family(String id) {
        if (ArmorMitigationRules.priority(id) > 0) return "protection";
        return switch (id) {
            case "flight", "creative_flight", "phase_flight" -> "flight";
            case "overload_execution", "multidimensional_execution" -> "execution";
            default -> id;
        };
    }

    static String option(String key) {
        int split = key.indexOf('/');
        return split < 0 ? family(key) : family(key.substring(0, split)) + key.substring(split);
    }

    static void install(HolderLookup.Provider registries, Gear gear, ItemStack projected,
                                         List<ItemStack> stock) {
        boolean toolOnly = gear == Gear.TOOL && !RailgunModuleStorage.entryData(projected).hasCore();
        var candidates = stock.stream().filter(item -> item.getItem() instanceof OverloadDeviceModuleItem)
                .filter(item -> !toolOnly || TiangongModuleStorage.isSharedModule(item))
                .sorted(Comparator.comparingLong(PhaseProjection::priority).reversed().thenComparing(PhaseResolver::id))
                .toList();
        for (var original : candidates) {
            for (int unit = 0; unit < original.getCount(); unit++) {
                var single = original.copyWithCount(1);
                boolean accepted = gear.armor() ? CelestweaveArmorState.installOneModule(projected, registries, single)
                        : RailgunModuleStorage.INSTANCE.installOne(projected, single);
                if (!accepted) break;
            }
        }
    }
}
