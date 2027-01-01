package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.Holder;
import net.minecraft.nbt.ByteTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.ArmorEnergyModuleItem;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmoduleOptionUi;
import com.moakiee.ae2lt.celestweave.module.DashSubmodule;
import com.moakiee.ae2lt.celestweave.module.WaterBreathingSubmodule;
import com.moakiee.ae2lt.item.railgun.RailgunEnergyRules;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunSettings.MagnetMode;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.menu.hub.DeviceHubDisplayRules;
import com.moakiee.ae2lt.menu.hub.DeviceStatusModel;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseActions.Switch;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Input;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Request;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.Slot;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;
import com.moakiee.ae2lt.util.EnergyText;

/** Builds one view of the phase screen. Every row carries the actions the client may send back. */
final class PhaseRows {
    private final PhaseSession s;
    private final PhaseActions ctx;
    private final PhaseProfile profile;
    final List<Row> rows = new ArrayList<>();
    private final Map<String, Row> shortcuts = new LinkedHashMap<>();
    private final Map<String, Switch> switches = new LinkedHashMap<>();

    PhaseRows(PhaseSession session) {
        s = session;
        ctx = session.context;
        profile = ctx.profile;
    }

    /** One row under construction. */
    final class Line {
        private final Page page;
        private final String section;
        private final Item icon;
        private final Component title;
        private Component hint = Component.empty();
        private Component value;
        private OrderData.Counts counts;
        private String moduleId = "", optionKey = "";
        private int state, check = -1, toggle = -1, move = -1;
        private Button click;
        private final List<Button> buttons = new ArrayList<>();

        private Line(Page page, String section, Item icon, Component title) {
            this.page = page;
            this.section = section;
            this.icon = icon;
            this.title = title;
        }

        Line hint(Component text) { hint = text; return this; }
        Line value(Component text) { value = text; return this; }
        Line counts(OrderData.Counts counts) { this.counts = counts; return this; }
        Line module(String id, String key) { moduleId = id; optionKey = key; return this; }
        Line optionKey(String key) { optionKey = key; return this; }
        Line state(int value) { state = value; return this; }
        Line check(boolean on) { check = on ? 1 : 0; return this; }
        Line move(Predicate<Request> handler) { move = s.action(handler); return this; }

        Line click(Predicate<Request> handler) { return click(Input.NONE, handler); }

        Line click(Input input, Predicate<Request> handler) {
            if (handler != null) click = new Button("", s.action(handler), input, 0, false, false);
            return this;
        }

        /** A checkbox with its own action, for rows whose click does something else. */
        Line toggle(boolean on, Predicate<Request> handler) {
            check = on ? 1 : 0;
            toggle = s.action(handler);
            return this;
        }

        Line button(String label, Predicate<Request> handler) { return button(label, Input.NONE, handler); }

        Line button(String label, Input input, Predicate<Request> handler) {
            if (handler != null) buttons.add(new Button(label, s.action(handler), input, 0, false, false));
            return this;
        }

        Line button(Button button) { buttons.add(button); return this; }

        /** An entry of the row's overflow menu. The label is formatted with {@code position}. */
        Line menu(String label, int position, Predicate<Request> handler) {
            buttons.add(new Button(label, s.action(handler), Input.NONE, position, false, true));
            return this;
        }

        Row row() {
            return new Row(page, section, icon, title, hint, state, check, click, toggle, move,
                    List.copyOf(buttons), moduleId, optionKey, value, counts);
        }

        void add() { rows.add(row()); }
    }

    Line line(Page page, String section, Item icon, Component title) {
        return new Line(page, section, icon, title);
    }

    /** A workstation offers what moves items; everything else is set up from the equipment itself. */
    List<Row> build() {
        if (s.localForge()) {
            MythicIntegration.rows(s, this);
            return rows;
        }
        if (s.station != null) {
            equipment();
            if (ModItems.MYTHIC_MODULE != null && (s.workbench == null || s.forgeIndex >= 0)) MythicIntegration.rows(s, this);
            if (s.forgeIndex < 0) orders();
            return rows;
        }
        if (!s.wheel && s.gear == Gear.TOOL && ctx.usable(Gear.TOOL)) priorities();
        for (var gear : List.of(Gear.TOOL, Gear.GUN)) {
            if (ctx.usable(gear)) handheldModules(gear);
        }
        if (ModItems.MYTHIC_MODULE != null) {
            for (var gear : Gear.values()) {
                if (gear == s.gear && !s.wheel) continue;
                String prefix = gear + ":affix/";
                if (s.groupEditor != null || profile.wheel.stream().anyMatch(key -> key.startsWith("s:" + prefix))
                        || profile.groups.values().stream().flatMap(List::stream).anyMatch(key -> key.startsWith(prefix))) {
                    MythicIntegration.linkedAffixRows(s, this, gear);
                }
            }
        }
        if (!s.wheel && ModItems.MYTHIC_MODULE != null && ctx.usable(s.gear)) MythicIntegration.rows(s, this);
        forms();
        effects();
        if (!s.wheel) equipmentStatus();
        presets();
        if (!s.wheel) {
            banks();
            share();
        }
        groups();
        if (s.wheel) rows.clear();
        int shortcutIndex = 0;
        for (String key : profile.wheel) {
            var row = shortcuts.get(key);
            var title = Component.literal(++shortcutIndex + "  ");
            Line line;
            if (row == null) {
                title.append(key.startsWith("s:") ? describeMember(key.substring(2)) : Component.literal(key));
                line = line(Page.WHEEL, "wheel", Items.BARRIER, title).hint(tr("missing")).state(-1);
            } else {
                line = line(Page.WHEEL, "wheel", row.icon(), title.append(row.title())).hint(row.hint())
                        .state(row.state() == 2 ? 0 : row.state());
                line.click = row.click();
                var member = key.startsWith("s:") ? switches.get(key.substring(2)) : null;
                if (member != null) {
                    var hint = Component.empty().append(member.gear().item().getDescription().copy().withStyle(STYLE_GEAR));
                    if (!row.hint().getString().isBlank()) hint.append("\n").append(row.hint());
                    line.hint(hint);
                }
            }
            if (!s.wheel) line.button(pin(key));
            line.move(r -> move(profile.wheel, key, r.position()))
                    .button("unpin", r -> profile.wheel.remove(key)).add();
        }
        if (!s.wheel && profile.wheel.isEmpty())
            line(Page.WHEEL, "wheel", Items.COMPASS, tr("wheel_empty")).hint(tr("wheel_empty_hint")).add();
        return rows;
    }

