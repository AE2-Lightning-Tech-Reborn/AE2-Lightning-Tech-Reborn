package com.moakiee.ae2lt.logic.tianshu.loop;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.IPatternDetailsDecoder;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingPlan;
import appeng.crafting.inv.NetworkCraftingSimulationState;
import com.moakiee.ae2lt.crafting.report.AutoLoopSummary;
import com.moakiee.ae2lt.crafting.report.CraftingReportDiagnostics;
import com.moakiee.ae2lt.crafting.report.MissingSeedSync;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopDiagnostics;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.thunderbolt.api.crafting.PlanningAttemptContext;
import com.moakiee.thunderbolt.api.crafting.PlanningDiagnosticSnapshot;
import com.moakiee.thunderbolt.api.crafting.PlanningRequest;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;
import com.moakiee.thunderbolt.core.crafting.planner.CraftGraph;
import com.moakiee.thunderbolt.core.crafting.planner.CraftInput;
import com.moakiee.thunderbolt.core.crafting.planner.CraftPattern;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.V2LoopFallback;
import io.netty.buffer.Unpooled;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AutoLoopEdgeCasesTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    private ClosedLoopAdaptiveSeedPatternTest.Fixture fixture;
    private IPatternDetailsDecoder decoder;
    private Map<AEKey, List<IPatternDetails>> catalog;
    private final PlanningAttemptContext context = new PlanningAttemptContext() {
        public long deadlineNanos() { return Long.MAX_VALUE; }
        public void checkpoint() {}
        public void report(PlanningDiagnosticSnapshot snapshot) {}
    };

    @BeforeEach
    void setup() throws Exception {
        fixture = ClosedLoopAdaptiveSeedPatternTest.fixture(64);
        catalog = Map.of();
        decoder = new IPatternDetailsDecoder() {
            public boolean isEncodedPattern(ItemStack stack) {
                return catalog.values().stream().flatMap(List::stream)
                        .anyMatch(pattern -> stack.is(pattern.getDefinition().getItem()));
            }
            public IPatternDetails decodePattern(AEItemKey key, Level level) {
                return catalog.values().stream().flatMap(List::stream)
                        .filter(pattern -> key.equals(pattern.getDefinition()))
                        .findFirst().orElse(null);
            }
        };
        PatternDetailsHelper.registerDecoder(decoder);
    }

    @AfterEach
    void restore() throws Exception {
        var field = PatternDetailsHelper.class.getDeclaredField("DECODERS");
        field.setAccessible(true);
        ((List<?>) field.get(null)).remove(decoder);
    }

    private PlanningRequest request(KeyCounter stocks, AEKey target, long amount, CalculationStrategy strategy) {
        var storage = (IStorageService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {IStorageService.class}, (proxy, method, args) -> stocks);
        var service = (ICraftingService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {ICraftingService.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getCraftingFor" -> catalog.getOrDefault(args[0], List.of());
                    case "getCraftables" -> catalog.keySet();
                    case "canEmitFor" -> false;
                    case "getFuzzyCraftable" -> null;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return new PlanningRequest(fixture.level(), service, new NetworkCraftingSimulationState(storage, null),
                target, amount, strategy, null);
    }

    private V2LoopFallback fallback(AutoLoopPlanning.Host... hosts) {
        return AutoLoopPlanning.fallback(fixture.level(), List.of(hosts),
                (ClosedLoopPatternItem) fixture.macro().getDefinition().getItem(), AutoLoopPlanning.MAX_LOOKUPS);
    }

    private static AutoLoopPlanning.Host smartHost(Map<AEKey, Long> privateSeeds) {
        return new AutoLoopPlanning.Host(UUID.randomUUID(), new AutoLoopSettings(true, 64, true), privateSeeds);
    }

    private static IPatternDetails pattern(Item def, List<GenericStack> outputs, GenericStack... inputs) {
        return new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return AEItemKey.of(def); }
            @Override public List<GenericStack> getOutputs() { return outputs; }
            @Override public IInput[] getInputs() {
                return Arrays.stream(inputs).map(input -> new IInput() {
                    public GenericStack[] getPossibleInputs() { return new GenericStack[] { input }; }
                    public long getMultiplier() { return 1; }
                    public boolean isValid(AEKey key, Level level) { return input.what().equals(key); }
                    public AEKey getRemainingKey(AEKey key) { return null; }
                }).toArray(IInput[]::new);
            }
        };
    }

    private static IPatternDetails singleOut(Item def, AEKey out, long count, GenericStack... inputs) {
        return pattern(def, List.of(new GenericStack(out, count)), inputs);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "AE2LT_LOOP_BENCHMARK", matches = "true")
    void benchmarkLoopDiscovery() {
        var allocations = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        allocations.setThreadAllocatedMemoryEnabled(true);
        for (int size : new int[] {32, 1000, 10000}) {
            for (int loops : new int[] {1, 8}) {
                measureDiscovery(size, loops, false, allocations);
                if (size == 10000) measureDiscovery(size, loops, true, allocations);
            }
        }
    }

    private void measureDiscovery(int size, int loops, boolean chain, com.sun.management.ThreadMXBean allocations) {
        var items = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.EMERALD, Items.DIAMOND,
                Items.BLAZE_POWDER, Items.MAGMA_CREAM, Items.QUARTZ, Items.AMETHYST_SHARD,
                Items.FLINT, Items.FEATHER, Items.CLAY_BALL, Items.STICK,
                Items.GLOWSTONE_DUST, Items.SLIME_BALL, Items.COPPER_INGOT, Items.LAPIS_LAZULI);
        var target = AEItemKey.of(Items.NETHER_STAR);
        AEKey bridge = AEItemKey.of(Items.BRICK);
        var builder = CraftGraph.<AEKey>builder();
        var inputs = new ArrayList<CraftInput<AEKey>>();
        var missing = new KeyCounter();
        catalog = new HashMap<>();
        for (int index = 0; index < loops; index++) {
            var seed = AEItemKey.of(items.get(index * 2));
            var mid = AEItemKey.of(items.get(index * 2 + 1));
            var forward = singleOut(mid.getItem(), mid, 2, new GenericStack(seed, 1));
            var reverse = singleOut(seed.getItem(), seed, 3, new GenericStack(mid, 2));
            catalog.put(mid, List.of(forward));
            catalog.put(seed, List.of(reverse));
            builder.pattern(new CraftPattern<>(mid, 2, List.of(CraftInput.of(seed, 1)), forward));
            builder.pattern(new CraftPattern<>(seed, 3, List.of(CraftInput.of(mid, 2)), reverse));
            inputs.add(CraftInput.of(seed, 1));
            missing.add(seed, 1);
        }
        inputs.add(CraftInput.of(bridge, 1));
        builder.pattern(target, 1, inputs);
        var fuel = AEItemKey.of(Items.COAL);
        for (int index = 0; index < size - 2 * loops - 1; index++) {
            var variant = new ItemStack(Items.PAPER);
            variant.set(DataComponents.CUSTOM_NAME, Component.literal("input-" + index));
            var next = AEItemKey.of(variant);
            builder.pattern(bridge, 1, List.of(CraftInput.of(next, 1), CraftInput.of(fuel, 1)));
            if (chain) bridge = next;
        }
        var graph = builder.build();
        var preview = new CraftingPlan(new GenericStack(target, 100), 100, true, false,
                new KeyCounter(), new KeyCounter(), missing, Map.of());
        var discovery = fallback(smartHost(Map.of()));
        int batch = size == 32 ? 20 : size == 1000 ? 6 : 2;
        var times = new long[31];
        var bytes = new long[times.length];
        for (int sample = -20; sample < times.length; sample++) {
            long before = allocations.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            for (int iteration = 0; iteration < batch; iteration++) {
                var recipes = discovery.discover(graph, preview).getFirst().recipes();
                assertEquals(loops, recipes.size());
                for (var key : missing) assertTrue(recipes.containsKey(key.getKey()));
            }
            if (sample >= 0) {
                times[sample] = (System.nanoTime() - start) / batch;
                bytes[sample] = (allocations.getCurrentThreadAllocatedBytes() - before) / batch;
            }
        }
        Arrays.sort(times);
        Arrays.sort(bytes);
        System.out.printf("loop-discovery routes=%d loops=%d chain=%b medianNs=%d p95Ns=%d bytes=%d%n",
                size, loops, chain, times[15], times[29], bytes[15]);
    }

    @Test
    void onlyFinalShortagesAfterExhaustedSearchShowTheLimit() {
        var seed = AEItemKey.of(Items.GOLD_INGOT);
        catalog = Map.of(seed, List.of(singleOut(Items.PAPER, seed, 3, new GenericStack(seed, 2))));
        var host = smartHost(Map.of());
        for (int limit : new int[] {0, AutoLoopPlanning.MAX_LOOKUPS}) {
            var discovery = AutoLoopPlanning.fallback(fixture.level(), List.of(host),
                    (ClosedLoopPatternItem) fixture.macro().getDefinition().getItem(), limit);
            try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                    request(new KeyCounter(), seed, 100, CalculationStrategy.REPORT_MISSING_ITEMS), discovery, context)) {
                var preview = session.attempt(100, false, context).simulationFallback();
                assertNotNull(preview);
                assertFalse(CraftingReportDiagnostics.reachedLoopSearchLimit(preview));
                var result = LoopCraftingPlan.wrapIfNeeded(session.finish(preview, context));
                assertEquals(limit == 0, CraftingReportDiagnostics.reachedLoopSearchLimit(result));
            }
        }
    }

    @Test
    void skippedCycleMemberCanBecomeAnExternalRootExactlyOnce() {
        var key = AEItemKey.of(Items.IRON_INGOT);
        var roots = new AutoLoopPlanning.SearchRoots(Set.of(key));
        roots.cover(key);
        assertNull(roots.next());
        roots.require(key);
        roots.cover(key);
        roots.require(key);
        assertEquals(key, roots.next());
        roots.follow(key);
        roots.require(key);
        assertNull(roots.next());
    }

    @Test
    void exactFiringCanSupplyAnOtherwiseUnlistedDiscoveryRoot() {
        var cut = AEItemKey.of(Items.QUARTZ);
        var seed = AEItemKey.of(Items.GOLD_INGOT);
        var recipe = singleOut(Items.PAPER, seed, 2, new GenericStack(seed, 1));
        catalog = Map.of(seed, List.of(recipe));
        var graph = CraftGraph.<AEKey>builder()
                .pattern(cut, 1, List.of(CraftInput.of(AEItemKey.of(Items.COAL), 1)))
                .pattern(new CraftPattern<>(seed, 2, List.of(CraftInput.of(seed, 1)), recipe)).build();
        var missing = new KeyCounter();
        missing.add(cut, 1);
        var preview = new CraftingPlan(new GenericStack(cut, Long.MAX_VALUE), Long.MAX_VALUE, true, false,
                new KeyCounter(), new KeyCounter(), missing, Map.of());
        var discovery = fallback(smartHost(Map.of()));
        assertTrue(discovery.discover(graph, preview).isEmpty());
        ExactPlanReports.attachFirings(preview, Map.of(recipe, BigInteger.TEN));
        assertTrue(discovery.discover(graph, preview).getFirst().recipes().containsKey(seed));
    }

    @Test
    void cpuCapacityBreaksHostTiesForFullOrdersAndCraftLessProbes() {
        var seed = AEItemKey.of(Items.GOLD_INGOT);
        catalog = Map.of(seed, List.of(singleOut(Items.PAPER, seed, 3, new GenericStack(seed, 2))));
        var first = smartHost(Map.of(seed, 2L));
        var second = smartHost(Map.of(seed, 2L));
        var constrained = new AutoLoopPlanning.Host(first.id(), first.settings(), first.seeds(), 1L);
        for (var strategy : List.of(CalculationStrategy.REPORT_MISSING_ITEMS, CalculationStrategy.CRAFT_LESS)) {
            try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                    request(new KeyCounter(), seed, 100, strategy), fallback(constrained, second), context)) {
                for (long amount : new long[] {100, 50}) {
                    var plan = session.attempt(amount, false, context).plan();
                    assertTrue(plan.bytes() > constrained.availableBytes());
                    var loop = (Ae2ClosedLoopPatternDetails) plan.patternTimes().keySet().iterator().next();
                    assertTrue(loop.ownedBy(second.id()));
                }
            }
        }
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(new KeyCounter(), seed, 100, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(constrained), context)) {
            var plan = session.attempt(100, false, context).plan();
            assertTrue(plan.missingItems().isEmpty());
            assertTrue(plan.bytes() > constrained.availableBytes());
            var exactFit = new AutoLoopPlanning.Host(first.id(), first.settings(), first.seeds(), plan.bytes());
            try (var fits = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                    request(new KeyCounter(), seed, 100, CalculationStrategy.REPORT_MISSING_ITEMS),
                    fallback(exactFit, second), context)) {
                var selected = fits.attempt(100, false, context).plan().patternTimes().keySet().iterator().next();
                assertTrue(((Ae2ClosedLoopPatternDetails) selected).ownedBy(first.id()));
            }
        }
    }

    @Test
    void mixedReportOffersEncodingOnlyForUnresolvedLoop() {
        var seed = AEItemKey.of(Items.GOLD_INGOT);
        var other = AEItemKey.of(Items.IRON_INGOT);
        catalog = Map.of(seed, List.of(singleOut(Items.PAPER, seed, 3, new GenericStack(seed, 2))),
                other, List.of(singleOut(Items.BOOK, other, 2, new GenericStack(other, 1))));
        var request = request(new KeyCounter(), seed, 100, CalculationStrategy.REPORT_MISSING_ITEMS);
        var storage = (IStorageService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {IStorageService.class}, (proxy, method, args) -> new KeyCounter());
        var grid = (IGrid) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IGrid.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getCraftingService" -> request.craftingService();
                    case "getStorageService" -> storage;
                    case "getMachineClasses", "getActiveMachines" -> Set.of();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request, fallback(smartHost(Map.of())), context)) {
            var preview = session.attempt(100, false, context).simulationFallback();
            assertTrue(MissingSeedSync.diagnose(preview).contains(seed));
            preview.missingItems().add(other, 1);
            var diagnosis = UnencodedLoopDiagnostics.diagnose(grid, fixture.level(), preview);
            assertNull(diagnosis.sync().find(seed));
            var entry = diagnosis.sync().find(other);
            assertNotNull(entry);
            assertNotNull(diagnosis.resolve(other, entry.revision(), 0));
        }
    }

    @Test
    void chainedLoopsWhereLoopAFeedsLoopBFuel() {
        checkChainedLoops(0, false);
    }

    @Test
    void followsOrdinaryRecipesBetweenLoopsWithNetworkOrPrivateSeeds() {
        for (int steps : new int[] {1, 2}) {
            checkChainedLoops(steps, false);
            checkChainedLoops(steps, true);
        }
    }

    private void checkChainedLoops(int steps, boolean privateSeeds) {
        var seedA = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var midA = AEItemKey.of(Items.EMERALD);
        var fuelA = AEItemKey.of(Items.COAL);

        var seedB = AEItemKey.of(Items.BLAZE_POWDER);
        var midB = AEItemKey.of(Items.MAGMA_CREAM);

        // Loop A: 1 seedA + 1 fuelA -> 2 midA; 2 midA -> 3 seedA (net +2 seedA per cycle, cost 1 fuelA)
        var plate = AEItemKey.of(Items.DIAMOND);
        var gear = AEItemKey.of(Items.QUARTZ);
        AEKey fuelB = steps == 0 ? seedA : steps == 1 ? plate : gear;
        catalog = new HashMap<>();
        catalog.put(midA, List.of(singleOut(Items.PAPER, midA, 2, new GenericStack(seedA, 1), new GenericStack(fuelA, 1))));
        catalog.put(seedA, List.of(singleOut(Items.BOOK, seedA, 3, new GenericStack(midA, 2))));
        if (steps > 0) catalog.put(plate, List.of(singleOut(Items.BRICK, plate, 1, new GenericStack(seedA, 1))));
        if (steps > 1) catalog.put(gear, List.of(singleOut(Items.STICK, gear, 1, new GenericStack(plate, 1))));
        catalog.put(midB, List.of(singleOut(Items.FEATHER, midB, 2, new GenericStack(seedB, 1), new GenericStack(fuelB, 1))));
        catalog.put(seedB, List.of(singleOut(Items.FLINT, seedB, 3, new GenericStack(midB, 2))));

        var stock = new KeyCounter();
        if (!privateSeeds) {
            stock.add(seedA, 1);
            stock.add(seedB, 1);
        }
        stock.add(fuelA, 10);

        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, seedB, 20, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(privateSeeds ? Map.of(seedA, 1L, seedB, 1L) : Map.of())), context)) {
            var attempt = session.attempt(20, false, context);
            assertNotNull(attempt.plan(), () -> "chained loops failed: " + attempt.simulationFallback());
            var plan = attempt.plan();
            var summary = AutoLoopSummary.of(plan);
            assertEquals(2, summary.loops().size(), () -> "loops=" + summary.loops());
            assertEquals(10, summary.find(seedB).cycles());
            assertEquals(5, summary.find(seedA).cycles());
            assertEquals(5, plan.usedItems().get(fuelA));
        }
    }

    /** Edge case 2: Two independent loops share the exact same startup seed item. */
    @Test
    void twoLoopsSharingSameStartupSeedNeedTwoDistinctSeedSets() {
        var sharedSeed = AEItemKey.of(Items.AMETHYST_SHARD);
        var fuelA = AEItemKey.of(Items.GOLD_INGOT);
        var fuelB = AEItemKey.of(Items.IRON_INGOT);
        var outA = AEItemKey.of(Items.EMERALD);
        var outB = AEItemKey.of(Items.DIAMOND);
        var combo = AEItemKey.of(Items.NETHER_STAR);

        // Loop A: 1 sharedSeed + 1 fuelA -> 2 outA; 1 outA -> 1 sharedSeed (net 1 outA, seed 1 sharedSeed)
        // Loop B: 1 sharedSeed + 1 fuelB -> 2 outB; 1 outB -> 1 sharedSeed (net 1 outB, seed 1 sharedSeed)
        catalog = Map.of(
                outA, List.of(singleOut(Items.PAPER, outA, 2, new GenericStack(sharedSeed, 1), new GenericStack(fuelA, 1))),
                outB, List.of(singleOut(Items.BOOK, outB, 2, new GenericStack(sharedSeed, 1), new GenericStack(fuelB, 1))),
                sharedSeed, List.of(
                        singleOut(Items.STICK, sharedSeed, 1, new GenericStack(outA, 1)),
                        singleOut(Items.LEATHER, sharedSeed, 1, new GenericStack(outB, 1))),
                combo, List.of(singleOut(Items.BRICK, combo, 1, new GenericStack(outA, 2), new GenericStack(outB, 2))));

        // With 2 shared seeds: must succeed cleanly (note: V2 may consume spare sharedSeed or cross-recycle to save fuel)
        var stock2 = new KeyCounter();
        stock2.add(sharedSeed, 2);
        stock2.add(fuelA, 10);
        stock2.add(fuelB, 10);
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock2, combo, 3, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = session.attempt(3, false, context);
            assertNotNull(attempt.plan(), () -> "2 shared seeds failed: " + attempt.simulationFallback());
            // Each outA needs >= 0.5 fuelA (3 fuelA for 6 outA), each outB needs >= 0.5 fuelB,
            // and 12 total outputs minus at most 2 consumed seeds requires >= 10 total fuel.
            assertTrue(attempt.plan().usedItems().get(fuelA) >= 3);
            assertTrue(attempt.plan().usedItems().get(fuelB) >= 3);
            assertTrue(attempt.plan().usedItems().get(fuelA) + attempt.plan().usedItems().get(fuelB) >= 10);
        }

        // With only 1 shared seed: if both loops run concurrently with independent seedGroupIds,
        // either one loop bootstraps the second seed (costing +1 extra fuel) OR it reports 1 missing seed;
        // it must NEVER pretend 1 seed can simultaneously fund two independent groups without bootstrapping.
        var stock1 = new KeyCounter();
        stock1.add(sharedSeed, 1);
        stock1.add(fuelA, 10);
        stock1.add(fuelB, 10);
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock1, combo, 3, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = session.attempt(3, false, context);
            if (attempt.plan() != null) {
                assertEquals(1, attempt.plan().usedItems().get(sharedSeed));
                // Must have bootstrapped at least 1 extra seed to satisfy both seed groups
                long totalFuel = attempt.plan().usedItems().get(fuelA) + attempt.plan().usedItems().get(fuelB);
                assertTrue(totalFuel >= 12, "totalFuel=" + totalFuel);
            } else {
                assertNotNull(attempt.simulationFallback());
                assertTrue(attempt.simulationFallback().missingItems().get(sharedSeed) > 0);
            }
        }
    }

    /** Edge case 3: Two loops compete for the same external fuel under tight stock & CRAFT_LESS. */
    @Test
    void twoLoopsCompetingForSharedFuelRespectExactCapAndCraftLess() {
        var seedA = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var midA = AEItemKey.of(Items.EMERALD);
        var seedB = AEItemKey.of(Items.BLAZE_POWDER);
        var midB = AEItemKey.of(Items.MAGMA_CREAM);
        var sharedFuel = AEItemKey.of(Items.GOLD_INGOT);
        var combo = AEItemKey.of(Items.NETHER_STAR);

        // Loop A: net +2 seedA, cost 1 gold; Loop B: net +2 seedB, cost 1 gold
        // combo: 2 seedA + 2 seedB -> 1 combo (2 gold per combo)
        catalog = Map.of(
                midA, List.of(singleOut(Items.PAPER, midA, 2, new GenericStack(seedA, 1), new GenericStack(sharedFuel, 1))),
                seedA, List.of(singleOut(Items.BOOK, seedA, 3, new GenericStack(midA, 2))),
                midB, List.of(singleOut(Items.FEATHER, midB, 2, new GenericStack(seedB, 1), new GenericStack(sharedFuel, 1))),
                seedB, List.of(singleOut(Items.FLINT, seedB, 3, new GenericStack(midB, 2))),
                combo, List.of(singleOut(Items.BRICK, combo, 1, new GenericStack(seedA, 2), new GenericStack(seedB, 2))));

        var stock = new KeyCounter();
        stock.add(seedA, 1);
        stock.add(seedB, 1);
        stock.add(sharedFuel, 10);

        // 5 combo = 10 gold (exact cap): succeeds
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, combo, 5, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var plan = s.attempt(5, false, context).plan();
            assertNotNull(plan);
            assertEquals(10, plan.usedItems().get(sharedFuel));
        }

        // 6 combo = 12 gold: fails with exact 2 missing gold and 0 missing intermediates
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, combo, 6, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(6, false, context);
            assertNull(attempt.plan());
            var preview = attempt.simulationFallback();
            assertNotNull(preview);
            assertEquals(2, preview.missingItems().get(sharedFuel));
            assertEquals(0, preview.missingItems().get(midA));
            assertEquals(0, preview.missingItems().get(midB));
            assertEquals(2, AutoLoopSummary.of(preview).loops().size());
        }

        // CRAFT_LESS for 20 combo: binary search must find exact max craftable = 5
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, combo, 20, CalculationStrategy.CRAFT_LESS),
                fallback(smartHost(Map.of())), context)) {
            assertNull(s.attempt(20, false, context).plan());
            long crafted = 0L;
            for (long bit = Long.highestOneBit(20L); bit > 0L; bit /= 2L) {
                long amt = crafted + bit;
                if (amt < 20L && s.attempt(amt, false, context).plan() != null) crafted = amt;
            }
            assertEquals(5L, crafted);
        }
    }

    /** Edge case 4: Existing intermediate stock can be consumed without spending loop fuel. */
    @Test
    void existingIntermediateStockReducesLoopCycles() {
        var seed = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var emerald = AEItemKey.of(Items.EMERALD);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var iron = AEItemKey.of(Items.IRON_INGOT);

        // 1 seed + 1 gold -> 2 emerald; 2 emerald + 1 iron -> 3 seed (net +2 seed, cost 1 gold + 1 iron)
        catalog = Map.of(
                emerald, List.of(singleOut(Items.PAPER, emerald, 2, new GenericStack(seed, 1), new GenericStack(gold, 1))),
                seed, List.of(singleOut(Items.BOOK, seed, 3, new GenericStack(emerald, 2), new GenericStack(iron, 1))));

        // Stock: 1 seed, 2 emerald, 0 gold, 1 iron -> crafting 3 seed needs ONLY raw (2 emerald + 1 iron -> 3 seed)!
        var stock = new KeyCounter();
        stock.add(seed, 1);
        stock.add(emerald, 2);
        stock.add(iron, 1);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, seed, 3, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var plan = s.attempt(3, false, context).plan();
            assertNotNull(plan);
            assertEquals(2, plan.usedItems().get(emerald));
            assertEquals(1, plan.usedItems().get(iron));
            assertEquals(0, plan.usedItems().get(gold));
            assertSame(AutoLoopSummary.NONE, AutoLoopSummary.of(plan));
        }

        // Stock: 1 seed, 2 emerald, 1 gold, 2 iron -> ordering 5 seed: 3 from existing 2 emerald + 2 from 1 loop cycle!
        var stockMix = new KeyCounter();
        stockMix.add(seed, 1);
        stockMix.add(emerald, 2);
        stockMix.add(gold, 1);
        stockMix.add(iron, 2);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stockMix, seed, 5, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(5, false, context);
            assertNotNull(attempt.plan(), () -> "mixed intermediate+loop failed: " + attempt.simulationFallback());
            assertEquals(2, attempt.plan().usedItems().get(emerald));
            assertEquals(1, attempt.plan().usedItems().get(gold));
            assertEquals(2, attempt.plan().usedItems().get(iron));
        }
    }

    /** Edge case 5: Non-target loop output has surplus stock — reserve 1 seed before consuming ordinary stock. */
    @Test
    void surplusLoopOutputInStockReservesStartupSeedForDownstreamOrder() {
        var seed = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var mid = AEItemKey.of(Items.EMERALD);
        var fuel = AEItemKey.of(Items.GOLD_INGOT);
        var star = AEItemKey.of(Items.NETHER_STAR);

        // Loop: net +2 seed, cost 1 fuel; star: 2 seed -> 1 star
        catalog = Map.of(
                mid, List.of(singleOut(Items.PAPER, mid, 2, new GenericStack(seed, 1), new GenericStack(fuel, 1))),
                seed, List.of(singleOut(Items.BOOK, seed, 3, new GenericStack(mid, 2))),
                star, List.of(singleOut(Items.BRICK, star, 1, new GenericStack(seed, 2))));

        // Stock: 10 seed, 0 fuel -> 5 star (10 seed) uses pure ordinary stock without any loop!
        var stock10NoFuel = new KeyCounter();
        stock10NoFuel.add(seed, 10);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock10NoFuel, star, 5, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var plan = s.attempt(5, false, context).plan();
            assertNotNull(plan);
            assertSame(AutoLoopSummary.NONE, AutoLoopSummary.of(plan));
            assertEquals(10, plan.usedItems().get(seed));
        }

        // Stock: 10 seed, 1 fuel -> 6 star needs 12 seed.
        // Because 1 seed must stay reserved as the returned startup seed, only 9 ordinary seeds remain,
        // so 1 cycle (+2) yields 9 + 2 = 11 < 12; 1 fuel MUST NOT be enough!
        var stock10Fuel1 = new KeyCounter();
        stock10Fuel1.add(seed, 10);
        stock10Fuel1.add(fuel, 1);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock10Fuel1, star, 6, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(6, false, context);
            assertNull(attempt.plan(), "10 seed + 1 fuel must not satisfy 12 seed while returning 1 seed");
        }

        // Stock: 10 seed, 2 fuel -> 2 cycles (+4) + 8 ordinary = 12 seed, 1 seed returned -> succeeds!
        var stock10Fuel2 = new KeyCounter();
        stock10Fuel2.add(seed, 10);
        stock10Fuel2.add(fuel, 2);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock10Fuel2, star, 6, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var plan = s.attempt(6, false, context).plan();
            assertNotNull(plan);
            assertEquals(2, AutoLoopSummary.of(plan).cycles());
        }
    }

    /** Edge case 6: Manual encoded closed loop + automatic loop coexisting in one order. */
    @Test
    void manualClosedLoopAndAutoLoopCoexistOnSameHostAndRejectCrossHost() {
        var hostA = UUID.randomUUID();
        var hostB = UUID.randomUUID();

        var seed1 = fixture.seed();
        var fuel1 = fixture.fuel();
        var manualLoop = new Ae2ClosedLoopPatternDetails(
                fixture.macro().getDefinition(),
                fixture.macro().closedLoopPayload(),
                fixture.level(), hostA, ignored -> Map.of(seed1, 8L), List.of(fixture.raw()));

        var seed2 = AEItemKey.of(Items.BLAZE_POWDER);
        var mid2 = AEItemKey.of(Items.MAGMA_CREAM);
        var fuel2 = AEItemKey.of(Items.COAL);
        var star = AEItemKey.of(Items.NETHER_STAR);

        catalog = Map.of(
                seed1, List.of(manualLoop),
                mid2, List.of(singleOut(Items.FEATHER, mid2, 2, new GenericStack(seed2, 1), new GenericStack(fuel2, 1))),
                seed2, List.of(singleOut(Items.FLINT, seed2, 3, new GenericStack(mid2, 2))),
                star, List.of(singleOut(Items.BRICK, star, 1, new GenericStack(seed1, 8), new GenericStack(seed2, 2))));

        var stock = new KeyCounter();
        stock.add(fuel1, 10);
        stock.add(seed2, 1);
        stock.add(fuel2, 10);

        // Same host A enables auto-loop: succeeds, and AutoLoopSummary lists ONLY Loop 2 (automatic)
        var autoHostA = new AutoLoopPlanning.Host(hostA, new AutoLoopSettings(true, 64, true), Map.of(seed1, 8L));
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, star, 3, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(autoHostA), context)) {
            var plan = s.attempt(3, false, context).plan();
            assertNotNull(plan);
            var summary = AutoLoopSummary.of(plan);
            assertEquals(1, summary.loops().size());
            assertNotNull(summary.find(seed2));
            assertNull(summary.find(seed1));
            assertEquals(3, summary.find(seed2).cycles());
        }

        // Only host B enables auto-loop while manual loop belongs to host A: must not mix hosts
        var autoHostB = new AutoLoopPlanning.Host(hostB, new AutoLoopSettings(true, 64, true), Map.of());
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, star, 3, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(autoHostB), context)) {
            assertNull(s.attempt(3, false, context).plan());
        }
    }

    /** Edge case 7: Multi-output growing loop (primary output + growing seed byproduct). */
    @ParameterizedTest
    @ValueSource(ints = {2, 7, 8, 9})
    void multiOutputLoopDiscoveredWhenPrimaryProducesGrowingSeedByproduct(int outputCount) throws Exception {
        var seed = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var target = AEItemKey.of(Items.DIAMOND);
        var mid = AEItemKey.of(Items.EMERALD);
        var fuel = AEItemKey.of(Items.COAL);

        // Recycling the intermediate produces one additional net output, the surplus seed.
        var products = List.of(Items.DIAMOND, Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT,
                Items.REDSTONE, Items.AMETHYST_SHARD, Items.QUARTZ, Items.GLOWSTONE_DUST).subList(0, outputCount - 1);
        var outputs = new ArrayList<GenericStack>();
        for (var product : products) outputs.add(new GenericStack(AEItemKey.of(product), 1));
        outputs.add(new GenericStack(mid, 2));
        var make = pattern(Items.PAPER, outputs, new GenericStack(seed, 1), new GenericStack(fuel, 1));
        var recycle = singleOut(Items.BOOK, seed, 2, new GenericStack(mid, 2));
        catalog = Map.of(target, List.of(make), seed, List.of(recycle));

        var stock = new KeyCounter();
        stock.add(seed, 1);
        stock.add(fuel, 10);

        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, target, 5, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(5, false, context);
            assertNotNull(attempt.plan(), () -> "byproduct loop failed: " + attempt.simulationFallback());
            var summary = roundTrip(AutoLoopSummary.of(attempt.plan()));
            assertEquals(1, summary.loops().size());
            var entry = summary.loops().getFirst();
            assertEquals(outputCount, entry.outputs().size());
            assertEquals(target, entry.primaryOutput());
            for (var product : products) assertSame(entry, summary.find(AEItemKey.of(product)));
            assertSame(entry, summary.find(seed));
            assertNull(summary.find(mid));
            assertEquals(5, summary.cycles());
            assertEquals(5, attempt.plan().usedItems().get(fuel));
        }
    }

    /** Edge case 8: One of two loops is missing its startup seed — report 1 missing seed, not whole order. */
    @Test
    void oneOfTwoLoopsMissingSeedReportsSingleStartupSetAndMissingSeedSync() {
        var seed1 = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var mid1 = AEItemKey.of(Items.EMERALD);
        var fuel1 = AEItemKey.of(Items.GOLD_INGOT);
        var seed2 = AEItemKey.of(Items.BLAZE_POWDER);
        var mid2 = AEItemKey.of(Items.MAGMA_CREAM);
        var fuel2 = AEItemKey.of(Items.COAL);
        var star = AEItemKey.of(Items.NETHER_STAR);

        catalog = Map.of(
                mid1, List.of(singleOut(Items.PAPER, mid1, 2, new GenericStack(seed1, 1), new GenericStack(fuel1, 1))),
                seed1, List.of(singleOut(Items.BOOK, seed1, 3, new GenericStack(mid1, 2))),
                mid2, List.of(singleOut(Items.FEATHER, mid2, 2, new GenericStack(seed2, 1), new GenericStack(fuel2, 1))),
                seed2, List.of(singleOut(Items.FLINT, seed2, 3, new GenericStack(mid2, 2))),
                star, List.of(singleOut(Items.BRICK, star, 1, new GenericStack(seed1, 2), new GenericStack(seed2, 4))));

        var stock = new KeyCounter();
        stock.add(seed1, 1);
        stock.add(fuel1, 500);
        // seed2 = 0!
        stock.add(fuel2, 500);

        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, star, 100, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(100, false, context);
            assertNull(attempt.plan());
            var preview = attempt.simulationFallback();
            assertNotNull(preview);
            assertEquals(1, preview.missingItems().get(seed2), () -> "missing=" + preview.missingItems());
            assertEquals(0, preview.missingItems().get(seed1));
            assertEquals(0, preview.missingItems().get(mid1));
            assertEquals(0, preview.missingItems().get(mid2));
            assertTrue(MissingSeedSync.diagnose(preview).contains(seed2));
            assertFalse(MissingSeedSync.diagnose(preview).contains(seed1));
        }
    }

    @Test
    void exactPreviewPrefersStockedHostAndMarksUnfundedSeeds() {
        var seed = AEItemKey.of(Items.GOLD_INGOT);
        catalog = Map.of(seed, List.of(singleOut(Items.PAPER, seed, 3, new GenericStack(seed, 2))));
        long amount = 5_000_000_000_000_000_000L;
        for (long available : new long[] {0, 1, 2}) {
            var first = smartHost(Map.of());
            var second = smartHost(Map.of(seed, available));
            try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                    request(new KeyCounter(), seed, amount, CalculationStrategy.REPORT_MISSING_ITEMS),
                    fallback(first, second), context)) {
                var preview = session.attempt(amount, false, context).plan();
                assertNotNull(ExactPlanReports.get(preview));
                assertTrue(preview.patternTimes().isEmpty());
                assertEquals(2 - available, preview.missingItems().get(seed));
                assertEquals(available < 2, MissingSeedSync.diagnose(preview).contains(seed));
                var loop = (Ae2ClosedLoopPatternDetails) ExactPlanReports.firings(preview).keySet().iterator().next();
                assertTrue(loop.ownedBy(available == 0 ? first.id() : second.id()));
            }
        }
    }

    @Test
    void exactPreviewDoesNotCraftStartupIronFromTheLoopsOwnGold() {
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        catalog = Map.of(
                gold, List.of(singleOut(Items.PAPER, gold, 3, new GenericStack(iron, 2))),
                iron, List.of(singleOut(Items.BOOK, iron, 1, new GenericStack(gold, 1))));
        long amount = 5_000_000_000_000_000_000L;
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(new KeyCounter(), gold, amount, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var preview = session.attempt(amount, false, context).plan();
            assertEquals(2, preview.missingItems().get(iron));
            assertEquals(0, preview.missingItems().get(gold));
            assertTrue(MissingSeedSync.diagnose(preview).contains(iron));
        }
    }

    /** Edge case 9: Fuel-free growing loop on 5E huge order + AutoLoopSummary > MAX_ROWS serialization cap. */
    @Test
    void fuelFreeLoopOnHugeOrderAndSummaryOverMaxRowsRoundTrip() throws Exception {
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        catalog = Map.of(
                gold, List.of(singleOut(Items.PAPER, gold, 3, new GenericStack(iron, 2))),
                iron, List.of(singleOut(Items.BOOK, iron, 1, new GenericStack(gold, 1))));
        var stock = new KeyCounter();
        stock.add(iron, 2);

        // 5E exceeds Sat.SAT (~4.61E) and triggers ExactPlanPreview even for a 2-member fuel-free loop.
        long huge = 5_000_000_000_000_000_000L;
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, gold, huge, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(huge, false, context);
            var preview = attempt.plan() != null ? attempt.plan() : attempt.simulationFallback();
            assertNotNull(preview);
            assertTrue(preview.simulation());
            var report = ExactPlanReports.get(preview);
            assertNotNull(report);
            assertTrue(preview.missingItems().isEmpty(), () -> "unexpected missing: " + preview.missingItems());
            assertEquals(BigInteger.TWO, report.entries().get(iron).stored());
            var summary = AutoLoopSummary.of(preview);
            assertEquals(1, summary.loops().size());
            assertEquals(huge, summary.find(gold).cycles());
        }

        // AutoLoopSummary with 8 entries (> MAX_ROWS=6) and 7 seeds/members (> MAX_ROWS) round-trips cleanly.
        var entries = new ArrayList<AutoLoopSummary.Entry>();
        var items = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIAMOND,
                Items.EMERALD, Items.QUARTZ, Items.AMETHYST_SHARD, Items.NETHER_STAR);
        var sevenStacks = items.subList(0, AutoLoopSummary.MAX_ROWS + 1).stream()
                .map(item -> new GenericStack(AEItemKey.of(item), 3)).toList();
        for (int i = 0; i < 8; i++) {
            entries.add(new AutoLoopSummary.Entry(
                    List.of(new GenericStack(AEItemKey.of(items.get(i)), 2)),
                    100L + i, sevenStacks, sevenStacks));
        }
        var summary = new AutoLoopSummary(64, true, entries);
        assertEquals(0L, summary.cycles());
        assertEquals(8, summary.loops().size());
        roundTrip(summary);
    }

    private AutoLoopSummary roundTrip(AutoLoopSummary summary) throws Exception {
        var reg = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        var sync = Class.forName("net.neoforged.neoforge.registries.BaseMappedRegistry").getDeclaredField("sync");
        sync.setAccessible(true);
        boolean previous = sync.getBoolean(reg);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), fixture.level().registryAccess());
        try {
            sync.setBoolean(reg, true);
            summary.writeToPacket(buf);
            var decoded = new AutoLoopSummary(buf);
            assertEquals(summary, decoded);
            assertEquals(0, buf.readableBytes());
            return decoded;
        } finally {
            sync.setBoolean(reg, previous);
            buf.release();
        }
    }

    /** Edge case 10: Two hosts failover with split private seeds across two loops. */
    @Test
    void twoHostFailoverWithSplitPrivateSeedsAcrossTwoLoops() {
        var seed1 = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var mid1 = AEItemKey.of(Items.EMERALD);
        var fuel1 = AEItemKey.of(Items.GOLD_INGOT);
        var seed2 = AEItemKey.of(Items.BLAZE_POWDER);
        var mid2 = AEItemKey.of(Items.MAGMA_CREAM);
        var fuel2 = AEItemKey.of(Items.COAL);
        var star = AEItemKey.of(Items.NETHER_STAR);

        catalog = Map.of(
                mid1, List.of(singleOut(Items.PAPER, mid1, 2, new GenericStack(seed1, 1), new GenericStack(fuel1, 1))),
                seed1, List.of(singleOut(Items.BOOK, seed1, 3, new GenericStack(mid1, 2))),
                mid2, List.of(singleOut(Items.FEATHER, mid2, 2, new GenericStack(seed2, 1), new GenericStack(fuel2, 1))),
                seed2, List.of(singleOut(Items.FLINT, seed2, 3, new GenericStack(mid2, 2))),
                star, List.of(singleOut(Items.BRICK, star, 1, new GenericStack(seed1, 2), new GenericStack(seed2, 2))));

        // ME has seed1 + fuels; Host 1 has only private seed1 (no seed2); Host 2 has private seed2.
        var stock = new KeyCounter();
        stock.add(seed1, 1);
        stock.add(fuel1, 20);
        stock.add(fuel2, 20);
        var host1 = smartHost(Map.of(seed1, 1L));
        var host2 = smartHost(Map.of(seed2, 1L));

        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, star, 4, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(host1, host2), context)) {
            var plan = s.attempt(4, false, context).plan();
            assertNotNull(plan);
            for (var pattern : plan.patternTimes().keySet()) {
                if (pattern instanceof Ae2ClosedLoopPatternDetails loop) {
                    assertTrue(loop.ownedBy(host2.id()), "expected host2 ownership");
                }
            }
            // ME supplied seed1, Host 2 supplied private seed2
            assertEquals(1, plan.usedItems().get(seed1));
            assertEquals(0, plan.usedItems().get(seed2));
        }

        // If ME has NO seeds at all, Host 1 (seed1) + Host 2 (seed2) must NOT pool across hosts!
        var noSeeds = new KeyCounter();
        noSeeds.add(fuel1, 20);
        noSeeds.add(fuel2, 20);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(noSeeds, star, 4, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(host1, host2), context)) {
            assertNull(s.attempt(4, false, context).plan(), "must not pool private seeds across hosts");
        }
    }

    /** Edge case 11: Fluid auto-loop planning, shortage report, and AutoLoopSummary packet round-trip. */
    @Test
    void fluidLoopPlansShortageAndRoundTripsSummary() throws Exception {
        var water = AEFluidKey.of(Fluids.WATER);
        var lava = AEFluidKey.of(Fluids.LAVA);
        var coal = AEItemKey.of(Items.COAL);

        // 1000mB water + 1 coal -> 2000mB lava; 1000mB lava -> 1000mB water (net +1000mB lava, seed 1000mB water)
        catalog = Map.of(
                lava, List.of(singleOut(Items.PAPER, lava, 2000, new GenericStack(water, 1000), new GenericStack(coal, 1))),
                water, List.of(singleOut(Items.BOOK, water, 1000, new GenericStack(lava, 1000))));

        var stock = new KeyCounter();
        stock.add(water, 1000);
        stock.add(coal, 5);

        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, lava, 5000, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var plan = s.attempt(5000, false, context).plan();
            assertNotNull(plan);
            assertEquals(1000, plan.usedItems().get(water));
            assertEquals(5, plan.usedItems().get(coal));
            var summary = AutoLoopSummary.of(plan);
            assertEquals(1, summary.loops().size());
            assertEquals(5, summary.cycles());
            assertEquals(List.of(new GenericStack(water, 1000)), summary.find(lava).seeds());
            roundTripSummary(summary);
        }

        // Shortage: 10000mB lava needs 10 coal -> missing 5 coal, 0 missing fluids
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, lava, 10000, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(10000, false, context);
            assertNull(attempt.plan());
            var preview = attempt.simulationFallback();
            assertNotNull(preview);
            assertEquals(5, preview.missingItems().get(coal),
                    () -> "missing=" + preview.missingItems() + " used=" + preview.usedItems() + " tasks=" + preview.patternTimes());
            assertEquals(0, preview.missingItems().get(water));
            assertEquals(0, preview.missingItems().get(lava));
            assertEquals(10, AutoLoopSummary.of(preview).cycles());
        }
    }

    /** Edge case 12: Component-patched item loop preserves components and ignores plain item distractor. */
    @Test
    void componentPatchedItemLoopPreservesExactComponentsAndIgnoresPlainDistractor() throws Exception {
        var namedSeedStack = new ItemStack(Items.PRISMARINE_CRYSTALS);
        namedSeedStack.set(DataComponents.CUSTOM_NAME, Component.literal("Charged Crystal"));
        var namedMidStack = new ItemStack(Items.EMERALD);
        namedMidStack.set(DataComponents.CUSTOM_NAME, Component.literal("Charged Shard"));
        var namedSeed = AEItemKey.of(namedSeedStack);
        var namedMid = AEItemKey.of(namedMidStack);
        var plainSeed = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var coal = AEItemKey.of(Items.COAL);

        catalog = Map.of(
                namedMid, List.of(singleOut(Items.PAPER, namedMid, 2, new GenericStack(namedSeed, 1), new GenericStack(coal, 1))),
                namedSeed, List.of(singleOut(Items.BOOK, namedSeed, 3, new GenericStack(namedMid, 2))));

        // Only plainSeed (no namedSeed): MUST fail and report missing namedSeed, NOT consume plainSeed!
        var plainOnly = new KeyCounter();
        plainOnly.add(plainSeed, 10);
        plainOnly.add(coal, 10);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(plainOnly, namedSeed, 6, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var attempt = s.attempt(6, false, context);
            assertNull(attempt.plan());
            assertEquals(1, attempt.simulationFallback().missingItems().get(namedSeed));
            assertEquals(0, attempt.simulationFallback().usedItems().get(plainSeed));
        }

        // With 1 namedSeed + 10 plainSeed distractor: succeeds using namedSeed only, round-trips components in summary.
        var withNamed = new KeyCounter();
        withNamed.add(namedSeed, 1);
        withNamed.add(plainSeed, 10);
        withNamed.add(coal, 10);
        try (var s = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(withNamed, namedSeed, 6, CalculationStrategy.REPORT_MISSING_ITEMS),
                fallback(smartHost(Map.of())), context)) {
            var plan = s.attempt(6, false, context).plan();
            assertNotNull(plan);
            assertEquals(1, plan.usedItems().get(namedSeed));
            assertEquals(0, plan.usedItems().get(plainSeed));
            assertEquals(3, plan.usedItems().get(coal));
            var summary = AutoLoopSummary.of(plan);
            assertEquals(List.of(new GenericStack(namedSeed, 1)), summary.find(namedSeed).seeds());
            roundTripSummary(summary);
        }
    }

    private void roundTripSummary(AutoLoopSummary summary) throws Exception {
        var itemReg = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        var fluidReg = net.minecraft.core.registries.BuiltInRegistries.FLUID;
        var compReg = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE;
        var sync = Class.forName("net.neoforged.neoforge.registries.BaseMappedRegistry").getDeclaredField("sync");
        sync.setAccessible(true);
        boolean prevItem = sync.getBoolean(itemReg);
        boolean prevFluid = sync.getBoolean(fluidReg);
        boolean prevComp = sync.getBoolean(compReg);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), fixture.level().registryAccess());
        try {
            sync.setBoolean(itemReg, true);
            sync.setBoolean(fluidReg, true);
            sync.setBoolean(compReg, true);
            summary.writeToPacket(buf);
            assertEquals(summary, new AutoLoopSummary(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            sync.setBoolean(itemReg, prevItem);
            sync.setBoolean(fluidReg, prevFluid);
            sync.setBoolean(compReg, prevComp);
            buf.release();
        }
    }
}
