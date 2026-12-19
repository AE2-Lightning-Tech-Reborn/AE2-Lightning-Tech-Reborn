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
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.state.CelestweaveModuleContainer;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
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
                         RailgunModuleEntries gun, List<Component> missing) {}

    public static Result resolve(HolderLookup.Provider registries, Gear gear, ItemStack stack, Setup target,
                                 List<ItemStack> stock, ItemEnchantments books) {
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
        if (gear == Gear.TOOL && tool.a() == 0 && stock.stream().noneMatch(s -> s.is(ModItems.CONSTANT_MINING_MODULE))) {
            missing.add(Component.translatable("ae2lt.tiangong.constant_missing"));
            tool = new ToolSettings(tool.form(), tool.mining(), tool.use(), 1, tool.b(), tool.enabled(), tool.minimum());
        }
        var local = stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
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
                missing.add(Component.literal(key + " ≥ " + minimum));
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
        if (gear == Gear.TOOL) {
            projected.remove(ModDataComponents.RAILGUN_MODULE_ENTRIES);
            if (stock.stream().anyMatch(s -> s.is(ModItems.RAILGUN_FORM_MODULE))) {
                RailgunStructuralCore.setCore(projected, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
                RailgunModuleStorage.INSTANCE.installOne(projected, ModItems.RAILGUN_MODULE_CORE.toStack());
            }
        }
        var installed = new LinkedHashMap<String, Integer>();
        for (var entry : target.modules().entrySet()) {
            int count = 0;
            for (var original : stock) {
                if (!entry.getKey().equals(id(original))) continue;
                boolean accepted = gear.armor()
                        ? CelestweaveArmorState.installOneModule(projected, registries, original)
                        : RailgunModuleStorage.INSTANCE.installOne(projected, original);
                if (!accepted) break;
                if (++count == entry.getValue()) break;
            }
            if (count > 0) installed.put(entry.getKey(), count);
            if (count != entry.getValue()) missing.add(Component.literal(entry.getKey() + " ×" + (entry.getValue() - count)));
        }
        Map<String, String> options = Map.of();
        if (gear.armor()) options = validateOptions(projected, registries, target.options(), missing);
        if ((gear == Gear.TOOL || gear == Gear.GUN) && !target.options().isEmpty()) {
            if (ModItems.MYTHIC_MODULE != null) options = MythicIntegration.resolve(gear, tool, target.options(), stock, missing);
            else missing.add(Component.literal("Apotheosis"));
        }
        var actual = new Setup(tool, installed, options, target.gun());
        return new Result(actual, PhaseEnchantments.resolve(gear, tool, books, local,
                stack.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY)),
                projected.getOrDefault(ModDataComponents.CELESTWEAVE_MODULES, CelestweaveModuleContainer.EMPTY),
                RailgunModuleStorage.entryData(projected), missing);
    }

    private static Map<String, String> validateOptions(ItemStack stack, HolderLookup.Provider registries,
                                                       Map<String, String> requested, List<Component> missing) {
        var actual = new LinkedHashMap<String, String>();
        for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
            String id = sub.id();
            if (requested.containsKey(id)) actual.put(id, Boolean.toString(Boolean.parseBoolean(requested.get(id))));
            for (var config : sub.getConfigs(stack)) {
                String key = id + "/" + config.key();
                if (!config.editable() || !requested.containsKey(key)) continue;
                if (config.choices().stream().anyMatch(c -> c.value().toString().equals(requested.get(key)))) {
                    actual.put(key, requested.get(key));
                }
            }
        }
        requested.forEach((key, value) -> {
            if (!actual.containsKey(key)) missing.add(Component.literal(key + " = " + value));
        });
        return actual;
    }

    public static Setup capture(HolderLookup.Provider registries, Gear gear, ItemStack stack, Setup base) {
        var options = new LinkedHashMap<String, String>(base.options());
        if (gear.armor()) {
            for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
                options.put(sub.id(), Boolean.toString(CelestweaveArmorState.isSubmoduleEnabled(stack, sub)));
                for (var config : sub.getConfigs(stack)) {
                    if (config.editable() && config.currentChoice() != null)
                        options.put(sub.id() + "/" + config.key(), config.value().toString());
                }
            }
        }
        return new Setup(base.tool(), base.modules(), options,
                stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT));
    }

    public static void publish(HolderLookup.Provider registries, Gear gear, ItemStack stack, Result result) {
        Setup actual = result.actual();
        stack.set(ModDataComponents.PHASE_ENCHANTMENTS, result.levels());
        if (gear == Gear.TOOL) stack.set(ModDataComponents.TIANGONG, actual.tool());
        if (gear == Gear.TOOL || gear == Gear.GUN) {
            if (ModItems.MYTHIC_MODULE != null)
                MythicIntegration.publish(stack, gear, actual.tool(), actual.options());
        }
        if (gear.armor()) {
            stack.set(ModDataComponents.PHASE_ARMOR, result.armor());
            for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
                var toggle = actual.options().get(sub.id());
                if (toggle != null) CelestweaveArmorState.setSubmoduleEnabled(stack, sub, Boolean.parseBoolean(toggle));
                for (var config : sub.getConfigs(stack)) {
                    var value = actual.options().get(sub.id() + "/" + config.key());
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
