package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.GrindstoneEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class PhaseEnchantments {
    private static final Set<String> RAILGUN_ENCHANTMENTS = Set.of("minecraft:looting",
            "apotheosis:scavenger", "apotheosis:knowledge");

    private PhaseEnchantments() {}

    public static String key(Enchantment enchantment) {
        var loc = ForgeRegistries.ENCHANTMENTS.getKey(enchantment);
        return loc == null ? "" : loc.toString();
    }

    static Enchantment lookup(String id) {
        var location = ResourceLocation.tryParse(id);
        return location == null ? null : ForgeRegistries.ENCHANTMENTS.getValue(location);
    }

    static Component label(String id, int level) {
        var enchantment = lookup(id);
        return enchantment == null ? Component.literal(id + " ≥ " + level)
                : enchantment.getFullname(level).copy().withStyle(ChatFormatting.WHITE);
    }

    public static Map<String, Enchantment> index(Map<Enchantment, Integer> source) {
        var result = new LinkedHashMap<String, Enchantment>();
        for (var entry : source.keySet()) {
            String k = key(entry);
            if (!k.isEmpty()) result.put(k, entry);
        }
        return result;
    }

    public static Map<Enchantment, Integer> tagEnchantments(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isEnchanted()) return Map.of();
        return EnchantmentHelper.deserializeEnchantments(stack.getEnchantmentTags());
    }

    public static Map<Enchantment, Integer> books(List<ItemStack> originals) {
        var levels = new LinkedHashMap<Enchantment, Integer>();
        for (var stack : originals) {
            if (stack.is(ModItems.ENCHANTMENT_MODULE.get())) {
                var legacy = ModDataComponents.LOCAL_ENCHANTMENTS.getOrDefault(stack, Map.of());
                for (var entry : legacy.entrySet()) levels.merge(entry.getKey(), entry.getValue(), Math::max);
                for (var book : ModuleInventory.contents(stack)) addBook(levels, book);
            } else addBook(levels, stack);
        }
        return Map.copyOf(levels);
    }

    private static void addBook(Map<Enchantment, Integer> levels, ItemStack book) {
        var stored = EnchantedBookItem.getEnchantments(book);
        if (stored.isEmpty()) return;
        for (var entry : EnchantmentHelper.deserializeEnchantments(stored).entrySet()) {
            levels.merge(entry.getKey(), entry.getValue(), Math::max);
        }
    }

    public static boolean supports(Gear gear, Form form, Enchantment enchantment) {
        if (enchantment == null) return false;
        if (gear == Gear.GUN || gear == Gear.TOOL && form == Form.RAILGUN) {
            return RAILGUN_ENCHANTMENTS.contains(key(enchantment));
        }
        if (gear != Gear.TOOL) return enchantment.canEnchant(gear.item().getDefaultInstance());
        if (form == Form.AUTO) {
            for (Form candidate : ToolSettings.MINING) {
                var sample = candidate.item().getDefaultInstance();
                if (enchantment.canEnchant(sample) || sample.canApplyAtEnchantingTable(enchantment)) return true;
            }
            return false;
        }
        var sample = form.item().getDefaultInstance();
        return enchantment.canEnchant(sample) || sample.canApplyAtEnchantingTable(enchantment);
    }

    public static Map<Enchantment, Integer> resolve(Gear gear, ToolSettings tool,
                                                    Map<Enchantment, Integer> available,
                                                    Map<Enchantment, Integer> local) {
        return resolve(gear, tool, available, local, Map.of());
    }

    /**
     * @param fixed enchantments the item carries itself, which stay whatever the bank offers; a bank
     *              enchantment that excludes one of them is left out, as an anvil would refuse it
     */
    public static Map<Enchantment, Integer> resolve(Gear gear, ToolSettings tool,
                                                    Map<Enchantment, Integer> available,
                                                    Map<Enchantment, Integer> local,
                                                    Map<Enchantment, Integer> fixed) {
        var result = new LinkedHashMap<>(local);
        result.keySet().removeIf(enchantment -> !supports(gear, tool.form(), enchantment));
        for (String id : tool.enabled()) {
            if (id.startsWith("!")) result.keySet().removeIf(e -> key(e).equals(id.substring(1)));
        }
        for (var entry : available.entrySet()) {
            var enchant = entry.getKey();
            if (!tool.enabled().contains(key(enchant)) || !supports(gear, tool.form(), enchant)) continue;
            if (fixed.keySet().stream().anyMatch(old -> !old.equals(enchant) && !old.isCompatibleWith(enchant)))
                continue;
            result.keySet().removeIf(old -> !old.equals(enchant) && !old.isCompatibleWith(enchant));
            result.merge(enchant, entry.getValue(), Math::max);
        }
        return Map.copyOf(result);
    }

    static boolean legacy(ItemStack stack) {
        return stack.getItem() instanceof BaseCelestweaveArmorItem || stack.getItem() instanceof ElectromagneticRailgunItem;
    }

    static void seal(ItemStack stack) {
        if (ModDataComponents.SEALED_ENCHANTMENTS.has(stack)) return;
        var original = tagEnchantments(stack);
        ModDataComponents.SEALED_ENCHANTMENTS.set(stack, original);
        if (!original.isEmpty()) EnchantmentHelper.setEnchantments(Map.of(), stack);
    }

    static void restore(ItemStack stack) {
        if (!ModDataComponents.SEALED_ENCHANTMENTS.has(stack)) return;
        var original = ModDataComponents.SEALED_ENCHANTMENTS.getOrDefault(stack, Map.of());
        ModDataComponents.SEALED_ENCHANTMENTS.remove(stack);
        ModDataComponents.PHASE_ENCHANTMENTS.remove(stack);
        if (!original.isEmpty()) EnchantmentHelper.setEnchantments(original, stack);
    }

    public static Map<Enchantment, Integer> equipmentBook(ItemStack stack) {
        return ModDataComponents.SEALED_ENCHANTMENTS.getOrDefault(stack, Map.of());
    }

    static Map<Enchantment, Integer> withEquipmentBook(ItemStack stack, List<ItemStack> stock, Map<Enchantment, Integer> books) {
        var original = ModDataComponents.SEALED_ENCHANTMENTS.has(stack)
                ? ModDataComponents.SEALED_ENCHANTMENTS.getOrDefault(stack, Map.of())
                : tagEnchantments(stack);
        if (original.isEmpty() || stock.stream().noneMatch(item -> item.is(ModItems.ENCHANTMENT_MODULE.get()))) return books;
        Map<Enchantment, Integer> combined = null;
        for (var entry : original.entrySet()) {
            if (books.getOrDefault(entry.getKey(), 0) >= entry.getValue()) continue;
            if (combined == null) combined = new LinkedHashMap<>(books);
            combined.merge(entry.getKey(), entry.getValue(), Math::max);
        }
        return combined == null ? books : Map.copyOf(combined);
    }

    public static void migrate(ItemStack stack) {
        if (ModDataComponents.SEALED_ENCHANTMENTS.has(stack) || !ModDataComponents.LOCAL_ENCHANTMENTS.has(stack)) return;
        if (!(stack.getItem() instanceof TiangongItem) && !legacy(stack)) return;
        var old = tagEnchantments(stack);
        if (!old.isEmpty()) {
            var merged = new LinkedHashMap<>(ModDataComponents.LOCAL_ENCHANTMENTS.getOrDefault(stack, Map.of()));
            for (var entry : old.entrySet()) merged.merge(entry.getKey(), entry.getValue(), Math::max);
            ModDataComponents.LOCAL_ENCHANTMENTS.set(stack, Map.copyOf(merged));
            EnchantmentHelper.setEnchantments(Map.of(), stack);
        }
    }

    public static Map<Enchantment, Integer> effective(ItemStack stack) {
        var gear = Gear.of(stack);
        if (gear != null && !gear.hasCore(stack)) return Map.of();
        var source = ModDataComponents.PHASE_ENCHANTMENTS.getOrDefault(stack,
                ModDataComponents.LOCAL_ENCHANTMENTS.getOrDefault(stack, Map.of()));
        if (gear == Gear.TOOL && source.isEmpty() && !ModDataComponents.SEALED_ENCHANTMENTS.has(stack)) {
            source = tagEnchantments(stack);
        }
        if (stack.getItem() instanceof ElectromagneticRailgunItem
                || stack.getItem() instanceof TiangongItem && Form.of(stack) == Form.RAILGUN) {
            var result = new LinkedHashMap<Enchantment, Integer>();
            for (var entry : source.entrySet()) {
                if (supports(stack.getItem() instanceof TiangongItem ? Gear.TOOL : Gear.GUN,
                        Form.RAILGUN, entry.getKey())) result.put(entry.getKey(), entry.getValue());
            }
            return Map.copyOf(result);
        }
        return source;
    }

    /** Merges native tag enchantments with phase/local enchantments for Item#getAllEnchantments on legacy gear. */
    public static Map<Enchantment, Integer> mergeWithNative(ItemStack stack, Map<Enchantment, Integer> base) {
        var phase = effective(stack);
        if (phase.isEmpty()) return base;
        var merged = new LinkedHashMap<>(base);
        for (var entry : phase.entrySet()) merged.merge(entry.getKey(), entry.getValue(), Math::max);
        return merged;
    }

    /** Returns a disposable native-enchantment view for helpers that read item NBT directly. */
    public static ItemStack attackSource(ItemStack stack) {
        if (stack.isEmpty() || !legacy(stack) && !(stack.getItem() instanceof TiangongItem)) return stack;
        var source = stack.copy();
        var merged = new LinkedHashMap<>(tagEnchantments(stack));
        for (var entry : effective(stack).entrySet()) merged.merge(entry.getKey(), entry.getValue(), Math::max);
        EnchantmentHelper.setEnchantments(merged, source);
        return source;
    }

    public static boolean managed(ItemStack stack) {
        return stack.getItem() instanceof TiangongItem || stack.is(ModItems.ENCHANTMENT_MODULE.get())
                || legacy(stack) && (ModDataComponents.LOCAL_ENCHANTMENTS.has(stack)
                || ModDataComponents.SEALED_ENCHANTMENTS.has(stack));
    }

    public static boolean mythicProtected(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof TiangongItem
                || stack.getItem() instanceof ElectromagneticRailgunItem
                || stack.getItem() instanceof BaseCelestweaveArmorItem && (ModDataComponents.PHASE_OWNER.has(stack)
                || ModDataComponents.EQUIPPED_MYTHIC_MODULE.has(stack) || ModDataComponents.MYTHIC_PLAN.has(stack)));
    }

    @SubscribeEvent
    public static void anvil(AnvilUpdateEvent event) {
        if (!event.getRight().isEmpty() && (managed(event.getLeft()) || managed(event.getRight()))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void grindstone(GrindstoneEvent.OnPlaceItem event) {
        if (managed(event.getTopItem()) || managed(event.getBottomItem())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void grindstoneTake(GrindstoneEvent.OnTakeItem event) {
        if (managed(event.getTopItem()) || managed(event.getBottomItem())) event.setCanceled(true);
    }
}
