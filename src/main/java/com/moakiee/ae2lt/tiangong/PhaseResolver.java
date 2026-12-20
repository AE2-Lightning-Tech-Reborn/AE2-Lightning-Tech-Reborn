package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.state.CelestweaveModuleContainer;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/** Resolve on a disposable stack. Only the effective component is published, never an installed stack. */
public final class PhaseResolver {
    private PhaseResolver() {}

    public static Item requirement(Form form) {
        return switch (form) {
            case TRIDENT -> ModItems.TRIDENT_FORM_MODULE.get();
            case MACE -> ModItems.MACE_FORM_MODULE.get();
            case RAILGUN -> ModItems.RAILGUN_FORM_MODULE.get();
            default -> null;
        };
    }

    public static String id(ItemStack item) {
        return BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
    }

    public record Result(Setup actual, ItemEnchantments levels, CelestweaveModuleContainer armor,
                         RailgunModuleEntries gun, List<Component> missing, double minimumA) {
        public ToolSettings mining() {
            return actual.tool().forMining(minimumA);
        }
    }

    static double minimumA(PhaseActions context) {
        return resolve(context.player.registryAccess(), Gear.TOOL, context.equipment.get(Gear.TOOL),
                context.current(Gear.TOOL), context.stock(Gear.TOOL), context.books(Gear.TOOL)).minimumA();
    }

    static double minimumA(ItemEnchantments levels, boolean constant) {
        for (var entry : levels.entrySet()) {
            if (entry.getKey().is(Enchantments.EFFICIENCY)) return ToolSettings.minimumA(entry.getIntValue(), constant);
        }
        return ToolSettings.minimumA(0, constant);
    }

    public static Result resolve(HolderLookup.Provider registries, Gear gear, ItemStack stack, Setup target,
                                 List<ItemStack> stock, ItemEnchantments books) {
        if (!gear.hasCore(stack)) {
            return new Result(Setup.DEFAULT, ItemEnchantments.EMPTY, CelestweaveModuleContainer.EMPTY,
                    RailgunModuleEntries.EMPTY, List.of(ModItems.ULTIMATE_OVERLOAD_CORE.get().getDescription()), ToolSettings.BASE_A);
        }
        var missing = new ArrayList<Component>();
        ToolSettings tool = target.tool();
        if (gear == Gear.TOOL && tool.hasUnsupportedForm()) {
            missing.add(Component.translatable("ae2lt.phase.unsupported_form", tool.unsupportedForm()));
            tool = tool.withForm(Form.AUTO);
        }
        Item required = gear == Gear.TOOL ? requirement(tool.form()) : null;
        if (required != null && stock.stream().noneMatch(s -> s.is(required))) {
            missing.add(required.getDescription());
            tool = tool.withForm(Form.AUTO);
        }
        boolean constant = gear == Gear.TOOL && stock.stream().anyMatch(s -> s.is(ModItems.CONSTANT_MINING_MODULE));
        if (gear == Gear.TOOL && tool.a() == 0 && !constant) {
            missing.add(Component.translatable("ae2lt.tiangong.constant_missing"));
        }
        var local = stack.has(ModDataComponents.PHASE_OWNER) ? ItemEnchantments.EMPTY
                : stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
        var available = PhaseEnchantments.index(books);
        var retained = new ArrayList<String>();
        for (var key : tool.enabled()) {
            if (key.startsWith("!")) {
                retained.add(key);
                continue;
            }
            var enchant = available.get(key);
            int minimum = tool.minimum().getOrDefault(key, 1);
            if (enchant == null || books.getLevel(enchant) < minimum) {
                missing.add(PhaseEnchantments.label(registries, key, minimum));
            } else if (retained.stream().anyMatch(old -> available.containsKey(old)
                    && !Enchantment.areCompatible(enchant, available.get(old)))) {
                missing.add(Component.literal(key));
            } else {
                retained.add(key);
            }
        }
        tool = tool.withEffects(retained);
        var projected = stack.copy();
        projected.remove(ModDataComponents.PHASE_ARMOR);
        projected.remove(ModDataComponents.PHASE_GUN);
        projected.remove(ModDataComponents.PHASE_OWNER);
        if (gear == Gear.TOOL) {
            projected.remove(ModDataComponents.RAILGUN_MODULE_ENTRIES);
            if (stock.stream().anyMatch(s -> s.is(ModItems.RAILGUN_FORM_MODULE))) {
                RailgunModuleStorage.INSTANCE.installOne(projected, ModItems.RAILGUN_MODULE_CORE.toStack());
            }
        }
        var installed = PhaseProjection.install(registries, gear, projected, stock);
        for (var requiredModule : target.modules().keySet()) {
            if (installed.containsKey(requiredModule)) continue;
            var key = net.minecraft.resources.ResourceLocation.tryParse(requiredModule);
            var item = key == null ? null : BuiltInRegistries.ITEM.get(key);
            if (item instanceof com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem module) {
                var family = PhaseProjection.family(module.moduleTypeId(item.getDefaultInstance()));
                boolean found = stock.stream().anyMatch(other -> installed.containsKey(id(other))
                        && other.getItem() instanceof com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem candidate
                        && family.equals(PhaseProjection.family(candidate.moduleTypeId(other))));
                if (found) continue;
            }
            missing.add(Component.literal(requiredModule));
        }
        Map<String, String> options = Map.of();
        if (gear.armor()) options = validateOptions(projected, registries, target.options(), missing);
        if ((gear == Gear.TOOL || gear == Gear.GUN) && !target.options().isEmpty()) {
            if (ModItems.MYTHIC_MODULE != null) options = MythicIntegration.resolve(gear, tool, target.options(), ModuleInventory.expanded(stock), missing);
            else missing.add(Component.literal("Apotheosis"));
        }
        var actual = new Setup(tool, target.modules(), options, target.gun());
        var levels = PhaseEnchantments.resolve(gear, tool, books, local,
                stack.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
        return new Result(actual, levels,
                projected.getOrDefault(ModDataComponents.CELESTWEAVE_MODULES, CelestweaveModuleContainer.EMPTY),
                RailgunModuleStorage.entryData(projected), missing, minimumA(levels, constant));
    }

    private static Map<String, String> validateOptions(ItemStack stack, HolderLookup.Provider registries,
                                                       Map<String, String> requested, List<Component> missing) {
        var actual = new LinkedHashMap<String, String>();
        var normalized = new LinkedHashMap<String, String>();
        requested.forEach((key, value) -> normalized.put(PhaseProjection.option(key), value));
        for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
            String id = PhaseProjection.family(sub.id());
            if (normalized.containsKey(id)) actual.put(id, Boolean.toString(Boolean.parseBoolean(normalized.get(id))));
            for (var config : sub.getConfigs(stack)) {
                String key = id + "/" + config.key();
                if (!config.editable() || !normalized.containsKey(key)) continue;
                if (config.choices().stream().anyMatch(c -> c.value().toString().equals(normalized.get(key)))) {
                    actual.put(key, normalized.get(key));
                }
            }
        }
        normalized.forEach((key, value) -> {
            if (!actual.containsKey(key)) missing.add(Component.literal(key + " = " + value));
        });
        return actual;
    }

