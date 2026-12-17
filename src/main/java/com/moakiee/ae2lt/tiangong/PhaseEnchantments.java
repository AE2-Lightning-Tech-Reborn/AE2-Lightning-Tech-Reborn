package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
    private PhaseEnchantments() {}

    public static String key(Holder<Enchantment> enchantment) {
        return enchantment.unwrapKey().orElseThrow().location().toString();
    }

    public static Map<String, Holder<Enchantment>> index(ItemEnchantments source) {
        var result = new LinkedHashMap<String, Holder<Enchantment>>();
        for (var entry : source.keySet()) result.put(key(entry), entry);
        return result;
    }

    public static ItemEnchantments books(List<ItemStack> originals) {
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (var stack : originals) {
            var enchants = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            for (var entry : enchants.entrySet()) levels.upgrade(entry.getKey(), entry.getIntValue());
        }
        return levels.toImmutable();
    }

    public static boolean supports(Gear gear, Form form, Holder<Enchantment> enchantment) {
        if (gear == Gear.GUN || gear == Gear.TOOL && form == Form.RAILGUN) {
            String id = key(enchantment);
            if (id.equals("minecraft:sweeping_edge") || id.equals("minecraft:unbreaking")
                    || id.equals("minecraft:mending")) return false;
            return enchantment.value().isSupportedItem(Items.NETHERITE_SWORD.getDefaultInstance());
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
        var result = new ItemEnchantments.Mutable(local);
        for (String id : tool.enabled()) {
            if (id.startsWith("!")) result.removeIf(e -> key(e).equals(id.substring(1)));
        }
        for (var entry : available.entrySet()) {
            var enchant = entry.getKey();
            if (!tool.enabled().contains(key(enchant)) || !supports(gear, tool.form(), enchant)) continue;
            result.removeIf(old -> !old.equals(enchant) && !Enchantment.areCompatible(old, enchant));
            result.upgrade(enchant, entry.getIntValue());
        }
        return result.toImmutable();
    }

    static boolean legacy(ItemStack stack) {
        return stack.getItem() instanceof BaseCelestweaveArmorItem || stack.getItem() instanceof ElectromagneticRailgunItem;
    }

    public static void migrate(ItemStack stack) {
        if (!legacy(stack) && !(stack.getItem() instanceof TiangongItem)) return;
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
        return stack.getOrDefault(ModDataComponents.PHASE_ENCHANTMENTS,
                stack.getOrDefault(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY));
    }

    /** Returns a disposable native-enchantment view for helpers that read item components directly. */
    public static ItemStack attackSource(ItemStack stack) {
        if (stack.isEmpty() || !legacy(stack) && !(stack.getItem() instanceof TiangongItem)) return stack;
        var source = stack.copy();
        var enchantments = effective(stack);
        if (enchantments.isEmpty()) source.remove(DataComponents.ENCHANTMENTS);
        else source.set(DataComponents.ENCHANTMENTS, enchantments);
        return source;
    }

    public static boolean managed(ItemStack stack) {
        return stack.getItem() instanceof TiangongItem || stack.is(ModItems.ENCHANTMENT_MODULE)
                || legacy(stack) && (stack.has(ModDataComponents.LOCAL_ENCHANTMENTS)
                || stack.has(ModDataComponents.PHASE_OWNER) || stack.has(DataComponents.ENCHANTMENTS));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void apply(GetEnchantmentLevelEvent event) {
        var stack = event.getStack();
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
}
