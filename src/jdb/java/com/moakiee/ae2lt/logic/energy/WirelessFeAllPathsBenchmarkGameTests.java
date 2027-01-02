package com.moakiee.ae2lt.logic.energy;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.api.upgrades.IUpgradeableObject;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.core.definitions.AEBlocks;
import com.google.gson.GsonBuilder;
import com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPowerSupplyBlockEntity;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.logic.management.PowerTelemetry;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.mojang.authlib.GameProfile;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Comprehensive real server-tick benchmark suite covering all four wireless FE hosts:
 * 1) Overloaded Power Supply (NORMAL & OVERLOAD)
 * 2) Overloaded ME Interface with Induction Card (WIRELESS & DIRECTED NORMAL)
 * 3) Overloaded Pattern Provider with Induction Card (WIRELESS)
 * 4) Advanced Wireless Overloaded Controller (WirelessEnergyEndpoints)
 *
 * Each scenario runs in its own GameTest batch (strictly serial within a single JVM)
 * and cleans up all placed blocks, forced chunks, storage mounts, and telemetry afterward.
 */
@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = "ae2lt")
public final class WirelessFeAllPathsBenchmarkGameTests {

    private static final com.sun.management.ThreadMXBean ALLOCATIONS = allocationCounter();
    private static final List<Map<String, Object>> ALL_REPORTS = new ArrayList<>();
    private static Run active;

    private static int warmupTicks() {
        return Integer.getInteger("ae2lt.allFeBench.warmup", 120);
    }

    private static int sampleTicks() {
        return Integer.getInteger("ae2lt.allFeBench.samples", 300);
    }

    private static com.sun.management.ThreadMXBean allocationCounter() {
        var bean = ManagementFactory.getThreadMXBean();
        if (!(bean instanceof com.sun.management.ThreadMXBean counter)
                || !counter.isThreadAllocatedMemorySupported()) {
            return null;
        }
        if (!counter.isThreadAllocatedMemoryEnabled()) {
            counter.setThreadAllocatedMemoryEnabled(true);
        }
        return counter;
    }

    private static long allocatedBytes() {
        return ALLOCATIONS == null ? 0L : ALLOCATIONS.getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    private static long gc(boolean millis) {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(b -> Math.max(0L, millis ? b.getCollectionTime() : b.getCollectionCount()))
                .sum();
    }

    private static final class CountingStorage implements MEStorage {
        long fe;
        long simulateExtracts;
        long modulateExtracts;
        long modulateInserts;

        CountingStorage(long initialFe) {
            this.fe = initialFe;
        }

        void resetCounters() {
            simulateExtracts = 0;
            modulateExtracts = 0;
            modulateInserts = 0;
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (!key.equals(AppFluxBridge.FE_KEY) || amount <= 0) {
                return 0;
            }
            long taken = Math.min(fe, amount);
            if (mode == Actionable.MODULATE) {
                modulateExtracts++;
                fe -= taken;
            } else {
                simulateExtracts++;
            }
            return taken;
        }

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (!key.equals(AppFluxBridge.FE_KEY) || amount <= 0) {
                return 0;
            }
            if (mode == Actionable.MODULATE) {
                modulateInserts++;
                fe += amount;
            }
            return amount;
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            if (fe > 0) {
                out.add(AppFluxBridge.FE_KEY, fe);
            }
        }

        @Override
        public Component getDescription() {
            return Component.literal("FE Benchmark Storage");
        }
    }

    private static final class Run {
        final String scenario;
        final int warmup;
        final int samples;
        final long[] tickNanos;
        final long[] postNanos;
        final long[] tickBytes;
        final List<WirelessEnergyTestMachine> machines = new ArrayList<>();
        final List<CountingStorage> storages = new ArrayList<>();
        final List<BlockPos> placedBlocks = new ArrayList<>();
        final List<Runnable> cleanup = new ArrayList<>();
        Runnable onSampleStart = () -> {};
        Runnable onTickPre = () -> {};
        long started;
        long postStarted;
        long tickAllocated;
        long sampleDelivered;
        long sampleSimulations;
        long sampleReceiveCalls;
        long windowDelivered;
        long windowSimulations;
        long windowReceiveCalls;
        long windowMeSim;
        long windowMeExt;
        long windowMeIns;
        long totalDelivered;
        long totalSimulations;
        long totalReceiveCalls;
        long gcCount;
        long gcMs;
        int ticks;
        int wakeTick = -1;
        long wakeWindowDelivered;

