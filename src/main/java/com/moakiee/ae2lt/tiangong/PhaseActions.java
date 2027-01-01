package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.EnumMap;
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
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

public final class PhaseActions {
    final ServerPlayer player;
    final UUID owner;
    final PhaseStorage.Bank bank;
    final PhaseProfile profile;
    final Map<Gear, ItemStack> equipment;
    final ItemEnchantments books;
    private record Source(UUID link, PhaseStorage.Bank bank, long revision) {}
    private final Map<Gear, Source> sources = new EnumMap<>(Gear.class);

    PhaseActions(ServerPlayer player, UUID owner, PhaseStorage.Bank bank) {
        this(player, owner, bank, true);
    }

    PhaseActions(ServerPlayer player, UUID owner, PhaseStorage.Bank bank, boolean equipped) {
        this.player = player;
        this.owner = owner;
        this.bank = bank;
        this.profile = bank.profile(player);
        this.equipment = equipped ? Gear.equipped(player) : new EnumMap<>(Gear.class);
        this.books = PhaseEnchantments.books(bank.originals);
        for (var entry : equipment.entrySet()) {
            var link = entry.getValue().get(ModDataComponents.PHASE_OWNER);
            var source = source(link);
            sources.put(entry.getKey(), new Source(link, source, source == null ? -1 : source.revision));
        }
    }

    void stationDevice(Gear gear, ItemStack device) {
        equipment.clear();
        sources.clear();
        if (gear != null) equipment.put(gear, device);
    }

    OrderData.Candidate orderCandidate(Gear gear, ItemStack stack, OrderData.Source source) {
        var ownerId = stack.get(ModDataComponents.PHASE_OWNER);
        boolean core = gear.hasCore(stack);
        if (stack.has(ModDataComponents.PHASE_LOCK_PROJECTION_LINK))
            return new OrderData.Candidate(source, false, false, "incompatible");
        if (ownerId != null) {
            var modules = ModuleInventory.contents(stack);
            if (stack.has(ModDataComponents.MODULE_CONTENTS) && (modules.size() != 1
                    || !modules.getFirst().is(ModItems.PHASE_MODULE) || modules.getFirst().getCount() != 1))
                return new OrderData.Candidate(source, core, false, "incompatible");
            boolean local = owner.equals(ownerId);
            return new OrderData.Candidate(source, core, local, local ? "" : "foreign");
        }
        boolean conflict = stack.has(ModDataComponents.MODULE_CONTENTS)
                || PhaseSession.hasEntityModules(stack, player.registryAccess());
        return new OrderData.Candidate(source, core, false, conflict ? "conflict" : "");
    }

    private PhaseStorage.Bank source(UUID link) {
        var id = link == null ? player.getUUID() : link;
        return owner.equals(id) ? bank : PhaseStorage.get(player).access(player, id, true);
    }

    boolean sourcesValid() {
        for (var entry : sources.entrySet()) {
            var previous = entry.getValue();
            var link = equipment.get(entry.getKey()).get(ModDataComponents.PHASE_OWNER);
            if (!java.util.Objects.equals(previous.link(), link)) return false;
            var current = source(link);
            if (previous.bank() != current || current != null && previous.revision() != current.revision) return false;
        }
        return true;
    }

    private HandheldSetup handheld(Gear gear) {
        return HandheldSetup.getOrCreate(equipment.get(gear), gear, sources.get(gear).bank().profile(player), PhaseStorage.get(player));
    }

    Setup current(Gear gear) {
        var source = sources.get(gear);
        if (source == null || source.bank() == null) return profile.get(gear);
        if (!gear.armor()) return handheld(gear).current();
        var local = source.bank().profile(player);
        if (source.link() == null && !local.current.containsKey(gear))
            return PhaseResolver.capture(player.registryAccess(), gear, equipment.get(gear), Setup.DEFAULT);
        return local.get(gear);
    }

    Setup custom(Gear gear) {
        if (!gear.armor() && usable(gear)) return handheld(gear).custom();
        return profile.custom.getOrDefault(gear, current(gear));
    }

    String selected(Gear gear) {
        if (gear.armor() || !usable(gear)) return profile.selected;
        return handheld(gear).selected();
    }

    Map<Gear, Setup> equippedTargets(boolean custom) {
        var targets = new EnumMap<Gear, Setup>(Gear.class);
        for (var gear : equipment.keySet()) {
            if (usable(gear)) targets.put(gear, custom ? custom(gear) : current(gear));
        }
        return targets;
    }

