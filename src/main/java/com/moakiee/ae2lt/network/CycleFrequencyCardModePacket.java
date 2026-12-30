package com.moakiee.ae2lt.network;

import com.moakiee.ae2lt.item.ManualConnectionMode;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.item.TerminalCardAccess;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record CycleFrequencyCardModePacket(InteractionHand hand, boolean forward) implements CustomPacketPayload {
    public static final Type<CycleFrequencyCardModePacket> TYPE = new Type<>(NetworkInit.id("cycle_frequency_card_mode"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CycleFrequencyCardModePacket> STREAM_CODEC =
            StreamCodec.ofMember(CycleFrequencyCardModePacket::write, buf ->
                    new CycleFrequencyCardModePacket(buf.readEnum(InteractionHand.class), buf.readBoolean()));

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(hand);
        buf.writeBoolean(forward);
    }

    @Override
    public Type<CycleFrequencyCardModePacket> type() {
        return TYPE;
    }

    public static void handle(CycleFrequencyCardModePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) packet.cycle(player);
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
