package com.moakiee.ae2lt.crafting.timewheel;

public interface DispatchWaitMenu {
    record Request(int cpu, long serial, int index, int revision) {
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Request> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.cpu());
                    buf.writeVarLong(value.serial());
                    buf.writeVarInt(value.index());
                    buf.writeVarInt(value.revision());
                }, buf -> new Request(buf.readVarInt(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt()));
    }
    String ae2lt$waits();
    int ae2lt$revision();
    String ae2lt$location();
    void ae2lt$locate(long serial, int index);
}
