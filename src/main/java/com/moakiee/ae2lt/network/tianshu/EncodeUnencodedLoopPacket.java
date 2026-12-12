package com.moakiee.ae2lt.network.tianshu;

import java.util.function.Supplier;

import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record EncodeUnencodedLoopPacket(int containerId, AEKey what, long revision, int candidate,
                                        int executionSeedMultiplier, int storedTaskMultiplier, Action action) {
    public enum Action { GIVE, UPLOAD, UPLOAD_AND_REFILL }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        AEKey.writeKey(buf, what);
        buf.writeVarLong(revision);
        buf.writeVarInt(candidate);
        buf.writeVarInt(Math.max(1, executionSeedMultiplier));
        buf.writeVarInt(Math.max(1, storedTaskMultiplier));
        buf.writeEnum(action);
    }

    public static EncodeUnencodedLoopPacket decode(FriendlyByteBuf buf) {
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

    public static void handle(EncodeUnencodedLoopPacket packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player != null && player.containerMenu.containerId == packet.containerId()
                    && player.containerMenu instanceof CraftingReportMenuState report
                    && player.containerMenu.stillValid(player)) {
                report.ae2lt$encodeUnencodedLoop(player, packet);
            }
        });
        ctx.setPacketHandled(true);
    }
}
