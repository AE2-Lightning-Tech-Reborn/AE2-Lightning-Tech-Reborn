package com.moakiee.ae2lt.arc.network;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * S->C packet sending active fired arc polylines and nearby ionization/catalyst markers
 * to players within visualSyncRangeBlocks. Zero entity overhead.
 */
public record ArcVisualSyncPacket(
        long arcTick,
        int durationTicks,
        List<ArcBeamData> beams,
        List<BlockPos> ionizedCells,
        List<BlockPos> catalystCells,
        List<BlockPos> formedCells
) implements CustomPacketPayload {

    public static final Type<ArcVisualSyncPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "arc_visual_sync"));

    public record ArcBeamData(
            long circuitKey,
            int colorIndex,
            boolean surge,
            int age,
            int length,
            List<BlockPos> points
    ) {
        public static void write(FriendlyByteBuf buf, ArcBeamData beam) {
            buf.writeLong(beam.circuitKey);
            buf.writeByte(beam.colorIndex);
            buf.writeBoolean(beam.surge);
            buf.writeVarInt(beam.age);
            buf.writeVarInt(beam.length);
            buf.writeVarInt(beam.points.size());
            for (BlockPos p : beam.points) {
                buf.writeBlockPos(p);
            }
        }

        public static ArcBeamData read(FriendlyByteBuf buf) {
            long circuitKey = buf.readLong();
            int colorIndex = buf.readByte() & 0xFF;
            boolean surge = buf.readBoolean();
            int age = buf.readVarInt();
            int length = buf.readVarInt();
            int count = Math.min(64, Math.max(0, buf.readVarInt()));
            List<BlockPos> pts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                pts.add(buf.readBlockPos());
            }
            return new ArcBeamData(circuitKey, colorIndex, surge, age, length, pts);
        }
    }

    public static final StreamCodec<FriendlyByteBuf, ArcVisualSyncPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                buf.writeVarLong(pkt.arcTick);
                buf.writeVarInt(pkt.durationTicks);
                buf.writeVarInt(pkt.beams.size());
                for (ArcBeamData beam : pkt.beams) {
                    ArcBeamData.write(buf, beam);
                }
                buf.writeVarInt(pkt.ionizedCells.size());
                for (BlockPos p : pkt.ionizedCells) {
                    buf.writeBlockPos(p);
                }
                buf.writeVarInt(pkt.catalystCells.size());
                for (BlockPos p : pkt.catalystCells) {
                    buf.writeBlockPos(p);
                }
                buf.writeVarInt(pkt.formedCells.size());
                for (BlockPos p : pkt.formedCells) {
                    buf.writeBlockPos(p);
                }
            },
            buf -> {
                long arcTick = buf.readVarLong();
                int duration = buf.readVarInt();
                int beamCount = Math.min(256, Math.max(0, buf.readVarInt()));
                List<ArcBeamData> beams = new ArrayList<>(beamCount);
                for (int i = 0; i < beamCount; i++) {
                    beams.add(ArcBeamData.read(buf));
                }
                int ionCount = Math.min(512, Math.max(0, buf.readVarInt()));
                List<BlockPos> ionized = new ArrayList<>(ionCount);
                for (int i = 0; i < ionCount; i++) {
                    ionized.add(buf.readBlockPos());
                }
                int catCount = Math.min(256, Math.max(0, buf.readVarInt()));
                List<BlockPos> catalysts = new ArrayList<>(catCount);
                for (int i = 0; i < catCount; i++) {
                    catalysts.add(buf.readBlockPos());
                }
                int formCount = Math.min(128, Math.max(0, buf.readVarInt()));
                List<BlockPos> formed = new ArrayList<>(formCount);
                for (int i = 0; i < formCount; i++) {
                    formed.add(buf.readBlockPos());
                }
                return new ArcVisualSyncPacket(arcTick, duration, beams, ionized, catalysts, formed);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ArcVisualSyncPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ArcClientPacketBridge.onVisualSync(packet));
    }
}
