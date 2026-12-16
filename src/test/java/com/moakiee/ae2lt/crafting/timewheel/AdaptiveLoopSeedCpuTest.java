package com.moakiee.ae2lt.crafting.timewheel;

import static org.junit.jupiter.api.Assertions.*;
import static com.moakiee.ae2lt.crafting.timewheel.TimeWheelDispatchBoundaryTest.field;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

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
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingLink;
import appeng.crafting.execution.ElapsedTimeTracker;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.hooks.ticking.TickHandler;
import appeng.me.service.CraftingService;
import com.moakiee.ae2lt.crafting.runtime.ExecuteLoopPattern;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;
import com.moakiee.thunderbolt.core.crafting.batch.SharedBatchInputPattern;
import com.moakiee.thunderbolt.core.crafting.loop.CraftingTaskPersistenceDefinition;
import com.moakiee.thunderbolt.core.crafting.loop.ISeedPreservingCraftingTask;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** Native loan sizing, task bookkeeping and CPU dispatch/return with a delayed provider. */
class AdaptiveLoopSeedCpuTest {
    private static AEKey POWDER;
    private static AEKey FUEL;

    @Test
    void configuredThirtyTwoBorrowsOnlyAvailableSetsAndReturnsTheActualLoan() throws Exception {
        for (long spare : new long[] {0, 16, 248, 1000}) {
            try (var run = new Run(spare)) {
                long expectedLoan = 8 * Math.min(32, 1 + spare / 8);
                assertEquals(expectedLoan, run.logic.getStored(POWDER));
                assertEquals(expectedLoan, run.quota());
                assertEquals(expectedLoan, run.initialSeed());
                for (int i = 0; i < 5; i++) run.tick(2);
                // Final processing returns are now CPU-owned until the next storage retry.
                run.tick(0);
                assertEquals(0, run.remaining(), run::state);
                assertEquals(0, run.taskCount(), run::state);
                assertEquals(0, run.logic.getWaitingFor(POWDER), run::state);
                assertEquals(80, run.networkPowder, run::state);
                assertEquals(expectedLoan, run.hostSeed, run::state);
                assertEquals(spare + 8, run.spareSeed, "all borrowed seeds return without creating extras");
            }
        }
    }

    @Test
    void automaticLoopReturnsNetworkBootstrapAndOnlyActualExtraLoansToTheirSources() throws Exception {
        for (long spare : new long[] {0, 7, 16, 248, 1000}) {
            try (var run = new Run(spare, true)) {
                run.returnPacketSize = 3;
                for (int i = 0; i < 5; i++) run.tick(2);
                run.tick(0);
                assertEquals(0, run.remaining(), run::state);
                assertEquals(0, run.taskCount(), run::state);
                assertEquals(88, run.networkPowder, run::state);
                assertEquals(Math.min(248, spare / 8 * 8), run.hostSeed, run::state);
                assertEquals(spare, run.spareSeed);
                assertEquals(0, run.quota());
            }
        }
    }

    @Test
    void cancellingBeforeDispatchReturnsOnlyBorrowedSeedsToDrive() throws Exception {
        try (var run = new Run(16, true)) {
            run.logic.cancel();
            assertEquals(16, run.hostSeed);
            assertEquals(16, run.spareSeed);
            assertEquals(0, run.quota());
            assertEquals(0, run.logic.getStored(POWDER));
        }
    }

    @Test
    void cancellationDoesNotWaitForUncraftedBootstrapSeeds() throws Exception {
        try (var run = new Run(16, true)) {
            assertEquals(8, run.inventory.extract(POWDER, 8, Actionable.MODULATE));
            run.logic.cancel();
            assertFalse(run.logic.hasJob());
            assertEquals(16, run.hostSeed);
            assertEquals(0, run.quota());
        }
    }

