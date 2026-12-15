package com.moakiee.ae2lt.grid;

import java.util.ArrayList;
import java.util.List;

import appeng.menu.guisync.PacketWritable;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** One player's immutable pin order, also used by AE2's per-menu synchronization. */
public record FrequencyPins(List<Integer> ids) implements PacketWritable {
    private static final StreamCodec<ByteBuf, List<Integer>> IDS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list());
    public static final FrequencyPins EMPTY = new FrequencyPins(List.of());

    public FrequencyPins {
        ids = List.copyOf(ids);
    }

    public FrequencyPins(RegistryFriendlyByteBuf data) {
        this(IDS.decode(data));
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf data) {
        IDS.encode(data, ids);
    }

    FrequencyPins withPinned(int id, boolean pinned) {
        if (ids.contains(id) == pinned) return this;
        var next = new ArrayList<>(ids);
        if (pinned) next.add(id);
        else next.remove(Integer.valueOf(id));
        return next.isEmpty() ? EMPTY : new FrequencyPins(next);
    }
}
