package com.moakiee.ae2lt.logic.tianshu.loop;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.IPatternDetailsDecoder;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.stacks.GenericStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.RegistryFriendlyByteBuf;
import io.netty.buffer.Unpooled;
import appeng.crafting.inv.NetworkCraftingSimulationState;
import com.moakiee.ae2lt.crafting.report.AutoLoopSummary;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.thunderbolt.api.crafting.PlanningAttemptContext;
import com.moakiee.thunderbolt.api.crafting.PlanningDiagnosticSnapshot;
import com.moakiee.thunderbolt.api.crafting.PlanningRequest;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.V2LoopFallback;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AutoLoopPlanningTest {
    private ClosedLoopAdaptiveSeedPatternTest.Fixture fixture;
    private IPatternDetailsDecoder decoder;
    private Map<AEKey, IPatternDetails> catalog;
    private final AtomicInteger discoveries = new AtomicInteger();
    private final PlanningAttemptContext context = new PlanningAttemptContext() {
        public long deadlineNanos() { return Long.MAX_VALUE; }
        public void checkpoint() {}
        public void report(PlanningDiagnosticSnapshot snapshot) {}
    };

    @BeforeEach
    void setup() throws Exception {
        fixture = ClosedLoopAdaptiveSeedPatternTest.fixture(64);
        catalog = Map.of(fixture.seed(), fixture.raw());
        decoder = new IPatternDetailsDecoder() {
            public boolean isEncodedPattern(ItemStack stack) {
                return catalog.values().stream().anyMatch(pattern -> stack.is(pattern.getDefinition().getItem()));
            }
            public IPatternDetails decodePattern(AEItemKey key, Level level) {
                return catalog.values().stream().filter(pattern -> key.equals(pattern.getDefinition()))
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

    private PlanningRequest request(long seeds, long fuel, IPatternDetails pattern) {
        catalog = Map.of(fixture.seed(), pattern);
        var stocks = new KeyCounter();
        stocks.add(fixture.seed(), seeds);
        stocks.add(fixture.fuel(), fuel);
        return request(stocks);
    }

    private PlanningRequest request(KeyCounter stocks) {
        var storage = (IStorageService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {IStorageService.class}, (proxy, method, args) -> stocks);
        var service = (ICraftingService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {ICraftingService.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getCraftingFor" -> catalog.containsKey(args[0]) ? List.of(catalog.get(args[0])) : List.of();
                    case "getCraftables" -> catalog.keySet();
                    case "canEmitFor" -> false;
                    case "getFuzzyCraftable" -> null;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return new PlanningRequest(fixture.level(), service, new NetworkCraftingSimulationState(storage, null),
                fixture.seed(), 8000, null, null);
    }

    private V2LoopFallback fallback(AutoLoopPlanning.Host... hosts) {
        return (graph, incomplete) -> {
            discoveries.incrementAndGet();
            return AutoLoopPlanning.discover(fixture.level(), List.of(hosts), graph, incomplete,
                    (ClosedLoopPatternItem) fixture.macro().getDefinition().getItem());
        };
    }

    private AutoLoopPlanning.Host host(long seeds) {
        return new AutoLoopPlanning.Host(UUID.randomUUID(), new AutoLoopSettings(true, 64), Map.of(fixture.seed(), seeds));
    }

    @Test
    void ordinaryFailureRetriesWithRealMacroAndReusesItAcrossProbes() {
        var request = request(8, 1000, fixture.raw());
        var engine = ThunderboltV2PlanningEngine.INSTANCE;
        try (var disabled = engine.createSession(request, null, context)) {
            assertNull(disabled.attempt(8000, false, context).plan());
        }
        try (var enabled = engine.createSession(request, fallback(host(0)), context)) {
            for (int amount : new int[] {1, 7, 8, 9, 80, 8000}) {
                var attempt = enabled.attempt(amount, false, context);
                assertNotNull(attempt.plan(), () -> "fallback=" + attempt.simulationFallback());
                var plan = attempt.plan();
                assertEquals(8, plan.usedItems().get(fixture.seed()));
                assertEquals((amount + 7) / 8, plan.usedItems().get(fixture.fuel()));
                assertEquals(1, plan.patternTimes().size());
                var loop = assertInstanceOf(Ae2ClosedLoopPatternDetails.class, plan.patternTimes().keySet().iterator().next());
                assertTrue(loop.automatic());
                assertEquals((amount + 7) / 8, plan.patternTimes().get(loop));
                assertEquals(64, AutoLoopSummary.of(plan).limit());
                assertEquals(8, AutoLoopSummary.of(plan).seeds().getFirst().amount());
                assertEquals(1, AutoLoopSummary.of(plan).members().getFirst().amount());
            }
            assertEquals(1, discoveries.get());
        }
        try (var another = engine.createSession(request, null, context)) {
            assertNull(another.attempt(8000, false, context).plan());
        }
    }

    @Test
    void smallOrdersUsePrivateSeedsFirstAndAlwaysCraftTheFullAmount() {
        for (int privateSeeds : new int[] {0, 3, 8}) {
            var request = request(16, 2, fixture.raw());
            try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                    request, fallback(host(privateSeeds)), context)) {
                for (int amount : new int[] {1, 8, 9, 16}) {
                    var plan = session.attempt(amount, false, context).plan();
                    assertNotNull(plan, "privateSeeds=" + privateSeeds + ", amount=" + amount);
                    assertEquals(8 - privateSeeds, plan.usedItems().get(fixture.seed()));
                    assertEquals((amount + 7) / 8, plan.usedItems().get(fixture.fuel()));
                }
                assertNull(session.attempt(17, false, context).plan());
            }
        }
    }

    @Test
    void partialSeedCannotSatisfyASmallOrder() {
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(5, 1, fixture.raw()), fallback(host(2)), context)) {
            var attempt = session.attempt(1, false, context);
            assertNull(attempt.plan());
            assertEquals(1, attempt.simulationFallback().missingItems().get(fixture.seed()));
        }
    }

    @Test
    void retriesOnSecondHostAndDoesNotPoolPrivateStock() {
        var engine = ThunderboltV2PlanningEngine.INSTANCE;
        var request = request(0, 1000, fixture.raw());
        var good = host(8);
        try (var split = engine.createSession(request, fallback(host(4), host(4)), context)) {
            assertNull(split.attempt(8000, false, context).plan());
        }
        try (var valid = engine.createSession(request, fallback(host(4), good), context)) {
            var plan = valid.attempt(8000, false, context).plan();
            assertNotNull(plan);
            var loop = assertInstanceOf(Ae2ClosedLoopPatternDetails.class, plan.patternTimes().keySet().iterator().next());
            assertTrue(loop.ownedBy(good.id()));
            assertEquals(0, plan.usedItems().get(fixture.seed()));
        }
    }

    @Test
    void smartModeDoesNotUseSavedManualLimitForStartup() {
        var smart = new AutoLoopPlanning.Host(UUID.randomUUID(), new AutoLoopSettings(true, 12345, true), Map.of());
        var request = request(8, 1000, fixture.raw());
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(request, fallback(smart), context)) {
            var plan = session.attempt(8000, false, context).plan();
            assertNotNull(plan);
            assertTrue(AutoLoopSummary.of(plan).smart());
            assertEquals(8, plan.usedItems().get(fixture.seed()));
            assertTrue(((Ae2ClosedLoopPatternDetails) plan.patternTimes().keySet().iterator().next()).smartSeeds());
        }
    }

    @Test
    void missingBootstrapReportsOneSetInsteadOfWholeOrder() {
        var request = request(0, 1000, fixture.raw());
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(request, fallback(host(0)), context)) {
            var attempt = session.attempt(8000, false, context);
            assertNull(attempt.plan());
            var preview = attempt.simulationFallback();
            assertTrue(preview.simulation());
            assertEquals(8, preview.missingItems().get(fixture.seed()));
            assertEquals(64, AutoLoopSummary.of(preview).limit());
        }
    }

    @Test
    void twoMemberLoopUsesPrimitiveRatioAndSurvivesReportAndTaskSerialization() throws Exception {
        var other = AEItemKey.of(Items.IRON_INGOT);
        var make = pattern(Items.PAPER, other, 2, fixture.seed(), 3);
        var recycle = pattern(Items.BOOK, fixture.seed(), 1, other, 1);
        catalog = Map.of(fixture.seed(), make, other, recycle);
        var stocks = new KeyCounter();
        stocks.add(other, 2);
        var request = request(stocks);
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(request, fallback(host(0)), context)) {
            var attempt = session.attempt(10000, false, context);
            assertNotNull(attempt.plan(), () -> "missing=" + attempt.simulationFallback());
            var plan = attempt.plan();
            assertEquals(2, plan.usedItems().get(other));
            var summary = AutoLoopSummary.of(plan);
            assertEquals(List.of(1L, 2L), summary.members().stream().map(GenericStack::amount).toList());
            // Standalone JUnit skips NeoForge's built-in registry synchronization setup.
            var items = net.minecraft.core.registries.BuiltInRegistries.ITEM;
            var sync = Class.forName("net.neoforged.neoforge.registries.BaseMappedRegistry")
                    .getDeclaredField("sync");
            sync.setAccessible(true);
            boolean previous = sync.getBoolean(items);
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), fixture.level().registryAccess());
            try {
                sync.setBoolean(items, true);
                summary.writeToPacket(buf);
                assertEquals(summary, new AutoLoopSummary(buf));
                assertEquals(0, buf.readableBytes());
            } finally {
                sync.setBoolean(items, previous);
                buf.release();
            }
            var loop = assertInstanceOf(Ae2ClosedLoopPatternDetails.class, plan.patternTimes().keySet().iterator().next());
            var tasks = loop.expandPatternFirings(plan.patternTimes().get(loop));
            assertEquals(30000L, tasks.values().stream().mapToLong(Long::longValue).sum());
            for (var task : tasks.keySet()) {
                var persistent = assertInstanceOf(
                        com.moakiee.thunderbolt.core.crafting.loop.CraftingTaskPersistenceDefinition.class, task);
                var restored = ClosedLoopPatternDecoder.INSTANCE.decodePattern(
                        persistent.craftingTaskPersistenceDefinition(), fixture.level());
                assertNotNull(restored);
                assertEquals(task.getPrimaryOutput(), restored.getPrimaryOutput());
            }
        }
    }

    @Test
    void thousandItemShortageUsesFiveHundredNetCyclesAndNoMissingIntermediates() {
        var seed = fixture.seed();
        var emerald = AEItemKey.of(Items.EMERALD);
        var quartz = AEItemKey.of(Items.QUARTZ);
        var shard = AEItemKey.of(Items.AMETHYST_SHARD);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var lapis = AEItemKey.of(Items.LAPIS_LAZULI);
        var redstone = AEItemKey.of(Items.REDSTONE);
        catalog = Map.of(
                emerald, pattern(Items.PAPER, emerald, 2, new GenericStack(seed, 1), new GenericStack(gold, 1)),
                quartz, pattern(Items.BOOK, quartz, 2, new GenericStack(emerald, 1), new GenericStack(iron, 1)),
                shard, pattern(Items.STICK, shard, 1, new GenericStack(quartz, 1), new GenericStack(lapis, 1)),
                seed, pattern(Items.LEATHER, seed, 3, new GenericStack(shard, 4), new GenericStack(redstone, 1)));
        for (int available : new int[] {59, 500}) {
            var stock = new KeyCounter();
            stock.add(seed, 11);
            stock.add(gold, available);
            stock.add(iron, 2L * available);
            stock.add(lapis, 4L * available);
            stock.add(redstone, available);
            var smart = new AutoLoopPlanning.Host(UUID.randomUUID(), new AutoLoopSettings(true, 64, true), Map.of());
            try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                    request(stock), fallback(smart), context)) {
                var attempt = session.attempt(1000, false, context);
                var plan = available == 500 ? attempt.plan() : attempt.simulationFallback();
                assertNotNull(plan);
                assertEquals(available < 500, plan.simulation());
                assertEquals(500, AutoLoopSummary.of(plan).cycles());
                assertEquals(1, plan.usedItems().get(seed));
                assertEquals(1, plan.patternTimes().size());
                assertEquals(500 - available, plan.missingItems().get(gold));
                assertEquals(2 * (500 - available), plan.missingItems().get(iron));
                assertEquals(4 * (500 - available), plan.missingItems().get(lapis));
                assertEquals(500 - available, plan.missingItems().get(redstone));
                for (var key : List.of(emerald, quartz, shard, seed)) assertEquals(0, plan.missingItems().get(key));
                if (available == 59) {
                    assertNull(attempt.plan());
                    assertNotNull(session.attempt(118, false, context).plan());
                    assertNull(session.attempt(119, false, context).plan());
                }
            }
        }
    }

    private IPatternDetails pattern(net.minecraft.world.item.Item item, AEKey in, long cost, AEKey out, long count) {
        return pattern(item, out, count, new GenericStack(in, cost));
    }

    private IPatternDetails pattern(net.minecraft.world.item.Item item, AEKey out, long count, GenericStack... inputs) {
        return new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return AEItemKey.of(item); }
            @Override public List<GenericStack> getOutputs() { return List.of(new GenericStack(out, count)); }
            @Override public IInput[] getInputs() {
                return java.util.Arrays.stream(inputs).map(input -> new IInput() {
                    public GenericStack[] getPossibleInputs() { return new GenericStack[] { input }; }
                    public long getMultiplier() { return 1; }
                    public boolean isValid(AEKey key, Level level) { return input.what().equals(key); }
                    public AEKey getRemainingKey(AEKey key) { return null; }
                }).toArray(IInput[]::new);
            }
        };
    }

    @Test
    void missingFuelKeepsSimulationAndManualMacroSkipsDiscovery() {
        var engine = ThunderboltV2PlanningEngine.INSTANCE;
        try (var manual = engine.createSession(request(0, 1000, fixture.macro()), fallback(host(8)), context)) {
            var plan = manual.attempt(8000, false, context).plan();
            assertNotNull(plan);
            assertSame(AutoLoopSummary.NONE, AutoLoopSummary.of(plan));
            assertEquals(0, discoveries.get());
        }
        try (var missing = engine.createSession(request(8, 0, fixture.raw()), fallback(host(8)), context)) {
            assertNull(missing.attempt(8000, false, context).plan());
            assertTrue(missing.attempt(8000, true, context).plan().simulation());
            assertEquals(1, discoveries.get());
        }
    }
}