    @Test
    void persistedTasksRestoreRoutedSeedsWithoutDoubleCountingTheLegacyTotal() throws Exception {
        try (var run = new Run(16, true)) {
            var registries = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(
                    net.minecraft.core.registries.BuiltInRegistries.REGISTRY);
            var tasks = (Map<?, ?>) field(run.jobClass, "tasks").get(run.job);
            var loop = (ExecuteLoopPattern) tasks.keySet().iterator().next();
            var first = new UUID(0, 1);
            var second = new UUID(0, 2);
            var fixed = new KeyCounter();
            var shared = new KeyCounter();
            fixed.add(POWDER, 3);
            shared.add(POWDER, 5);
            var pattern = new ExecuteLoopPattern(loop.delegate(), loop.seedConsumerId(),
                    loop.initialSeed(), loop.inputSeed(), Map.of(first, fixed), Map.of(second, shared));
            var task = new TimeWheelTaskQueue.TaskProgress(pattern);
            task.value = 12;
            var item = TimeWheelTaskCodec.writeTasks(Map.of(pattern, task), registries).getCompound(0);
            assertEquals(12, item.getLong("#craftingProgress"));
            var restored = (ExecuteLoopPattern) TimeWheelTaskCodec.restoreTask(loop.delegate(), item, registries);
            assertEquals(3, restored.outputSeedCredits().get(first).get(POWDER));
            assertEquals(5, restored.sharedOutputSeedCredits().get(second).get(POWDER));
            assertEquals(8, restored.outputSeed().get(POWDER));
            assertEquals(24, restored.initialSeed().get(POWDER));

            item.remove("#outputSeedCredits");
            item.put("#sharedOutputSeedCredits", new net.minecraft.nbt.ListTag());
            var empty = (ExecuteLoopPattern) TimeWheelTaskCodec.restoreTask(loop.delegate(), item, registries);
            assertTrue(empty.outputSeed().isEmpty());
            item.remove("#sharedOutputSeedCredits");
            item.remove("#seedConsumer");
            var legacy = (ExecuteLoopPattern) TimeWheelTaskCodec.restoreTask(loop.delegate(), item, registries);
            assertEquals(8, legacy.outputSeedCredits().get(legacy.reusableSeedGroupId()).get(POWDER));
        }
    }

    @Test
    void saveDistinguishesZeroLoansFromLegacyReturnPolicy() throws Exception {
        for (long spare : new long[] {0, 16}) {
            try (var run = new Run(spare, true)) {
                var tag = new CompoundTag();
                var registries = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(
                        net.minecraft.core.registries.BuiltInRegistries.REGISTRY);
                run.logic.writeToNBT(tag, registries);
                assertTrue(tag.contains("autoLoopHostLoans"));
                // Exercise the ownership snapshot independently of external provider restoration.
                tag.remove("job");
                run.logic.readFromNBT(tag, registries);
                var loans = field(run.logic.getClass(), "autoLoopHostLoans");
                assertEquals(spare, ((KeyCounter) loans.get(run.logic)).get(POWDER));
                tag.remove("autoLoopHostLoans");
                run.logic.readFromNBT(tag, registries);
                assertNull(loans.get(run.logic));
            }
        }
    }

    private static final class Run implements AutoCloseable {
        final Ae2LtTimeWheelCraftingCpuLogic logic;
        final ListCraftingInventory inventory;
        final Object job;
        final Class<?> jobClass;
        final IEnergyService energy;
        final CraftingService service;
        final long priorTick;
        final Object priorTypes;
        final java.lang.reflect.Field types;
        final appeng.me.storage.NetworkStorage network = new appeng.me.storage.NetworkStorage();
        final List<Long> outputs = new ArrayList<>();
        long capacity;
        long networkPowder;
        long hostSeed;
        long spareSeed;
        long returnPacketSize = Long.MAX_VALUE;

        Run(long spare) throws Exception {
            this(spare, false);
        }

