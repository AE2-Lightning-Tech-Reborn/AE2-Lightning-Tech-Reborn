package com.moakiee.ae2lt.integration.mest.client;

import com.lhy.mest.client.MESTScreen;
import com.lhy.mest.client.dock.PanelSideBar;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.network.OpenFrequencyMenuPacket;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Reborn moved these client APIs; MEST 0.0.3.0 still links their former package. */
public final class MestFrequencyButtons {
    private final TextureToggleButton binding = createCardButton();
    public MestFrequencyButtons(PanelSideBar bar) {
        binding.visible = false;
        bar.add(binding);
    }
    private static TextureToggleButton createCardButton() {
        var button = new TextureToggleButton(TextureToggleButton.ButtonType.FREQUENCY_BIND,
                ignored -> PacketDistributor.sendToServer(OpenFrequencyMenuPacket.forCard()));
        var tooltip = List.<Component>of(Component.translatable("ae2lt.gui.button.open_frequency_card"));
        button.setTooltipOff(tooltip);
        button.setTooltipOn(tooltip);
        return button;
    }
    public void update(MESTScreen screen) {
        binding.visible = false;
        var upgrades = screen.getHost().getUpgrades();
        for (int i = 0; i < upgrades.size(); i++) {
            var stack = upgrades.getStackInSlot(i);
            if (stack.getItem() instanceof OverloadedFrequencyCardItem) {
                binding.visible = true;
                break;
            }
        }
    }
}
