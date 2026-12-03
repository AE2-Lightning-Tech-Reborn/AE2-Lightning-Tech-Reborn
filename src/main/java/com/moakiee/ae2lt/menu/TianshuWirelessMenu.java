package com.moakiee.ae2lt.menu;

import net.minecraft.server.level.ServerPlayer;

/** Marks portable Tianshu menus without linking optional WTLib types from the packet handler. */
public interface TianshuWirelessMenu {
    /** Recheck on the server thread before any AE2 action can mutate the old menu's host. */
    static boolean acceptPacket(ServerPlayer player) {
        var menu = player.containerMenu;
        if (!(menu instanceof TianshuWirelessMenu) || menu.stillValid(player)) return true;
        player.closeContainer();
        return false;
    }
}