        Run(long spare, boolean automatic) throws Exception {
            spareSeed = spare;
            var fixture = com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopAdaptiveSeedPatternTest.fixture(32);
            POWDER = fixture.seed();
            FUEL = fixture.fuel();
            System.out.println("CPU loaded from " + Ae2LtTimeWheelCraftingCpuLogic.class.getProtectionDomain().getCodeSource().getLocation());
            System.out.println("BatchExecutor loaded from " + com.moakiee.thunderbolt.core.crafting.batch.BatchExecutor.class.getProtectionDomain().getCodeSource().getLocation());
            if (net.neoforged.fml.loading.LoadingModList.get() == null) {
                net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
            }
            net.minecraft.SharedConstants.tryDetectVersion();
            net.minecraft.server.Bootstrap.bootStrap();
            types = field(Class.forName("appeng.api.stacks.AEKeyTypesInternal"), "allTypes");
            priorTypes = types.get(null);
            if (priorTypes == null) types.set(null, Set.of(POWDER.getType()));
            priorTick = field(TickHandler.class, "tickCounter").getLong(TickHandler.instance());
            var level = fixture.level();
            var source = proxy(IActionSource.class, Map.of());
            network.mount(0, new appeng.api.storage.MEStorage() {
                @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource src) {
                    if (mode == Actionable.MODULATE) networkPowder += amount;
                    return amount;
                }
                @Override public net.minecraft.network.chat.Component getDescription() {
                    return net.minecraft.network.chat.Component.literal("Adaptive seed test storage");
                }
            });
            var storage = proxy(IStorageService.class, Map.of("getInventory", network));
            var grid = proxy(IGrid.class, Map.of("getStorageService", storage));
            var host = (TimeWheelCraftingCpuHost) Proxy.newProxyInstance(
                    TimeWheelCraftingCpuHost.class.getClassLoader(), new Class<?>[] {TimeWheelCraftingCpuHost.class},
                    (p, method, args) -> switch (method.getName()) {
                        case "isCpuActive" -> true;
                        case "getLevel" -> level;
                        case "getActionSource" -> source;
                        case "getGrid" -> grid;
                        case "extractReusableSeed" -> {
                            long taken = Math.min(spareSeed, (long) args[1]);
                            if (args[2] == Actionable.MODULATE) spareSeed -= taken;
                            yield taken;
                        }
                        case "insertReusableSeed" -> {
                            if (args[2] == Actionable.MODULATE) {
                                hostSeed += (long) args[1];
                                spareSeed += (long) args[1];
                            }
                            yield args[1];
                        }
                        default -> defaultValue(method.getReturnType());
                    });
            var cpu = new TimeWheelCraftingCPU(host, Long.MAX_VALUE, 0, Long.MAX_VALUE, true);
            logic = cpu.getCraftingLogic();
            var raw = fixture.raw();
            var macro = fixture.macro();
            var plan = proxy(ICraftingPlan.class, Map.of("finalOutput", new GenericStack(POWDER, 80),
                    "emittedItems", new KeyCounter(), "patternTimes", Map.of(macro, 10L)));
            var tag = new CompoundTag(); tag.putUUID("craftId", UUID.randomUUID());
            tag.putBoolean("req", false); tag.putBoolean("standalone", true);
            var link = new CraftingLink(tag, cpu);
            jobClass = Class.forName(logic.getClass().getName() + "$TimeWheelJob");
            var ctor = jobClass.getDeclaredConstructor(ICraftingPlan.class, Consumer.class,
                    CraftingLink.class, Integer.class, ElapsedTimeTracker.class);
            ctor.setAccessible(true);
            job = ctor.newInstance(plan, (Consumer<AEKey>) k -> {}, link, null,
                    new TimeWheelDispatchBoundaryTest.Tracker());
            field(logic.getClass(), "job").set(logic, job);
            ((LoopSeedLedgerBook) field(logic.getClass(), "loopSeedLedgers").get(logic)).initialize(macro.expandPatternFirings(10).keySet().stream()
                    .map(ExecuteLoopPattern.class::cast).toList());
            var requirements = new KeyCounter(); requirements.add(POWDER, 8);
            inventory = (ListCraftingInventory) field(logic.getClass(), "inventory").get(logic);
            inventory.insert(POWDER, 8, Actionable.MODULATE); inventory.insert(FUEL, 10, Actionable.MODULATE);
            var borrow = logic.getClass().getDeclaredMethod("borrowOptionalLoopSeeds", ICraftingPlan.class,
                    jobClass, KeyCounter.class);
            borrow.setAccessible(true);
            if (automatic) field(logic.getClass(), "autoLoopHostLoans").set(logic, new KeyCounter());
            borrow.invoke(logic, plan, job, requirements);
            ((KeyCounter) field(logic.getClass(), "seedReturnQuota").get(logic)).addAll(requirements);
            var provider = new IBatchCraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(raw); }
                @Override public boolean isBusy() { return false; }
                @Override public boolean supportsSharedBatchInputs() { return true; }
                @Override public long getBatchCapacity(IPatternDetails details) { return capacity; }
                @Override public long pushBatch(IPatternDetails details, KeyCounter[] input, long copies) {
                    assertEquals(8, input[0].get(POWDER)); assertEquals(1, input[1].get(FUEL));
                    outputs.add(8 * (copies + 1));
                    return 0;
                }
            };
            energy = (IEnergyService) Proxy.newProxyInstance(IEnergyService.class.getClassLoader(),
                    new Class<?>[] {IEnergyService.class}, (p, m, args) ->
                            m.getName().equals("extractAEPower") ? args[0] : defaultValue(m.getReturnType()));
            service = new CraftingService(proxy(IGrid.class, Map.of()), proxy(IStorageService.class, Map.of()), energy) {
                @Override public Iterable<ICraftingProvider> getProviders(IPatternDetails details) { return List.of(provider); }
            };
        }

        void tick(long nextCapacity) throws Exception {
            capacity = nextCapacity;
            var clock = field(TickHandler.class, "tickCounter");
            clock.setLong(TickHandler.instance(), clock.getLong(TickHandler.instance()) + 1);
            logic.tickCraftingLogic(energy, service, 1, Long.MAX_VALUE);
            for (long amount : outputs) {
                while (amount > 0) {
                    long offered = Math.min(returnPacketSize, amount);
                    long simulated = logic.insert(POWDER, offered, Actionable.SIMULATE);
                    long accepted = logic.insert(POWDER, offered, Actionable.MODULATE);
                    assertEquals(simulated, accepted, state());
                    networkPowder += offered - accepted;
                    amount -= offered;
                }
            }
            outputs.clear();
            if (taskCount() > 0 && logic.getWaitingFor(POWDER) == 0) {
                assertTrue(logic.getStored(POWDER) >= 8, "Next loop seed must remain in CPU: " + state());
            }
            System.out.println(state());
        }

        long quota() throws Exception {
            return ((KeyCounter) field(logic.getClass(), "seedReturnQuota").get(logic)).get(POWDER);
        }
        long initialSeed() throws Exception {
            return ((Map<?, ?>) field(jobClass, "tasks").get(job)).keySet().stream()
                    .filter(ExecuteLoopPattern.class::isInstance).map(ExecuteLoopPattern.class::cast)
                    .mapToLong(pattern -> pattern.initialSeed().get(POWDER)).max().orElse(0);
        }
        long remaining() throws Exception { return field(jobClass, "remainingAmount").getLong(job); }
        int taskCount() throws Exception { return ((Map<?, ?>) field(jobClass, "tasks").get(job)).size(); }
        long retained() throws Exception { return ((KeyCounter) field(logic.getClass(), "retainedFinalOutputs").get(logic)).get(POWDER); }
        String state() {
            try { return "capacity=" + capacity + " remaining=" + remaining() + " tasks=" + taskCount()
                    + " waiting=" + logic.getWaitingFor(POWDER) + " cpuPowder=" + logic.getStored(POWDER)
                    + " retained=" + retained() + " network=" + networkPowder + " hostSeed=" + hostSeed; }
            catch (Exception e) { throw new AssertionError(e); }
        }
        @Override public void close() throws Exception {
            types.set(null, priorTypes);
            field(TickHandler.class, "tickCounter").setLong(TickHandler.instance(), priorTick);
        }
    }

    private static <T> T proxy(Class<T> type, Map<String, Object> values) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (p, method, args) -> values.containsKey(method.getName()) ? values.get(method.getName())
                        : defaultValue(method.getReturnType())));
    }
    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == Optional.class) return Optional.empty();
        return null;
    }
}