    void selectHandhelds(Map<Gear, Setup> changes, String name) {
        changes.forEach((gear, target) -> {
            if (gear.armor() || !usable(gear)) return;
            equipment.get(gear).set(ModDataComponents.HANDHELD_SETUP, handheld(gear).apply(name, target));
        });
    }

    void renameSelection(String oldName, String newName) {
        for (var gear : equipment.keySet()) {
            if (gear.armor() || !usable(gear) || !selected(gear).equals(oldName)) continue;
            var setup = handheld(gear);
            equipment.get(gear).set(ModDataComponents.HANDHELD_SETUP, setup.apply(newName, setup.current()));
        }
    }

    private void updateSources(Map<Gear, Setup> changes, boolean editing) {
        changes.forEach((gear, setup) -> {
            var source = sources.get(gear).bank();
            if (source == bank) return;
            var local = source.profile(player);
            if (editing) local.edit(Map.of(gear, setup));
            else {
                if (gear.armor()) local.custom.putIfAbsent(gear, current(gear));
                else local.custom.put(gear, custom(gear));
                local.current.put(gear, setup);
                local.selected = "";
            }
        });
    }

    boolean linked(Gear gear) {
        return owner.equals(equipment.getOrDefault(gear, ItemStack.EMPTY).get(ModDataComponents.PHASE_OWNER));
    }

    boolean usable(Gear gear) {
        var source = sources.get(gear);
        return source != null && source.bank() != null && gear.hasCore(equipment.get(gear));
    }

    List<ItemStack> stock(Gear gear) {
        var source = sources.get(gear);
        if (source == null || source.bank() == null) return List.of();
        return source.link() == null ? ModuleInventory.installed(equipment.get(gear)) : source.bank().originals;
    }

    ItemEnchantments books(Gear gear) {
        if (linked(gear)) return PhaseEnchantments.withEquipmentBook(equipment.get(gear), bank.originals, books);
        var source = sources.get(gear);
        if (source == null || source.bank() == null) return ItemEnchantments.EMPTY;
        var stock = stock(gear);
        var available = source.link() == null ? ModuleInventory.availableBooks(stock) : PhaseEnchantments.books(stock);
        return PhaseEnchantments.withEquipmentBook(equipment.get(gear), stock, available);
    }

    record Preview(Map<Gear, Setup> allowed, List<Component> missing) {
        boolean valid() { return missing.isEmpty() && !allowed.isEmpty(); }

        Component detail() {
            var text = Component.empty();
            for (int i = 0; i < missing.size(); i++) {
                if (i > 0) text.append("\n");
                text.append(missing.get(i));
            }
            return text;
        }
    }

    Preview preview(Map<Gear, Setup> targets) {
        var allowed = new LinkedHashMap<Gear, Setup>();
        var missing = new ArrayList<Component>();
        for (var entry : targets.entrySet()) {
            Gear gear = entry.getKey();
            if (!usable(gear)) {
                missing.add(equipment.containsKey(gear) && !gear.hasCore(equipment.get(gear))
                        ? Gear.label(gear.item()).copy().append(" · ").append(PhaseSession.tr("core_first"))
                        : Component.translatable("ae2lt.phase.no_gear", Gear.label(gear.item())));
                continue;
            }
            var result = PhaseResolver.resolve(player.registryAccess(), gear, equipment.get(gear), entry.getValue(),
                    stock(gear), books(gear));
            allowed.put(gear, result.actual());
            missing.addAll(result.missing());
        }
        return new Preview(allowed, missing);
    }

    Map<Gear, Setup> targets(PhaseProfile.Preset preset) {
        return preset.resolvedTargets(current(Gear.TOOL).tool().form());
    }

    Preview preview(PhaseProfile.Preset preset) {
        return preview(targets(preset));
    }

    boolean apply(PhaseProfile.Preset preset, boolean force) {
        return apply(preset.name(), targets(preset), force);
    }