    List<Row> wheelForms() {
        forms();
        return java.util.Arrays.stream(Form.values())
                .map(form -> shortcuts.get("f:" + form.getSerializedName()))
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    List<Row> wheelPhases() {
        presets();
        return profile.presets.stream()
                .map(preset -> shortcuts.get("p:" + preset.name()))
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    List<Slot> gear() {
        var result = new ArrayList<Slot>();
        if (s.wheel || s.station != null) return result;
        for (Gear slot : Gear.values()) {
            var stack = ctx.equipment.get(slot);
            if (stack == null) continue;
            int state = !ctx.usable(slot) ? -1 : stack.has(ModDataComponents.PHASE_OWNER) ? 1 : 0;
            result.add(new Slot(slot.item(), equipmentLabel(slot, stack),
                    state, slot == s.gear, s.action(request -> {
                        if (!ctx.equipment.containsKey(slot)) return false;
                        s.selectedSocket = -1;
                        s.expandedGemType = "";
                        s.gear = slot;
                        return true;
                    })));
        }
        return result;
    }

    /** Carries over what a player set up in a bank whose originals move here. Existing entries win. */
    private void adopt(PhaseProfile old) {
        if (old == profile) return;
        old.current.forEach(profile.current::putIfAbsent);
        old.custom.forEach(profile.custom::putIfAbsent);
        for (var preset : old.presets) profile.save(preset, -1, false);
        old.groups.forEach(profile.groups::putIfAbsent);
    }

    private Component bankLabel(UUID id, PhaseStorage.Bank bank) {
        if (id.equals(s.player.getUUID())) return tr("bank_personal");
        return tr(bank.frequency(s.player.server) != null ? "bank_frequency" : "bank_station", bank.ownerName);
    }

    private Component source(ItemStack stack) {
        var link = stack.get(ModDataComponents.PHASE_OWNER);
        if (link == null) return tr("source_local");
        var bank = PhaseStorage.get(s.player).access(s.player, link, true);
        if (bank == null) return tr("source_denied");
        var name = link.equals(s.player.getUUID()) ? tr("source_personal", bank.ownerName) : bankLabel(link, bank);
        return tr("source_linked", name);
    }

    private MutableComponent equipmentName(Gear gear, ItemStack stack) {
        var name = stack.getHoverName().copy();
        if (gear == Gear.TOOL) name.append(" · ").append(Form.of(stack).title());
        return name;
    }

    private MutableComponent equipmentLabel(Gear gear, ItemStack stack) {
        var name = equipmentName(gear, stack).append("\n").append(source(stack));
        if (!gear.hasCore(stack)) name.append("\n").append(tr("core_first"));
        if (!PhaseEnchantments.equipmentBook(stack).isEmpty()) name.append("\n").append(tr("sealed_book_hint"));
        if (stack.has(ModDataComponents.SEALED_MYTHIC)) name.append("\n").append(tr("sealed_mythic_hint"));
        return name;
    }

    private void equipmentStatus() {
        Gear gear = s.gear;
        var stack = ctx.equipment.get(gear);
        if (stack == null) {
            line(Page.MODULES, "modules", gear.item(), tr("equip_first")).state(-1).add();
            return;
        }
        var registries = s.player.registryAccess();
        var model = gear.armor() ? DeviceStatusModel.fromArmorStack(stack, s.player)
                : DeviceStatusModel.fromRailgunStack(stack, s.player);
        var details = equipmentLabel(gear, stack);
        details.append("\n").append(Component.translatable("ae2lt.device_hub.status.line",
                Component.translatable(DeviceHubDisplayRules.armorStatusKey(gear.hasCore(stack), model.powered()))));
        long stored = gear.armor() ? ArmorEnergyBuffer.read(stack, registries) : RailgunEnergyBuffer.read(stack);
        long capacity = gear.armor() ? ArmorEnergyBuffer.capacity(stack, registries) : RailgunEnergyBuffer.capacity(stack);
        details.append("\n").append(EnergyText.storedFe(stored, capacity));
        boolean passive = false;
        if (ctx.usable(gear)) {
            for (var module : model.modules()) {
                var name = Component.translatable(module.nameKey());
                if (module.count() > 1) name.append(" ×" + module.count());
                appendRow(details, name, tr(module.enabled() ? "module_on" : "module_off"));
            }
            if (gear.armor()) {
                for (var module : CelestweaveArmorState.effectiveModules(stack, registries)) {
                    if (module.getItem() instanceof ArmorEnergyModuleItem) {
                        details.append("\n  ").append(module.getHoverName());
                        passive = true;
                    }
                }
                for (var sub : CelestweaveArmorState.collectSubmodules(stack, registries)) {
                    for (var option : sub.getConfigUI(stack)) {
                        if (!option.editable() || option.kind() == CelestweaveArmorSubmoduleOptionUi.Kind.READ_ONLY)
                            appendRow(details, sub.name().copy().append(" · ").append(option.label()), option.value());
                    }
                    int cooldown = sub == DashSubmodule.INSTANCE ? DashSubmodule.getCooldown(stack, s.player)
                            : sub == WaterBreathingSubmodule.INSTANCE ? WaterBreathingSubmodule.getCooldown(stack, s.player) : -1;
                    if (cooldown >= 0) appendRow(details, sub.name(), tr("module_cooldown", Math.ceilDiv(cooldown, 20)));
                }
            } else {
                if (gear == Gear.TOOL) {
                    for (var module : ctx.stock(gear)) {
                        if (module.is(ModItems.CONSTANT_MINING_MODULE) || module.is(ModItems.MACE_FORM_MODULE)
                                || module.is(ModItems.TRIDENT_FORM_MODULE) || module.is(ModItems.RAILGUN_FORM_MODULE)) {
                            details.append("\n  ").append(module.getHoverName());
                            passive = true;
                        }
                    }
                }
                if (MagnetDrops.installed(stack)) {
                    var mode = stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT).magnetMode();
                    appendRow(details, ModItems.MAGNET_MODULE.get().getDescription(), tr("magnet." + mode.getSerializedName()));
                }
                if (TiangongItem.infiniteMelee(stack)) details.append("\n").append(tr("melee.infinite"));
                if (gear == Gear.GUN || Form.of(stack) == Form.RAILGUN || RailgunModuleStorage.effective(stack).hasAnyExecution())
                    appendRow(details, tr("summary.execution"), Component.translatable(model.executionMode().translationKey()));
            }
        }
        line(Page.STATUS, "status", gear.item(), source(stack)).value(equipmentName(gear, stack)).hint(details).add();
        if (rows.stream().anyMatch(row -> row.page() == Page.MODULES)) return;
        boolean local = !stack.has(ModDataComponents.PHASE_OWNER);
        var message = !gear.hasCore(stack) ? tr("core_first") : !ctx.usable(gear) ? tr("source_denied")
                : passive ? tr("modules_passive") : local ? tr("modules_local")
                : tr("modules_incompatible", gear.item().getDescription());
        line(Page.MODULES, "modules", gear.item(), message).state(ctx.usable(gear) ? 0 : -1).add();
    }

    private static <T> boolean move(List<T> list, T value, int delta) {
        int old = list.indexOf(value);
        if (old < 0 || delta == 0) return false;
        int to = Math.clamp(old + delta, 0, list.size() - 1);
        if (to == old) return false;
        list.remove(old);
        list.add(to, value);
        return true;
    }

    private Button pin(String key) {
        int position = profile.wheel.indexOf(key) + 1;
        return new Button("pin", s.action(r -> profile.assignShortcut(key, r.position() - 1)),
                Input.NONE, position, position > 0 && position <= PhaseProfile.SHORTCUTS, false);
    }

    private void shortcut(String key, Line line) {
        var row = line.button(pin(key)).row();
        shortcuts.put(key, row);
        if (!s.wheel && (row.page() != Page.FORMS || ctx.usable(Gear.TOOL) && s.gear == Gear.TOOL)) rows.add(row);
    }

    private void orders() {
        var selected = selectedPresets();
        if (!profile.custom.isEmpty()) {
            line(Page.ORDERS, OrderData.CUSTOM, Items.BOOK, tr("custom")).hint(tr("select_custom_hint"))
                    .check(s.orderCustom).click(request -> {
                        s.orderScopeChosen = true;
                        s.orderCustom = !s.orderCustom;
                        s.orderCache.reset();
                        return true;
                    }).add();
        }
        for (var preset : profile.presets) {
            String name = preset.name();
            line(Page.ORDERS, OrderData.PICK, preset.icon().item(), Component.literal(name)).hint(tr("select_hint"))
                    .check(s.orderPresets.contains(name)).click(request -> {
                        s.orderScopeChosen = true;
                        if (!s.orderPresets.remove(name)) s.orderPresets.add(name);
                        s.orderCache.reset();
                        return true;
                    }).add();
        }
        if (selected.isEmpty()) return;
        var quote = PhaseOrders.view(s, selected);
        var requested = PhaseOrders.selected(s, quote);
        int total = requested.stream().mapToInt(PhaseOrders.Line::amount).sum();
        boolean ready = quote.demand().manual.isEmpty() && quote.lines().values().stream()
                .allMatch(line -> OrderData.READY.equals(line.section()));
        var label = total > 0 ? tr("todo.buy", total) : ready ? tr("todo.none") : quote.grid() == null ? tr("todo.offline")
                : quote.lines().values().stream().anyMatch(PhaseOrders.Line::craftable) ? tr("todo.choose") : tr("todo.none");
        var submit = line(Page.ORDERS, OrderData.EXECUTE, Items.CRAFTING_TABLE, label)
                .hint(tr("todo.selected", requested.size(), total)).button("refresh", request -> PhaseOrders.refresh(s));
        if (total > 0) submit.click(request -> PhaseOrders.order(s, quote, requested));
        submit.add();
        for (var section : List.of(OrderData.STOCK, OrderData.CRAFT, OrderData.BLOCKED, OrderData.PROGRESS, OrderData.READY)) {
            for (var result : quote.lines().values()) {
                if (!section.equals(result.section())) continue;
                var item = result.item();
                var row = line(Page.ORDERS, section, item, item.getDescription()).counts(result.counts())
                        .value(OrderText.summary(result)).hint(OrderText.details(result, quote.demand().links.get(item)))
                        .state(result.issue().isEmpty() ? 0 : -1);
                if (result.craftable()) {
                    row.check(PhaseOrders.isSelectedForOrder(s, item, result.gearBody())).click(request -> {
                        var choices = result.gearBody() ? s.includedGear : s.excluded;
                        if (!choices.remove(item)) choices.add(item);
                        return true;
                    });
                }
                row.add();
            }
            if (OrderData.BLOCKED.equals(section)) quote.demand().manual.forEach((entry, links) ->
                    line(Page.ORDERS, section, entry.icon(), entry.name()).value(tr("todo." + entry.reason()))
                            .hint(OrderText.links(links)).state(-1).add());
        }
    }

    /** Which equipment a saved phase covers. */
    private void scope() {
        for (Gear slot : Gear.values()) {
            if (!ctx.usable(slot)) continue;
            var choice = line(Page.PRESETS, "scope", slot.item(), equipmentLabel(slot, ctx.equipment.get(slot)))
                    .hint(tr("scope_hint")).check(s.selected.contains(slot));
            if (slot == Gear.TOOL) choice.value(switchForm(capture(List.of(slot), true).get(slot)));
            choice.add();
        }
    }

    /** Phases travel as text on the clipboard; no item changes hands. */
    private void share() {
        line(Page.SHARE, "share", Items.BOOK, tr("all_export"))
                .click(r -> PhaseExchange.export(s, profile.presets, true)).add();
        line(Page.SHARE, "share", Items.WRITABLE_BOOK, tr("custom_export"))
                .click(Input.NAME, r -> !customTargets().isEmpty() && PhaseExchange.export(s, List.of(new Preset(
                        r.input().isBlank() || r.input().length() > 32 ? "Custom" : r.input().strip(), s.gear,
                        customTargets())), false)).add();
        line(Page.SHARE, "share", Items.PAPER, tr("import")).hint(tr("paste_hint"))
                .click(Input.PASTE, r -> PhaseExchange.preview(s, r.input())).add();
        if (s.preview != null) {
            var preview = s.preview;
            for (var preset : preview.phases()) {
                boolean conflict = profile.presets.stream().anyMatch(p -> p.name().equals(preset.name()));
                boolean overwrite = preview.overwritePhases().contains(preset.name());
                var title = Component.literal(preset.name());
                if (conflict) title.append(" · ").append(tr(overwrite ? "import_overwrite" : "import_conflict"));
                var line = line(Page.SHARE, "incoming", Items.MAP, title)
                        .hint(PhaseExchange.details(ctx, preset, conflict, overwrite))
                        .state(conflict && !overwrite ? -1 : overwrite ? 1 : 0);
                if (conflict) line.toggle(overwrite, r -> {
                    s.preview = preview.toggleOverwritePhase(preset.name());
                    return true;
                });
                line.button("rename", Input.NAME, r -> {
                    var revised = preview.revise(preset, r.input().strip());
                    if (revised == preview) return false;
                    s.preview = revised;
                    return true;
                }).button("remove", r -> (s.preview = preview.revise(preset, null)) != preview).add();
            }
            for (var group : preview.groups().entrySet()) {
                String groupName = group.getKey();
                var existing = profile.groups.get(groupName);
                boolean conflict = existing != null && !existing.equals(group.getValue());
                if (!conflict) continue;
                boolean overwrite = preview.overwriteGroups().contains(groupName);
                var title = tr("group_conflict", groupName).copy()
                        .append(" · ").append(tr(overwrite ? "import_overwrite" : "import_conflict"));
                var hint = tr(overwrite ? "revise_overwrite_on" : "revise_conflict").copy()
                        .append("\n").append(Component.literal(String.join(", ", group.getValue())));
                line(Page.SHARE, "incoming", Items.REDSTONE_TORCH, title).hint(hint).state(overwrite ? 1 : -1)
                        .toggle(overwrite, r -> {
                            s.preview = preview.toggleOverwriteGroup(groupName);
                            return true;
                        })
                        .button("rename", Input.NAME, r -> {
                            var revised = preview.reviseGroup(groupName, r.input().strip());
                            if (revised == preview) return false;
                            s.preview = revised;
                            return true;
                        })
                        .button("remove", r -> (s.preview = preview.reviseGroup(groupName, null)) != preview).add();
            }
            line(Page.SHARE, "incoming", Items.LIME_DYE, tr("confirm_import")).hint(tr("changes")).click(r -> {
                if (!preview.merge(profile)) {
                    s.status = tr("conflict");
                    return false;
                }
                s.preview = null;
                return true;
            }).button("discard", r -> { s.preview = null; return true; }).add();
        }
    }

    private List<Preset> selectedPresets() {
        return s.selectedOrderPresets();
    }

    private void switchBank(UUID id) {
        PhaseOrders.cancelSession(s);
        s.owner = id;
        s.orderPresets.clear();
        s.orderCustom = false;
        s.excluded.clear();
        s.includedGear.clear();
        s.preview = null;
        s.expandedGemType = "";
    }

    private void banks() {
        var store = PhaseStorage.get(s.player);
        var reachable = new LinkedHashSet<UUID>();
        reachable.add(s.player.getUUID());
        for (var stack : ctx.equipment.values()) {
            var link = stack.get(ModDataComponents.PHASE_OWNER);
            if (link != null && store.access(s.player, link, true) != null) reachable.add(link);
        }
        for (var id : reachable) {
            var bank = store.access(s.player, id, true);
            if (bank == null) continue;
            line(Page.SHARE, "profiles", Items.BEACON, bankLabel(id, bank)).hint(tr("bank_hint"))
                    .state(id.equals(ctx.owner) ? 1 : 0)
                    .click(id.equals(ctx.owner) ? null : r -> { switchBank(id); return true; }).add();
        }
    }

    private void equipment() {
        var store = PhaseStorage.get(s.player);
        {
            // Originals stored before banks moved to workstations, or left behind by a deleted frequency.
            var sources = new LinkedHashSet<UUID>();
            sources.add(s.player.getUUID());
            // This workstation's own bank is left behind once its grid joins a frequency.
            if (s.station.phaseBankOrNull() != null) sources.add(s.station.phaseBankOrNull());
            for (var stack : ctx.equipment.values()) {
                var link = stack.get(ModDataComponents.PHASE_OWNER);
                var linked = link == null ? null : store.banks.get(link);
                if (linked != null && linked.frequency > 0 && linked.frequency(s.player.server) == null) sources.add(link);
            }
            for (var id : sources) {
                var source = store.banks.get(id);
                if (source == null || source == ctx.bank || source.originals.isEmpty() || !s.manages()) continue;
                int count = source.originals.stream().mapToInt(ItemStack::getCount).sum();
                long sourceRevision = source.revision;
                if (!ctx.bank.canAdopt(source.originals)) {
                    for (var original : source.originals) {
                        line(Page.EQUIPMENT, "bank", original.getItem(), tr("recover", source.ownerName, original.getHoverName()))
                                .hint(tr("adopt_full")).button("withdraw", request -> {
                                    if (source.revision != sourceRevision || !s.manages()) return false;
                                    int slot = source.originals.indexOf(original);
                                    return slot >= 0 && source.withdraw(s.player, slot);
                                }).add();
                    }
                    continue;
                }
                line(Page.EQUIPMENT, "bank", Items.CHEST_MINECART, tr("adopt", source.ownerName, count))
                        .hint(tr("adopt_hint")).button("adopt", r -> {
                            if (source.revision != sourceRevision || !ctx.bank.canAdopt(source.originals)) {
                                s.status = tr("adopt_full");
                                return false;
                            }
                            if (!s.confirm("adopt" + id, tr("adopt_confirm", count))) return false;
                            ctx.bank.adopt(source);
                            adopt(source.profile(s.player));
                            ctx.bank.revision++;
                            source.revision++;
                            return true;
                        }).add();
            }
        }
        Gear slot = s.gear;
        var stack = ctx.equipment.get(slot);
        if (stack != null && slot.hasCore(stack) && ctx.linked(slot)) projectedModules(Page.EQUIPMENT);
    }

    private void projectedModules(Page page) {
        var stack = ctx.equipment.get(s.gear);
        var projection = PhaseResolver.resolve(s.player.registryAccess(), s.gear, stack, profile.get(s.gear),
                ctx.bank.originals, ctx.books);
        var modules = new ArrayList<ItemStack>();
        if (s.gear.armor()) modules.addAll(projection.armor().modules());
        else modules.addAll(projection.gun().entries());
        for (var item : ctx.bank.originals) {
            if (item.is(ModItems.ENCHANTMENT_MODULE) || ModuleInventory.mythic(item)
                    || s.gear == Gear.TOOL && !TiangongModuleStorage.isSharedModule(item)
                    && TiangongModuleStorage.INSTANCE.maxInstallAmount(item) > 0) modules.add(item);
        }
        if (s.gear == Gear.GUN && !projection.gun().hasCharge()) {
            line(page, "projected", ModItems.RAILGUN_MODULE_CHARGE.get(), RailgunModuleStorage.missingChargeMessage(stack)).state(-1).add();
        } else if (modules.isEmpty()) line(page, "projected", Items.CHEST, tr("empty")).add();
        for (var item : modules) {
            line(page, "projected", item.getItem(), item.getHoverName().copy().append(" ×" + item.getCount()))
                    .hint(tr("equipment_phase_modules_hint")).state(1).add();
        }
    }

    double minimumA = ToolSettings.BASE_A;

    private void priorities() {
        var old = ctx.current(Gear.TOOL);
        var tool = old.tool();
        minimumA = PhaseResolver.minimumA(ctx);
        line(Page.MINING, "time", Items.CLOCK, tr("time", ToolSettings.formatA(Math.max(tool.a(), minimumA)), tool.b()))
                .check(minimumA == 0)
                .click(Input.TIME, r -> {
                    if (!old.equals(ctx.current(Gear.TOOL))) return false;
                    var next = tool.parseTime(r.input(), PhaseResolver.minimumA(ctx));
                    if (next == null) return false;
                    var target = Map.of(Gear.TOOL, old.tool(next));
                    var check = ctx.preview(target);
                    if (!check.valid()) s.status = check.detail();
                    return ctx.edit(target);
                }).add();
        for (boolean mining : List.of(true, false)) {
            var order = mining ? tool.mining() : tool.use();
            var all = new ArrayList<>(order);
            for (Form form : mining ? ToolSettings.MINING : ToolSettings.USE) if (!all.contains(form)) all.add(form);
            for (Form form : all) {
                boolean on = order.contains(form);
                var title = form.title().copy();
                if (on) title = Component.literal((order.indexOf(form) + 1) + " · ").append(title);
                var line = line(Page.FORMS, mining ? "mine" : "use", form.item(), title)
                        .check(on).click(r -> reorder(mining, form, 0, old));
                if (on) line.move(r -> r.position() != 0 && reorder(mining, form, r.position(), old));
                line.add();
            }
        }
    }

    private boolean reorder(boolean mining, Form form, int delta, Setup old) {
        var tool = old.tool();
        var list = new ArrayList<>(mining ? tool.mining() : tool.use());
        if (delta != 0) {
            if (!move(list, form, delta)) return false;
        } else if (!list.remove(form)) list.add(form);
        return ctx.edit(Map.of(Gear.TOOL, old.tool(new ToolSettings(tool.form(), mining ? list : tool.mining(),
                mining ? tool.use() : list, tool.a(), tool.b(), tool.enabled(), tool.minimum(),
                tool.unsupportedForm(), tool.melee()))));
    }

    private void forms() {
        var tool = ctx.current(Gear.TOOL);
        var stack = ctx.equipment.getOrDefault(Gear.TOOL, ItemStack.EMPTY);
        var active = stack.isEmpty() ? tool.tool().form() : Form.of(stack);
        for (Form form : Form.values()) {
            String key = "f:" + form.getSerializedName();
            var check = ctx.preview(Map.of(Gear.TOOL, Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(form))));
            shortcut(key, line(Page.FORMS, "form", form == Form.AUTO ? Gear.TOOL.item() : form.item(), form.title())
                    .hint(check.detail()).state(!check.valid() ? -1 : active == form ? 1 : 0)
                    .click(r -> ctx.form(form)));
        }
    }

