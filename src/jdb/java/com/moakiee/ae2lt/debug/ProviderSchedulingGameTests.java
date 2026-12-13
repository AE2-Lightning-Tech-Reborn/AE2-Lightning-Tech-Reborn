package com.moakiee.ae2lt.debug;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessSpeedMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.registry.ModBlocks;

/** Equal-rate processing with real AE2 storage, sided inventories and grid ticks. */
@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class ProviderSchedulingGameTests {
    private static final int WARMUP = 200;
    private static final int RESTART_IDLE = 60;
    private static final int RESTART_WORK = 40;
    private static final boolean ACCEPTANCE = Boolean.getBoolean("ae2lt.provider.acceptance");
    private static final int SAMPLE = ACCEPTANCE ? 5000 : 600;
    private static final int CONTROL = ACCEPTANCE ? SAMPLE : 0;
    private static final boolean FILTERED = Boolean.parseBoolean(System.getProperty("ae2lt.provider.filtered", "true"));
    private static final int TARGETS = Integer.getInteger("ae2lt.provider.targets", 64);

    @GameTest(templateNamespace = "ae2lt_io", template = "wireless_io_empty", timeoutTicks = 11000)
    public static void continuousProcessingAndFinalReturn(GameTestHelper helper) {
        int groups = Integer.getInteger("ae2lt.provider.groups", 1);
        boolean fast = Boolean.getBoolean("ae2lt.provider.fast");
        helper.assertTrue(groups == 1 || groups == 4 || groups == 16 || groups == 64, "invalid group count");
        helper.assertTrue(TARGETS >= groups && TARGETS <= 1024 && TARGETS % groups == 0,
                "split 1..1024 targets evenly across grids");
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().getId();
        long[] allocations = new long[SAMPLE];
        var lines = new ArrayList<Line>();
        for (int i = 0; i < groups; i++) lines.add(setup(helper, i, groups, fast));
        var server = helper.getLevel().getServer();
        long[] control = new long[CONTROL];
        long[] times = new long[SAMPLE];
        long[] removed = new long[groups];
        int[] first = new int[groups];
        Arrays.fill(first, -1);
        int[] missed = new int[groups];
        long[] steadyWork = new long[groups];
        long[] dispatch = new long[SAMPLE];
        int[] tail = new int[groups];
        int[] latency = new int[SAMPLE * groups];
        int[] observed = new int[groups];
        int[][] production = new int[groups][SAMPLE];
        int[] finalProduction = new int[groups];
        int[] lastDispatch = new int[groups];
        long[] startTimes = new long[WARMUP];
        long[] startDispatch = new long[WARMUP];
        long[] clock = new long[1];
        int[] completed = new int[groups];
        long[] accepted = new long[groups];
        int end = WARMUP + SAMPLE;
        int[] phase = new int[1]; // 0=wave1, 1=warmRestart, 2=finished
        int[] restartBase = new int[1];
        long[] warmTimes = new long[RESTART_WORK];
        long[] warmDispatch = new long[1];
        int[] warmFirst = new int[groups];
        Arrays.fill(warmFirst, -1);
        int[] warmLastDispatch = new int[groups];
        int[] warmFinalProduction = new int[groups];
        int[] warmTail = new int[groups];
        int[] warmCompleted = new int[groups];
        long[] warmAccepted = new long[groups];
        boolean[] wave1Done = new boolean[1];
        // GameTest iterates every pending callback each tick. A single sequence
        // keeps the cost independent of how many samples are still outstanding.
        helper.startSequence().thenIdle(60).thenExecuteFor(CONTROL + end + 150 + RESTART_IDLE + RESTART_WORK + 151, () -> {
            if (phase[0] == 2) return;
            int t = (int) helper.getTick() - 60 - CONTROL;
            if (t < 0) {
                var ring = server.tickTimes;
                control[t + CONTROL] = ring[Math.floorMod(server.getTickCount() - 1, ring.length)];
                return;
            }
            if (phase[0] == 0) {
                if (t == WARMUP) clock[0] = System.nanoTime();
                if (t == end) clock[0] = System.nanoTime() - clock[0];
                if (t > 0 && t <= end) {
                    var ring = server.tickTimes;
                    long elapsed = ring[Math.floorMod(server.getTickCount() - 1, ring.length)];
                    if (t <= WARMUP) startTimes[t - 1] = elapsed;
                    else times[t - WARMUP - 1] = elapsed;
                }
                boolean done = t > end;
                for (int i = 0; i < groups; i++) {
                    var line = lines.get(i);
                    if (t == 0) {
                        helper.assertTrue(line.provider.getMainNode().isActive(), "grid offline");
                        if (ACCEPTANCE) line.provider.setReturnMode(ReturnMode.AUTO);
                        line.logic.updatePatterns();
                    }
                    int previous = completed[i];
                    for (var inventory : line.machines) {
                        var input = inventory.getItem(0);
                        if (input.is(Items.COBBLESTONE)) {
                            completed[i] += input.getCount();
                            inventory.setItem(0, new ItemStack(Items.STONE, input.getCount()));
                        }
                    }
                    long stored = stored(line.provider, Items.STONE, Actionable.SIMULATE);
                    long returned = removed[i] + stored;
                    // Keep the drive below capacity even for 1024 targets over 5000 ticks.
                    if (stored >= 4_194_304) {
                        long drained = stored(line.provider, Items.STONE, Actionable.MODULATE);
                        helper.assertTrue(drained == stored, "failed to empty the test drive");
                        removed[i] += drained;
                    }
                    helper.assertTrue(returned <= completed[i], "excess returned items");
                    int capacity = 64 * line.machines.size();
                    long total = (long) capacity * end;
                    if (completed[i] > previous) finalProduction[i] = t;
                    if (t > WARMUP && t <= end) {
                        steadyWork[i] += completed[i] - previous;
                        if (completed[i] - previous != capacity) missed[i]++;
                        production[i][t - WARMUP - 1] = completed[i];
                    }
                    while (observed[i] < SAMPLE && observed[i] < t - WARMUP
                            && returned >= production[i][observed[i]]) {
                        int index = observed[i]++;
                        latency[index * groups + i] = t - (index + WARMUP + 1);
                    }
                    if (accepted[i] < total) {
                        long before = bean.getThreadAllocatedBytes(thread);
                        long start = System.nanoTime();
                        long request = Math.min(capacity, total - accepted[i]);
                        long left = line.logic.pushBatch(
                                line.logic.getAvailablePatterns().get(0), line.inputs, request);
                        long elapsed = System.nanoTime() - start;
                        if (t < WARMUP) startDispatch[t] += elapsed;
                        else if (t < end) {
                            dispatch[t - WARMUP] += elapsed;
                            allocations[t - WARMUP] += bean.getThreadAllocatedBytes(thread) - before;
                        }
                        helper.assertTrue(left >= 0 && left <= request, "invalid CPU remainder");
                        accepted[i] += request - left;
                        if (request > left) {
                            if (first[i] < 0) first[i] = t;
                            lastDispatch[i] = t;
                        }
                    }
                    if (returned != total) done = false;
                    else if (tail[i] == 0) tail[i] = t - finalProduction[i];
                }
                if (done) {
                    wave1Done[0] = true;
                    restartBase[0] = t + RESTART_IDLE;
                    phase[0] = 1;
                    return;
                }
                if (t < end + 150) return;
            }

            boolean wave2Done = false;
            if (phase[0] == 1) {
                int t2 = t - restartBase[0];
                if (t2 < 0) return;
                if (t2 > 0 && t2 <= RESTART_WORK) {
                    var ring = server.tickTimes;
                    warmTimes[t2 - 1] = ring[Math.floorMod(server.getTickCount() - 1, ring.length)];
                }
                wave2Done = t2 > RESTART_WORK;
                for (int i = 0; i < groups; i++) {
                    var line = lines.get(i);
                    int previous = warmCompleted[i];
                    for (var inventory : line.machines) {
                        var input = inventory.getItem(0);
                        if (input.is(Items.COBBLESTONE)) {
                            warmCompleted[i] += input.getCount();
                            inventory.setItem(0, new ItemStack(Items.STONE, input.getCount()));
                        }
                    }
                    long stored = stored(line.provider, Items.STONE, Actionable.SIMULATE);
                    int capacity = 64 * line.machines.size();
                    long wave1Total = (long) capacity * end;
                    long warmTotal = (long) capacity * RESTART_WORK;
                    long warmReturned = removed[i] + stored - wave1Total;
                    if (stored >= 4_194_304) {
                        long drained = stored(line.provider, Items.STONE, Actionable.MODULATE);
                        helper.assertTrue(drained == stored, "failed to empty the test drive");
                        removed[i] += drained;
                    }
                    helper.assertTrue(warmReturned <= warmCompleted[i], "excess warm-restart returned items");
                    if (warmCompleted[i] > previous) warmFinalProduction[i] = t2;
                    if (warmAccepted[i] < warmTotal) {
                        long start = System.nanoTime();
                        long request = Math.min(capacity, warmTotal - warmAccepted[i]);
                        long left = line.logic.pushBatch(
                                line.logic.getAvailablePatterns().get(0), line.inputs, request);
                        long elapsed = System.nanoTime() - start;
                        if (t2 == 0) warmDispatch[0] += elapsed;
                        helper.assertTrue(left >= 0 && left <= request, "invalid warm-restart CPU remainder");
                        warmAccepted[i] += request - left;
                        if (request > left) {
                            if (warmFirst[i] < 0) warmFirst[i] = t2;
                            warmLastDispatch[i] = t2;
                        }
                    }
                    if (warmReturned != warmTotal) wave2Done = false;
                    else if (warmTail[i] == 0) warmTail[i] = t2 - warmFinalProduction[i];
                }
                if (!wave2Done && t2 < RESTART_WORK + 150) return;
            }

            phase[0] = 2;
            Arrays.sort(allocations);
            Arrays.sort(latency);
            Arrays.sort(times);
            Arrays.sort(dispatch);
            int extra = Arrays.stream(lastDispatch).max().orElseThrow() + 1 - end;
            int missedCycles = Arrays.stream(missed).sum();
            int firstWait = Arrays.stream(first).max().orElseThrow();
            long work = Arrays.stream(completed).asLongStream().sum();
            long expected = 64L * TARGETS * end;
            int warmFirstWait = Arrays.stream(warmFirst).max().orElse(-1);
            int warmExtra = wave1Done[0] ? Arrays.stream(warmLastDispatch).max().orElse(0) + 1 - RESTART_WORK : -1;
            double warmTickMs = warmTimes[0] / 1e6;
            double warmMaxMs = Arrays.stream(warmTimes).max().orElse(0L) / 1e6;
            System.out.printf(Locale.ROOT,
                    "PROVIDER_BENCH groups=%d fast=%s completed=%d/%d mean=%.3f p95=%.3f p99=%.3f max=%.3f over50=%d dispatchP99=%.3f returnP99=%d tail=%s gameTestTicksPerSecond=%.1f "
                            + "targets=%d coldDispatch=%.3f bytesMean=%.0f bytesP99=%d bytesMax=%d "
                            + "warmupMax=%.3f warmupOver50=%d warmupDispatchMax=%.3f extraTicks=%d filtered=%s sample=%d firstWaitMax=%d missedCycles=%d steadyCompleted=%d/%d "
                            + "warmTick=%.3f warmDispatch=%.3f warmMax=%.3f warmFirstWaitMax=%d warmExtraTicks=%d warmTail=%s%n",
                    groups, fast, work, expected, Arrays.stream(times).average().orElseThrow() / 1e6,
                    times[SAMPLE * 95 / 100 - 1] / 1e6, times[SAMPLE * 99 / 100 - 1] / 1e6,
                    times[SAMPLE - 1] / 1e6, Arrays.stream(times).filter(n -> n > 50_000_000).count(),
                    dispatch[SAMPLE * 99 / 100 - 1] / 1e6, latency[latency.length * 99 / 100 - 1],
                    Arrays.toString(tail), SAMPLE * 1e9 / clock[0], TARGETS, startDispatch[0] / 1e6,
                    Arrays.stream(allocations).average().orElseThrow(), allocations[SAMPLE * 99 / 100 - 1],
                    allocations[SAMPLE - 1], Arrays.stream(startTimes).max().orElseThrow() / 1e6,
                    Arrays.stream(startTimes).filter(n -> n > 50_000_000L).count(),
                    Arrays.stream(startDispatch).max().orElseThrow() / 1e6,
                    extra, FILTERED, SAMPLE, firstWait, missedCycles,
                    Arrays.stream(steadyWork).sum(), 64L * TARGETS * SAMPLE,
                    warmTickMs, warmDispatch[0] / 1e6, warmMaxMs, warmFirstWait, warmExtra,
                    Arrays.toString(warmTail));
            var violations = ACCEPTANCE ? checkServerTime(control, startTimes, times, warmTimes, extra) : List.of();
            helper.assertTrue(Arrays.stream(first).min().orElseThrow() >= 0 && firstWait <= (fast ? 1 : 2),
                    "delayed first dispatch");
            helper.assertTrue(missedCycles == 0, "missed steady processing cycle");
            helper.assertTrue(times[0] > 0 && work == expected, "missing tick data or processing");
            helper.assertTrue(wave1Done[0] && Arrays.stream(accepted).sum() == expected, "incorrect delivery total");
            helper.assertTrue(Arrays.stream(observed).sum() == latency.length
                    && latency[latency.length * 99 / 100 - 1] <= 1, "delayed steady returns");
            int tailLimit = (fast ? 2 : 4) + (TARGETS / groups - 1) / 64;
            helper.assertTrue(Arrays.stream(tail).max().orElseThrow() <= tailLimit, "delayed last output");
            long warmExpected = 64L * TARGETS * RESTART_WORK;
            helper.assertTrue(wave2Done && Arrays.stream(warmCompleted).asLongStream().sum() == warmExpected
                    && Arrays.stream(warmAccepted).sum() == warmExpected, "incomplete warm restart");
            helper.assertTrue(Arrays.stream(warmFirst).min().orElseThrow() >= 0
                    && warmFirstWait <= (fast ? 1 : 2), "delayed warm-restart first dispatch");
            helper.assertTrue(Arrays.stream(warmTail).max().orElseThrow() <= tailLimit,
                    "delayed warm-restart last output");
            helper.assertTrue(violations.isEmpty(), "server timing limits exceeded " + violations);
            helper.succeed();
        });
    }

    private static List<String> checkServerTime(long[] control, long[] startup,
            long[] steady, long[] warmRestart, int extraTicks) {
        var violations = new ArrayList<String>();
        Arrays.sort(control);
        if (control[0] <= 0 || steady[0] <= 0 || startup[0] <= 0) violations.add("missingSamples");
        double background = Arrays.stream(control).average().orElseThrow() / 1e6;
        int percentile = SAMPLE * 99 / 100 - 1;
        double meanDelta = Arrays.stream(steady).average().orElseThrow() / 1e6 - background;
        double p99Delta = (steady[percentile] - control[percentile]) / 1e6;
        double cold = startup[0] / 1e6;
        double warm = warmRestart[0] / 1e6;
        double peak = Math.max(Arrays.stream(startup).max().orElseThrow(),
                Math.max(steady[SAMPLE - 1], Arrays.stream(warmRestart).max().orElse(0L))) / 1e6;
        int extraLimit = TARGETS <= 64 ? 2 : TARGETS <= 256 ? 5 : 20;
        int meanLimit = background < 20 ? 5 : background < 35 ? 4 : background < 45 ? 3 : background < 50 ? 2 : 1;
        int p99Limit = background < 20 ? 10 : background < 35 ? 8 : background < 45 ? 5 : background < 50 ? 3 : 2;
        if (meanDelta > meanLimit) violations.add("meanDelta");
        if (p99Delta > p99Limit) violations.add("p99Delta");
        if (background < 35) {
            if (cold - background > 15) violations.add("coldDelta");
            if (cold > 50) violations.add("coldTick");
            if (extraTicks > extraLimit) violations.add("extraTicks");
        }
        if (peak > 100) violations.add("peakOver100");
        System.out.printf(Locale.ROOT,
                "PROVIDER_TIME background=%.3f controlP99=%.3f meanDelta=%.3f p99Delta=%.3f "
                        + "coldTick=%.3f coldDelta=%.3f warmTick=%.3f warmDelta=%.3f peak=%.3f violations=%s%n",
                background, control[percentile] / 1e6, meanDelta, p99Delta,
                cold, cold - background, warm, warm - background, peak, violations);
        return violations;
    }

    private static Line setup(GameTestHelper helper, int index, int groups, boolean fast) {
        var level = helper.getLevel();
        var pos = groups <= 4 ? new BlockPos(2 + 4 * index, 2, 2)
                : new BlockPos(2 + 4 * (index % 9), 1 + 2 * (index / 36), 2 * (index / 9 % 4));
        helper.setBlock(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        helper.setBlock(pos.west(), AEBlocks.DRIVE.block());
        var drive = (DriveBlockEntity) level.getBlockEntity(helper.absolutePos(pos.west()));
        for (int slot = 0; slot < (TARGETS <= 64 ? 3 : 8); slot++) {
            drive.getInternalInventory().setItemDirect(slot, AEItems.ITEM_CELL_256K.stack());
        }
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        provider.setProviderMode(ProviderMode.WIRELESS);
        provider.setWirelessSpeedMode(fast ? WirelessSpeedMode.FAST : WirelessSpeedMode.NORMAL);
        provider.setFilteredImport(FILTERED);
        provider.setAdaptiveBatchEnabled(true);
        provider.setReturnMode(ACCEPTANCE ? ReturnMode.OFF : ReturnMode.AUTO);
        var input = AEItemKey.of(Items.COBBLESTONE);
        provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(input, 1)},
                new GenericStack[]{new GenericStack(AEItemKey.of(Items.STONE), 1)}));
        var inputs = new KeyCounter[] {new KeyCounter()};
        inputs[0].add(input, 1);
        var machines = new ArrayList<Container>();
        for (int i = index; i < TARGETS; i += groups) {
            var machine = TARGETS <= 256 && groups <= 4
                    ? new BlockPos(2 + i % 8, 2 + i / 64, 4 + i / 8 % 8)
                    : new BlockPos(2 + i % 32, 2, 8 + i / 32);
            // The processor consumes slot zero. Without an import filter
            // the target must expose exactly one slot, with no filler items.
            helper.setBlock(machine, Blocks.BARREL);
            var target = helper.absolutePos(machine);
            if (!FILTERED) {
                level.setBlockEntity(new BarrelBlockEntity(target, level.getBlockState(target)) {
                    @Override
                    public int getContainerSize() {
                        return 1;
                    }
                });
            }
            var inventory = (Container) level.getBlockEntity(target);
            helper.assertTrue(FILTERED || inventory.getContainerSize() == 1, "unexpected input buffer");
            for (int slot = 1; slot < inventory.getContainerSize(); slot++) {
                inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            machines.add(inventory);
            helper.assertTrue(provider.addOrUpdateConnection(level.dimension(), target, Direction.NORTH),
                    "wireless binding failed");
        }
        return new Line(provider, (OverloadedPatternProviderLogic) provider.getLogic(), inputs, machines);
    }

    private record Line(OverloadedPatternProviderBlockEntity provider,
            OverloadedPatternProviderLogic logic, KeyCounter[] inputs, List<Container> machines) {}

    private static long stored(OverloadedPatternProviderBlockEntity provider, Item item, Actionable mode) {
        return provider.getMainNode().getGrid().getStorageService().getInventory()
                .extract(AEItemKey.of(item), Long.MAX_VALUE, mode, IActionSource.empty());
    }

}
