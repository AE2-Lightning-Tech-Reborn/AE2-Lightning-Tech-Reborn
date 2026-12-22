package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;

import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@EventBusSubscriber(modid = "ae2lt")
public final class PhaseEnchantments {
    private static final Set<String> RAILGUN_ENCHANTMENTS = Set.of("minecraft:looting",
            "apothic_enchanting:scavenger", "apothic_enchanting:knowledge_of_the_ages");

    private PhaseEnchantments() {}

    public static String key(Holder<Enchantment> enchantment) {
        return enchantment.unwrapKey().orElseThrow().identifier().toString();
    }

    static Holder<Enchantment> lookup(HolderLookup.Provider registries, String id) {
        var location = Identifier.tryParse(id);
        return location == null ? null : registries.lookupOrThrow(Registries.ENCHANTMENT)
                .get(ResourceKey.create(Registries.ENCHANTMENT, location)).orElse(null);
    }

    static Component label(HolderLookup.Provider registries, String id, int level) {
        var enchantment = lookup(registries, id);
        return enchantment == null ? Component.literal(id + " ≥ " + level)
                : Enchantment.getFullname(enchantment, level).copy().withStyle(net.minecraft.ChatFormatting.WHITE);
    }

    public static Map<String, Holder<Enchantment>> index(ItemEnchantments source) {
        var result = new LinkedHashMap<String, Holder<Enchantment>>();
        for (var entry : source.keySet()) result.put(key(entry), entry);
        return result;
    }

    public static ItemEnchantments books(List<ItemStack> originals) {
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (var stack : originals) {
            if (stack.is(ModItems.ENCHANTMENT_MODULE)) {
                var legacy = stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
                for (var entry : legacy.entrySet()) levels.upgrade(entry.getKey(), entry.getIntValue());
                for (var book : ModuleInventory.contents(stack)) addBook(levels, book);
            } else addBook(levels, stack);
        }
        return levels.toImmutable();
    }

    private static void addBook(ItemEnchantments.Mutable levels, ItemStack book) {
        var enchants = book.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (var entry : enchants.entrySet()) levels.upgrade(entry.getKey(), entry.getIntValue());
    }

    public static boolean supports(Gear gear, Form form, Holder<Enchantment> enchantment) {
        if (gear == Gear.GUN || gear == Gear.TOOL && form == Form.RAILGUN) {
            return RAILGUN_ENCHANTMENTS.contains(key(enchantment));
        }
        if (gear != Gear.TOOL) return enchantment.value().isSupportedItem(gear.item().getDefaultInstance());
        if (form == Form.AUTO) {
            for (Form candidate : ToolSettings.MINING) {
                if (candidate.item().getDefaultInstance().supportsEnchantment(enchantment)) return true;
            }
            return false;
        }
        return form.item().getDefaultInstance().supportsEnchantment(enchantment);
    }

    public static ItemEnchantments resolve(Gear gear, ToolSettings tool, ItemEnchantments available, ItemEnchantments local) {
        return resolve(gear, tool, available, local, ItemEnchantments.EMPTY);
    }

    /**
     * @param fixed enchantments the item carries itself, which stay whatever the bank offers; a bank
     *              enchantment that excludes one of them is left out, as an anvil would refuse it
     */
    public static ItemEnchantments resolve(Gear gear, ToolSettings tool, ItemEnchantments available,
                                           ItemEnchantments local, ItemEnchantments fixed) {
        var result = new ItemEnchantments.Mutable(local);
        result.removeIf(enchantment -> !supports(gear, tool.form(), enchantment));
        for (String id : tool.enabled()) {
            if (id.startsWith("!")) result.removeIf(e -> key(e).equals(id.substring(1)));
        }
        for (var entry : available.entrySet()) {
            var enchant = entry.getKey();
            if (!tool.enabled().contains(key(enchant)) || !supports(gear, tool.form(), enchant)) continue;
            if (fixed.keySet().stream().anyMatch(old -> !old.equals(enchant) && !Enchantment.areCompatible(old, enchant)))
                continue;
            result.removeIf(old -> !old.equals(enchant) && !Enchantment.areCompatible(old, enchant));
            result.upgrade(enchant, entry.getIntValue());
        }
        return result.toImmutable();
    }

    static boolean legacy(ItemStack stack) {
        return stack.getItem() instanceof BaseCelestweaveArmorItem || stack.getItem() instanceof ElectromagneticRailgunItem;
    }

    static void seal(ItemStack stack) {
        if (stack.has(ModDataComponents.SEALED_ENCHANTMENTS)) return;
        var original = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        stack.set(ModDataComponents.SEALED_ENCHANTMENTS, original);
        if (!original.isEmpty()) stack.set(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
    }

    static void restore(ItemStack stack) {
        var original = stack.remove(ModDataComponents.SEALED_ENCHANTMENTS);
        if (original == null) return;
        stack.remove(ModDataComponents.PHASE_ENCHANTMENTS);
        if (!original.isEmpty()) stack.set(DataComponents.ENCHANTMENTS, original);
    }

    public static ItemEnchantments equipmentBook(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.SEALED_ENCHANTMENTS, ItemEnchantments.EMPTY);
    }