    private void meleeBoost(Setup setup, boolean speed, int count) {
        if (count == 0) return;
        var settings = setup.tool().melee();
        var item = speed ? ModItems.RAILGUN_MODULE_ACCELERATION.get() : ModItems.RAILGUN_MODULE_COMPUTE.get();
        var key = speed ? HandheldModules.ACCELERATION : HandheldModules.COMPUTE;
        var member = new Switch(Gear.TOOL, key, item.getDescription(), speed ? settings.acceleration() : settings.compute());
        int maximum = count * (speed ? MeleeSettings.SPEED_PER_MODULE : MeleeSettings.DAMAGE_PER_MODULE);
        String limit = MeleeSettings.format(speed, maximum);
        var hint = tr("melee.adjust", count, limit, MeleeSettings.format(speed, 1));
        moduleHeader(member, item, hint);
        if (s.wheel || s.gear != Gear.TOOL) return;
        String option = speed ? "speed" : "damage";
        String selected = MeleeSettings.format(speed, settings.selected(speed, maximum));
        line(Page.MODULES, "modules", item, tr("melee." + option)).module(member.id(), option)
                .value(Component.literal("+" + selected + " / " + limit)).hint(hint).click(Input.NUMBER, request -> {
                    if (!setup.equals(ctx.current(Gear.TOOL))) return false;
                    var changed = settings.adjust(speed, maximum, request.input().strip(), request.position());
                    if (changed == null) {
                        s.status = hint;
                        return false;
                    }
                    return ctx.edit(Map.of(Gear.TOOL, setup.tool(setup.tool().withMelee(changed))));
                }).add();
    }