    public static Setup capture(HolderLookup.Provider registries, Gear gear, ItemStack stack, Setup base) {
        var options = new LinkedHashMap<String, String>(base.options());
        if (gear.armor()) {
            for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
                options.put(PhaseProjection.family(sub.id()), Boolean.toString(CelestweaveArmorState.isSubmoduleEnabled(stack, sub)));
                for (var config : sub.getConfigs(stack)) {
                    if (config.editable() && config.currentChoice() != null)
                        options.put(PhaseProjection.family(sub.id()) + "/" + config.key(), config.value().toString());
                }
            }
        }
        return new Setup(base.tool(), base.modules(), options,
                stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT));
    }

    public static void publish(HolderLookup.Provider registries, Gear gear, ItemStack stack, Result result) {
        Setup actual = result.actual();
        stack.set(ModDataComponents.PHASE_ENCHANTMENTS, result.levels());
        if (gear == Gear.TOOL) stack.set(ModDataComponents.TIANGONG, result.mining());
        if (gear == Gear.TOOL || gear == Gear.GUN) {
            if (ModItems.MYTHIC_MODULE != null)
                MythicIntegration.publish(stack, gear, actual.tool(), actual.options());
        }
        if (gear.armor()) {
            stack.set(ModDataComponents.PHASE_ARMOR, result.armor());
            for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
                var toggle = actual.options().get(PhaseProjection.family(sub.id()));
                if (toggle != null) CelestweaveArmorState.setSubmoduleEnabled(stack, sub, Boolean.parseBoolean(toggle));
                for (var config : sub.getConfigs(stack)) {
                    var value = actual.options().get(PhaseProjection.family(sub.id()) + "/" + config.key());
                    if (value == null || value.equals(config.value().toString())) continue;
                    for (var choice : config.choices()) {
                        if (choice.value().toString().equals(value)) sub.setConfig(stack, config.key(), choice.value());
                    }
                }
            }
        } else {
            stack.set(ModDataComponents.PHASE_GUN, result.gun());
            stack.set(ModDataComponents.RAILGUN_SETTINGS, actual.gun());
        }
    }
}
