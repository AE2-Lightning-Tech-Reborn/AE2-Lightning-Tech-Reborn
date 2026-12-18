package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.celestweave.state.CelestweaveModuleContainer;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

/**
 * Renders clear equipment tooltips separating item-owned upgrades from
 * Phase Workstation shared upgrades, including bound base, active phase,
 * shared modules, enchantments, and Apotheosis gem/affix summaries.
 */
public final class PhaseTooltip {
    private static final String TAG_BASE = "base";
    private static final String TAG_PRESET = "preset";
    private static final String TAG_PARTIAL = "partial";

    private PhaseTooltip() {}

    static void publishSummary(ItemStack stack, String baseName, String presetName, boolean partial) {
        if ((baseName == null || baseName.isEmpty()) && (presetName == null || presetName.isEmpty())) {
            stack.remove(ModDataComponents.PHASE_SUMMARY);
            return;
        }
        var tag = new CompoundTag();
        if (baseName != null && !baseName.isEmpty()) tag.putString(TAG_BASE, baseName);
        if (presetName != null && !presetName.isEmpty()) tag.putString(TAG_PRESET, presetName);
        if (partial) tag.putBoolean(TAG_PARTIAL, true);
        stack.set(ModDataComponents.PHASE_SUMMARY, CustomData.of(tag));
    }