    static ItemEnchantments withEquipmentBook(ItemStack stack, List<ItemStack> stock, ItemEnchantments books) {
        var original = stack.getOrDefault(ModDataComponents.SEALED_ENCHANTMENTS,
                stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
        if (original.isEmpty() || stock.stream().noneMatch(item -> item.is(ModItems.ENCHANTMENT_MODULE))) return books;
        ItemEnchantments.Mutable combined = null;
        for (var entry : original.entrySet()) {
            if (books.getLevel(entry.getKey()) >= entry.getIntValue()) continue;
            if (combined == null) combined = new ItemEnchantments.Mutable(books);
            combined.upgrade(entry.getKey(), entry.getIntValue());
        }
        return combined == null ? books : combined.toImmutable();
    }

    public static void migrate(ItemStack stack) {
        if (stack.has(ModDataComponents.SEALED_ENCHANTMENTS) || !stack.has(ModDataComponents.LOCAL_ENCHANTMENTS)) return;
        if (!(stack.getItem() instanceof TiangongItem) && !legacy(stack)) return;
        var old = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (!old.isEmpty()) {
            var merged = new ItemEnchantments.Mutable(
                    stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY));
            for (var entry : old.entrySet()) merged.upgrade(entry.getKey(), entry.getIntValue());
            stack.set(ModDataComponents.LOCAL_ENCHANTMENTS, merged.toImmutable());
            stack.remove(DataComponents.ENCHANTMENTS);
        }
    }

    public static ItemEnchantments effective(ItemStack stack) {
        var gear = Gear.of(stack);
        if (gear != null && !gear.hasCore(stack)) return ItemEnchantments.EMPTY;
        var source = stack.getOrDefault(ModDataComponents.PHASE_ENCHANTMENTS,
                stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY));
        if (gear == Gear.TOOL && source.isEmpty() && !stack.has(ModDataComponents.SEALED_ENCHANTMENTS)) {
            source = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        }
        if (stack.getItem() instanceof ElectromagneticRailgunItem
                || stack.getItem() instanceof TiangongItem && Form.of(stack) == Form.RAILGUN) {
            var result = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            for (var entry : source.entrySet()) {
                if (supports(stack.getItem() instanceof TiangongItem ? Gear.TOOL : Gear.GUN,
                        Form.RAILGUN, entry.getKey())) result.set(entry.getKey(), entry.getIntValue());
            }
            return result.toImmutable();
        }
        return source;
    }

    /** Returns a disposable native-enchantment view for helpers that read item components directly. */
    public static ItemStack attackSource(ItemStack stack) {
        if (stack.isEmpty() || !legacy(stack) && !(stack.getItem() instanceof TiangongItem)) return stack;
        var source = stack.copy();
        // What the item carries itself counts too, as it does for the enchantment level event.
        var merged = new ItemEnchantments.Mutable(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
        for (var entry : effective(stack).entrySet()) merged.upgrade(entry.getKey(), entry.getIntValue());
        var enchantments = merged.toImmutable();
        if (enchantments.isEmpty()) source.remove(DataComponents.ENCHANTMENTS);
        else source.set(DataComponents.ENCHANTMENTS, enchantments);
        return source;
    }

    public static boolean managed(ItemStack stack) {
        return stack.getItem() instanceof TiangongItem || stack.is(ModItems.ENCHANTMENT_MODULE)
                || legacy(stack) && (stack.has(ModDataComponents.LOCAL_ENCHANTMENTS)
                || stack.has(ModDataComponents.SEALED_ENCHANTMENTS));
    }

    /**
     * Returns true if Apotheosis external smithing / augmenting / reforging / salvaging operations
     * must be blocked on this stack (Tiangong and Railgun always; Celestweave armor whenever linked
     * to a phase base).
     */
    public static boolean mythicProtected(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof TiangongItem
                || stack.getItem() instanceof ElectromagneticRailgunItem
                || stack.getItem() instanceof BaseCelestweaveArmorItem && (stack.has(ModDataComponents.PHASE_OWNER)
                || stack.has(ModDataComponents.EQUIPPED_MYTHIC_MODULE) || stack.has(ModDataComponents.MYTHIC_PLAN)));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void apply(GetEnchantmentLevelEvent event) {
        if (!(event.getStack() instanceof ItemStack stack)) return;
        if (!legacy(stack) && !(stack.getItem() instanceof TiangongItem)) return;
        for (var entry : effective(stack).entrySet()) {
            if (event.isTargetting(entry.getKey())) event.getEnchantments().upgrade(entry.getKey(), entry.getIntValue());
        }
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