    private void handheldModules(Gear gear) {
        var setup = ctx.current(gear);
        var gun = setup.gun();
        var stack = ctx.equipment.get(gear);
        if (MagnetDrops.installed(stack)) {
            var magnet = ModItems.MAGNET_MODULE.get();
            boolean enabled = gun.magnetMode() != MagnetMode.OFF;
            var member = new Switch(gear, HandheldModules.MAGNET, magnet.getDescription(), enabled);
            moduleHeader(member, magnet, tr("magnet_hint"));
            if (!s.wheel && s.gear == gear) {
                var destination = HandheldModules.destination(setup);
                var next = destination == MagnetMode.NETWORK ? MagnetMode.INVENTORY : MagnetMode.NETWORK;
                line(Page.MODULES, "modules", magnet, tr("magnet.destination"))
                        .module(member.id(), "destination").value(tr("magnet." + destination.getSerializedName()))
                        .hint(tr("magnet_hint")).click(request -> ctx.edit(Map.of(gear,
                                HandheldModules.magnet(setup, enabled, next)))).add();
                line(Page.MODULES, "modules", magnet, tr("magnet.filters"))
                        .module(member.id(), "filters").hint(tr("magnet.filters_hint"))
                        .button(MagnetFilters.BUTTON, request -> MagnetDrops.editFilters(ctx.player, gear, stack, request)).add();
            }
        }
        boolean melee = gear == Gear.TOOL && Form.of(stack) != Form.RAILGUN;
        var modules = RailgunModuleStorage.effective(stack);
        if (melee) {
            meleeBoost(setup, false, modules.computeCount());
            meleeBoost(setup, true, modules.accelerationCount());
        }
        if (!melee && modules.hasEhvBeam()) {
            var beam = ModItems.RAILGUN_MODULE_EHV_BEAM.get();
            moduleHeader(new Switch(gear, HandheldModules.BEAM, beam.getDescription(), gun.ehvBeamEnabled()), beam, tr("beam_hint"));
        }
        if (modules.hasAnyExecution()) {
            boolean multi = modules.hasMultidimensionalExecution();
            var item = multi ? ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION.get() : ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.get();
            boolean enabled = gun.executionMode() != RailgunExecutionMode.OFF;
            var member = new Switch(gear, HandheldModules.EXECUTION, item.getDescription(), enabled);
            var mode = HandheldModules.execution(setup);
            var selected = multi ? mode.forMultidimensional() : mode;
            var current = enabled ? selected : RailgunExecutionMode.OFF;
            Component hint = melee ? tr("melee.execution", multi ? "∞" : MeleeSettings.OVERLOAD_BASE_DAMAGE).copy().append("\n")
                    .append(tr(multi ? "melee.multi" : "melee.overload"))
                    : Component.translatable(current.tooltipKey(gun.chargedSplash()));
            moduleHeader(member, item, hint);
            if (!s.wheel && s.gear == gear) {
                if (melee && !multi && RailgunEnergyBuffer.capacity(stack) < RailgunEnergyRules.overloadExecutionCostFe()) {
                    line(Page.MODULES, "modules", ModItems.ENERGY_MODULE_T1.get(), tr("melee.power"))
                            .module(member.id(), "power").hint(hint).state(-1).add();
                }
                var choices = multi ? List.of(RailgunExecutionMode.NORMAL, RailgunExecutionMode.FORCED)
                        : List.of(RailgunExecutionMode.PERCENTAGE, RailgunExecutionMode.NORMAL, RailgunExecutionMode.FORCED);
                line(Page.MODULES, "modules", item, Component.translatable("ae2lt.railgun.config.overload_execution_mode"))
                        .module(member.id(), "mode").value(Component.translatable(selected.translationKey()))
                        .hint(melee ? hint : Component.translatable(selected.tooltipKey(gun.chargedSplash()))).click(request -> {
                            int index = choices.indexOf(selected) + (request.position() < 0 ? -1 : 1);
                            var next = choices.get(Math.floorMod(index, choices.size()));
                            return ctx.edit(Map.of(gear, HandheldModules.execution(setup, enabled, next)));
                        }).add();
            }
        }
        if (melee || s.wheel || s.gear != gear) return;
        gun("sound", gun.soundEnabled(), gun.withSound(!gun.soundEnabled()));
        gun("chain", gun.chainDamage(), gun.withChainDamage(!gun.chainDamage()));
        gun("splash", gun.chargedSplash(), gun.withChargedSplash(!gun.chargedSplash()));
        gun("pvp", gun.pvp(), gun.withPvp(!gun.pvp()));
        if (com.moakiee.ae2lt.config.AE2LTCommonConfig.railgunTerrainDestructionEnabled()) {
            gun("terrain", gun.terrainDestruction(), gun.withTerrain(!gun.terrainDestruction()));
        } else {
            line(Page.MODULES, "gun", Gear.GUN.item(), tr("summary.terrain")).hint(tr("terrain_disabled"))
                    .check(false).state(-1).add();
        }
    }

