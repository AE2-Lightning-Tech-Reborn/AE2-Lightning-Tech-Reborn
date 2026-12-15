package com.moakiee.ae2lt.client.frequency;

import com.moakiee.ae2lt.network.ToggleFrequencyCardAutoConnectPacket;

import com.moakiee.ae2lt.client.widgets.TextureToggleButton;

import java.util.List;

import com.moakiee.ae2lt.menu.FrequencyBindingMenu;
import com.moakiee.ae2lt.network.OpenFrequencyMenuPacket;
import net.minecraft.network.chat.Component;

public final class FrequencyBindingClient {
    private FrequencyBindingClient() {
    }

    public static TextureToggleButton createToolbarButton(FrequencyBindingMenu menu) {
        var button = new TextureToggleButton(
                TextureToggleButton.ButtonType.FREQUENCY_BIND,
                ignored -> net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(OpenFrequencyMenuPacket.forBlock()));
        button.setTooltipAt(0, List.of(Component.translatable("ae2lt.gui.frequency.bind")));
        return button;
    }

    public static TextureToggleButton createCardToolbarButton() {
        var button = new TextureToggleButton(
                TextureToggleButton.ButtonType.FREQUENCY_BIND,
                ignored -> net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(OpenFrequencyMenuPacket.forCard()));
        button.setTooltipAt(0, List.of(Component.translatable("ae2lt.gui.button.open_frequency_card")));
        return button;
    }
}
