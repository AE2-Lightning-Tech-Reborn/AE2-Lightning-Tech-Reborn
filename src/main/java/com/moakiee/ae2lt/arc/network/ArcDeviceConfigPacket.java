package com.moakiee.ae2lt.arc.network;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.blockentity.ArcDeflectorBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ProgrammableElectrodeBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C->S configuration update packet shared by all 4 arc device GUIs
 * (Discharger, Sequencer, Programmable Electrode, Deflector).
 */
public record ArcDeviceConfigPacket(
        BlockPos pos,
        Action action,
        int intArg
) implements CustomPacketPayload {

    public enum Action {
        CYCLE_REDSTONE_MODE,
        TOGGLE_SCHEDULE_MODE,
        SET_PERIOD,
        TOGGLE_STEP_BIT,
        TOGGLE_OUTPUT_FACE
    }

    public static final Type<ArcDeviceConfigPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "arc_device_config"));

    public static final StreamCodec<FriendlyByteBuf, ArcDeviceConfigPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                buf.writeBlockPos(pkt.pos);
                buf.writeEnum(pkt.action);
                buf.writeVarInt(pkt.intArg);
            },
            buf -> new ArcDeviceConfigPacket(buf.readBlockPos(), buf.readEnum(Action.class), buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ArcDeviceConfigPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            Level level = player.level();
            BlockPos pos = packet.pos();
            if (!level.isLoaded(pos)) {
                return;
            }
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 100.0) {
                return;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof ArcDischargerBlockEntity discharger) {
                if (packet.action() == Action.CYCLE_REDSTONE_MODE) {
                    discharger.setRedstoneMode(discharger.getRedstoneMode().next());
                }
            } else if (be instanceof ArcSequencerBlockEntity seq) {
                switch (packet.action()) {
                    case TOGGLE_SCHEDULE_MODE -> {
                        ArcSchedule cur = seq.getSchedule();
                        ArcSchedule.Mode next = cur.mode() == ArcSchedule.Mode.ALWAYS
                                ? ArcSchedule.Mode.CYCLE : ArcSchedule.Mode.ALWAYS;
                        seq.setSchedule(cur.withMode(next));
                    }
                    case SET_PERIOD -> seq.setSchedule(seq.getSchedule().withDevicePeriod(packet.intArg()));
                    case TOGGLE_STEP_BIT -> seq.setSchedule(seq.getSchedule().withToggledStep(packet.intArg()));
                    case TOGGLE_OUTPUT_FACE -> {
                        Direction[] dirs = Direction.values();
                        if (packet.intArg() >= 0 && packet.intArg() < dirs.length) {
                            seq.toggleFace(dirs[packet.intArg()]);
                        }
                    }
                    default -> {
                    }
                }
            } else if (be instanceof ProgrammableElectrodeBlockEntity prog) {
                switch (packet.action()) {
                    case TOGGLE_SCHEDULE_MODE -> {
                        ArcSchedule cur = prog.getSchedule();
                        ArcSchedule.Mode next = cur.mode() == ArcSchedule.Mode.ALWAYS
                                ? ArcSchedule.Mode.CYCLE : ArcSchedule.Mode.ALWAYS;
                        prog.setSchedule(cur.withMode(next));
                    }
                    case SET_PERIOD -> prog.setSchedule(prog.getSchedule().withDevicePeriod(packet.intArg()));
                    case TOGGLE_STEP_BIT -> prog.setSchedule(prog.getSchedule().withToggledStep(packet.intArg()));
                    default -> {
                    }
                }
            } else if (be instanceof ArcDeflectorBlockEntity defl) {
                switch (packet.action()) {
                    case TOGGLE_SCHEDULE_MODE -> {
                        ArcSchedule cur = defl.getSchedule();
                        ArcSchedule.Mode next = cur.mode() == ArcSchedule.Mode.ALWAYS
                                ? ArcSchedule.Mode.CYCLE : ArcSchedule.Mode.ALWAYS;
                        defl.setSchedule(cur.withMode(next));
                    }
                    case SET_PERIOD -> defl.setSchedule(defl.getSchedule().withDevicePeriod(packet.intArg()));
                    case TOGGLE_STEP_BIT -> defl.setSchedule(defl.getSchedule().withToggledStep(packet.intArg()));
                    default -> {
                    }
                }
            }
        });
    }
}