    private void gun(String name, boolean on, RailgunSettings next) {
        var line = line(Page.MODULES, "gun", Gear.GUN.item(), tr("summary." + name));
        switch (name) {
            case "chain" -> line.hint(Component.translatable("ae2lt.railgun.config.chain_damage.tooltip"));
            case "splash" -> line.hint(Component.translatable("ae2lt.railgun.config.charged_splash.tooltip"));
        }
        line.check(on).state(on ? 1 : 0).click(r -> setGun(next)).add();
    }

    private boolean setGun(RailgunSettings next) {
        var old = ctx.current(s.gear);
        return ctx.usable(s.gear) && ctx.edit(Map.of(s.gear, new Setup(old.tool(), old.modules(), old.options(), next)));
    }

    /** A switch that can join groups and the wheel. Its row goes on {@code page} for the selected gear. */
    void effect(Switch member, Line line) {
        var key = "s:" + member.id();
        switches.put(member.id(), member);
        if (line.moduleId.isEmpty()) line.module("", member.id());
        var row = line.check(member.on()).state(member.on() ? 1 : line.state)
                .button(groupButton(member)).button(pin(key)).row();
        shortcuts.put(key, row);
        if (!s.wheel && s.gear == member.gear()) rows.add(row);
    }

    private void moduleHeader(Switch member, Item item, Component hint) {
        var header = line(Page.MODULES, "modules", item, member.name())
                .module(member.id(), "").hint(hint).click(request -> {
                    var toggle = ctx.toggle(List.of(member.id()), switches);
                    return toggle.possible() && ctx.edit(toggle.changes());
                });
        effect(member, header);
    }

    private void armorModule(Gear gear, ItemStack stack, CelestweaveArmorState.InstalledSubmodule installed) {
        var sub = installed.submodule();
        String family = PhaseProjection.family(sub.id());
        var member = new Switch(gear, "@" + family, sub.name(), CelestweaveArmorState.isSubmoduleEnabled(stack, sub));
        if (switches.containsKey(member.id())) return;
        moduleHeader(member, installed.stack().getItem(), sub.description());
        if (s.wheel || gear != s.gear) return;
        var configs = sub.getConfigs(stack);
        for (var option : sub.getConfigUI(stack)) {
            if (!option.editable() || option.kind() == CelestweaveArmorSubmoduleOptionUi.Kind.READ_ONLY) continue;
            var config = configs.stream().filter(entry -> entry.key().equals(option.key())).findFirst().orElse(null);
            if (config == null || !config.editable()) continue;
            var child = line(Page.MODULES, "modules", installed.stack().getItem(), option.label())
                    .module(member.id(), option.key()).value(option.value()).click(request -> {
                        var next = request.position() < 0 ? config.previousValue() : config.nextValue();
                        if (next == null) return false;
                        var changed = withOption(ctx.current(gear), family + "/" + config.key(), next.toString());
                        return ctx.edit(Map.of(gear, changed));
                    });
            if (option.hint() != null) child.hint(option.hint());
            if (option.kind() == CelestweaveArmorSubmoduleOptionUi.Kind.BOOLEAN)
                child.check(ByteTag.valueOf(true).equals(config.value()));
            child.add();
        }
    }

    static Setup withOption(Setup setup, String option, String value) {
        var options = new LinkedHashMap<>(setup.options());
        options.keySet().removeIf(key -> PhaseProjection.option(key).equals(option));
        options.put(option, value);
        return new Setup(setup.tool(), setup.modules(), options, setup.gun());
    }

    private String enchantmentSource(Gear gear) {
        return ctx.equipment.get(gear).has(ModDataComponents.PHASE_OWNER) ? "shared" : "local";
    }

