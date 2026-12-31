package com.moakiee.ae2lt.logic.provider;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for P1 #3: overflow ownership must be retained before energy debit
 * and post-acceptance notifications across normal, wireless, single-copy fallback, and
 * multi-lane batch paths.
 */
class OverloadedProviderDebitOverflowRegressionTest {
    @BeforeAll
    static void bootstrap() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(), List.of(), List.of(), List.of(), Map.of());
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final class SimplePattern implements IPatternDetails {
        @Override public AEItemKey getDefinition() { return null; }
        @Override public IInput[] getInputs() { return new IInput[0]; }
        @Override public List<GenericStack> getOutputs() { return List.of(); }
    }

    @Test
    void commitRetainsOverflowBeforeEnergyDebitAndNotificationFailures() {
        var events = new ArrayList<String>();
        var retained = new AtomicLong();
        var overflow = List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 5));

        boolean debitSucceeded = OverloadedPatternProviderLogic.commitAcceptedPush(
                overflow,
                () -> {
                    events.add("retain");
                    retained.addAndGet(5);
                },
                () -> {
                    events.add("debit");
                    throw new IllegalStateException("debit failed");
                },
                () -> {
                    events.add("notify");
                    throw new IllegalStateException("notify failed");
                },
                8L);

        assertFalse(debitSucceeded, "failed debit must signal caller to stop further dispatch");
        assertEquals(5L, retained.get(), "overflow must be retained before debit runs");
        assertEquals(List.of("retain", "debit", "notify"), events);
    }

    @Test
    void wirelessOverflowIsRetainedBeforeDebitFailureAndBlocksSecondDispatch() {
        var wirelessDispatch = new ProviderWirelessDispatch();
        var pattern = new SimplePattern();
        var conn = new WirelessConnection(Level.OVERWORLD, new BlockPos(1, 64, 1), Direction.NORTH);
        var conn2 = new WirelessConnection(Level.OVERWORLD, new BlockPos(2, 64, 1), Direction.NORTH);
        wirelessDispatch.prepare(List.of(conn, conn2), 10L, false);

        var machineReceived = new AtomicLong();
        var debitAttempts = new AtomicInteger();
        var visited = new ArrayList<WirelessConnection>();

        long remaining = wirelessDispatch.dispatchBatch(
                WirelessDispatchMode.SINGLE_TARGET,
                pattern,
                10L,
                10L,
                false,
                1,
                (connection, share, exploratory, preserve) -> {
                    visited.add(connection);
                    long owned = Math.min(share, 8L);
                    // Simulate machine receiving 3 of 8 copies, with 5 copies as overflow.
                    machineReceived.addAndGet(3);
                    var overflow = List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), owned - 3));
                    boolean debitOk = OverloadedPatternProviderLogic.commitAcceptedPush(
                            overflow,
                            () -> wirelessDispatch.overflow().store(connection, pattern, overflow, true, 10L),
                            () -> {
                                debitAttempts.incrementAndGet();
                                throw new IllegalStateException("wireless debit failure");
                            },
                            () -> {},
                            owned);
                    return new ProviderWirelessDispatch.BatchAttemptResult(
                            owned, (int) owned, false, false,
                            ProviderTarget.BaselineStatus.NONE,
                            debitOk ? WirelessPushOutcome.SUCCESS : WirelessPushOutcome.GLOBAL_ABORT);
                },
                c -> true,
                c -> {},
                c -> false);

        assertEquals(1, visited.size(), "second wireless lane must not be touched after debit abort");
        assertEquals(2L, remaining, "CPU should only get back the 2 untouched copies");
        assertEquals(3L, machineReceived.get());
        assertTrue(wirelessDispatch.overflow().contains(conn), "overflow bucket must hold the 5 remaining items");
        assertEquals(5L, wirelessDispatch.overflow().get(conn).fallback.snapshot().stream()
                .mapToLong(entry -> entry.stack().amount()).sum());
        assertEquals(1, debitAttempts.get(), "energy debit must run once without replay");
    }

    @Test
    void normalCrossLaneDispatchStopsAfterSecondLaneAbortAndOnlyReturnsSixUntouchedCopies() {
        var dispatch = new ProviderNormalDispatch();
        var lane1 = new ProviderTarget(Level.OVERWORLD, new BlockPos(1, 64, 0), Direction.WEST);
        var lane2 = new ProviderTarget(Level.OVERWORLD, new BlockPos(-1, 64, 0), Direction.EAST);
        var lane3 = new ProviderTarget(Level.OVERWORLD, new BlockPos(0, 64, 1), Direction.NORTH);
        var visited = new ArrayList<ProviderTarget>();

        long remaining = dispatch.dispatchBatch(
                List.of(lane1, lane2, lane3),
                70L,
                (target, share) -> {
                    visited.add(target);
                    if (target == lane1) {
                        return new ProviderNormalDispatch.BatchAttemptResult(64L, false, false);
                    }
                    // Second lane aborts before mutating machine (e.g. pre-flight or simulation failure).
                    return new ProviderNormalDispatch.BatchAttemptResult(0L, true, true);
                });

        assertEquals(List.of(lane1, lane2), visited, "third lane must not be visited after abort");
        assertEquals(6L, remaining, "only the 6 untouched copies may be returned to CPU");
    }

    @Test
    void wirelessCrossLaneDispatchPreservesFirstLaneCopiesWhenSecondLaneAborts() {
        var dispatch = new ProviderWirelessDispatch();
        var pattern = new SimplePattern();
        var lane1 = new WirelessConnection(Level.OVERWORLD, new BlockPos(1, 64, 0), Direction.NORTH);
        var lane2 = new WirelessConnection(Level.OVERWORLD, new BlockPos(2, 64, 0), Direction.NORTH);
        dispatch.prepare(List.of(lane1, lane2), 20L, false);

        var attempts = new AtomicInteger();
        var firstAccepted = new AtomicLong();
        long remaining = dispatch.dispatchBatch(
                WirelessDispatchMode.EVEN_DISTRIBUTION,
                pattern,
                70L,
                20L,
                false,
                64,
                (conn, share, exploratory, preserve) -> {
                    int n = attempts.incrementAndGet();
                    if (n == 1) {
                        firstAccepted.set(share);
                        return new ProviderWirelessDispatch.BatchAttemptResult(
                                share, (int) share, true, false,
                                ProviderTarget.BaselineStatus.NONE,
                                WirelessPushOutcome.SUCCESS);
                    }
                    return new ProviderWirelessDispatch.BatchAttemptResult(
                            0L, 0, false, false,
                            ProviderTarget.BaselineStatus.NONE,
                            WirelessPushOutcome.GLOBAL_ABORT);
                },
                c -> true,
                c -> {},
                c -> true);

        assertEquals(2, attempts.get());
        assertTrue(firstAccepted.get() > 0L);
        assertEquals(70L - firstAccepted.get(), remaining,
                "only the untouched copies may be returned when lane 2 aborts");
    }
}
