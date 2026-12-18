package com.moakiee.ae2lt.tiangong;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

@EventBusSubscriber(modid = "ae2lt")
public final class PhaseRuntime {
    private PhaseRuntime() {}

    private record Applied(ItemStack stack, UUID owner, long revision, Setup setup, Object physical, Object core) {}
    private static final Map<ServerPlayer, Map<Gear, Applied>> CACHE = new WeakHashMap<>();

    public static void clear(ItemStack stack) {
        suspend(stack);
        stack.remove(ModDataComponents.TIANGONG);
    }

    /** Drops what the bank lends but keeps the chosen form, so the tool still shows it outside the hand. */
    private static void suspend(ItemStack stack) {
        stack.remove(ModDataComponents.MYTHIC_PLAN);
        if (ModItems.MYTHIC_MODULE != null) MythicIntegration.clearProjection(stack);
        stack.remove(ModDataComponents.PHASE_ARMOR);
        stack.remove(ModDataComponents.PHASE_GUN);
        stack.remove(ModDataComponents.PHASE_ENCHANTMENTS);
        stack.remove(ModDataComponents.RAILGUN_CHARGE_TICKS);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) CACHE.remove(player);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Pre event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player);
    }

    public static void refresh(ServerPlayer player) {
        var cache = CACHE.get(player);
        for (var gear : Gear.values()) {
            var stack = gear.find(player);
            var last = cache == null ? null : cache.get(gear);
            if (last != null && last.stack() != stack) {
                if (last.stack().has(ModDataComponents.PHASE_ENCHANTMENTS)) suspend(last.stack());
                cache.remove(gear);
                last = null;
            }
            if (stack.isEmpty()) continue;
            PhaseEnchantments.migrate(stack);
            UUID owner = stack.get(ModDataComponents.PHASE_OWNER);
            if (owner == null && gear != Gear.TOOL) {
                if (last != null || stack.has(ModDataComponents.PHASE_ENCHANTMENTS)) clear(stack);
                if (cache != null) cache.remove(gear);
                continue;
            }
            var store = PhaseStorage.get(player);
            var bank = owner == null ? store.own(player) : store.access(player, owner, true);
            if (bank == null) {
                if (stack.has(ModDataComponents.PHASE_ENCHANTMENTS)) clear(stack);
                if (cache != null) cache.remove(gear);
                continue;
            }
            var profile = bank.profile(player);
            Setup desired = profile.get(gear);
            Object physical = gear.armor() ? stack.get(ModDataComponents.CELESTWEAVE_MODULES)
                    : stack.get(ModDataComponents.RAILGUN_MODULE_ENTRIES);
            Object core = gear.armor() ? stack.get(ModDataComponents.CELESTWEAVE_STRUCTURAL_CORE)
                    : stack.get(ModDataComponents.RAILGUN_STRUCTURAL_CORE);
            if (last != null && java.util.Objects.equals(owner, last.owner()) && last.revision() == bank.revision
                    && last.setup() == desired && last.physical() == physical && last.core() == core
                    && stack.has(ModDataComponents.PHASE_ENCHANTMENTS)) continue;
            List<ItemStack> stock = owner == null ? List.of() : bank.originals;
            ItemEnchantments books = PhaseEnchantments.books(stock);
            var result = PhaseResolver.resolve(player.registryAccess(), gear, stack, desired, stock, books);
            PhaseResolver.publish(player.registryAccess(), gear, stack, result);
            if (owner != null && !desired.equals(result.actual())) {
                profile.current.put(gear, result.actual());
                store.setDirty();
            }
            if (cache == null) cache = CACHE.computeIfAbsent(player, key -> new EnumMap<>(Gear.class));
            cache.put(gear, new Applied(stack, owner, bank.revision, profile.get(gear),
                    gear.armor() ? stack.get(ModDataComponents.CELESTWEAVE_MODULES) : physical, core));
        }
    }

    public static void hubEdited(ServerPlayer player, ItemStack stack) {
        UUID owner = stack.get(ModDataComponents.PHASE_OWNER);
        if (owner == null) return;
        var store = PhaseStorage.get(player);
        var bank = store.access(player, owner);
        if (bank == null) return;
        for (var gear : Gear.values()) {
            if (gear.find(player) != stack) continue;
            var profile = bank.profile(player);
            profile.edit(Map.of(gear, PhaseResolver.capture(player.registryAccess(), gear, stack, profile.get(gear))));
            store.setDirty();
            break;
        }
    }
}
