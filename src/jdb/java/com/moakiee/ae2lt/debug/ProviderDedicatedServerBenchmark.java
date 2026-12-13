package com.moakiee.ae2lt.debug;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.TickEvent.Phase;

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

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessSpeedMode;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.registry.ModBlocks;

/**
 * 20 TPS rate-limited dedicated server benchmark for the five background-load tiers
 * defined in docs/provider-scheduling/acceptance.md.
 */
@EventBusSubscriber(modid = "ae2lt")
public final class ProviderDedicatedServerBenchmark {
    private static final boolean ENABLED = Boolean.getBoolean("ae2lt.provider.dedicatedBench");
    private static final double BG_MS = Double.parseDouble(System.getProperty("ae2lt.provider.bgMs", "10.0"));
    private static final int GROUPS = Integer.getInteger("ae2lt.provider.groups", 4);
    private static final int TARGETS = Integer.getInteger("ae2lt.provider.targets", 256);
    private static final boolean FAST = Boolean.parseBoolean(System.getProperty("ae2lt.provider.fast", "true"));
    private static final int SETUP_TICKS = Integer.getInteger("ae2lt.provider.setupTicks", 120);
    private static final int CONTROL_TICKS = Integer.getInteger("ae2lt.provider.controlTicks", 1200);
    private static final int WARMUP_TICKS = Integer.getInteger("ae2lt.provider.warmupTicks", 200);
    private static final int SAMPLE_TICKS = Integer.getInteger("ae2lt.provider.sampleTicks", 1400);
    private static final int TPS_WINDOW = 1200;
    private static final int TPS_STEP = 100;

    private static State state;

