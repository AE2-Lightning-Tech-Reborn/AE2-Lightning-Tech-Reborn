package com.moakiee.ae2lt.network.tianshu;

import java.util.function.Supplier;

import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record EncodeUnencodedLoopPacket(int containerId, AEKey what, int candidate,
                                        int executionSeedMultiplier, int storedTaskMultiplier) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        AEKey.writeKey(buf, what);
        buf.writeVarInt(candidate);
        buf.writeVarInt(executionSeedMultiplier);
        buf.writeVarInt(storedTaskMultiplier);
    }

    public static EncodeUnencodedLoopPacket decode(FriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        var what = AEKey.readKey(buf);
        int candidate = buf.readVarInt();
        int executionSeedMultiplier = buf.readVarInt();
        int storedTaskMultiplier = buf.readVarInt();
        if (what == null || candidate < 0 || candidate >= UnencodedLoopSync.MAX_LOOPS
                || executionSeedMultiplier < 1 || storedTaskMultiplier < 1) {
            throw new DecoderException("Invalid unencoded loop request");
        }
        return new EncodeUnencodedLoopPacket(containerId, what, candidate,
                executionSeedMultiplier, storedTaskMultiplier);
    }

    public static void handle(EncodeUnencodedLoopPacket packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player != null && player.containerMenu.containerId == packet.containerId()
                    && player.containerMenu instanceof CraftingReportMenuState report) {
                report.ae2lt$encodeUnencodedLoop(player, packet.what(), packet.candidate(),
                        packet.executionSeedMultiplier(), packet.storedTaskMultiplier());
            }
        });
        ctx.setPacketHandled(true);
    }
}
