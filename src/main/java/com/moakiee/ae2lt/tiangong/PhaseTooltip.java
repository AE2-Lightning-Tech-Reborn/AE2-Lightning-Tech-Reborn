package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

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
@EventBusSubscriber(modid = "ae2lt")
public final class PhaseTooltip {
    private static final String TAG_BASE = "base";
    private static final String TAG_PRESET = "preset";
    private static final String TAG_PARTIAL = "partial";

    public record EnchantEntry(Component name, int bonus) {}

    public record ModuleEntry(Component name, int count, int storedBooks) {}

    public record Snapshot(
            boolean bound,
            String baseName,
            String presetName,
            boolean partial,
            boolean equipmentBook,
            boolean sealedMythic,
            List<EnchantEntry> ownedEnchants,
            List<ModuleEntry> ownedModules,
            List<EnchantEntry> sharedEnchants,
            List<ModuleEntry> sharedModules,
            int mythicStrength,
            int mythicActiveGems,
            int mythicSockets,
            boolean firmament,
            List<Component> mythicGems,
            List<Component> mythicAffixes) {
        public boolean hasOwned() {
            return equipmentBook || sealedMythic || !ownedEnchants.isEmpty() || !ownedModules.isEmpty();
        }

        public boolean hasShared() {
            return !sharedEnchants.isEmpty() || !sharedModules.isEmpty() || hasMythic();
        }

        public boolean hasMythic() {
            return mythicStrength > 0 && (!mythicGems.isEmpty() || !mythicAffixes.isEmpty());
        }

        public boolean hasDetails() {
            return hasOwned() || hasShared();
        }
    }

    private PhaseTooltip() {}

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var lines = event.getToolTip();
        if (stack.is(ModItems.MODULE_ENCHANTMENT)) {
            int books = ModuleInventory.contents(stack).size();
            lines.add(Component.translatable("ae2lt.phase.workbench.books", books, PhaseStorage.CAPACITY)
                    .withStyle(ChatFormatting.AQUA));
            var enchants = PhaseEnchantments.books(List.of(stack));
            int shown = 0;
            for (var entry : enchants.entrySet()) {
                if (shown < 4) {
                    lines.add(Component.literal("  ")
                            .append(Enchantment.getFullname(entry.getKey(), entry.getIntValue()))
                            .withStyle(ChatFormatting.GRAY));
                }
                shown++;
            }
            if (shown > 4) {
                lines.add(Component.literal("  +" + (shown - 4)).withStyle(ChatFormatting.DARK_GRAY));
            }
            lines.add(Component.translatable("ae2lt.phase.tip.module_enchantment").withStyle(ChatFormatting.DARK_GRAY));
        } else if (ModuleInventory.mythic(stack)) {
            lines.add(MythicIntegration.moduleStatsLine(stack).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            for (var tip : MythicIntegration.moduleTips(stack)) lines.add(tip.copy().withStyle(ChatFormatting.DARK_GRAY));
        } else if (stack.is(ModItems.MODULE_PHASE)) {
            lines.add(Component.translatable("ae2lt.phase.tip.module_phase").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.MODULE_CONSTANT_MINING)) {
            lines.add(Component.translatable("ae2lt.phase.tip.constant_mining").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.MODULE_TRIDENT_FORM)) {
            lines.add(Component.translatable("ae2lt.phase.tip.trident_form").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.MODULE_MACE_FORM)) {
            lines.add(Component.translatable("ae2lt.phase.tip.mace_form").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.MODULE_RAILGUN_FORM)) {
            lines.add(Component.translatable("ae2lt.phase.tip.railgun_form").withStyle(ChatFormatting.GRAY));
        }
    }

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

    private static MutableComponent enchantmentLine(ItemStack stack, Holder<Enchantment> enchantment, int base, boolean active) {
        int level = active && stack.has(ModDataComponents.MYTHIC_PLAN) ? stack.getEnchantmentLevel(enchantment) : base;
        var line = Component.literal("  ").append(Enchantment.getFullname(enchantment, level));
        if (level > base) line.append(Component.literal(" (+" + (level - base) + ")").withStyle(ChatFormatting.GREEN));
        return line;
    }

