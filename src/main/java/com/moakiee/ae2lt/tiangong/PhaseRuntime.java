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
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class PhaseRuntime {
    private PhaseRuntime() {}

    private record Applied(ItemStack stack, UUID owner, long revision, Setup setup, String selected, Object physical, Object core) {}
    private static final Map<ServerPlayer, Map<Gear, Applied>> CACHE = new WeakHashMap<>();
    /** Tracks degraded saved presets per player & base so restocking prompts re-apply without auto-switching. */
    private static final Map<UUID, Map<UUID, Set<String>>> DEGRADED_PRESETS = new HashMap<>();

    public static void clear(ItemStack stack) {
        suspend(stack);
        ModDataComponents.TIANGONG.remove(stack);
    }

    /** Drops what the bank lends but keeps the chosen form, so the tool still shows it outside the hand. */
    private static void suspend(ItemStack stack) {
        if (ModItems.MODULE_MYTHIC_ENHANCEMENT != null) MythicIntegration.clearProjection(stack);
        else ModDataComponents.MYTHIC_PLAN.remove(stack);
        ModDataComponents.PHASE_ARMOR.remove(stack);
        ModDataComponents.PHASE_GUN.remove(stack);
        ModDataComponents.PHASE_ENCHANTMENTS.remove(stack);
        ModDataComponents.PHASE_SUMMARY.remove(stack);
        ModDataComponents.RAILGUN_CHARGE_TICKS.remove(stack);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CACHE.remove(player);
            DEGRADED_PRESETS.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.START && event.player instanceof ServerPlayer player) refresh(player);
    }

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
                member.displayClientMessage(Component.translatable("ae2lt.phase.station.restored"), true);
            }
        }
    }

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
                if (ModDataComponents.PHASE_ENCHANTMENTS.has(last.stack()) || ModDataComponents.PHASE_SUMMARY.has(last.stack())) {
                    suspend(last.stack());
                }
                cache.remove(gear);
                last = null;
            }
            if (stack.isEmpty()) continue;
            PhaseEnchantments.migrate(stack);
            if (!gear.hasCore(stack)) {
                if (ModDataComponents.PHASE_OWNER.has(stack)) ModuleInventory.syncLinked(stack, List.of());
                if (last != null || ModDataComponents.PHASE_ENCHANTMENTS.has(stack) || ModDataComponents.PHASE_SUMMARY.has(stack)
                        || ModDataComponents.PHASE_ARMOR.has(stack) || ModDataComponents.PHASE_GUN.has(stack)
                        || ModDataComponents.TIANGONG.has(stack) || ModDataComponents.MYTHIC_PLAN.has(stack)) {
                    clear(stack);
                    if (gear.armor()) {
                        com.moakiee.ae2lt.celestweave.CelestweaveArmorState.syncFlightSettingsToClient(player);
                    }
                }
                if (cache != null) cache.remove(gear);
                continue;
            }
            UUID owner = ModDataComponents.PHASE_OWNER.get(stack);
            var store = PhaseStorage.get(player);
            var personal = owner == null ? store.banks.get(player.getUUID()) : null;
            var settings = personal == null ? null : personal.profiles.get(player.getUUID());
            if (owner == null && gear != Gear.TOOL && !ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE.has(stack)
                    && !ModDataComponents.EQUIPPED_MYTHIC_MODULE.has(stack)
                    && !ModDataComponents.HANDHELD_SETUP.has(stack)
                    && (settings == null || !(gear.armor() ? settings.current.containsKey(gear) : settings.pendingHandhelds.containsKey(gear)))) {
                if (last != null || ModDataComponents.PHASE_ENCHANTMENTS.has(stack) || ModDataComponents.PHASE_SUMMARY.has(stack)) {
                    clear(stack);
                }
                if (cache != null) cache.remove(gear);
                continue;
            }
            var bank = owner == null ? store.own(player) : store.access(player, owner, true);
            if (bank == null) {
                ModuleInventory.syncLinked(stack, List.of());
                if (ModDataComponents.PHASE_ENCHANTMENTS.has(stack) || ModDataComponents.PHASE_SUMMARY.has(stack)) clear(stack);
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
            Object core = stackTagCopy(gear.armor()
                    ? ModDataComponents.CELESTWEAVE_STRUCTURAL_CORE.get(stack)
                    : ModDataComponents.RAILGUN_STRUCTURAL_CORE.get(stack));
            if (last != null && Objects.equals(owner, last.owner()) && last.revision() == bank.revision
                    && last.setup() == desired && Objects.equals(last.selected(), selected)
                    && Objects.equals(last.physical(), physical) && Objects.equals(last.core(), core)
                    && ModDataComponents.PHASE_ENCHANTMENTS.has(stack)) continue;
            List<ItemStack> stock = owner == null ? ModuleInventory.installed(stack) : bank.originals;
            if (owner != null) ModuleInventory.syncLinked(stack, stock);
            Map<Enchantment, Integer> books = owner == null ? ModuleInventory.availableBooks(stock) : PhaseEnchantments.books(stock);
            var result = PhaseResolver.resolve(player.level().registryAccess(), gear, stack, desired, stock, books);
            PhaseResolver.publish(player.level().registryAccess(), gear, stack, result);
            if (gear.armor()) {
                com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector.clearCache(player);
                if (gear == Gear.HEAD) {
                    com.moakiee.ae2lt.celestweave.CelestweaveArmorState.syncNightVisionSettingsToClient(player, stack);
                }
            }
            if (owner == null && gear != Gear.TOOL) {
                ModDataComponents.PHASE_ARMOR.remove(stack);
                ModDataComponents.PHASE_GUN.remove(stack);
            }
            if (gear.armor()) {
                com.moakiee.ae2lt.celestweave.CelestweaveArmorState.syncFlightSettingsToClient(player);
            }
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
        UUID owner = ModDataComponents.PHASE_OWNER.getOrDefault(stack, player.getUUID());
        var store = PhaseStorage.get(player);
        var bank = store.access(player, owner);
        if (bank == null) return;
        for (var gear : Gear.values()) {
            if (gear.find(player) != stack) continue;
            var profile = bank.profile(player);
            var base = gear.armor() ? profile.get(gear) : HandheldSetup.getOrCreate(stack, gear, profile, store).current();
            var changed = PhaseResolver.capture(player.level().registryAccess(), gear, stack, base);
            if (!gear.armor()) ModDataComponents.HANDHELD_SETUP.set(stack, HandheldSetup.custom(changed));
            profile.edit(Map.of(gear, changed));
            store.setDirty();
            break;
        }
    }

    private static Object stackTagCopy(ItemStack stack) {
        return stack == null || stack.isEmpty() ? "" : stack.save(new net.minecraft.nbt.CompoundTag());
    }

    private static PhysicalModules physical(Gear gear, ItemStack stack) {
        return new PhysicalModules(
                gear.armor() ? ModDataComponents.CELESTWEAVE_MODULES.get(stack)
                        : ModDataComponents.TIANGONG_MODULES.get(stack),
                ModDataComponents.LOCAL_ENCHANTMENTS.get(stack),
                ModDataComponents.RAILGUN_MODULE_ENTRIES.get(stack),
                stackTagCopy(ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE.get(stack)),
                stackTagCopy(ModDataComponents.EQUIPPED_MYTHIC_MODULE.get(stack)));
    }

    private record PhysicalModules(Object modules, Object enchantments, Object railgunEntries,
                                   Object enchantmentModule, Object mythicModule) {}
}
