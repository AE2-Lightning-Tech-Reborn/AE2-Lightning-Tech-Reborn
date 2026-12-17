package com.moakiee.ae2lt.client.frequency;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.network.CycleFrequencyCardModePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class FrequencyCardScrollHandler {
    private FrequencyCardScrollHandler() {
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (event.getScrollDeltaY() == 0.0D || !Screen.hasShiftDown()) {
            return;
        }

        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        for (var hand : InteractionHand.values()) {
            var card = OverloadedFrequencyCardItem.heldCard(player.getItemInHand(hand));
            if (card.isEmpty()) continue;
            if (!OverloadedFrequencyCardItem.getData(card).manualMode().canCycle(AppFluxBridge.canUseEnergyHandler())) return;
            PacketDistributor.sendToServer(new CycleFrequencyCardModePacket(hand, event.getScrollDeltaY() > 0));
            event.setCanceled(true);
            return;
        }
    }
}
