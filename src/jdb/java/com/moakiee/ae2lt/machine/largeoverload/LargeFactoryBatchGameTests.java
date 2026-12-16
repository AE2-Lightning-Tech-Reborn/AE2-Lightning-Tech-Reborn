package com.moakiee.ae2lt.machine.largeoverload;

import java.util.*;
import java.util.function.Consumer;
import appeng.api.config.Actionable;
import appeng.api.config.PowerUnit;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.blockentity.FirmamentConversionCoreBlockEntity;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;


/** Real blocks, structure scanner, AE2 grids and network storage; fixtures are excluded from the mod jar. */


public final class LargeFactoryBatchGameTests {
    static final AEKey STONE = AEItemKey.of(Items.STONE), DIAMOND = AEItemKey.of(Items.DIAMOND);
    static final BlockPos CONTROLLER = new BlockPos(6, 4, 2);
    static final BlockPos PATTERN = new BlockPos(0, 0, 2), EXPANDED = new BlockPos(2, 0, 2);
    static final BlockPos PROCESS = new BlockPos(0, 2, 2), CRYSTAL = new BlockPos(2, 2, 2), ENERGY = new BlockPos(1, 1, 2);

    static final class Store implements MEStorage {
        final Map<AEKey, Long> items = new LinkedHashMap<>();
        boolean accept = true;
        long calls, enumerations, actualExtractions;
        AEKey shortKey;
        long actualLimit = Long.MAX_VALUE;
        Runnable callback;
        long get(AEKey key) { return items.getOrDefault(key, 0L); }
        void put(AEKey key, long amount) { items.put(key, amount); }
        @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            calls++;
            if (!accept) return 0;
            long accepted = Math.min(amount, Long.MAX_VALUE - get(key));
            if (mode == Actionable.MODULATE) items.merge(key, accepted, Math::addExact);
            return accepted;
        }
        @Override public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            calls++;
            long taken = Math.min(amount, get(key));
            if (mode == Actionable.MODULATE) {
                actualExtractions++;
                if (key.equals(shortKey)) taken = Math.min(taken, actualLimit);
                items.put(key, get(key) - taken);
                if (callback != null) { var run = callback; callback = null; run.run(); }
            }
            return taken;
        }
        @Override public void getAvailableStacks(KeyCounter counter) { enumerations++; items.forEach(counter::add); }
        @Override public Component getDescription() { return Component.literal("Factory integration storage"); }
    }
    static final class Fixture {
        final GameTestHelper h;
        final BlockPos offset;
        LargeFactoryControllerBlockEntity controller;
        LargeFactoryHatchBlockEntity hatch, expanded, crystal;
        LargeFactoryAuxBlockEntity process, energy;
        final Store store = new Store();
        Fixture(GameTestHelper h, boolean firmament, boolean pretendStarship) {
            this(h, firmament, pretendStarship, BlockPos.ZERO);
        }
        Fixture(GameTestHelper h, boolean firmament, boolean pretendStarship, BlockPos offset) {
            this.h = h; this.offset = offset;
            for (var cell : LargeFactoryStructure.cells()) {
                var part = switch (cell.role()) {
                    case FRAME -> LargeFactoryComponent.FRAME;
                    case CASING, HATCH -> LargeFactoryComponent.CASING;
                    case CORE -> LargeFactoryComponent.CORE_T1;
                    case CONTROLLER -> LargeFactoryComponent.CONTROLLER;
                    case AIR -> LargeFactoryComponent.AIR;
                };
                var local = cell.localPosition();
                if (local.equals(PATTERN)) part = LargeFactoryComponent.PATTERN_HATCH;
                if (local.equals(EXPANDED)) part = LargeFactoryComponent.EXPANDED_PATTERN_HATCH;
                if (local.equals(PROCESS)) part = LargeFactoryComponent.PROCESS_CORE_HATCH;
                if (local.equals(CRYSTAL)) part = LargeFactoryComponent.CRYSTAL_HATCH;
                if (local.equals(ENERGY)) part = LargeFactoryComponent.ENERGY_HATCH;
                h.setBlock(pos(local), part == LargeFactoryComponent.AIR ? Blocks.AIR : LargeFactoryRegistration.block(part));
            }
            if (firmament) {
                h.setBlock(pos(LargeFactoryStructure.CORE), ModBlocks.FIRMAMENT_CONVERSION_CORE.get());
                if (pretendStarship) {
                    // Only world-generation discovery is replaced; takeover and all runtime paths are production code.
                    try {
                        var f = FirmamentConversionCoreBlockEntity.class.getDeclaredField("insideStarship");
                        f.setAccessible(true); f.set(h.getBlockEntity(pos(LargeFactoryStructure.CORE), FirmamentConversionCoreBlockEntity.class), true);
                    } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                }
            }
            for (var local : List.of(PATTERN, EXPANDED, CRYSTAL)) h.setBlock(pos(local).south(), AEBlocks.CREATIVE_ENERGY_CELL.block());
            controller = h.getBlockEntity(CONTROLLER.offset(offset), LargeFactoryControllerBlockEntity.class);
            hatch = h.getBlockEntity(pos(PATTERN), LargeFactoryHatchBlockEntity.class); expanded = h.getBlockEntity(pos(EXPANDED), LargeFactoryHatchBlockEntity.class); crystal = h.getBlockEntity(pos(CRYSTAL), LargeFactoryHatchBlockEntity.class);
            process = h.getBlockEntity(pos(PROCESS), LargeFactoryAuxBlockEntity.class); energy = h.getBlockEntity(pos(ENERGY), LargeFactoryAuxBlockEntity.class);
        }
        BlockPos pos(BlockPos local) { return LargeFactoryStructure.worldPosition(CONTROLLER.offset(offset), local, Direction.NORTH); }
        void ready(Consumer<Fixture> run) {
            h.startSequence().thenWaitUntil(() -> {
                assertTrue(h, controller.formed(), "formation: " + controller.status() + " / " + controller.lastScan());
                assertTrue(h, hatch.ready() && expanded.ready() && crystal.ready(), "waiting for real powered AE2 hatch nodes");
            }).thenExecute(() -> {
                hatch.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(store, 0));
                run.accept(this);
            });
        }
        LargeFactoryHatchBlockEntity.Entry pattern(long operations) {
            var item = PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(STONE, operations)), List.of(new GenericStack(DIAMOND, operations * 2)));
            hatch.inventory().setItemDirect(0, item);
            return hatch.entries().getFirst();
        }
        KeyCounter[] inputs(long count) { var counter = new KeyCounter(); counter.add(STONE, count); return new KeyCounter[]{counter}; }
    }

    public static void unlimitedT4AcceptsLargeBatchesWhileStillChargingRealResources(GameTestHelper h) {
        var fixture = new Fixture(h, false, false);
        h.setBlock(fixture.pos(LargeFactoryStructure.CORE), LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T4));
        fixture.ready(f -> {
            assertTrue(h, LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T1) == 1024
                    && LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T2) == 16_384
                    && LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T3) == 262_144
                    && LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T4) == LargeFactoryOperationBudget.UNLIMITED,
                    "new default core capacities are loaded");
            var entry = f.pattern(1);
            f.controller.receiveEnergy(100_000_000, false); f.controller.toggleNetworkEnergy();
            f.store.put(LightningKey.HIGH_VOLTAGE, 2_000_000);
            var output = new KeyCounter();
            long accepted = LargeFactoryExecutor.execute(f.hatch, entry, Map.of(STONE, 1L), Long.MAX_VALUE, produced -> {
                produced.forEach(stack -> output.add(stack.getKey(), stack.getLongValue())); return true;
            }, false);
            assertTrue(h, accepted == 2_000_000 && output.get(DIAMOND) == 4_000_000,
                    "T4 exceeds the old cap and accepts only the resource-funded part");
            assertTrue(h, f.store.get(LightningKey.HIGH_VOLTAGE) == 0 && f.controller.energyStored() == 60_000_000,
                    "unlimited operation budget still pays every lightning and FE cost");
            assertTrue(h, f.controller.budget().remainingOperations(h.getLevel().getGameTime()) == LargeFactoryOperationBudget.UNLIMITED,
                    "completed work cannot exhaust an unlimited core");
            assertTrue(h, LargeFactoryExecutor.execute(f.hatch, entry, Map.of(STONE, 1L), 1, produced -> true, false) == 0,
                    "unlimited core refuses unpaid work");
            // The hatch caches available stock per tick. Direct fixture writes bypass the hatch.
            f.store.put(LightningKey.HIGH_VOLTAGE, 4096);
            h.runAfterDelay(1, () -> {
                var provider = com.moakiee.ae2lt.integration.neoeco.NeoEcoIntegration.processingBatchProviders().apply(f.hatch);
                long offer = 3_000_000_000L;
                assertTrue(h, provider != null && provider.getBatchCapacity(entry.pattern) >= offer,
                        "ECO can offer a long-sized batch to a T4 hatch");
                long leftover = provider.pushBatch(entry.pattern, f.inputs(1), offer);
                assertTrue(h, leftover == offer - 4096, "ECO must receive the unpaid remainder, got " + leftover);
                assertTrue(h, f.hatch.account().resources.getOrDefault(DIAMOND, 0L) == 8192,
                        "the hatch must own the output of exactly 4096 copies");
                assertTrue(h, f.store.get(LightningKey.HIGH_VOLTAGE) == 0, "each accepted copy costs one HV lightning");
                assertTrue(h, f.controller.energyStored() == 60_000_000 - 4096 * 20,
                        "only accepted copies consume FE");
                h.succeed();
            });
        });
    }

    private static void assertTrue(GameTestHelper helper, boolean condition, String message) {
        if (!condition) helper.fail(Component.literal(message));
    }
}
