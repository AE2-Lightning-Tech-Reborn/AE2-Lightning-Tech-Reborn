package com.moakiee.ae2lt.tiangong;

import java.util.Collection;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.wrapper.PlayerMainInvWrapper;

import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.StorageHelper;

import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunModuleType;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunSettings.MagnetMode;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.logic.railgun.RailgunBinding;
import com.moakiee.ae2lt.logic.railgun.RailgunDamageSource;
import com.moakiee.ae2lt.mixin.ItemEntityTargetAccessor;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

public final class MagnetDrops {
    private static final String TRIDENT_MARK = "ae2lt:magnet_trident";
    private static final String TRIDENT_TARGET = "ae2lt:magnet_target";
    private static final String TRIDENT_FILTERS = "ae2lt:magnet_filters";

    private record MiningContext(Level level, ServerPlayer player, ItemStack tool, MagnetMode mode, int depth) {}

    private static final ThreadLocal<MiningContext> MINING = new ThreadLocal<>();

    private MagnetDrops() {}

    static boolean installed(ItemStack tool) {
        if ((!tool.is(ModItems.TIANGONG.get()) && !tool.is(ModItems.ELECTROMAGNETIC_RAILGUN.get()))
                || !RailgunStructuralCore.hasCore(tool)) return false;
        if (ModDataComponents.PHASE_OWNER.has(tool)) {
            return ModDataComponents.PHASE_GUN.getOrDefault(tool, RailgunModuleEntries.EMPTY)
                    .getCount(RailgunModuleType.MAGNET) > 0;
        }
        if (tool.is(ModItems.TIANGONG.get())) {
            return ModDataComponents.TIANGONG_MODULES.getOrDefault(tool, TiangongModuleEntries.EMPTY)
                    .entries().stream().anyMatch(entry -> entry.is(ModItems.MAGNET_MODULE.get()));
        }
        return RailgunModuleStorage.entryData(tool).getCount(RailgunModuleType.MAGNET) > 0;
    }

    private static MagnetMode mode(ItemStack tool) {
        return installed(tool)
                ? ModDataComponents.RAILGUN_SETTINGS.getOrDefault(tool, RailgunSettings.DEFAULT).magnetMode()
                : MagnetMode.OFF;
    }

    static boolean editFilters(ServerPlayer player, Gear gear, ItemStack tool, PhasePackets.Request request) {
        if (player.containerMenu != player.inventoryMenu || gear.find(player) != tool || !installed(tool)) return false;
        int position = request.position();
        if (position < MagnetFilters.SWAP || position >= MagnetFilters.SIZE * 2) return false;
        var item = MagnetFilters.EMPTY;
        if (!request.input().isEmpty()) {
            if (position < 0) return false;
            var sample = player.getInventory().items.stream()
                    .filter(stack -> !stack.isEmpty() && PhaseResolver.id(stack).equals(request.input())).findFirst();
            if (sample.isEmpty()) return false;
            item = BuiltInRegistries.ITEM.getKey(sample.get().getItem());
        }
        var next = ModDataComponents.MAGNET_FILTERS.getOrDefault(tool, MagnetFilters.DEFAULT).edit(position, item);
        if (next.equals(MagnetFilters.DEFAULT)) ModDataComponents.MAGNET_FILTERS.remove(tool);
        else ModDataComponents.MAGNET_FILTERS.set(tool, next);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    static void markTrident(ItemStack tool, ThrownTrident trident) {
        var mode = mode(tool);
        if (mode == MagnetMode.OFF) return;
        trident.getPersistentData().putBoolean(TRIDENT_MARK, true);
        if (ModDataComponents.MAGNET_FILTERS.has(tool)) {
            var filters = ModDataComponents.MAGNET_FILTERS.getOrDefault(tool, MagnetFilters.DEFAULT);
            MagnetFilters.CODEC.encodeStart(NbtOps.INSTANCE, filters)
                    .result()
                    .ifPresent(tag -> trident.getPersistentData().put(TRIDENT_FILTERS, tag));
        }
        var target = RailgunBinding.getBoundPos(tool);
        if (mode == MagnetMode.NETWORK && target != null) {
            GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, target)
                    .result()
                    .ifPresent(tag -> trident.getPersistentData().put(TRIDENT_TARGET, tag));
        }
    }

    public static void pushMining(Level level, ServerPlayer player, ItemStack tool) {
        var current = MINING.get();
        if (current != null && current.level == level && current.player == player) {
            MINING.set(new MiningContext(current.level, current.player, current.tool, current.mode, current.depth + 1));
            return;
        }
        if (current == null && level != null && !level.isClientSide && player != null && tool != null) {
            var mode = mode(tool);
            if (mode != MagnetMode.OFF) {
                MINING.set(new MiningContext(level, player, tool.copy(), mode, 1));
            }
        }
    }

