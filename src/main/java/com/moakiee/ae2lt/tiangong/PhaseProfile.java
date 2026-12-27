package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.moakiee.ae2lt.item.railgun.RailgunSettings;

public final class PhaseProfile {
    public static final int LIMIT = 16;
    public static final int SHORTCUTS = 8;
    public static final Codec<Gear> GEAR = Codec.STRING.comapFlatMap(key -> Arrays.stream(Gear.values())
            .filter(g -> g.name().equals(key)).findFirst().map(com.mojang.serialization.DataResult::success)
            .orElseGet(() -> com.mojang.serialization.DataResult.error(() -> "Unknown gear " + key)), Gear::name);

    public record Setup(ToolSettings tool, Map<String, Integer> modules, Map<String, String> options, RailgunSettings gun) {
        public static final Setup DEFAULT = new Setup(ToolSettings.DEFAULT, Map.of(), Map.of(), RailgunSettings.DEFAULT);
        public static final Codec<Setup> CODEC = RecordCodecBuilder.create(i -> i.group(
                ToolSettings.CODEC.fieldOf("tool").forGetter(Setup::tool),
                Codec.unboundedMap(ToolSettings.boundedString(1, 160), Codec.intRange(1, 128)).fieldOf("modules").forGetter(Setup::modules),
                Codec.unboundedMap(ToolSettings.boundedString(1, 200), ToolSettings.boundedString(0, 256)).fieldOf("options").forGetter(Setup::options),
                RailgunSettings.CODEC.fieldOf("gun").forGetter(Setup::gun)
        ).apply(i, Setup::new));

        public Setup {
            modules = Map.copyOf(modules);
            options = Map.copyOf(options);
        }

        public Setup tool(ToolSettings next) {
            return new Setup(next, modules, options, gun);
        }
    }

    public static final Codec<Map<Gear, Setup>> LOADOUT = Codec.unboundedMap(GEAR, Setup.CODEC);
    public static final Codec<String> NAME = ToolSettings.boundedString(1, 32);
    public static final Codec<Preset> PRESET = RecordCodecBuilder.create(i -> i.group(
            NAME.fieldOf("name").forGetter(Preset::name),
            GEAR.fieldOf("icon").forGetter(Preset::icon),
            LOADOUT.fieldOf("targets").forGetter(Preset::targets),
            Codec.BOOL.optionalFieldOf("include_form", true).forGetter(Preset::includeForm)
    ).apply(i, Preset::new));

    public record Preset(String name, Gear icon, Map<Gear, Setup> targets, boolean includeForm) {
        public Preset(String name, Gear icon, Map<Gear, Setup> targets) {
            this(name, icon, targets, true);
        }

        public Preset {
            targets = Map.copyOf(targets);
        }

        public Map<Gear, Setup> resolvedTargets(Form currentForm) {
            if (includeForm || !targets.containsKey(Gear.TOOL)) return targets;
            var resolved = new LinkedHashMap<>(targets);
            var saved = resolved.get(Gear.TOOL);
            resolved.put(Gear.TOOL, saved.tool(saved.tool().withForm(currentForm)));
            return Map.copyOf(resolved);
        }
    }

    public static final Codec<PhaseProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            LOADOUT.fieldOf("custom").forGetter(p -> p.custom),
            LOADOUT.fieldOf("current").forGetter(p -> p.current),
            Codec.STRING.fieldOf("selected").forGetter(p -> p.selected),
            ToolSettings.boundedList(PRESET, 0, LIMIT).fieldOf("presets").forGetter(p -> p.presets),
            Codec.unboundedMap(NAME, ToolSettings.boundedList(ToolSettings.boundedString(1, 220), 1, 64))
                    .fieldOf("groups").forGetter(p -> p.groups),
            ToolSettings.boundedList(ToolSettings.boundedString(1, 230), 0, 128).fieldOf("wheel").forGetter(p -> p.wheel),
            Codec.BOOL.optionalFieldOf("save_form", true).forGetter(p -> p.saveForm),
            Codec.unboundedMap(GEAR, HandheldSetup.CODEC).optionalFieldOf("pending_handhelds")
                    .forGetter(profile -> Optional.of(profile.pendingHandhelds))
    ).apply(i, PhaseProfile::new));

    public final Map<Gear, Setup> custom;
    public final Map<Gear, Setup> current;
    public String selected;
    public final List<Preset> presets;
    public final Map<String, List<String>> groups;
    public final List<String> wheel;
    public boolean saveForm;
    final Map<Gear, HandheldSetup> pendingHandhelds = new EnumMap<>(Gear.class);

    public PhaseProfile() {
        this(Map.of(), Map.of(), "", List.of(), Map.of(),
                Arrays.stream(Form.values()).map(form -> "f:" + form.getSerializedName()).toList(), true, Optional.of(Map.of()));
    }

    private PhaseProfile(Map<Gear, Setup> custom, Map<Gear, Setup> current, String selected,
                         List<Preset> presets, Map<String, List<String>> groups, List<String> wheel, boolean saveForm,
                         Optional<Map<Gear, HandheldSetup>> pending) {
        this.custom = new LinkedHashMap<>(custom);
        this.current = new LinkedHashMap<>(current);
        this.selected = selected;
        this.presets = new ArrayList<>(presets);
        this.groups = new LinkedHashMap<>(groups);
        this.wheel = new ArrayList<>(wheel);
        this.saveForm = saveForm;
        if (pending.isPresent()) pendingHandhelds.putAll(pending.get());
        else current.forEach((gear, setup) -> {
            if (gear.armor()) return;
            var initial = HandheldSetup.custom(custom.getOrDefault(gear, setup));
            pendingHandhelds.put(gear, initial.apply(selected, setup));
        });
    }

    boolean assignShortcut(String key, int index) {
        if (index < 0 || index >= SHORTCUTS || index > wheel.size()) return false;
        int old = wheel.indexOf(key);
        if (old == index) return true;
        if (index == wheel.size()) {
            if (old >= 0) return false;
            wheel.add(key);
        } else if (old >= 0) {
            java.util.Collections.swap(wheel, old, index);
        } else {
            // Keep the displaced entry in the list without shifting unrelated bindings.
            if (wheel.size() >= 128) return false;
            wheel.add(wheel.set(index, key));
        }
        return true;
    }

    public Setup get(Gear gear) {
        return current.getOrDefault(gear, Setup.DEFAULT);
    }

    public void edit(Map<Gear, Setup> changes) {
        if (changes.entrySet().stream().allMatch(e -> get(e.getKey()).equals(e.getValue()))) return;
        current.putAll(changes);
        selected = "";
        custom.clear();
        custom.putAll(current);
    }

    public boolean save(Preset preset, int overwrite, boolean select) {
        if (preset.name().isBlank() || preset.name().length() > 32 || preset.targets().isEmpty()) return false;
        for (int i = 0; i < presets.size(); i++) {
            if (i != overwrite && presets.get(i).name().equals(preset.name())) return false;
        }
        if (overwrite == -1 && presets.size() < LIMIT) {
            presets.add(preset);
        } else if (overwrite >= 0 && overwrite < presets.size()) {
            String old = presets.set(overwrite, preset).name();
            wheel.replaceAll(key -> key.equals("p:" + old) ? "p:" + preset.name() : key);
            if (old.equals(selected)) selected = preset.name();
        } else return false;
        if (select) selected = preset.name();
        return true;
    }

    public void delete(int index) {
        String name = presets.remove(index).name();
        wheel.remove("p:" + name);
        if (selected.equals(name)) {
            selected = "";
            custom.clear();
            custom.putAll(current);
        }
    }
}
