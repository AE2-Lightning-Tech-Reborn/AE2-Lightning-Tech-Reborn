package com.moakiee.ae2lt.crafting.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.netty.buffer.Unpooled;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;

import com.mojang.serialization.Lifecycle;

import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypesInternal;
import appeng.api.stacks.GenericStack;

import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot;

import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;

class UnencodedLoopSyncTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @Test
    void staleReportCannotSelectTheSameIndexInANewDiagnosis() {
        var key = LightningKey.HIGH_VOLTAGE;
        var member = new SourcePatternSnapshot(Identifier.parse("ae2:encoded_processing_pattern"), null, null);
        var output = new GenericStack(key, 1);
        var payload = new ClosedLoopPatternPayload(List.of(new ClosedLoopMemberPattern(member, 1)),
                List.of(output), List.of(), List.of(output), 1, 1, true);
        var loop = new UnencodedLoopSync.Loop(payload.seeds(), List.of(), payload.netOutputs(), List.of());
        var sync = new UnencodedLoopSync(List.of(new UnencodedLoopSync.Entry(key, 2L, List.of(loop))));
        var diagnosis = new UnencodedLoopDiagnostics.Diagnosis(sync, Map.of(key, List.of(payload)));
        assertSame(payload, diagnosis.resolve(key, 2L, 0));
        assertNull(diagnosis.resolve(key, 1L, 0));
        assertNull(diagnosis.resolve(key, 2L, 1));
    }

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
            var report = new UnencodedLoopSync(List.of(new UnencodedLoopSync.Entry(key, 9876543210L, loops)));
            report.writeToPacket(buffer);
            var received = new UnencodedLoopSync(buffer).find(key);
            assertEquals(loops, received.loops());
            assertEquals(0, buffer.readableBytes());

            assertEquals(9876543210L, received.revision());
            for (var action : EncodeUnencodedLoopPacket.Action.values()) {
                var request = new EncodeUnencodedLoopPacket(1, key, received.revision(),
                        received.loops().size() - 1, 3, 7, action);
                EncodeUnencodedLoopPacket.STREAM_CODEC.encode(buffer, request);
                assertEquals(request, EncodeUnencodedLoopPacket.STREAM_CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            }
        } finally {
            buffer.release();
            registryField.set(null, previousRegistry);
        }
    }
}
