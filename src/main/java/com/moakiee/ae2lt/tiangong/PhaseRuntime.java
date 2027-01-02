package com.moakiee.ae2lt.tiangong;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.network.chat.Component;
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

    private record Applied(ItemStack stack, UUID owner, long revision, Setup setup, String selected, Object physical, Object core) {}
    private static final Map<ServerPlayer, Map<Gear, Applied>> CACHE = new WeakHashMap<>();
    /** Tracks degraded saved presets per player & base so restocking prompts re-apply without auto-switching. */
    private static final Map<UUID, Map<UUID, Set<String>>> DEGRADED_PRESETS = new HashMap<>();

    public static void clear(ItemStack stack) {
        suspend(stack);
        stack.remove(ModDataComponents.TIANGONG);
    }

    /** Drops what the bank lends but keeps the chosen form, so the tool still shows it outside the hand. */
    private static void suspend(ItemStack stack) {
        if (ModItems.MODULE_MYTHIC_ENHANCEMENT != null) MythicIntegration.clearProjection(stack);
        else stack.remove(ModDataComponents.MYTHIC_PLAN);
        stack.remove(ModDataComponents.PHASE_ARMOR);
        stack.remove(ModDataComponents.PHASE_GUN);
        stack.remove(ModDataComponents.PHASE_ENCHANTMENTS);
        stack.remove(ModDataComponents.PHASE_SUMMARY);
        stack.remove(ModDataComponents.RAILGUN_CHARGE_TICKS);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CACHE.remove(player);
            DEGRADED_PRESETS.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Pre event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player);
    }

    /**
     * Records a preset as currently degraded (e.g., via Shift force-apply or stock removal)
     * so that when stock is later restored we can notify the player to re-apply it.
     */
    static void markDegraded(ServerPlayer player, UUID owner, String presetName) {
        if (presetName == null || presetName.isEmpty()) return;
        DEGRADED_PRESETS
                .computeIfAbsent(player.getUUID(), id -> new HashMap<>())
                .computeIfAbsent(owner, id -> new LinkedHashSet<>())
                .add(presetName);
    }

    static void clearDegraded(ServerPlayer player, UUID owner, String presetName) {
        if (presetName == null || presetName.isEmpty()) return;
        var byOwner = DEGRADED_PRESETS.get(player.getUUID());
        if (byOwner == null) return;
        var set = byOwner.get(owner);
        if (set != null) set.remove(presetName);
    }

    static void notifyRestored(net.minecraft.server.MinecraftServer server, UUID owner, PhaseStorage.Bank bank) {
        for (var member : server.getPlayerList().getPlayers()) {
            if (PhaseStorage.get(server).access(member, owner) != bank) continue;
            var profile = bank.profiles.get(member.getUUID());
            if (profile == null) continue;
            var ctx = new PhaseActions(member, owner, bank);
            var degraded = DEGRADED_PRESETS.getOrDefault(member.getUUID(), Map.of()).get(owner);
            var readyNames = new java.util.ArrayList<String>();
            if (degraded != null && !degraded.isEmpty()) {
                for (var preset : profile.presets) {
                    if (!degraded.contains(preset.name())) continue;
                    if (ctx.preview(preset).valid()) {
                        readyNames.add(preset.name());
                    }
                }
                readyNames.forEach(degraded::remove);
            }
            if (ctx.equipment.keySet().stream().anyMatch(gear -> readyNames.contains(ctx.selected(gear)))) {
                com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(member, Component.translatable("ae2lt.phase.station.restored"), true);
            }
        }
    }

    /**
     * Captures any saved presets that became missing requirements after stock withdrawal/upgrade,
     * so subsequent restocking can prompt the affected players to re-apply.
     */
    static void recordDegradedAfterChange(net.minecraft.server.MinecraftServer server, UUID owner, PhaseStorage.Bank bank) {
        for (var member : server.getPlayerList().getPlayers()) {
            if (PhaseStorage.get(server).access(member, owner) != bank) continue;
            var profile = bank.profiles.get(member.getUUID());
            if (profile == null) continue;
            var ctx = new PhaseActions(member, owner, bank);
            for (var preset : profile.presets) {
                if (!ctx.preview(preset).valid()) {
                    markDegraded(member, owner, preset.name());
                }
            }
        }
    }

    public static void refresh(ServerPlayer player) {
        var cache = CACHE.get(player);
        for (var gear : Gear.values()) {
            var stack = gear.find(player);
            var last = cache == null ? null : cache.get(gear);
            if (last != null && last.stack() != stack) {
                if (last.stack().has(ModDataComponents.PHASE_ENCHANTMENTS) || last.stack().has(ModDataComponents.PHASE_SUMMARY)) {
                    suspend(last.stack());
                }
                cache.remove(gear);
                last = null;
            }
            if (stack.isEmpty()) continue;
            PhaseEnchantments.migrate(stack);
            if (!gear.hasCore(stack)) {
                if (stack.has(ModDataComponents.PHASE_OWNER)) ModuleInventory.syncLinked(stack, List.of());
                if (last != null || stack.has(ModDataComponents.PHASE_ENCHANTMENTS) || stack.has(ModDataComponents.PHASE_SUMMARY)
                        || stack.has(ModDataComponents.PHASE_ARMOR) || stack.has(ModDataComponents.PHASE_GUN)
                        || stack.has(ModDataComponents.TIANGONG) || stack.has(ModDataComponents.MYTHIC_PLAN)) {
                    clear(stack);
                    if (gear.armor()) {
                        com.moakiee.ae2lt.celestweave.CelestweaveArmorState.syncFlightSettingsToClient(player);
                    }
                }
                if (cache != null) cache.remove(gear);
                continue;
            }
            UUID owner = stack.get(ModDataComponents.PHASE_OWNER);
            var store = PhaseStorage.get(player);
            var personal = owner == null ? store.banks.get(player.getUUID()) : null;
            var settings = personal == null ? null : personal.profiles.get(player.getUUID());
            if (owner == null && gear != Gear.TOOL && !stack.has(ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE)
                    && !stack.has(ModDataComponents.EQUIPPED_MYTHIC_MODULE)
                    && !stack.has(ModDataComponents.HANDHELD_SETUP)
                    && (settings == null || !(gear.armor() ? settings.current.containsKey(gear) : settings.pendingHandhelds.containsKey(gear)))) {
                if (last != null || stack.has(ModDataComponents.PHASE_ENCHANTMENTS) || stack.has(ModDataComponents.PHASE_SUMMARY)) {
                    clear(stack);
                }
                if (cache != null) cache.remove(gear);
                continue;
            }
            var bank = owner == null ? store.own(player) : store.access(player, owner, true);
            if (bank == null) {
                ModuleInventory.syncLinked(stack, List.of());
                if (stack.has(ModDataComponents.PHASE_ENCHANTMENTS) || stack.has(ModDataComponents.PHASE_SUMMARY)) clear(stack);
                if (cache != null) cache.remove(gear);
                continue;
            }
            var profile = bank.profile(player);
            Setup desired = profile.get(gear);
            String selected = profile.selected;
            if (!gear.armor()) {
                var saved = HandheldSetup.getOrCreate(stack, gear, profile, store);
                desired = saved.current();
                selected = saved.selected();
            }
            Object physical = physical(gear, stack);
            Object core = gear.armor() ? stack.get(ModDataComponents.CELESTWEAVE_STRUCTURAL_CORE)
                    : stack.get(ModDataComponents.RAILGUN_STRUCTURAL_CORE);
            if (last != null && Objects.equals(owner, last.owner()) && last.revision() == bank.revision
                    && last.setup() == desired && Objects.equals(last.selected(), selected)
                    && Objects.equals(last.physical(), physical) && Objects.equals(last.core(), core)
                    && stack.has(ModDataComponents.PHASE_ENCHANTMENTS)) continue;
            List<ItemStack> stock = owner == null ? ModuleInventory.installed(stack) : bank.originals;
            if (owner != null) ModuleInventory.syncLinked(stack, stock);
            ItemEnchantments books = owner == null ? ModuleInventory.availableBooks(stock) : PhaseEnchantments.books(stock);
            var result = PhaseResolver.resolve(player.registryAccess(), gear, stack, desired, stock, books);
            PhaseResolver.publish(player.registryAccess(), gear, stack, result);
            if (gear.armor()) {
                com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector.clearCache(player);
                if (gear == Gear.HEAD) {
                    com.moakiee.ae2lt.celestweave.CelestweaveArmorState.syncNightVisionSettingsToClient(player, stack);
                }
            }
            if (owner == null && gear != Gear.TOOL) {
                stack.remove(ModDataComponents.PHASE_ARMOR);
                stack.remove(ModDataComponents.PHASE_GUN);
            }
            if (gear.armor()) {
                com.moakiee.ae2lt.celestweave.CelestweaveArmorState.syncFlightSettingsToClient(player);
            }
            // Never overwrite profile.current or profile.custom with degraded result.actual():
            // keep the player's declared requirements intact while publishing only the effective runtime components.
            boolean degraded = !result.missing().isEmpty();
            if (degraded && !selected.isEmpty() && owner != null) {
                markDegraded(player, owner, selected);
            }
            PhaseTooltip.publishSummary(stack, owner == null ? "" : bank.ownerName, selected, degraded);
            if (cache == null) cache = CACHE.computeIfAbsent(player, key -> new EnumMap<>(Gear.class));
            cache.put(gear, new Applied(stack, owner, bank.revision, desired, selected,
                    physical(gear, stack), core));
        }
    }

    public static void hubEdited(ServerPlayer player, ItemStack stack) {
        UUID owner = stack.getOrDefault(ModDataComponents.PHASE_OWNER, player.getUUID());
        var store = PhaseStorage.get(player);
        var bank = store.access(player, owner);
        if (bank == null) return;
        for (var gear : Gear.values()) {
            if (gear.find(player) != stack) continue;
            var profile = bank.profile(player);
            var base = gear.armor() ? profile.get(gear) : HandheldSetup.getOrCreate(stack, gear, profile, store).current();
            var changed = PhaseResolver.capture(player.registryAccess(), gear, stack, base);
            if (!gear.armor()) stack.set(ModDataComponents.HANDHELD_SETUP, HandheldSetup.custom(changed));
            profile.edit(Map.of(gear, changed));
            store.setDirty();
            break;
        }
    }

    private static PhysicalModules physical(Gear gear, ItemStack stack) {
        return new PhysicalModules(gear.armor() ? stack.get(ModDataComponents.CELESTWEAVE_MODULES)
                : stack.get(ModDataComponents.TIANGONG_MODULES), stack.get(ModDataComponents.LOCAL_ENCHANTMENTS),
                stack.get(ModDataComponents.RAILGUN_MODULE_ENTRIES), stack.get(ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE),
                stack.get(ModDataComponents.EQUIPPED_MYTHIC_MODULE));
    }

    private record PhysicalModules(Object modules, Object enchantments, Object railgunEntries,
                                   Object enchantmentModule, Object mythicModule) {}
}
