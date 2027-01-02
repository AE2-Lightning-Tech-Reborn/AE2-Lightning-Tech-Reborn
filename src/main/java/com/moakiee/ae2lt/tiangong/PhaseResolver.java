package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.state.CelestweaveModuleContainer;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.logic.railgun.OverloadExecutionService;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/** Resolve on a disposable stack. Only the effective component is published, never an installed stack. */
public final class PhaseResolver {
    private PhaseResolver() {}

    public static Item requirement(Form form) {
        return switch (form) {
            case TRIDENT -> ModItems.MODULE_TRIDENT_FORM.get();
            case MACE -> ModItems.MODULE_MACE_FORM.get();
            case RAILGUN -> ModItems.MODULE_RAILGUN_FORM.get();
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
                    RailgunModuleEntries.EMPTY, List.of(Gear.label(ModItems.ULTIMATE_OVERLOAD_CORE.get())), ToolSettings.BASE_A);
        }
        var missing = new ArrayList<Component>();
        ToolSettings tool = target.tool();
        if (gear == Gear.TOOL && tool.hasUnsupportedForm()) {
            missing.add(Component.translatable("ae2lt.phase.unsupported_form", tool.unsupportedForm()));
            tool = tool.withForm(Form.AUTO);
        }
        Item required = gear == Gear.TOOL ? requirement(tool.form()) : null;
        if (required != null && stock.stream().noneMatch(s -> s.is(required))) {
            missing.add(Gear.label(required));
            tool = tool.withForm(Form.AUTO);
        }
        boolean constant = gear == Gear.TOOL && stock.stream().anyMatch(s -> s.is(ModItems.MODULE_CONSTANT_MINING));
        if (gear == Gear.TOOL && tool.a() == 0 && !constant) {
            missing.add(Component.translatable("ae2lt.tiangong.constant_missing"));
        }
        var local = stack.has(ModDataComponents.PHASE_OWNER) ? ItemEnchantments.EMPTY
                : stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
        books = PhaseEnchantments.withEquipmentBook(stack, stock, books);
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
                missing.add(PhaseEnchantments.label(registries, key, minimum));
            } else {
                retained.add(key);
            }
        }
        tool = tool.withEffects(retained);
        var projected = stack.copy();
        projected.remove(ModDataComponents.PHASE_ARMOR);
        projected.remove(ModDataComponents.PHASE_GUN);
        projected.remove(ModDataComponents.PHASE_OWNER);
        if (gear == Gear.TOOL) projected.remove(ModDataComponents.RAILGUN_MODULE_ENTRIES);
        PhaseProjection.install(registries, gear, projected, stock, tool.form());
        var effectiveInstalled = gear.armor()
                ? CelestweaveArmorState.loadModuleStacks(projected, registries)
                : RailgunModuleStorage.entryData(projected).entries();
        for (var reqEntry : target.modules().entrySet()) {
            String requiredModule = reqEntry.getKey();
            int requiredCount = reqEntry.getValue();
            var key = net.minecraft.resources.Identifier.tryParse(requiredModule);
            var item = key == null ? null : BuiltInRegistries.ITEM.getValue(key);
            if (item != null && item != Items.AIR) {
                if (gear == Gear.TOOL && TiangongModuleStorage.pausedInForm(item.getDefaultInstance(), tool.form())) continue;
                int satisfied = 0;
                for (var mod : effectiveInstalled) {
                    if (PhaseProjection.satisfies(mod, item)) satisfied += mod.getCount();
                }
                if (satisfied >= requiredCount) continue;
                missing.add(Gear.label(item));
            } else {
                missing.add(Component.literal(requiredModule));
            }
        }
        var options = new LinkedHashMap<String, String>();
        if (gear.armor()) options.putAll(validateOptions(projected, registries, target.options(), missing));
        else HandheldModules.retainPaused(target, options);
        if (target.options().keySet().stream().anyMatch(ModuleInventory::mythicOption)) {
            if (ModItems.MODULE_MYTHIC_ENHANCEMENT == null) missing.add(Component.literal("Apotheosis"));
            else options.putAll(MythicIntegration.resolve(gear, tool, target.options(), ModuleInventory.expanded(stock), missing));
        }
        var actual = new Setup(tool, target.modules(), options, target.gun());
        var fixed = stock.stream().anyMatch(item -> item.is(ModItems.MODULE_ENCHANTMENT)) ? ItemEnchantments.EMPTY
                : stack.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        var levels = PhaseEnchantments.resolve(gear, tool, books, local, fixed);
        double lowerBound = minimumA(levels, constant);
        if (gear == Gear.TOOL && !constant && !options.isEmpty() && ModItems.MODULE_MYTHIC_ENHANCEMENT != null) {
            projected.set(ModDataComponents.TIANGONG, tool);
            projected.set(ModDataComponents.PHASE_ENCHANTMENTS, levels);
            MythicIntegration.publish(projected, gear, tool, options);
            var efficiency = registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY);
            lowerBound = ToolSettings.minimumA(projected.getEnchantmentLevel(efficiency), false);
        }
        return new Result(actual, levels,
                projected.getOrDefault(ModDataComponents.CELESTWEAVE_MODULES, CelestweaveModuleContainer.EMPTY),
                RailgunModuleStorage.entryData(projected), missing, lowerBound);
    }

    private static Map<String, String> validateOptions(ItemStack stack, HolderLookup.Provider registries,
                                                       Map<String, String> requested, List<Component> missing) {
        var actual = new LinkedHashMap<String, String>();
        var normalized = new LinkedHashMap<String, String>();
        requested.forEach((key, value) -> {
            if (ModuleInventory.mythicOption(key)) return;
            if (stack.is(Gear.HEAD.item()) && PhaseProjection.pausedOption(key) && PhaseProjection.validPausedValue(value)) {
                actual.put(key, value);
            } else {
                normalized.put(PhaseProjection.option(key), value);
            }
        });
        for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
            String id = PhaseProjection.family(sub.id());
            var toggle = normalized.get(id);
            if ("true".equals(toggle) || "false".equals(toggle)) actual.put(id, toggle);
            for (var config : sub.getConfigs(stack)) {
                String key = id + "/" + config.key();
                if (!config.editable() || !normalized.containsKey(key)) continue;
                if (config.choices().stream().anyMatch(c -> c.value().toString().equals(normalized.get(key)))) {
                    actual.put(key, normalized.get(key));
                }
            }
        }
        normalized.forEach((key, value) -> {
            if (!actual.containsKey(key)) missing.add(missingOptionLabel(stack, key, value));
        });
        return actual;
    }

    private static Component missingOptionLabel(ItemStack stack, String key, String value) {
        int split = key.indexOf('/');
        String family = split < 0 ? key : key.substring(0, split);
        String optionKey = split < 0 ? "" : key.substring(split + 1);
        for (var sub : PhaseProjection.supportedFunctions(stack)) {
            if (!PhaseProjection.family(sub.id()).equals(family)) continue;
            if (optionKey.isEmpty()) return sub.name();
            for (var config : sub.getConfigs(stack)) {
                if (config.key().equals(optionKey)) {
                    for (var choice : config.choices()) {
                        if (choice.value().toString().equals(value)) {
                            return sub.name().copy().append(" · ").append(config.label()).append(" = ").append(choice.label());
                        }
                    }
                    return sub.name().copy().append(" · ").append(config.label()).append(" = ").append(value);
                }
            }
        }
        Component label = switch (family) {
            case "protection" -> Component.translatable(ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.get().getDescriptionId());
            case "flight" -> Component.translatable(ModItems.CELESTWEAVE_SUBMODULE_FLIGHT.get().getDescriptionId());
            case "execution" -> Component.translatable(ModItems.MODULE_OVERLOAD_EXECUTION.get().getDescriptionId());
            default -> Component.literal(family);
        };
        return optionKey.isEmpty() ? label : label.copy().append(" · " + optionKey + " = " + value);
    }

    static Setup snapshot(HolderLookup.Provider registries, Gear gear, ItemStack stack, Setup current) {
        var captured = capture(registries, gear, stack, current);
        var requirements = new LinkedHashMap<>(current.modules());
        var active = gear.armor() ? CelestweaveArmorState.effectiveModules(stack, registries)
                : RailgunModuleStorage.effective(stack).entries();
        for (var module : active) {
            if (!PhaseProjection.validDemand(gear, module.getItem(), module.getCount())) continue;
            if (requirements.containsKey(id(module))) {
                requirements.merge(id(module), module.getCount(), Math::max);
                continue;
            }
            if (current.modules().keySet().stream().anyMatch(key -> {
                var location = net.minecraft.resources.Identifier.tryParse(key);
                return location != null && PhaseProjection.sameFamily(module, BuiltInRegistries.ITEM.getValue(location));
            })) continue;
            requirements.put(id(module), module.getCount());
        }
        return new Setup(captured.tool(), requirements, captured.options(), captured.gun());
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
        if (ModItems.MODULE_MYTHIC_ENHANCEMENT != null) MythicIntegration.publish(stack, gear, actual.tool(), actual.options());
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
            var previous = stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT).executionMode();
            var next = actual.gun().executionMode();
            if (gear == Gear.TOOL && !result.gun().hasOverloadExecution()
                    || previous != next && (previous == RailgunExecutionMode.PERCENTAGE || next == RailgunExecutionMode.PERCENTAGE))
                OverloadExecutionService.clearTrackedTargets(stack);
            stack.set(ModDataComponents.RAILGUN_SETTINGS, actual.gun());
        }
    }
}
