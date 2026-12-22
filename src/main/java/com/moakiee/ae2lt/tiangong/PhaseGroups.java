package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.tiangong.PhaseActions.Switch;
import com.moakiee.ae2lt.tiangong.PhasePackets.GroupChoice;
import com.moakiee.ae2lt.tiangong.PhasePackets.GroupPanel;

record PhaseGroups(String member, String group, boolean copy) {
    private static final int MAX_GROUPS = 32;
    private static final int MAX_MEMBERS = 64;

    boolean open(PhaseSession session) {
        if (session.wheel || session.station != null) return false;
        session.groupEditor = this;
        return true;
    }

    GroupPanel panel(PhaseSession session, Map<String, Switch> switches, Function<String, Component> describe) {
        var context = session.context;
        var groups = context.profile.groups;
        var options = new LinkedHashMap<String, GroupChoice>();
        boolean membership = !member.isEmpty();
        Component title;
        if (membership) {
            var effect = switches.get(member);
            if (effect == null) return null;
            title = tr("group.for", effect.name());
            groups.forEach((name, ids) -> {
                boolean checked = ids.contains(member);
                var proposed = new ArrayList<>(ids);
                if (!checked) proposed.add(member);
                boolean full = proposed.size() > MAX_MEMBERS;
                boolean blocked = !checked && (full || !context.toggle(proposed, switches).possible());
                var hint = Component.literal(name + " · " + ids.size() + "/" + MAX_MEMBERS);
                if (blocked) hint.append("\n").append(tr(full ? "group_limit" : "group_conflict_effects"));
                if (checked && ids.size() == 1) hint.append("\n").append(tr("group.last"));
                for (String id : ids) hint.append("\n").append(describe.apply(id));
                options.put(name, new GroupChoice(Items.REDSTONE_TORCH, Component.literal(name + "  ·  " + ids.size()), hint, checked, blocked));
            });
        } else {
            title = tr(copy ? "group.copy" : group.isEmpty() ? "group.create" : "group.edit", group);
            var selected = groups.getOrDefault(group, List.of());
            for (String id : selected) {
                if (!switches.containsKey(id)) options.put(id, new GroupChoice(Items.BARRIER, describe.apply(id),
                        tr("missing"), true, true));
            }
            switches.values().stream().sorted(Comparator.comparing((Switch effect) -> !selected.contains(effect.id()))
                    .thenComparing(Switch::gear).thenComparing(effect -> effect.key().startsWith("affix/"))).forEach(effect -> {
                var label = effect.gear().item().getDescription().copy().append(" · ").append(effect.name());
                boolean paused = false;
                if (!effect.key().startsWith("@") && !effect.key().startsWith("affix/")) {
                    var enchant = PhaseEnchantments.lookup(session.player.registryAccess(), effect.key().replaceFirst("^!", ""));
                    paused = enchant == null || !PhaseEnchantments.supports(effect.gear(), context.current(effect.gear()).tool().form(), enchant);
                }
                options.put(effect.id(), new GroupChoice(effect.gear().item(), label, paused ? tr("paused") : Component.empty(),
                        selected.contains(effect.id()), paused));
            });
        }
        var keys = List.copyOf(options.keySet());
        int action = session.action(request -> {
            String input = request.input();
            int split = input.indexOf('\n');
            if (split < 0 || split > 32 || input.length() > 512) return false;
            String name = input.substring(0, split).strip();
            if (name.chars().anyMatch(Character::isISOControl)) return false;
            var selected = new LinkedHashSet<String>();
            if (split + 1 < input.length()) {
                for (String token : input.substring(split + 1).split(",", -1)) {
                    if (!token.matches("[0-9]{1,6}")) return false;
                    int index = Integer.parseInt(token);
                    if (index >= keys.size() || !selected.add(keys.get(index))) return false;
                    var choice = options.get(keys.get(index));
                    if (choice.blocked() && !choice.checked()) return false;
                }
            }
            boolean saved = save(session, name, selected, switches);
            if (!saved && session.confirm.isEmpty()) session.groupEditor = this;
            return saved;
        });
        return new GroupPanel(action, membership, title, copy ? "" : group, List.copyOf(options.values()));
    }

    private boolean save(PhaseSession session, String name, Set<String> selected, Map<String, Switch> switches) {
        var profile = session.context.profile;
        var next = new LinkedHashMap<>(profile.groups);
        boolean rename = !group.isEmpty() && !copy && !group.equals(name);
        if (!name.isEmpty() && next.containsKey(name) && (copy || !name.equals(group))) {
            session.status = tr("conflict");
            return false;
        }
        var removed = new ArrayList<String>();
        if (!member.isEmpty()) {
            for (var entry : profile.groups.entrySet()) {
                var ids = new ArrayList<>(entry.getValue());
                if (selected.contains(entry.getKey())) {
                    if (!ids.contains(member)) ids.add(member);
                } else ids.remove(member);
                if (ids.isEmpty()) {
                    removed.add(entry.getKey());
                    next.remove(entry.getKey());
                } else next.put(entry.getKey(), List.copyOf(ids));
            }
            if (!name.isEmpty()) next.put(name, List.of(member));
        } else {
            if (name.isEmpty() || selected.isEmpty()) return false;
            if (rename) next.remove(group);
            next.put(name, List.copyOf(selected));
        }
        if (next.size() > MAX_GROUPS || next.values().stream().anyMatch(ids -> ids.size() > MAX_MEMBERS)) {
            session.status = tr("group_limit");
            return false;
        }
        for (var entry : next.entrySet()) {
            var previous = profile.groups.getOrDefault(rename && entry.getKey().equals(name) ? group : entry.getKey(), List.of());
            if (previous.containsAll(entry.getValue())) continue;
            if (!session.context.toggle(entry.getValue(), switches).possible()) {
                session.status = tr("group_conflict_effects");
                return false;
            }
        }
        if (!removed.isEmpty() && !session.confirm("groups:empty", tr("confirm_delete", String.join(", ", removed)))) return false;
        profile.groups.clear();
        profile.groups.putAll(next);
        if (rename) profile.wheel.replaceAll(key -> key.equals("g:" + group) ? "g:" + name : key);
        for (String deleted : removed) profile.wheel.remove("g:" + deleted);
        session.status = tr("group.saved");
        return true;
    }
}
