package com.moakiee.ae2lt.tiangong;

import java.util.Collection;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;

import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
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
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

public final class MagnetDrops {
    private static final String TRIDENT_MARK = "ae2lt:magnet_trident";

    private MagnetDrops() {}

    static boolean installed(ItemStack tool) {
        if ((!tool.is(ModItems.TIANGONG) && !tool.is(ModItems.ELECTROMAGNETIC_RAILGUN))
                || !RailgunStructuralCore.hasCore(tool)) return false;
        if (tool.has(ModDataComponents.PHASE_OWNER)) {
            return tool.getOrDefault(ModDataComponents.PHASE_GUN, RailgunModuleEntries.EMPTY)
                    .getCount(RailgunModuleType.MAGNET) > 0;
        }
        if (tool.is(ModItems.TIANGONG)) {
            return tool.getOrDefault(ModDataComponents.TIANGONG_MODULES, TiangongModuleEntries.EMPTY)
                    .entries().stream().anyMatch(entry -> entry.is(ModItems.MAGNET_MODULE));
        }
        return RailgunModuleStorage.entryData(tool).getCount(RailgunModuleType.MAGNET) > 0;
    }

    private static MagnetMode mode(ItemStack tool) {
        return installed(tool) ? tool.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT).magnetMode()
                : MagnetMode.OFF;
    }

    static void markTrident(ItemStack tool, ThrownTrident trident) {
        var mode = mode(tool);
        if (mode == MagnetMode.OFF) return;
        trident.getPersistentData().putBoolean(TRIDENT_MARK, true);
        var target = RailgunBinding.getBoundPos(tool);
        if (mode == MagnetMode.NETWORK && target != null) {
            trident.getWeaponItem().set(AEComponents.WIRELESS_LINK_TARGET, target);
        }
    }

    public static void blockDrops(BlockDropsEvent event) {
        if (event.getBreaker() instanceof ServerPlayer player && !event.getDrops().isEmpty()) {
            collect(player, event.getTool(), mode(event.getTool()), event.getDrops());
        }
    }

    public static void livingDrops(LivingDropsEvent event) {
        var source = event.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player) || event.getEntity() instanceof Player
                || event.getDrops().isEmpty()) return;
        if (source.is(DamageTypes.TRIDENT) && source.getDirectEntity() instanceof ThrownTrident trident
                && trident.getOwner() == player && trident.getPersistentData().getBoolean(TRIDENT_MARK)) {
            var projection = trident.getWeaponItem();
            collect(player, projection, projection.has(AEComponents.WIRELESS_LINK_TARGET)
                    ? MagnetMode.NETWORK : MagnetMode.INVENTORY, event.getDrops());
        } else if (source instanceof RailgunDamageSource
                || source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == player) {
            var weapon = source.getWeaponItem();
            if (weapon != null) collect(player, weapon, mode(weapon), event.getDrops());
        }
    }

    private static void collect(ServerPlayer player, ItemStack tool, MagnetMode mode, Collection<ItemEntity> drops) {
        if (mode == MagnetMode.OFF) return;
        var grid = mode == MagnetMode.NETWORK ? RailgunBinding.resolve(tool, player).grid() : null;
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        var iterator = drops.iterator();
        while (iterator.hasNext()) {
            var drop = iterator.next();
            if (drop.isRemoved() || drop.getItem().isEmpty()
                    || drop.getTarget() != null && !player.getUUID().equals(drop.getTarget())) continue;
            var remaining = drop.getItem().copy();
            if (grid != null) {
                long inserted = StorageHelper.poweredInsert(grid.getEnergyService(), grid.getStorageService().getInventory(),
                        AEItemKey.of(remaining), remaining.getCount(), IActionSource.ofPlayer(player), Actionable.MODULATE);
                remaining.shrink((int) inserted);
            }
            if (!remaining.isEmpty()) remaining = ItemHandlerHelper.insertItemStacked(inventory, remaining, false);
            if (remaining.isEmpty()) iterator.remove();
            else if (remaining.getCount() != drop.getItem().getCount()) drop.setItem(remaining);
        }
    }
}
