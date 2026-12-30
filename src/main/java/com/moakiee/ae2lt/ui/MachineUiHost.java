package com.moakiee.ae2lt.ui;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import net.minecraft.world.entity.player.Player;

/**
 * A block entity whose GUI is a native LDLib {@link ModularUI}. The same method runs on the server and the
 * client, so it must build the same element structure on both; only visuals may differ by side.
 */
public interface MachineUiHost {
    ModularUI createUi(Player player);
}
