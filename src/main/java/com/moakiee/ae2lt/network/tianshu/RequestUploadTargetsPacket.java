package com.moakiee.ae2lt.network.tianshu;

import java.util.function.Supplier;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import net.minecraft.server.level.ServerPlayer;

public record RequestUploadTargetsPacket(int containerId, int requestId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        buf.writeVarInt(requestId);
    }

    public static RequestUploadTargetsPacket decode(FriendlyByteBuf buf) {
        return new RequestUploadTargetsPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(RequestUploadTargetsPacket packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null && packet.requestId() > 0
                    && player.containerMenu instanceof TianshuPatternEncodingTermMenu menu
                    && menu.containerId == packet.containerId()) {
                menu.sendUploadTargets(player, packet.requestId());
            }
        });
        ctx.setPacketHandled(true);
    }
}
