package com.moakiee.ae2lt.network.tianshu;

import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.network.NetworkInit;
import appeng.api.stacks.AEKey;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Encodes and uploads one loop candidate shown on the crafting report's loop screen. */
public record EncodeUnencodedLoopPacket(
        int containerId,
        AEKey what,
        int candidate,
        int executionSeedMultiplier,
        int storedTaskMultiplier)
        implements CustomPacketPayload {
    public static final Type<EncodeUnencodedLoopPacket> TYPE =
            new Type<>(NetworkInit.id("encode_unencoded_loop"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EncodeUnencodedLoopPacket> STREAM_CODEC =
            StreamCodec.ofMember(EncodeUnencodedLoopPacket::write, EncodeUnencodedLoopPacket::decode);

    public EncodeUnencodedLoopPacket(int containerId, AEKey what, int candidate) {
        this(containerId, what, candidate, 1, 1);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        AEKey.writeKey(buf, what);
        buf.writeVarInt(candidate);
        buf.writeVarInt(Math.max(1, executionSeedMultiplier));
        buf.writeVarInt(Math.max(1, storedTaskMultiplier));
    }

    private static EncodeUnencodedLoopPacket decode(RegistryFriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        var what = AEKey.readKey(buf);
        int candidate = buf.readVarInt();
        int executionSeedMultiplier = buf.readVarInt();
        int storedTaskMultiplier = buf.readVarInt();
        if (what == null || candidate < 0 || candidate >= UnencodedLoopSync.MAX_LOOPS
                || executionSeedMultiplier < 1 || storedTaskMultiplier < 1) {
            throw new DecoderException("invalid unencoded loop request");
        }
        return new EncodeUnencodedLoopPacket(
                containerId, what, candidate, executionSeedMultiplier, storedTaskMultiplier);
    }

    @Override
    public Type<EncodeUnencodedLoopPacket> type() {
        return TYPE;
    }

    public static void handle(EncodeUnencodedLoopPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu.containerId == packet.containerId()
                    && player.containerMenu instanceof CraftingReportMenuState report) {
                report.ae2lt$encodeUnencodedLoop(
                        player,
                        packet.what(),
                        packet.candidate(),
                        packet.executionSeedMultiplier(),
                        packet.storedTaskMultiplier());
            }
        });
    }
}
