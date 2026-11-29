package com.moakiee.ae2lt.grid;

import java.util.ArrayList;
import java.util.List;

import appeng.menu.guisync.PacketWritable;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** One player's immutable pin order, also used by AE2's per-menu synchronization. */
public record FrequencyPins(List<Integer> ids) implements PacketWritable {
    public static final FrequencyPins EMPTY = new FrequencyPins(List.of());

    public FrequencyPins {
        ids = List.copyOf(ids);
    }

    public FrequencyPins(RegistryFriendlyByteBuf data) {
        this(data.readList(buf -> buf.readVarInt()));
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf data) {
        data.writeCollection(ids, (buf, id) -> buf.writeVarInt(id));
    }

    FrequencyPins withPinned(int id, boolean pinned) {
        if (ids.contains(id) == pinned) return this;
        var next = new ArrayList<>(ids);
        if (pinned) next.add(id);
        else next.remove(Integer.valueOf(id));
        return next.isEmpty() ? EMPTY : new FrequencyPins(next);
    }
}
