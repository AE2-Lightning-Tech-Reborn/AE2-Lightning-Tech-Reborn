package com.moakiee.ae2lt.menu.hub;

import com.moakiee.ae2lt.celestweave.ArmorWearer;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.PhaseSession;
import com.moakiee.ae2lt.ui.DeviceHubUi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Entry point and access checks for opening the Tiangong/DeviceHub UI. */
public final class DeviceHubHost {
    private DeviceHubHost() {
    }

    public static void open(ServerPlayer player, int defaultTab) {
        if (!player.isAlive() || player.isSpectator() || player.containerMenu != player.inventoryMenu
                || Gear.equipped(player).isEmpty()) return;
        PhaseSession.open(player, null, false);
    }

    public static boolean canConfigure(Player player, LivingEntity wearer) {
        return wearer == player || (!(wearer instanceof Player) && wearer.isAlive() && !wearer.isRemoved()
                && wearer.level() == player.level()
                && ArmorWearer.isOwnedBy(wearer, player)
                && player.canInteractWithEntity(wearer, 1.0D));
    }

    public static void openForEntity(ServerPlayer player, LivingEntity wearer) {
        if (wearer == player) {
            open(player, DeviceHubUi.TAB_CHESTPLATE);
            return;
        }
        if (!canConfigure(player, wearer) || !player.hasLineOfSight(wearer)) {
            return;
        }
        int tab = resolveDefaultTab(wearer, DeviceHubUi.TAB_CHESTPLATE);
        if (tab >= 0) {
            DeviceHubUi.open(player, tab, wearer);
        }
    }

    /** Map an equipment slot to its corresponding hub tab index. */
    public static int tabForArmorSlot(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> 0;
            case CHEST -> 1;
            case LEGS -> 2;
            case FEET -> 3;
            default -> 1;
        };
    }

    private static int resolveDefaultTab(LivingEntity player, int defaultTab) {
        if (hasDeviceForTab(player, defaultTab)) {
            return defaultTab;
        }
        for (int tab = 0; tab < DeviceHubUi.TAB_COUNT; tab++) {
            if (hasDeviceForTab(player, tab)) {
                return tab;
            }
        }
        return -1;
    }

    private static boolean hasDeviceForTab(LivingEntity player, int tab) {
        return switch (tab) {
            case DeviceHubUi.TAB_HELMET -> hasArmor(player, EquipmentSlot.HEAD);
            case DeviceHubUi.TAB_CHESTPLATE -> hasArmor(player, EquipmentSlot.CHEST);
            case DeviceHubUi.TAB_LEGGINGS -> hasArmor(player, EquipmentSlot.LEGS);
            case DeviceHubUi.TAB_BOOTS -> hasArmor(player, EquipmentSlot.FEET);
            case DeviceHubUi.TAB_RAILGUN -> hasRailgun(player);
            default -> false;
        };
    }

    private static boolean hasArmor(LivingEntity player, EquipmentSlot slot) {
        return !CelestweaveEquipmentAccess.findArmor(player, slot).isEmpty();
    }

    private static boolean hasRailgun(LivingEntity player) {
        return player.getMainHandItem().getItem() instanceof ElectromagneticRailgunItem
                || player.getOffhandItem().getItem() instanceof ElectromagneticRailgunItem;
    }
}
