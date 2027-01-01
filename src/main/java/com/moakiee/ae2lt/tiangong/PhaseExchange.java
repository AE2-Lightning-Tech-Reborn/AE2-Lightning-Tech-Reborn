package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/** Only declarative choices cross the clipboard boundary. */
record PhaseExchange(List<Preset> phases, Map<String, List<String>> groups, List<String> wheel,
                     Set<String> overwritePhases, Set<String> overwriteGroups) {
    static final String PREFIX = "AE2LT/1/";
    static final int MAX_LENGTH = 30000;
    private static final Set<String> KNOWN_FORMS = Arrays.stream(Form.values())
            .map(Form::getSerializedName).collect(Collectors.toSet());

    private static final Codec<PhaseExchange> CODEC = RecordCodecBuilder.create(i -> i.group(
            ToolSettings.boundedList(PhaseProfile.PRESET, 0, 16).fieldOf("phases").forGetter(PhaseExchange::phases),
            Codec.unboundedMap(PhaseProfile.NAME, ToolSettings.boundedList(ToolSettings.boundedString(1, 220), 1, 64))
                    .fieldOf("groups").forGetter(PhaseExchange::groups),
            ToolSettings.boundedList(ToolSettings.boundedString(1, 230), 0, 128).fieldOf("wheel").forGetter(PhaseExchange::wheel)
    ).apply(i, PhaseExchange::new));

    PhaseExchange(List<Preset> phases, Map<String, List<String>> groups, List<String> wheel) {
        this(phases, groups, wheel, Set.of(), Set.of());
    }

    PhaseExchange {
        phases = List.copyOf(phases);
        groups = Map.copyOf(groups);
        wheel = List.copyOf(wheel);
        overwritePhases = Set.copyOf(overwritePhases);
        overwriteGroups = Set.copyOf(overwriteGroups);
    }

    String encode() {
        return PREFIX + CODEC.encodeStart(JsonOps.INSTANCE, this).getOrThrow(false, msg -> {});
    }

    static PhaseExchange parse(String text) {
        if (text == null || !text.startsWith(PREFIX) || text.length() > MAX_LENGTH) return null;
        try {
            var json = JsonParser.parseString(text.substring(PREFIX.length()));
            var parsed = CODEC.parse(JsonOps.INSTANCE, json).result().orElse(null);
            if (parsed == null || parsed.groups.size() > 32 || parsed.encode().length() > MAX_LENGTH) return null;
            var names = new HashSet<String>();
            for (var preset : parsed.phases) {
                if (!names.add(preset.name()) || preset.name().isBlank() || preset.targets().isEmpty()) return null;
                for (var entry : preset.targets().entrySet()) {
                    var target = entry.getValue();
                    if (target.modules().size() > 128 || target.options().size() > 128
                            || target.tool().enabled().stream().anyMatch(k ->
                            net.minecraft.resources.ResourceLocation.tryParse(k.startsWith("!") ? k.substring(1) : k) == null)) return null;
                    if (entry.getKey() != Gear.TOOL && (target.tool().form() != Form.AUTO || target.tool().hasUnsupportedForm())) return null;
                }
            }
            for (var members : parsed.groups.values()) if (new HashSet<>(members).size() != members.size()) return null;
            // Filter out cross-version unknown form wheel entries (e.g. f:mace / f:spear on 1.20.1) without failing import.
            var filteredWheel = parsed.wheel.stream()
                    .filter(entry -> !entry.startsWith("f:") || KNOWN_FORMS.contains(entry.substring(2)))
                    .distinct()
                    .toList();
            return new PhaseExchange(parsed.phases, parsed.groups, filteredWheel);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    PhaseExchange revise(Preset preset, String rename) {
        var selected = new ArrayList<>(phases);
        int index = selected.indexOf(preset);
        if (index == -1) return this;
        var layout = new ArrayList<>(wheel);
        var overwrites = new HashSet<>(overwritePhases);
        if (rename == null) {
            selected.remove(index);
            layout.removeIf(id -> id.equals("p:" + preset.name()));
            overwrites.remove(preset.name());
        } else {
            String name = rename.strip();
            if (name.isEmpty() || name.length() > 32 || phases.stream().anyMatch(p -> p.name().equals(name))) return this;
            selected.set(index, new Preset(name, preset.icon(), preset.targets(), preset.includeForm()));
            layout.replaceAll(id -> id.equals("p:" + preset.name()) ? "p:" + name : id);
            overwrites.remove(preset.name());
        }
        return new PhaseExchange(selected, groups, layout, overwrites, overwriteGroups);
    }

    PhaseExchange toggleOverwritePhase(String name) {
        if (phases.stream().noneMatch(p -> p.name().equals(name))) return this;
        var next = new HashSet<>(overwritePhases);
        if (!next.remove(name)) next.add(name);
        return new PhaseExchange(phases, groups, wheel, next, overwriteGroups);
    }

    PhaseExchange reviseGroup(String oldName, String rename) {
        if (!groups.containsKey(oldName)) return this;
        var nextGroups = new LinkedHashMap<>(groups);
        var layout = new ArrayList<>(wheel);
        var nextOverwrites = new HashSet<>(overwriteGroups);
        if (rename == null) {
            nextGroups.remove(oldName);
            layout.removeIf(id -> id.equals("g:" + oldName));
            nextOverwrites.remove(oldName);
        } else {
            String name = rename.strip();
            if (name.isEmpty() || name.length() > 32 || nextGroups.containsKey(name)) return this;
            var members = nextGroups.remove(oldName);
            nextGroups.put(name, members);
            layout.replaceAll(id -> id.equals("g:" + oldName) ? "g:" + name : id);
            nextOverwrites.remove(oldName);
        }
        return new PhaseExchange(phases, nextGroups, layout, overwritePhases, nextOverwrites);
    }

    PhaseExchange toggleOverwriteGroup(String name) {
        if (!groups.containsKey(name)) return this;
        var next = new HashSet<>(overwriteGroups);
        if (!next.remove(name)) next.add(name);
        return new PhaseExchange(phases, groups, wheel, overwritePhases, next);
    }

    boolean merge(PhaseProfile profile) {
        var existingByName = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < profile.presets.size(); i++) {
            existingByName.put(profile.presets.get(i).name(), i);
        }
        int addedPhases = 0;
        for (var preset : phases) {
            if (existingByName.containsKey(preset.name())) {
                if (!overwritePhases.contains(preset.name())) return false;
            } else {
                addedPhases++;
            }
        }
        if (profile.presets.size() + addedPhases > PhaseProfile.LIMIT) return false;

        var mergedGroups = new LinkedHashMap<>(profile.groups);
        for (var group : groups.entrySet()) {
            var old = mergedGroups.get(group.getKey());
            if (old != null && !old.equals(group.getValue()) && !overwriteGroups.contains(group.getKey())) {
                return false;
            }
            mergedGroups.put(group.getKey(), group.getValue());
        }
        if (mergedGroups.size() > 32) return false;

        for (var preset : phases) {
            Integer existingIndex = existingByName.get(preset.name());
            if (existingIndex != null) {
                profile.presets.set(existingIndex, preset);
            } else {
                profile.presets.add(preset);
            }
        }
        profile.groups.clear();
        profile.groups.putAll(mergedGroups);
        if (!wheel.isEmpty()) {
            profile.wheel.clear();
            profile.wheel.addAll(wheel.stream()
                    .filter(entry -> !entry.startsWith("f:") || KNOWN_FORMS.contains(entry.substring(2)))
                    .distinct()
                    .toList());
        }
        return true;
    }

    static boolean export(PhaseSession s, List<Preset> selected, boolean layout) {
        var profile = s.context.profile;
        var bundle = new PhaseExchange(selected, layout ? profile.groups : Map.of(), layout ? profile.wheel : List.of());
        String text = bundle.encode();
        if (text.length() > MAX_LENGTH) return false;
        s.export = text;
        s.status = PhaseSession.tr("copied");
        return true;
    }

    static boolean preview(PhaseSession s, String input) {
        var bundle = parse(input);
        if (bundle == null) return false;
        for (var preset : bundle.phases()) {
            for (var entry : preset.targets().entrySet()) {
                if (!PhaseProjection.validSetup(entry.getKey(), entry.getValue())) return false;
            }
        }
        s.preview = bundle;
        s.status = PhaseSession.tr("check_import", bundle.phases().size());
        return true;
    }

    static Component details(PhaseActions ctx, Preset preset, boolean conflict, boolean overwrite) {
        var line = (conflict
                ? PhaseSession.tr(overwrite ? "revise_overwrite_on" : "revise_conflict")
                : PhaseSession.tr("revise")).copy();
        appendTargetDiff(line, ctx.equippedTargets(false), preset.targets(), false);
        var missing = ctx.preview(preset).detail();
        if (!missing.getString().isBlank()) line.append("\n").append(missing);
        return line;
    }

    /**
     * Formats per-gear configuration diff preview, used both for clipboard import preview
     * and save/overwrite preset preview (marking unselected gears as "keep current").
     */
    static void appendTargetDiff(MutableComponent line, Map<Gear, Setup> baseline, Map<Gear, Setup> targets,
                                 boolean showKeepUnselected) {
        for (Gear gear : Gear.values()) {
            var setup = targets.get(gear);
            if (setup == null) {
                if (showKeepUnselected) {
                    line.append("\n").append(gear.item().getDescription())
                            .append(" · ").append(PhaseSession.tr("keep_current"));
                }
                continue;
            }
            var old = baseline.getOrDefault(gear, Setup.DEFAULT);
            line.append("\n").append(gear.item().getDescription());
            if (gear == Gear.TOOL) {
                var newFormLabel = setup.tool().hasUnsupportedForm()
                        ? Component.translatable("ae2lt.phase.unsupported_form", setup.tool().unsupportedForm())
                        : setup.tool().form().title();
                line.append(" ").append(old.tool().form().title()).append(" → ").append(newFormLabel);
                line.append(" (" + ToolSettings.formatA(old.tool().a()) + ", " + old.tool().b() + ") → ("
                        + ToolSettings.formatA(setup.tool().a()) + ", " + setup.tool().b() + ")");
            }
            if (!old.equals(setup)) line.append(" *");
            diff(line, old.modules(), setup.modules());
            diff(line, old.options(), setup.options());
            diff(line, old.tool().minimum(), setup.tool().minimum());
            if (!old.gun().equals(setup.gun())) line.append("\n").append(setup.gun().toString());
        }
    }

    private static void diff(MutableComponent text, Map<String, ?> old, Map<String, ?> next) {
        var keys = new java.util.TreeSet<>(old.keySet());
        keys.addAll(next.keySet());
        for (var key : keys) {
            if (!PhaseProjection.pausedOption(key) && !Objects.equals(old.get(key), next.get(key))) {
                text.append("\n" + key + " " + (old.containsKey(key) ? old.get(key) : "—")
                        + " → " + (next.containsKey(key) ? next.get(key) : "—"));
            }
        }
    }
}
