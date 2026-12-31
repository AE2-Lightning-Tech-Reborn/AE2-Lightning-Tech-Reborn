package com.moakiee.ae2lt.mixin;

import appeng.core.network.ClientboundPacket;
import appeng.core.network.clientbound.PatternAccessTerminalPacket;
import appeng.menu.implementations.PatternAccessTermMenu;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PatternAccessTermMenu.class, remap = false)
public abstract class PatternAccessTermMenuMixin {
    // AE2 19.2 limits the number of map entries, independently of the inventory size.
    @Unique private static final int AE2LT_MAX_PACKET_ENTRIES = 128;
    // Two 36-slot provider pages per batch, or four batches for a full T3 warehouse.
    @Unique private static final int AE2LT_BATCH_SIZE = 72;

    @WrapOperation(method = {"sendFullUpdate", "sendIncrementalUpdate"}, at = @At(value = "INVOKE",
            target = "Lappeng/menu/implementations/PatternAccessTermMenu;sendPacketToClient(Lappeng/core/network/ClientboundPacket;)V"))
    private void ae2lt$sendPatternUpdates(PatternAccessTermMenu menu, ClientboundPacket packet, Operation<Void> send) {
        if (!(packet instanceof PatternAccessTerminalPacket update) || update.slots().size() <= AE2LT_MAX_PACKET_ENTRIES) {
            send.call(menu, packet);
            return;
        }

        // A full update creates a new client inventory. Only the first batch may do that.
        boolean full = update.fullUpdate();
        var entries = Int2ObjectMaps.fastIterator(update.slots());
        while (entries.hasNext()) {
            var batch = new Int2ObjectArrayMap<ItemStack>(AE2LT_BATCH_SIZE);
            while (batch.size() < AE2LT_BATCH_SIZE && entries.hasNext()) {
                var entry = entries.next();
                batch.put(entry.getIntKey(), entry.getValue());
            }
            send.call(menu, full
                    ? PatternAccessTerminalPacket.fullUpdate(update.inventoryId(), update.inventorySize(),
                            update.sortBy(), update.group(), batch)
                    : PatternAccessTerminalPacket.incrementalUpdate(update.inventoryId(), batch));
            full = false;
        }
    }
}
