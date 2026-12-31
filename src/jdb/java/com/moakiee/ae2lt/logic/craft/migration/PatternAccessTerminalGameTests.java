package com.moakiee.ae2lt.logic.craft.migration;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

import appeng.api.inventories.InternalInventory;
import appeng.api.parts.PartHelper;
import appeng.core.definitions.AEParts;
import appeng.core.network.clientbound.PatternAccessTerminalPacket;
import appeng.helpers.InventoryAction;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.menu.implementations.PatternAccessTermMenu;
import com.moakiee.ae2lt.blockentity.ExtendedOverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.MatrixPatternStorageBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_migration")
@PrefixGameTestTemplate(false)
public final class PatternAccessTerminalGameTests {
    @GameTest(template = "migration_test", timeoutTicks = 300)
    public static void largePatternInventoriesSyncThroughAe2(GameTestHelper h) {
        var level = h.getLevel();
        var corner = h.absolutePos(new BlockPos(2, 1, 2));
        var fixture = PatternMigrationGameTests.build(level, corner);
        var player = fixture.player();
        var warehousePos = corner.offset(1, 1, 1);
        var providerPos = fixture.provider().getBlockPos();
        level.setBlockAndUpdate(warehousePos, ModBlocks.MATTER_WARPING_MATRIX_PATTERN_STORAGE_T3.get().defaultBlockState());
        level.setBlockAndUpdate(providerPos, ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState());
        var terminal = PartHelper.setPart(level, fixture.port().getBlockPos().east(), Direction.UP,
                player, AEParts.PATTERN_ACCESS_TERMINAL.asItem());
        h.runAfterDelay(60, () -> {
            try {
                fixture.controller().scanAndForm(player);
                var warehouse = (MatrixPatternStorageBlockEntity) level.getBlockEntity(warehousePos);
                var provider = (ExtendedOverloadedPatternProviderBlockEntity) level.getBlockEntity(providerPos);
                var t3 = warehouse.getTerminalPatternInventory();
                var extended = provider.getTerminalPatternInventory();
                var pattern = PatternMigrationGameTests.pattern(h, false);
                fill(t3, pattern);
                fill(extended, pattern);

                var packets = capturePackets(player);
                var menu = new PatternAccessTermMenu(1, player.getInventory(), terminal);
                menu.broadcastChanges();
                long t3Id = checkFull(h, packets, warehouse, 288);
                long extendedId = checkFull(h, packets, provider, extended.size());
                menu.broadcastChanges(); // Let AE2 populate its change tracker.
                for (var inventory : List.of(t3, extended)) {
                    long id = inventory == t3 ? t3Id : extendedId;
                    int last = inventory.size() - 1;
                    menu.doAction(player, InventoryAction.PICKUP_OR_SET_DOWN, last, id);
                    h.assertTrue(inventory.getStackInSlot(last).isEmpty() && ItemStack.matches(menu.getCarried(), pattern),
                            "AE2 can pick up the original last slot");
                    menu.doAction(player, InventoryAction.PICKUP_OR_SET_DOWN, last, id);
                    h.assertTrue(ItemStack.matches(inventory.getStackInSlot(last), pattern) && menu.getCarried().isEmpty(),
                            "AE2 can return a pattern to the same slot");
                }
                packets.clear();
                fill(t3, ItemStack.EMPTY);
                fill(extended, ItemStack.EMPTY);
                menu.broadcastChanges();
                checkSlots(h, packets, t3Id, t3, false, t3.size());
                checkSlots(h, packets, extendedId, extended, false, extended.size());

                packets.clear();
                for (int i = 0; i < 127; i++) t3.setItemDirect(i * 2, pattern.copy());
                t3.setItemDirect(287, PatternMigrationGameTests.pattern(h, true));
                menu.broadcastChanges();
                checkSlots(h, packets, t3Id, t3, false, 128);

                packets.clear();
                t3.setItemDirect(285, pattern.copy());
                new PatternAccessTermMenu(2, player.getInventory(), terminal).broadcastChanges();
                checkFull(h, packets, warehouse, 129);
                h.succeed();
            } finally {
                PatternMigrationGameTests.unregister(player);
            }
        });
    }

    private static List<PatternAccessTerminalPacket> capturePackets(ServerPlayer player) {
        var packets = new ArrayList<PatternAccessTerminalPacket>();
        new ServerGamePacketListenerImpl(player.serverLevel().getServer(), new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(CustomPacketPayload payload) {
                if (!(payload instanceof PatternAccessTerminalPacket update)) return;
                var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
                try {
                    PatternAccessTerminalPacket.STREAM_CODEC.encode(buf, update);
                    packets.add(PatternAccessTerminalPacket.STREAM_CODEC.decode(buf));
                } finally {
                    buf.release();
                }
            }
        };
        return packets;
    }

    private static void fill(InternalInventory inventory, ItemStack stack) {
        try (var ignored = PatternMigrationMutationScope.open()) {
            for (int i = 0; i < inventory.size(); i++) inventory.setItemDirect(i, stack.copy());
        }
    }

    private static long checkFull(GameTestHelper h, List<PatternAccessTerminalPacket> packets, PatternContainer host,
            int entries) {
        var inventory = host.getTerminalPatternInventory();
        var full = packets.stream().filter(p -> p.fullUpdate() && p.inventorySize() == inventory.size()
                && p.sortBy() == host.getTerminalSortOrder() && p.group().name().equals(host.getTerminalGroup().name()))
                .findFirst().orElseThrow();
        checkSlots(h, packets, full.inventoryId(), inventory, true, entries);
        return full.inventoryId();
    }

    private static void checkSlots(GameTestHelper h, List<PatternAccessTerminalPacket> packets, long id,
            InternalInventory inventory, boolean full, int entries) {
        var seen = new BitSet();
        int count = 0;
        for (var packet : packets) {
            if (packet.inventoryId() != id) continue;
            h.assertTrue(packet.fullUpdate() == (full && count == 0), "only the first snapshot packet creates the inventory");
            count++;
            for (var entry : packet.slots().int2ObjectEntrySet()) {
                int slot = entry.getIntKey();
                h.assertTrue(!seen.get(slot) && ItemStack.matches(inventory.getStackInSlot(slot), entry.getValue()),
                        "each slot arrives once with the right contents");
                seen.set(slot);
            }
        }
        h.assertTrue(seen.cardinality() == entries, "all changed slots arrived for " + inventory.size());
        h.assertTrue(count == (entries <= 128 ? 1 : Math.ceilDiv(entries, 72)), "unexpected packet count for " + entries);
    }
}