    public static Snapshot inspect(ItemStack stack) {
        boolean isTool = stack.getItem() instanceof TiangongItem;
        boolean isArmor = stack.getItem() instanceof BaseCelestweaveArmorItem;
        boolean isGun = stack.getItem() instanceof ElectromagneticRailgunItem;
        if (!isTool && !isArmor && !isGun) return null;

        var summary = stack.get(ModDataComponents.PHASE_SUMMARY);
        var owner = stack.get(ModDataComponents.PHASE_OWNER);
        String baseName = "";
        String presetName = "";
        boolean partial = false;
        if (summary != null) {
            var tag = summary.copyTag();
            baseName = tag.getStringOr(TAG_BASE, "");
            presetName = tag.getStringOr(TAG_PRESET, "");
            partial = tag.getBooleanOr(TAG_PARTIAL, false);
        }
        String resolvedBase = owner == null ? "" : baseName.isEmpty() ? owner.toString().substring(0, 8) : baseName;

        var ownedEnchants = new ArrayList<EnchantEntry>();
        var equipmentBook = PhaseEnchantments.equipmentBook(stack);
        var localEnchants = stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
        var effectiveEnchants = PhaseEnchantments.effective(stack);
        for (var entry : localEnchants.entrySet()) {
            boolean active = effectiveEnchants.getLevel(entry.getKey()) == entry.getIntValue();
            int base = entry.getIntValue();
            int level = active && stack.has(ModDataComponents.MYTHIC_PLAN) ? stack.getEnchantmentLevel(entry.getKey()) : base;
            ownedEnchants.add(new EnchantEntry(Enchantment.getFullname(entry.getKey(), level), Math.max(0, level - base)));
        }

        var ownedModulesMap = collectPhysicalModules(stack, isArmor, isGun);
        var enchantModule = owner == null && effectiveEnchants.isEmpty()
                ? ModuleInventory.enchantmentModule(stack) : ItemStack.EMPTY;
        int storedBooks = enchantModule.isEmpty() ? 0 : ModuleInventory.contents(enchantModule).size();
        var ownedModules = new ArrayList<ModuleEntry>();
        for (var entry : ownedModulesMap.entrySet()) {
            int books = entry.getKey() == ModItems.MODULE_ENCHANTMENT.get() ? storedBooks : 0;
            ownedModules.add(new ModuleEntry(Gear.label(entry.getKey()), entry.getValue(), books));
        }

        var sharedEnchants = new ArrayList<EnchantEntry>();
        for (var entry : effectiveEnchants.entrySet()) {
            int eff = entry.getIntValue();
            int loc = localEnchants.getLevel(entry.getKey());
            if (eff > loc) {
                int level = stack.has(ModDataComponents.MYTHIC_PLAN) ? stack.getEnchantmentLevel(entry.getKey()) : eff;
                var destination = equipmentBook.getLevel(entry.getKey()) >= eff ? ownedEnchants : sharedEnchants;
                destination.add(new EnchantEntry(Enchantment.getFullname(entry.getKey(), level), Math.max(0, level - eff)));
            }
        }
        var sharedModulesMap = collectSharedModules(stack, isArmor, ownedModulesMap);
        var sharedModules = new ArrayList<ModuleEntry>();
        for (var entry : sharedModulesMap.entrySet()) {
            sharedModules.add(new ModuleEntry(Gear.label(entry.getKey()), entry.getValue(), 0));
        }

        int mythicStrength = 0;
        int mythicActiveGems = 0;
        int mythicSockets = 0;
        boolean firmament = false;
        List<Component> mythicGems = List.of();
        List<Component> mythicAffixes = List.of();
        if (stack.has(ModDataComponents.MYTHIC_PLAN) && ModItems.MODULE_MYTHIC_ENHANCEMENT != null) {
            var mythic = MythicIntegration.projectionSummary(stack);
            if (mythic != null) {
                mythicStrength = mythic.strengthPercent();
                mythicActiveGems = mythic.activeGems();
                mythicSockets = mythic.displaySockets();
                firmament = mythic.firmament();
                mythicGems = mythic.gems();
                mythicAffixes = mythic.affixes();
            }
        }

        if (owner == null) {
            ownedEnchants.addAll(sharedEnchants);
            ownedModules.addAll(sharedModules);
            sharedEnchants = new ArrayList<>();
            sharedModules = new ArrayList<>();
        }

        return new Snapshot(
                owner != null,
                resolvedBase,
                presetName,
                partial,
                !equipmentBook.isEmpty(),
                stack.has(ModDataComponents.SEALED_MYTHIC),
                List.copyOf(ownedEnchants),
                List.copyOf(ownedModules),
                List.copyOf(sharedEnchants),
                List.copyOf(sharedModules),
                mythicStrength,
                mythicActiveGems,
                mythicSockets,
                firmament,
                mythicGems,
                mythicAffixes);
    }

