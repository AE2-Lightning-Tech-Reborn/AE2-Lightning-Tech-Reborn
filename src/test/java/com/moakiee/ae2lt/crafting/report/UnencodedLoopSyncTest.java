package com.moakiee.ae2lt.crafting.report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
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

import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;

class UnencodedLoopSyncTest {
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
            var report = new UnencodedLoopSync(List.of(new UnencodedLoopSync.Entry(key, loops.size(), loops)));
            report.writeToPacket(buffer);
            var received = new UnencodedLoopSync(buffer).find(key);
            assertEquals(loops, received.loops());
            assertEquals(0, buffer.readableBytes());

            var request = new EncodeUnencodedLoopPacket(1, key, received.loops().size() - 1, 1, 1);
            request.write(buffer);
            assertEquals(request, EncodeUnencodedLoopPacket.decode(buffer));
        } finally {
            buffer.release();
            registryField.set(null, previousRegistry);
        }
    }
}
