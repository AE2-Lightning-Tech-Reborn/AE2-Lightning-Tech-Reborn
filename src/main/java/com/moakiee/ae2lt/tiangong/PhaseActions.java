package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

public final class PhaseActions {
    final ServerPlayer player;
    final UUID owner;
    final PhaseStorage.Bank bank;
    final PhaseProfile profile;
    final Map<Gear, ItemStack> equipment;
    final ItemEnchantments books;

    PhaseActions(ServerPlayer player, UUID owner, PhaseStorage.Bank bank) {
        this.player = player;
        this.owner = owner;
        this.bank = bank;
        this.profile = bank.profile(player);
        this.equipment = Gear.equipped(player);
        this.books = PhaseEnchantments.books(bank.originals);
    }

    boolean linked(Gear gear) {
        return owner.equals(equipment.getOrDefault(gear, ItemStack.EMPTY).get(ModDataComponents.PHASE_OWNER));
    }

    boolean usable(Gear gear) {
        if (linked(gear)) return true;
        var stack = equipment.get(gear);
        return gear == Gear.TOOL && stack != null && !stack.has(ModDataComponents.PHASE_OWNER) && owner.equals(player.getUUID());
    }

    record Preview(Map<Gear, Setup> allowed, List<Component> missing) {
        boolean valid() { return missing.isEmpty() && !allowed.isEmpty(); }

        Component detail() {
            var text = Component.empty();
            for (var line : missing) text.append(line).append("\n");
            return text;
        }
    }

    Preview preview(Map<Gear, Setup> targets) {
        var allowed = new LinkedHashMap<Gear, Setup>();
        var missing = new ArrayList<Component>();
        for (var entry : targets.entrySet()) {
            Gear gear = entry.getKey();
            if (!usable(gear)) {
                missing.add(Component.translatable("ae2lt.phase.no_gear", gear.item().getDescription()));
                continue;
            }
            var result = PhaseResolver.resolve(player.registryAccess(), gear, equipment.get(gear), entry.getValue(),
                    linked(gear) ? bank.originals : List.of(), linked(gear) ? books : ItemEnchantments.EMPTY);
            allowed.put(gear, result.actual());
            missing.addAll(result.missing());
        }
        return new Preview(allowed, missing);
    }

    boolean apply(String name, Map<Gear, Setup> targets, boolean force) {
        var check = preview(targets);
        if (check.allowed().isEmpty() || !force && !check.valid()) return false;
        if (profile.selected.isEmpty() && !name.isEmpty()) {
            for (var gear : check.allowed().keySet()) profile.custom.putIfAbsent(gear, profile.get(gear));
        }
        profile.current.putAll(check.allowed());
        profile.selected = name;
        if (!check.valid()) {
            PhaseRuntime.markDegraded(player, owner, name);
            player.displayClientMessage(Component.translatable("ae2lt.phase.partial", name), true);
        } else {
            PhaseRuntime.clearDegraded(player, owner, name);
        }
        return true;
    }

    boolean edit(Map<Gear, Setup> changes) {
        var check = preview(changes);
        if (check.valid()) {
            profile.edit(check.allowed());
            return true;
        }
        // When the player's current setup is already degraded (e.g. a teammate temporarily withdrew an
        // unrelated book or module), still allow edits that introduce no new missing requirements,
        // without erasing the untouched declared requirements.
        if (check.allowed().size() != changes.size()) return false;
        var currentSubset = new LinkedHashMap<Gear, Setup>();
        for (Gear gear : changes.keySet()) currentSubset.put(gear, profile.get(gear));
        var before = preview(currentSubset);
        if (before.missing().isEmpty() || !coveredBy(check.missing(), before.missing())) return false;
        profile.edit(changes);
        return true;
    }

    private static boolean coveredBy(List<Component> after, List<Component> before) {
        var counts = new LinkedHashMap<String, Integer>();
        for (var item : before) counts.merge(item.getString(), 1, Integer::sum);
        for (var item : after) {
            int left = counts.getOrDefault(item.getString(), 0);
            if (left <= 0) return false;
            counts.put(item.getString(), left - 1);
        }
        return true;
    }

    boolean form(Form form) {
        if (!usable(Gear.TOOL)) return false;
        var old = profile.get(Gear.TOOL);
        if (old.tool().form() == form && !old.tool().hasUnsupportedForm()) return true;
        boolean ok = edit(Map.of(Gear.TOOL, old.tool(old.tool().withForm(form))));
        if (ok) player.displayClientMessage(form.title(), true);
        return ok;
    }

    record Switch(Gear gear, String key, Component name, boolean on) {
        String id() { return gear + ":" + key; }
    }

    record Toggle(Map<Gear, Setup> changes, List<Component> disabled, int on, boolean possible) {}

    Toggle toggle(List<String> ids, Map<String, Switch> switches) {
        var changes = new LinkedHashMap<Gear, Setup>();
        var disabled = new ArrayList<Component>();
        var index = PhaseEnchantments.index(books);
        int on = 0;
        for (String id : ids) {
            var member = switches.get(id);
            if (member == null) return new Toggle(Map.of(), List.of(Component.literal(id)), on, false);
            if (member.on()) on++;
        }
        boolean enable = on != ids.size();
        for (String id : ids) {
            var member = switches.get(id);
            Gear gear = member.gear();
            var old = changes.getOrDefault(gear, profile.get(gear));
            String key = member.key();
            if (key.startsWith("affix/")) {
                var options = new LinkedHashMap<>(old.options());
                if (enable) options.put(key, "max");
                else options.remove(key);
                changes.put(gear, new Setup(old.tool(), old.modules(), options, old.gun()));
                continue;
            }
            if (key.startsWith("@")) {
                var options = new LinkedHashMap<>(old.options());
                options.put(key.substring(1), Boolean.toString(enable));
                changes.put(gear, new Setup(old.tool(), old.modules(), options, old.gun()));
                continue;
            }
            var effects = new ArrayList<>(old.tool().enabled());
            var minimum = new LinkedHashMap<>(old.tool().minimum());
            if (key.startsWith("!")) {
                if (enable) effects.remove(key);
                else if (!effects.contains(key)) effects.add(key);
                if (effects.size() > 128) return new Toggle(Map.of(), List.of(member.name()), on, false);
                changes.put(gear, old.tool(old.tool().withEffects(effects)));
                continue;
            }
            if (enable) {
                var enchant = index.get(key);
                if (enchant == null) return new Toggle(Map.of(), List.of(member.name()), on, false);
                for (String other : List.copyOf(effects)) {
                    if (other.equals(key) || !index.containsKey(other)
                            || Enchantment.areCompatible(enchant, index.get(other))) continue;
                    if (ids.contains(gear + ":" + other)) return new Toggle(Map.of(), List.of(member.name()), on, false);
                    disabled.add(index.get(other).value().description());
                    effects.remove(other);
                }
                if (!effects.contains(key)) effects.add(key);
                minimum.put(key, books.getLevel(enchant));
            } else effects.remove(key);
            if (effects.size() > 128) return new Toggle(Map.of(), List.of(member.name()), on, false);
            var tool = old.tool();
            changes.put(gear, old.tool(new ToolSettings(tool.form(), tool.mining(), tool.use(), tool.a(), tool.b(),
                    effects, minimum)));
        }
        return new Toggle(changes, disabled, on, preview(changes).valid());
    }
}
