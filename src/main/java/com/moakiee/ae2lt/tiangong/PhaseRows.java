package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Request;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

final class PhaseRows {
    private final PhaseSession s;
    private final PhaseActions ctx;
    private final PhaseProfile profile;
    private final List<Row> rows = new ArrayList<>();
    private final Map<String, Row> shortcuts = new LinkedHashMap<>();
    private final Map<String, Switch> switches = new LinkedHashMap<>();

    PhaseRows(PhaseSession session) {
        s = session;
        ctx = session.context;
        profile = ctx.profile;
    }

    List<Row> build() {
        if (!s.wheel) {
            equipment();
            storage();
            priorities();
            modules();
            exchange();
        }
        if (ModItems.MYTHIC_MODULE != null) MythicIntegration.rows(s, rows, this);
        forms();
        effects();
        presets();
        groups();
        if (s.wheel) rows.clear();
        for (String key : profile.wheel) {
            var row = shortcuts.get(key);
            if (row == null) row = new Row(Page.WHEEL, Items.BARRIER, Component.literal(key), tr("missing"), -1, -1, -1, -1, -1);
            int move = s.action(r -> move(profile.wheel, key, r.position()));
            rows.add(new Row(Page.WHEEL, row.icon(), row.title(), row.hint(), row.state(), row.click(),
                    move, pin(key), -1));
        }
        return rows;
    }

    private static <T> boolean move(List<T> list, T value, int delta) {
        int old = list.indexOf(value);
        if (old < 0) return false;
        int to = Math.clamp(old + (delta == 0 ? -1 : delta), 0, list.size() - 1);
        list.remove(old);
        list.add(to, value);
        return true;
    }

    private void add(Page page, Item icon, Component label, Component hint, int state,
                     Predicate<Request> primary, Predicate<Request> secondary) {
        rows.add(new Row(page, icon, label, hint, state, primary == null ? -1 : s.action(primary),
                secondary == null ? -1 : s.action(secondary), -1, -1));
    }

    private int pin(String key) {
        return s.action(r -> {
            if (profile.wheel.remove(key)) return true;
            return profile.wheel.size() < 128 && profile.wheel.add(key);
        });
    }

    private void shortcut(String key, Row row) {
        shortcuts.put(key, row);
        if (!s.wheel) rows.add(row);
    }

