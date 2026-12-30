package com.moakiee.ae2lt.ui;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import appeng.menu.locator.MenuHostLocator;
import appeng.menu.locator.MenuLocators;
import com.moakiee.ae2lt.logic.management.RemoteDeviceSession;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Entry points for the machine GUIs that run on LDLib's native menu instead of an AE2 menu. */
public final class NativeUi {
    private NativeUi() {
    }

    public static MenuHostLocator submenuLocator(Player player, BlockEntity machine) {
        var remote = RemoteDeviceSession.locator(player);
        return remote != null ? remote : MenuLocators.forBlockEntity(machine);
    }

    /** Opens {@code blockEntity}'s native UI for {@code player}; false when it could not be opened. */
    public static boolean open(Player player, BlockEntity blockEntity) {
        return player instanceof ServerPlayer serverPlayer
                && BlockUIMenuType.openUI(serverPlayer, blockEntity.getBlockPos());
    }
}
