package com.moakiee.ae2lt.tiangong;

import java.util.Map;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

public record HandheldSetup(Setup current, String selected, Optional<Setup> previous) {
    public static final Codec<HandheldSetup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Setup.CODEC.fieldOf("current").forGetter(HandheldSetup::current),
            Codec.string(0, 32).optionalFieldOf("selected", "").forGetter(HandheldSetup::selected),
            Setup.CODEC.optionalFieldOf("previous").forGetter(HandheldSetup::previous)
    ).apply(instance, HandheldSetup::new));

    static HandheldSetup custom(Setup setup) {
        return new HandheldSetup(setup, "", Optional.empty());
    }

    Setup custom() {
        return previous.orElse(current);
    }

    HandheldSetup apply(String name, Setup target) {
        return name.isEmpty() ? custom(target) : new HandheldSetup(target, name, Optional.of(custom()));
    }

    private boolean matches(ItemStack stack, Gear gear) {
        if (!current.gun().equals(stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT))) return false;
        if (gear == Gear.TOOL) {
            var tool = stack.get(ModDataComponents.TIANGONG);
            if (tool == null || tool.a() > ToolSettings.BASE_A && tool.a() != current.tool().a()
                    || !tool.equals(current.tool().forMining(tool.a()))) return false;
        } else if (!stack.has(ModDataComponents.RAILGUN_SETTINGS)) return false;
        return stack.has(ModDataComponents.PHASE_OWNER) || stack.has(ModDataComponents.MYTHIC_PLAN)
                || current.options().keySet().stream().noneMatch(ModuleInventory::mythicOption)
                || ModuleInventory.installed(stack).stream().anyMatch(ModuleInventory::mythic);
    }

    static HandheldSetup getOrCreate(ItemStack stack, Gear gear, PhaseProfile profile, PhaseStorage store) {
        var saved = stack.get(ModDataComponents.HANDHELD_SETUP);
        if (saved != null) return saved;
        var legacy = profile.pendingHandhelds.get(gear);
        if (legacy != null && legacy.matches(stack, gear)) {
            saved = profile.pendingHandhelds.remove(gear);
            store.setDirty();
        } else {
            var tool = stack.getOrDefault(ModDataComponents.TIANGONG, ToolSettings.DEFAULT);
            var gun = stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT);
            saved = custom(new Setup(tool, Map.of(), Map.of(), gun));
        }
        stack.set(ModDataComponents.HANDHELD_SETUP, saved);
        return saved;
    }
}
