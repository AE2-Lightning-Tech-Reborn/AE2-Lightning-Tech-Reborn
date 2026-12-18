package com.moakiee.ae2lt.network.tianshu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class UploadTargetsPacketCodecTest {
    @Test
    void queryAndReplyPreserveIndependentMenuRequestAndRevision() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var query = new RequestUploadTargetsPacket(17, Integer.MAX_VALUE);
            query.write(buffer);
            assertEquals(query, RequestUploadTargetsPacket.decode(buffer));
            assertEquals(0, buffer.readableBytes());

            var reply = new UploadTargetsSyncPacket(query.containerId(), 300, List.of(), query.requestId());
            reply.write(buffer);
            assertEquals(reply, UploadTargetsSyncPacket.decode(buffer));
            assertEquals(0, buffer.readableBytes());

            var refresh = new UploadTargetsSyncPacket(query.containerId(), 301, List.of());
            refresh.write(buffer);
            var decoded = UploadTargetsSyncPacket.decode(buffer);
            assertEquals(refresh, decoded);
            assertEquals(0, decoded.requestId());
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}
