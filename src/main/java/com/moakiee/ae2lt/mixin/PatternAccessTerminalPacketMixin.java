package com.moakiee.ae2lt.mixin;

import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.core.sync.packets.PatternAccessTerminalPacket;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.logic.provider.PatternUpdateBatches;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PatternAccessTerminalPacket.class, remap = false)
abstract class PatternAccessTerminalPacketMixin implements PatternUpdateBatches {
    @Unique private List<PatternAccessTerminalPacket> ae2lt$updates = List.of();

    @Override public List<PatternAccessTerminalPacket> ae2lt$additionalUpdates() { return ae2lt$updates; }
    @Override public void ae2lt$setAdditionalUpdates(List<PatternAccessTerminalPacket> updates) { ae2lt$updates = updates; }

    // AE2 15 serializes in the constructor. Split before encoding so the first packet alone resets the inventory.
    @WrapOperation(method = {"fullUpdate", "incrementalUpdate"}, at = @At(value = "NEW",
            target = "appeng/core/sync/packets/PatternAccessTerminalPacket"))
    private static PatternAccessTerminalPacket ae2lt$split(boolean full, long id, int size, long order,
            PatternContainerGroup group, Int2ObjectMap<ItemStack> slots, Operation<PatternAccessTerminalPacket> create) {
        if (slots.size() <= 128) return create.call(full, id, size, order, group, slots);
        var entries = Int2ObjectMaps.fastIterator(slots);
        var updates = new ArrayList<PatternAccessTerminalPacket>();
        PatternAccessTerminalPacket first = null;
        while (entries.hasNext()) {
            var batch = new Int2ObjectArrayMap<ItemStack>(72);
            while (batch.size() < 72 && entries.hasNext()) {
                var entry = entries.next();
                batch.put(entry.getIntKey(), entry.getValue());
            }
            if (first == null) first = create.call(full, id, size, order, group, batch);
            else updates.add(create.call(false, id, 0, 0L, null, batch));
        }
        ((PatternUpdateBatches) first).ae2lt$setAdditionalUpdates(updates);
        return first;
    }
}
