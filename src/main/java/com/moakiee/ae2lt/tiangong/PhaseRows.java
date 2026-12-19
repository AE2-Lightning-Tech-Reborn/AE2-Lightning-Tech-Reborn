package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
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
            return new Row(page, section, icon, title, hint, state, check, click, toggle, move, List.copyOf(buttons));
        }

        void add() { rows.add(row()); }
    }

    Line line(Page page, String section, Item icon, Component title) {
        return new Line(page, section, icon, title);
    }

    /** A workstation offers what moves items; everything else is set up from the equipment itself. */
    List<Row> build() {
        if (s.station != null) {
            equipment();
            storage();
            if (ModItems.MYTHIC_MODULE != null) MythicIntegration.rows(s, this);
            orders();
            return rows;
        }
        if (!s.wheel) {
            priorities();
            modules();
        }
        if (ModItems.MYTHIC_MODULE != null) MythicIntegration.rows(s, this);
        forms();
        effects();
        presets();
        if (!s.wheel) {
            share();
            banks();
        }
        groups();
        if (s.wheel) rows.clear();
        for (String key : profile.wheel) {
            var row = shortcuts.get(key);
            var line = row == null
                    ? line(Page.WHEEL, "wheel", Items.BARRIER, Component.literal(key)).hint(tr("missing")).state(-1)
                    : line(Page.WHEEL, "wheel", row.icon(), row.title()).hint(row.hint()).state(row.state());
            if (row != null) line.click = row.click();
            line.move(r -> move(profile.wheel, key, r.position()))
                    .button("unpin", r -> profile.wheel.remove(key)).add();
        }
        if (!s.wheel && profile.wheel.isEmpty())
            line(Page.WHEEL, "wheel", Items.COMPASS, tr("wheel_empty")).hint(tr("wheel_empty_hint")).add();
        return rows;
    }

    /** The equipment strip above every page. */
    List<Slot> gear() {
        var result = new ArrayList<Slot>();
        if (s.wheel) return result;
        for (Gear slot : Gear.values()) {
            var stack = ctx.equipment.get(slot);
            int state = stack == null ? -1 : ctx.linked(slot) ? 1 : 0;
            result.add(new Slot(slot.item(), slot.item().getDescription().copy().append(" · ").append(tr(status(slot))),
                    state, slot == s.gear, s.action(r -> { s.gear = slot; return true; })));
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

    private String status(Gear slot) {
        var stack = ctx.equipment.get(slot);
        return stack == null ? "absent" : ctx.linked(slot) ? "linked"
                : stack.has(ModDataComponents.PHASE_OWNER) ? "other" : "unlinked";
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
        return new Button("pin", s.action(r -> {
            if (profile.wheel.remove(key)) return true;
            return profile.wheel.size() < 128 && profile.wheel.add(key);
        }), Input.NONE, 0, profile.wheel.contains(key), false);
    }

    private void shortcut(String key, Line line) {
        var row = line.button(pin(key)).row();
        shortcuts.put(key, row);
        if (!s.wheel) rows.add(row);
    }

    private void orders() {
        var selected = selectedPresets();
        if (!selected.isEmpty()) {
            var demand = PhaseOrders.demand(ctx, selected);
            line(Page.ORDERS, "order", Items.CRAFTING_TABLE, tr("order")).hint(tr("order_hint"))
                    .click(r -> PhaseOrders.order(s, selected)).button("refresh", r -> {
                        PhaseOrders.pruneSubmitted();
                        return true;
                    }).add();
            for (var entry : demand.items().entrySet()) {
                var item = entry.getKey();
                var status = PhaseOrders.line(s, selected, item, entry.getValue(), false);
                line(Page.ORDERS, "order", item, item.getDescription().copy().append(" · ").append(tr(status.status())))
                        .hint(tr("counts", status.required(), status.installed(), status.available(), status.pending(), status.amount()))
                        .state(status.amount() == 0 ? 1 : status.status().equals("ready") ? 0 : -1)
                        .check(!s.excluded.contains(item))
                        .click(r -> { if (!s.excluded.remove(item)) s.excluded.add(item); return true; }).add();
            }
            for (var entry : demand.missingGear().entrySet()) {
                var item = entry.getKey();
                var status = PhaseOrders.line(s, selected, item, entry.getValue(), true);
                boolean checked = s.includedGear.contains(item);
                line(Page.ORDERS, "order", item, tr("gear_body").copy().append(" · ").append(item.getDescription())
                        .append(" · ").append(tr(status.status())))
                        .hint(tr("gear_order_hint").copy().append("\n").append(tr("counts", status.required(),
                                status.installed(), status.available(), status.pending(), status.amount())))
                        .state(status.amount() == 0 ? 1 : checked && status.status().equals("ready") ? 0 : -1)
                        .check(checked)
                        .click(r -> { if (!s.includedGear.remove(item)) s.includedGear.add(item); return true; }).add();
            }
            for (String missing : demand.manual())
                line(Page.ORDERS, "order", Items.BARRIER, Component.literal(missing)).hint(tr("manual")).state(-1).add();
        }
        if (!profile.custom.isEmpty())
            line(Page.ORDERS, "pick", Items.BOOK, tr("custom")).hint(tr("select_custom_hint")).check(s.orderCustom)
                    .click(r -> { s.orderCustom = !s.orderCustom; return true; }).add();
        for (var preset : profile.presets) {
            String name = preset.name();
            line(Page.ORDERS, "pick", preset.icon().item(), Component.literal(name)).hint(tr("select_hint"))
                    .check(s.orderPresets.contains(name))
                    .click(r -> { if (!s.orderPresets.remove(name)) s.orderPresets.add(name); return true; }).add();
        }
        if (profile.presets.isEmpty())
            line(Page.ORDERS, "pick", Items.BOOK, tr("no_presets")).hint(tr("order_presets_hint")).add();
    }

    /** Which equipment a saved phase covers. */
    private void scope() {
        for (Gear slot : Gear.values()) {
            var stack = ctx.equipment.get(slot);
            line(Page.PRESETS, "scope", slot.item(),
                    slot.item().getDescription().copy().append(" · ").append(tr(status(slot))))
                    .hint(tr("scope_hint")).state(stack == null ? -1 : 0)
                    .toggle(s.selected.contains(slot), r -> { if (!s.selected.remove(slot)) s.selected.add(slot); return true; })
                    .add();
        }
    }

    /** Phases travel as text on the clipboard; no item changes hands. */
    private void share() {
        line(Page.PRESETS, "share", Items.BOOK, tr("all_export")).hint(tr("share_hint"))
                .click(r -> PhaseExchange.export(s, profile.presets, true)).add();
        line(Page.PRESETS, "share", Items.WRITABLE_BOOK, tr("custom_export")).hint(tr("share_hint"))
                .click(Input.NAME, r -> !profile.custom.isEmpty() && PhaseExchange.export(s, List.of(new Preset(
                        r.input().isBlank() || r.input().length() > 32 ? "Custom" : r.input().strip(), s.gear,
                        profile.custom)), false)).add();
        line(Page.PRESETS, "share", Items.PAPER, tr("import")).hint(tr("paste_hint"))
                .click(Input.PASTE, r -> PhaseExchange.preview(s, r.input())).add();
        if (s.preview != null) {
            var preview = s.preview;
            for (var preset : preview.phases()) {
                boolean conflict = profile.presets.stream().anyMatch(p -> p.name().equals(preset.name()));
                boolean overwrite = preview.overwritePhases().contains(preset.name());
                var title = Component.literal(preset.name());
                if (conflict) title.append(" · ").append(tr(overwrite ? "import_overwrite" : "import_conflict"));
                var line = line(Page.PRESETS, "incoming", Items.MAP, title)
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
                line(Page.PRESETS, "incoming", Items.REDSTONE_TORCH, title).hint(hint).state(overwrite ? 1 : -1)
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
            line(Page.PRESETS, "incoming", Items.LIME_DYE, tr("confirm_import")).hint(tr("changes")).click(r -> {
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

    /** The banks the equipment reaches, when there is a choice. */
    private void banks() {
        var store = PhaseStorage.get(s.player);
        var reachable = new LinkedHashSet<UUID>();
        reachable.add(s.player.getUUID());
        for (var stack : ctx.equipment.values()) {
            var link = stack.get(ModDataComponents.PHASE_OWNER);
            if (link != null && store.access(s.player, link, true) != null) reachable.add(link);
        }
        if (reachable.size() < 2) return;
        for (var id : reachable) {
            var bank = store.access(s.player, id, true);
            var title = id.equals(s.player.getUUID()) ? tr("bank_personal")
                    : bank.frequency(s.player.server) != null ? tr("bank_frequency", bank.ownerName)
                    : tr("bank_station", bank.ownerName);
            line(Page.PRESETS, "bank", Items.BEACON, title).hint(tr("bank_hint"))
                    .state(id.equals(ctx.owner) ? 1 : 0)
                    .click(id.equals(ctx.owner) ? null : r -> { switchBank(id); return true; }).add();
        }
    }

    private void equipment() {
        var store = PhaseStorage.get(s.player);
        var shared = ctx.bank.frequency(s.player.server);
        boolean personal = ctx.owner.equals(s.player.getUUID());
        {
            line(Page.EQUIPMENT, "bank", shared != null ? ModItems.OVERLOADED_FREQUENCY_CARD.get() : Items.BEACON,
                    shared != null ? tr("bank_frequency", ctx.bank.ownerName) : tr("bank_station", ctx.bank.ownerName))
                    .hint(tr(shared == null ? "bank_station_hint" : s.manages() ? "bank_frequency_hint" : "bank_member_hint"))
                    .state(1).add();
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
                int count = source.originals.size();
                line(Page.EQUIPMENT, "bank", Items.CHEST_MINECART, tr("adopt", source.ownerName, count))
                        .hint(tr("adopt_hint")).button("adopt", r -> {
                            if (source.originals.size() != count
                                    || ctx.bank.originals.size() + ctx.bank.unavailable.size() + count > PhaseStorage.CAPACITY) {
                                s.status = tr("adopt_full");
                                return false;
                            }
                            if (!s.confirm("adopt" + id, tr("adopt_confirm", count))) return false;
                            ctx.bank.originals.addAll(source.originals);
                            source.originals.clear();
                            adopt(source.profile(s.player));
                            ctx.bank.revision++;
                            source.revision++;
                            return true;
                        }).add();
            }
        }
        for (Gear slot : Gear.values()) {
            var stack = ctx.equipment.get(slot);
            boolean linked = ctx.linked(slot);
            var line = line(Page.EQUIPMENT, "gear", slot.item(),
                    slot.item().getDescription().copy().append(" · ").append(tr(status(slot))))
                    .hint(tr("equipment_hint"))
                    .state(stack == null ? -1 : linked ? 1 : 0)
                    .click(r -> { s.gear = slot; return true; });
            if (stack != null && !personal)
                line.button(stack.has(ModDataComponents.PHASE_OWNER) ? "detach" : "attach", r -> s.attach(slot));
            line.add();
        }
        var stack = ctx.equipment.get(s.gear);
        if (stack == null) return;
        var local = stack.get(ModDataComponents.LOCAL_ENCHANTMENTS);
        var gearName = s.gear.item().getDescription();
        java.util.function.Predicate<Holder<Enchantment>> fits = enchantment -> supportsModule(s.gear, enchantment);
        if (local != null) {
            line(Page.EQUIPMENT, "local", ModItems.ENCHANTMENT_MODULE.get(), tr("local", gearName))
                    .hint((local.isEmpty() ? tr("local_empty").copy() : describe(local)).append("\n").append(tr("local_hint")))
                    .state(1).button("take", r -> {
                        var module = ModItems.ENCHANTMENT_MODULE.toStack();
                        module.set(ModDataComponents.LOCAL_ENCHANTMENTS, local);
                        if (!java.util.Objects.equals(stack.get(ModDataComponents.LOCAL_ENCHANTMENTS), local)
                                || !s.give(module)) return false;
                        stack.remove(ModDataComponents.LOCAL_ENCHANTMENTS);
                        PhaseRuntime.clear(stack);
                        return true;
                    }).add();
            // Books go into the installed module by the anvil's rules.
            for (var book : s.player.getInventory().items) {
                var spells = book.is(Items.ENCHANTED_BOOK) ? book.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS) : null;
                if (spells == null || spells.isEmpty()) continue;
                var merged = PhaseEnchantments.combine(local, spells, fits, false);
                var hint = describe(spells).append("\n").append(tr(merged == null ? "local_conflict" : "local_store_hint"));
                line(Page.EQUIPMENT, "local", book.getItem(), tr("local_store", describe(spells))).hint(hint)
                        .state(merged == null ? -1 : 0).button("store", merged == null ? null : r -> {
                            if (!s.player.getInventory().items.contains(book) || book.isEmpty()
                                    || book.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS) != spells
                                    || !local.equals(stack.get(ModDataComponents.LOCAL_ENCHANTMENTS))) return false;
                            stack.set(ModDataComponents.LOCAL_ENCHANTMENTS, merged);
                            book.shrink(1);
                            PhaseRuntime.clear(stack);
                            return true;
                        }).add();
            }
        }
        // Installing a module moves what the gear carries into it; from then on only the module is enchanted.
        var carried = stack.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        var held = new ItemEnchantments.Mutable(local == null ? ItemEnchantments.EMPTY : local);
        for (var entry : carried.entrySet()) held.upgrade(entry.getKey(), entry.getIntValue());
        var existing = held.toImmutable();
        for (var module : s.player.getInventory().items) {
            if (!module.is(ModItems.ENCHANTMENT_MODULE)) continue;
            var levels = module.get(ModDataComponents.LOCAL_ENCHANTMENTS);
            var incoming = levels == null ? ItemEnchantments.EMPTY : levels;
            var merged = PhaseEnchantments.combine(existing, incoming, fits, true);
            var hint = incoming.isEmpty() ? tr("local_empty").copy() : describe(incoming);
            if (!existing.isEmpty()) hint.append("\n").append(tr("local_absorb", describe(existing)));
            hint.append("\n").append(tr(merged == null ? "local_conflict" : "local_install_hint"));
            line(Page.EQUIPMENT, "local", module.getItem(), tr("local_add", gearName)).hint(hint)
                    .state(merged == null ? -1 : 0).button("install", merged == null ? null : r -> {
                        if (!s.player.getInventory().items.contains(module) || module.isEmpty()
                                || module.get(ModDataComponents.LOCAL_ENCHANTMENTS) != levels
                                || !java.util.Objects.equals(stack.get(ModDataComponents.LOCAL_ENCHANTMENTS), local)
                                || !carried.equals(stack.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS,
                                        ItemEnchantments.EMPTY))) return false;
                        stack.set(ModDataComponents.LOCAL_ENCHANTMENTS, merged);
                        if (!carried.isEmpty())
                            stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
                        module.shrink(1);
                        PhaseRuntime.clear(stack);
                        return true;
                    }).add();
        }
    }

    /** Whether some form of this gear can use the enchantment. */
    private static boolean supportsModule(Gear gear, Holder<Enchantment> enchantment) {
        if (gear != Gear.TOOL) return PhaseEnchantments.supports(gear, Form.AUTO, enchantment);
        for (Form candidate : Form.values()) {
            if (candidate != Form.AUTO && PhaseEnchantments.supports(gear, candidate, enchantment)) return true;
        }
        return false;
    }

    private static MutableComponent describe(ItemEnchantments enchants) {
        var text = Component.empty();
        for (var entry : enchants.entrySet()) text.append(Enchantment.getFullname(entry.getKey(), entry.getIntValue())).append(" ");
        return text;
    }

    private void storage() {
        boolean manage = s.manages();
        for (int i = 0; i < ctx.bank.originals.size(); i++) {
            var stack = ctx.bank.originals.get(i);
            var line = line(Page.STORAGE, "stored", stack.getItem(), stack.getHoverName())
                    .hint(describe(PhaseEnchantments.books(List.of(stack)))).state(1);
            if (manage) line.button("withdraw", r -> {
                // Rows are built before the click arrives; find the original again instead of trusting its index.
                var next = new ArrayList<>(ctx.bank.originals);
                int at = ctx.bank.originals.indexOf(stack);
                if (at < 0) return false;
                next.remove(at);
                if (!s.confirm("withdraw" + System.identityHashCode(stack),
                        tr("withdraw", stack.getHoverName(), PhaseImpact.preview(s, next)))) return false;
                boolean ok = ctx.bank.withdraw(s.player, at);
                if (ok) {
                    PhaseRuntime.recordDegradedAfterChange(s.player.server, ctx.owner, ctx.bank);
                    for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                }
                return ok;
            });
            line.add();
        }
        for (var raw : ctx.bank.unavailable) {
            line(Page.STORAGE, "stored", Items.BARRIER, Component.literal(raw.getString("id")))
                    .hint(tr("unavailable")).state(-1).add();
        }
        if (ctx.bank.originals.isEmpty() && ctx.bank.unavailable.isEmpty())
            line(Page.STORAGE, "stored", Items.CHEST, tr("empty")).hint(tr("stock_hint")).add();
        if (!manage) {
            line(Page.STORAGE, "inventory", Items.BARRIER, tr("storage_member"))
                    .hint(tr("stock_hint")).add();
            return;
        }
        for (var stack : s.player.getInventory().items) {
            if (!PhaseStorage.accepts(stack)) continue;
            var copy = stack.copy();
            line(Page.STORAGE, "inventory", stack.getItem(),
                    stack.getHoverName().copy().append(stack.getCount() > 1 ? " ×" + stack.getCount() : ""))
                    .hint(describe(PhaseEnchantments.books(List.of(stack))))
                    .button("deposit", r -> {
                        boolean ok = s.player.getInventory().items.contains(stack) && ItemStack.matches(copy, stack)
                                && ctx.bank.deposit(stack);
                        if (ok) {
                            for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                            PhaseRuntime.notifyRestored(s.player.server, ctx.owner, ctx.bank);
                        }
                        return ok;
                    }).add();
        }
        if (rows.stream().noneMatch(row -> row.section().equals("inventory")))
            line(Page.STORAGE, "inventory", Items.BUNDLE, tr("nothing_to_store")).hint(tr("stock_hint")).add();
    }

    private void priorities() {
        var old = profile.get(Gear.TOOL);
        var tool = old.tool();
        line(Page.MINING, "time", Items.CLOCK, tr("time", tool.a(), tool.b())).hint(tr("time_hint"))
                .click(Input.TIME, r -> {
                    var values = r.input().trim().split("[,， ]+");
                    if (values.length != 2 || !values[0].matches("[0-9]{1,3}") || !values[1].matches("[0-9]{1,4}")) return false;
                    int a = Integer.parseInt(values[0]), b = Integer.parseInt(values[1]);
                    if (a > 100 || b > 1200) return false;
                    var next = new ToolSettings(tool.form(), tool.mining(), tool.use(), a, b, tool.enabled(), tool.minimum());
                    var target = Map.of(Gear.TOOL, old.tool(next));
                    if (!ctx.preview(target).valid()) s.status = ctx.preview(target).detail();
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
                var line = line(Page.MINING, mining ? "mine" : "use", form.item(), title).hint(tr("priority_hint"))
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
                mining ? tool.use() : list, tool.a(), tool.b(), tool.enabled(), tool.minimum()))));
    }

    private void forms() {
        var tool = profile.get(Gear.TOOL);
        for (Form form : Form.values()) {
            String key = "f:" + form.getSerializedName();
            var check = ctx.preview(Map.of(Gear.TOOL, tool.tool(tool.tool().withForm(form))));
            shortcut(key, line(Page.MINING, "form", form == Form.AUTO ? Gear.TOOL.item() : form.item(), form.title())
                    .hint(check.detail()).state(!check.valid() ? -1 : tool.tool().form() == form ? 1 : 0)
                    .click(r -> ctx.form(form)));
        }
    }

    private void modules() {
        Gear gear = s.gear;
        var setup = profile.get(gear);
        var seen = new java.util.HashSet<String>();
        for (var stack : ctx.bank.originals) {
            if (!(stack.getItem() instanceof OverloadDeviceModuleItem module)) continue;
            var device = gear.armor() ? ((com.moakiee.ae2lt.device.DeviceItem) gear.item()).deviceKind()
                    : com.moakiee.ae2lt.device.DeviceKind.RAILGUN;
            if (!module.acceptableDevices().contains(device)) continue;
            String id = PhaseResolver.id(stack);
            if (!seen.add(id)) continue;
            int count = setup.modules().getOrDefault(id, 0);
            long total = ctx.bank.originals.stream().filter(i -> i.is(stack.getItem())).count();
            line(Page.MODULES, "modules", stack.getItem(), tr("module", stack.getHoverName(), count, total))
                    .hint(tr("module_hint")).state(ctx.linked(gear) ? count > 0 ? 1 : 0 : -1)
                    .button("less", count == 0 ? null : r -> adjustModule(setup, id, count - 1))
                    .button("more", r -> adjustModule(setup, id, count + 1)).add();
        }
        if (!gear.armor()) {
            var gun = setup.gun();
            gun("sound", gun.soundEnabled(), gun.withSound(!gun.soundEnabled()));
            gun("chain", gun.chainDamage(), gun.withChainDamage(!gun.chainDamage()));
            gun("splash", gun.chargedSplash(), gun.withChargedSplash(!gun.chargedSplash()));
            gun("beam", gun.ehvBeamEnabled(), gun.withEhvBeam(!gun.ehvBeamEnabled()));
            gun("pvp", gun.pvp(), gun.withPvp(!gun.pvp()));
            gun("terrain", gun.terrainDestruction(), gun.withTerrain(!gun.terrainDestruction()));
            line(Page.MODULES, "gun", Gear.GUN.item(), tr("execution",
                    Component.translatable(gun.executionMode().translationKey()))).hint(tr("gun_hint"))
                    .click(r -> setGun(gun.withExecutionMode(gun.executionMode().next()))).add();
        }
    }

    private void gun(String name, boolean on, RailgunSettings next) {
        line(Page.MODULES, "gun", Gear.GUN.item(), tr(name)).hint(tr("gun_hint")).check(on).state(on ? 1 : 0)
                .click(r -> setGun(next)).add();
    }

    private boolean setGun(RailgunSettings next) {
        var old = profile.get(s.gear);
        return ctx.linked(s.gear) && ctx.edit(Map.of(s.gear, new Setup(old.tool(), old.modules(), old.options(), next)));
    }

    private boolean adjustModule(Setup old, String key, int count) {
        if (!ctx.linked(s.gear) || count < 0 || count > 128) return false;
        var modules = new LinkedHashMap<>(old.modules());
        if (count == 0) modules.remove(key);
        else modules.put(key, count);
        var next = new Setup(old.tool(), modules, old.options(), old.gun());
        var check = ctx.preview(Map.of(s.gear, next));
        if (count == 0 && !check.allowed().isEmpty()) profile.edit(check.allowed());
        else if (!ctx.edit(Map.of(s.gear, next))) return false;
        return true;
    }

    /** A switch that can join groups and the wheel. Its row goes on {@code page} for the selected gear. */
    void effect(Switch member, Line line) {
        var key = "s:" + member.id();
        switches.put(member.id(), member);
        var row = line.check(member.on()).state(member.on() ? 1 : line.state)
                .button("group", Input.NAME, r -> membership(member, r.input())).button(pin(key)).row();
        shortcuts.put(key, row);
        if (!s.wheel && s.gear == member.gear()) rows.add(row);
    }

    private void effects() {
        for (var gear : Gear.values()) {
            var setup = profile.get(gear);
            var stack = ctx.equipment.getOrDefault(gear, ItemStack.EMPTY);
            if (ctx.linked(gear)) {
                var local = stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
                for (var e : local.entrySet()) {
                    String id = "!" + PhaseEnchantments.key(e.getKey());
                    var toggle = new Switch(gear, id, Enchantment.getFullname(e.getKey(), e.getIntValue()),
                            !setup.tool().enabled().contains(id));
                    switches.put(toggle.id(), toggle);
                }
                for (var e : ctx.books.entrySet()) {
                    String id = PhaseEnchantments.key(e.getKey());
                    var name = Enchantment.getFullname(e.getKey(), e.getIntValue());
                    var toggle = new Switch(gear, id, name, setup.tool().enabled().contains(id));
                    switches.put(toggle.id(), toggle);
                }
            }
            if (!gear.armor() || !ctx.linked(gear)) continue;
            for (var sub : CelestweaveArmorState.collectSubmodules(stack, s.player.registryAccess())) {
                var toggle = new Switch(gear, "@" + sub.id(), sub.name(), CelestweaveArmorState.isSubmoduleEnabled(stack, sub));
                switches.put(toggle.id(), toggle);
                if (gear != s.gear || s.wheel) continue;
                for (var config : sub.getConfigs(stack)) {
                    if (!config.editable()) continue;
                    var current = config.currentChoice();
                    var value = current == null ? Component.literal(config.value().toString()) : current.label();
                    line(Page.MODULES, "options", gear.item(), sub.name().copy().append(" · ").append(config.label())
                            .append(" · ").append(value)).hint(tr("option_hint")).click(r -> {
                        var options = new LinkedHashMap<>(setup.options());
                        options.put(sub.id() + "/" + config.key(), config.nextValue().toString());
                        return ctx.edit(Map.of(gear, new Setup(setup.tool(), setup.modules(), options, setup.gun())));
                    }).add();
                }
            }
        }
        var index = PhaseEnchantments.index(ctx.books);
        for (var member : List.copyOf(switches.values())) {
            if (member.key().startsWith("affix/")) continue;
            var toggle = ctx.toggle(List.of(member.id()), switches);
            boolean armor = member.key().startsWith("@");
            var gear = member.gear();
            boolean local = member.key().startsWith("!");
            var localIndex = local ? PhaseEnchantments.index(PhaseEnchantments.effective(ctx.equipment.get(gear))) : Map.<String, Holder<Enchantment>>of();
            Holder<Enchantment> enchantment = local ? localIndex.get(member.key().substring(1)) : index.get(member.key());
            boolean active = armor || enchantment != null
                    && PhaseEnchantments.supports(gear, profile.get(gear).tool().form(), enchantment);
            var hint = gear.item().getDescription().copy();
            if (!armor && !local) hint.append(" · ").append(tr("max", index.get(member.key()).value().getMaxLevel()));
            if (!toggle.disabled().isEmpty()) {
                hint.append("\n").append(tr("disable"));
                toggle.disabled().forEach(name -> hint.append(name).append(" "));
            }
            var title = member.name().copy();
            if (!active || local && member.on() && !PhaseEnchantments.index(PhaseEnchantments.effective(
                    ctx.equipment.get(gear))).containsKey(member.key().substring(1))) title.append(" · ").append(tr("paused"));
            effect(member, line(armor ? Page.MODULES : Page.ENCHANT, armor ? "armor" : local ? "local" : "shared",
                    armor ? gear.item() : local ? ModItems.ENCHANTMENT_MODULE.get() : Items.ENCHANTED_BOOK, title)
                    .hint(hint).click(r -> toggle.possible() && ctx.edit(toggle.changes())));
        }
        if (!s.wheel && rows.stream().noneMatch(row -> row.page() == Page.ENCHANT))
            line(Page.ENCHANT, "shared", Items.ENCHANTED_BOOK, tr(ctx.linked(s.gear) ? "no_books" : "not_linked"))
                    .hint(tr("empty")).add();
    }

    private boolean membership(Switch member, String input) {
        String name = input.strip();
        if (name.isBlank() || name.length() > 32 || !profile.groups.containsKey(name) && profile.groups.size() >= 32) return false;
        var list = new ArrayList<>(profile.groups.getOrDefault(name, List.of()));
        if (!list.remove(member.id())) {
            if (list.size() >= 64) return false;
            list.add(member.id());
            if (!ctx.toggle(list, switches).possible()) return false;
        }
        if (list.isEmpty()) {
            profile.groups.remove(name);
            profile.wheel.remove("g:" + name);
        } else profile.groups.put(name, List.copyOf(list));
        return true;
    }

    private void groups() {
        for (var entry : profile.groups.entrySet()) {
            var ids = entry.getValue();
            var toggle = ctx.toggle(ids, switches);
            String name = entry.getKey();
            String key = "g:" + name;
            boolean all = toggle.on() == ids.size();
            var hint = tr(all ? "turn_off" : "turn_on").copy();
            for (var id : ids) {
                var member = switches.get(id);
                if (member == null) hint.append("\n").append(id);
                else hint.append("\n").append(member.gear().item().getDescription()).append(" · ").append(member.name());
            }
            toggle.disabled().forEach(c -> hint.append("\n").append(tr("disable")).append(c));
            var line = line(Page.GROUPS, "groups", Items.REDSTONE_TORCH,
                    Component.literal(name + "  " + toggle.on() + "/" + ids.size())).hint(hint)
                    .state(!toggle.possible() ? -1 : all ? 1 : 0)
                    .click(r -> toggle.possible() && ctx.edit(toggle.changes()));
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

    private Map<Gear, Setup> capture() {
        var targets = new LinkedHashMap<Gear, Setup>();
        for (Gear gear : s.selected) {
            if (!ctx.usable(gear)) return Map.of();
            var setup = PhaseResolver.capture(s.player.registryAccess(), gear, ctx.equipment.get(gear), profile.get(gear));
            if (!ctx.linked(gear)) setup = Setup.DEFAULT.tool(TiangongItem.settings(ctx.equipment.get(gear)));
            targets.put(gear, setup);
        }
        return targets;
    }

    private void presets() {
        if (!s.wheel) {
            var scope = Component.empty();
            for (Gear gear : s.selected) scope.append(gear.item().getDescription()).append(" ");
            var saveHint = tr("save_hint", scope).copy();
            var saveTargets = capture();
            if (!saveTargets.isEmpty()) PhaseExchange.appendTargetDiff(saveHint, profile.custom, saveTargets, true);
            line(Page.PRESETS, "current", Items.WRITABLE_BOOK, tr("save", profile.presets.size(), PhaseProfile.LIMIT))
                    .hint(saveHint).state(profile.presets.size() >= PhaseProfile.LIMIT ? -1 : 0)
                    .click(Input.NAME, r -> {
                        var targets = capture();
                        if (targets.isEmpty() || !profile.save(new Preset(r.input().strip(), s.gear, targets), -1, true)) return false;
                        targets.forEach(profile.custom::putIfAbsent);
                        profile.current.putAll(targets);
                        return true;
                    }).add();
            line(Page.PRESETS, "current", Items.BOOK, tr("custom")).hint(tr("custom_hint"))
                    .state(profile.selected.isEmpty() ? 1 : 0).click(r -> ctx.apply("", profile.custom, false)).add();
        }
        for (var preset : profile.presets) {
            String key = "p:" + preset.name();
            var check = ctx.preview(preset.targets());
            var hint = check.detail().copy();
            for (var gear : check.allowed().keySet()) hint.append(gear.item().getDescription()).append(" ");
            if (!check.valid()) hint.append("\n").append(tr("force_hint"));
            // The wheel sends Shift with its release; the screen has a button for it.
            var line = line(Page.PRESETS, "saved", preset.icon().item(), Component.literal(preset.name())).hint(hint)
                    .state(!check.valid() ? -1 : profile.selected.equals(preset.name()) ? 1 : 0)
                    .click(r -> ctx.apply(preset.name(), preset.targets(), r.shift()));
            if (!check.valid() && !check.allowed().isEmpty())
                line.button("force", r -> ctx.apply(preset.name(), preset.targets(), true));
            int manage = s.action(r -> manage(preset, r));
            // The number is what manage() switches on; deleting stays last in the menu.
            String[] names = {"rename", "copy", "icon", "up", "down", "overwrite", "share", "delete"};
            int[] numbers = {1, 2, 3, 4, 5, 6, 8, 7};
            for (int i = 0; i < names.length; i++) {
                line.buttons.add(new Button(names[i], manage, i < 2 ? Input.NAME : Input.NONE, numbers[i], false, true));
            }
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
            case 1 -> profile.save(new Preset(name, preset.icon(), preset.targets()), index, false);
            case 2 -> profile.save(new Preset(name, preset.icon(), preset.targets()), -1, false);
            case 3 -> profile.save(new Preset(preset.name(), s.gear, preset.targets()), index, false);
            case 4 -> move(profile.presets, preset, -1);
            case 5 -> move(profile.presets, preset, 1);
            case 6 -> {
                var targets = capture();
                if (targets.isEmpty()) yield false;
                var diffPreview = tr("confirm_overwrite", preset.name()).copy();
                PhaseExchange.appendTargetDiff(diffPreview, preset.targets(), targets, true);
                if (!s.confirm("overwrite" + index, diffPreview)) yield false;
                if (!profile.save(new Preset(preset.name(), preset.icon(), targets), index, true)) yield false;
                profile.current.putAll(targets);
                yield true;
            }
            case 7 -> {
                if (!s.confirm("delete" + index, tr("confirm_delete", preset.name()))) yield false;
                profile.delete(index);
                yield true;
            }
            case 8 -> PhaseExchange.export(s, List.of(preset), false);
            default -> false;
        };
    }
}
