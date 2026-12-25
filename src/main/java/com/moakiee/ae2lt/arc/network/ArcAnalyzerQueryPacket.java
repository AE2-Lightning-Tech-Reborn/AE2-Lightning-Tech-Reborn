package com.moakiee.ae2lt.arc.network;

import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * C->S lightweight crosshair query sent when a player holds the Arc Analyzer.
 */
public record ArcAnalyzerQueryPacket(@Nullable BlockPos lookedPos) {
    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(lookedPos != null);
        if (lookedPos != null) {
            buf.writeBlockPos(lookedPos);
        }
    }

    public static ArcAnalyzerQueryPacket read(FriendlyByteBuf buf) {
        return new ArcAnalyzerQueryPacket(buf.readBoolean() ? buf.readBlockPos() : null);
    }

    public static void handle(ArcAnalyzerQueryPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                WorldArcTickManager.handleAnalyzerQuery(player, packet.lookedPos());
            }
        });
        ctx.setPacketHandled(true);
    }
}
