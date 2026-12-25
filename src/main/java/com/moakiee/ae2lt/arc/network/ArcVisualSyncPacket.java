package com.moakiee.ae2lt.arc.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * S->C packet sending active fired arc polylines and nearby ionization/catalyst markers.
 */
public record ArcVisualSyncPacket(
        long arcTick,
        int durationTicks,
        List<ArcBeamData> beams,
        List<BlockPos> ionizedCells,
        List<BlockPos> catalystCells,
        List<BlockPos> formedCells
) {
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

    public void write(FriendlyByteBuf buf) {
        buf.writeVarLong(arcTick);
        buf.writeVarInt(durationTicks);
        buf.writeVarInt(beams.size());
        for (ArcBeamData beam : beams) {
            ArcBeamData.write(buf, beam);
        }
        buf.writeVarInt(ionizedCells.size());
        for (BlockPos p : ionizedCells) {
            buf.writeBlockPos(p);
        }
        buf.writeVarInt(catalystCells.size());
        for (BlockPos p : catalystCells) {
            buf.writeBlockPos(p);
        }
        buf.writeVarInt(formedCells.size());
        for (BlockPos p : formedCells) {
            buf.writeBlockPos(p);
        }
    }

    public static ArcVisualSyncPacket read(FriendlyByteBuf buf) {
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

    public static void handle(ArcVisualSyncPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ArcClientPacketBridge.onVisualSync(packet));
        ctx.setPacketHandled(true);
    }
}
