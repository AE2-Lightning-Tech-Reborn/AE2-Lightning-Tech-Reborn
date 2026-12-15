package com.moakiee.ae2lt.network;

import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record LargeFactoryCatalogPacket(long revision, int part, int parts, byte[] data) implements CustomPacketPayload {
    public static final Type<LargeFactoryCatalogPacket> TYPE = new Type<>(NetworkInit.id("large_factory_catalog"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LargeFactoryCatalogPacket> STREAM_CODEC =
            StreamCodec.ofMember(LargeFactoryCatalogPacket::write, LargeFactoryCatalogPacket::read);

    public LargeFactoryCatalogPacket {
        if (parts < 1 || parts > LargeFactoryCatalogCodec.MAX_PARTS || part < 0 || part >= parts
                || data.length > LargeFactoryCatalogCodec.PART_BYTES)
            throw new IllegalArgumentException("Invalid factory catalog packet");
        data = data.clone();
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(revision);
        buffer.writeVarInt(part);
        buffer.writeVarInt(parts);
        buffer.writeByteArray(data);
    }

    private static LargeFactoryCatalogPacket read(RegistryFriendlyByteBuf buffer) {
        return new LargeFactoryCatalogPacket(buffer.readVarLong(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readByteArray(LargeFactoryCatalogCodec.PART_BYTES));
    }

    @Override public Type<LargeFactoryCatalogPacket> type() { return TYPE; }

    public static void handle(LargeFactoryCatalogPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogClient.accept(
                packet, context.player().registryAccess()));
    }
}