        Run(String scenario, int warmup, int samples) {
            this.scenario = scenario;
            this.warmup = warmup;
            this.samples = samples;
            this.tickNanos = new long[samples];
            this.postNanos = new long[samples];
            this.tickBytes = new long[samples];
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var r = active;
        if (r == null || r.ticks >= r.warmup + r.samples) {
            return;
        }
        r.onTickPre.run();
        r.started = System.nanoTime();
        r.tickAllocated = allocatedBytes();
        if (r.ticks == r.warmup) {
            r.gcCount = gc(false);
            r.gcMs = gc(true);
            r.sampleDelivered = r.totalDelivered;
            r.sampleSimulations = r.totalSimulations;
            r.sampleReceiveCalls = r.totalReceiveCalls;
            for (var s : r.storages) {
                s.resetCounters();
            }
            r.onSampleStart.run();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforePostTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var r = active;
        if (r == null || r.started == 0 || r.ticks >= r.warmup + r.samples) {
            return;
        }
        r.postStarted = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var r = active;
        if (r == null || r.started == 0 || r.ticks >= r.warmup + r.samples) {
            return;
        }
        long now = System.nanoTime();
        long elapsed = now - r.started;
        long postElapsed = r.postStarted == 0 ? 0 : now - r.postStarted;
        long bytes = allocatedBytes() - r.tickAllocated;
        if (r.ticks >= r.warmup) {
            int idx = r.ticks - r.warmup;
            r.tickNanos[idx] = elapsed;
            r.postNanos[idx] = postElapsed;
            r.tickBytes[idx] = bytes;
        }
        r.ticks++;
        r.started = 0;
        r.postStarted = 0;
        if (r.ticks == r.warmup + r.samples) {
            r.windowDelivered = r.totalDelivered - r.sampleDelivered;
            r.windowSimulations = r.totalSimulations - r.sampleSimulations;
            r.windowReceiveCalls = r.totalReceiveCalls - r.sampleReceiveCalls;
            r.windowMeSim = r.storages.stream().mapToLong(s -> s.simulateExtracts).sum();
            r.windowMeExt = r.storages.stream().mapToLong(s -> s.modulateExtracts).sum();
            r.windowMeIns = r.storages.stream().mapToLong(s -> s.modulateInserts).sum();
        }
    }

    private static boolean shouldRun(String name) {
        String filter = System.getProperty("ae2lt.allFeBench.scenario", "all");
        if ("all".equals(filter) || filter.isBlank()) {
            return true;
        }
        for (String token : filter.split(",")) {
            if (token.trim().equals(name)) {
                return true;
            }
        }
        return false;
    }

    // ---- 1. Overloaded Power Supply scenarios ----

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_01", timeoutTicks = 4000)
    public static void bench01SupplyNormalActive256(GameTestHelper h) {
        if (!shouldRun("supply_normal_active_256")) { h.succeed(); return; }
        runPowerSupplyScenario(h, "supply_normal_active_256", 4, 64, false, false, false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_02", timeoutTicks = 4000)
    public static void bench02SupplyNormalSaturated256(GameTestHelper h) {
        if (!shouldRun("supply_normal_saturated_256")) { h.succeed(); return; }
        runPowerSupplyScenario(h, "supply_normal_saturated_256", 4, 64, false, true, false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_03", timeoutTicks = 4000)
    public static void bench03SupplyNormalWakeup64(GameTestHelper h) {
        if (!shouldRun("supply_normal_wakeup_64")) { h.succeed(); return; }
        runPowerSupplyWakeupScenario(h, "supply_normal_wakeup_64");
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_04", timeoutTicks = 4000)
    public static void bench04SupplyNormalNoFe256(GameTestHelper h) {
        if (!shouldRun("supply_normal_no_fe_256")) { h.succeed(); return; }
        runPowerSupplyScenario(h, "supply_normal_no_fe_256", 4, 64, false, false, true);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_05", timeoutTicks = 4000)
    public static void bench05SupplyOverloadActive64(GameTestHelper h) {
        if (!shouldRun("supply_overload_active_64")) { h.succeed(); return; }
        runPowerSupplyScenario(h, "supply_overload_active_64", 1, 64, true, false, false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_06", timeoutTicks = 4000)
    public static void bench06SupplyOverloadMixed64(GameTestHelper h) {
        if (!shouldRun("supply_overload_mixed_64")) { h.succeed(); return; }
        runPowerSupplyOverloadMixedScenario(h, "supply_overload_mixed_64");
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_07", timeoutTicks = 4000)
    public static void bench07SupplyOverloadSaturated64(GameTestHelper h) {
        if (!shouldRun("supply_overload_saturated_64")) { h.succeed(); return; }
        runPowerSupplyScenario(h, "supply_overload_saturated_64", 1, 64, true, true, false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_18", timeoutTicks = 4000)
    public static void bench18SupplyOverloadNoFe64(GameTestHelper h) {
        if (!shouldRun("supply_overload_no_fe_64")) { h.succeed(); return; }
        runPowerSupplyScenario(h, "supply_overload_no_fe_64", 1, 64, true, false, true);
    }

    // ---- 2. Overloaded Interface with Induction Card scenarios ----

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_08", timeoutTicks = 4000)
    public static void bench08InterfaceWirelessActive256(GameTestHelper h) {
        if (!shouldRun("interface_wireless_active_256")) { h.succeed(); return; }
        runInterfaceWirelessScenario(h, "interface_wireless_active_256", 4, 64, false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_09", timeoutTicks = 4000)
    public static void bench09InterfaceWirelessSaturated256(GameTestHelper h) {
        if (!shouldRun("interface_wireless_saturated_256")) { h.succeed(); return; }
        runInterfaceWirelessScenario(h, "interface_wireless_saturated_256", 4, 64, true);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_10", timeoutTicks = 4000)
    public static void bench10InterfaceDirectedActive64(GameTestHelper h) {
        if (!shouldRun("interface_directed_active_64")) { h.succeed(); return; }
        runInterfaceDirectedScenario(h, "interface_directed_active_64", 64, false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_11", timeoutTicks = 4000)
    public static void bench11InterfaceDirectedSaturated64(GameTestHelper h) {
        if (!shouldRun("interface_directed_saturated_64")) { h.succeed(); return; }
        runInterfaceDirectedScenario(h, "interface_directed_saturated_64", 64, true);
    }

    // ---- 3. Overloaded Pattern Provider with Induction Card scenarios ----

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_12", timeoutTicks = 4000)
    public static void bench12ProviderWirelessActive256(GameTestHelper h) {
        if (!shouldRun("provider_wireless_active_256")) { h.succeed(); return; }
        runProviderWirelessScenario(h, "provider_wireless_active_256", 4, 64, false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_13", timeoutTicks = 4000)
    public static void bench13ProviderWirelessSaturated256(GameTestHelper h) {
        if (!shouldRun("provider_wireless_saturated_256")) { h.succeed(); return; }
        runProviderWirelessScenario(h, "provider_wireless_saturated_256", 4, 64, true);
    }

    // ---- 4. Advanced Wireless Overloaded Controller scenarios ----

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_14", timeoutTicks = 4000)
    public static void bench14ControllerActive512(GameTestHelper h) {
        if (!shouldRun("controller_active_512")) { h.succeed(); return; }
        runControllerScenario(h, "controller_active_512", 512, 512);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_15", timeoutTicks = 4000)
    public static void bench15ControllerActive1024(GameTestHelper h) {
        if (!shouldRun("controller_active_1024")) { h.succeed(); return; }
        runControllerScenario(h, "controller_active_1024", 1024, 1024);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_16", timeoutTicks = 4000)
    public static void bench16ControllerMixed1024(GameTestHelper h) {
        if (!shouldRun("controller_mixed_1024")) { h.succeed(); return; }
        runControllerScenario(h, "controller_mixed_1024", 1024, 256);
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty", batch = "fe_bench_17", timeoutTicks = 4000)
    public static void bench17ControllerSaturated1024(GameTestHelper h) {
        if (!shouldRun("controller_saturated_1024")) { h.succeed(); return; }
        runControllerScenario(h, "controller_saturated_1024", 1024, 0);
    }

    // ---- Scenario builders ----

    private static void setTrackedBlock(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state, Run r) {
        level.setBlock(pos, state, 18);
        r.placedBlocks.add(pos.immutable());
    }

    private static void setTrackedBlockUpdate(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state, Run r) {
        level.setBlockAndUpdate(pos, state);
        r.placedBlocks.add(pos.immutable());
    }

    private static void runPowerSupplyScenario(
            GameTestHelper h, String scenario, int supplies, int targetsPerSupply,
            boolean overload, boolean saturated, boolean emptyNetwork) {
        ServerLevel level = h.getLevel();
        int warmup = warmupTicks(), samples = sampleTicks();
        var r = new Run(scenario, warmup, samples);
        var base = new BlockPos(4096, 64, 4096);
        forceArea(level, base, 5, 3, r);

        var gridAnchor = base.offset(2, 0, 2);
        setTrackedBlockUpdate(level, gridAnchor, AEBlocks.CONTROLLER.block().defaultBlockState(), r);
        setTrackedBlockUpdate(level, gridAnchor.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), r);
        var supplyList = new ArrayList<OverloadedPowerSupplyBlockEntity>(supplies);

        for (int s = 0; s < supplies; s++) {
            var spos = gridAnchor.offset(1 + s, 0, 0);
            setTrackedBlockUpdate(level, spos, ModBlocks.OVERLOADED_POWER_SUPPLY.get().defaultBlockState(), r);
            var supply = (OverloadedPowerSupplyBlockEntity) level.getBlockEntity(spos);
            var cell = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("appflux:fe_256m_cell")));
            supply.getCellInventory().setItemDirect(0, cell);
            if (overload) {
                supply.cycleMode();
                h.assertTrue(supply.getMode() == OverloadedPowerSupplyBlockEntity.PowerMode.OVERLOAD, "failed to enter OVERLOAD");
            }
            supplyList.add(supply);

            var targetOrigin = base.offset(s * 16, 0, 16);
            for (int i = 0; i < targetsPerSupply; i++) {
                var pos = targetOrigin.offset(i % 8, 0, i / 8);
                var m = placeMachine(level, pos, r, saturated, overload);
                h.assertTrue(supply.addOrUpdateConnection(level.dimension(), pos, Direction.NORTH), "supply bind failed");
                r.machines.add(m);
            }
        }

        h.runAfterDelay(50, () -> {
            var first = supplyList.get(0);
            h.assertTrue(first.getMainNode().isActive(), "supply grid inactive");
            var grid = first.getMainNode().getGrid();
            long initialFe = emptyNetwork ? 0L : 2_000_000_000_000L;
            var storage = mountCountingStorage(grid, initialFe, r);
            active = r;
            h.runAfterDelay(warmup + samples + 2, () -> {
                if (overload && emptyNetwork) {
                    verifyOverloadRecovery(h, level, r, supplyList, storage);
                } else {
                    finish(h, level, r, supplyList, null, null, null, initialFe, overload ? 2 : 1);
                }
            });
        });
    }

    private static void verifyOverloadRecovery(GameTestHelper h, ServerLevel level, Run r,
            List<OverloadedPowerSupplyBlockEntity> supplies, CountingStorage storage) {
        var logic = supplies.get(0).getSupplyLogic();
        h.assertTrue(r.totalDelivered == 0 && logic.getActiveTicketCount() == 0,
                "empty supply retained active tickets: " + logic.getActiveTicketCount());
        h.assertTrue(logic.getLastStatus() == OverloadedPowerSupplyLogic.Status.NO_NETWORK_FE,
                "empty supply reported " + logic.getLastStatus());
        h.assertTrue(r.windowMeExt <= 1 + (r.samples + 9) / 10,
                "empty supply polled ME too often: " + r.windowMeExt);
        // Refill after the measurement window. A rejecting first target must not
        // prevent the other machines from waking on the next supply retry.
        r.machines.get(0).actualLimit = 0;
        // Exactly one full tick for the other 63 targets at double cost.
        long restored = 63L * 64 * 100_000 * 2;
        storage.fe = restored;
        h.runAfterDelay(25, () -> {
            h.assertTrue(r.machines.get(0).received == 0
                    && r.machines.get(r.machines.size() - 1).received > 0, "failed to resume after FE refill");
            h.assertTrue(r.totalDelivered * 2 == restored, "incomplete delivery after FE refill");
            h.assertTrue(logic.getActiveTicketCount() == 0
                    && logic.getLastStatus() == OverloadedPowerSupplyLogic.Status.NO_NETWORK_FE,
                    "active tickets survived a second outage");
            finish(h, level, r, supplies, null, null, null, restored, 2);
        });
    }

    private static void runPowerSupplyWakeupScenario(GameTestHelper h, String scenario) {
        ServerLevel level = h.getLevel();
        int warmup = Math.max(220, warmupTicks()), samples = sampleTicks();
        var r = new Run(scenario, warmup, samples);
        var base = new BlockPos(4096, 64, 4096);
        forceArea(level, base, 2, 2, r);

        var gridAnchor = base.offset(2, 0, 2);
        setTrackedBlockUpdate(level, gridAnchor, AEBlocks.CONTROLLER.block().defaultBlockState(), r);
        setTrackedBlockUpdate(level, gridAnchor.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), r);
        var spos = gridAnchor.east();
        setTrackedBlockUpdate(level, spos, ModBlocks.OVERLOADED_POWER_SUPPLY.get().defaultBlockState(), r);
        var supply = (OverloadedPowerSupplyBlockEntity) level.getBlockEntity(spos);
        supply.getCellInventory().setItemDirect(0, new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("appflux:fe_256m_cell"))));

        var targetOrigin = base.offset(0, 0, 16);
        for (int i = 0; i < 64; i++) {
            var pos = targetOrigin.offset(i % 8, 0, i / 8);
            var m = placeMachine(level, pos, r, true, false);
            h.assertTrue(supply.addOrUpdateConnection(level.dimension(), pos, Direction.NORTH), "supply wakeup bind failed");
            r.machines.add(m);
        }

        r.onSampleStart = () -> {
            r.wakeTick = r.ticks;
            for (var m : r.machines) {
                m.drain = true;
                m.energy.prime(0);
            }
        };
        r.onTickPre = () -> {
            if (r.wakeTick >= 0 && r.ticks - r.wakeTick == 30) {
                r.wakeWindowDelivered = r.totalDelivered - r.sampleDelivered;
            }
        };

        h.runAfterDelay(50, () -> {
            h.assertTrue(supply.getMainNode().isActive(), "supply wakeup grid inactive");
            var grid = supply.getMainNode().getGrid();
            long initialFe = 100_000_000_000L;
            mountCountingStorage(grid, initialFe, r);
            active = r;
            h.runAfterDelay(warmup + samples + 2, () -> finish(h, level, r, List.of(supply), null, null, null, initialFe, 1));
        });
    }

    private static void runPowerSupplyOverloadMixedScenario(GameTestHelper h, String scenario) {
        ServerLevel level = h.getLevel();
        int warmup = warmupTicks(), samples = sampleTicks();
        var r = new Run(scenario, warmup, samples);
        var base = new BlockPos(4096, 64, 4096);
        forceArea(level, base, 2, 2, r);

        var gridAnchor = base.offset(2, 0, 2);
        setTrackedBlockUpdate(level, gridAnchor, AEBlocks.CONTROLLER.block().defaultBlockState(), r);
        setTrackedBlockUpdate(level, gridAnchor.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), r);
        var spos = gridAnchor.east();
        setTrackedBlockUpdate(level, spos, ModBlocks.OVERLOADED_POWER_SUPPLY.get().defaultBlockState(), r);
        var supply = (OverloadedPowerSupplyBlockEntity) level.getBlockEntity(spos);
        supply.getCellInventory().setItemDirect(0, new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("appflux:fe_256m_cell"))));
        supply.cycleMode();

        var targetOrigin = base.offset(0, 0, 16);
        for (int i = 0; i < 64; i++) {
            var pos = targetOrigin.offset(i % 8, 0, i / 8);
            boolean sat = i >= 4;
            var m = placeMachine(level, pos, r, sat, !sat);
            h.assertTrue(supply.addOrUpdateConnection(level.dimension(), pos, Direction.NORTH), "supply mixed bind failed");
            r.machines.add(m);
        }

        h.runAfterDelay(50, () -> {
            h.assertTrue(supply.getMainNode().isActive(), "supply mixed grid inactive");
            var grid = supply.getMainNode().getGrid();
            long initialFe = 100_000_000_000L;
            mountCountingStorage(grid, initialFe, r);
            active = r;
            h.runAfterDelay(warmup + samples + 2, () -> finish(h, level, r, List.of(supply), null, null, null, initialFe, 2));
        });
    }

    private static void runInterfaceWirelessScenario(
            GameTestHelper h, String scenario, int interfaces, int targetsPerInterface, boolean saturated) {
        ServerLevel level = h.getLevel();
        int warmup = warmupTicks(), samples = sampleTicks();
        var r = new Run(scenario, warmup, samples);
        var base = new BlockPos(4096, 64, 4096);
        forceArea(level, base, 5, 3, r);

        var gridAnchor = base.offset(2, 0, 2);
        setTrackedBlockUpdate(level, gridAnchor, AEBlocks.CONTROLLER.block().defaultBlockState(), r);
        setTrackedBlockUpdate(level, gridAnchor.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), r);
        var inductionItem = BuiltInRegistries.ITEM.get(new ResourceLocation("appflux:induction_card"));
        var ifaceList = new ArrayList<OverloadedInterfaceBlockEntity>(interfaces);

        for (int idx = 0; idx < interfaces; idx++) {
            var ipos = gridAnchor.offset(1 + idx, 0, 0);
            setTrackedBlockUpdate(level, ipos, ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState(), r);
            var iface = (OverloadedInterfaceBlockEntity) level.getBlockEntity(ipos);
            iface.getInterfaceLogic().getUpgrades().setItemDirect(0, new ItemStack(inductionItem));
            iface.invalidateInductionCardCache();
            iface.setInterfaceMode(OverloadedInterfaceBlockEntity.InterfaceMode.WIRELESS);
            ifaceList.add(iface);

            var targetOrigin = base.offset(idx * 16, 0, 16);
            for (int i = 0; i < targetsPerInterface; i++) {
                var pos = targetOrigin.offset(i % 8, 0, i / 8);
                var m = placeMachine(level, pos, r, saturated, false);
                h.assertTrue(iface.addOrUpdateConnection(new OverloadedInterfaceBlockEntity.WirelessConnection(
                        level.dimension(), pos, Direction.NORTH)), "interface bind failed");
                r.machines.add(m);
            }
        }

        h.runAfterDelay(50, () -> {
            var first = ifaceList.get(0);
            h.assertTrue(first.getMainNode().isActive(), "interface grid inactive");
            var grid = first.getMainNode().getGrid();
            long initialFe = 100_000_000_000L;
            mountCountingStorage(grid, initialFe, r);
            active = r;
            h.runAfterDelay(warmup + samples + 2, () -> finish(h, level, r, null, ifaceList, null, null, initialFe, 1));
        });
    }

    private static void runInterfaceDirectedScenario(
            GameTestHelper h, String scenario, int count, boolean saturated) {
        ServerLevel level = h.getLevel();
        int warmup = warmupTicks(), samples = sampleTicks();
        var r = new Run(scenario, warmup, samples);
        var base = new BlockPos(4096, 64, 4096);
        forceArea(level, base, 2, 3, r);

        var inductionItem = BuiltInRegistries.ITEM.get(new ResourceLocation("appflux:induction_card"));
        var ifaceList = new ArrayList<OverloadedInterfaceBlockEntity>(count);
        int rows = Math.max(1, (count + 7) / 8);
        for (int row = 0; row < rows; row++) {
            var ctrlPos = base.offset(0, 1, row * 3);
            setTrackedBlockUpdate(level, ctrlPos, AEBlocks.CONTROLLER.block().defaultBlockState(), r);
            setTrackedBlockUpdate(level, ctrlPos.above(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), r);
        }

        for (int i = 0; i < count; i++) {
            int row = i / 8;
            int col = i % 8;
            var ipos = base.offset(col, 0, row * 3);
            var mpos = ipos.south();
            setTrackedBlockUpdate(level, ipos, ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState()
                    .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH), r);
            var iface = (OverloadedInterfaceBlockEntity) level.getBlockEntity(ipos);
            iface.getInterfaceLogic().getUpgrades().setItemDirect(0, new ItemStack(inductionItem));
            iface.invalidateInductionCardCache();
            iface.setInterfaceMode(OverloadedInterfaceBlockEntity.InterfaceMode.NORMAL);
            ifaceList.add(iface);

            var m = placeMachine(level, mpos, r, saturated, false);
            m.inputFace = Direction.NORTH;
            m.invalidateCaps();
            m.reviveCaps();
            r.machines.add(m);
        }

        h.runAfterDelay(50, () -> {
            var first = ifaceList.get(0);
            h.assertTrue(first.getMainNode().isActive(), "directed interface grid inactive");
            long initialFe = 100_000_000_000L;
            var mountedGrids = new ArrayList<appeng.api.networking.IGrid>();
            for (var iface : ifaceList) {
                var g = iface.getMainNode().getGrid();
                if (g != null && !mountedGrids.contains(g)) {
                    mountedGrids.add(g);
                    mountCountingStorage(g, initialFe, r);
                }
            }
            long totalInitial = initialFe * mountedGrids.size();
            active = r;
            h.runAfterDelay(warmup + samples + 2, () -> finish(h, level, r, null, ifaceList, null, null, totalInitial, 1));
        });
    }

    private static void runProviderWirelessScenario(
            GameTestHelper h, String scenario, int providers, int targetsPerProvider, boolean saturated) {
        ServerLevel level = h.getLevel();
        int warmup = warmupTicks(), samples = sampleTicks();
        var r = new Run(scenario, warmup, samples);
        var base = new BlockPos(4096, 64, 4096);
        forceArea(level, base, 5, 3, r);

        var gridAnchor = base.offset(2, 0, 2);
        setTrackedBlockUpdate(level, gridAnchor, AEBlocks.CONTROLLER.block().defaultBlockState(), r);
        setTrackedBlockUpdate(level, gridAnchor.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), r);
        var inductionItem = BuiltInRegistries.ITEM.get(new ResourceLocation("appflux:induction_card"));
        var providerList = new ArrayList<OverloadedPatternProviderBlockEntity>(providers);

        for (int idx = 0; idx < providers; idx++) {
            var ppos = gridAnchor.offset(1 + idx, 0, 0);
            setTrackedBlockUpdate(level, ppos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState(), r);
            var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(ppos);
            ((IUpgradeableObject) provider.getLogic()).getUpgrades().setItemDirect(0, new ItemStack(inductionItem));
            provider.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.WIRELESS);
            providerList.add(provider);

            var targetOrigin = base.offset(idx * 16, 0, 16);
            for (int i = 0; i < targetsPerProvider; i++) {
                var pos = targetOrigin.offset(i % 8, 0, i / 8);
                var m = placeMachine(level, pos, r, saturated, false);
                h.assertTrue(provider.addOrUpdateConnection(level.dimension(), pos, Direction.NORTH), "provider bind failed");
                r.machines.add(m);
            }
        }

        h.runAfterDelay(50, () -> {
            var first = providerList.get(0);
            h.assertTrue(first.getMainNode().isActive(), "provider grid inactive");
            var grid = first.getMainNode().getGrid();
            long initialFe = 100_000_000_000L;
            mountCountingStorage(grid, initialFe, r);
            active = r;
            h.runAfterDelay(warmup + samples + 2, () -> finish(h, level, r, null, null, providerList, null, initialFe, 1));
        });
    }

    private static void runControllerScenario(
            GameTestHelper h, String scenario, int targets, int activeTargets) {
        ServerLevel level = h.getLevel();
        int warmup = warmupTicks(), samples = sampleTicks();
        var r = new Run(scenario, warmup, samples);
        var base = new BlockPos(4096, 64, 4096);
        forceArea(level, base, 4, 4, r);

        var cpos = base.offset(2, 0, 2);
        setTrackedBlockUpdate(level, cpos, ModBlocks.ADVANCED_WIRELESS_OVERLOADED_CONTROLLER.get().defaultBlockState(), r);
        setTrackedBlockUpdate(level, cpos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), r);
        var controller = (AdvancedWirelessOverloadedControllerBlockEntity) level.getBlockEntity(cpos);
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "AllFeBench"));
        int freq = WirelessFrequencyManager.get().createFrequency(player, "AllFeBench_" + scenario, 0xffffff, FrequencySecurityLevel.PRIVATE, "").getId();
        controller.setFrequency(freq);

        var targetOrigin = base.offset(0, 0, 16);
        for (int i = 0; i < targets; i++) {
            var pos = targetOrigin.offset(i % 32, 0, i / 32);
            boolean sat = i >= activeTargets;
            var m = placeMachine(level, pos, r, sat, false);
            r.machines.add(m);
        }

        h.runAfterDelay(50, () -> {
            h.assertTrue(controller.getMainNode().isActive(), "controller grid inactive");
            var grid = controller.getMainNode().getGrid();
            long initialFe = 200_000_000_000L;
            mountCountingStorage(grid, initialFe, r);
            var registry = WirelessEnergyEndpoints.get(level.getServer());
            for (var m : r.machines) {
                var pos = m.getBlockPos();
                player.setPos(pos.getX(), pos.getY(), pos.getZ() - 1);
                h.assertTrue(registry.setBound(player, freq, level, pos, Direction.NORTH, true).equals("connected"), "controller bind failed");
            }
            r.cleanup.add(() -> {
                for (var m : r.machines) {
                    var pos = m.getBlockPos();
                    player.setPos(pos.getX(), pos.getY(), pos.getZ() - 1);
                    registry.setBound(player, freq, level, pos, Direction.NORTH, false);
                }
                controller.setFrequency(-1);
            });
            active = r;
            h.runAfterDelay(warmup + samples + 2, () -> finish(h, level, r, null, null, null, List.of(controller), initialFe, 1));
        });
    }

    private static WirelessEnergyTestMachine placeMachine(
            ServerLevel level, BlockPos pos, Run r, boolean saturated, boolean multiCallHighThroughput) {
        setTrackedBlock(level, pos, WirelessEnergyTestMachine.BLOCK.defaultBlockState(), r);
        var m = (WirelessEnergyTestMachine) level.getBlockEntity(pos);
        m.drain = !saturated;
        if (multiCallHighThroughput && !saturated) {
            m.instantTrash = true;
            m.receiveLimit = 100_000;
            m.actualLimit = 100_000;
        }
        if (saturated) {
            m.energy.prime(100_000);
        }
        m.duringSimulation = () -> r.totalSimulations++;
        final int[] lastReceived = {0};
        m.afterReceive = () -> {
            r.totalReceiveCalls++;
            int delta = m.received - lastReceived[0];
            lastReceived[0] = m.received;
            r.totalDelivered += delta;
        };
        return m;
    }

    private static CountingStorage mountCountingStorage(appeng.api.networking.IGrid grid, long initialFe, Run r) {
        var storage = new CountingStorage(initialFe);
        IStorageProvider provider = mounts -> mounts.mount(storage, 1000);
        grid.getStorageService().addGlobalStorageProvider(provider);
        r.storages.add(storage);
        r.cleanup.add(() -> grid.getStorageService().removeGlobalStorageProvider(provider));
        return storage;
    }

    private static void forceArea(ServerLevel level, BlockPos base, int chunksX, int chunksZ, Run r) {
        int cx0 = base.getX() >> 4;
        int cz0 = base.getZ() >> 4;
        for (int dx = 0; dx < chunksX; dx++) {
            for (int dz = 0; dz < chunksZ; dz++) {
                int cx = cx0 + dx;
                int cz = cz0 + dz;
                level.setChunkForced(cx, cz, true);
                level.getChunk(cx, cz);
                r.cleanup.add(() -> level.setChunkForced(cx, cz, false));
            }
        }
    }

    private static void finish(
            GameTestHelper h,
            ServerLevel level,
            Run r,
            List<OverloadedPowerSupplyBlockEntity> supplies,
            List<OverloadedInterfaceBlockEntity> interfaces,
            List<OverloadedPatternProviderBlockEntity> providers,
            List<AdvancedWirelessOverloadedControllerBlockEntity> controllers,
            long initialFe,
            int costMultiplier) {
        active = null;
        try {
            h.assertTrue(r.ticks == r.warmup + r.samples, "incomplete samples: " + r.ticks);
            long sampleDelivered = r.windowDelivered;
            long sampleSims = r.windowSimulations;
            long sampleReceives = r.windowReceiveCalls;
            long meSimExtracts = r.windowMeSim;
            long meModExtracts = r.windowMeExt;
            long meModInserts = r.windowMeIns;

            long remaining = r.storages.stream().mapToLong(s -> s.fe).sum();
            if (supplies != null) {
                for (var s : supplies) {
                    remaining += s.getSupplyLogic().getBufferedEnergy();
                    var node = s.getMainNode().getNode();
                    if (node != null && node.getGrid() != null) {
                        var escrow = node.getGrid().getService(WirelessEnergyGridService.class).escrow(node);
                        remaining += escrow.uncertain();
                    }
                }
            }
            if (interfaces != null) {
                for (var iface : interfaces) {
                    var node = iface.getMainNode().getNode();
                    if (node != null && node.getGrid() != null) {
                        var escrow = node.getGrid().getService(WirelessEnergyGridService.class).escrow(node);
                        remaining += escrow.available() + escrow.uncertain();
                    }
                }
            }
            if (providers != null) {
                for (var provider : providers) {
                    var node = provider.getMainNode().getNode();
                    if (node != null && node.getGrid() != null) {
                        var escrow = node.getGrid().getService(WirelessEnergyGridService.class).escrow(node);
                        remaining += escrow.available() + escrow.uncertain();
                    }
                }
            }
            if (controllers != null) {
                for (var c : controllers) {
                    var node = c.getMainNode().getNode();
                    if (node != null && node.getGrid() != null) {
                        var escrow = node.getGrid().getService(WirelessEnergyGridService.class).escrow(node);
                        remaining += escrow.available() + escrow.uncertain();
                    }
                }
            }
            long expectedConsumed = r.totalDelivered * costMultiplier;
            h.assertTrue(remaining + expectedConsumed == initialFe,
                    "FE conservation failed (" + r.scenario + "): remaining=" + remaining
                            + " consumed=" + expectedConsumed + " initial=" + initialFe);

            var report = new LinkedHashMap<String, Object>();
            report.put("scenario", r.scenario);
            report.put("warmupTicks", r.warmup);
            report.put("sampleTicks", r.samples);
            report.put("tickMs", stats(r.tickNanos));
            report.put("postTickMs", stats(r.postNanos));
            report.put("meanTickAllocatedBytes", Arrays.stream(r.tickBytes).average().orElse(0));
            report.put("gcCollections", gc(false) - r.gcCount);
            report.put("gcMillis", gc(true) - r.gcMs);
            report.put("sampleDeliveredFePerTick", sampleDelivered / (double) r.samples);
            report.put("sampleSimulationsPerTick", sampleSims / (double) r.samples);
            report.put("sampleReceiveCallsPerTick", sampleReceives / (double) r.samples);
            report.put("meSimulateExtractsTotal", meSimExtracts);
            report.put("meModulateExtractsTotal", meModExtracts);
            report.put("meModulateInsertsTotal", meModInserts);
            if (r.wakeTick >= 0) {
                report.put("wakeFirst30TicksDeliveredFe", r.wakeWindowDelivered);
            }

            ALL_REPORTS.add(report);
            String reportPath = System.getProperty("ae2lt.allFeBench.report", "");
            if (!reportPath.isEmpty()) {
                var path = Path.of(reportPath);
                Files.createDirectories(path.toAbsolutePath().getParent());
                Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(ALL_REPORTS));
            }
            System.out.println("ALL_FE_BENCH_PASS " + new GsonBuilder().create().toJson(report));
            h.succeed();
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            for (var c : r.cleanup) {
                try {
                    c.run();
                } catch (RuntimeException ignored) {
                }
            }
            for (var pos : r.placedBlocks) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
            }
            PowerTelemetry.clear();
        }
    }

    private static Map<String, Object> stats(long[] data) {
        var sorted = data.clone();
        Arrays.sort(sorted);
        var result = new LinkedHashMap<String, Object>();
        result.put("mean", Arrays.stream(data).average().orElse(0) / 1e6);
        result.put("p50", sorted[(int) Math.ceil(sorted.length * 0.50) - 1] / 1e6);
        result.put("p95", sorted[(int) Math.ceil(sorted.length * 0.95) - 1] / 1e6);
        result.put("p99", sorted[(int) Math.ceil(sorted.length * 0.99) - 1] / 1e6);
        result.put("max", sorted[sorted.length - 1] / 1e6);
        return result;
    }
}