    private void effects() {
        for (var gear : Gear.values()) {
            var setup = ctx.current(gear);
            var stack = ctx.equipment.getOrDefault(gear, ItemStack.EMPTY);
            if (ctx.usable(gear)) {
                var available = ctx.books(gear);
                var local = stack.has(ModDataComponents.PHASE_OWNER) ? ItemEnchantments.EMPTY
                        : stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
                for (var e : local.entrySet()) {
                    if (available.getLevel(e.getKey()) > 0) continue;
                    String id = "!" + PhaseEnchantments.key(e.getKey());
                    var toggle = new Switch(gear, id, Enchantment.getFullname(e.getKey(), e.getIntValue()),
                            !setup.tool().enabled().contains(id));
                    switches.put(toggle.id(), toggle);
                }
                for (var e : available.entrySet()) {
                    String id = PhaseEnchantments.key(e.getKey());
                    int legacy = local.getLevel(e.getKey());
                    var name = Enchantment.getFullname(e.getKey(), Math.max(legacy, e.getIntValue()));
                    var toggle = new Switch(gear, id, name, setup.tool().enabled().contains(id)
                            || legacy > 0 && !setup.tool().enabled().contains("!" + id));
                    switches.put(toggle.id(), toggle);
                }
            }
            if (!gear.armor() || !ctx.usable(gear)) continue;
            for (var installed : CelestweaveArmorState.collectInstalledSubmoduleEntries(stack, s.player.registryAccess()))
                armorModule(gear, stack, installed);
        }
        var enchantRows = new ArrayList<Row>();
        var enchantOrder = new ArrayList<Boolean[]>();
        for (var member : List.copyOf(switches.values())) {
            if (member.key().startsWith("affix/") || member.key().startsWith("@")) continue;
            var toggle = ctx.toggle(List.of(member.id()), switches);
            var gear = member.gear();
            var index = PhaseEnchantments.index(ctx.books(gear));
            boolean local = member.key().startsWith("!");
            var localIndex = local ? PhaseEnchantments.index(ctx.equipment.get(gear).getOrDefault(
                    ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY)) : Map.<String, Holder<Enchantment>>of();
            Holder<Enchantment> enchantment = local ? localIndex.get(member.key().substring(1)) : index.get(member.key());
            boolean active = enchantment != null
                    && PhaseEnchantments.supports(gear, ctx.current(gear).tool().form(), enchantment);
            var hint = Component.empty();
            if (!local && enchantment != null) {
                hint.append(tr("max", enchantment.value().getMaxLevel()).copy().withStyle(STYLE_KEY));
                int nativeLevel = PhaseEnchantments.equipmentBook(ctx.equipment.get(gear)).getLevel(enchantment);
                if (nativeLevel > 0) hint.append("\n").append(tr("native_book_source", Enchantment.getFullname(enchantment, nativeLevel)));
            }
            if (active && !toggle.disabled().isEmpty()) {
                if (!local) hint.append("\n");
                hint.append(disabledNotice(toggle.disabled()));
            }
            var title = member.name().copy();
            if (!active || local && member.on() && !PhaseEnchantments.index(PhaseEnchantments.effective(
                    ctx.equipment.get(gear))).containsKey(member.key().substring(1))) title.append(" · ").append(tr("paused"));
            if (!active) {
                if (!s.wheel && gear == s.gear) {
                    enchantRows.add(line(Page.ENCHANT, enchantmentSource(gear), Items.ENCHANTED_BOOK, title)
                            .module("", member.id()).hint(hint).state(-1).row());
                    enchantOrder.add(new Boolean[]{false, false});
                }
                continue;
            }
            var builtLine = line(Page.ENCHANT, enchantmentSource(gear),
                    local ? ModItems.ENCHANTMENT_MODULE.get() : Items.ENCHANTED_BOOK, title)
                    .hint(hint).click(request -> {
                        if (!toggle.possible() || !ctx.edit(toggle.changes())) return false;
                        if (!toggle.disabled().isEmpty()) s.status = disabledNotice(toggle.disabled());
                        return true;
                    });
            if (!s.wheel && gear == s.gear) {
                var key = "s:" + member.id();
                switches.put(member.id(), member);
                var row = builtLine.module("", member.id()).check(member.on())
                        .state(!toggle.disabled().isEmpty() ? 2 : member.on() ? 1 : builtLine.state)
                        .button(groupButton(member)).button(pin(key)).row();
                shortcuts.put(key, row);
                enchantRows.add(row);
                enchantOrder.add(new Boolean[]{true, member.on()});
            } else {
                effect(member, builtLine);
            }
        }
        if (!enchantRows.isEmpty()) {
            var order = new ArrayList<Integer>();
            for (int i = 0; i < enchantRows.size(); i++) order.add(i);
            order.sort(Comparator.comparing((Integer i) -> !enchantOrder.get(i)[0])
                    .thenComparing(i -> !enchantOrder.get(i)[1])
                    .thenComparing(i -> enchantRows.get(i).title().getString()));
            for (int i : order) rows.add(enchantRows.get(i));
        }
        if (!s.wheel && ctx.usable(s.gear)) {
            var current = ctx.current(s.gear);
            var books = ctx.books(s.gear);
            var index = PhaseEnchantments.index(books);
            for (var id : current.tool().enabled()) {
                if (id.startsWith("!")) continue;
                int minimum = current.tool().minimum().getOrDefault(id, 1);
                if (index.containsKey(id) && books.getLevel(index.get(id)) >= minimum) continue;
                line(Page.ENCHANT, "unavailable", Items.BARRIER, PhaseEnchantments.label(s.player.registryAccess(), id, minimum))
                        .module("", s.gear + ":" + id).hint(tr("missing")).state(-1).button("remove", request -> {
                            var enabled = new ArrayList<>(current.tool().enabled());
                            enabled.remove(id);
                            return ctx.edit(Map.of(s.gear, current.tool(current.tool().withEffects(enabled))));
                        }).add();
            }
        }
        if (!s.wheel && ctx.usable(s.gear) && ctx.stock(s.gear).stream().anyMatch(item -> item.is(ModItems.ENCHANTMENT_MODULE))
                && rows.stream().noneMatch(row -> row.page() == Page.ENCHANT))
            line(Page.ENCHANT, enchantmentSource(s.gear), Items.ENCHANTED_BOOK, tr("no_books")).add();
    }

    private Button groupButton(Switch member) {
        int count = (int) profile.groups.values().stream().filter(ids -> ids.contains(member.id())).count();
        return new Button("group", s.action(request -> new PhaseGroups(member.id(), "", false).open(s)),
                Input.NONE, count, count > 0, false);
    }

    PhasePackets.GroupPanel groupPanel() {
        return s.groupEditor.panel(s, switches, this::describeMember);
    }

    private Component describeMember(String id) {
        int split = id.indexOf(':');
        if (split <= 0) return Component.literal(id);
        String gearName = id.substring(0, split);
        String key = id.substring(split + 1);
        Component prefix = Component.literal(gearName);
        Item target = Form.AUTO.item();
        for (Gear gear : Gear.values()) {
            if (gear.name().equals(gearName)) {
                if (gear != Gear.TOOL) target = gear.item();
                prefix = gear.item().getDescription();
                break;
            }
        }
        if (key.startsWith("@")) {
            var name = switch (key) {
                case HandheldModules.MAGNET -> ModItems.MAGNET_MODULE.get().getDescription();
                case HandheldModules.COMPUTE -> ModItems.RAILGUN_MODULE_COMPUTE.get().getDescription();
                case HandheldModules.ACCELERATION -> ModItems.RAILGUN_MODULE_ACCELERATION.get().getDescription();
                case HandheldModules.BEAM -> ModItems.RAILGUN_MODULE_EHV_BEAM.get().getDescription();
                case HandheldModules.EXECUTION -> tr("summary.execution");
                default -> Component.literal(key.substring(1));
            };
            return prefix.copy().append(" · ").append(name);
        }
        if (key.startsWith("affix/")) {
            return prefix.copy().append(" · ").append(ModItems.MYTHIC_MODULE != null
                    ? MythicIntegration.affixLabel(target, key, 1) : Component.literal(key.substring(6)));
        }
        String enchantId = key.startsWith("!") ? key.substring(1) : key;
        var enchant = PhaseEnchantments.lookup(s.player.registryAccess(), enchantId);
        return prefix.copy().append(" · ").append(enchant != null ? enchant.value().description() : Component.literal(enchantId));
    }

    private static Component disabledNotice(List<Component> effects) {
        var text = tr("disable").copy().withStyle(STYLE_WARN);
        for (int i = 0; i < effects.size(); i++) {
            if (i > 0) text.append(" · ");
            text.append(effects.get(i));
        }
        return text;
    }

    private void groups() {
        if (!s.wheel) line(Page.GROUPS, "groups", Items.WRITABLE_BOOK, tr("group.create"))
                .hint(tr("new_group")).click(request -> new PhaseGroups("", "", false).open(s)).add();
        for (var entry : profile.groups.entrySet()) {
            var ids = entry.getValue();
            var toggle = ctx.toggle(ids, switches);
            String name = entry.getKey();
            String key = "g:" + name;
            boolean all = toggle.on() == ids.size();
            var hint = Component.empty();
            if (toggle.possible()) {
                hint.append(tr(all ? "turn_off" : "turn_on").copy().withStyle(STYLE_GEAR));
                if (!toggle.disabled().isEmpty()) hint.append("\n").append(disabledNotice(toggle.disabled()));
            } else {
                hint.append(tr("group_unavailable").copy().withStyle(STYLE_WARN));
            }
            var members = new LinkedHashMap<Gear, List<Component>>();
            for (var id : ids) {
                var member = switches.get(id);
                if (member == null) hint.append("\n").append(describeMember(id).copy().withStyle(STYLE_WARN));
                else members.computeIfAbsent(member.gear(), ignored -> new ArrayList<>()).add(member.name());
            }
            members.forEach((gear, names) -> appendJoinedRow(hint, gear.item().getDescription(), names, STYLE_VALUE));
            var line = line(Page.GROUPS, "groups", Items.REDSTONE_TORCH,
                    Component.literal(name + "  " + toggle.on() + "/" + ids.size())).hint(hint)
                    .state(!toggle.possible() ? -1 : all ? 1 : 0)
                    .click(r -> toggle.possible() && ctx.edit(toggle.changes()))
                    .button("edit_group", request -> new PhaseGroups("", name, false).open(s))
                    .menu("copy", 0, request -> new PhaseGroups("", name, true).open(s));
            line.buttons.add(new Button("delete", s.action(r -> {
                if (!s.confirm(key, tr("confirm_delete", name))) return false;
                profile.groups.remove(name);
                profile.wheel.remove(key);
                return true;
            }), Input.NONE, 0, false, true));
            shortcut(key, line);
        }
        if (profile.groups.isEmpty() && !s.wheel)
            line(Page.GROUPS, "groups", Items.REDSTONE_TORCH, tr("no_groups")).hint(tr("new_group")).add();
    }

