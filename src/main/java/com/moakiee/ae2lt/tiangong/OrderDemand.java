package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;

final class OrderDemand {
    static final class Links {
        final Set<Gear> gear = EnumSet.noneOf(Gear.class);
        final Set<String> presets = new LinkedHashSet<>();

        void add(Gear target, Preset preset) {
            gear.add(target);
            presets.add(preset.name());
        }
    }

    record Manual(Item icon, Component name, String reason) {}

    final Map<Item, Integer> quantities = new LinkedHashMap<>();
    final Map<Item, Gear> bodies = new LinkedHashMap<>();
    final Map<Item, Links> links = new LinkedHashMap<>();
    final Map<Manual, Links> manual = new LinkedHashMap<>();
    private final Map<Item, Integer> missingGear = new LinkedHashMap<>();

    Map<Item, Integer> items() { return quantities; }
    Map<Item, Integer> missingGear() { return missingGear; }

    static List<Preset> scope(PhaseProfile profile, boolean custom, Set<String> names) {
        var selected = new ArrayList<Preset>();
        if (custom && !profile.custom.isEmpty()) selected.add(new Preset("", Gear.TOOL, profile.custom));
        for (var preset : profile.presets) if (names.contains(preset.name())) selected.add(preset);
        return List.copyOf(selected);
    }

    private void require(Item item, int count, Gear gear, Preset preset) {
        quantities.merge(item, count, Math::max);
        links.computeIfAbsent(item, ignored -> new Links()).add(gear, preset);
    }

    private void manual(Item icon, Component name, String reason, Gear gear, Preset preset) {
        manual.computeIfAbsent(new Manual(icon, name, reason), ignored -> new Links()).add(gear, preset);
    }

    static boolean needsForm(Preset preset, Gear gear, ToolSettings tool) {
        return gear == Gear.TOOL && preset.includeForm() && !tool.hasUnsupportedForm();
    }

    private static DeviceKind device(Gear gear) {
        return switch (gear) {
            case TOOL, GUN -> DeviceKind.RAILGUN;
            case HEAD -> DeviceKind.CELESTWEAVE_OCULUS;
            case CHEST -> DeviceKind.CELESTWEAVE_CORE;
            case LEGS -> DeviceKind.CELESTWEAVE_CONDUIT;
            case FEET -> DeviceKind.CELESTWEAVE_STRIDE;
        };
    }

    OrderDemand(PhaseActions context, List<Preset> selected) {
        var levels = new LinkedHashMap<String, Integer>();
        var bookLinks = new LinkedHashMap<String, Links>();
        for (var preset : selected) {
            for (var entry : context.targets(preset).entrySet()) {
                var gear = entry.getKey();
                var setup = entry.getValue();
                var tool = setup.tool();
                bodies.put(gear.item(), gear);
                links.computeIfAbsent(gear.item(), ignored -> new Links()).add(gear, preset);
                if (!context.equipment.containsKey(gear)) missingGear.put(gear.item(), 1);
                require(ModItems.PHASE_MODULE.get(), bodies.size(), gear, preset);
                require(ModItems.ULTIMATE_OVERLOAD_CORE.get(), bodies.size(), gear, preset);
                if (needsForm(preset, gear, tool)) {
                    var unlock = PhaseResolver.requirement(tool.form());
                    if (unlock != null) require(unlock, 1, gear, preset);
                }
                if (gear == Gear.TOOL && tool.a() == 0) require(ModItems.CONSTANT_MINING_MODULE.get(), 1, gear, preset);
                var books = context.linked(gear) ? context.books(gear) : context.books;
                for (var id : tool.enabled()) {
                    if (id.startsWith("!")) continue;
                    require(ModItems.ENCHANTMENT_MODULE.get(), 1, gear, preset);
                    int minimum = tool.minimum().getOrDefault(id, 1);
                    var spell = PhaseEnchantments.lookup(context.player.registryAccess(), id);
                    if (spell == null || books.getLevel(spell) < minimum) {
                        levels.merge(id, minimum, Math::max);
                        bookLinks.computeIfAbsent(id, ignored -> new Links()).add(gear, preset);
                    }
                }
                if (setup.options().keySet().stream().anyMatch(id -> id.startsWith("gem/") || id.startsWith("affix/"))) {
                    if (ModItems.MYTHIC_MODULE == null) {
                        manual(Items.BARRIER, Component.literal("Apotheosis"), "incompatible", gear, preset);
                    } else {
                        var mythic = ModItems.MYTHIC_MODULE.get();
                        require(mythic, 1, gear, preset);
                        var stock = ModuleInventory.expanded(context.bank.originals);
                        for (var gem : MythicIntegration.missingGems(gear, tool, setup.options(), stock))
                            manual(mythic, gem, "gem", gear, preset);
                        for (var rank : MythicIntegration.missingAffixRanks(gear, tool, setup.options(), stock))
                            manual(mythic, rank, "rank", gear, preset);
                    }
                }
                setup.modules().forEach((id, count) -> {
                    var key = ResourceLocation.tryParse(id);
                    var item = key == null ? null : BuiltInRegistries.ITEM.get(key);
                    if (!(item instanceof OverloadDeviceModuleItem module)) {
                        manual(Items.BARRIER, Component.literal(id), "manual", gear, preset);
                    } else if (!module.acceptableDevices().contains(device(gear))
                            || count > PhaseProjection.limit(item.getDefaultInstance())) {
                        manual(item, item.getDescription(), "incompatible", gear, preset);
                    } else require(item, count, gear, preset);
                });
            }
        }
        levels.forEach((id, level) -> manual.put(new Manual(Items.ENCHANTED_BOOK,
                PhaseEnchantments.label(context.player.registryAccess(), id, level), "book"), bookLinks.get(id)));
    }
}
