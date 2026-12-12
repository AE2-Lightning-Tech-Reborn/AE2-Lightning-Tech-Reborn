package com.moakiee.ae2lt.crafting.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryBuilder;
import net.minecraftforge.registries.RegistryManager;

import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypesInternal;
import appeng.api.stacks.GenericStack;

import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;
import com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot;

class UnencodedLoopSyncTest {
    @Test
    void staleReportCannotSelectTheSameIndexInANewDiagnosis() {
        com.moakiee.ae2lt.testing.MinecraftTestBootstrap.bootstrap();
        var key = LightningKey.HIGH_VOLTAGE;
        var member = new SourcePatternSnapshot(new ResourceLocation("ae2:encoded_processing_pattern"), null, null);
        var output = new GenericStack(key, 1);
        var payload = new ClosedLoopPatternPayload(List.of(new ClosedLoopMemberPattern(member, 1)),
                List.of(output), List.of(), List.of(output), 1, 1, true);
        var loop = new UnencodedLoopSync.Loop(payload.seeds(), List.of(), payload.netOutputs(), List.of());
        var sync = new UnencodedLoopSync(List.of(new UnencodedLoopSync.Entry(key, 2L, List.of(loop))));
        var diagnosis = new UnencodedLoopDiagnostics.Diagnosis(sync, Map.of(key, List.of(payload)));
        assertSame(payload, diagnosis.resolve(key, 2L, 0));
        assertNull(diagnosis.resolve(key, 1L, 0));
        assertNull(diagnosis.resolve(key, 2L, -1));
        assertNull(diagnosis.resolve(key, 2L, 1));
        assertNull(UnencodedLoopDiagnostics.Diagnosis.EMPTY.resolve(key, 2L, 0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void allTwentySixCandidatesRoundTripInOrderAndTheLastCanBeRequested() throws Exception {
        com.moakiee.ae2lt.testing.MinecraftTestBootstrap.bootstrap();
        var registryField = AEKeyTypesInternal.class.getDeclaredField("registry");
        registryField.setAccessible(true);
        var previousRegistry = registryField.get(null);
        var create = RegistryManager.class.getDeclaredMethod("createRegistry", ResourceLocation.class, RegistryBuilder.class);
        create.setAccessible(true);
        var name = new ResourceLocation("ae2lt_test", "loop_key_types");
        var registry = (IForgeRegistry<AEKeyType>) create.invoke(new RegistryManager("loop-test"), name,
                new RegistryBuilder<AEKeyType>().setName(name).disableSaving().disableSync());
        var key = LightningKey.HIGH_VOLTAGE;
        registry.register(key.getType().getId(), key.getType());
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            registryField.set(null, (Supplier<IForgeRegistry<AEKeyType>>) () -> registry);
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
                request.write(buffer);
                assertEquals(request, EncodeUnencodedLoopPacket.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            }
        } finally {
            buffer.release();
            registryField.set(null, previousRegistry);
        }
    }
}