    private void exchange() {
        var selected = selectedPresets();
        if (!selected.isEmpty()) {
            var demand = PhaseOrders.demand(ctx, selected);
            add(Page.ORDERS, Items.CRAFTING_TABLE, tr("order"), tr("order_hint"), 0,
                    r -> PhaseOrders.order(s, selected), r -> {
                        PhaseOrders.pruneSubmitted();
                        return true;
                    });
            for (var entry : demand.items().entrySet()) {
                var item = entry.getKey();
                var line = PhaseOrders.line(s, selected, item, entry.getValue(), false);
                var label = Component.literal(s.excluded.contains(item) ? "☐ " : "☑ ")
                        .append(item.getDescription()).append(" · ").append(tr(line.status()));
                var details = tr("counts", line.required(), line.installed(), line.available(), line.pending(), line.amount());
                add(Page.ORDERS, item, label, details, line.amount() == 0 ? 1 : line.status().equals("ready") ? 0 : -1,
                        r -> { if (!s.excluded.remove(item)) s.excluded.add(item); return true; }, null);
            }
            for (var entry : demand.missingGear().entrySet()) {
                var item = entry.getKey();
                var line = PhaseOrders.line(s, selected, item, entry.getValue(), true);
                boolean checked = s.includedGear.contains(item);
                var label = Component.literal(checked ? "☑ " : "☐ ")
                        .append(tr("gear_body")).append(" · ")
                        .append(item.getDescription()).append(" · ").append(tr(line.status()));
                var details = tr("gear_order_hint").copy().append("\n")
                        .append(tr("counts", line.required(), line.installed(), line.available(), line.pending(), line.amount()));
                add(Page.ORDERS, item, label, details, line.amount() == 0 ? 1 : checked && line.status().equals("ready") ? 0 : -1,
                        r -> { if (!s.includedGear.remove(item)) s.includedGear.add(item); return true; }, null);
            }
            for (String missing : demand.manual())
                add(Page.ORDERS, Items.BARRIER, Component.literal(missing), tr("manual"), -1, null, null);
        }
        add(Page.ORDERS, Items.BOOK, tr("all_export"), tr("share_hint"), 0,
                r -> PhaseExchange.export(s, profile.presets, true), null);
        add(Page.ORDERS, Items.WRITABLE_BOOK, tr("custom_export"), tr("share_hint"), 0,
                r -> !profile.custom.isEmpty() && PhaseExchange.export(s, List.of(new Preset(
                        r.input().isBlank() || r.input().length() > 32 ? "Custom" : r.input(), s.gear, profile.custom)), false), null);
        add(Page.ORDERS, Items.PAPER, tr("import"), tr("paste_hint"), 0,
                r -> PhaseExchange.preview(s, r.input()), null);
        if (s.preview != null) {
            var preview = s.preview;
            for (var preset : preview.phases()) {
                boolean conflict = profile.presets.stream().anyMatch(p -> p.name().equals(preset.name()));
                boolean overwrite = preview.overwritePhases().contains(preset.name());
                var title = Component.literal(preset.name());
                if (conflict) title.append(" · ").append(tr(overwrite ? "import_overwrite" : "import_conflict"));
                add(Page.ORDERS, Items.MAP, title, PhaseExchange.details(ctx, preset, conflict, overwrite),
                        conflict && !overwrite ? -1 : overwrite ? 1 : 0,
                        r -> {
                            String name = r.input().strip();
                            if (!name.isEmpty()) {
                                var revised = preview.revise(preset, name);
                                if (revised != preview) {
                                    s.preview = revised;
                                    return true;
                                }
                                return false;
                            }
                            if (conflict) {
                                s.preview = preview.toggleOverwritePhase(preset.name());
                                return true;
                            }
                            return false;
                        },
                        r -> (s.preview = preview.revise(preset, null)) != preview);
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
                add(Page.ORDERS, Items.REDSTONE_TORCH, title, hint, overwrite ? 1 : -1,
                        r -> {
                            String name = r.input().strip();
                            if (!name.isEmpty()) {
                                var revised = preview.reviseGroup(groupName, name);
                                if (revised != preview) {
                                    s.preview = revised;
                                    return true;
                                }
                                return false;
                            }
                            s.preview = preview.toggleOverwriteGroup(groupName);
                            return true;
                        },
                        r -> (s.preview = preview.reviseGroup(groupName, null)) != preview);
            }
            add(Page.ORDERS, Items.LIME_DYE, tr("confirm_import"), tr("changes"), 0, r -> {
                if (!preview.merge(profile)) {
                    s.status = tr("conflict");
                    return false;
                }
                s.preview = null;
                return true;
            }, r -> { s.preview = null; return true; });
        }
        if (!profile.custom.isEmpty()) {
            add(Page.ORDERS, Items.BOOK, tr("custom"), tr("select_custom_hint"),
                    s.orderCustom ? 1 : 0, r -> {
                        s.orderCustom = !s.orderCustom;
                        return true;
                    }, null);
        }
        for (var preset : profile.presets) {
            String name = preset.name();
            add(Page.ORDERS, preset.icon().item(), Component.literal(name), tr("select_hint"),
                    s.orderPresets.contains(name) ? 1 : 0, r -> {
                        if (!s.orderPresets.remove(name)) s.orderPresets.add(name);
                        return true;
                    }, r -> PhaseExchange.export(s, List.of(preset), false));
        }
        add(Page.ORDERS, Items.KNOWLEDGE_BOOK, tr("export_selection"), tr("select_hint"), 0,
                r -> !s.orderPresets.isEmpty() && PhaseExchange.export(s,
                        profile.presets.stream().filter(p -> s.orderPresets.contains(p.name())).toList(), false), null);
    }

    private List<Preset> selectedPresets() {
        return s.selectedOrderPresets();
    }

