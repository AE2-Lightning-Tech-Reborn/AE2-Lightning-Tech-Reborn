package com.moakiee.ae2lt.crafting.timewheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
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

import com.moakiee.ae2lt.crafting.runtime.BatchProviderSettings;
import com.moakiee.ae2lt.crafting.runtime.api.ScheduledCraftingProvider;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.ElapsedTimeTrackerAccessor;
import com.moakiee.thunderbolt.core.crafting.batch.TickProviderDispatchSchedule;
import com.moakiee.thunderbolt.core.crafting.support.CraftingProviderRevision;
import com.moakiee.thunderbolt.core.crafting.loop.IPrioritizedCraftingTask;
import com.mojang.serialization.MapCodec;

/**
 * Deterministic unit tests for Phase-2 TimeWheel CPU scheduling optimizations:
 * O(1)/O(log B) polling, lazy unschedule, reinject wake suppression vs real insert wake,
 * bounded busy backoff with early wake on output return, and provider-revision cache invalidation.
 */
class TimeWheelSchedulerOptimizationTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {

    @Test
    void backoffFindsEveryPhaseOfAnEightTickOpeningWithoutReturns() throws Exception {
        withAe2TestRuntime(() -> {
            var host = hostFor(emptyLevel());
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 64, Long.MAX_VALUE, true);
            var providers = new HashMap<IPatternDetails, List<ICraftingProvider>>();
            var base = TickHandler.instance().getCurrentTick();
            var accepted = new int[8];
            for (int phase = 0; phase < accepted.length; phase++) {
                int opening = phase;
                var input = new TestKey("pulse_in_" + phase);
                var output = new TestKey("pulse_out_" + phase);
                var pattern = simplePattern(input, 1, output, 1);
                attachJob(pool, host, 64, output, 1L, Map.of(pattern, 1L), Map.of(input, 1L));
                providers.put(pattern, List.of(new ICraftingProvider() {
                    @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                    @Override public boolean isBusy() { return false; }
                    @Override
                    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                        long elapsed = TickHandler.instance().getCurrentTick() - base;
                        if (elapsed < 24 || elapsed % 8 != opening) return false;
                        accepted[opening]++;
                        return true;
                    }
                }));
            }
            var energy = infiniteEnergy();
            var service = craftingService(providers, energy);
            for (int tick = 1; tick <= 192; tick++) {
                setCurrentTick(base + tick);
                pool.tickCraftingLogic(energy, service);
            }
            for (int phase = 0; phase < accepted.length; phase++) {
                assertEquals(1, accepted[phase], "missed opening at tick % 8 == " + phase);
            }
        });
    }

    @Test
    void boundedBusyBackoffFollows1248AndResetsImmediatelyOnOutputReturn() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 64, Long.MAX_VALUE, true);

            var in = new TestKey("bo_in");
            var out = new TestKey("bo_out");
            var pattern = simplePattern(in, 1, out, 1);
            var cpu = attachJob(pool, host, 64, out, 20L, Map.of(pattern, 20L), Map.of(in, 20L));
            var logic = cpu.getCraftingLogic();

            var probeTicks = new ArrayList<Long>();
            boolean[] accept = {false};
            var provider = new ICraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return false; }
                @Override
                public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    probeTicks.add(TickHandler.instance().getCurrentTick());
                    if (accept[0]) {
                        accept[0] = false;
                        return true;
                    }
                    return false;
                }
            };
            var energy = infiniteEnergy();
            var service = craftingService(Map.of(pattern, List.of(provider)), energy);

            long base = TickHandler.instance().getCurrentTick();
            // Seed waitingFor with 1 copy first so we can deliver an output return later.
            // Tick 1 accepts 1 copy then rejects the follow-up probe in the same tick, entering
            // backoff delay=1 (next due at tick 2).
            accept[0] = true;
            setCurrentTick(base + 1);
            pool.tickCraftingLogic(energy, service);
            assertEquals(1L, logic.getWaitingFor(out));
            // Tick 1 saw 1 accepted push + 1 rejected follow-up probe -> scheduled for tick 2 (+1).
            assertEquals(List.of(base + 1, base + 1), probeTicks);
            probeTicks.clear();

            // Provider rejects through tick 22: probes space out strictly by +2, +4, +8 (cap 8).
            for (int t = 2; t <= 22; t++) {
                setCurrentTick(base + t);
                pool.tickCraftingLogic(energy, service);
            }
            assertEquals(List.of(base + 2, base + 4, base + 8, base + 16), probeTicks,
                    "busy backoff must follow 1 -> 2 -> 4 -> 8 cadence");

            // At tick 16 the task backed off by 8 ticks (due at tick 24). Deliver its output at
            // tick 23: early wake must reset backoff and pull it back so tick 23 probes immediately!
            setCurrentTick(base + 23);
            long accepted = logic.insert(out, 1L, Actionable.MODULATE);
            assertEquals(1L, accepted);
            probeTicks.clear();
            pool.tickCraftingLogic(energy, service);
            assertEquals(List.of(base + 23), probeTicks,
                    "output return must wake busy-backed-off producer immediately");
        });
    }

    @Test
    void reinjectSuppressionBlocksSpuriousWakesWhileRealInsertWakesImmediately() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 64, Long.MAX_VALUE, true);

            var shared = new TestKey("rw_shared");
            var trigger = new TestKey("rw_trigger");
            var finalOut = new TestKey("rw_final");

            var busyPattern = simplePattern(shared, 1, new TestKey("rw_busy_out"), 1);
            var parkedPattern = twoInputPattern(shared, 5, trigger, 1, finalOut, 1);

            var busyProvider = new ICraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(busyPattern); }
                @Override public boolean isBusy() { return false; }
                @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) { return false; }
            };
            int[] parkedPushed = {0};
            var parkedProvider = new ICraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(parkedPattern); }
                @Override public boolean isBusy() { return false; }
                @Override
                public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    parkedPushed[0]++;
                    return true;
                }
            };

            var tasks = new LinkedHashMap<IPatternDetails, Long>();
            tasks.put(busyPattern, 5L);
            tasks.put(parkedPattern, 1L);
            var cpu = attachJob(pool, host, 64, finalOut, 1L, tasks, Map.of(shared, 10L));
            var logic = cpu.getCraftingLogic();

            var energy = infiniteEnergy();
            var service = craftingService(Map.of(
                    busyPattern, List.of(busyProvider),
                    parkedPattern, List.of(parkedProvider)), energy);

            long base = TickHandler.instance().getCurrentTick();
            for (int t = 1; t <= 5; t++) {
                setCurrentTick(base + t);
                pool.tickCraftingLogic(energy, service);
            }
            assertEquals(0, parkedPushed[0]);

            // Deliver the real missing ingredient into CPU inventory -> parked task must wake and push.
            var inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
            inventory.insert(trigger, 1L, Actionable.MODULATE);
            setCurrentTick(base + 6);
            pool.tickCraftingLogic(energy, service);
            assertEquals(1, parkedPushed[0], "real ingredient arrival must wake parked task immediately");
        });
    }

    @Test
    void prioritizedTasksRespectStrictPriorityAndOrderWhileLazyUnscheduleDropsNothing() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 64, Long.MAX_VALUE, true);

            var in = new TestKey("prio_in");
            var outLow = new TestKey("prio_low");
            var outMid = new TestKey("prio_mid");
            var outHigh = new TestKey("prio_high");

            var pLow = prioritizedPattern(in, 1, outLow, 1, 1, 20);
            var pMid = prioritizedPattern(in, 1, outMid, 1, 5, 10);
            var pHigh = prioritizedPattern(in, 1, outHigh, 1, 10, 0);

            var dispatchOrder = new ArrayList<IPatternDetails>();
            var providers = new HashMap<IPatternDetails, List<ICraftingProvider>>();
            for (var p : List.of(pLow, pMid, pHigh)) {
                providers.put(p, List.of(new ICraftingProvider() {
                    @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(p); }
                    @Override public boolean isBusy() { return false; }
                    @Override
                    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                        dispatchOrder.add(p);
                        return true;
                    }
                }));
            }

            var tasks = new LinkedHashMap<IPatternDetails, Long>();
            tasks.put(pLow, 1L);
            tasks.put(pMid, 1L);
            tasks.put(pHigh, 1L);
            var cpu = attachJob(pool, host, 64, outLow, 1L, tasks, Map.of(in, 3L));

            // Exercise lazy unschedule + reschedule before running.
            var logic = cpu.getCraftingLogic();
            var rebuild = Ae2LtTimeWheelCraftingCpuLogic.class.getDeclaredMethod("rebuildTaskWheel");
            rebuild.setAccessible(true);
            rebuild.invoke(logic);
            var unschedule = Ae2LtTimeWheelCraftingCpuLogic.class.getDeclaredMethod("unscheduleTask", IPatternDetails.class);
            unschedule.setAccessible(true);
            var schedule = Ae2LtTimeWheelCraftingCpuLogic.class.getDeclaredMethod("scheduleTask", IPatternDetails.class, int.class);
            schedule.setAccessible(true);
            unschedule.invoke(logic, pHigh);
            schedule.invoke(logic, pHigh, 0);

            var energy = infiniteEnergy();
            var service = craftingService(providers, energy);
            long base = TickHandler.instance().getCurrentTick();
            setCurrentTick(base + 1);
            pool.tickCraftingLogic(energy, service);

            assertEquals(List.of(pHigh, pMid, pLow), dispatchOrder,
                    "prioritized tasks must dispatch strictly in descending priority order");
        });
    }

    @Test
    void fullBatchProviderIsOnlySkippedForCurrentTickNotCachedAsNonBatchAcrossTicks() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var host = hostFor(level);
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 128, Long.MAX_VALUE, true);

            var in = new TestKey("bt_in");
            var out = new TestKey("bt_out");
            var pattern = simplePattern(in, 1, out, 1);
            var cpu = attachJob(pool, host, 128, out, 1_000L, Map.of(pattern, 1_000L), Map.of(in, 1_000L));
            var logic = cpu.getCraftingLogic();

            int[] batchCalls = {0};
            long[] batchAccepted = {0L};
            boolean[] acceptThisTick = {true};
            var batchProvider = new com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return false; }
                @Override public long getBatchCapacity(IPatternDetails details) { return 200L; }
                @Override
                public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long maxCraft) {
                    batchCalls[0]++;
                    if (!acceptThisTick[0]) {
                        return maxCraft;
                    }
                    acceptThisTick[0] = false;
                    long take = Math.min(200L, maxCraft);
                    batchAccepted[0] += take;
                    return maxCraft - take;
                }
            };
            var energy = infiniteEnergy();
            var service = craftingService(Map.of(pattern, List.of(batchProvider)), energy);

            // Simulate revision-tracked service by keeping cachedProviderRevision == 0 across 3 ticks.
            long base = TickHandler.instance().getCurrentTick();
            for (int t = 1; t <= 3; t++) {
                acceptThisTick[0] = true;
                setCurrentTick(base + t);
                pool.tickCraftingLogic(energy, service);
            }

            @SuppressWarnings("unchecked")
            var nonBatch = (Set<IPatternDetails>) field(logic.getClass(), "nonBatchTasks").get(logic);
            assertFalse(nonBatch.contains(pattern),
                    "pattern with a real batch provider must never be placed in cross-tick nonBatchTasks");
            assertEquals(600L, batchAccepted[0],
                    "all 3 ticks must continue using pushBatch instead of degrading to single-copy");
            assertTrue(batchCalls[0] >= 3);
        });
    }

    @Test
    void busyProvidersCanOfferWakeTimesWithoutBeingOverloadedProviders() throws Exception {
        withAe2TestRuntime(() -> {
            var host = hostFor(emptyLevel());
            var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 64, Long.MAX_VALUE, true);
            var in = new TestKey("hint_in");
            var out = new TestKey("hint_out");
            var pattern = simplePattern(in, 1, out, 1);
            var logic = attachJob(pool, host, 64, out, 20, Map.of(pattern, 20L), Map.of(in, 20L)).getCraftingLogic();
            var probes = new ArrayList<Long>();
            long base = TickHandler.instance().getCurrentTick();
            class Hint implements ScheduledCraftingProvider {
                private final int delay;
                Hint(int delay) { this.delay = delay; }
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return true; }
                @Override public boolean pushPattern(IPatternDetails key, KeyCounter[] inputs) {
                    throw new AssertionError("busy provider received a push");
                }
                @Override public int nextScheduledWirelessDelayTicks(IPatternDetails key) {
                    assertTrue(key == pattern);
                    if (delay == 3) probes.add(TickHandler.instance().getCurrentTick() - base);
                    return delay;
                }
            }
            var energy = infiniteEnergy();
            var service = craftingService(Map.of(pattern, List.of(new Hint(0), new Hint(6),
                    proxy(ICraftingProvider.class, Map.of("isBusy", true)), new Hint(3), new Hint(-1))), energy);
            for (int tick = 1; tick <= 10; tick++) {
                setCurrentTick(base + tick);
                pool.tickCraftingLogic(energy, service);
            }
            assertEquals(List.of(1L, 4L, 7L, 10L), probes, "earliest positive hint wins");
            assertEquals(0, logic.getWaitingFor(out));
        });
    }

    @Test
    void batchMissesFollowGridAndServiceEvenWithinOneTick() throws Exception {
        withAe2TestRuntime(() -> {
            var level = emptyLevel();
            var energy = infiniteEnergy();
            var in = new TestKey("eligibility_in");
            var out = new TestKey("eligibility_out");
            var pattern = simplePattern(in, 1, out, 1);
            var ordinary = proxy(ICraftingProvider.class, Map.of("pushPattern", true));
            class Service extends CraftingService implements CraftingProviderRevision {
                long revision;
                Service(IGrid grid) { super(grid, proxy(IStorageService.class, Map.of()), energy); }
                @Override public long thunderbolt$getCraftingProviderRevision() { return revision; }
                @Override public Iterable<ICraftingProvider> getProviders(IPatternDetails key) {
                    return key == pattern ? List.of(ordinary) : List.of();
                }
            }
            class Grid {
                final BatchProviderSettings settings = new BatchProviderSettings();
                final IGrid grid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(),
                        new Class<?>[] {IGrid.class}, (p, method, args) ->
                                method.getName().equals("getService") && args[0] == BatchProviderSettings.class
                                        ? settings : null);
                final Service service = new Service(grid);
            }
            class Worker {
                final Ae2LtTimeWheelCraftingCpuLogic logic;
                final TickProviderDispatchSchedule schedule = new TickProviderDispatchSchedule();
                int probes;
                final Map<String, Object> hostValues = new HashMap<>();

                Worker(Grid grid) throws Exception {
                    hostValues.put("getGrid", grid.grid);
                    hostValues.put("isCpuActive", true);
                    hostValues.put("getLevel", level);
                    hostValues.put("getActionSource", proxy(IActionSource.class, Map.of()));
                    var host = proxy(TimeWheelCraftingCpuPoolHost.class, hostValues);
                    var pool = new TimeWheelCraftingCpuPool(host, Long.MAX_VALUE, 64, Long.MAX_VALUE, true);
                    logic = attachJob(pool, host, 64, out, 100, Map.of(pattern, 100L), Map.of(in, 100L))
                            .getCraftingLogic();
                }

                void dispatch(Service service, int expectedProbes) {
                    long now = TickHandler.instance().getCurrentTick();
                    schedule.beginTick(now);
                    var used = logic.tickCraftingLogic(energy, service, 1, 1, schedule, now,
                            (provider, details, job) -> { probes++; return null; });
                    assertEquals(1, used.successfulDispatches());
                    assertEquals(expectedProbes, probes);
                }
            }
            var a = new Grid();
            var b = new Grid();
            var first = new Worker(a);
            var second = new Worker(a);
            var other = new Worker(b);
            first.dispatch(a.service, 1);
            second.dispatch(a.service, 1);
            other.dispatch(b.service, 1);
            first.dispatch(a.service, 1);
            BatchProviderSettings.changed(a.grid);
            first.dispatch(a.service, 2);
            second.dispatch(a.service, 2);
            other.dispatch(b.service, 1);
            first.logic.finishPhysicalSchedulingTick();
            second.logic.finishPhysicalSchedulingTick();
            other.logic.finishPhysicalSchedulingTick();
            setCurrentTick(TickHandler.instance().getCurrentTick() + 1);
            other.dispatch(b.service, 1);
            first.dispatch(a.service, 2);
            a.service.revision++;
            first.dispatch(a.service, 3);
            var replacement = new Service(b.grid);
            other.dispatch(replacement, 2); // Same numeric revisions, new service.
            var c = new Grid();
            other.hostValues.put("getGrid", c.grid);
            other.dispatch(replacement, 3); // Rebind the host before the service reference changes.
            BatchProviderSettings.changed(b.grid);
            other.dispatch(replacement, 3); // Former grid no longer owns this cache.
            BatchProviderSettings.changed(c.grid);
            other.dispatch(replacement, 4);
            BatchProviderSettings.changedWithoutGrid();
            other.dispatch(replacement, 5);
            first.dispatch(a.service, 4);
            second.dispatch(a.service, 3);
            first.logic.finishPhysicalSchedulingTick();
            second.logic.finishPhysicalSchedulingTick();
            other.logic.finishPhysicalSchedulingTick();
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
        com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(linkData, "craftId", UUID.randomUUID());
        linkData.putBoolean("req", false);
        linkData.putBoolean("standalone", true);
        var link = new CraftingLink(com.moakiee.ae2lt.recipe.compat.LegacyValueIo.craftingLinkInput(linkData, net.minecraft.core.RegistryAccess.EMPTY), cpu);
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

    private static IEnergyService infiniteEnergy() {
        return (IEnergyService) Proxy.newProxyInstance(
                IEnergyService.class.getClassLoader(),
                new Class<?>[] {IEnergyService.class},
                (p, method, args) -> method.getName().equals("extractAEPower") ? args[0] : null);
    }

    private static TimeWheelCraftingCpuPoolHost hostFor(Level level) {
        var source = proxy(IActionSource.class, Map.of());
        return proxy(TimeWheelCraftingCpuPoolHost.class, Map.of(
                "isCpuActive", true,
                "getActionSource", source,
                "getLevel", level));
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
            @Override public List<GenericStack> getOutputs() { return List.of(new GenericStack(out, outAmt)); }
        };
    }

    private static IPatternDetails twoInputPattern(
            AEKey inA, long amtA, AEKey inB, long amtB, AEKey out, long outAmt) {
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
            @Override public IInput[] getInputs() { return array; }
            @Override public List<GenericStack> getOutputs() { return List.of(new GenericStack(out, outAmt)); }
        };
    }

    private static IPatternDetails prioritizedPattern(
            AEKey in, long inAmt, AEKey out, long outAmt, int priority, int order) {
        var inSpec = new GenericStack(in, inAmt);
        var input = new IPatternDetails.IInput() {
            @Override public GenericStack[] getPossibleInputs() { return new GenericStack[] {inSpec}; }
            @Override public long getMultiplier() { return 1L; }
            @Override public boolean isValid(AEKey key, Level world) { return in.equals(key); }
            @Override public AEKey getRemainingKey(AEKey key) { return null; }
        };
        return new PrioritizedPattern(input, new GenericStack(out, outAmt), priority, order);
    }

    private static final class PrioritizedPattern implements IPatternDetails, IPrioritizedCraftingTask {
        private final IInput[] inputs;
        private final List<GenericStack> outputs;
        private final int priority;
        private final int order;

        private PrioritizedPattern(IInput input, GenericStack output, int priority, int order) {
            this.inputs = new IInput[] {input};
            this.outputs = List.of(output);
            this.priority = priority;
            this.order = order;
        }

        @Override public AEItemKey getDefinition() { return null; }
        @Override public IInput[] getInputs() { return inputs; }
        @Override public List<GenericStack> getOutputs() { return outputs; }
        @Override public int dispatchPriority() { return priority; }
        @Override public int dispatchOrder() { return order; }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void withAe2TestRuntime(ThrowingRunnable body) throws Exception {
        if (net.neoforged.fml.loading.LoadingModList.get() == null) {
            net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.List.of(), Map.of());
        }
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var types = field(Class.forName("appeng.api.stacks.AEKeyTypesInternal"), "allTypes");
        var previousTypes = types.get(null);
        var clock = field(TickHandler.class, "tickCounter");
        long previousTick = clock.getLong(TickHandler.instance());
        if (previousTypes == null) {
            types.set(null, Set.of(TestKey.TYPE));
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
        @Override public void toTag(net.minecraft.world.level.storage.ValueOutput output) {
            output.putString("id", id);
        }
        @Override public Object getPrimaryKey() { return id; }
        @Override public Identifier getId() {
            return Identifier.fromNamespaceAndPath("ae2lt_test", id);
        }
        @Override public void writeToPacket(RegistryFriendlyByteBuf data) { }
        @Override protected Component computeDisplayName() { return Component.literal(id); }
        @Override public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) { }
        @Override public boolean hasComponents() { return false; }
        @Override public boolean equals(Object obj) {
            return obj instanceof TestKey other && id.equals(other.id);
        }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private static final class TestKeyType extends AEKeyType {
        private TestKeyType() {
            super(Identifier.fromNamespaceAndPath("ae2lt_test", "tianshu_opt_key"),
                    TestKey.class, Component.literal("tianshu opt key"));
        }

        @Override public MapCodec<? extends AEKey> codec() { return null; }
        @Override public AEKey readFromPacket(RegistryFriendlyByteBuf input) { return null; }
    }
}
