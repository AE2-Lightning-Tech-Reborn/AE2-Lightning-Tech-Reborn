package com.moakiee.ae2lt.network;

import com.moakiee.ae2lt.item.ManualConnectionMode;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.item.TerminalCardAccess;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.network.NetworkEvent;

public record CycleFrequencyCardModePacket(InteractionHand hand, boolean forward) {
    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(hand);
        buf.writeBoolean(forward);
    }

    public static CycleFrequencyCardModePacket decode(FriendlyByteBuf buf) {
        return new CycleFrequencyCardModePacket(buf.readEnum(InteractionHand.class), buf.readBoolean());
    }

    public static void handle(CycleFrequencyCardModePacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) packet.cycle(player);
        });
    }

    private void cycle(ServerPlayer player) {
        var held = player.getItemInHand(hand);
        var card = OverloadedFrequencyCardItem.heldCard(held);
        if (card.isEmpty()) return;
        var data = OverloadedFrequencyCardItem.getData(card);
        if (data.isBound() && !data.canBeUsedBy(player.getUUID())) {
            player.displayClientMessage(Component.translatable("ae2lt.frequency_card.card_owner_mismatch")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        boolean fe = AppFluxBridge.canUseEnergyHandler();
        if (!data.manualMode().canCycle(fe)) return;
        var mode = fe ? data.manualMode().cycle(forward) : ManualConnectionMode.ME;
        if (held.getItem() instanceof OverloadedFrequencyCardItem) {
            OverloadedFrequencyCardItem.setData(card, data.withManualMode(mode));
        } else if (!TerminalCardAccess.updateCard(held, current -> current.withManualMode(mode))) {
            return;
        }
        player.getInventory().setChanged();
        player.displayClientMessage(OverloadedFrequencyCardItem.manualModeLabel(mode), true);
    }
}
