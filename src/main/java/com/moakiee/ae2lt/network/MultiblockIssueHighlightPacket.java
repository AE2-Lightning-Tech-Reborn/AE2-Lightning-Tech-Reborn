package com.moakiee.ae2lt.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server-to-client diagnostic highlight positions for any multiblock controller recheck. */
public record MultiblockIssueHighlightPacket(List<Entry> entries) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 16;
    public static final Type<MultiblockIssueHighlightPacket> TYPE =
            new Type<>(NetworkInit.id("multiblock_issue_highlight"));
    public static final StreamCodec<FriendlyByteBuf, MultiblockIssueHighlightPacket> STREAM_CODEC =
            StreamCodec.of(MultiblockIssueHighlightPacket::encode, MultiblockIssueHighlightPacket::decode);

    public record Entry(BlockPos pos, boolean missing) {
        public Entry {
            pos = pos.immutable();
        }
    }

    public MultiblockIssueHighlightPacket {
        entries = entries == null ? List.of() : List.copyOf(entries.subList(0, Math.min(entries.size(), MAX_ENTRIES)));
    }

    private static void encode(FriendlyByteBuf buf, MultiblockIssueHighlightPacket packet) {
        buf.writeVarInt(packet.entries.size());
        for (var entry : packet.entries) {
            buf.writeBlockPos(entry.pos());
            buf.writeBoolean(entry.missing());
        }
    }

    private static MultiblockIssueHighlightPacket decode(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Invalid multiblock highlight count: " + count);
        }
        var list = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) {
            list.add(new Entry(buf.readBlockPos(), buf.readBoolean()));
        }
        return new MultiblockIssueHighlightPacket(list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(MultiblockIssueHighlightPacket packet, IPayloadContext context) {
        if (!FMLEnvironment.getDist().isClient()) {
            return;
        }
        context.enqueueWork(() -> ClientDispatch.apply(packet));
    }

    private static final class ClientDispatch {
        private static void apply(MultiblockIssueHighlightPacket packet) {
            com.moakiee.ae2lt.client.multiblock.MultiblockIssueHighlighter.highlightFromPacket(packet.entries());
        }
    }
}