    private Map<Gear, Setup> capture(Iterable<Gear> scope, boolean custom) {
        var targets = new LinkedHashMap<Gear, Setup>();
        for (Gear gear : scope) {
            if (!ctx.usable(gear)) return Map.of();
            var current = ctx.current(gear);
            var setup = custom && !ctx.selected(gear).isEmpty() ? ctx.custom(gear)
                    : PhaseResolver.snapshot(s.player.registryAccess(), gear, ctx.equipment.get(gear), current);
            targets.put(gear, setup);
        }
        return targets;
    }

    private boolean saveCustom(Request request) {
        var icons = List.copyOf(ctx.equipment.keySet());
        var available = icons.stream().filter(ctx::usable).toList();
        int options = request.position();
        int icon = (options & 255) - 1;
        if (icon < 0 || icon >= icons.size() || (options & 512) != 0 || (options >>> (10 + available.size())) != 0) return false;
        var scope = java.util.EnumSet.noneOf(Gear.class);
        for (int index = 0; index < available.size(); index++) {
            if ((options & (1 << (index + 10))) != 0) scope.add(available.get(index));
        }
        var targets = capture(scope, true);
        String name = request.input().strip();
        if (!saveSnapshot(profile, name, icons.get(icon), targets, (options & 256) != 0)) {
            s.status = tr("conflict");
            return false;
        }
        s.selected.clear();
        s.selected.addAll(scope);
        s.status = tr("saved_name", name);
        return true;
    }

    static boolean saveSnapshot(PhaseProfile profile, String name, Gear icon, Map<Gear, Setup> targets, boolean includeForm) {
        boolean tool = targets.containsKey(Gear.TOOL);
        var preset = new Preset(name, icon, targets, tool ? includeForm : profile.saveForm);
        if (!profile.save(preset, -1, false)) return false;
        if (tool) profile.saveForm = includeForm;
        profile.custom.putAll(targets);
        return true;
    }

    private static final Style STYLE_OK = Style.EMPTY.withColor(0x6EF0B4);
    private static final Style STYLE_WARN = Style.EMPTY.withColor(0xFFD0C8);
    private static final Style STYLE_GEAR = Style.EMPTY.withColor(0xA8E2FF);
    private static final Style STYLE_KEY = Style.EMPTY.withColor(0xCED6EB);
    private static final Style STYLE_VALUE = Style.EMPTY.withColor(0xFFFFFF);
    private static final Style STYLE_ON = Style.EMPTY.withColor(0x8CF5C4);
    private static final Style STYLE_MUTED = Style.EMPTY.withColor(0xC0C8DE);

    private static Component switchForm(Setup setup) {
        var tool = setup.tool();
        return tool.hasUnsupportedForm() ? tr("unsupported_form", tool.unsupportedForm())
                : tr("b.toggle_form_off", tool.form() == Form.AUTO ? tr("form_auto") : tool.form().title());
    }

    private Component previewIssues(Map<Gear, Setup> targets, PhaseActions.Preview check) {
        var books = new LinkedHashSet<Component>();
        for (var gear : check.allowed().keySet()) {
            var available = ctx.books(gear);
            var index = PhaseEnchantments.index(available);
            var tool = targets.get(gear).tool();
            for (var key : tool.enabled()) {
                if (key.startsWith("!")) continue;
                int level = tool.minimum().getOrDefault(key, 1);
                if (!index.containsKey(key) || available.getLevel(index.get(key)) < level)
                    books.add(PhaseEnchantments.label(s.player.registryAccess(), key, level));
            }
        }
        var result = Component.empty();
        for (var issue : check.missing()) {
            if (!result.getSiblings().isEmpty()) result.append("\n");
            result.append("× ").append(books.contains(issue) ? tr("preview_book", issue) : issue);
        }
        return result.withStyle(STYLE_WARN);
    }

    private Component summary(Map<Gear, Setup> targets, boolean includeForm, PhaseActions.Preview check) {
        var result = Component.empty();
        if (!check.valid()) {
            result.append(previewIssues(targets, check));
            result.append("\n").append(tr(check.allowed().isEmpty() ? "no_target_gear" : "force_hint").copy().withStyle(STYLE_MUTED));
        } else {
            result.append(Component.literal("✓ ").append(tr("complete")).withStyle(STYLE_OK));
        }
        for (var gear : Gear.values()) {
            var setup = targets.get(gear);
            if (setup == null) continue;
            var tool = setup.tool();
            result.append("\n\n").append(Component.literal("▸ ").append(gear.item().getDescription()).withStyle(STYLE_GEAR));
            if (gear == Gear.TOOL) {
                appendRow(result, tr("save_form"), (includeForm ? switchForm(setup) : tr("b.toggle_form_on"))
                        .copy().withStyle(STYLE_VALUE));
                appendRow(result, tr("summary.mining"),
                        Component.literal("a=" + ToolSettings.formatA(tool.a()) + ", b=" + tool.b()).withStyle(STYLE_VALUE));
                if (!tool.melee().equals(MeleeSettings.DEFAULT)) {
                    var melee = tool.melee();
                    appendRow(result, tr("melee.damage"), melee.compute() ? Component.literal("+" + melee.damage()) : tr("module_off"));
                    appendRow(result, tr("melee.speed"), melee.acceleration()
                            ? Component.literal("+" + MeleeSettings.format(true, melee.speedTenths())) : tr("module_off"));
                }
            }
            var enchants = new ArrayList<Component>();
            for (String id : tool.enabled()) {
                if (id.startsWith("!")) continue;
                enchants.add(PhaseEnchantments.label(s.player.registryAccess(), id,
                        tool.minimum().getOrDefault(id, 1)));
            }
            if (!enchants.isEmpty()) appendJoinedRow(result, tr("summary.enchant"), enchants, STYLE_VALUE);
            if (gear == Gear.GUN || gear == Gear.TOOL && tool.form() == Form.RAILGUN) {
                var gun = setup.gun();
                appendRow(result, tr("summary.execution"),
                        Component.translatable(gun.executionMode().translationKey()).withStyle(STYLE_VALUE));
                var enabled = new ArrayList<Component>();
                if (gun.soundEnabled()) enabled.add(tr("summary.sound"));
                if (gun.chainDamage()) enabled.add(tr("summary.chain"));
                if (gun.chargedSplash()) enabled.add(tr("summary.splash"));
                if (gun.ehvBeamEnabled()) enabled.add(tr("summary.beam"));
                if (gun.pvp()) enabled.add(tr("summary.pvp"));
                if (gun.terrainDestruction()) enabled.add(tr("summary.terrain"));
                if (enabled.isEmpty()) appendRow(result, tr("summary.enabled"), tr("summary.none").copy().withStyle(STYLE_MUTED));
                else appendJoinedRow(result, tr("summary.enabled"), enabled, STYLE_ON);
            }
            var armorOn = new ArrayList<Component>();
            var gems = new ArrayList<Component>();
            var affixes = new ArrayList<Component>();
            var others = new ArrayList<Map.Entry<Component, Component>>();
            for (var entry : setup.options().entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue();
                if (key.equals(HandheldModules.DESTINATION) || key.equals(HandheldModules.MODE)
                        || PhaseProjection.pausedOption(key)) continue;
                if (ModuleInventory.mythicOption(key)) {
                    var label = ModItems.MYTHIC_MODULE != null
                            ? MythicIntegration.optionSummary(gear, setup.tool(), key, value)
                            : key.startsWith("mythic_") ? null : Component.literal(key + " " + value);
                    if (label == null) continue;
                    if (key.startsWith("gem/")) gems.add(label);
                    else if (key.startsWith("affix/")) affixes.add(label);
                    else others.add(Map.entry(Component.literal(key), label));
                    continue;
                }
                if (gear.armor()) {
                    var stack = ctx.equipment.get(gear);
                    if (stack != null) {
                        boolean matched = false;
                        for (var sub : CelestweaveArmorState.collectSubmodules(stack, s.player.registryAccess())) {
                            var family = PhaseProjection.family(sub.id());
                            var normalized = PhaseProjection.option(key);
                            if (normalized.equals(family)) {
                                if (Boolean.parseBoolean(value)) armorOn.add(sub.name());
                                matched = true;
                                break;
                            }
                            for (var config : sub.getConfigs(stack)) {
                                if (!normalized.equals(family + "/" + config.key())) continue;
                                for (var choice : config.choices()) {
                                    if (choice.value().toString().equals(value)) {
                                        others.add(Map.entry(config.label(), choice.label()));
                                        matched = true;
                                        break;
                                    }
                                }
                                if (matched) break;
                            }
                            if (matched) break;
                        }
                        if (matched) continue;
                    }
                }
                others.add(Map.entry(Component.literal(key), Component.literal(value)));
            }
            if (!armorOn.isEmpty()) appendJoinedRow(result, tr("summary.enabled"), armorOn, STYLE_ON);
            if (!gems.isEmpty()) appendJoinedRow(result, tr("summary.gems"), gems, STYLE_VALUE);
            if (!affixes.isEmpty()) appendJoinedRow(result, tr("summary.affixes"), affixes, STYLE_VALUE);
            for (var other : others) appendRow(result, other.getKey(), other.getValue().copy().withStyle(STYLE_VALUE));
        }
        return result;
    }

