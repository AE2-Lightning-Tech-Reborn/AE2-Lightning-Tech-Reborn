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
            ToolSettings.boundedString(0, 32).optionalFieldOf("selected", "").forGetter(HandheldSetup::selected),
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
        if (!current.gun().equals(ModDataComponents.RAILGUN_SETTINGS.getOrDefault(stack, RailgunSettings.DEFAULT))) return false;
        if (gear == Gear.TOOL) {
            var tool = ModDataComponents.TIANGONG.get(stack);
            if (tool == null || tool.a() > ToolSettings.BASE_A && tool.a() != current.tool().a()
                    || !tool.equals(current.tool().forMining(tool.a()))) return false;
        } else if (!ModDataComponents.RAILGUN_SETTINGS.has(stack)) return false;
        return ModDataComponents.PHASE_OWNER.has(stack) || ModDataComponents.MYTHIC_PLAN.has(stack)
                || current.options().keySet().stream().noneMatch(ModuleInventory::mythicOption)
                || ModuleInventory.installed(stack).stream().anyMatch(ModuleInventory::mythic);
    }

    static HandheldSetup getOrCreate(ItemStack stack, Gear gear, PhaseProfile profile, PhaseStorage store) {
        var saved = ModDataComponents.HANDHELD_SETUP.get(stack);
        if (saved != null) return saved;
        var legacy = profile.pendingHandhelds.get(gear);
        if (legacy != null && legacy.matches(stack, gear)) {
            saved = profile.pendingHandhelds.remove(gear);
            store.setDirty();
        } else {
            var tool = ModDataComponents.TIANGONG.getOrDefault(stack, ToolSettings.DEFAULT);
            var gun = ModDataComponents.RAILGUN_SETTINGS.getOrDefault(stack, RailgunSettings.DEFAULT);
            saved = custom(new Setup(tool, Map.of(), Map.of(), gun));
        }
        ModDataComponents.HANDHELD_SETUP.set(stack, saved);
        return saved;
    }
}
