package com.moakiee.ae2lt.network.hub;

import java.util.function.Supplier;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkEvent;

import com.moakiee.ae2lt.menu.hub.DeviceHubHost;

/** Client-selected entity id is only a hint; ownership and reach are checked on the server. */
public record OpenEntityDeviceHubPacket(int entityId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
    }

    public static OpenEntityDeviceHubPacket decode(FriendlyByteBuf buf) {
        return new OpenEntityDeviceHubPacket(buf.readVarInt());
    }

    public static void handle(OpenEntityDeviceHubPacket packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null && player.level().getEntity(packet.entityId()) instanceof LivingEntity wearer) {
                DeviceHubHost.openForEntity(player, wearer);
            }
        });
        ctx.setPacketHandled(true);
    }
}
