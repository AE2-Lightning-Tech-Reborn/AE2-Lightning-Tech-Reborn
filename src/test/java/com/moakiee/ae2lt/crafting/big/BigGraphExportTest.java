package com.moakiee.ae2lt.crafting.big;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.CancellationException;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;

class BigGraphExportTest {
    @BeforeAll static void bootstrap() {
        BigCraftingPlanBytesTest.bootstrapMinecraft();
    }

    @Test void fullProductKeepsOrderAndReportsOnlyRealTruncation() {
        var options = new ExactRecipeChoices();
        assertEquals(List.of(List.of(0, 2), List.of(0, 3), List.of(1, 2), List.of(1, 3)),
                options.combine(List.of(List.of(0, 1), List.of(2, 3))));
        assertEquals(64, options.combine(Collections.nCopies(6, List.of(0, 1))).size());
        assertFalse(options.truncated());
        var rows = options.combine(Collections.nCopies(7, List.of(0, 1)));
        assertTrue(options.truncated());
        assertEquals(64, new HashSet<>(rows).size());
        for (int i = 0; i < 7; i++) {
            int slot = i;
            long alternatives = rows.stream().filter(row -> row.get(slot) == 1).count();
            assertTrue(alternatives >= 24 && alternatives <= 40, "slot " + i + ": " + alternatives);
            var needed = new ArrayList<>(Collections.nCopies(7, 0));
            needed.set(i, 1);
            assertTrue(rows.contains(needed));
        }
    }

    @Test void mixedAndKeyLimitsAreReportedIndependently() {
        var options = new ExactRecipeChoices();
        var amounts = Map.of("a", 1L, "b", 1L);
        assertEquals(64, options.slot(amounts, 63, k -> BigInteger.ONE).size());
        assertFalse(options.truncated());
        assertEquals(64, options.slot(amounts, Long.MAX_VALUE, k -> BigInteger.ONE).size());
        assertTrue(options.truncated());
        var many = new LinkedHashMap<Integer, Long>();
        for (int i = 0; i < 33; i++) many.put(i, 1L);
        var keys = new ExactRecipeChoices();
        var retained = keys.slot(many, 1, k -> BigInteger.valueOf(k));
        assertTrue(keys.truncated());
        assertEquals(32, retained.size());
        assertEquals(Map.of(32, 1L), retained.get(0));
    }

    @Test void cancellationStopsEnumeration() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () ->
                    new ExactRecipeChoices().combine(Collections.nCopies(100, List.of(0, 1))));
        } finally {
            Thread.interrupted();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void firstSlotCanYieldTheScarceKeyToAFixedSlot(boolean useV3) {
        var a = AEItemKey.of(Items.IRON_INGOT);
        var b = AEItemKey.of(Items.COPPER_INGOT);
        var p = AEItemKey.of(Items.STONE);
        var q = AEItemKey.of(Items.DIRT);
        var out = AEItemKey.of(Items.DIAMOND);
        var inputs = new IPatternDetails.IInput[8];
        inputs[0] = slot(a, b);
        Arrays.fill(inputs, 1, 7, slot(p, q));
        inputs[7] = slot(a);
        var pattern = new IPatternDetails() {
            public AEItemKey getDefinition() { return AEItemKey.of(Items.PAPER); }
            public IInput[] getInputs() { return inputs; }
            public GenericStack[] getOutputs() { return new GenericStack[]{new GenericStack(out, 1)}; }
        };
        var crafting = (ICraftingService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ICraftingService.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getCraftables" -> Set.of(out);
                    case "getCraftingFor" -> out.equals(args[0]) ? List.of(pattern) : List.of();
                    default -> throw new AssertionError(method);
                });
        var n = BigInteger.ONE.shiftLeft(64);
        var stock = new BigPreviewInventory(Map.of(a, n, b, n, p, n.multiply(BigInteger.valueOf(6))));
        var snapshot = BigGraphExport.collect(crafting, null, out, stock, Set.of());
        assertTrue(snapshot.truncated());
        assertEquals(64, snapshot.patterns().size());
        var result = snapshot.plan(out, n, useV3);
        assertTrue(result.executable(), () -> "missing " + result.missing());
        assertEquals(n, result.program().required().get(b));
        var shortPlan = new BigGraphExport.Snapshot(snapshot.patterns(), Map.of(), true)
                .plan(out, BigInteger.ONE, useV3);
        assertFalse(shortPlan.executable());
        assertFalse(shortPlan.verified());
        assertFalse(shortPlan.missing().isEmpty());
    }

    @Test void unavailableAndUnrelatedStockAreNeverPublishedOrRepeatedlyProbed() {
        var raw = AEItemKey.of(Items.APPLE);
        var denied = AEItemKey.of(Items.IRON_INGOT);
        var unrelated = AEItemKey.of(Items.GOLD_INGOT);
        var probes = new HashMap<AEKey, Integer>();
        var inventory = BigPreviewInventory.read(new MEStorage() {
            public Component getDescription() { return Component.empty(); }
            public void getAvailableStacks(KeyCounter stacks) {
                for (var key : List.of(raw, denied, unrelated)) stacks.add(key, 100);
            }
            public long extract(AEKey key, long count, Actionable action, IActionSource source) {
                assertEquals(Actionable.SIMULATE, action);
                probes.merge(key, 1, Integer::sum);
                return raw.equals(key) ? 7 : 0;
            }
        }, null);
        for (int i = 0; i < 3; i++) {
            assertEquals(BigInteger.valueOf(7), inventory.amount(raw));
            assertEquals(BigInteger.ZERO, inventory.amount(denied));
        }
        assertEquals(Map.of(raw, BigInteger.valueOf(7)), inventory.reachableStock(Set.of(raw, denied)));
        assertEquals(Map.of(raw, 1, denied, 1), probes);
    }

    private static IPatternDetails.IInput slot(AEKey... keys) {
        var choices = Arrays.stream(keys).map(k -> new GenericStack(k, 1)).toArray(GenericStack[]::new);
        return new IPatternDetails.IInput() {
            public GenericStack[] getPossibleInputs() { return choices; }
            public long getMultiplier() { return 1L; }
            public boolean isValid(AEKey key, Level level) { return Arrays.asList(keys).contains(key); }
            public AEKey getRemainingKey(AEKey key) { return null; }
        };
    }
}
