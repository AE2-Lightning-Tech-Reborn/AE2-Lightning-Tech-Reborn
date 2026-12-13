package com.moakiee.ae2lt.logic.provider;

import java.lang.management.ManagementFactory;
import net.minecraft.world.level.Level;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection;
import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode;

/** Scheduler-only allocation/timing audit; this does not measure server MSPT. */
public class ProviderCostAudit {
    public static void main(String[] args) {
        com.moakiee.ae2lt.testing.MinecraftTestBootstrap.bootstrap();
        var bean=(com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        var targets=new ArrayList<WirelessConnection>();
        for(int i=0;i<1024;i++) targets.add(new WirelessConnection(Level.OVERWORLD,new BlockPos(i,64,0),Direction.NORTH));
        var snapshot=List.copyOf(targets);
        var sweep=new ProviderReturnSweep();
        for(int i=0;i<5000;i++)sweep.synchronize(snapshot,i);
        for(int round=0;round<3;round++) {
            long before=bean.getThreadAllocatedBytes(Thread.currentThread().getId()), start=System.nanoTime();
            for(int i=0;i<10000;i++)sweep.synchronize(snapshot,i);
            long ns=System.nanoTime()-start, bytes=bean.getThreadAllocatedBytes(Thread.currentThread().getId())-before;
            System.out.printf("return-snapshot round=%d targets=1024 calls=10000 ns/call=%d bytes/call=%.1f due=%d%n",round,ns/10000,bytes/10000.0,sweep.nextDueTick());
        }
        measureActiveSweep(snapshot, 1);
        measureActiveSweep(snapshot, snapshot.size());
        measureDispatch();
    }
    private static void measureActiveSweep(List<WirelessConnection> targets, int active) {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        var sweep = new ProviderReturnSweep();
        sweep.synchronize(targets, 0);
        for (int round = 0; round < 3; round++) {
            long scans = 0;
            long before = bean.getThreadAllocatedBytes(thread);
            long start = System.nanoTime();
            for (int tick = round * 3072; tick < (round + 1) * 3072; tick++) {
                for (int i = 0; i < active; i++) {
                    var target = targets.get(i);
                    if (target.claimOutputReturnScan(tick)) {
                        sweep.recordScan(target, tick, OutputReturnResult.EMPTY, true);
                    }
                    sweep.recordDispatch(target, tick, true);
                }
                for (int i = 0; i < 64; i++) {
                    var target = sweep.pollDue(tick);
                    if (target == null) break;
                    scans++;
                    sweep.recordScan(target, tick, OutputReturnResult.EMPTY, true);
                }
            }
            long elapsed = System.nanoTime() - start;
            long bytes = bean.getThreadAllocatedBytes(thread) - before;
            System.out.printf("return-sweep round=%d active=%d scans/tick=%.2f ns/tick=%d bytes/tick=%.2f%n",
                    round, active, scans / 3072.0, elapsed / 3072, bytes / 3072.0);
            if (round > 0) assertEquals((targets.size() - active) * 24L, scans);
        }
    }

    private static void measureDispatch() {
        var platformBean = ManagementFactory.getThreadMXBean();
        var bean = platformBean instanceof com.sun.management.ThreadMXBean supported ? supported : null;
        boolean allocations = bean != null && bean.isThreadAllocatedMemorySupported();
        if (allocations) bean.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().getId();
        for (int round = 0; round < 3; round++) {
            var dispatch = new ProviderWirelessDispatch();
            var pattern = new CountingPattern();
            var targets = new ArrayList<WirelessConnection>();
            for (int i = 0; i < 512; i++) {
                targets.add(new WirelessConnection(Level.OVERWORLD,
                        new BlockPos(i, 64, 0), Direction.NORTH));
            }
            var accepted = new ProviderWirelessDispatch.BatchAttemptResult(512, 512,
                    true, false, ProviderTarget.BaselineStatus.NONE, WirelessPushOutcome.SUCCESS);
            ProviderWirelessDispatch.BatchAttempt attempt = (target, allowance, exploratory, preserve) -> accepted;
            for (int tick = 0; tick < 5000; tick++) dispatchTick(dispatch, targets, pattern, attempt, tick);
            pattern.hashCalls = 0;
            long allocatedBefore = allocations ? bean.getThreadAllocatedBytes(thread) : 0;
            long start = System.nanoTime();
            for (int tick = 5000; tick < 10000; tick++) dispatchTick(dispatch, targets, pattern, attempt, tick);
            long elapsed = System.nanoTime() - start;
            long allocated = allocations ? bean.getThreadAllocatedBytes(thread) - allocatedBefore : -1;
            System.out.printf("dispatch-cost round=%d targets=512 ticks=5000 ns/tick=%d bytes/visit=%.2f patternHashCalls=%d%n",
                    round, elapsed / 5000, allocated / (512.0 * 5000), pattern.hashCalls);
        }
    }

    private static void dispatchTick(ProviderWirelessDispatch dispatch, List<WirelessConnection> targets,
            IPatternDetails pattern, ProviderWirelessDispatch.BatchAttempt attempt, int tick) {
        dispatch.prepare(targets, tick, false);
        long supplied = Long.MAX_VALUE / 4;
        long remaining = dispatch.dispatchBatch(WirelessDispatchMode.EVEN_DISTRIBUTION,
                pattern, supplied, tick, false, attempt, ignored -> true, ignored -> {
                    throw new AssertionError("live target removed");
                });
        assertEquals(512L * 512, supplied - remaining);
    }

    private static final class CountingPattern implements IPatternDetails {
        private int hashCalls;
        public AEItemKey getDefinition() { return null; }
        public IInput[] getInputs() { return new IInput[0]; }
        public GenericStack[] getOutputs() { return new GenericStack[0]; }
        public int hashCode() { hashCalls++; return 31; }
        public boolean equals(Object other) { throw new AssertionError("unexpected pattern equality"); }
    }
}
