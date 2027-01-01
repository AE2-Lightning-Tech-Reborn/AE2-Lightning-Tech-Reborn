package com.moakiee.ae2lt.network;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraftforge.network.NetworkEvent;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;

public record DashPacket() {
public static DashPacket decode(FriendlyByteBuf buf) {
        return new DashPacket();
    }

    public void write(FriendlyByteBuf buf) {}

    public static void handle(DashPacket payload, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                com.moakiee.ae2lt.celestweave.module.DashSubmodule.applyDash(
                        player,
                        CelestweaveEquipmentAccess.findArmor(player, EquipmentSlot.FEET));
            }
        });
        ctx.setPacketHandled(true);
    }
}