    public static void popMining(Level level, ServerPlayer player) {
        var current = MINING.get();
        if (current == null || current.level != level || current.player != player) return;
        if (current.depth <= 1) MINING.remove();
        else MINING.set(new MiningContext(current.level, current.player, current.tool, current.mode, current.depth - 1));
    }

    public static void blockDropJoin(EntityJoinLevelEvent event) {
        var ctx = MINING.get();
        if (ctx == null || event.getLevel().isClientSide() || event.getLevel() != ctx.level) return;
        if (!(event.getEntity() instanceof ItemEntity drop)) return;
        if (collectDrop(ctx.player, ctx.tool, ctx.mode, drop)) {
            event.setCanceled(true);
        }
    }

    public static void livingDrops(LivingDropsEvent event) {
        var source = event.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player) || event.getEntity() instanceof Player
                || event.getDrops().isEmpty()) return;
        if (source.is(DamageTypes.TRIDENT) && source.getDirectEntity() instanceof ThrownTrident trident
                && trident.getOwner() == player && trident.getPersistentData().getBoolean(TRIDENT_MARK)) {
            var data = trident.getPersistentData();
            var carrier = new ItemStack(Items.TRIDENT);
            if (data.contains(TRIDENT_FILTERS, Tag.TAG_COMPOUND)) {
                MagnetFilters.CODEC.parse(NbtOps.INSTANCE, data.get(TRIDENT_FILTERS)).result()
                        .ifPresent(f -> ModDataComponents.MAGNET_FILTERS.set(carrier, f));
            }
            if (data.contains(TRIDENT_TARGET, Tag.TAG_COMPOUND)) {
                var bound = GlobalPos.CODEC.parse(NbtOps.INSTANCE, data.get(TRIDENT_TARGET)).result().orElse(null);
                if (bound != null) RailgunBinding.bind(carrier, bound);
                collect(player, carrier, bound != null ? MagnetMode.NETWORK : MagnetMode.INVENTORY, event.getDrops());
            } else {
                collect(player, carrier, MagnetMode.INVENTORY, event.getDrops());
            }
        } else if (source instanceof RailgunDamageSource shot) {
            var weapon = shot.getWeaponItem();
            if (weapon != null) collect(player, weapon, mode(weapon), event.getDrops());
        } else if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == player) {
            var weapon = player.getMainHandItem();
            if (!weapon.isEmpty()) collect(player, weapon, mode(weapon), event.getDrops());
        }
    }

    private static void collect(ServerPlayer player, ItemStack tool, MagnetMode mode, Collection<ItemEntity> drops) {
        if (mode == MagnetMode.OFF) return;
        var filters = ModDataComponents.MAGNET_FILTERS.getOrDefault(tool, MagnetFilters.DEFAULT);
        var grid = mode == MagnetMode.NETWORK ? RailgunBinding.resolve(tool, player).grid() : null;
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        var iterator = drops.iterator();
        while (iterator.hasNext()) {
            var drop = iterator.next();
            if (absorb(player, grid, filters, inventory, drop)) iterator.remove();
        }
    }

    private static boolean collectDrop(ServerPlayer player, ItemStack tool, MagnetMode mode, ItemEntity drop) {
        if (mode == MagnetMode.OFF) return false;
        var filters = ModDataComponents.MAGNET_FILTERS.getOrDefault(tool, MagnetFilters.DEFAULT);
        var grid = mode == MagnetMode.NETWORK ? RailgunBinding.resolve(tool, player).grid() : null;
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        return absorb(player, grid, filters, inventory, drop);
    }

    private static boolean absorb(ServerPlayer player, appeng.api.networking.IGrid grid, MagnetFilters filters,
                                  PlayerMainInvWrapper inventory, ItemEntity drop) {
        UUID target = ((ItemEntityTargetAccessor) drop).ae2lt$getTarget();
        if (drop.isRemoved() || drop.getItem().isEmpty()
                || target != null && !player.getUUID().equals(target)) return false;
        var item = BuiltInRegistries.ITEM.getKey(drop.getItem().getItem());
        if (!filters.pickup().allows(item)) return false;
        var remaining = drop.getItem().copy();
        if (grid != null && filters.insert().allows(item)) {
            long inserted = StorageHelper.poweredInsert(grid.getEnergyService(), grid.getStorageService().getInventory(),
                    AEItemKey.of(remaining), remaining.getCount(), IActionSource.ofPlayer(player));
            remaining.shrink((int) inserted);
        }
        if (!remaining.isEmpty()) remaining = ItemHandlerHelper.insertItemStacked(inventory, remaining, false);
        if (remaining.isEmpty()) return true;
        if (remaining.getCount() != drop.getItem().getCount()) drop.setItem(remaining);
        return false;
    }
}