    private ProviderDedicatedServerBenchmark() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (!ENABLED) return;
        var server = event.getServer();
        var level = server.overworld();
        var origin = new BlockPos(0, 64, 0);
        for (int cx = -1; cx <= 3; cx++) {
            for (int cz = -1; cz <= 3; cz++) {
                level.setChunkForced(cx, cz, true);
            }
        }
        // Clear a clean platform at y=64..70.
        var lines = new ArrayList<Line>();
        for (int i = 0; i < GROUPS; i++) {
            lines.add(setupLine(level, origin, i));
        }
        state = new State(lines, (long) (BG_MS * 1_000_000.0));
        System.out.printf(Locale.ROOT,
                "DEDICATED_BENCH_START bgMs=%.1f groups=%d targets=%d fast=%s setup=%d control=%d warmup=%d sample=%d%n",
                BG_MS, GROUPS, TARGETS, FAST, SETUP_TICKS, CONTROL_TICKS, WARMUP_TICKS, SAMPLE_TICKS);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerTickPre(ServerTickEvent event) {
        if (event.phase != Phase.START || !ENABLED || state == null || state.finished) return;
        if (state.bgNanos > 0L) {
            long deadline = System.nanoTime() + state.bgNanos;
            while (System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerTickWork(ServerTickEvent event) {
        if (event.phase != Phase.START || !ENABLED || state == null || state.finished) return;
        var server = event.getServer();
        var s = state;
        int tick = s.tick++;
        var ring = server.tickTimes;
        // Forge fires START before MinecraftServer increments tickCount.
        long prevTickNanos = ring[Math.floorMod(server.getTickCount(), ring.length)];

        // Phase 0: setup & average-tick stabilization
        if (tick < SETUP_TICKS) {
            return;
        }

        // Phase 1: control period (providers connected, AUTO return OFF, no dispatch)
        int cTick = tick - SETUP_TICKS;
        if (cTick < CONTROL_TICKS) {
            if (cTick == 0) {
                s.controlStartWall = System.nanoTime();
            }
            if (cTick > 0) {
                s.controlTimes[cTick - 1] = prevTickNanos;
            }
            return;
        }
        if (cTick == CONTROL_TICKS) {
            s.controlTimes[CONTROL_TICKS - 1] = prevTickNanos;
            s.controlEndWall = System.nanoTime();
        }

        // Phase 2 & 3: warmup + steady work
        int wTick = cTick - CONTROL_TICKS;
        int totalWork = WARMUP_TICKS + SAMPLE_TICKS;
        if (wTick > 0 && wTick <= totalWork) {
            if (wTick <= WARMUP_TICKS) {
                s.warmupTimes[wTick - 1] = prevTickNanos;
            } else {
                s.steadyTimes[wTick - WARMUP_TICKS - 1] = prevTickNanos;
            }
        }
        if (wTick >= WARMUP_TICKS && wTick <= totalWork) {
            s.steadyWallNanos[wTick - WARMUP_TICKS] = System.nanoTime();
        }

        if (wTick < totalWork) {
            for (int i = 0; i < GROUPS; i++) {
                var line = s.lines.get(i);
                if (wTick == 0) {
                    if (!line.provider.getMainNode().isActive()) {
                        throw new IllegalStateException("grid offline at benchmark start");
                    }
                    line.provider.setReturnMode(ReturnMode.AUTO);
                    line.logic.updatePatterns();
                }
                int previous = s.completed[i];
                for (int m = 0; m < line.machines.size(); m++) {
                    var inventory = line.machines.get(m);
                    var input = inventory.getItem(0);
                    if (input.is(Items.COBBLESTONE)) {
                        int cnt = input.getCount();
                        s.completed[i] += cnt;
                        if (wTick >= WARMUP_TICKS) {
                            s.machineSteadyCompleted[i][m] += cnt;
                        }
                        inventory.setItem(0, new ItemStack(Items.STONE, cnt));
                    }
                }
                long stored = stored(line.provider, Items.STONE, Actionable.SIMULATE);
                long returned = s.removed[i] + stored;
                if (stored >= 4_194_304) {
                    long drained = stored(line.provider, Items.STONE, Actionable.MODULATE);
                    s.removed[i] += drained;
                }
                int capacity = 64 * line.machines.size();
                if (wTick >= WARMUP_TICKS) {
                    s.steadyWork[i] += s.completed[i] - previous;
                    s.production[i][wTick - WARMUP_TICKS] = s.completed[i];
                }
                while (s.observed[i] < SAMPLE_TICKS && s.observed[i] < wTick - WARMUP_TICKS
                        && returned >= s.production[i][s.observed[i]]) {
                    int idx = s.observed[i]++;
                    s.latency[idx * GROUPS + i] = wTick - (idx + WARMUP_TICKS + 1);
                }

                long before = s.bean.getThreadAllocatedBytes(s.threadId);
                long start = System.nanoTime();
                long left = line.logic.pushBatch(
                        line.logic.getAvailablePatterns().get(0), line.inputs, capacity);
                long elapsed = System.nanoTime() - start;
                if (wTick == 0) {
                    s.coldDispatchNanos += elapsed;
                } else if (wTick >= WARMUP_TICKS) {
                    s.steadyDispatch[wTick - WARMUP_TICKS] += elapsed;
                    s.steadyAlloc[wTick - WARMUP_TICKS] += s.bean.getThreadAllocatedBytes(s.threadId) - before;
                }
                if (capacity > left && s.firstDispatch[i] < 0) {
                    s.firstDispatch[i] = wTick;
                }
            }
            return;
        }

        // Benchmark finished: compute and print report, then halt server cleanly.
        s.finished = true;
        reportAndHalt(server, s);
    }

    private static void reportAndHalt(MinecraftServer server, State s) {
        long[] controlSorted = s.controlTimes.clone();
        long[] steadySorted = s.steadyTimes.clone();
        long[] dispatchSorted = s.steadyDispatch.clone();
        long[] allocSorted = s.steadyAlloc.clone();
        Arrays.sort(controlSorted);
        Arrays.sort(steadySorted);
        Arrays.sort(dispatchSorted);
        Arrays.sort(allocSorted);

        double bgMean = Arrays.stream(s.controlTimes).average().orElse(0.0) / 1e6;
        double bgP99 = controlSorted[CONTROL_TICKS * 99 / 100 - 1] / 1e6;
        double controlTps = Math.min(20.0, CONTROL_TICKS * 1e9 / Math.max(1L, s.controlEndWall - s.controlStartWall));

        double workMean = Arrays.stream(s.steadyTimes).average().orElse(0.0) / 1e6;
        double workP95 = steadySorted[SAMPLE_TICKS * 95 / 100 - 1] / 1e6;
        double workP99 = steadySorted[SAMPLE_TICKS * 99 / 100 - 1] / 1e6;
        double workMax = steadySorted[SAMPLE_TICKS - 1] / 1e6;
        long over50 = Arrays.stream(s.steadyTimes).filter(n -> n > 50_000_000L).count();
        long over100 = Arrays.stream(s.steadyTimes).filter(n -> n > 100_000_000L).count();
        double meanDelta = workMean - bgMean;
        double p99Delta = workP99 - bgP99;
        double coldTick = s.warmupTimes[0] / 1e6;
        double coldDelta = coldTick - bgMean;
        double warmupMax = Arrays.stream(s.warmupTimes).max().orElse(0L) / 1e6;
        double dispatchP99 = dispatchSorted[SAMPLE_TICKS * 99 / 100 - 1] / 1e6;
        double bytesMean = Arrays.stream(s.steadyAlloc).average().orElse(0.0);

        // Sliding 1,200-tick wall-clock TPS windows moved every 100 ticks.
        double minWindowTps = 20.0;
        int windowsBelow20 = 0;
        int totalWindows = 0;
        int currentDrop = 0;
        int longestDrop = 0;
        for (int start = 0; start + TPS_WINDOW <= SAMPLE_TICKS; start += TPS_STEP) {
            long span = s.steadyWallNanos[start + TPS_WINDOW] - s.steadyWallNanos[start];
            double tps = Math.min(20.0, TPS_WINDOW * 1e9 / Math.max(1L, span));
            double rounded = Math.floor(tps * 10.0 + 0.5) / 10.0;
            minWindowTps = Math.min(minWindowTps, tps);
            totalWindows++;
            if (rounded < 20.0) {
                windowsBelow20++;
                currentDrop++;
                longestDrop = Math.max(longestDrop, currentDrop);
            } else {
                currentDrop = 0;
            }
        }

        long totalSteadyWork = Arrays.stream(s.steadyWork).sum();
        long expectedSteadyWork = 64L * TARGETS * SAMPLE_TICKS;
        double throughputPct = totalSteadyWork * 100.0 / expectedSteadyWork;
        long minMachine = Long.MAX_VALUE;
        long maxMachine = 0L;
        int starved = 0;
        for (int i = 0; i < GROUPS; i++) {
            for (long v : s.machineSteadyCompleted[i]) {
                if (v == 0L) starved++;
                minMachine = Math.min(minMachine, v);
                maxMachine = Math.max(maxMachine, v);
            }
        }
        int firstWaitMax = Arrays.stream(s.firstDispatch).max().orElse(-1);
        int observedTotal = Arrays.stream(s.observed).sum();
        int returnP99 = -1;
        if (observedTotal > 0) {
            int[] lat = new int[observedTotal];
            int k = 0;
            for (int g = 0; g < GROUPS; g++) {
                for (int idx = 0; idx < s.observed[g]; idx++) {
                    lat[k++] = s.latency[idx * GROUPS + g];
                }
            }
            Arrays.sort(lat);
            returnP99 = lat[Math.max(0, lat.length * 99 / 100 - 1)];
        }

        String tier = bgMean < 20 ? "IDLE"
                : bgMean < 35 ? "NORMAL"
                : bgMean < 45 ? "BUSY"
                : bgMean < 50 ? "CRITICAL"
                : "OVERLOAD";
        double meanLimit = bgMean < 20 ? 5.0 : bgMean < 35 ? 4.0 : bgMean < 45 ? 3.0 : bgMean < 50 ? 2.0 : 1.0;
        double p99Limit = bgMean < 20 ? 10.0 : bgMean < 35 ? 8.0 : bgMean < 45 ? 5.0 : bgMean < 50 ? 3.0 : 2.0;

        var violations = new ArrayList<String>();
        if (meanDelta > meanLimit) violations.add("meanDelta");
        if (p99Delta > p99Limit) violations.add("p99Delta");
        if (bgMean < 45 && windowsBelow20 > 0) violations.add("tpsBelow20");
        if (bgMean < 35 && coldTick > 50.0) violations.add("coldTick");
        if (bgMean < 35 && coldDelta > 15.0) violations.add("coldDelta");
        if (starved > 0) violations.add("starvedMachines=" + starved);

        System.out.printf(Locale.ROOT,
                "DEDICATED_BENCH tier=%s bgTarget=%.1f groups=%d targets=%d fast=%s "
                        + "bgMean=%.3f bgP99=%.3f controlTps=%.2f "
                        + "workMean=%.3f workP95=%.3f workP99=%.3f workMax=%.3f "
                        + "meanDelta=%.3f(lim=%.1f) p99Delta=%.3f(lim=%.1f) "
                        + "over50=%d over100=%d coldTick=%.3f coldDelta=%.3f coldDispatch=%.3f warmupMax=%.3f "
                        + "minTps1200=%.2f windowsBelow20=%d/%d longestDropWin=%d "
                        + "throughput=%.2f%% steady=%d/%d minMachine=%d maxMachine=%d starved=%d "
                        + "firstWaitMax=%d returnP99=%d dispatchP99=%.3f bytesMean=%.0f violations=%s%n",
                tier, BG_MS, GROUPS, TARGETS, FAST,
                bgMean, bgP99, controlTps,
                workMean, workP95, workP99, workMax,
                meanDelta, meanLimit, p99Delta, p99Limit,
                over50, over100, coldTick, coldDelta, s.coldDispatchNanos / 1e6, warmupMax,
                minWindowTps, windowsBelow20, totalWindows, longestDrop,
                throughputPct, totalSteadyWork, expectedSteadyWork, minMachine, maxMachine, starved,
                firstWaitMax, returnP99, dispatchP99, bytesMean, violations);

        server.halt(false);
    }

    private static Line setupLine(net.minecraft.server.level.ServerLevel level, BlockPos origin, int index) {
        var pos = origin.offset(2 + 4 * index, 0, 2);
        level.setBlockAndUpdate(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        level.setBlockAndUpdate(pos.west(), AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(pos.west());
        for (int slot = 0; slot < 8; slot++) {
            drive.getInternalInventory().setItemDirect(slot, AEItems.ITEM_CELL_256K.stack());
        }
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(pos);
        provider.setProviderMode(ProviderMode.WIRELESS);
        provider.setWirelessSpeedMode(FAST ? WirelessSpeedMode.FAST : WirelessSpeedMode.NORMAL);
        provider.setFilteredImport(true);
        provider.setAdaptiveBatchEnabled(true);
        provider.setReturnMode(ReturnMode.OFF);
        var input = AEItemKey.of(Items.COBBLESTONE);
        provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(input, 1)},
                new GenericStack[]{new GenericStack(AEItemKey.of(Items.STONE), 1)}));
        var inputs = new KeyCounter[] {new KeyCounter()};
        inputs[0].add(input, 1);

        var machines = new ArrayList<Container>();
        for (int i = index; i < TARGETS; i += GROUPS) {
            var machinePos = origin.offset(2 + i % 8, i / 64, 4 + i / 8 % 8);
            level.setBlockAndUpdate(machinePos, Blocks.BARREL.defaultBlockState());
            var inventory = (Container) level.getBlockEntity(machinePos);
            inventory.clearContent();
            for (int slot = 1; slot < inventory.getContainerSize(); slot++) {
                inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            machines.add(inventory);
            provider.addOrUpdateConnection(level.dimension(), machinePos, Direction.NORTH);
        }
        return new Line(provider, (OverloadedPatternProviderLogic) provider.getLogic(), inputs, machines);
    }

    private static long stored(OverloadedPatternProviderBlockEntity provider, Item item, Actionable mode) {
        return provider.getMainNode().getGrid().getStorageService().getInventory()
                .extract(AEItemKey.of(item), Long.MAX_VALUE, mode, IActionSource.empty());
    }

    private record Line(OverloadedPatternProviderBlockEntity provider,
            OverloadedPatternProviderLogic logic, KeyCounter[] inputs, List<Container> machines) {}

    private static final class State {
        final List<Line> lines;
        final long bgNanos;
        final com.sun.management.ThreadMXBean bean;
        final long threadId;
        final long[] controlTimes = new long[CONTROL_TICKS];
        final long[] warmupTimes = new long[WARMUP_TICKS];
        final long[] steadyTimes = new long[SAMPLE_TICKS];
        final long[] steadyWallNanos = new long[SAMPLE_TICKS + 1];
        final long[] steadyDispatch = new long[SAMPLE_TICKS];
        final long[] steadyAlloc = new long[SAMPLE_TICKS];
        final int[] completed = new int[GROUPS];
        final long[] steadyWork = new long[GROUPS];
        final long[] removed = new long[GROUPS];
        final int[] firstDispatch = new int[GROUPS];
        final int[] observed = new int[GROUPS];
        final int[][] production = new int[GROUPS][SAMPLE_TICKS];
        final int[] latency = new int[SAMPLE_TICKS * GROUPS];
        final long[][] machineSteadyCompleted;
        long controlStartWall;
        long controlEndWall;
        long coldDispatchNanos;
        int tick;
        boolean finished;

        State(List<Line> lines, long bgNanos) {
            this.lines = lines;
            this.bgNanos = bgNanos;
            this.bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
            this.threadId = Thread.currentThread().getId();
            Arrays.fill(firstDispatch, -1);
            this.machineSteadyCompleted = new long[GROUPS][];
            for (int i = 0; i < GROUPS; i++) {
                machineSteadyCompleted[i] = new long[lines.get(i).machines.size()];
            }
        }
    }
}