    public static void append(ItemStack stack, Item.TooltipContext context, List<Component> lines) {
        boolean isTool = stack.getItem() instanceof TiangongItem;
        boolean isArmor = stack.getItem() instanceof BaseCelestweaveArmorItem;
        boolean isGun = stack.getItem() instanceof ElectromagneticRailgunItem;
        if (!isTool && !isArmor && !isGun) return;

        var summary = stack.get(ModDataComponents.PHASE_SUMMARY);
        var owner = stack.get(ModDataComponents.PHASE_OWNER);
        String baseName = "";
        String presetName = "";
        boolean partial = false;
        if (summary != null) {
            var tag = summary.copyTag();
            baseName = tag.getString(TAG_BASE);
            presetName = tag.getString(TAG_PRESET);
            partial = tag.getBoolean(TAG_PARTIAL);
        }

        // Owned section: local enchantments and physically installed modules (armor/railgun).
        var ownedLines = new ArrayList<Component>();
        var localEnchants = stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (var entry : localEnchants.entrySet()) {
            ownedLines.add(Component.literal("  ")
                    .append(Enchantment.getFullname(entry.getKey(), entry.getIntValue()))
                    .withStyle(ChatFormatting.GRAY));
        }
        var ownedModules = collectPhysicalModules(stack, isArmor, isGun);
        for (var entry : ownedModules.entrySet()) {
            ownedLines.add(Component.literal("  ")
                    .append(entry.getKey().getDescription())
                    .append(entry.getValue() > 1 ? " ×" + entry.getValue() : "")
                    .withStyle(ChatFormatting.GRAY));
        }

        // Shared section: effective shared enchantments, shared modules (beyond owned), mythic gems & affixes.
        var sharedLines = new ArrayList<Component>();
        var effectiveEnchants = PhaseEnchantments.effective(stack);
        for (var entry : effectiveEnchants.entrySet()) {
            int eff = entry.getIntValue();
            int loc = localEnchants.getLevel(entry.getKey());
            if (eff > loc) {
                sharedLines.add(Component.literal("  ")
                        .append(Enchantment.getFullname(entry.getKey(), eff))
                        .withStyle(ChatFormatting.AQUA));
            }
        }
        var sharedModules = collectSharedModules(stack, isArmor, isGun, ownedModules);
        for (var entry : sharedModules.entrySet()) {
            sharedLines.add(Component.literal("  ")
                    .append(entry.getKey().getDescription())
                    .append(entry.getValue() > 1 ? " ×" + entry.getValue() : "")
                    .withStyle(ChatFormatting.AQUA));
        }
        if ((isTool || isGun) && ModItems.MYTHIC_MODULE != null) {
            MythicIntegration.appendTooltipSummary(stack, context, sharedLines);
        }

        if (!ownedLines.isEmpty()) {
            lines.add(Component.translatable("ae2lt.phase.tooltip.owned").withStyle(ChatFormatting.GOLD));
            lines.addAll(ownedLines);
        }

        boolean showSharedSection = owner != null || !sharedLines.isEmpty() || !baseName.isEmpty() || !presetName.isEmpty();
        if (showSharedSection) {
            lines.add(Component.translatable("ae2lt.phase.tooltip.shared").withStyle(ChatFormatting.AQUA));
            if (owner != null) {
                var baseLabel = baseName.isEmpty() ? owner.toString().substring(0, 8) : baseName;
                var phaseLabel = presetName.isEmpty()
                        ? Component.translatable("ae2lt.phase.custom")
                        : Component.literal(presetName);
                var statusLine = Component.literal("  ")
                        .append(Component.translatable("ae2lt.phase.tooltip.binding", baseLabel, phaseLabel));
                if (partial) {
                    statusLine.append(" · ").append(Component.translatable("ae2lt.phase.tooltip.partial_tag"));
                }
                lines.add(statusLine.withStyle(ChatFormatting.DARK_AQUA));
            } else if (isTool && !presetName.isEmpty()) {
                var statusLine = Component.literal("  ")
                        .append(Component.translatable("ae2lt.phase.tooltip.phase_only", Component.literal(presetName)));
                if (partial) {
                    statusLine.append(" · ").append(Component.translatable("ae2lt.phase.tooltip.partial_tag"));
                }
                lines.add(statusLine.withStyle(ChatFormatting.DARK_AQUA));
            }
            lines.addAll(sharedLines);
            lines.add(Component.literal("  ")
                    .append(Component.translatable("ae2lt.phase.tooltip.station_only"))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static Map<Item, Integer> collectPhysicalModules(ItemStack stack, boolean isArmor, boolean isGun) {
        var counts = new LinkedHashMap<Item, Integer>();
        if (isArmor) {
            var physical = stack.getOrDefault(ModDataComponents.CELESTWEAVE_MODULES.get(), CelestweaveModuleContainer.EMPTY);
            for (var mod : physical.modules()) {
                if (!mod.isEmpty()) counts.merge(mod.getItem(), mod.getCount(), Integer::sum);
            }
        } else if (isGun) {
            var physical = RailgunModuleStorage.entryData(stack);
            for (var mod : physical.entries()) {
                if (!mod.isEmpty()) counts.merge(mod.getItem(), mod.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    private static Map<Item, Integer> collectSharedModules(ItemStack stack, boolean isArmor, boolean isGun,
                                                           Map<Item, Integer> owned) {
        var effective = new LinkedHashMap<Item, Integer>();
        if (isArmor) {
            var phase = stack.get(ModDataComponents.PHASE_ARMOR);
            if (phase == null) return Map.of();
            for (var mod : phase.modules()) {
                if (!mod.isEmpty()) effective.merge(mod.getItem(), mod.getCount(), Integer::sum);
            }
        } else if (isGun) {
            var phase = stack.get(ModDataComponents.PHASE_GUN);
            if (phase == null) return Map.of();
            for (var mod : phase.entries()) {
                if (!mod.isEmpty()) effective.merge(mod.getItem(), mod.getCount(), Integer::sum);
            }
        } else {
            var phase = stack.get(ModDataComponents.PHASE_GUN);
            if (phase == null) return Map.of();
            for (var mod : phase.entries()) {
                if (!mod.isEmpty()) effective.merge(mod.getItem(), mod.getCount(), Integer::sum);
            }
        }
        var shared = new LinkedHashMap<Item, Integer>();
        for (var entry : effective.entrySet()) {
            int extra = entry.getValue() - owned.getOrDefault(entry.getKey(), 0);
            if (extra > 0) shared.put(entry.getKey(), extra);
        }
        return shared;
    }
}
