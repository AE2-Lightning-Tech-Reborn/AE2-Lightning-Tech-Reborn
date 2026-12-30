package com.moakiee.ae2lt.ui;

import com.moakiee.ae2lt.api.frequency.FrequencyBindingHost;
import com.moakiee.ae2lt.network.OpenFrequencyMenuPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Opens the frequency screen from a native machine UI, with the same access rules as the AE2 menus. */
public final class OpenFrequency {
    private OpenFrequency() {
    }

    public static void fromMachine(Player player, BlockEntity machine) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (!(machine instanceof FrequencyBindingHost host)) {
            serverPlayer.displayClientMessage(
                    Component.translatable("ae2lt.gui.error.rejected").withStyle(ChatFormatting.RED), true);
            return;
        }
        OpenFrequencyMenuPacket.openForHost(serverPlayer, NativeUi.submenuLocator(player, machine), host);
    }
}
