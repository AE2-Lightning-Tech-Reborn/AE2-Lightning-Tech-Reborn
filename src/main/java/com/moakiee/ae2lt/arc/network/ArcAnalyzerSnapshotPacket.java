package com.moakiee.ae2lt.arc.network;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * S->C on-demand diagnostic snapshot sent ONLY to players holding the Arc Analyzer.
 * Carries up to 4 watched/auto-followed circuits plus crosshair target diff hints.
 */
public record ArcAnalyzerSnapshotPacket(
        long arcTick,
        boolean boundMode,
        List<CircuitSnapshot> circuits,
        @Nullable TargetBlockHint targetHint,
        @Nullable StandHint standHint
) implements CustomPacketPayload {

    public record StandHint(String itemKey, boolean finished, String hits) {
        private static void write(FriendlyByteBuf buf, StandHint hint) {
            buf.writeUtf(hint.itemKey, 256);
            buf.writeBoolean(hint.finished);
            buf.writeUtf(hint.hits, 128);
        }

        private static StandHint read(FriendlyByteBuf buf) {
            return new StandHint(buf.readUtf(256), buf.readBoolean(), buf.readUtf(128));
        }
    }

    public static final int MAX_RAYS = 64;

    public static final Type<ArcAnalyzerSnapshotPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "arc_analyzer_snapshot"));

    public record RaySnapshot(
            boolean valid,
            boolean breakdown,
            int length,
            int resistance,
            int coldGap,
            int cost,
            boolean fired,
            String deflectorDirections,
            ArcBlockReason blockReason,
            BlockPos blockedAt,
            List<BlockPos> points
    ) {
        static void write(FriendlyByteBuf buf, RaySnapshot r) {
            buf.writeBoolean(r.valid);
            buf.writeBoolean(r.breakdown);
            buf.writeVarInt(r.length);
            buf.writeVarInt(r.resistance);
            buf.writeVarInt(r.coldGap);
            buf.writeVarInt(r.cost);
            buf.writeBoolean(r.fired);
            buf.writeUtf(r.deflectorDirections, 128);
            buf.writeEnum(r.blockReason);
            buf.writeBlockPos(r.blockedAt);
            buf.writeVarInt(r.points.size());
            for (BlockPos p : r.points) {
                buf.writeBlockPos(p);
            }
        }

        static RaySnapshot read(FriendlyByteBuf buf) {
            boolean valid = buf.readBoolean();
            boolean breakdown = buf.readBoolean();
            int len = buf.readVarInt();
            int res = buf.readVarInt();
            int cold = buf.readVarInt();
            int cost = buf.readVarInt();
            boolean fired = buf.readBoolean();
            String directions = buf.readUtf(128);
            ArcBlockReason reason = buf.readEnum(ArcBlockReason.class);
            BlockPos blockedAt = buf.readBlockPos();
            int n = Math.min(64, Math.max(0, buf.readVarInt()));
            List<BlockPos> pts = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                pts.add(buf.readBlockPos());
            }
            return new RaySnapshot(valid, breakdown, len, res, cold, cost, fired, directions, reason, blockedAt, pts);
        }
    }

    public record CircuitSnapshot(
            int colorIndex,
            BlockPos dischargerPos,
            int energy,
            int effMaxEnergy,
            boolean hysteresisLatched,
            int effMaxPower,
            int matrixCount,
            boolean active,
            int age,
            boolean surge,
            boolean shorted,
            boolean partialUnloaded,
            ArcRouteSelector.CircuitStatus status,
            int detailRequired,
            int detailLimit,
            List<RaySnapshot> rays
    ) {
        static void write(FriendlyByteBuf buf, CircuitSnapshot c) {
            buf.writeByte(c.colorIndex);
            buf.writeBlockPos(c.dischargerPos);
            buf.writeVarInt(c.energy);
            buf.writeVarInt(c.effMaxEnergy);
            buf.writeBoolean(c.hysteresisLatched);
            buf.writeVarInt(c.effMaxPower);
            buf.writeVarInt(c.matrixCount);
            buf.writeBoolean(c.active);
            buf.writeVarInt(c.age);
            buf.writeBoolean(c.surge);
            buf.writeBoolean(c.shorted);
            buf.writeBoolean(c.partialUnloaded);
            buf.writeEnum(c.status);
            buf.writeVarInt(c.detailRequired);
            buf.writeVarInt(c.detailLimit);
            buf.writeVarInt(c.rays.size());
            for (RaySnapshot r : c.rays) {
                RaySnapshot.write(buf, r);
            }
        }

        static CircuitSnapshot read(FriendlyByteBuf buf) {
            int color = buf.readByte() & 0xFF;
            BlockPos pos = buf.readBlockPos();
            int energy = buf.readVarInt();
            int maxE = buf.readVarInt();
            boolean latched = buf.readBoolean();
            int maxP = buf.readVarInt();
            int mat = buf.readVarInt();
            boolean active = buf.readBoolean();
            int age = buf.readVarInt();
            boolean surge = buf.readBoolean();
            boolean shorted = buf.readBoolean();
            boolean partial = buf.readBoolean();
            ArcRouteSelector.CircuitStatus status = buf.readEnum(ArcRouteSelector.CircuitStatus.class);
            int dReq = buf.readVarInt();
            int dLim = buf.readVarInt();
            int rayCount = Math.min(MAX_RAYS, Math.max(0, buf.readVarInt()));
            List<RaySnapshot> rays = new ArrayList<>(rayCount);
            for (int i = 0; i < rayCount; i++) {
                rays.add(RaySnapshot.read(buf));
            }
            return new CircuitSnapshot(color, pos, energy, maxE, latched, maxP, mat, active, age, surge, shorted, partial, status, dReq, dLim, rays);
        }
    }

    public record TargetBlockHint(
            BlockPos pos,
            String blockKey,
            int heat,
            int targetHeat,
            int idleTicks,
            int maxHold,
            int axesMask,
            boolean stepped,
            int requiredAxes,
            int minLength,
            boolean requireSurge,
            boolean coldGapExempt,
            String lastFailureKey,
            int failureParamA,
            int failureParamB,
            String challengeStatus,
            int challengeTick,
            BlockPos challengePosition,
            String state,
            String ranges,
            String selection,
            String missingItem,
            @Nullable BlockPos stand
    ) {
        static void write(FriendlyByteBuf buf, TargetBlockHint h) {
            buf.writeBlockPos(h.pos);
            buf.writeUtf(h.blockKey, 128);
            buf.writeVarInt(h.heat);
            buf.writeVarInt(h.targetHeat);
            buf.writeVarInt(h.idleTicks);
            buf.writeVarInt(h.maxHold);
            buf.writeVarInt(h.axesMask);
            buf.writeBoolean(h.stepped);
            buf.writeVarInt(h.requiredAxes);
            buf.writeVarInt(h.minLength);
            buf.writeBoolean(h.requireSurge);
            buf.writeBoolean(h.coldGapExempt);
            buf.writeUtf(h.lastFailureKey, 128);
            buf.writeVarInt(h.failureParamA);
            buf.writeVarInt(h.failureParamB);
            buf.writeUtf(h.challengeStatus, 32);
            buf.writeVarInt(h.challengeTick);
            buf.writeBlockPos(h.challengePosition);
            buf.writeUtf(h.state, 64);
            buf.writeUtf(h.ranges, 64);
            buf.writeUtf(h.selection, 96);
            buf.writeUtf(h.missingItem, 256);
            buf.writeNullable(h.stand, (b, pos) -> b.writeBlockPos(pos));
        }

        static TargetBlockHint read(FriendlyByteBuf buf) {
            return new TargetBlockHint(
                    buf.readBlockPos(),
                    buf.readUtf(128),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readUtf(128),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readUtf(32),
                    buf.readVarInt(),
                    buf.readBlockPos(),
                    buf.readUtf(64),
                    buf.readUtf(64),
                    buf.readUtf(96),
                    buf.readUtf(256),
                    buf.readNullable(b -> b.readBlockPos())
            );
        }
    }

    public static final StreamCodec<FriendlyByteBuf, ArcAnalyzerSnapshotPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                buf.writeVarLong(pkt.arcTick);
                buf.writeBoolean(pkt.boundMode);
                buf.writeVarInt(pkt.circuits.size());
                for (CircuitSnapshot c : pkt.circuits) {
                    CircuitSnapshot.write(buf, c);
                }
                buf.writeBoolean(pkt.targetHint != null);
                if (pkt.targetHint != null) {
                    TargetBlockHint.write(buf, pkt.targetHint);
                }
                buf.writeNullable(pkt.standHint, StandHint::write);
            },
            buf -> {
                long arcTick = buf.readVarLong();
                boolean boundMode = buf.readBoolean();
                int cCount = Math.min(8, Math.max(0, buf.readVarInt()));
                List<CircuitSnapshot> circuits = new ArrayList<>(cCount);
                for (int i = 0; i < cCount; i++) {
                    circuits.add(CircuitSnapshot.read(buf));
                }
                TargetBlockHint hint = buf.readBoolean() ? TargetBlockHint.read(buf) : null;
                return new ArcAnalyzerSnapshotPacket(arcTick, boundMode, circuits, hint, buf.readNullable(StandHint::read));
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ArcAnalyzerSnapshotPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ArcClientPacketBridge.onAnalyzerSnapshot(packet));
    }
}
