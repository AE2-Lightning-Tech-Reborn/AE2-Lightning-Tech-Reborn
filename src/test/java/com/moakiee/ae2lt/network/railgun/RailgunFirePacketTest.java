package com.moakiee.ae2lt.network.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class RailgunFirePacketTest {
    @Test
    void codecPreservesImpactSoundRouting() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (boolean impactSoundPlayedOnServer : new boolean[] {false, true}) {
                var packet = new RailgunFirePacket(
                        UUID.randomUUID(),
                        new Vec3(1.0D, 2.0D, 3.0D),
                        new Vec3(4.0D, 5.0D, 6.0D),
                        List.of(new Vec3(7.0D, 8.0D, 9.0D)),
                        3,
                        true,
                        true,
                        12.0F,
                        impactSoundPlayedOnServer);

                packet.write(buffer);

                assertEquals(packet, RailgunFirePacket.decode(buffer));
                assertFalse(buffer.isReadable());
                buffer.clear();
            }
        } finally {
            buffer.release();
        }
    }

    @Test
    void clientPlaysImpactOnlyWhenServerWillNotBroadcastIt() {
        var serverImpact = packet(true, true, true);
        var clientImpact = packet(true, true, false);
        var nonMaxShot = packet(true, false, false);
        var mutedShot = packet(false, true, false);

        assertFalse(serverImpact.shouldPlayImpactSoundLocally());
        assertTrue(clientImpact.shouldPlayImpactSoundLocally());
        assertFalse(nonMaxShot.shouldPlayImpactSoundLocally());
        assertFalse(mutedShot.shouldPlayImpactSoundLocally());
    }

    private static RailgunFirePacket packet(
            boolean soundEnabled,
            boolean isMax,
            boolean impactSoundPlayedOnServer) {
        return new RailgunFirePacket(
                UUID.randomUUID(),
                Vec3.ZERO,
                Vec3.ZERO,
                List.of(),
                3,
                isMax,
                soundEnabled,
                0.0F,
                impactSoundPlayedOnServer);
    }
}
