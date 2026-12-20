package com.moakiee.ae2lt.client.frequency;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.network.CycleFrequencyCardModePacket;
import com.moakiee.ae2lt.network.NetworkInit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.InputEvent;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class FrequencyCardScrollHandler {
    private FrequencyCardScrollHandler() {
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (event.getScrollDelta() == 0.0D || !Screen.hasShiftDown()) {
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
            NetworkInit.sendToServer(new CycleFrequencyCardModePacket(hand, event.getScrollDelta() > 0));
            event.setCanceled(true);
            return;
        }
    }
}