    private static void appendRow(MutableComponent result, Component key, Component value) {
        result.append("\n  ").append(key.copy().withStyle(STYLE_KEY)).append("  ").append(value);
    }

    private static void appendJoinedRow(MutableComponent result, Component key, List<Component> items, Style valueStyle) {
        var joined = Component.empty();
        for (int index = 0; index < items.size(); index++) {
            if (index > 0) joined.append(Component.literal(" · ").withStyle(STYLE_MUTED));
            joined.append(items.get(index).copy().withStyle(valueStyle));
        }
        appendRow(result, key, joined);
    }

    Map<Gear, Setup> customTargets() {
        return ctx.equippedTargets(true);
    }

    private void presets() {
        if (!s.wheel) {
            line(Page.PRESETS, "save", Items.WRITABLE_BOOK, tr("save", profile.presets.size(), PhaseProfile.LIMIT))
                    .hint(tr("save_custom")).check(profile.saveForm).state(profile.presets.size() >= PhaseProfile.LIMIT ? -1 : 0)
                    .click(Input.NAME, this::saveCustom).add();
            var custom = customTargets();
            line(Page.PRESETS, "custom", Items.BOOK, tr("custom"))
                    .hint(custom.isEmpty() ? tr("custom_hint") : summary(custom, true, ctx.preview(custom)))
                    .state(ctx.selected(s.gear).isEmpty() ? 1 : 0).click(request -> ctx.apply("", custom, request.shift())).add();
        }
        for (var preset : profile.presets) {
            String key = "p:" + preset.name();
            var check = ctx.preview(preset);
            var hint = s.wheel ? check.detail() : summary(ctx.targets(preset), preset.includeForm(), check);
            var line = line(Page.PRESETS, "saved", preset.icon().item(), Component.literal(preset.name())).hint(hint)
                    .state(!check.valid() ? -1 : ctx.selected(s.gear).equals(preset.name()) ? 1 : 0)
                    .click(request -> {
                        boolean ok = ctx.apply(preset, request.shift());
                        if (!ok && !request.shift()) {
                            s.status = check.allowed().isEmpty() ? tr("no_target_gear") : tr("force_hint");
                        }
                        return ok;
                    });
            if (!check.valid() && !check.allowed().isEmpty())
                line.button("force", r -> ctx.apply(preset, true));
            int manage = s.action(r -> manage(preset, r));
            // The number is what manage() switches on; deleting stays last in the menu.
            String[] names = {"rename", "copy", "icon", "up", "down", "overwrite", "share"};
            int[] numbers = {1, 2, 3, 4, 5, 6, 8};
            for (int i = 0; i < names.length; i++) {
                line.buttons.add(new Button(names[i], manage, i < 2 ? Input.NAME : Input.NONE, numbers[i], false, true));
            }
            if (preset.targets().containsKey(Gear.TOOL)) {
                line.value(switchForm(preset.targets().get(Gear.TOOL)));
                line.buttons.add(new Button(preset.includeForm() ? "toggle_form_on" : "toggle_form_off",
                        manage, Input.NONE, 9, false, true));
            }
            line.buttons.add(new Button("delete", manage, Input.NONE, 7, false, true));
            shortcut(key, line);
        }
        // Below the saved phases, so a long list of equipment does not push them out of sight.
        if (!s.wheel) scope();
    }

    private boolean manage(Preset preset, Request request) {
        int index = profile.presets.indexOf(preset);
        if (index < 0) return false;
        String name = request.input().strip();
        return switch (request.position()) {
            case 1 -> {
                boolean ok = profile.save(new Preset(name, preset.icon(), preset.targets(), preset.includeForm()), index, false);
                if (ok) ctx.renameSelection(preset.name(), name);
                else s.status = tr("conflict");
                yield ok;
            }
            case 2 -> {
                boolean ok = profile.save(new Preset(name, preset.icon(), preset.targets(), preset.includeForm()), -1, false);
                if (!ok) s.status = tr("conflict");
                yield ok;
            }
            case 3 -> {
                var values = Gear.values();
                var next = values[(preset.icon().ordinal() + 1) % values.length];
                boolean ok = profile.save(new Preset(preset.name(), next, preset.targets(), preset.includeForm()), index, false);
                if (ok) s.status = tr("icon_changed", next.item().getDescription());
                yield ok;
            }
            case 4 -> move(profile.presets, preset, -1);
            case 5 -> move(profile.presets, preset, 1);
            case 6 -> {
                var targets = capture(preset.targets().keySet(), false);
                if (targets.isEmpty()) {
                    var missing = Component.empty();
                    for (var gear : preset.targets().keySet()) {
                        if (ctx.usable(gear)) continue;
                        if (!missing.getString().isEmpty()) missing.append(" · ");
                        missing.append(gear.item().getDescription());
                    }
                    s.status = tr("no_gear", missing);
                    yield false;
                }
                var diffPreview = tr("confirm_overwrite", preset.name()).copy();
                PhaseExchange.appendTargetDiff(diffPreview, preset.targets(), targets, true);
                if (!s.confirm("overwrite" + index, diffPreview)) yield false;
                if (!profile.save(new Preset(preset.name(), preset.icon(), targets, preset.includeForm()), index, true)) yield false;
                ctx.selectHandhelds(targets, preset.name());
                profile.current.putAll(targets);
                yield true;
            }
            case 7 -> {
                if (!s.confirm("delete" + index, tr("confirm_delete", preset.name()))) yield false;
                profile.delete(index);
                ctx.renameSelection(preset.name(), "");
                yield true;
            }
            case 8 -> PhaseExchange.export(s, List.of(preset), false);
            case 9 -> {
                if (!preset.targets().containsKey(Gear.TOOL)) yield false;
                boolean next = !preset.includeForm();
                boolean ok = profile.save(new Preset(preset.name(), preset.icon(), preset.targets(), next), index, false);
                if (ok) s.status = next ? switchForm(preset.targets().get(Gear.TOOL)) : tr("b.toggle_form_on");
                yield ok;
            }
            default -> false;
        };
    }
}