    private void equipment() {
        var store = PhaseStorage.get(s.player);
        for (var entry : store.banks.entrySet()) {
            var id = entry.getKey();
            if (store.access(s.player, id) == null) continue;
            add(Page.EQUIPMENT, Items.BEACON, tr("bank", entry.getValue().ownerName), tr("bank_hint"),
                    id.equals(ctx.owner) ? 1 : 0, r -> {
                        if (!s.owner.equals(id)) {
                            PhaseOrders.cancelSession(s);
                            s.owner = id;
                            s.orderPresets.clear();
                            s.orderCustom = false;
                            s.excluded.clear();
                            s.includedGear.clear();
                            s.preview = null;
                            s.pendingGemReplace = "";
                            s.pendingAffixReplace = "";
                            s.expandedGemType = "";
                        }
                        return true;
                    }, null);
        }
        for (Gear slot : Gear.values()) {
            var stack = ctx.equipment.get(slot);
            boolean linked = ctx.linked(slot);
            String state = stack == null ? "absent" : linked ? "linked" : stack.has(ModDataComponents.PHASE_OWNER) ? "other" : "unlinked";
            add(Page.EQUIPMENT, slot.item(), Component.literal(s.selected.contains(slot) ? "☑ " : "☐ ")
                    .append(slot.item().getDescription()).append(" · ").append(tr(state)), tr("equipment_hint"),
                    slot == s.gear ? 1 : 0, r -> {
                        if (r.shift()) {
                            if (!s.selected.remove(slot)) s.selected.add(slot);
                        } else s.gear = slot;
                        return true;
                    }, s.station == null || stack == null ? null : r -> s.attach(slot));
        }
        var stack = ctx.equipment.get(s.gear);
        if (s.station == null || stack == null) return;
        var local = stack.get(ModDataComponents.LOCAL_ENCHANTMENTS);
        if (local != null) {
            add(Page.EQUIPMENT, ModItems.ENCHANTMENT_MODULE.get(), tr("local"), tr("local_hint"), 1, r -> {
                var module = ModItems.ENCHANTMENT_MODULE.toStack();
                module.set(ModDataComponents.LOCAL_ENCHANTMENTS, local);
                if (!java.util.Objects.equals(stack.get(ModDataComponents.LOCAL_ENCHANTMENTS), local)
                        || !s.give(module)) return false;
                stack.remove(ModDataComponents.LOCAL_ENCHANTMENTS);
                PhaseRuntime.clear(stack);
                return true;
            }, null);
        }
        Form form = s.gear == Gear.TOOL ? profile.get(Gear.TOOL).tool().form() : Form.AUTO;
        var existing = stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (var module : s.player.getInventory().items) {
            if (!module.is(ModItems.ENCHANTMENT_MODULE) || !module.has(ModDataComponents.LOCAL_ENCHANTMENTS)) continue;
            var levels = module.get(ModDataComponents.LOCAL_ENCHANTMENTS);
            if (levels == null || levels.isEmpty()) continue;
            var merged = mergeLocal(s.gear, form, existing, levels);
            var hint = describe(levels);
            if (!existing.isEmpty()) hint.append("\n").append(tr("local_absorb", describe(existing)));
            add(Page.EQUIPMENT, module.getItem(), tr("local_add"), hint, merged == null ? -1 : 0,
                    merged == null ? null : r -> {
                        if (!s.player.getInventory().items.contains(module) || module.isEmpty()
                                || module.get(ModDataComponents.LOCAL_ENCHANTMENTS) != levels
                                || !stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY).equals(existing))
                            return false;
                        var combined = mergeLocal(s.gear, form, existing, levels);
                        if (combined == null) {
                            s.status = tr("local_conflict");
                            return false;
                        }
                        stack.set(ModDataComponents.LOCAL_ENCHANTMENTS, combined);
                        module.shrink(1);
                        PhaseRuntime.clear(stack);
                        return true;
                    }, null);
        }
    }

    private static ItemEnchantments mergeLocal(Gear gear, Form form, ItemEnchantments existing,
                                               ItemEnchantments incoming) {
        var combined = new LinkedHashMap<Holder<Enchantment>, Integer>();
        for (var entry : existing.entrySet()) combined.put(entry.getKey(), entry.getIntValue());
        for (var entry : incoming.entrySet()) {
            var enchantment = entry.getKey();
            if (!supportsModule(gear, form, enchantment)) return null;
            combined.merge(enchantment, entry.getIntValue(), Math::max);
        }
        var result = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        combined.forEach((enchantment, level) -> result.set(enchantment, level));
        return result.toImmutable();
    }

    private static boolean supportsModule(Gear gear, Form form, Holder<Enchantment> enchantment) {
        if (gear != Gear.TOOL) return PhaseEnchantments.supports(gear, form, enchantment);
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
        boolean manage = s.station != null && ctx.owner.equals(s.player.getUUID());
        if (manage) {
            for (var stack : s.player.getInventory().items) {
                if (!PhaseStorage.accepts(stack)) continue;
                var copy = stack.copy();
                add(Page.STORAGE, stack.getItem(), tr("deposit", stack.getHoverName(), stack.getCount()),
                        describe(PhaseEnchantments.books(List.of(stack))), 0,
                        r -> {
                            boolean ok = s.player.getInventory().items.contains(stack) && ItemStack.matches(copy, stack)
                                    && ctx.bank.deposit(stack);
                            if (ok) {
                                for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                                PhaseRuntime.notifyRestored(s.player.server, ctx.owner, ctx.bank);
                            }
                            return ok;
                        }, null);
            }
        }
        for (var raw : ctx.bank.unavailable) {
            add(Page.STORAGE, Items.BARRIER, Component.literal(raw.getString("id")), tr("unavailable"), -1, null, null);
        }
        for (int i = 0; i < ctx.bank.originals.size(); i++) {
            final ItemStack expected = ctx.bank.originals.get(i);
            var hint = describe(PhaseEnchantments.books(List.of(expected))).copy().append(tr("stock_hint"));
            add(Page.STORAGE, expected.getItem(), tr("stored", i + 1, expected.getHoverName()), hint, 1, manage ? r -> {
                int currentIdx = ctx.bank.originals.indexOf(expected);
                if (currentIdx < 0) return false;
                var next = new ArrayList<>(ctx.bank.originals);
                next.remove(currentIdx);
                if (!s.confirm("withdraw" + System.identityHashCode(expected), tr("withdraw", PhaseImpact.preview(s, next)))) return false;
                currentIdx = ctx.bank.originals.indexOf(expected);
                if (currentIdx < 0) return false;
                boolean ok = ctx.bank.withdraw(s.player, currentIdx);
                if (ok) {
                    PhaseRuntime.recordDegradedAfterChange(s.player.server, ctx.owner, ctx.bank);
                    for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                }
                return ok;
            } : null, null);
        }
        if (rows.stream().noneMatch(row -> row.page() == Page.STORAGE)) {
            add(Page.STORAGE, Items.CHEST, tr("empty"), tr("stock_hint"), 0, null, null);
        }
    }

    private void priorities() {
        var old = profile.get(Gear.TOOL);
        var tool = old.tool();
        add(Page.MINING, Items.CLOCK, tr("time", tool.a(), tool.b()), tr("time_hint"), 0, r -> {
            var values = r.input().trim().split("[,， ]+");
            if (values.length != 2 || !values[0].matches("[0-9]{1,3}") || !values[1].matches("[0-9]{1,4}")) return false;
            int a = Integer.parseInt(values[0]), b = Integer.parseInt(values[1]);
            if (a > 100 || b > 1200) return false;
            var next = new ToolSettings(tool.form(), tool.mining(), tool.use(), a, b, tool.enabled(), tool.minimum());
            var target = Map.of(Gear.TOOL, old.tool(next));
            if (!ctx.preview(target).valid()) s.status = ctx.preview(target).detail();
            return ctx.edit(target);
        }, null);
        for (boolean mining : List.of(true, false)) {
            var order = mining ? tool.mining() : tool.use();
            var all = new ArrayList<>(order);
            for (Form form : mining ? ToolSettings.MINING : ToolSettings.USE) if (!all.contains(form)) all.add(form);
            for (Form form : all) {
                boolean on = order.contains(form);
                var label = tr(mining ? "mine" : "use", form.title(), on ? order.indexOf(form) + 1 : "–");
                add(Page.MINING, form.item(), label, tr("priority_hint"), on ? 1 : 0,
                        r -> reorder(mining, form, 0, old), !on ? null
                                : r -> reorder(mining, form, r.position() == 0 ? -1 : r.position(), old));
            }
        }
    }

    private boolean reorder(boolean mining, Form form, int delta, Setup old) {
        var tool = old.tool();
        var list = new ArrayList<>(mining ? tool.mining() : tool.use());
        if (delta != 0) move(list, form, delta);
        else if (!list.remove(form)) list.add(form);
        return ctx.edit(Map.of(Gear.TOOL, old.tool(new ToolSettings(tool.form(), mining ? list : tool.mining(),
                mining ? tool.use() : list, tool.a(), tool.b(), tool.enabled(), tool.minimum()))));
    }

    private void forms() {
        var tool = profile.get(Gear.TOOL);
        for (Form form : Form.values()) {
            String key = "f:" + form.getSerializedName();
            var check = ctx.preview(Map.of(Gear.TOOL, tool.tool(tool.tool().withForm(form))));
            shortcut(key, new Row(Page.MINING, form == Form.AUTO ? Gear.TOOL.item() : form.item(), form.title(), check.detail(),
                    !check.valid() ? -1 : tool.tool().form() == form ? 1 : 0, s.action(r -> ctx.form(form)),
                    -1, pin(key), -1));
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
            add(Page.MODULES, stack.getItem(), tr("module", stack.getHoverName(), count, total), tr("module_hint"),
                    ctx.linked(gear) ? count > 0 ? 1 : 0 : -1,
                    r -> adjustModule(setup, id, count + 1), r -> adjustModule(setup, id, count - 1));
        }
        if (!gear.armor()) {
            var gun = setup.gun();
            gun("sound", gun.soundEnabled(), gun.withSound(!gun.soundEnabled()));
            gun("chain", gun.chainDamage(), gun.withChainDamage(!gun.chainDamage()));
            gun("splash", gun.chargedSplash(), gun.withChargedSplash(!gun.chargedSplash()));
            gun("beam", gun.ehvBeamEnabled(), gun.withEhvBeam(!gun.ehvBeamEnabled()));
            gun("pvp", gun.pvp(), gun.withPvp(!gun.pvp()));
            gun("terrain", gun.terrainDestruction(), gun.withTerrain(!gun.terrainDestruction()));
            add(Page.MODULES, Gear.GUN.item(), tr("execution", gun.executionMode().name()), tr("gun_hint"), 0,
                    r -> setGun(gun.withExecutionMode(gun.executionMode().next())), null);
        }
    }

    private void gun(String name, boolean on, RailgunSettings next) {
        add(Page.MODULES, Gear.GUN.item(), tr(name), tr("gun_hint"), on ? 1 : 0, r -> setGun(next), null);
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

    void affix(Switch member, Item icon, Component hint, int action) {
        var key = "s:" + member.id();
        switches.put(member.id(), member);
        var row = new Row(Page.MODULES, icon, member.name(), hint, member.on() ? 1 : 0, action, -1,
                pin(key), s.action(r -> membership(member, r.input())));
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
                    var name = tr("local_source", Enchantment.getFullname(e.getKey(), e.getIntValue()));
                    var toggle = new Switch(gear, id, name, !setup.tool().enabled().contains(id));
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
                    add(Page.MODULES, gear.item(), config.label().copy().append(" · ").append(value), sub.name(), 0, r -> {
                        var options = new LinkedHashMap<>(setup.options());
                        options.put(sub.id() + "/" + config.key(), config.nextValue().toString());
                        return ctx.edit(Map.of(gear, new Setup(setup.tool(), setup.modules(), options, setup.gun())));
                    }, null);
                }
            }
        }
        var index = PhaseEnchantments.index(ctx.books);
        for (var member : switches.values()) {
            if (member.key().startsWith("affix/")) continue;
            String key = "s:" + member.id();
            var toggle = ctx.toggle(List.of(member.id()), switches);
            boolean armor = member.key().startsWith("@");
            var gear = member.gear();
            boolean local = member.key().startsWith("!");
            var localIndex = local ? PhaseEnchantments.index(PhaseEnchantments.effective(ctx.equipment.get(gear))) : Map.<String, Holder<Enchantment>>of();
            Holder<Enchantment> enchantment = local ? localIndex.get(member.key().substring(1)) : index.get(member.key());
            boolean active = armor || enchantment != null
                    && PhaseEnchantments.supports(gear, profile.get(gear).tool().form(), enchantment);
            var hint = gear.item().getDescription().copy().append(" · ").append(tr("effect_hint"));
            if (!armor && !local) hint.append(" · ").append(tr("max", index.get(member.key()).value().getMaxLevel()));
            if (!toggle.disabled().isEmpty()) {
                hint.append("\n").append(tr("disable"));
                toggle.disabled().forEach(name -> hint.append(name).append(" "));
            }
            var title = member.name().copy();
            if (!active || local && member.on() && !PhaseEnchantments.index(PhaseEnchantments.effective(
                    ctx.equipment.get(gear))).containsKey(member.key().substring(1))) title.append(" · ").append(tr("paused"));
            Row row = new Row(armor ? Page.MODULES : Page.ENCHANT, armor ? gear.item() : Items.ENCHANTED_BOOK,
                    title, hint, member.on() ? 1 : 0, s.action(r -> toggle.possible() && ctx.edit(toggle.changes())),
                    -1, pin(key), s.action(r -> membership(member, r.input())));
            shortcuts.put(key, row);
            if (s.gear == gear && !s.wheel) rows.add(row);
        }
        if (!s.wheel && rows.stream().noneMatch(row -> row.page() == Page.ENCHANT))
            add(Page.ENCHANT, Items.ENCHANTED_BOOK, tr("empty"), tr("effect_hint"), 0, null, null);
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
            shortcut(key, new Row(Page.GROUPS, Items.REDSTONE_TORCH,
                    Component.literal(name + "  " + toggle.on() + "/" + ids.size()).append(" · ").append(tr(all ? "turn_off" : "turn_on")),
                    hint, !toggle.possible() ? -1 : all ? 1 : 0, s.action(r -> toggle.possible() && ctx.edit(toggle.changes())),
                    s.action(r -> {
                        if (!s.confirm(key, tr("confirm_delete"))) return false;
                        profile.groups.remove(name);
                        profile.wheel.remove(key);
                        return true;
                    }), pin(key), -1));
        }
        if (profile.groups.isEmpty()) add(Page.GROUPS, Items.REDSTONE_TORCH, tr("new_group"), tr("effect_hint"), 0, null, null);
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
            var saveTargets = capture();
            var saveHint = tr("save_hint").copy();
            if (!saveTargets.isEmpty()) {
                PhaseExchange.appendTargetDiff(saveHint, profile.custom, saveTargets, true);
            }
            add(Page.PRESETS, Items.WRITABLE_BOOK, tr("save", profile.presets.size()), saveHint, 0, r -> {
                var targets = capture();
                if (targets.isEmpty() || !profile.save(new Preset(r.input().strip(), s.gear, targets), -1, true)) return false;
                targets.forEach(profile.custom::putIfAbsent);
                profile.current.putAll(targets);
                return true;
            }, null);
            add(Page.PRESETS, Items.BOOK, tr("custom"), tr("custom_hint"), profile.selected.isEmpty() ? 1 : 0,
                    r -> ctx.apply("", profile.custom, false), null);
        }
        for (var preset : profile.presets) {
            String key = "p:" + preset.name();
            var check = ctx.preview(preset.targets());
            var hint = check.detail().copy();
            for (var gear : check.allowed().keySet()) hint.append(gear.item().getDescription()).append(" ");
            hint.append("\n").append(tr(check.valid() ? "preset_hint" : "force_hint"));
            shortcut(key, new Row(Page.PRESETS, preset.icon().item(), Component.literal(preset.name()), hint,
                    !check.valid() ? -1 : profile.selected.equals(preset.name()) ? 1 : 0,
                    s.action(r -> ctx.apply(preset.name(), preset.targets(), r.shift())),
                    s.action(r -> manage(preset, r)), pin(key), -1));
        }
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
            case 5 -> {
                var targets = capture();
                if (targets.isEmpty()) yield false;
                var diffPreview = tr("confirm_overwrite").copy();
                PhaseExchange.appendTargetDiff(diffPreview, preset.targets(), targets, true);
                if (!s.confirm("overwrite" + index, diffPreview)) yield false;
                if (!profile.save(new Preset(preset.name(), preset.icon(), targets), index, true)) yield false;
                profile.current.putAll(targets);
                yield true;
            }
            case 6 -> {
                if (!s.confirm("delete" + index, tr("confirm_delete"))) yield false;
                profile.delete(index);
                yield true;
            }
            default -> false;
        };
    }
}
