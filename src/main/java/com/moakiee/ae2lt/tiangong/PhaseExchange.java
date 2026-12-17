package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;

/** Only declarative choices cross the clipboard boundary. */
record PhaseExchange(List<Preset> phases, Map<String, List<String>> groups, List<String> wheel) {
    static final String PREFIX = "AE2LT/1/";
    static final int MAX_LENGTH = 30000;
    private static final Codec<PhaseExchange> CODEC = RecordCodecBuilder.create(i -> i.group(
            Preset.CODEC.listOf(0, 16).fieldOf("phases").forGetter(PhaseExchange::phases),
            Codec.unboundedMap(PhaseProfile.NAME, Codec.string(1, 220).listOf(1, 64))
                    .fieldOf("groups").forGetter(PhaseExchange::groups),
            Codec.string(1, 230).listOf(0, 128).fieldOf("wheel").forGetter(PhaseExchange::wheel)
    ).apply(i, PhaseExchange::new));

    String encode() {
        return PREFIX + CODEC.encodeStart(JsonOps.INSTANCE, this).getOrThrow();
    }

    static PhaseExchange parse(String text) {
        if (!text.startsWith(PREFIX) || text.length() > MAX_LENGTH) return null;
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
                            || target.tool().enabled().stream().anyMatch(k -> k.startsWith("!"))) return null;
                    if (entry.getKey() != Gear.TOOL && target.tool().form() != Form.AUTO) return null;
                }
            }
            for (var members : parsed.groups.values()) if (new HashSet<>(members).size() != members.size()) return null;
            return parsed;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    boolean merge(PhaseProfile profile) {
        var names = new HashSet<String>();
        profile.presets.forEach(p -> names.add(p.name()));
        if (phases.size() + names.size() > PhaseProfile.LIMIT || phases.stream().anyMatch(p -> names.contains(p.name()))) return false;
        var merged = new LinkedHashMap<>(profile.groups);
        for (var group : groups.entrySet()) {
            var old = merged.put(group.getKey(), group.getValue());
            if (old != null && !old.equals(group.getValue())) return false;
        }
        if (merged.size() > 32) return false;
        profile.presets.addAll(phases);
        profile.groups.putAll(groups);
        if (!wheel.isEmpty()) {
            profile.wheel.clear();
            profile.wheel.addAll(wheel.stream().distinct().toList());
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
        s.preview = bundle;
        s.status = PhaseSession.tr("check_import", bundle.phases().size());
        return true;
    }

    List<Component> details(PhaseActions ctx) {
        var list = new ArrayList<Component>();
        for (var preset : phases) {
            var line = Component.literal(preset.name() + " · ");
            preset.targets().forEach((gear, setup) -> {
                line.append(gear.item().getDescription());
                if (gear == Gear.TOOL) line.append(" ").append(setup.tool().form().title());
                if (!ctx.profile.get(gear).equals(setup)) line.append(" * ");
            });
            line.append(ctx.preview(preset.targets()).detail());
            list.add(line);
        }
        return list;
    }
}
