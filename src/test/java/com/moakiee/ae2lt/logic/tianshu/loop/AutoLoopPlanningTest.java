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
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV3PlanningEngine;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AutoLoopPlanningTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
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
        return request(stocks, fixture.seed(), 8000);
    }

    private PlanningRequest request(KeyCounter stocks, AEKey target, long requested) {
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
                target, requested, null, null);
    }

    private V2LoopFallback fallback(AutoLoopPlanning.Host... hosts) {
        var fallback = AutoLoopPlanning.fallback(fixture.level(), List.of(hosts),
                (ClosedLoopPatternItem) fixture.macro().getDefinition().getItem(), AutoLoopPlanning.MAX_LOOKUPS);
        return (graph, incomplete) -> {
            discoveries.incrementAndGet();
            return fallback.discover(graph, incomplete);
        };
    }

    private AutoLoopPlanning.Host host(long seeds) {
        return new AutoLoopPlanning.Host(UUID.randomUUID(), new AutoLoopSettings(true, 64), Map.of(fixture.seed(), seeds));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ordinaryFailureRetriesWithRealMacroAndReusesItAcrossProbes(boolean v3) {
        var request = request(8, 1000, fixture.raw());
        var engine = v3 ? ThunderboltV3PlanningEngine.INSTANCE : ThunderboltV2PlanningEngine.INSTANCE;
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
    void differentManualLimitsDoNotTriggerAnotherSolveOfTheSameShortage() {
        var other = new AutoLoopPlanning.Host(UUID.randomUUID(),
                new AutoLoopSettings(true, 2), Map.of(fixture.seed(), 8L));
        var discovery = fallback(host(8), other);
        var checked = new AtomicInteger();
        V2LoopFallback counting = (graph, incomplete) -> discovery.discover(graph, incomplete).stream()
                .map(host -> new V2LoopFallback.Alternative(host.recipes(), plan -> {
                    checked.incrementAndGet();
                    return host.accepts().test(plan);
                }, host.availableBytes())).toList();
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(0, 999, fixture.raw()), counting, context)) {
            var preview = session.attempt(8000, false, context).simulationFallback();
            assertEquals(1, preview.missingItems().get(fixture.fuel()));
            assertEquals(64, AutoLoopSummary.of(preview).limit());
            assertEquals(2, checked.get());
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

    @Test
    void leafShortageOnAcyclicRecipeSkipsLoopDiscoveryWork() {
        var plank = AEItemKey.of(Items.OAK_PLANKS);
        var stick = AEItemKey.of(Items.STICK);
        var log = AEItemKey.of(Items.OAK_LOG);
        catalog = Map.of(
                plank, pattern(Items.PAPER, plank, 4, new GenericStack(log, 1)),
                stick, pattern(Items.BOOK, stick, 4, new GenericStack(plank, 2)));
        var stock = new KeyCounter();
        var smart = new AutoLoopPlanning.Host(UUID.randomUUID(), new AutoLoopSettings(true, 64, true), Map.of());
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, stick, 16), fallback(smart), context)) {
            var attempt = session.attempt(16, false, context);
            assertNull(attempt.plan());
            assertNotNull(attempt.simulationFallback());
            assertEquals(2, attempt.simulationFallback().missingItems().get(log));
            assertSame(AutoLoopSummary.NONE, AutoLoopSummary.of(attempt.simulationFallback()));
        }
    }

    @Test
    void multipleLoopsReportSeparateCyclesOutputsAndRoundTrip() throws Exception {
        var seed1 = fixture.seed();
        var emerald = AEItemKey.of(Items.EMERALD);
        var quartz = AEItemKey.of(Items.QUARTZ);
        var shard = AEItemKey.of(Items.AMETHYST_SHARD);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var lapis = AEItemKey.of(Items.LAPIS_LAZULI);
        var redstone = AEItemKey.of(Items.REDSTONE);

        var seed2 = AEItemKey.of(Items.BLAZE_POWDER);
        var magma = AEItemKey.of(Items.MAGMA_CREAM);
        var glowstone = AEItemKey.of(Items.GLOWSTONE_DUST);
        var coal = AEItemKey.of(Items.COAL);
        var copper = AEItemKey.of(Items.COPPER_INGOT);
        var gunpowder = AEItemKey.of(Items.GUNPOWDER);
        var star = AEItemKey.of(Items.NETHER_STAR);

        catalog = Map.of(
                emerald, pattern(Items.PAPER, emerald, 2, new GenericStack(seed1, 1), new GenericStack(gold, 1)),
                quartz, pattern(Items.BOOK, quartz, 2, new GenericStack(emerald, 1), new GenericStack(iron, 1)),
                shard, pattern(Items.STICK, shard, 1, new GenericStack(quartz, 1), new GenericStack(lapis, 1)),
                seed1, pattern(Items.LEATHER, seed1, 3, new GenericStack(shard, 4), new GenericStack(redstone, 1)),
                magma, pattern(Items.FEATHER, magma, 2, new GenericStack(seed2, 1), new GenericStack(coal, 1)),
                glowstone, pattern(Items.FLINT, glowstone, 2, new GenericStack(magma, 1), new GenericStack(copper, 1)),
                seed2, pattern(Items.CLAY_BALL, seed2, 3, new GenericStack(glowstone, 4), new GenericStack(gunpowder, 1)),
                star, pattern(Items.BRICK, star, 1, new GenericStack(seed1, 2), new GenericStack(seed2, 4)));

        var stock = new KeyCounter();
        stock.add(seed1, 1);
        stock.add(gold, 64);
        stock.add(iron, 128);
        stock.add(lapis, 256);
        stock.add(redstone, 64);
        stock.add(seed2, 1);
        stock.add(coal, 64);
        stock.add(copper, 128);
        stock.add(gunpowder, 64);
        var smart = new AutoLoopPlanning.Host(UUID.randomUUID(), new AutoLoopSettings(true, 64, true), Map.of());

        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, star, 4), fallback(smart), context)) {
            var plan = session.attempt(4, false, context).plan();
            assertNotNull(plan);
            var summary = AutoLoopSummary.of(plan);
            assertEquals(2, summary.loops().size(), () -> "loops=" + summary.loops() + ", tasks=" + plan.patternTimes());
            assertEquals(0, summary.cycles());
            assertNull(summary.find(star));
            var loop1 = summary.find(seed1);
            var loop2 = summary.find(seed2);
            assertNotNull(loop1);
            assertNotNull(loop2);
            assertEquals(4, loop1.cycles());
            assertEquals(8, loop2.cycles());
            assertEquals(List.of(new GenericStack(seed1, 1)), loop1.seeds());
            assertEquals(List.of(new GenericStack(seed2, 1)), loop2.seeds());
            assertEquals(4, loop1.members().size());
            assertEquals(3, loop2.members().size());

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
        }

        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, star, 100), fallback(smart), context)) {
            var attempt = session.attempt(100, false, context);
            assertNull(attempt.plan());
            var preview = attempt.simulationFallback();
            assertNotNull(preview);
            var summary = AutoLoopSummary.of(preview);
            assertEquals(2, summary.loops().size());
            assertEquals(100, summary.find(seed1).cycles());
            assertEquals(200, summary.find(seed2).cycles());
            assertEquals(36, preview.missingItems().get(gold));
            assertEquals(136, preview.missingItems().get(coal));
            for (var key : List.of(emerald, quartz, shard, seed1, magma, glowstone, seed2)) {
                assertEquals(0, preview.missingItems().get(key));
            }
        }

        // Oversized exact preview (2E nether stars): should contract both loops cleanly without missing intermediates.
        long huge = 2_000_000_000_000_000_000L;
        try (var session = ThunderboltV2PlanningEngine.INSTANCE.createSession(
                request(stock, star, huge), fallback(smart), context)) {
            var attempt = session.attempt(huge, false, context);
            var preview = attempt.plan() != null ? attempt.plan() : attempt.simulationFallback();
            assertNotNull(preview);
            assertTrue(preview.simulation());
            var report = com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports.get(preview);
            assertNotNull(report);
            var summary = AutoLoopSummary.of(preview);
            assertEquals(2, summary.loops().size());
            assertEquals(huge, summary.find(seed1).cycles());
            assertEquals(2L * huge, summary.find(seed2).cycles());
            for (var key : List.of(emerald, quartz, shard, seed1, magma, glowstone, seed2)) {
                assertEquals(0, preview.missingItems().get(key), "unexpected missing intermediate " + key);
            }
            assertEquals(java.math.BigInteger.ONE, report.entries().get(seed1).stored());
            assertEquals(java.math.BigInteger.ONE, report.entries().get(seed2).stored());
            assertEquals(java.math.BigInteger.valueOf(huge).subtract(java.math.BigInteger.valueOf(64)),
                    report.entries().get(gold).missing());
            assertEquals(java.math.BigInteger.valueOf(2L * huge).subtract(java.math.BigInteger.valueOf(64)),
                    report.entries().get(coal).missing());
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
