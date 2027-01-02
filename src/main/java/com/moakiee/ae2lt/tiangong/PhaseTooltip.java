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
            MythicSummary mythic) {
        public boolean hasOwned() {
            return equipmentBook || sealedMythic || !ownedEnchants.isEmpty() || !ownedModules.isEmpty() || !bound && mythic != null;
        }

        public boolean hasShared() {
            return !sharedEnchants.isEmpty() || !sharedModules.isEmpty() || bound && mythic != null;
        }

        public boolean hasDetails() {
            return hasOwned() || hasShared();
        }
    }

    public record MythicSummary(boolean firmament, int strengthPercent, int sockets, List<Component> gems, List<Component> affixes) {}

    private PhaseTooltip() {}

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var lines = event.getToolTip();
        if (stack.is(ModItems.MODULE_ENCHANTMENT.get())) {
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
            lines.add(Component.translatable("ae2lt.phase.tip.module_enchantment").withStyle(ChatFormatting.DARK_GRAY));
        } else if (ModuleInventory.mythic(stack)) {
            lines.add(MythicIntegration.moduleStatsLine(stack).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            for (var tip : MythicIntegration.moduleTips(stack)) {
                lines.add(tip.copy().withStyle(ChatFormatting.DARK_GRAY));
            }
        } else if (stack.is(ModItems.MODULE_PHASE.get())) {
            lines.add(Component.translatable("ae2lt.phase.tip.module_phase").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.MODULE_CONSTANT_MINING.get())) {
            lines.add(Component.translatable("ae2lt.phase.tip.constant_mining").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.MODULE_TRIDENT_FORM.get())) {
            lines.add(Component.translatable("ae2lt.phase.tip.trident_form").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ModItems.MODULE_RAILGUN_FORM.get())) {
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

    private static EnchantEntry enchantment(ItemStack stack, Enchantment enchantment, int base, boolean active) {
        int level = active && ModDataComponents.MYTHIC_PLAN.has(stack) ? stack.getEnchantmentLevel(enchantment) : base;
        return new EnchantEntry(enchantment.getFullname(level), Math.max(0, level - base));
    }

    public static Snapshot inspect(ItemStack stack) {
        boolean isTool = stack.getItem() instanceof TiangongItem;
        boolean isArmor = stack.getItem() instanceof BaseCelestweaveArmorItem;
        boolean isGun = stack.getItem() instanceof ElectromagneticRailgunItem;
        if (!isTool && !isArmor && !isGun) return null;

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

        if (owner != null && baseName.isEmpty()) baseName = owner.toString().substring(0, 8);
        var ownedEnchants = new ArrayList<EnchantEntry>();
        var sharedEnchants = new ArrayList<EnchantEntry>();
        var equipmentBook = PhaseEnchantments.equipmentBook(stack);
        var local = ModDataComponents.LOCAL_ENCHANTMENTS.getOrDefault(stack, Map.of());
        var effective = PhaseEnchantments.effective(stack);
        local.forEach((enchant, level) -> ownedEnchants.add(enchantment(stack, enchant, level,
                level.equals(effective.get(enchant)))));
        effective.forEach((enchant, level) -> {
            if (level > local.getOrDefault(enchant, 0)) {
                var destination = equipmentBook.getOrDefault(enchant, 0) >= level ? ownedEnchants : sharedEnchants;
                destination.add(enchantment(stack, enchant, level, true));
            }
        });

        var physical = collectPhysicalModules(stack, isArmor, isGun);
        var enchantModule = owner == null && effective.isEmpty()
                ? ModuleInventory.enchantmentModule(stack) : ItemStack.EMPTY;
        int storedBooks = enchantModule.isEmpty() ? 0 : ModuleInventory.contents(enchantModule).size();
        var ownedModules = new ArrayList<ModuleEntry>();
        var sharedModules = new ArrayList<ModuleEntry>();
        physical.forEach((item, count) -> ownedModules.add(new ModuleEntry(item.getDescription(), count,
                item == ModItems.MODULE_ENCHANTMENT.get() ? storedBooks : 0)));
        collectSharedModules(stack, isArmor, physical).forEach((item, count) ->
                sharedModules.add(new ModuleEntry(item.getDescription(), count, 0)));

        if (owner == null) {
            ownedEnchants.addAll(sharedEnchants);
            ownedModules.addAll(sharedModules);
            sharedEnchants.clear();
            sharedModules.clear();
        }
        var mythic = ModItems.MODULE_MYTHIC_ENHANCEMENT != null && ModDataComponents.MYTHIC_PLAN.has(stack)
                ? MythicIntegration.projectionSummary(stack) : null;
        return new Snapshot(owner != null, baseName, presetName, partial,
                !equipmentBook.isEmpty(), ModDataComponents.SEALED_MYTHIC.has(stack),
                List.copyOf(ownedEnchants), List.copyOf(ownedModules),
                List.copyOf(sharedEnchants), List.copyOf(sharedModules), mythic);
    }

    public static void append(ItemStack stack, List<Component> lines) {
        var info = inspect(stack);
        if (info == null) return;
        if (info.hasOwned() || !info.bound() && !info.presetName().isEmpty()) {
            lines.add(Component.translatable("ae2lt.phase.tooltip.owned").withStyle(ChatFormatting.GOLD));
            if (info.equipmentBook()) lines.add(Component.literal("  ").append(PhaseSession.tr("sealed_book")).withStyle(ChatFormatting.GOLD));
            if (info.sealedMythic()) lines.add(Component.literal("  ").append(PhaseSession.tr("sealed_mythic")).withStyle(ChatFormatting.LIGHT_PURPLE));
            appendEntries(lines, info.ownedEnchants(), info.ownedModules(), ChatFormatting.GRAY);
            if (!info.bound()) appendMythic(lines, info.mythic());
        }
        if (info.bound()) {
            lines.add(Component.translatable("ae2lt.phase.tooltip.shared").withStyle(ChatFormatting.AQUA));
        }
        if (info.bound() || !info.presetName().isEmpty()) {
            var phase = info.presetName().isEmpty() ? Component.translatable("ae2lt.phase.custom")
                    : Component.literal(info.presetName());
            var status = info.bound() ? Component.literal("  ")
                    .append(Component.translatable("ae2lt.phase.tooltip.binding", info.baseName(), phase))
                    : Component.translatable("ae2lt.phase.tooltip.phase_only", phase);
            if (info.partial()) status.append(" · ").append(Component.translatable("ae2lt.phase.tooltip.partial_tag"));
            lines.add(status.withStyle(ChatFormatting.DARK_AQUA));
        }
        if (info.bound()) {
            appendEntries(lines, info.sharedEnchants(), info.sharedModules(), ChatFormatting.AQUA);
            appendMythic(lines, info.mythic());
            lines.add(Component.literal("  ").append(Component.translatable("ae2lt.phase.tooltip.station_only"))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static void appendEntries(List<Component> lines, List<EnchantEntry> enchants,
                                      List<ModuleEntry> modules, ChatFormatting color) {
        for (var entry : enchants) {
            var line = Component.literal("  ").append(entry.name());
            if (entry.bonus() > 0) {
                line.append(Component.literal(" (+" + entry.bonus() + ")").withStyle(ChatFormatting.GREEN));
            }
            lines.add(line.withStyle(color));
        }
        for (var entry : modules) {
            var line = Component.literal("  ").append(entry.name());
            if (entry.count() > 1) line.append(" ×" + entry.count());
            if (entry.storedBooks() > 0) line.append(" · " + entry.storedBooks() + "/" + PhaseStorage.CAPACITY);
            lines.add(line.withStyle(color));
        }
    }

    private static void appendMythic(List<Component> lines, MythicSummary info) {
        if (info == null) return;
        lines.add(Component.literal("  ").append(PhaseSession.tr(
                info.firmament() ? "tooltip.firmament_header" : "tooltip.mythic_header", info.strengthPercent(),
                info.gems().size(), info.sockets(), info.affixes().size())).withStyle(ChatFormatting.LIGHT_PURPLE));
        for (var gem : info.gems()) lines.add(Component.literal("    ").append(gem).withStyle(ChatFormatting.AQUA));
        for (var affix : info.affixes()) lines.add(Component.literal("    ").append(affix).withStyle(ChatFormatting.LIGHT_PURPLE));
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
