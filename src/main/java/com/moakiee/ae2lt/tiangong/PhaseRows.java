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

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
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
        if (s.localForge()) {
            MythicIntegration.rows(s, this);
            return rows;
        }
        if (s.station != null) {
            equipment();
            storage();
            if (ModItems.MYTHIC_MODULE != null) MythicIntegration.rows(s, this);
            orders();
            return rows;
        }
        if (!s.wheel) {
            if (s.gear == Gear.TOOL && ctx.usable(Gear.TOOL)) priorities();
            modules();
        }
        if (ModItems.MYTHIC_MODULE != null && s.wheel) {
            for (var gear : List.of(Gear.TOOL, Gear.GUN)) {
                MythicIntegration.affixRowsForWheel(s, this, gear);
            }
        } else if (ModItems.MYTHIC_MODULE != null && ctx.usable(s.gear)) MythicIntegration.rows(s, this);
        forms();
        effects();
        if (!s.wheel && rows.stream().noneMatch(row -> row.page() == Page.MODULES || row.page() == Page.ENCHANT)) {
            line(Page.MODULES, "modules", s.gear.item(), tr(ctx.equipment.isEmpty() ? "equip_first" : "no_settings")).add();
        }
        presets();
        if (!s.wheel) {
            share();
            banks();
        }
        groups();
        if (s.wheel) rows.clear();
        int shortcutIndex = 0;
        for (String key : profile.wheel) {
            var row = shortcuts.get(key);
            String prefix = ++shortcutIndex + "  ";
            var line = row == null
                    ? line(Page.WHEEL, "wheel", Items.BARRIER, Component.literal(prefix + key)).hint(tr("missing")).state(-1)
                    : line(Page.WHEEL, "wheel", row.icon(), Component.literal(prefix).append(row.title()))
                            .hint(row.hint()).state(row.state());
            if (row != null) line.click = row.click();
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

    /** The equipment strip above every page. */
    List<Slot> gear() {
        var result = new ArrayList<Slot>();
        if (s.wheel || s.station != null) return result;
        for (Gear slot : Gear.values()) {
            var stack = ctx.equipment.get(slot);
            if (stack == null) continue;
            int state = !ctx.usable(slot) ? -1 : stack.has(ModDataComponents.PHASE_OWNER) ? 1 : 0;
            result.add(new Slot(slot.item(), slot.item().getDescription().copy().append(" · ").append(tr(status(slot))),
                    state, slot == s.gear, s.action(request -> {
                        if (!ctx.usable(slot)) return false;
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

    private String status(Gear slot) {
        var stack = ctx.equipment.get(slot);
        return stack == null ? "absent" : ctx.usable(slot) && stack.has(ModDataComponents.PHASE_OWNER) ? "linked"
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
        if (!s.wheel && (row.page() != Page.FORMS || ctx.usable(Gear.TOOL) && s.gear == Gear.TOOL)) rows.add(row);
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
            for (Component missing : demand.manual())
                line(Page.ORDERS, "order", Items.BARRIER, missing).hint(tr("manual")).state(-1).add();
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
            if (!ctx.usable(slot)) continue;
            line(Page.PRESETS, "scope", slot.item(),
                    slot.item().getDescription().copy().append(" · ").append(tr(status(slot))))
                    .hint(tr("scope_hint")).state(ctx.usable(slot) ? 0 : -1)
                    .check(s.selected.contains(slot))
                    .add();
        }
    }

    /** Phases travel as text on the clipboard; no item changes hands. */
    private void share() {
        line(Page.SHARE, "share", Items.BOOK, tr("all_export")).hint(tr("share_hint"))
                .click(r -> PhaseExchange.export(s, profile.presets, true)).add();
        line(Page.SHARE, "share", Items.WRITABLE_BOOK, tr("custom_export")).hint(tr("share_hint"))
                .click(Input.NAME, r -> !profile.custom.isEmpty() && PhaseExchange.export(s, List.of(new Preset(
                        r.input().isBlank() || r.input().length() > 32 ? "Custom" : r.input().strip(), s.gear,
                        profile.custom)), false)).add();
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
            line(Page.SHARE, "profiles", Items.BEACON, title).hint(tr("bank_hint"))
                    .state(id.equals(ctx.owner) ? 1 : 0)
                    .click(id.equals(ctx.owner) ? null : r -> { switchBank(id); return true; }).add();
        }
    }

    private void equipment() {
        var store = PhaseStorage.get(s.player);
        boolean personal = ctx.owner.equals(s.player.getUUID());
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
                int count = source.originals.size();
                long sourceRevision = source.revision;
                if (!ctx.bank.canAdopt(source.originals)) {
                    for (var original : source.originals) {
                        line(Page.EQUIPMENT, "bank", original.getItem(), tr("recover", source.ownerName, original.getHoverName()))
                                .hint(tr("adopt_full")).button("withdraw", request -> {
                                    if (source.revision != sourceRevision || !s.manages()) return false;
                                    int slot = source.originals.indexOf(original);
                                    if (slot < 0 || !s.confirm("recover:" + id + ":" + slot,
                                            tr("confirm_recover", original.getHoverName()))) return false;
                                    return source.withdraw(s.player, slot);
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
                            ctx.bank.originals.addAll(source.originals);
                            source.originals.clear();
                            adopt(source.profile(s.player));
                            ctx.bank.revision++;
                            source.revision++;
                            return true;
                        }).add();
            }
        }
        Gear slot = s.gear;
        var stack = ctx.equipment.get(slot);
        if (stack == null) {
            line(Page.EQUIPMENT, "gear", Items.ARMOR_STAND, tr("equip_first")).add();
            return;
        }
        boolean bound = stack.has(ModDataComponents.PHASE_OWNER);
        boolean blocked = !bound && PhaseSession.hasEntityModules(stack, s.player.registryAccess());
        var link = line(Page.EQUIPMENT, "gear", stack.getItem(), stack.getHoverName().copy().append(" · ")
                .append(tr(blocked ? "remove_first" : bound ? ctx.linked(slot) ? "bound" : "equipment_other_phase" : "unlinked")))
                .hint(tr(bound ? "equipment_phase_modules_hint" : "equipment_entity_modules_hint"))
                .state(blocked ? -1 : ctx.linked(slot) ? 1 : 0);
        if (!personal && !blocked) link.button(bound ? "detach" : "attach", request -> s.attach(slot));
        link.add();
        if (ctx.linked(slot)) projectedModules(Page.EQUIPMENT);
        else if (!bound) physicalModules(Page.EQUIPMENT, stack);
    }

    private void physicalModules(Page page, ItemStack stack) {
        var modules = s.station.getModuleList(s.player.registryAccess());
        if (modules.isEmpty()) line(page, "physical", stack.getItem(), tr("equipment_entity_modules", 0)).add();
        for (var module : modules) {
            line(page, "physical", module.getItem(), module.getHoverName().copy().append(" ×" + module.getCount()))
                    .hint(tr("equipment_entity_modules_hint")).add();
        }
    }

    private void projectedModules(Page page) {
        var stack = ctx.equipment.get(s.gear);
        var projection = PhaseResolver.resolve(s.player.registryAccess(), s.gear, stack, profile.get(s.gear),
                ctx.bank.originals, ctx.books);
        var modules = new ArrayList<ItemStack>();
        if (s.gear.armor()) modules.addAll(projection.armor().modules());
        else modules.addAll(projection.gun().entries());
        for (var item : ctx.bank.originals) {
            if (item.is(ModItems.ENCHANTMENT_MODULE) || !s.gear.armor() && ModuleInventory.mythic(item)
                    || s.gear == Gear.TOOL && TiangongModuleStorage.INSTANCE.maxInstallAmount(item) > 0) modules.add(item);
        }
        if (modules.isEmpty()) line(page, "projected", Items.CHEST, tr("empty")).add();
        for (var item : modules) {
            line(page, "projected", item.getItem(), item.getHoverName().copy().append(" ×" + item.getCount()))
                    .hint(tr("equipment_phase_modules_hint")).state(1).add();
        }
    }

    private static MutableComponent describe(ItemEnchantments enchants) {
        var text = Component.empty();
        for (var entry : enchants.entrySet()) text.append(Enchantment.getFullname(entry.getKey(), entry.getIntValue())).append(" ");
        return text;
    }

    private void storage() {
        boolean manage = s.manages();
        if (!s.managedModule.isEmpty() && manage) {
            moduleContents(s.managedModule);
            return;
        }
        for (int i = 0; i < ctx.bank.originals.size(); i++) {
            var stack = ctx.bank.originals.get(i);
            var name = stack.getHoverName().copy();
            if (ModuleInventory.managed(stack)) name.append(" · " + ModuleInventory.contents(stack).size());
            Component hint;
            if (ModuleInventory.mythic(stack)) {
                hint = MythicIntegration.moduleStatsLine(stack);
            } else if (stack.is(ModItems.ENCHANTMENT_MODULE)) {
                var books = describe(PhaseEnchantments.books(List.of(stack)));
                hint = books.getString().isBlank() ? tr("empty") : books;
            } else {
                long count = ctx.bank.originals.stream().filter(item -> item.is(stack.getItem())).count();
                hint = Component.literal(count + "/" + PhaseProjection.limit(stack));
            }
            var line = line(Page.STORAGE, "stored", stack.getItem(), name).hint(hint).state(1);
            if (manage && ModuleInventory.managed(stack)) line.button("manage", request -> {
                if (!ctx.bank.originals.contains(stack)) return false;
                s.managedModule = stack;
                return true;
            });
            if (manage) line.button("withdraw", r -> {
                // Rows are built before the click arrives; find the original again instead of trusting its index.
                var next = new ArrayList<>(ctx.bank.originals);
                int at = ctx.bank.originals.indexOf(stack);
                if (at < 0) return false;
                if (!s.hasRoom(stack)) {
                    s.status = tr("workbench.no_room");
                    return false;
                }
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
            if (!ctx.bank.canDeposit(stack)) {
                line(Page.STORAGE, "inventory", stack.getItem(), stack.getHoverName().copy().append(" · ").append(tr("limit")))
                        .state(-1).add();
                continue;
            }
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

    private void moduleContents(ItemStack module) {
        var items = ModuleInventory.contents(module);
        line(Page.STORAGE, "stored", module.getItem(), module.getHoverName().copy().append(" · " + items.size()))
                .button("back", request -> { s.managedModule = ItemStack.EMPTY; return true; }).add();
        for (int index = 0; index < items.size(); index++) {
            int slot = index;
            var item = items.get(slot);
            var label = item.is(Items.ENCHANTED_BOOK) ? describe(PhaseEnchantments.books(List.of(item))) : item.getHoverName();
            line(Page.STORAGE, "contents", item.getItem(), label).hint(item.getHoverName()).button("withdraw", request -> {
                if (!s.manages() || !ctx.bank.originals.contains(module)) return false;
                if (!s.hasRoom(item)) {
                    s.status = tr("workbench.no_room");
                    return false;
                }
                var next = new ArrayList<>(items);
                next.remove(slot);
                var preview = new ArrayList<>(ctx.bank.originals);
                var changed = module.copy();
                ModuleInventory.setContents(changed, next);
                preview.set(preview.indexOf(module), changed);
                if (!s.confirm("take:" + slot, tr("withdraw", label, PhaseImpact.preview(s, preview))) || !s.give(item)) return false;
                ModuleInventory.setContents(module, next);
                ctx.bank.revision++;
                PhaseRuntime.recordDegradedAfterChange(s.player.server, ctx.owner, ctx.bank);
                for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                return true;
            }).add();
        }
        boolean full = items.size() >= PhaseStorage.CAPACITY;
        for (var item : s.player.getInventory().items) {
            if (!ModuleInventory.accepts(module, item)) continue;
            var copy = item.copy();
            var label = item.is(Items.ENCHANTED_BOOK) ? describe(PhaseEnchantments.books(List.of(item))) : item.getHoverName();
            if (full) {
                line(Page.STORAGE, "inventory", item.getItem(), label.copy().append(" · ").append(tr("workbench.full")))
                        .hint(item.getHoverName()).state(-1).add();
                continue;
            }
            line(Page.STORAGE, "inventory", item.getItem(), label).hint(item.getHoverName()).button("store", request -> {
                if (!s.manages() || !ctx.bank.originals.contains(module) || !s.player.getInventory().items.contains(item)
                        || !ItemStack.matches(copy, item) || !ModuleInventory.insert(module, item)) return false;
                ctx.bank.revision++;
                for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                PhaseRuntime.notifyRestored(s.player.server, ctx.owner, ctx.bank);
                return true;
            }).add();
        }
        if (rows.stream().noneMatch(row -> row.section().equals("inventory")))
            line(Page.STORAGE, "inventory", Items.BUNDLE, tr("nothing_to_store")).add();
    }

    private void priorities() {
        var old = ctx.current(Gear.TOOL);
        var tool = old.tool();
        boolean constant = ctx.stock(Gear.TOOL).stream().anyMatch(item -> item.is(ModItems.CONSTANT_MINING_MODULE));
        line(Page.MINING, "time", Items.CLOCK, tr("time", tool.a(), tool.b())).hint(tr("time_hint")).check(constant)
                .click(Input.TIME, r -> {
                    var values = r.input().trim().split("[,， ]+");
                    if (values.length != 2 || !values[0].matches("[0-9]{1,3}") || !values[1].matches("[0-9]{1,4}")) return false;
                    int a = Integer.parseInt(values[0]), b = Integer.parseInt(values[1]);
                    if (a > 100 || b > 1200 || a == 0 && !constant) return false;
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
                var line = line(Page.FORMS, mining ? "mine" : "use", form.item(), title).hint(tr("priority_hint"))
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

    private void modules() {
        Gear gear = s.gear;
        var setup = ctx.current(gear);
        if (!ctx.usable(gear)) return;
        if (gear == Gear.GUN || gear == Gear.TOOL && setup.tool().form() == Form.RAILGUN) {
            var gun = setup.gun();
            gun("sound", gun.soundEnabled(), gun.withSound(!gun.soundEnabled()));
            gun("chain", gun.chainDamage(), gun.withChainDamage(!gun.chainDamage()));
            gun("splash", gun.chargedSplash(), gun.withChargedSplash(!gun.chargedSplash()));
            gun("beam", gun.ehvBeamEnabled(), gun.withEhvBeam(!gun.ehvBeamEnabled()));
            gun("pvp", gun.pvp(), gun.withPvp(!gun.pvp()));
            if (com.moakiee.ae2lt.config.AE2LTCommonConfig.railgunTerrainDestructionEnabled()) {
                gun("terrain", gun.terrainDestruction(), gun.withTerrain(!gun.terrainDestruction()));
            } else {
                line(Page.MODULES, "gun", Gear.GUN.item(), tr("terrain")).hint(tr("terrain_disabled"))
                        .check(false).state(-1).add();
            }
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
        var old = ctx.current(s.gear);
        return ctx.usable(s.gear) && ctx.edit(Map.of(s.gear, new Setup(old.tool(), old.modules(), old.options(), next)));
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
            for (var sub : CelestweaveArmorState.collectSubmodules(stack, s.player.registryAccess())) {
                var toggle = new Switch(gear, "@" + PhaseProjection.family(sub.id()), sub.name(), CelestweaveArmorState.isSubmoduleEnabled(stack, sub));
                switches.put(toggle.id(), toggle);
                if (gear != s.gear || s.wheel) continue;
                for (var config : sub.getConfigs(stack)) {
                    if (!config.editable()) continue;
                    var current = config.currentChoice();
                    var value = current == null ? Component.literal(config.value().toString()) : current.label();
                    line(Page.MODULES, "options", gear.item(), sub.name().copy().append(" · ").append(config.label())
                            .append(" · ").append(value)).hint(tr("option_hint")).click(r -> {
                        var options = new LinkedHashMap<>(setup.options());
                        options.put(PhaseProjection.family(sub.id()) + "/" + config.key(), config.nextValue().toString());
                        return ctx.edit(Map.of(gear, new Setup(setup.tool(), setup.modules(), options, setup.gun())));
                    }).add();
                }
            }
        }
        var enchantRows = new ArrayList<Row>();
        var enchantOrder = new ArrayList<Boolean[]>();
        for (var member : List.copyOf(switches.values())) {
            if (member.key().startsWith("affix/")) continue;
            var toggle = ctx.toggle(List.of(member.id()), switches);
            boolean armor = member.key().startsWith("@");
            var gear = member.gear();
            var index = PhaseEnchantments.index(ctx.books(gear));
            boolean local = member.key().startsWith("!");
            var localIndex = local ? PhaseEnchantments.index(ctx.equipment.get(gear).getOrDefault(
                    ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY)) : Map.<String, Holder<Enchantment>>of();
            Holder<Enchantment> enchantment = local ? localIndex.get(member.key().substring(1)) : index.get(member.key());
            boolean active = armor || enchantment != null
                    && PhaseEnchantments.supports(gear, ctx.current(gear).tool().form(), enchantment);
            var hint = gear.item().getDescription().copy();
            if (!armor && !local) hint.append(" · ").append(tr("max", index.get(member.key()).value().getMaxLevel()));
            if (!toggle.disabled().isEmpty()) {
                hint.append("\n").append(tr("disable"));
                toggle.disabled().forEach(name -> hint.append(name).append(" "));
            }
            var title = member.name().copy();
            if (!active || local && member.on() && !PhaseEnchantments.index(PhaseEnchantments.effective(
                    ctx.equipment.get(gear))).containsKey(member.key().substring(1))) title.append(" · ").append(tr("paused"));
            if (!active) {
                if (!s.wheel && gear == s.gear) {
                    enchantRows.add(line(Page.ENCHANT, local ? "local" : "shared", Items.ENCHANTED_BOOK, title)
                            .hint(hint).state(-1).row());
                    enchantOrder.add(new Boolean[]{false, false});
                }
                continue;
            }
            var builtLine = line(armor ? Page.MODULES : Page.ENCHANT, armor ? "armor" : local ? "local" : "shared",
                    armor ? gear.item() : local ? ModItems.ENCHANTMENT_MODULE.get() : Items.ENCHANTED_BOOK, title)
                    .hint(hint).click(request -> {
                        if (!toggle.possible() || !ctx.edit(toggle.changes())) return false;
                        if (!toggle.disabled().isEmpty()) {
                            var notice = tr("disable").copy();
                            toggle.disabled().forEach(name -> notice.append(name).append(" "));
                            s.status = notice;
                        }
                        return true;
                    });
            if (!armor && !s.wheel && gear == s.gear) {
                var key = "s:" + member.id();
                switches.put(member.id(), member);
                var row = builtLine.check(member.on()).state(member.on() ? 1 : builtLine.state)
                        .button("group", Input.NAME, r -> membership(member, r.input())).button(pin(key)).row();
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
                        .hint(tr("missing")).state(-1).button("remove", request -> {
                            var enabled = new ArrayList<>(current.tool().enabled());
                            enabled.remove(id);
                            return ctx.edit(Map.of(s.gear, current.tool(current.tool().withEffects(enabled))));
                        }).add();
            }
        }
        if (!s.wheel && ctx.stock(s.gear).stream().anyMatch(item -> item.is(ModItems.ENCHANTMENT_MODULE))
                && rows.stream().noneMatch(row -> row.page() == Page.ENCHANT))
            line(Page.ENCHANT, "shared", Items.ENCHANTED_BOOK, tr("no_books"))
                    .hint(tr("empty")).add();
    }

    private boolean membership(Switch member, String input) {
        String name = input.strip();
        if (name.isBlank() || name.length() > 32) {
            s.status = tr("conflict");
            return false;
        }
        if (!profile.groups.containsKey(name) && profile.groups.size() >= 32) {
            s.status = tr("group_limit");
            return false;
        }
        var list = new ArrayList<>(profile.groups.getOrDefault(name, List.of()));
        if (!list.remove(member.id())) {
            if (list.size() >= 64) {
                s.status = tr("group_limit");
                return false;
            }
            list.add(member.id());
            if (!ctx.toggle(list, switches).possible()) {
                s.status = tr("group_conflict_effects");
                return false;
            }
        }
        if (list.isEmpty()) {
            profile.groups.remove(name);
            profile.wheel.remove("g:" + name);
        } else profile.groups.put(name, List.copyOf(list));
        return true;
    }

    private Component describeMember(String id) {
        int split = id.indexOf(':');
        if (split <= 0) return Component.literal(id);
        String gearName = id.substring(0, split);
        String key = id.substring(split + 1);
        Component prefix = Component.literal(gearName);
        for (Gear gear : Gear.values()) {
            if (gear.name().equals(gearName)) {
                prefix = gear.item().getDescription();
                break;
            }
        }
        if (key.startsWith("@")) return prefix.copy().append(" · ").append(Component.literal(key.substring(1)));
        if (key.startsWith("affix/")) {
            return prefix.copy().append(" · ").append(ModItems.MYTHIC_MODULE != null
                    ? MythicIntegration.affixLabel(Form.AUTO, key, 1) : Component.literal(key.substring(6)));
        }
        String enchantId = key.startsWith("!") ? key.substring(1) : key;
        var enchant = PhaseEnchantments.lookup(s.player.registryAccess(), enchantId);
        return prefix.copy().append(" · ").append(enchant != null ? enchant.value().description() : Component.literal(enchantId));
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
                if (member == null) hint.append("\n").append(describeMember(id));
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

    private Map<Gear, Setup> capture(Iterable<Gear> scope, boolean custom) {
        var targets = new LinkedHashMap<Gear, Setup>();
        for (Gear gear : scope) {
            if (!ctx.usable(gear)) return Map.of();
            var current = ctx.current(gear);
            var setup = custom && !profile.selected.isEmpty() ? profile.custom.getOrDefault(gear, current)
                    : PhaseResolver.capture(s.player.registryAccess(), gear, ctx.equipment.get(gear), current);
            targets.put(gear, new Setup(setup.tool(), Map.of(), setup.options(), setup.gun()));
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
        boolean includeForm = (options & 256) != 0;
        var preset = new Preset(request.input().strip(), icons.get(icon), targets, includeForm);
        if (targets.isEmpty() || !profile.save(preset, -1, false)) {
            s.status = tr("conflict");
            return false;
        }
        s.selected.clear();
        s.selected.addAll(scope);
        profile.saveForm = includeForm;
        profile.custom.putAll(targets);
        s.status = tr("saved_name", preset.name());
        return true;
    }

    private static final Style STYLE_OK = Style.EMPTY.withColor(0x6EF0B4);
    private static final Style STYLE_WARN = Style.EMPTY.withColor(0xFFD0C8);
    private static final Style STYLE_GEAR = Style.EMPTY.withColor(0xA8E2FF);
    private static final Style STYLE_KEY = Style.EMPTY.withColor(0xCED6EB);
    private static final Style STYLE_VALUE = Style.EMPTY.withColor(0xFFFFFF);
    private static final Style STYLE_ON = Style.EMPTY.withColor(0x8CF5C4);
    private static final Style STYLE_MUTED = Style.EMPTY.withColor(0xC0C8DE);

    private Component summary(Map<Gear, Setup> targets, boolean includeForm, PhaseActions.Preview check) {
        var result = Component.empty();
        if (!check.valid()) {
            result.append(Component.literal("× ").append(check.detail()).withStyle(STYLE_WARN));
            result.append("\n").append(tr("force_hint").copy().withStyle(STYLE_MUTED));
        } else {
            result.append(Component.literal("✓ ").append(tr("complete")).withStyle(STYLE_OK));
        }
        for (var gear : Gear.values()) {
            var setup = targets.get(gear);
            if (setup == null) continue;
            var tool = setup.tool();
            result.append("\n\n").append(Component.literal("▸ ").append(gear.item().getDescription()).withStyle(STYLE_GEAR));
            if (gear == Gear.TOOL) {
                result.append("  ").append((includeForm ? tool.form().title() : tr("keep_current")).copy().withStyle(STYLE_VALUE));
                appendRow(result, tr("summary.mining"),
                        Component.literal("a=" + tool.a() + ", b=" + tool.b()).withStyle(STYLE_VALUE));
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
                if ((gear == Gear.TOOL || gear == Gear.GUN) && (key.startsWith("gem/") || key.startsWith("affix/")
                        || key.equals("mythic_level") || key.equals("mythic_socket_count"))) {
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
        if (!profile.custom.isEmpty()) return Map.copyOf(profile.custom);
        return capture(s.selected, true);
    }

    private void presets() {
        if (!s.wheel) {
            line(Page.PRESETS, "save_form", Items.NETHERITE_PICKAXE, tr("save_form"))
                    .check(profile.saveForm).add();
            line(Page.PRESETS, "save", Items.WRITABLE_BOOK, tr("save", profile.presets.size(), PhaseProfile.LIMIT))
                    .hint(tr("save_custom")).state(profile.presets.size() >= PhaseProfile.LIMIT ? -1 : 0)
                    .click(Input.NAME, this::saveCustom).add();
            var custom = customTargets();
            line(Page.PRESETS, "custom", Items.BOOK, tr("custom"))
                    .hint(custom.isEmpty() ? tr("custom_hint") : summary(custom, true, ctx.preview(custom)))
                    .state(profile.selected.isEmpty() ? 1 : 0).click(request -> ctx.apply("", custom, request.shift())).add();
        }
        for (var preset : profile.presets) {
            String key = "p:" + preset.name();
            var check = ctx.preview(preset);
            var hint = s.wheel ? check.detail() : summary(preset.targets(), preset.includeForm(), check);
            var line = line(Page.PRESETS, "saved", preset.icon().item(), Component.literal(preset.name())).hint(hint)
                    .state(!check.valid() ? -1 : profile.selected.equals(preset.name()) ? 1 : 0)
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
                line.buttons.add(new Button(preset.includeForm() ? "toggle_form_on" : "toggle_form_off",
                        manage, Input.NONE, 9, preset.includeForm(), true));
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
                if (!ok) s.status = tr("conflict");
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
                profile.current.putAll(targets);
                yield true;
            }
            case 7 -> {
                if (!s.confirm("delete" + index, tr("confirm_delete", preset.name()))) yield false;
                profile.delete(index);
                yield true;
            }
            case 8 -> PhaseExchange.export(s, List.of(preset), false);
            case 9 -> {
                boolean next = !preset.includeForm();
                boolean ok = profile.save(new Preset(preset.name(), preset.icon(), preset.targets(), next), index, false);
                if (ok) s.status = tr(next ? "b.toggle_form_on" : "b.toggle_form_off");
                yield ok;
            }
            default -> false;
        };
    }
}