    boolean apply(String name, Map<Gear, Setup> targets, boolean force) {
        if (targets.entrySet().stream().anyMatch(e ->
                !PhaseProjection.validSetup(e.getKey(), e.getValue()))) return false;
        var check = preview(targets);
        if (check.allowed().isEmpty() || !force && !check.valid()) return false;
        if (!name.isEmpty()) {
            for (var gear : check.allowed().keySet()) {
                if (!gear.armor()) profile.custom.put(gear, custom(gear));
                else if (profile.selected.isEmpty()) profile.custom.put(gear, current(gear));
                else profile.custom.putIfAbsent(gear, current(gear));
            }
        }
        var applied = new EnumMap<Gear, Setup>(Gear.class);
        for (var gear : check.allowed().keySet()) applied.put(gear, targets.get(gear));
        selectHandhelds(applied, name);
        updateSources(applied, false);
        profile.current.putAll(applied);
        profile.selected = name;
        if (!check.valid()) {
            PhaseRuntime.markDegraded(player, owner, name);
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.phase.partial", name), true);
        } else {
            PhaseRuntime.clearDegraded(player, owner, name);
        }
        return true;
    }

    boolean edit(Map<Gear, Setup> changes) {
        var check = preview(changes);
        if (!canEdit(changes, check)) return false;
        var updates = check.valid() ? check.allowed() : changes;
        selectHandhelds(updates, "");
        updateSources(updates, true);
        profile.edit(updates);
        return true;
    }

    private boolean canEdit(Map<Gear, Setup> changes, Preview check) {
        if (check.valid()) return true;
        // When the player's current setup is already degraded (e.g. a teammate temporarily withdrew an
        // unrelated book or module), still allow edits that introduce no new missing requirements,
        // without erasing the untouched declared requirements.
        if (check.allowed().size() != changes.size()) return false;
        var currentSubset = new LinkedHashMap<Gear, Setup>();
        for (Gear gear : changes.keySet()) currentSubset.put(gear, current(gear));
        var before = preview(currentSubset);
        return !before.missing().isEmpty() && coveredBy(check.missing(), before.missing());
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
        var old = current(Gear.TOOL);
        if (old.tool().form() == form && !old.tool().hasUnsupportedForm()) return true;
        boolean ok = edit(Map.of(Gear.TOOL, old.tool(old.tool().withForm(form))));
        if (ok) com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, form.title(), true);
        return ok;
    }

    record Switch(Gear gear, String key, Component name, boolean on) {
        String id() { return gear + ":" + key; }
    }

    record Toggle(Map<Gear, Setup> changes, List<Component> disabled, int on, boolean possible) {}

    Toggle toggle(List<String> ids, Map<String, Switch> switches) {
        var changes = new LinkedHashMap<Gear, Setup>();
        var disabled = new ArrayList<Component>();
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
            var old = changes.getOrDefault(gear, current(gear));
            String key = member.key();
            if (key.startsWith("affix/")) {
                var options = new LinkedHashMap<>(old.options());
                if (enable) options.put(key, "max");
                else options.remove(key);
                changes.put(gear, new Setup(old.tool(), old.modules(), options, old.gun()));
                continue;
            }
            if (key.startsWith("@")) {
                if (!gear.armor()) {
                    changes.put(gear, HandheldModules.toggle(old, key, enable));
                    continue;
                }
                var options = new LinkedHashMap<>(old.options());
                options.put(PhaseProjection.family(key.substring(1)), Boolean.toString(enable));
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
                var available = books(gear);
                var index = PhaseEnchantments.index(available);
                var enchant = index.get(key);
                if (enchant == null) return new Toggle(Map.of(), List.of(member.name()), on, false);
                effects.remove("!" + key);
                for (String other : List.copyOf(effects)) {
                    if (other.equals(key) || other.startsWith("!")) continue;
                    var previous = index.get(other);
                    if (previous == null) previous = PhaseEnchantments.lookup(player.registryAccess(), other);
                    if (previous == null || Enchantment.areCompatible(enchant, previous)) continue;
                    if (ids.contains(gear + ":" + other)) return new Toggle(Map.of(), List.of(member.name()), on, false);
                    disabled.add(previous.value().description());
                    effects.remove(other);
                }
                if (!effects.contains(key)) effects.add(key);
                minimum.put(key, available.getLevel(enchant));
            } else {
                effects.remove(key);
                var legacy = equipment.get(gear).getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
                if (PhaseEnchantments.index(legacy).containsKey(key)) effects.add("!" + key);
            }
            if (effects.size() > 128) return new Toggle(Map.of(), List.of(member.name()), on, false);
            var tool = old.tool();
            changes.put(gear, old.tool(new ToolSettings(tool.form(), tool.mining(), tool.use(), tool.a(), tool.b(),
                    effects, minimum, tool.unsupportedForm(), tool.melee())));
        }
        return new Toggle(changes, disabled, on, canEdit(changes, preview(changes)));
    }
}