    public static void append(ItemStack stack, Item.TooltipContext context, java.util.function.Consumer<Component> out) {
        var lines = new ArrayList<Component>();
        append(stack, context, lines);
        lines.forEach(out);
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
            baseName = tag.getStringOr(TAG_BASE, "");
            presetName = tag.getStringOr(TAG_PRESET, "");
            partial = tag.getBooleanOr(TAG_PARTIAL, false);
        }

        // Owned section: local enchantments and physically installed modules (armor/railgun).
        var ownedLines = new ArrayList<Component>();
        var equipmentBook = PhaseEnchantments.equipmentBook(stack);
        if (!equipmentBook.isEmpty()) ownedLines.add(PhaseSession.tr("sealed_book").copy().withStyle(ChatFormatting.GOLD));
        if (stack.has(ModDataComponents.SEALED_MYTHIC)) ownedLines.add(PhaseSession.tr("sealed_mythic").copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        var localEnchants = stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
        var effectiveEnchants = PhaseEnchantments.effective(stack);
        for (var entry : localEnchants.entrySet()) {
            boolean active = effectiveEnchants.getLevel(entry.getKey()) == entry.getIntValue();
            ownedLines.add(enchantmentLine(stack, entry.getKey(), entry.getIntValue(), active).withStyle(ChatFormatting.GRAY));
        }
        var ownedModules = collectPhysicalModules(stack, isArmor, isGun);
        var enchantModule = owner == null && effectiveEnchants.isEmpty()
                ? ModuleInventory.enchantmentModule(stack) : ItemStack.EMPTY;
        int storedBooks = enchantModule.isEmpty() ? 0 : ModuleInventory.contents(enchantModule).size();
        for (var entry : ownedModules.entrySet()) {
            var line = Component.literal("  ")
                    .append(Gear.label(entry.getKey()))
                    .append(entry.getValue() > 1 ? " ×" + entry.getValue() : "");
            if (storedBooks > 0 && entry.getKey() == ModItems.MODULE_ENCHANTMENT.get()) {
                line.append(" · " + storedBooks + "/" + PhaseStorage.CAPACITY);
            }
            ownedLines.add(line.withStyle(ChatFormatting.GRAY));
        }

        // Shared section: effective shared enchantments, shared modules (beyond owned), mythic gems & affixes.
        var sharedLines = new ArrayList<Component>();
        for (var entry : effectiveEnchants.entrySet()) {
            int eff = entry.getIntValue();
            int loc = localEnchants.getLevel(entry.getKey());
            if (eff > loc && (owner == null || equipmentBook.getLevel(entry.getKey()) >= eff)) {
                ownedLines.add(enchantmentLine(stack, entry.getKey(), eff, true).withStyle(ChatFormatting.GRAY));
            } else if (eff > loc) {
                sharedLines.add(enchantmentLine(stack, entry.getKey(), eff, true).withStyle(ChatFormatting.AQUA));
            }
        }
        var sharedModules = collectSharedModules(stack, isArmor, ownedModules);
        for (var entry : sharedModules.entrySet()) {
            sharedLines.add(Component.literal("  ")
                    .append(Gear.label(entry.getKey()))
                    .append(entry.getValue() > 1 ? " ×" + entry.getValue() : "")
                    .withStyle(ChatFormatting.AQUA));
        }
        if (stack.has(ModDataComponents.MYTHIC_PLAN) && ModItems.MODULE_MYTHIC_ENHANCEMENT != null) {
            MythicIntegration.appendTooltipSummary(stack, context, sharedLines);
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

    private static Map<Item, Integer> collectSharedModules(ItemStack stack, boolean isArmor,
                                                           Map<Item, Integer> owned) {
        var effective = new LinkedHashMap<Item, Integer>();
        if (isArmor) {
            var phase = stack.get(ModDataComponents.PHASE_ARMOR);
            if (phase == null) return Map.of();
            for (var mod : phase.modules()) {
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
