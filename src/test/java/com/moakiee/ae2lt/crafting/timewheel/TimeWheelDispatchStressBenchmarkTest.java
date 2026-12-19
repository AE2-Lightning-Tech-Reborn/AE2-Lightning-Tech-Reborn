package com.moakiee.ae2lt.crafting.timewheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WritableLevelData;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingLink;
import appeng.crafting.execution.ElapsedTimeTracker;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.hooks.ticking.TickHandler;
import appeng.me.service.CraftingService;

import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelCraftingApi;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelCraftingListener;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelJobContext;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelFastPath;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.ElapsedTimeTrackerAccessor;

/**
 * Repeatable JVM-level stress, heap-allocation, and correctness benchmark for Tianshu CPU
 * post-order scheduling (scenarios S1, S2 and S3).
 *
 * <p>Default test runs assert conservation and print baseline telemetry ({@code ns/tick},
 * {@code allocBytes/tick}, energy modulate counts, blocked probes, and reinject wake counts).
 * Pass {@code -Dae2lt.tianshu.acceptance=true} after Phase-2 optimizations land to enforce
 * the strict scheduling optimization gates.</p>
 */
class TimeWheelDispatchStressBenchmarkTest {
    private static final boolean ACCEPTANCE = Boolean.getBoolean("ae2lt.tianshu.acceptance");
    private static final int HIGH_COMPUTE_BUDGET = 16_384;

