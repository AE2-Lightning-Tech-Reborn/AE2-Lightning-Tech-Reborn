package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.moakiee.ae2lt.AE2LightningTech;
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
@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class PhaseTooltip {
    private static final String TAG_BASE = "base";
    private static final String TAG_PRESET = "preset";
    private static final String TAG_PARTIAL = "partial";

    private PhaseTooltip() {}

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var lines = event.getToolTip();
        if (stack.is(ModItems.ENCHANTMENT_MODULE.get())) {
            int books = ModuleInventory.contents(stack).size();
            lines.add(Component.translatable("ae2lt.phase.workbench.books", books, PhaseStorage.CAPACITY)
                    .withStyle(ChatFormatting.AQUA));
            var enchants = PhaseEnchantments.books(List.of(stack));
            int shown = 0;
            for (var entry : enchants.entrySet()) {
                if (shown < 4) {
                    lines.add(Component.literal("  ")
                            .append(entry.getKey().getFullname(entry.getValue()))
                            .withStyle(ChatFormatting.GRAY));
                }
                shown++;
            }
            if (shown > 4) {
                lines.add(Component.literal("  +" + (shown - 4)).withStyle(ChatFormatting.DARK_GRAY));
            }
            lines.add(Component.translatable("ae2lt.phase.tip.enchantment_module").withStyle(ChatFormatting.DARK_GRAY));
        } else if (ModuleInventory.mythic(stack)) {
            lines.add(MythicIntegration.moduleStatsLine(stack).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            lines.add(Component.translatable("ae2lt.phase.tip.mythic_module").withStyle(ChatFormatting.DARK_GRAY));
        } else if (stack.is(ModItems.PHASE_MODULE.get())) {
            lines.add(Component.translatable("ae2lt.phase.tip.phase_module").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.CONSTANT_MINING_MODULE.get())) {
            lines.add(Component.translatable("ae2lt.phase.tip.constant_mining").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.TRIDENT_FORM_MODULE.get())) {
            lines.add(Component.translatable("ae2lt.phase.tip.trident_form").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.RAILGUN_FORM_MODULE.get())) {
            lines.add(Component.translatable("ae2lt.phase.tip.railgun_form").withStyle(ChatFormatting.GRAY));
        }
    }

    static void publishSummary(ItemStack stack, String baseName, String presetName, boolean partial) {
        if ((baseName == null || baseName.isEmpty()) && (presetName == null || presetName.isEmpty())) {
            ModDataComponents.PHASE_SUMMARY.remove(stack);
            return;
        }
        var tag = new CompoundTag();
        if (baseName != null && !baseName.isEmpty()) tag.putString(TAG_BASE, baseName);
        if (presetName != null && !presetName.isEmpty()) tag.putString(TAG_PRESET, presetName);
        if (partial) tag.putBoolean(TAG_PARTIAL, true);
        ModDataComponents.PHASE_SUMMARY.set(stack, tag);
    }

    private static MutableComponent enchantmentLine(ItemStack stack, Enchantment enchantment, int base, boolean active) {
        int level = active && ModDataComponents.MYTHIC_PLAN.has(stack) ? stack.getEnchantmentLevel(enchantment) : base;
        var line = Component.literal("  ").append(enchantment.getFullname(level));
        if (level > base) line.append(Component.literal(" (+" + (level - base) + ")").withStyle(ChatFormatting.GREEN));
        return line;
    }

    public static void append(ItemStack stack, List<Component> lines) {
        boolean isTool = stack.getItem() instanceof TiangongItem;
        boolean isArmor = stack.getItem() instanceof BaseCelestweaveArmorItem;
        boolean isGun = stack.getItem() instanceof ElectromagneticRailgunItem;
        if (!isTool && !isArmor && !isGun) return;

        var summary = ModDataComponents.PHASE_SUMMARY.get(stack);
        var owner = ModDataComponents.PHASE_OWNER.get(stack);
        String baseName = "";
        String presetName = "";
        boolean partial = false;
        if (summary != null) {
            baseName = summary.getString(TAG_BASE);
            presetName = summary.getString(TAG_PRESET);
            partial = summary.getBoolean(TAG_PARTIAL);
        }

        // Owned section: local enchantments and physically installed modules (armor/railgun).
        var ownedLines = new ArrayList<Component>();
        var localEnchants = ModDataComponents.LOCAL_ENCHANTMENTS.getOrDefault(stack, Map.of());
        var effectiveEnchants = PhaseEnchantments.effective(stack);
        for (var entry : localEnchants.entrySet()) {
            boolean active = effectiveEnchants.getOrDefault(entry.getKey(), 0) == entry.getValue();
            ownedLines.add(enchantmentLine(stack, entry.getKey(), entry.getValue(), active).withStyle(ChatFormatting.GRAY));
        }
        var ownedModules = collectPhysicalModules(stack, isArmor, isGun);
        var enchantModule = owner == null && effectiveEnchants.isEmpty()
                ? ModuleInventory.enchantmentModule(stack) : ItemStack.EMPTY;
        int storedBooks = enchantModule.isEmpty() ? 0 : ModuleInventory.contents(enchantModule).size();
        for (var entry : ownedModules.entrySet()) {
            var line = Component.literal("  ")
                    .append(entry.getKey().getDescription())
                    .append(entry.getValue() > 1 ? " ×" + entry.getValue() : "");
            if (storedBooks > 0 && entry.getKey() == ModItems.ENCHANTMENT_MODULE.get()) {
                line.append(" · " + storedBooks + "/" + PhaseStorage.CAPACITY);
            }
            ownedLines.add(line.withStyle(ChatFormatting.GRAY));
        }

        // Shared section: effective shared enchantments, shared modules (beyond owned), mythic gems & affixes.
        var sharedLines = new ArrayList<Component>();
        for (var entry : effectiveEnchants.entrySet()) {
            int eff = entry.getValue();
            int loc = localEnchants.getOrDefault(entry.getKey(), 0);
            if (eff > loc) {
                sharedLines.add(enchantmentLine(stack, entry.getKey(), eff, true).withStyle(ChatFormatting.AQUA));
            }
        }
        var sharedModules = collectSharedModules(stack, isArmor, ownedModules);
        for (var entry : sharedModules.entrySet()) {
            sharedLines.add(Component.literal("  ")
                    .append(entry.getKey().getDescription())
                    .append(entry.getValue() > 1 ? " ×" + entry.getValue() : "")
                    .withStyle(ChatFormatting.AQUA));
        }
        if (ModDataComponents.MYTHIC_PLAN.has(stack) && ModItems.MYTHIC_MODULE != null) {
            MythicIntegration.appendTooltipSummary(stack, sharedLines);
        }

        if (owner == null) {
            ownedLines.addAll(sharedLines);
            if (!presetName.isEmpty()) {
                var status = Component.translatable("ae2lt.phase.tooltip.phase_only", Component.literal(presetName));
                if (partial) status.append(" · ").append(Component.translatable("ae2lt.phase.tooltip.partial_tag"));
                ownedLines.add(status.withStyle(ChatFormatting.DARK_AQUA));
            }
        }
        if (!ownedLines.isEmpty()) {
            lines.add(Component.translatable("ae2lt.phase.tooltip.owned").withStyle(ChatFormatting.GOLD));
            lines.addAll(ownedLines);
        }

        if (owner != null) {
            lines.add(Component.translatable("ae2lt.phase.tooltip.shared").withStyle(ChatFormatting.AQUA));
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
            lines.addAll(sharedLines);
            lines.add(Component.literal("  ")
                    .append(Component.translatable("ae2lt.phase.tooltip.station_only"))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static Map<Item, Integer> collectPhysicalModules(ItemStack stack, boolean isArmor, boolean isGun) {
        var counts = new LinkedHashMap<Item, Integer>();
        for (var module : ModuleInventory.installed(stack)) counts.merge(module.getItem(), module.getCount(), Integer::sum);
        if (isArmor) {
            var physical = ModDataComponents.CELESTWEAVE_MODULES.getOrDefault(stack, CelestweaveModuleContainer.EMPTY);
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

    private static Map<Item, Integer> collectSharedModules(ItemStack stack, boolean isArmor,
                                                           Map<Item, Integer> owned) {
        var effective = new LinkedHashMap<Item, Integer>();
        if (isArmor) {
            var phase = ModDataComponents.PHASE_ARMOR.get(stack);
            if (phase == null) return Map.of();
            for (var mod : phase.modules()) {
                if (!mod.isEmpty()) effective.merge(mod.getItem(), mod.getCount(), Integer::sum);
            }
        } else {
            var phase = ModDataComponents.PHASE_GUN.get(stack);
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
