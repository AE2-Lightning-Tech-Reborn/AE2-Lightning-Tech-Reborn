package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import com.moakiee.ae2lt.network.LargeFactoryCatalogPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;

final class LargeFactoryCatalogSync {
    private static final AtomicLong REVISION = new AtomicLong();

    private LargeFactoryCatalogSync() {}

    static void send(OnDatapackSyncEvent event) {
        var level = event.getPlayerList().getServer().overworld();
        var recipes = LargeFactoryDisplayRecipes.collect(level.recipeAccess());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        byte[] data;
        try {
            LargeFactoryCatalogCodec.write(buffer, recipes);
            if (buffer.readableBytes() > LargeFactoryCatalogCodec.MAX_BYTES)
                throw new IllegalStateException("Factory recipe catalog exceeds the network size limit");
            data = new byte[buffer.readableBytes()];
            buffer.readBytes(data);
        } finally {
            buffer.release();
        }
        long revision = REVISION.incrementAndGet();
        int parts = Math.max(1, (data.length + LargeFactoryCatalogCodec.PART_BYTES - 1) / LargeFactoryCatalogCodec.PART_BYTES);
        for (int part = 0; part < parts; part++) {
            int from = part * LargeFactoryCatalogCodec.PART_BYTES;
            var packet = new LargeFactoryCatalogPacket(revision, part, parts,
                    Arrays.copyOfRange(data, from, Math.min(data.length, from + LargeFactoryCatalogCodec.PART_BYTES)));
            if (event.getPlayer() != null) PacketDistributor.sendToPlayer(event.getPlayer(), packet);
            else PacketDistributor.sendToAllPlayers(packet);
        }
    }
}
