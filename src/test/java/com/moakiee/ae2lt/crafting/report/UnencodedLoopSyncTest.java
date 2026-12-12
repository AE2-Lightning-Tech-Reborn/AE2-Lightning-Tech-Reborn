package com.moakiee.ae2lt.crafting.report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.netty.buffer.Unpooled;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;

import com.mojang.serialization.Lifecycle;

import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypesInternal;

import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;

class UnencodedLoopSyncTest {
    @Test
    void allTwentySixCandidatesRoundTripInOrderAndTheLastCanBeRequested() throws Exception {
        var registryField = AEKeyTypesInternal.class.getDeclaredField("registry");
        registryField.setAccessible(true);
        var previousRegistry = registryField.get(null);
        var registry = new MappedRegistry<>(AEKeyType.REGISTRY_KEY, Lifecycle.stable());
        var key = LightningKey.HIGH_VOLTAGE;
        Registry.register(registry, key.getType().getId(), key.getType());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            registryField.set(null, registry);
            var loops = IntStream.rangeClosed(1, 26)
                    .mapToObj(copies -> new UnencodedLoopSync.Loop(List.of(), List.of(), List.of(),
                            List.of(new UnencodedLoopSync.Member(copies, List.of(), List.of()))))
                    .toList();
            var report = new UnencodedLoopSync(List.of(new UnencodedLoopSync.Entry(key, loops.size(), loops)));
            report.writeToPacket(buffer);
            var received = new UnencodedLoopSync(buffer).find(key);
            assertEquals(loops, received.loops());
            assertEquals(0, buffer.readableBytes());

            var request = new EncodeUnencodedLoopPacket(1, key, received.loops().size() - 1);
            EncodeUnencodedLoopPacket.STREAM_CODEC.encode(buffer, request);
            assertEquals(request, EncodeUnencodedLoopPacket.STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
            registryField.set(null, previousRegistry);
        }
    }
}