    @Test
    void s1HighComputeSingleLargeOrderMeasuresQuantumOverheadAndEnergyCalls() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE,
                    HIGH_COMPUTE_BUDGET - 1, Long.MAX_VALUE, true);

            var in = new TestKey("s1_in");
            var out = new TestKey("s1_out");
            var pattern = simplePattern(in, 1, out, 1);
            long totalCopies = 100_000L;
            var cpu = attachJob(pool, host, HIGH_COMPUTE_BUDGET - 1, out, totalCopies,
                    Map.of(pattern, totalCopies), Map.of(in, totalCopies));

            long[] pushed = {0L};
            var providers = new ArrayList<ICraftingProvider>();
            for (int i = 0; i < 16; i++) {
                providers.add(new ICraftingProvider() {
                    @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                    @Override public boolean isBusy() { return false; }
                    @Override
                    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                        pushed[0]++;
                        return true;
                    }
                });
            }
            var energyStats = new EnergyCounter();
            var service = craftingService(Map.of(pattern, providers), energyStats.proxy);

            var alloc = new AllocTracker();
            long baseTick = TickHandler.instance().getCurrentTick();
            int ticks = 0;
            long startNs = System.nanoTime();
            long allocBefore = alloc.currentBytes();
            while (pushed[0] < totalCopies && ticks < 20) {
                ticks++;
                setCurrentTick(baseTick + ticks);
                pool.tickCraftingLogic(energyStats.proxy, service);
            }
            long elapsedNs = System.nanoTime() - startNs;
            long allocatedBytes = alloc.currentBytes() - allocBefore;

            assertEquals(totalCopies, pushed[0], "S1 must dispatch all copies");
            assertEquals(totalCopies, cpu.getCraftingLogic().getWaitingFor(out));
            assertEquals(totalCopies, energyStats.totalModulatedPower, 0.01D,
                    "energy deducted must match dispatched copies");
            assertEquals((int) ((totalCopies + HIGH_COMPUTE_BUDGET - 1) / HIGH_COMPUTE_BUDGET), ticks,
                    "S1 must finish at full 16,384/tick throughput");

            System.out.printf(Locale.ROOT,
                    "tianshu-bench scenario=S1 ticks=%d copies=%d ns/tick=%d bytes/tick=%d energyModulates=%d%n",
                    ticks, totalCopies, elapsedNs / ticks, allocatedBytes / ticks, energyStats.modulateCalls);

            if (ACCEPTANCE) {
                assertTrue(energyStats.modulateCalls <= ticks * 32L,
                        "batched energy deduction should eliminate per-copy MODULATE calls, got "
                                + energyStats.modulateCalls);
            }
        });
    }

    @Test
    void s2ManyBlockedVirtualCpusKeepFastPeersAtFullThroughputAndMeasureProbeOverhead() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE,
                    HIGH_COMPUTE_BUDGET - 1, Long.MAX_VALUE, true);

            int blockedJobs = 40;
            int fastJobs = 8;
            int measureTicks = 120;
            int fastPerTickCap = 64;

            var providersByPattern = new HashMap<IPatternDetails, List<ICraftingProvider>>();
            var blockedProbes = new long[] {0L};
            var blockedAccepted = new long[] {0L};
            var blockedProgress = new boolean[blockedJobs];
            var fastAccepted = new long[] {0L};
            var fastCapThisTick = new int[fastJobs];
            var blockedAllowThisTick = new boolean[] {false};

            for (int i = 0; i < blockedJobs; i++) {
                int jobIndex = i;
                var in = new TestKey("s2_blk_in_" + i);
                var out = new TestKey("s2_blk_out_" + i);
                var pattern = simplePattern(in, 1, out, 1);
                attachJob(pool, host, HIGH_COMPUTE_BUDGET - 1, out, 10_000L,
                        Map.of(pattern, 10_000L), Map.of(in, 10_000L));
                var provider = new ICraftingProvider() {
                    private boolean acceptedThisOpenTick;
                    @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                    @Override public boolean isBusy() { return false; }
                    @Override
                    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                        blockedProbes[0]++;
                        if (blockedAllowThisTick[0] && !acceptedThisOpenTick) {
                            acceptedThisOpenTick = true;
                            blockedAccepted[0]++;
                            blockedProgress[jobIndex] = true;
                            return true;
                        }
                        if (!blockedAllowThisTick[0]) acceptedThisOpenTick = false;
                        return false;
                    }
                };
                providersByPattern.put(pattern, List.of(provider));
            }

            for (int i = 0; i < fastJobs; i++) {
                int idx = i;
                var in = new TestKey("s2_fast_in_" + i);
                var out = new TestKey("s2_fast_out_" + i);
                var pattern = simplePattern(in, 1, out, 1);
                attachJob(pool, host, HIGH_COMPUTE_BUDGET - 1, out, 100_000L,
                        Map.of(pattern, 100_000L), Map.of(in, 100_000L));
                var provider = new ICraftingProvider() {
                    @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                    @Override public boolean isBusy() { return false; }
                    @Override
                    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                        if (fastCapThisTick[idx] <= 0) return false;
                        fastCapThisTick[idx]--;
                        fastAccepted[0]++;
                        return true;
                    }
                };
                providersByPattern.put(pattern, List.of(provider));
            }

            var energyStats = new EnergyCounter();
            var service = craftingService(providersByPattern, energyStats.proxy);
            var alloc = new AllocTracker();
            long baseTick = TickHandler.instance().getCurrentTick();

            // Warmup 20 ticks
            for (int t = 1; t <= 20; t++) {
                setCurrentTick(baseTick + t);
                for (int i = 0; i < fastJobs; i++) fastCapThisTick[i] = fastPerTickCap;
                blockedAllowThisTick[0] = (t % 25 == 0);
                pool.tickCraftingLogic(energyStats.proxy, service);
            }

            blockedProbes[0] = 0L;
            blockedAccepted[0] = 0L;
            fastAccepted[0] = 0L;
            long allocBefore = alloc.currentBytes();
            long startNs = System.nanoTime();
            for (int t = 21; t <= 20 + measureTicks; t++) {
                setCurrentTick(baseTick + t);
                for (int i = 0; i < fastJobs; i++) fastCapThisTick[i] = fastPerTickCap;
                blockedAllowThisTick[0] = (t % 25 == 0);
                pool.tickCraftingLogic(energyStats.proxy, service);
            }
            long elapsedNs = System.nanoTime() - startNs;
            long allocatedBytes = alloc.currentBytes() - allocBefore;

            long expectedFast = (long) fastJobs * fastPerTickCap * measureTicks;
            assertEquals(expectedFast, fastAccepted[0],
                    "40 blocked virtual CPUs must not starve or reduce fast peers' throughput");
            for (int jobIndex = 0; jobIndex < blockedJobs; jobIndex++) {
                assertTrue(blockedProgress[jobIndex], "slow machine never received inputs: " + jobIndex);
            }

            System.out.printf(Locale.ROOT,
                    "tianshu-bench scenario=S2 ticks=%d fast=%d/%d blockedAccepted=%d blockedProbes=%d ns/tick=%d bytes/tick=%d%n",
                    measureTicks, fastAccepted[0], expectedFast, blockedAccepted[0], blockedProbes[0],
                    elapsedNs / measureTicks, allocatedBytes / measureTicks);

            if (ACCEPTANCE) {
                long baselineLinearProbes = (long) blockedJobs * measureTicks;
                assertTrue(blockedProbes[0] <= baselineLinearProbes * 40 / 100,
                        "bounded backoff should cut blocked probes by >=60%, got "
                                + blockedProbes[0] + " vs linear " + baselineLinearProbes);
            }
        });
    }

    @Test
    void s3ComplexTreeWithSharedMaterialMeasuresPollCostAndReinjectSpuriousWakes() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE,
                    HIGH_COMPUTE_BUDGET - 1, Long.MAX_VALUE, true);

            var sharedInput = new TestKey("s3_shared_ingot");
            var finalOut = new TestKey("s3_final");
            int dueBusyCount = 128;
            int parkedCount = 384;
            var taskMap = new HashMap<IPatternDetails, Long>();
            var providersByPattern = new HashMap<IPatternDetails, List<ICraftingProvider>>();

            // 128 due tasks that have sharedInput ready, but their providers are full (reject pushPattern).
            for (int i = 0; i < dueBusyCount; i++) {
                var out = new TestKey("s3_due_out_" + i);
                var pattern = simplePattern(sharedInput, 1, out, 1);
                taskMap.put(pattern, 200L);
                var rejectingProvider = new ICraftingProvider() {
                    @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                    @Override public boolean isBusy() { return false; }
                    @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) { return false; }
                };
                providersByPattern.put(pattern, List.of(rejectingProvider));
            }

            // 384 parked tasks requiring 100 sharedInput + a missing secondary ingredient.
            // With 50 sharedInput in stock, due tasks (1/copy) are ready while the 384 parked tasks
            // park on sharedInput itself. Every due task bulkExtract+reinject of sharedInput then
            // triggers wakeSchedulerForReturnedInput(sharedInput) across all 384 parked tasks!
            long[] parkedReevalCount = {0L};
            for (int i = 0; i < parkedCount; i++) {
                var missing = new TestKey("s3_missing_" + i);
                var out = new TestKey("s3_parked_out_" + i);
                var pattern = countingTwoInputPattern(sharedInput, 100, missing, 1, out, 1, parkedReevalCount);
                taskMap.put(pattern, 10L);
                providersByPattern.put(pattern, List.of());
            }

            var cpu = attachJob(pool, host, HIGH_COMPUTE_BUDGET - 1, finalOut, 1L,
                    taskMap, Map.of(sharedInput, 50L));
            var logic = cpu.getCraftingLogic();

            // Force rebuild so the 384 missing-material tasks park on sharedInput + missing_i.
            var rebuild = Ae2LtTimeWheelCraftingCpuLogic.class.getDeclaredMethod("rebuildTaskWheel");
            rebuild.setAccessible(true);
            rebuild.invoke(logic);

            var energyStats = new EnergyCounter();
            var service = craftingService(providersByPattern, energyStats.proxy);
            var alloc = new AllocTracker();
            long baseTick = TickHandler.instance().getCurrentTick();
            // Warm up 1 tick so ExecutionInputAllocator lazy indexing runs before measurement.
            setCurrentTick(baseTick + 1);
            pool.tickCraftingLogic(energyStats.proxy, service);

            // Stay below PARKED_TASK_SAFETY_DELAY_TICKS (32) so only reinject wakes can fire.
            int measureTicks = 20;
            parkedReevalCount[0] = 0L;
            long allocBefore = alloc.currentBytes();
            long startNs = System.nanoTime();
            for (int t = 2; t <= 1 + measureTicks; t++) {
                setCurrentTick(baseTick + t);
                pool.tickCraftingLogic(energyStats.proxy, service);
            }
            long elapsedNs = System.nanoTime() - startNs;
            long allocatedBytes = alloc.currentBytes() - allocBefore;

            var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
            assertEquals(50L, inventory.list.get(sharedInput),
                    "rejected pushes must conserve 100% of shared input stock");

            System.out.printf(Locale.ROOT,
                    "tianshu-bench scenario=S3 ticks=%d dueBusy=%d parked=%d ns/tick=%d bytes/tick=%d spuriousParkedReevals=%d%n",
                    measureTicks, dueBusyCount, parkedCount, elapsedNs / measureTicks, allocatedBytes / measureTicks,
                    parkedReevalCount[0]);

            if (ACCEPTANCE) {
                assertEquals(0L, parkedReevalCount[0],
                        "reinject rollbacks must not spuriously wake parked tasks");
            }
        });
    }

    @Test
    void energyAndInventoryStayExactWhenProviderThrowsMidBulkLoop() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE,
                    HIGH_COMPUTE_BUDGET - 1, Long.MAX_VALUE, true);

            var in = new TestKey("ex_in");
            var out = new TestKey("ex_out");
            var pattern = simplePattern(in, 2, out, 1);
            var cpu = attachJob(pool, host, HIGH_COMPUTE_BUDGET - 1, out, 100L,
                    Map.of(pattern, 100L), Map.of(in, 200L));

            int[] count = {0};
            var flakyProvider = new ICraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return false; }
                @Override
                public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    if (count[0] == 7) {
                        throw new RuntimeException("simulated provider crash on 8th copy");
                    }
                    count[0]++;
                    return true;
                }
            };
            var energyStats = new EnergyCounter();
            var service = craftingService(Map.of(pattern, List.of(flakyProvider)), energyStats.proxy);

            long baseTick = TickHandler.instance().getCurrentTick();
            setCurrentTick(baseTick + 1);
            pool.tickCraftingLogic(energyStats.proxy, service);

            var logic = cpu.getCraftingLogic();
            var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
            assertEquals(7, count[0], "first 7 copies must remain committed");
            assertEquals(7L, logic.getWaitingFor(out), "waitingFor must match committed copies");
            assertEquals(200L - 16L, inventory.list.get(in), "the eighth copy has unknown ownership");
            assertTrue(logic.isJobSuspended());
            logic.setJobSuspended(false);
            setCurrentTick(baseTick + 2);
            pool.tickCraftingLogic(energyStats.proxy, service);
            assertTrue(logic.isJobSuspended());
            assertEquals(184L, inventory.list.get(in));
            assertEquals(14.0D, energyStats.totalModulatedPower, 0.01D,
                    "energy deducted must match exactly the 7 committed copies");
        });
    }

    @Test
    void uncertainHandoverStopsBothFallbackAndNextTick() throws Exception {
        withAe2TestRuntime(() -> {
            for (int scenario = 0; scenario < 3; scenario++) {
                var host = hostFor(emptyLevel());
                var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 15, Long.MAX_VALUE, true);
                var in = new TestKey("failure_in");
                var out = new TestKey("failure_out");
                var pattern = simplePattern(in, 1, out, 1);
                boolean single = scenario == 0;
                boolean illegal = scenario == 2;
                long copies = single ? 1L : 16L;
                var cpu = attachJob(pool, host, 15, out, copies,
                        Map.of(pattern, copies), Map.of(in, copies));
                long[] offered = {0};
                var provider = new IBatchCraftingProvider() {
                    @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                    @Override public boolean isBusy() { return false; }
                    @Override public long getBatchCapacity(IPatternDetails details) { return single ? 1 : 8; }
                    @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long count) {
                        offered[0] += count;
                        if (illegal) return count + 1;
                        throw new IllegalStateException("lost receipt");
                    }
                };
                var energy = new EnergyCounter();
                var service = craftingService(Map.of(pattern, List.of(provider)), energy.proxy);
                var logic = cpu.getCraftingLogic();
                for (int tick = 0; tick < 2; tick++) {
                    setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                    pool.tickCraftingLogic(energy.proxy, service);
                    assertTrue(logic.isJobSuspended());
                    logic.setJobSuspended(false);
                }
                var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
                assertEquals(single ? 1 : 8, offered[0]);
                assertEquals(copies - offered[0], inventory.list.get(in));
                assertEquals(0L, logic.getWaitingFor(out));
                assertEquals(0.0D, energy.totalModulatedPower);
                logic.cancel();
                assertFalse(logic.isJobSuspended());
            }
        });
    }

    @Test
    void nativeBatchHonorsLivePolicyAndReportsAcceptedCopiesEvenWithFailingListener() throws Exception {
        withAe2TestRuntime(() -> {
            var host = hostFor(emptyLevel());
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 15, Long.MAX_VALUE, true);
            var in = new TestKey("policy_in");
            var out = new TestKey("policy_out");
            var pattern = simplePattern(in, 1, out, 1);
            var cpu = attachJob(pool, host, 15, out, 8, Map.of(pattern, 8L), Map.of(in, 8L));
            var logic = cpu.getCraftingLogic();
            var integrations = (TimeWheelJobIntegrations) field(logic.getClass(), "integrations").get(logic);
            integrations.start(proxy(TimeWheelJobContext.class, Map.of()), null, null);
            long[] accepted = {0}, reported = {0}, largestOffer = {0};
            var provider = new IBatchCraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return false; }
                @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long count) {
                    largestOffer[0] = Math.max(largestOffer[0], count);
                    accepted[0] += count;
                    return 0;
                }
            };
            var energy = new EnergyCounter();
            var service = craftingService(Map.of(pattern, List.of(provider)), energy.proxy);
            boolean[] allowed = {false};
            var policies = TimeWheelCraftingApi.dispatchPolicies();
            var listeners = TimeWheelCraftingApi.listeners();
            try {
                TimeWheelCraftingApi.registerDispatchPolicy((job, candidate) -> allowed[0]);
                TimeWheelCraftingApi.registerListener(new TimeWheelCraftingListener() {
                    @Override public void onPatternDispatched(TimeWheelJobContext job,
                            IPatternDetails details, ICraftingProvider actual, long copies) {
                        assertEquals(provider, actual);
                        assertEquals(pattern, details);
                        reported[0] += copies;
                        throw new IllegalStateException("listener failed after acceptance");
                    }
                });
                setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                pool.tickCraftingLogic(energy.proxy, service);
                assertEquals(0L, accepted[0]);
                assertEquals(0L, reported[0]);
                allowed[0] = true;
                for (int i = 0; i < 20 && accepted[0] == 0; i++) {
                    setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                    pool.tickCraftingLogic(energy.proxy, service);
                }
                assertEquals(8L, accepted[0]);
                assertEquals(8L, reported[0]);
                assertEquals(8L, logic.getWaitingFor(out));
                assertEquals(8.0D, energy.totalModulatedPower, 0.01D);
                try {
                    Class.forName("com.moakiee.thunderbolt.core.crafting.batch.BatchDispatchScope");
                    assertEquals(8L, largestOffer[0]);
                } catch (ClassNotFoundException legacy) {
                    assertEquals(1L, largestOffer[0]);
                }
            } finally {
                field(TimeWheelCraftingApi.class, "policies").set(null, policies);
                field(TimeWheelCraftingApi.class, "listeners").set(null, listeners);
            }
        });
    }

    @Test
    void busyFastPathDoesNotDisableANativeBatchSibling() throws Exception {
        withAe2TestRuntime(() -> {
            var host = hostFor(emptyLevel());
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 15, 4L, false);
            var in = new TestKey("mixed_in");
            var out = new TestKey("mixed_out");
            var pattern = simplePattern(in, 1, out, 1);
            var logic = attachJob(pool, host, 15, out, 8, Map.of(pattern, 8L),
                    Map.of(in, 8L)).getCraftingLogic();
            var integrations = (TimeWheelJobIntegrations) field(logic.getClass(), "integrations").get(logic);
            integrations.start(proxy(TimeWheelJobContext.class, Map.of()), null, null);
            var busy = new IBatchCraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return true; }
                @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long count) {
                    throw new AssertionError("busy fast provider received a generic offer");
                }
            };
            var offers = new ArrayList<Long>();
            var sibling = new IBatchCraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return false; }
                @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long count) {
                    offers.add(count);
                    return 0;
                }
            };
            var energy = new EnergyCounter();
            var service = craftingService(Map.of(pattern, List.of(busy, sibling)), energy.proxy);
            var registry = field(TimeWheelCraftingApi.class, "fastPaths");
            var original = registry.get(null);
            try {
                TimeWheelCraftingApi.registerFastPath(busy.getClass(), ignored -> null);
                // The first tick also initializes the provider revision cache.
                for (int i = 0; i < 2; i++) {
                    setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                    pool.tickCraftingLogic(energy.proxy, service);
                }
                assertEquals(8L, logic.getWaitingFor(out));
                try {
                    Class.forName("com.moakiee.thunderbolt.core.crafting.batch.BatchDispatchScope");
                    assertEquals(List.of(4L, 4L), offers);
                } catch (ClassNotFoundException legacy) {
                    assertEquals(java.util.Collections.nCopies(8, 1L), offers);
                }
            } finally {
                registry.set(null, original);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2})
    void batchOnlyFastPathAllowsOrdinarySingleCopyOnSameProvider(long copies) throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 15, 2L, true);
            var in = new TestKey("furnace_in");
            var out = new TestKey("furnace_out");
            var pattern = simplePattern(in, 64, out, 64);
            long amount = 64L * copies;
            var cpu = attachJob(pool, host, 15, out, amount, Map.of(pattern, copies), Map.of(in, amount));
            var logic = cpu.getCraftingLogic();
            var integrations = (TimeWheelJobIntegrations) field(logic.getClass(), "integrations").get(logic);
            integrations.start(proxy(TimeWheelJobContext.class, Map.of()), null, null);

            class Furnace implements ICraftingProvider, TimeWheelFastPath {
                final List<Long> fastOffers = new ArrayList<>();
                int ordinaryPushes;

                @Override
                public List<IPatternDetails> getAvailablePatterns() {
                    return List.of(pattern);
                }

                @Override
                public boolean isBusy() {
                    return false;
                }

                @Override
                public long capacity(TimeWheelJobContext job, IPatternDetails details, KeyCounter[] inputs) {
                    return Integer.MAX_VALUE;
                }

                @Override
                public boolean dispatch(
                        TimeWheelJobContext job,
                        IPatternDetails details,
                        KeyCounter[] inputs,
                        long count
                ) {
                    assertEquals(64L, inputs[0].get(in));
                    fastOffers.add(count);
                    return count > 1;
                }

                @Override
                public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    assertEquals(64L, inputs[0].get(in));
                    ordinaryPushes++;
                    return true;
                }
            }

            var furnace = new Furnace();
            var energy = new EnergyCounter();
            var service = craftingService(Map.of(pattern, List.of(furnace)), energy.proxy);
            var registry = field(TimeWheelCraftingApi.class, "fastPaths");
            var original = registry.get(null);
            try {
                TimeWheelCraftingApi.registerFastPath(Furnace.class, provider -> provider);
                setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                int operations = logic.executeCrafting(2, service, energy.proxy, level);
                assertEquals(List.of(copies), furnace.fastOffers);
                assertEquals(copies == 1 ? 1 : 0, furnace.ordinaryPushes);
                assertEquals(1, operations);
                var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
                assertEquals(0L, inventory.list.get(in));
                assertEquals(amount, logic.getWaitingFor(out));
                assertEquals(1L, energy.modulateCalls);
            } finally {
                registry.set(null, original);
            }
        });
    }

    @Test
    void failedPowerSimulationReturnsAllInputsAndCanResume() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 15, 8L, false);
            var in = new TestKey("simulate_in");
            var out = new TestKey("simulate_out");
            var pattern = simplePattern(in, 1, out, 1);
            var logic = attachJob(pool, host, 15, out, 8, Map.of(pattern, 8L),
                    Map.of(in, 8L)).getCraftingLogic();
            var provider = new ICraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return false; }
                @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) { return true; }
            };
            var energy = new EnergyCounter();
            var service = craftingService(Map.of(pattern, List.of(provider)), energy.proxy);
            energy.failSimulation = true;
            assertEquals(0, logic.executeCrafting(8, service, energy.proxy, level));
            var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
            assertTrue(logic.isJobSuspended());
            assertEquals(8L, inventory.list.get(in));
            assertEquals(0L, logic.getWaitingFor(out));
            assertEquals(0L, energy.modulateCalls);
            energy.failSimulation = false;
            logic.setJobSuspended(false);
            for (int tick = 0; tick < 20 && logic.getWaitingFor(out) == 0; tick++) {
                setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                pool.tickCraftingLogic(energy.proxy, service);
            }
            assertEquals(8L, logic.getWaitingFor(out));
            assertEquals(0L, inventory.list.get(in));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void acceptanceSurvivesAnEnergyFailureWithoutRefundOrReplay(boolean fast) throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 15, 3L, fast);
            var in = new TestKey("accepted_in");
            var out = new TestKey("accepted_out");
            var pattern = simplePattern(in, 1, out, 1);
            var logic = attachJob(pool, host, 15, out, 8, Map.of(pattern, 8L),
                    Map.of(in, 8L)).getCraftingLogic();
            var integrations = (TimeWheelJobIntegrations) field(logic.getClass(), "integrations").get(logic);
            integrations.start(proxy(TimeWheelJobContext.class, Map.of()), null, null);
            var offers = new ArrayList<Long>();
            var provider = new ICraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return false; }
                @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    offers.add(1L);
                    return true;
                }
            };
            var energy = new EnergyCounter();
            energy.failModulation = true;
            var service = craftingService(Map.of(pattern, List.of(provider)), energy.proxy);
            var registry = field(TimeWheelCraftingApi.class, "fastPaths");
            var original = registry.get(null);
            try {
                if (fast) TimeWheelCraftingApi.registerFastPath(provider.getClass(), ignored -> new TimeWheelFastPath() {
                    @Override public long capacity(TimeWheelJobContext job, IPatternDetails details, KeyCounter[] inputs) {
                        return 3;
                    }
                    @Override public boolean dispatch(TimeWheelJobContext job, IPatternDetails details,
                            KeyCounter[] inputs, long copies) {
                        offers.add(copies);
                        return true;
                    }
                });
                // The pool's discovery visit admits only one ordinary copy. Exercise a full
                // three-copy visit first and make the pool check for retries on the next tick.
                setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                assertEquals(fast ? 1 : 3, logic.executeCrafting(3, service, energy.proxy, level));
                setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
                pool.tickCraftingLogic(energy.proxy, service);
                var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
                assertEquals(fast ? List.of(3L) : List.of(1L, 1L, 1L), offers);
                assertTrue(logic.isJobSuspended());
                assertEquals(5L, inventory.list.get(in));
                assertEquals(3L, logic.getWaitingFor(out));
                assertEquals(1L, energy.modulateCalls);
            } finally {
                registry.set(null, original);
            }
        });
    }

    private static TimeWheelCraftingCPU attachJob(
            TimeWheelCraftingCpuPool pool,
            TimeWheelCraftingCpuPoolHost host,
            int coProcessors,
            AEKey finalOut,
            long finalAmount,
            Map<IPatternDetails, Long> tasks,
            Map<AEKey, Long> initialStock) throws Exception {
        var plan = proxy(ICraftingPlan.class, Map.of(
                "finalOutput", new GenericStack(finalOut, finalAmount),
                "emittedItems", new KeyCounter(),
                "patternTimes", tasks));
        var jobClass = Class.forName(Ae2LtTimeWheelCraftingCpuLogic.class.getName() + "$TimeWheelJob");
        var ctor = jobClass.getDeclaredConstructor(ICraftingPlan.class, Consumer.class,
                CraftingLink.class, Integer.class, ElapsedTimeTracker.class);
        ctor.setAccessible(true);
        var entryClass = Class.forName(TimeWheelCraftingCpuPool.class.getName() + "$PoolEntry");
        var entryCtor = entryClass.getDeclaredConstructor(UUID.class, long.class, TimeWheelCraftingCPU.class);
        entryCtor.setAccessible(true);
        @SuppressWarnings("unchecked")
        var entries = (Map<UUID, Object>) field(pool.getClass(), "activeCpus").get(pool);

        var cpu = new TimeWheelCraftingCPU(host, Long.MAX_VALUE, coProcessors, Long.MAX_VALUE, true);
        var logic = cpu.getCraftingLogic();
        var linkData = new CompoundTag();
        linkData.putUUID("craftId", UUID.randomUUID());
        linkData.putBoolean("req", false);
        linkData.putBoolean("standalone", true);
        var link = new CraftingLink(linkData, cpu);
        var job = ctor.newInstance(plan, (Consumer<AEKey>) key -> {}, link, null, new Tracker());
        field(logic.getClass(), "job").set(logic, job);
        var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
        for (var entry : initialStock.entrySet()) {
            inventory.insert(entry.getKey(), entry.getValue(), Actionable.MODULATE);
        }
        var id = UUID.randomUUID();
        entries.put(id, entryCtor.newInstance(id, 0L, cpu));
        return cpu;
    }

    private static CraftingService craftingService(
            Map<IPatternDetails, List<ICraftingProvider>> providersByPattern,
            IEnergyService energy) {
        return new CraftingService(proxy(IGrid.class, Map.of()),
                proxy(IStorageService.class, Map.of()), energy) {
            @Override
            public Iterable<ICraftingProvider> getProviders(IPatternDetails details) {
                return providersByPattern.getOrDefault(details, List.of());
            }
        };
    }

    private static TimeWheelCraftingCpuPoolHost hostFor(Level level) {
        var source = proxy(IActionSource.class, Map.of());
        return proxy(TimeWheelCraftingCpuPoolHost.class, Map.of(
                "isCpuActive", true,
                "getActionSource", source,
                "getCpuLevel", level));
    }

    private static IPatternDetails simplePattern(AEKey in, long inAmt, AEKey out, long outAmt) {
        var inSpec = new GenericStack(in, inAmt);
        var input = new IPatternDetails.IInput() {
            @Override public GenericStack[] getPossibleInputs() { return new GenericStack[] {inSpec}; }
            @Override public long getMultiplier() { return 1L; }
            @Override public boolean isValid(AEKey key, Level world) { return in.equals(key); }
            @Override public AEKey getRemainingKey(AEKey key) { return null; }
        };
        return new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return null; }
            @Override public IInput[] getInputs() { return new IInput[] {input}; }
            @Override public GenericStack[] getOutputs() { return new GenericStack[]{new GenericStack(out, outAmt)}; }
        };
    }

    private static IPatternDetails countingTwoInputPattern(
            AEKey inA, long amtA, AEKey inB, long amtB, AEKey out, long outAmt, long[] getInputsCounter) {
        var specA = new GenericStack(inA, amtA);
        var specB = new GenericStack(inB, amtB);
        var inputA = new IPatternDetails.IInput() {
            @Override public GenericStack[] getPossibleInputs() { return new GenericStack[] {specA}; }
            @Override public long getMultiplier() { return 1L; }
            @Override public boolean isValid(AEKey key, Level world) { return inA.equals(key); }
            @Override public AEKey getRemainingKey(AEKey key) { return null; }
        };
        var inputB = new IPatternDetails.IInput() {
            @Override public GenericStack[] getPossibleInputs() { return new GenericStack[] {specB}; }
            @Override public long getMultiplier() { return 1L; }
            @Override public boolean isValid(AEKey key, Level world) { return inB.equals(key); }
            @Override public AEKey getRemainingKey(AEKey key) { return null; }
        };
        var array = new IPatternDetails.IInput[] {inputA, inputB};
        return new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return null; }
            @Override
            public IInput[] getInputs() {
                getInputsCounter[0]++;
                return array;
            }
            @Override public GenericStack[] getOutputs() { return new GenericStack[]{new GenericStack(out, outAmt)}; }
        };
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void withAe2TestRuntime(ThrowingRunnable body) throws Exception {
        if (net.minecraftforge.fml.loading.LoadingModList.get() == null) {
            net.minecraftforge.fml.loading.LoadingModList.of(List.of(), List.of(), new net.minecraftforge.fml.loading.EarlyLoadingException("test", null, List.of()));
        }
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var types = field(Class.forName("appeng.api.stacks.AEKeyTypesInternal"), "registry");
        var previousTypes = types.get(null);
        var clock = field(TickHandler.class, "tickCounter");
        long previousTick = clock.getLong(TickHandler.instance());
        if (previousTypes == null) {
            types.set(null, ForgeKeyTypeTestRegistry.create(TestKey.TYPE));
        }
        try {
            body.run();
        } finally {
            types.set(null, previousTypes);
            clock.setLong(TickHandler.instance(), previousTick);
        }
    }

    private static void setCurrentTick(long tick) throws Exception {
        field(TickHandler.class, "tickCounter").setLong(TickHandler.instance(), tick);
    }

    private static Level emptyLevel() throws Exception {
        var unsafeType = Class.forName("sun.misc.Unsafe");
        var unsafe = field(unsafeType, "theUnsafe").get(null);
        var level = (Level) unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, ServerLevel.class);
        field(Level.class, "levelData").set(level, proxy(WritableLevelData.class, Map.of()));
        return level;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T proxy(Class<T> type, Map<String, Object> values) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, m, args) -> {
            if (m.getName().equals("getGameTime")) return TickHandler.instance().getCurrentTick();
            if (values.containsKey(m.getName())) return values.get(m.getName());
            if (m.getReturnType() == boolean.class) return false;
            if (m.getReturnType() == long.class) return 0L;
            if (m.getReturnType() == int.class) return 0;
            if (m.getReturnType() == Optional.class) return Optional.empty();
            return null;
        }));
    }

    private static final class EnergyCounter {
        private long simulateCalls;
        private long modulateCalls;
        private boolean failModulation;
        private boolean failSimulation;
        private double totalModulatedPower;
        private final IEnergyService proxy;

        private EnergyCounter() {
            this.proxy = (IEnergyService) Proxy.newProxyInstance(
                    IEnergyService.class.getClassLoader(),
                    new Class<?>[] {IEnergyService.class},
                    (p, method, args) -> {
                        if (method.getName().equals("extractAEPower")) {
                            double amt = (Double) args[0];
                            Actionable mode = (Actionable) args[1];
                            if (mode == Actionable.SIMULATE) {
                                simulateCalls++;
                                if (failSimulation) throw new IllegalStateException("offline");
                            } else {
                                modulateCalls++;
                                if (failModulation) throw new IllegalStateException("lost energy receipt");
                                totalModulatedPower += amt;
                            }
                            return amt;
                        }
                        return null;
                    });
        }
    }

    private static final class AllocTracker {
        private final com.sun.management.ThreadMXBean bean;
        private final long threadId;

        private AllocTracker() {
            var raw = ManagementFactory.getThreadMXBean();
            this.bean = raw instanceof com.sun.management.ThreadMXBean supported
                    && supported.isThreadAllocatedMemorySupported() ? supported : null;
            if (this.bean != null && !this.bean.isThreadAllocatedMemoryEnabled()) {
                this.bean.setThreadAllocatedMemoryEnabled(true);
            }
            this.threadId = Thread.currentThread().getId();
        }

        private long currentBytes() {
            return bean == null ? 0L : bean.getThreadAllocatedBytes(threadId);
        }
    }

    private static final class Tracker extends ElapsedTimeTracker implements ElapsedTimeTrackerAccessor {
        @Override public void ae2lt$addMaxItems(long amount, AEKeyType type) { forward("addMaxItems", amount, type); }
        @Override public void ae2lt$decrementItems(long amount, AEKeyType type) { forward("decrementItems", amount, type); }

        private void forward(String name, long amount, AEKeyType type) {
            try {
                var method = ElapsedTimeTracker.class.getDeclaredMethod(name, long.class, AEKeyType.class);
                method.setAccessible(true);
                method.invoke(this, amount, type);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
    }

    private static final class TestKey extends AEKey {
        private static final TestKeyType TYPE = new TestKeyType();
        private final String id;

        private TestKey(String id) {
            this.id = id;
        }

        @Override public AEKeyType getType() { return TYPE; }
        @Override public AEKey dropSecondary() { return this; }
        @Override public CompoundTag toTag() {
            var tag = new CompoundTag();
            tag.putString("id", id);
            return tag;
        }
        @Override public Object getPrimaryKey() { return id; }
        @Override public ResourceLocation getId() {
            return new ResourceLocation("ae2lt_test", id);
        }
        @Override public void writeToPacket(FriendlyByteBuf data) { }
        @Override protected Component computeDisplayName() { return Component.literal(id); }
        @Override public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) { }

        @Override public boolean equals(Object obj) {
            return obj instanceof TestKey other && id.equals(other.id);
        }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private static final class TestKeyType extends AEKeyType {
        private TestKeyType() {
            super(new ResourceLocation("ae2lt_test", "tianshu_stress_key"),
                    TestKey.class, Component.literal("tianshu stress key"));
        }

        @Override public AEKey loadKeyFromTag(CompoundTag tag) { return null; }
        @Override public AEKey readFromPacket(FriendlyByteBuf input) { return null; }
    }
}
