package com.moakiee.ae2lt.network.tianshu;

import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.network.NetworkInit;
import appeng.api.stacks.AEKey;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record EncodeUnencodedLoopPacket(
        int containerId,
        AEKey what,
        long revision,
        int candidate,
        int executionSeedMultiplier,
        int storedTaskMultiplier,
        Action action)
        implements CustomPacketPayload {
    public static final Type<EncodeUnencodedLoopPacket> TYPE =
            new Type<>(NetworkInit.id("encode_unencoded_loop"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EncodeUnencodedLoopPacket> STREAM_CODEC =
            StreamCodec.ofMember(EncodeUnencodedLoopPacket::write, EncodeUnencodedLoopPacket::decode);

    public enum Action { GIVE, UPLOAD, UPLOAD_AND_REFILL }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        AEKey.writeKey(buf, what);
        buf.writeVarLong(revision);
        buf.writeVarInt(candidate);
        buf.writeVarInt(Math.max(1, executionSeedMultiplier));
        buf.writeVarInt(Math.max(1, storedTaskMultiplier));
        buf.writeEnum(action);
    }

    private static EncodeUnencodedLoopPacket decode(RegistryFriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        var what = AEKey.readKey(buf);
        long revision = buf.readVarLong();
        int candidate = buf.readVarInt();
        int executionSeedMultiplier = buf.readVarInt();
        int storedTaskMultiplier = buf.readVarInt();
        if (what == null || candidate < 0
                || executionSeedMultiplier < 1 || storedTaskMultiplier < 1) {
            throw new DecoderException("invalid unencoded loop request");
        }
        return new EncodeUnencodedLoopPacket(
                containerId, what, revision, candidate, executionSeedMultiplier, storedTaskMultiplier,
                buf.readEnum(Action.class));
    }

    @Override
    public Type<EncodeUnencodedLoopPacket> type() {
        return TYPE;
    }

    public static void handle(EncodeUnencodedLoopPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu.containerId == packet.containerId()
                    && player.containerMenu instanceof CraftingReportMenuState report
                    && player.containerMenu.stillValid(player)) {
                report.ae2lt$encodeUnencodedLoop(player, packet);
            }
        });
    }
}
