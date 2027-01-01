package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.ArmorEnergyModuleItem;
import com.moakiee.ae2lt.celestweave.ArmorMitigationRules;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.ArmorFunctions;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.module.WaterBreathingSubmodule;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.integration.EquipmentIntegrations;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.registry.ModItems;

final class PhaseProjection {
    private static final Set<String> LIFE_SUPPORT_OPTIONS = Set.of(
            WaterBreathingSubmodule.INSTANCE.id() + "/" + WaterBreathingSubmodule.OXYGEN,
            WaterBreathingSubmodule.INSTANCE.id() + "/" + WaterBreathingSubmodule.TEMPERATURE);

    private PhaseProjection() {}

    static int bankLimit(ItemStack stack) {
        if (!(stack.getItem() instanceof OverloadDeviceModuleItem module)) return 1;
        int max = 0;
        for (var kind : module.acceptableDevices()) max = Math.max(max, module.installLimit(stack, kind));
        return Math.min(max, PhaseStorage.CAPACITY);
    }

    static boolean validDemand(Gear gear, Item item, int count) {
        // The beam can only reach Tiangong through the phase bank.
        if (gear == Gear.TOOL && item == ModItems.RAILGUN_MODULE_EHV_BEAM.get()) return count == 1;
        return count > 0 && item instanceof OverloadDeviceModuleItem module
                && count <= module.installLimit(item.getDefaultInstance(), gear.deviceKind());
    }

    static List<CelestweaveArmorSubmodule> supportedFunctions(ItemStack armor) {
        var part = CelestweaveArmorState.armorPart(armor);
        var functions = new ArrayList<CelestweaveArmorSubmodule>();
        for (var holder : ModItems.ITEMS.getEntries()) {
            if (holder.get() instanceof ArmorFunctions module) {
                module.collectSubmodules(part, holder.get().getDefaultInstance(), functions::add);
            }
        }
        return functions;
    }

    // Keep saved switches available for a later reinstall, without requiring Ad Astra to use the preset.
    static boolean pausedOption(String key) {
        return !EquipmentIntegrations.AD_ASTRA && LIFE_SUPPORT_OPTIONS.contains(key);
    }

    static boolean validPausedValue(String value) {
        return value.equals(ByteTag.valueOf(false).toString()) || value.equals(ByteTag.valueOf(true).toString());
    }

    static boolean validSetup(Gear gear, PhaseProfile.Setup setup) {
        if (!validRequirements(gear, setup.modules())) return false;
        var options = new HashMap<String, String>();
        for (var entry : setup.options().entrySet()) {
            if (ModuleInventory.mythicOption(entry.getKey())) continue;
            if (gear == Gear.HEAD && pausedOption(entry.getKey())) {
                if (!validPausedValue(entry.getValue())) return false;
                continue;
            }
            if (options.put(option(entry.getKey()), entry.getValue()) != null) return false;
        }
        if (options.isEmpty()) return true;
        if (!gear.armor()) {
            var paused = new HashMap<String, String>();
            HandheldModules.retainPaused(setup, paused);
            return paused.equals(options);
        }
        // Validate the part even when its original has temporarily left the bank.
        var armor = gear.item().getDefaultInstance();
        for (var function : supportedFunctions(armor)) {
            var group = family(function.id());
            var toggle = options.remove(group);
            if (toggle != null && !toggle.equals("true") && !toggle.equals("false")) return false;
            for (var config : function.getConfigs(armor)) {
                var key = group + "/" + config.key();
                var value = options.get(key);
                if (value != null && config.editable()
                        && config.choices().stream().anyMatch(c -> value.equals(c.value().toString()))) options.remove(key);
            }
        }
        return options.isEmpty();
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
        if (stack.is(ModItems.CELESTWEAVE_SUBMODULE_PHASE_FLIGHT.get())
                || stack.is(ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION.get())) return 2;
        if (stack.is(ModItems.CELESTWEAVE_SUBMODULE_FLIGHT.get())
                || stack.is(ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.get())) return 1;
        if (stack.getItem() instanceof OverloadDeviceModuleItem module)
            return ArmorMitigationRules.priority(module.moduleTypeId(stack));
        return 0;
    }

    static boolean sameFamily(ItemStack candidate, Item required) {
        return candidate.getItem() instanceof OverloadDeviceModuleItem candMod
                && required instanceof OverloadDeviceModuleItem reqMod
                && family(candMod.moduleTypeId(candidate)).equals(family(reqMod.moduleTypeId(required.getDefaultInstance())));
    }

    static boolean satisfies(ItemStack candidate, Item required) {
        if (candidate == null || candidate.isEmpty() || required == null) return false;
        if (candidate.is(required)) return true;
        return sameFamily(candidate, required) && priority(candidate) >= priority(required.getDefaultInstance());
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
                        List<ItemStack> stock, Form form) {
        var candidates = stock.stream().filter(item -> item.getItem() instanceof OverloadDeviceModuleItem)
                .filter(item -> gear != Gear.TOOL || TiangongModuleStorage.activeInForm(item, form))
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
