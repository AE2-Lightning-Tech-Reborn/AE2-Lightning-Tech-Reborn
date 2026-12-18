package com.moakiee.ae2lt.crafting.big;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import com.google.gson.*;
import com.moakiee.thunderbolt.api.storage.BigMEStorage;
import com.moakiee.thunderbolt.core.crafting.big.BigCraftingPlanner;
import java.io.*;
import java.lang.reflect.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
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

/** Opt-in diagnostic baseline, not a planner fix. Real AE2LT capture/preview/backend, proxy grid/storage.
 * The exact backend is invoked explicitly; native menu routing and transformed mixins need game tests.
 */
class PlanningStabilityBaselineTest {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path EVIDENCE = Path.of(System.getProperty(
            "ae2lt.planningEvidence", "build/planning-stability-step1/evidence"));

    @BeforeAll
    static void bootstrap() throws IOException {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), null);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Files.createDirectories(EVIDENCE);
        var environment = new LinkedHashMap<String, Object>();
        environment.put("java", System.getProperty("java.runtime.version"));
        environment.put("javaVendor", System.getProperty("java.vendor"));
        environment.put("maxHeapBytes", Runtime.getRuntime().maxMemory());
        environment.put("availableProcessors", Runtime.getRuntime().availableProcessors());
        environment.put("execution", "JUnit; untransformed Minecraft classes; no game server or GUI");
        environment.put("core", "6fd69676aa815c6873b76d8b6a486dfaef7da1db");
        write("environment", environment);
    }

    record Scenario(String id, String shape, int size, BigInteger amount, int repetition) {
        @Override public String toString() { return id + "-repeat" + repetition; }
    }

    static Stream<Scenario> scenarios() throws IOException {
        JsonObject spec;
        try (var in = Objects.requireNonNull(PlanningStabilityBaselineTest.class
                .getResourceAsStream("/planning-stability-step1/scenarios.json"));
                var reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            spec = JsonParser.parseReader(reader).getAsJsonObject();
        }
        var cases = new ArrayList<Scenario>();
        for (int repeat = 0; repeat < 2; repeat++) {
            for (var amount : spec.getAsJsonObject("quantity").getAsJsonArray("amounts"))
                cases.add(new Scenario("quantity-" + amount.getAsString(), "chain", 1,
                        new BigInteger(amount.getAsString()), repeat));
            for (var depth : spec.getAsJsonObject("depth").getAsJsonArray("depths"))
                cases.add(new Scenario("depth-" + depth.getAsInt(), "chain", depth.getAsInt(), BigInteger.ONE, repeat));
            for (var width : spec.getAsJsonObject("width").getAsJsonArray("widths"))
                cases.add(new Scenario("width-" + width.getAsInt(), "wide", width.getAsInt(), BigInteger.ONE, repeat));
            for (var width : spec.getAsJsonObject("adversarial").getAsJsonArray("widths"))
                cases.add(new Scenario("adversarial-fanin-" + width.getAsInt(), "wide-unbounded",
                        width.getAsInt(), BigInteger.ONE, repeat));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void scaleAxesRemainExecutableAndReadOnly(Scenario scenario) throws Exception {
        var fixture = new Fixture(scenario);
        var row = new LinkedHashMap<String, Object>();
        row.put("scenario", Map.of("id", scenario.id, "shape", scenario.shape, "size", scenario.size,
                "amount", scenario.amount.toString(), "repetition", scenario.repetition));
        row.put("route", "explicit TianshuExactCraftingBackend / BigCraftingService.preview; gateway not invoked");
        row.put("productionDeadlineSeconds", 3);
        row.put("apiOnlyAdversarial", scenario.shape.equals("wide-unbounded"));
        row.put("recipes", fixture.patterns.size());
        row.put("craftableKeys", fixture.patterns.size());
        row.put("stockKeys", fixture.stock.size());
        var start = System.nanoTime();
        BigCraftingPlanner.Result<AEKey> raw = null;
        Throwable failure = null;
        long returned = start;
        boolean futureReturned = false;
        try {
            var future = BigCraftingService.preview(fixture.grid, null, fixture.target, scenario.amount, null);
            returned = System.nanoTime();
            futureReturned = true;
            // Harness watchdog only. The production context still has its original 3-second deadline.
            raw = future.get(10, TimeUnit.SECONDS);
        } catch (Throwable error) {
            failure = error;
            row.put("rawFailure", stack(error));
        }
        row.put("previewFutureReturned", futureReturned);
        row.put("previewCallMs", futureReturned ? (returned - start) / 1e6 : null);
        row.put("previewTotalMs", (System.nanoTime() - start) / 1e6);
        if (raw != null) {
            row.put("verified", raw.verified());
            row.put("executable", raw.executable());
            row.put("missing", quantities(raw.missing()));
            row.put("programDelta", raw.program() == null ? null : quantities(raw.program().delta()));
        }
        // A separate fresh request observes the public failure adapter, preserving the raw run above.
        write("matrix-" + scenario, row); // Retain raw evidence even if the adapter itself throws.
        var adapterStart = System.nanoTime();
        BigCraftingPlan adapted = null;
        Throwable adapterFailure = null;
        try {
            adapted = (BigCraftingPlan) TianshuExactCraftingBackend.INSTANCE
                    .plan(fixture.grid, null, fixture.target, scenario.amount, null).get(10, TimeUnit.SECONDS);
            row.put("presentationKey", errorKey(adapted));
            row.put("simulation", adapted.simulation());
        } catch (Throwable error) {
            adapterFailure = error;
            row.put("adapterFailure", stack(error));
        }
        row.put("adaptedTotalMs", (System.nanoTime() - adapterStart) / 1e6);
        row.put("stockUnchanged", fixture.stock.equals(fixture.initialStock));
        row.put("workerKeyAccesses", fixture.workerKeyAccesses.get());
        write("matrix-" + scenario, row);
        assertEquals(fixture.initialStock, fixture.stock, "Planning must leave backing stock unchanged");
        assertNull(failure, "Fixed feasible graph failed; see the saved raw failure");
        assertNull(adapterFailure, "Public adapter failed; see the saved raw failure");
        assertNotNull(raw);
        assertTrue(raw.verified(), "Feasible graph must be certified");
        assertTrue(raw.executable(), "Feasible graph must be executable");
        assertTrue(raw.missing().isEmpty());
        assertEquals(scenario.amount, raw.program().delta().get(fixture.target), "No numeric projection in planning");
        assertEquals(fixture.initialStock, raw.program().required());
        assertFalse(adapted.simulation());
    }

    @Test
    void preserveRawBudgetInterruptionAndInternalErrorEvidence() throws Exception {
        var rows = new ArrayList<Map<String, Object>>();
        for (var mode : List.of("budget", "interrupted", "internal")) {
            var fixture = small();
            fixture.fault = mode;
            var row = new LinkedHashMap<String, Object>();
            row.put("mode", mode);
            row.put("injection", mode.equals("budget") ? "getCraftables delays 3100ms before checkpoint" : mode);
            var start = System.nanoTime();
            try {
                if (mode.equals("interrupted")) Thread.currentThread().interrupt();
                var future = BigCraftingService.preview(fixture.grid, null, fixture.target, BigInteger.ONE, null);
                future.get(10, TimeUnit.SECONDS);
                fail("The diagnostic control must reach its injected failure");
            } catch (RuntimeException | ExecutionException error) {
                row.put("rawFailure", stack(error));
                row.put("rawType", error.getClass().getName());
                assertTrue(mode.equals("internal") ? error instanceof IllegalStateException
                        : error instanceof CancellationException);
            } finally {
                Thread.interrupted();
            }
            row.put("rawTotalMs", (System.nanoTime() - start) / 1e6);
            BigCraftingPlan adapted;
            try {
                if (mode.equals("interrupted")) Thread.currentThread().interrupt();
                adapted = (BigCraftingPlan) TianshuExactCraftingBackend.INSTANCE
                        .plan(fixture.grid, null, fixture.target, BigInteger.ONE, null).get(10, TimeUnit.SECONDS);
            } finally {
                Thread.interrupted();
            }
            row.put("presentationKey", errorKey(adapted));
            row.put("publicFutureCompletedNormally", true);
            row.put("simulation", adapted.simulation());
            // Baseline characterization, not the desired future failure contract.
            assertEquals("gui.ae2lt.crafting_report.planning_failed", errorKey(adapted));
            assertTrue(adapted.simulation());
            var recovery = small();
            var result = BigCraftingService.preview(recovery.grid, null, recovery.target, BigInteger.ONE, null)
                    .get(10, TimeUnit.SECONDS);
            row.put("recoveryExecutable", result.executable());
            assertTrue(result.executable());
            assertEquals(fixture.initialStock, fixture.stock);
            rows.add(row);
            write("failure-controls", rows);
        }
    }

    @Test
    void cancellationOfDependentFutureLeavesQueuedSourceWorkInBaseline() throws Exception {
        var field = BigCraftingService.class.getDeclaredField("PLANNERS");
        field.setAccessible(true);
        var executor = (ThreadPoolExecutor) field.get(null);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var blocker = executor.submit(() -> {
            entered.countDown();
            try { if (!release.await(10, TimeUnit.SECONDS)) throw new AssertionError("Unreleased test blocker"); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        var fixture = small();
        var row = new LinkedHashMap<String, Object>();
        try {
            var future = TianshuExactCraftingBackend.INSTANCE
                    .plan(fixture.grid, null, fixture.target, BigInteger.ONE, null);
            row.put("queuedBeforeCancel", executor.getQueue().size());
            row.put("cancelAccepted", future.cancel(true));
            row.put("cancelledHandle", future.isCancelled());
            row.put("queuedAfterCancel", executor.getQueue().size());
            assertThrows(CancellationException.class, future::get);
            release.countDown();
            blocker.get(5, TimeUnit.SECONDS);
            executor.submit(() -> {}).get(5, TimeUnit.SECONDS); // FIFO barrier behind the source task.
            row.put("sourceWorkerKeyAccessesAfterCancel", fixture.workerKeyAccesses.get());
            row.put("stockUnchanged", fixture.stock.equals(fixture.initialStock));
            row.put("interpretation", "Cancelled handle still leaves queued source work runnable; not a game-menu cancellation test");
            var recovery = small();
            row.put("recoveryExecutable", BigCraftingService.preview(recovery.grid, null, recovery.target,
                    BigInteger.ONE, null).get(10, TimeUnit.SECONDS).executable());
            write("cancel-control", row);
            assertEquals(Boolean.TRUE, row.get("cancelAccepted"));
            assertTrue(fixture.workerKeyAccesses.get() > 0, "Baseline cancellation evidence must actually observe source work");
            assertEquals(fixture.initialStock, fixture.stock);
            assertEquals(Boolean.TRUE, row.get("recoveryExecutable"));
        } finally {
            release.countDown();
        }
    }

    @Test
    void missingStockIsASeparateKnownInfeasibleControl() throws Exception {
        var fixture = small();
        fixture.stock.clear();
        var result = BigCraftingService.preview(fixture.grid, null, fixture.target, BigInteger.ONE, null)
                .get(10, TimeUnit.SECONDS);
        var adapted = new BigCraftingPlan(fixture.target, BigInteger.ONE, result, "");
        write("missing-control", Map.of("verified", result.verified(), "executable", result.executable(),
                "missing", quantities(result.missing()), "presentationKey", errorKey(adapted),
                "simulation", adapted.simulation(), "stockUnchanged", fixture.stock.isEmpty()));
        assertFalse(result.executable());
        assertFalse(result.missing().isEmpty());
        assertTrue(fixture.stock.isEmpty());
    }

    private static Fixture small() { return new Fixture(new Scenario("control", "chain", 1, BigInteger.ONE, 0)); }

    private static String errorKey(BigCraftingPlan plan) {
        var contents = plan.planningError().getContents();
        return contents instanceof TranslatableContents translation ? translation.getKey() : plan.planningError().getString();
    }

    private static Map<String, String> quantities(Map<AEKey, BigInteger> amounts) {
        var result = new TreeMap<String, String>();
        amounts.forEach((key, amount) -> result.put(key.getId().toString(), amount.toString()));
        return result;
    }

    private static String stack(Throwable error) {
        var text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        return text.toString();
    }

    private static void write(String name, Object data) throws IOException {
        Files.createDirectories(EVIDENCE);
        Files.writeString(EVIDENCE.resolve(name + ".json"), JSON.toJson(data) + "\n", StandardCharsets.UTF_8);
    }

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
