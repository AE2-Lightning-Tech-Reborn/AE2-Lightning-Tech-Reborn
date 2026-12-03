package com.moakiee.ae2lt.crafting.big;

import static org.junit.jupiter.api.Assertions.*;
import java.math.BigInteger;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import com.moakiee.ae2lt.crafting.report.CraftingPlanningFailurePresentation;
import com.moakiee.thunderbolt.api.crafting.*;
import com.moakiee.thunderbolt.core.crafting.big.*;
import com.moakiee.thunderbolt.core.crafting.planner.PlanningCancellation;
import appeng.api.stacks.AEKey;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import com.moakiee.thunderbolt.api.storage.BigMEStorage;
import com.moakiee.thunderbolt.core.crafting.big.BigCraftingPlanner;
import java.lang.reflect.*;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class TianshuExactCraftingBackendTest {
    @BeforeAll static void bootstrap() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), null);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    record Scenario(String shape, int size, BigInteger amount) {}
    static java.util.stream.Stream<Scenario> baselineInputs() {
        return java.util.stream.Stream.of(new Scenario("chain", 1, BigInteger.ONE),
                new Scenario("chain", 1, BigInteger.TEN.pow(100)), new Scenario("chain", 16384, BigInteger.ONE),
                new Scenario("wide", 1, BigInteger.ONE), new Scenario("wide", 8192, BigInteger.ONE));
    }

    @ParameterizedTest @MethodSource("baselineInputs")
    void fixedBaselineInputsRemainExactAndReadOnly(Scenario scenario) throws Exception {
        var fixture = new Fixture(scenario);
        var result = BigCraftingService.preview(fixture.grid, null, fixture.target, scenario.amount, null)
                .get(10, TimeUnit.SECONDS);
        assertTrue(result.verified());
        assertTrue(result.executable());
        assertEquals(scenario.amount, result.program().delta().get(fixture.target));
        assertEquals(fixture.initialStock, result.program().required());
        assertEquals(fixture.initialStock, fixture.stock);
        assertEquals(new PlanningOutcome(PlanningOutcome.Status.FEASIBLE, Set.of()), result.outcome(),
                "The final paired Core must publish certified feasibility for the complete exact request");
    }

    @Test void publicBackendCancellationFixesSameOneStepBaselineInput() throws Exception {
        var field = BigCraftingService.class.getDeclaredField("PLANNERS");
        field.setAccessible(true);
        var executor = (ThreadPoolExecutor) field.get(null);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var blocker = executor.submit(() -> { entered.countDown(); await(release); });
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        var fixture = new Fixture(new Scenario("chain", 1, BigInteger.ONE));
        try {
            var future = TianshuExactCraftingBackend.INSTANCE.plan(fixture.grid, null, fixture.target, BigInteger.ONE, null);
            assertEquals(1, executor.getQueue().size());
            assertTrue(future.cancel(true));
            assertThrows(CancellationException.class, future::get);
            assertEquals(0, executor.getQueue().size());
            release.countDown();
            blocker.get(2, TimeUnit.SECONDS);
            executor.submit(() -> {}).get(2, TimeUnit.SECONDS);
            assertEquals(0, fixture.workerKeyAccesses.get(), "Cancelled queued source must never enter planner");
            assertEquals(fixture.initialStock, fixture.stock);
            var recovery = new Fixture(new Scenario("chain", 1, BigInteger.ONE));
            assertTrue(BigCraftingService.preview(recovery.grid, null, recovery.target, BigInteger.ONE, null)
                    .get(10, TimeUnit.SECONDS).executable());
        } finally { release.countDown(); }
    }

    @Test void publicBackendKeepsControlledBudgetAndInternalFailureDistinctAndRecovers() throws Exception {
        var fixture = new Fixture(new Scenario("chain", 1, BigInteger.ONE));
        fixture.fault = "budget";
        assertReason(TianshuExactCraftingBackend.INSTANCE.plan(fixture.grid, null, fixture.target, BigInteger.ONE, null),
                PlanningOutcome.Status.INCOMPLETE, PlanningOutcome.Reason.DEADLINE_EXHAUSTED);
        fixture.fault = "internal";
        assertReason(TianshuExactCraftingBackend.INSTANCE.plan(fixture.grid, null, fixture.target, BigInteger.ONE, null),
                PlanningOutcome.Status.INTERNAL_ERROR, PlanningOutcome.Reason.INTERNAL_EXCEPTION);
        fixture.fault = "";
        var plan = (BigCraftingPlan) TianshuExactCraftingBackend.INSTANCE
                .plan(fixture.grid, null, fixture.target, BigInteger.ONE, null).get(10, TimeUnit.SECONDS);
        assertEquals(BigInteger.ONE, plan.exact().program().delta().get(fixture.target));
        assertEquals(fixture.initialStock, fixture.stock);
    }

    @Test void successfulMappingPreservesExactQuantityAndOutcome() throws Exception {
        var program = BigExecutionProgram.<AEKey>certify(Map.of(), Map.of()).orElseThrow();
        var outcome = new PlanningOutcome(PlanningOutcome.Status.FEASIBLE, java.util.Set.of());
        var result = new BigCraftingPlanner.Result<>(program, Map.<AEKey, BigInteger>of(), true, null, outcome);
        var amount = BigInteger.TEN.pow(100);
        var plan = (BigCraftingPlan) TianshuExactCraftingBackend.adapt(
                CompletableFuture.completedFuture(result), null, amount).get();
        assertSame(result, plan.exact());
        assertEquals(amount, plan.amount());
        assertSame(outcome, plan.planningOutcome());
        assertFalse(plan.simulation());
        var legacy = new BigCraftingPlan(null, amount, new BigCraftingPlanner.Result<>(program, Map.of(), true), "");
        assertEquals(PlanningOutcome.unclassified(), legacy.planningOutcome());
        assertFalse(com.moakiee.ae2lt.crafting.report.CraftingReportStartState.permitsOutcome(true,
                legacy.planningOutcome()), "Legacy success flags cannot enable submission");
    }

    @Test void typedFailureAndCauseSurviveAdapter() {
        var cause = new IllegalStateException("controlled-model-fault");
        var failure = new PlanningFailureException(PlanningOutcome.unclassified(), "controlled", cause);
        var mapped = TianshuExactCraftingBackend.adapt(CompletableFuture.failedFuture(failure), null, BigInteger.ONE);
        var error = assertThrows(ExecutionException.class, mapped::get);
        assertSame(failure, error.getCause());
        assertSame(cause, error.getCause().getCause());
    }

    @Test void cancelMappedQueuedTaskPreventsSolverAndReleasesQueueCapacity() throws Exception {
        var pool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1));
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            pool.submit(() -> { entered.countDown(); await(release); });
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var calls = new AtomicInteger();
            var source = BigCraftingService.<Integer, BigCraftingPlanner.Result<AEKey>>schedulePreview(
                    () -> 1, ignored -> { calls.incrementAndGet(); return null; }, pool);
            var mapped = TianshuExactCraftingBackend.adapt(source, null, BigInteger.TEN.pow(100));
            assertEquals(1, pool.getQueue().size());
            assertTrue(mapped.cancel(true));
            assertTrue(source.isCancelled());
            assertThrows(CancellationException.class, mapped::get);
            assertEquals(0, pool.getQueue().size());
            release.countDown();
            assertEquals(7, BigCraftingService.schedulePreview(() -> 7, n -> n, pool).get(2, TimeUnit.SECONDS));
            assertEquals(0, calls.get());
        } finally { release.countDown(); pool.shutdownNow(); assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS)); }
    }

    @Test void runningCancellationStopsAtCheckpointAndNextRequestRecovers() throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        var entered = new CountDownLatch(1);
        var exited = new CountDownLatch(1);
        try {
            var source = BigCraftingService.schedulePreview(() -> 1, ignored -> {
                entered.countDown();
                try { while (true) { PlanningCancellation.check(); Thread.onSpinWait(); } }
                finally { exited.countDown(); }
            }, pool);
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertTrue(source.cancel(true));
            assertThrows(CancellationException.class, source::get);
            assertTrue(exited.await(2, TimeUnit.SECONDS));
            assertEquals(11, BigCraftingService.schedulePreview(() -> 11, n -> n, pool).get(2, TimeUnit.SECONDS));
        } finally { pool.shutdownNow(); assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS)); }
    }

    @Test void mappedCancelTrueInterruptsRunningSourceDespiteReentrantCompletionCallback() throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        var entered = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var source = BigCraftingService.<Integer, BigCraftingPlanner.Result<AEKey>>schedulePreview(() -> 1, n -> {
                entered.countDown();
                try { release.await(); }
                catch (InterruptedException error) { interrupted.countDown(); Thread.currentThread().interrupt(); }
                return null;
            }, pool);
            var mapped = TianshuExactCraftingBackend.adapt(source, null, BigInteger.ONE);
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertTrue(mapped.cancel(true));
            assertTrue(interrupted.await(2, TimeUnit.SECONDS), "cancel(true) must reach the running FutureTask");
            assertThrows(CancellationException.class, mapped::get);
            assertTrue(source.isCancelled());
        } finally { release.countDown(); pool.shutdownNow(); assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS)); }
    }

    @Test void captureTimeCountsAgainstOriginalThreeSecondBudget() {
        var solves = new AtomicInteger();
        var future = BigCraftingService.schedulePreview(() -> {
            long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(3050);
            while (System.nanoTime() - end < 0) java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
            return 1;
        }, n -> solves.incrementAndGet(), Runnable::run);
        var error = assertThrows(ExecutionException.class, future::get);
        assertEquals(PlanningOutcome.Reason.DEADLINE_EXHAUSTED,
                ((PlanningFailureException) error.getCause()).outcome().reasons().iterator().next());
        assertFalse(future.isCancelled());
        assertEquals(0, solves.get());
    }

    @Test void queueTimeCountsAgainstOriginalBudgetWithoutStartingSolve() throws Exception {
        java.util.concurrent.atomic.AtomicReference<Runnable> queued = new java.util.concurrent.atomic.AtomicReference<>();
        var solves = new AtomicInteger();
        var future = BigCraftingService.schedulePreview(() -> 1, n -> solves.incrementAndGet(), queued::set);
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(3050);
        while (System.nanoTime() - end < 0) java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
        queued.get().run();
        assertEquals(PlanningOutcome.Reason.DEADLINE_EXHAUSTED,
                ((PlanningFailureException) assertThrows(ExecutionException.class, future::get).getCause())
                        .outcome().reasons().iterator().next());
        assertEquals(0, solves.get());
    }

    @Test void rejectionInterruptionStackOverflowAndRuntimeFailureRemainDistinct() {
        var rejected = BigCraftingService.schedulePreview(() -> 1, n -> n,
                command -> { throw new RejectedExecutionException("full"); });
        assertReason(rejected, PlanningOutcome.Status.INCOMPLETE, PlanningOutcome.Reason.QUEUE_REJECTED);
        var fault = new IllegalStateException("controlled-capture-fault");
        var broken = BigCraftingService.schedulePreview(() -> { throw fault; }, n -> n, Runnable::run);
        assertReason(broken, PlanningOutcome.Status.INTERNAL_ERROR, PlanningOutcome.Reason.INTERNAL_EXCEPTION);
        assertSame(fault, assertThrows(ExecutionException.class, broken::get).getCause().getCause());
        var stack = BigCraftingService.schedulePreview(() -> { throw new StackOverflowError("controlled"); }, n -> n, Runnable::run);
        assertReason(stack, PlanningOutcome.Status.INTERNAL_ERROR, PlanningOutcome.Reason.STACK_OVERFLOW);
        Thread.currentThread().interrupt();
        try {
            var interrupted = BigCraftingService.schedulePreview(() -> 1, n -> n, Runnable::run);
            assertTrue(Thread.currentThread().isInterrupted());
            assertTrue(interrupted.isCancelled());
            assertThrows(CancellationException.class, interrupted::get);
        } finally { Thread.interrupted(); }
        assertEquals(2, BigCraftingService.schedulePreview(() -> 2, n -> n, Runnable::run).join());
    }

    private static void assertReason(Future<?> future, PlanningOutcome.Status status, PlanningOutcome.Reason reason) {
        var error = assertThrows(ExecutionException.class, future::get);
        var outcome = CraftingPlanningFailurePresentation.failure(error);
        assertEquals(status, outcome.status());
        assertTrue(outcome.reasons().contains(reason));
    }

    private static void await(CountDownLatch latch) {
        try { latch.await(); } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
    }
    // Input graph/storage/key fixtures copied unchanged from step 1 for causal comparisons.
    private static final class Fixture {
        final AtomicInteger workerKeyAccesses = new AtomicInteger();
        final Map<AEKey, List<IPatternDetails>> patterns = new LinkedHashMap<>();
        final Map<AEKey, BigInteger> stock = new LinkedHashMap<>();
        final Map<AEKey, BigInteger> initialStock;
        final AEKey target;
        final IGrid grid;
        String fault = "";

        Fixture(Scenario scenario) {
            if (scenario.shape.equals("chain")) {
                target = key("node/0");
                for (int i = 0; i < scenario.size; i++)
                    recipe(i, key("node/" + i), List.of(key("node/" + (i + 1))));
                stock.put(key("node/" + scenario.size), scenario.amount);
            } else {
                target = key("target");
                var branches = new ArrayList<AEKey>();
                for (int i = 0; i < scenario.size; i++) {
                    var branch = key("branch/" + i);
                    branches.add(branch);
                    recipe(i + 1, branch, List.of(key("raw/" + i)));
                    stock.put(key("raw/" + i), scenario.amount);
                }
                if (scenario.shape.equals("wide-unbounded")) {
                    recipe(0, target, branches);
                } else {
                    // Fixed five-step paths, bounded input arity, variable graph breadth.
                    List<AEKey> previous = branches;
                    int recipeId = scenario.size + 1;
                    for (int layer = 0; layer < 4; layer++) {
                        var next = new ArrayList<AEKey>();
                        for (int start = 0; start < previous.size(); start += 18) {
                            var output = layer == 3 ? target : key("merge/" + layer + "/" + start / 18);
                            recipe(recipeId++, output, List.copyOf(previous.subList(start, Math.min(previous.size(), start + 18))));
                            next.add(output);
                        }
                        previous = next;
                    }
                    if (previous.size() != 1) throw new IllegalArgumentException("Width exceeds fixed-depth fixture capacity");
                }
            }
            initialStock = Map.copyOf(stock);
            var crafting = proxy(ICraftingService.class, (method, args) -> switch (method) {
                case "getCraftables" -> {
                    if (fault.equals("internal")) throw new IllegalStateException("step1-injected-capture-fault");
                    if (fault.equals("budget")) Thread.sleep(3100);
                    yield new LinkedHashSet<>(patterns.keySet());
                }
                case "getCraftingFor" -> patterns.getOrDefault(args[0], List.of());
                default -> throw new AssertionError("Unexpected crafting call: " + method);
            });
            var storage = (MEStorage) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {MEStorage.class, BigMEStorage.class}, (instance, method, args) -> {
                        if (method.getName().equals("snapshotBig")) return new LinkedHashMap<>(stock);
                        throw new AssertionError("Planning must only snapshot, never transfer stock: " + method);
                    });
            var service = proxy(IStorageService.class, (method, args) -> {
                if (method.equals("getInventory")) return storage;
                throw new AssertionError("Unexpected storage call: " + method);
            });
            grid = proxy(IGrid.class, (method, args) -> switch (method) {
                case "getCraftingService" -> crafting;
                case "getStorageService" -> service;
                case "getActiveMachines" -> Set.of();
                default -> throw new AssertionError("Unexpected grid call: " + method);
            });
        }

        private AEKey key(String id) { return new ProbeKey(id, workerKeyAccesses); }

        private void recipe(int id, AEKey output, List<AEKey> inputs) {
            var definition = new ItemStack(Items.PAPER);
            definition.getOrCreateTag().putInt("step1_recipe", id);
            var pattern = new IPatternDetails() {
                public AEItemKey getDefinition() { return AEItemKey.of(definition); }
                public GenericStack[] getOutputs() { return new GenericStack[] {new GenericStack(output, 1)}; }
                public IInput[] getInputs() {
                    return inputs.stream().map(key -> new IInput() {
                        public GenericStack[] getPossibleInputs() { return new GenericStack[] {new GenericStack(key, 1)}; }
                        public long getMultiplier() { return 1; }
                        public boolean isValid(AEKey candidate, Level level) { return key.equals(candidate); }
                        public AEKey getRemainingKey(AEKey candidate) { return null; }
                    }).toArray(IInput[]::new);
                }
            };
            patterns.computeIfAbsent(output, ignored -> new ArrayList<>()).add(pattern);
        }
    }

    private interface Call { Object invoke(String method, Object[] args) throws Throwable; }

    private static <T> T proxy(Class<T> type, Call call) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (instance, method, args) -> switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(instance);
                    case "equals" -> instance == args[0];
                    case "toString" -> type.getSimpleName();
                    default -> call.invoke(method.getName(), args);
                }));
    }

    /** Synthetic distinct primary IDs avoid conflating graph growth with fuzzy variant expansion. */
    private static final class ProbeKey extends AEKey {
        private static final AEKeyType TYPE = new AEKeyType(new ResourceLocation("step1", "key"),
                ProbeKey.class, Component.literal("Step 1 diagnostic key")) {
            public AEKey loadKeyFromTag(CompoundTag tag) { throw new UnsupportedOperationException(); }
            public AEKey readFromPacket(FriendlyByteBuf input) { throw new UnsupportedOperationException(); }
        };
        private final String id;
        private final AtomicInteger accesses;
        ProbeKey(String id, AtomicInteger accesses) { this.id = id; this.accesses = accesses; }
        public AEKeyType getType() { return TYPE; }
        public AEKey dropSecondary() { return this; }
        public CompoundTag toTag() { throw new UnsupportedOperationException(); }
        public Object getPrimaryKey() { return id; }
        public ResourceLocation getId() { return new ResourceLocation("step1", id); }
        public void writeToPacket(FriendlyByteBuf data) { throw new UnsupportedOperationException(); }
        protected Component computeDisplayName() { return Component.literal(id); }
        public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) { throw new UnsupportedOperationException(); }
        public boolean equals(Object other) { return other instanceof ProbeKey key && id.equals(key.id); }
        public int hashCode() {
            if (Thread.currentThread().getName().equals("ae2lt-exact-planner")) accesses.incrementAndGet();
            return id.hashCode();
        }
        public String toString() { return getId().toString(); }
    }
}
