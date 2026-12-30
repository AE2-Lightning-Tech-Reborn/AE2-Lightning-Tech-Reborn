package com.moakiee.ae2lt.arc.network;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/**
 * C->S lightweight crosshair query sent when a player holds the Arc Analyzer.
 */
public record ArcAnalyzerQueryPacket(@Nullable BlockPos lookedPos) implements CustomPacketPayload {
    public static final Type<ArcAnalyzerQueryPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "arc_analyzer_query"));

    public static final StreamCodec<FriendlyByteBuf, ArcAnalyzerQueryPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                buf.writeBoolean(pkt.lookedPos != null);
                if (pkt.lookedPos != null) {
                    buf.writeBlockPos(pkt.lookedPos);
                }
            },
            buf -> new ArcAnalyzerQueryPacket(buf.readBoolean() ? buf.readBlockPos() : null)
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ArcAnalyzerQueryPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                WorldArcTickManager.handleAnalyzerQuery(player, packet.lookedPos());
            }
        });
    }
}
