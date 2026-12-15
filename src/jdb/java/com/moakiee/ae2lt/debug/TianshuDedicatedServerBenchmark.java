package com.moakiee.ae2lt.debug;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.cells.ICellWorkbenchItem;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.crafting.CraftingPlan;

import com.moakiee.ae2lt.block.TianshuSupercomputerControllerBlock;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanner;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;

/**
 * 20 TPS rate-limited dedicated server stress benchmark for Tianshu CPU post-order scheduling
 * and ordinary {@code PatternProviderBlockEntity} dispatch under five background-load tiers.
 *
 * <p>Mirrors {@link ProviderDedicatedServerBenchmark} and implements Layer 4 of
 * {@code docs/scheduling/tianshu/acceptance-and-stress.md}.</p>
 */
@EventBusSubscriber(modid = "ae2lt")
public final class TianshuDedicatedServerBenchmark {
    private static final boolean ENABLED = Boolean.getBoolean("ae2lt.tianshu.dedicatedBench");
    private static final String SCENARIO = System.getProperty("ae2lt.tianshu.scenario", "S1")
            .toUpperCase(Locale.ROOT);
    private static final boolean NORMAL_BATCH = Boolean.getBoolean("ae2lt.tianshu.normalBatch");
    private static final double BG_MS = Double.parseDouble(System.getProperty("ae2lt.tianshu.bgMs", "10.0"));
    private static final int PROVIDERS = Integer.getInteger("ae2lt.tianshu.providers", 32);
    private static final boolean WIRELESS = SCENARIO.equals("S3");
    private static final int TARGETS = Integer.getInteger("ae2lt.tianshu.targets", 64);
    private static final int BLOCKED_JOBS = Integer.getInteger("ae2lt.tianshu.blockedJobs", 40);
    private static final int FAST_JOBS = Integer.getInteger("ae2lt.tianshu.fastJobs", 8);
    private static final int SETUP_TICKS = Integer.getInteger("ae2lt.tianshu.setupTicks", 120);
    private static final int CONTROL_TICKS = Integer.getInteger("ae2lt.tianshu.controlTicks", 1200);
    private static final int WARMUP_TICKS = Integer.getInteger("ae2lt.tianshu.warmupTicks", 200);
    private static final int SAMPLE_TICKS = Integer.getInteger("ae2lt.tianshu.sampleTicks", 1400);
    private static final int TPS_WINDOW = 1200;
    private static final int TPS_STEP = 100;

    private static final Item[] RECIPE_POOL = {
            Items.COBBLESTONE, Items.STONE, Items.GRANITE, Items.DIORITE, Items.ANDESITE,
            Items.DEEPSLATE, Items.COBBLED_DEEPSLATE, Items.CALCITE, Items.TUFF, Items.SANDSTONE,
            Items.RED_SANDSTONE, Items.NETHERRACK, Items.BASALT, Items.BLACKSTONE, Items.END_STONE,
            Items.OAK_LOG, Items.SPRUCE_LOG, Items.BIRCH_LOG, Items.JUNGLE_LOG, Items.ACACIA_LOG,
            Items.DARK_OAK_LOG, Items.MANGROVE_LOG, Items.CHERRY_LOG, Items.COAL, Items.CHARCOAL,
            Items.RAW_IRON, Items.RAW_COPPER, Items.RAW_GOLD, Items.IRON_INGOT, Items.COPPER_INGOT,
            Items.GOLD_INGOT, Items.NETHERITE_SCRAP, Items.DIAMOND, Items.EMERALD, Items.LAPIS_LAZULI,
            Items.REDSTONE, Items.QUARTZ, Items.AMETHYST_SHARD, Items.CLAY_BALL, Items.BRICK,
            Items.NETHER_BRICK, Items.FLINT, Items.PRISMARINE_SHARD, Items.PRISMARINE_CRYSTALS,
            Items.GLOWSTONE_DUST, Items.BLAZE_POWDER, Items.MAGMA_CREAM, Items.SLIME_BALL,
            Items.BONE, Items.STRING, Items.FEATHER, Items.LEATHER, Items.PAPER, Items.BOOK
    };

    private static State state;

    private TianshuDedicatedServerBenchmark() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (!ENABLED) return;
        var server = event.getServer();
        var level = server.overworld();
        var origin = new BlockPos(0, 72, 0);
        for (int cx = -2; cx <= 3; cx++) {
            for (int cz = -2; cz <= 3; cz++) {
                level.setChunkForced(cx, cz, true);
            }
        }
        state = setupWorld(level, origin);
        System.out.printf(Locale.ROOT,
                "TIANSHU_DEDICATED_BENCH_START scenario=%s normalBatch=%s bgMs=%.1f providers=%d blockedJobs=%d fastJobs=%d "
                        + "setup=%d control=%d warmup=%d sample=%d%n",
                SCENARIO, NORMAL_BATCH, BG_MS, state.providers.size(), BLOCKED_JOBS, FAST_JOBS,
                SETUP_TICKS, CONTROL_TICKS, WARMUP_TICKS, SAMPLE_TICKS);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerTickPre(ServerTickEvent.Pre event) {
        if (!ENABLED || state == null || state.finished) return;
        if (state.bgNanos > 0L) {
            long deadline = System.nanoTime() + state.bgNanos;
            while (System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerTickWork(ServerTickEvent.Pre event) {
        if (!ENABLED || state == null || state.finished) return;
        var server = event.getServer();
        var s = state;
        int tick = s.tick++;
        var ring = server.getTickTimesNanos();
        long prevTickNanos = ring[Math.floorMod(server.getTickCount() - 1, ring.length)];

        // Phase 0: let Tianshu multiblock & AE2 grid form cleanly, pre-stock inputs, and warm classloading.
        if (tick < SETUP_TICKS) {
            if (tick == 10) {
                s.controller.scanNow();
            } else if (tick == 60) {
                prestockAndWarmClassload(s);
            } else if (tick == 65) {
                clearWarmupClassloadJob(s);
            }
            return;
        }

        // Phase 1: control period (formed Tianshu + active AE2 grid, no active crafting orders).
        int cTick = tick - SETUP_TICKS;
        if (cTick < CONTROL_TICKS) {
            if (cTick == 0) {
                if (!s.controller.isFormed() || s.controller.getGrid() == null) {
                    throw new IllegalStateException("Tianshu controller or AE2 grid not ready at control start");
                }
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

        // Phase 2 & 3: warmup + steady work.
        int wTick = cTick - CONTROL_TICKS;
        int totalWork = WARMUP_TICKS + SAMPLE_TICKS;
        if (wTick > 0 && wTick <= totalWork) {
            if (wTick <= WARMUP_TICKS) {
                s.warmupTimes[wTick - 1] = prevTickNanos;
            } else {
                s.steadyTimes[wTick - WARMUP_TICKS - 1] = prevTickNanos;
                long nowAlloc = s.bean.getThreadAllocatedBytes(s.threadId);
                s.steadyAlloc[wTick - WARMUP_TICKS - 1] = Math.max(0L, nowAlloc - s.prevAllocBytes);
                s.prevAllocBytes = nowAlloc;
            }
        }
        if (wTick >= WARMUP_TICKS && wTick <= totalWork) {
            s.steadyWallNanos[wTick - WARMUP_TICKS] = System.nanoTime();
        }

        if (wTick < totalWork) {
            if (wTick == 0) {
                long subStart = System.nanoTime();
                submitScenarioOrders(s);
                s.submitOrderNanos = System.nanoTime() - subStart;
                s.prevAllocBytes = s.bean.getThreadAllocatedBytes(s.threadId);
                s.gcStart = gcSnapshot();
            }
            if (wTick == WARMUP_TICKS) {
                s.prevAllocBytes = s.bean.getThreadAllocatedBytes(s.threadId);
                s.gcStart = gcSnapshot();
            }
            long stepStart = System.nanoTime();
            stepExternalMachines(s, wTick);
            if (wTick >= WARMUP_TICKS) {
                s.steadyStepNanos[wTick - WARMUP_TICKS] = System.nanoTime() - stepStart;
            }
            return;
        }

        s.finished = true;
        reportAndHalt(server, s);
    }

    private static State setupWorld(ServerLevel level, BlockPos origin) {
        // Place formed 7x7x7 Tianshu multiblock with Multidimensional core (16,384 dispatch budget).
        var cpuPos = origin.offset(0, 2, 0);
        var facing = Direction.NORTH;
        for (int x = 0; x < 7; x++) {
            for (int y = 0; y < 7; y++) {
                for (int z = 0; z < 7; z++) {
                    var local = new BlockPos(x, y, z);
                    var blockState = switch (TianshuMultiblockTemplate.roleAt(local)) {
                        case CASING -> ModBlocks.TIANSHU_SUPERCOMPUTER_CASING.get().defaultBlockState();
                        case COOLING -> ModBlocks.PHASE_CHANGE_COOLING_UNIT.get().defaultBlockState();
                        case GLASS -> ModBlocks.TIANSHU_SUPERCOMPUTER_GLASS.get().defaultBlockState();
                        case CONTROLLER -> ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get().defaultBlockState()
                                .setValue(TianshuSupercomputerControllerBlock.FACING, facing);
                        case PORT_CANDIDATE -> (local.equals(TianshuMultiblockTemplate.LOWER_PORT)
                                ? ModBlocks.TIANSHU_SUPERCOMPUTER_PORT.get()
                                : ModBlocks.PHASE_CHANGE_COOLING_UNIT.get()).defaultBlockState();
                        case CORE_RESERVED -> (local.equals(new BlockPos(3, 3, 3))
                                ? ModBlocks.MULTIDIMENSIONAL_SUPERCOMPUTING_UNIT.get()
                                : ModBlocks.TIANSHU_BLANK_UNIT.get()).defaultBlockState();
                        case IGNORED -> Blocks.AIR.defaultBlockState();
                    };
                    level.setBlockAndUpdate(TianshuMultiblockScanner.worldPos(cpuPos, local, facing), blockState);
                }
            }
        }

        var portPos = TianshuMultiblockScanner.worldPos(cpuPos, TianshuMultiblockTemplate.LOWER_PORT, facing);
        var ctrlBase = portPos.below();

        // 7-block OverloadedController spine (valid AE2 7x1x1 controller; up to 56 channel-safe provider slots).
        for (int dx = -3; dx <= 3; dx++) {
            level.setBlockAndUpdate(ctrlBase.offset(dx, 0, 0),
                    ModBlocks.OVERLOADED_CONTROLLER.get().defaultBlockState());
        }
        level.setBlockAndUpdate(ctrlBase.offset(-3, -1, 0), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = ctrlBase.offset(-2, -1, 0);
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        var controller = (TianshuSupercomputerControllerBlockEntity) level.getBlockEntity(cpuPos);
        controller.setAdaptiveBatchNormalProvidersEnabled(NORMAL_BATCH);
        if (WIRELESS) return setupWireless(level, ctrlBase, controller);

        int targetProviders = SCENARIO.equals("S2")
                ? Math.min(56, Math.max(BLOCKED_JOBS + FAST_JOBS, 16))
                : Math.min(56, Math.max(1, PROVIDERS));

        var providers = new ArrayList<ProviderEndpoint>(targetProviders);
        int placed = 0;
        for (int dx = -3; dx <= 3 && placed < targetProviders; dx++) {
            for (int side : new int[] {-1, 1}) {
                for (int dist = 1; dist <= 4 && placed < targetProviders; dist++) {
                    var pPos = ctrlBase.offset(dx, 0, side * dist);
                    var mPos = pPos.below();
                    level.setBlockAndUpdate(pPos, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                            .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.DOWN));
                    level.setBlockAndUpdate(mPos, Blocks.BARREL.defaultBlockState());
                    var providerBe = (PatternProviderBlockEntity) level.getBlockEntity(pPos);
                    var machine = (Container) level.getBlockEntity(mPos);
                    machine.clearContent();
                    boolean slowBlocked = SCENARIO.equals("S2") && placed < BLOCKED_JOBS;
                    if (slowBlocked) {
                        // Fill every slot except slot 0 so barrel fills quickly and exercises blocked polling.
                        for (int slot = 1; slot < machine.getContainerSize(); slot++) {
                            machine.setItem(slot, new ItemStack(Items.DIRT, 64));
                        }
                    }
                    int pairIdx = SCENARIO.equals("S2") ? placed : 0;
                    Item inItem = RECIPE_POOL[(pairIdx * 2) % RECIPE_POOL.length];
                    Item outItem = RECIPE_POOL[(pairIdx * 2 + 1) % RECIPE_POOL.length];
                    var encoded = PatternDetailsHelper.encodeProcessingPattern(
                            List.of(new GenericStack(AEItemKey.of(inItem), 1)),
                            List.of(new GenericStack(AEItemKey.of(outItem), 1)));
                    providerBe.getLogic().getPatternInv().setItemDirect(0, encoded);
                    providerBe.getLogic().updatePatterns();
                    providers.add(new ProviderEndpoint(providerBe, machine, inItem, outItem, slowBlocked));
                    placed++;
                }
            }
        }

        return new State(controller, providers, (long) (BG_MS * 1_000_000.0));
    }

    private static State setupWireless(ServerLevel level, BlockPos base, TianshuSupercomputerControllerBlockEntity controller) {
        if (PROVIDERS < 1 || PROVIDERS > 7 || TARGETS < 1 || TARGETS > 1024 || PROVIDERS * TARGETS > 4096
                || SAMPLE_TICKS < TPS_WINDOW || CONTROL_TICKS < 100 || WARMUP_TICKS < 1 || SETUP_TICKS < 70) {
            throw new IllegalArgumentException("Invalid S3 topology or measurement duration");
        }
        var state = new State(controller, new ArrayList<>(), (long) (BG_MS * 1_000_000.0));
        for (int line = 0; line < PROVIDERS; line++) {
            var pos = base.offset(line - 3, 0, 1);
            level.setBlockAndUpdate(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState());
            level.setBlockAndUpdate(pos.south(), ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState());
            var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(pos);
            var collector = (OverloadedInterfaceBlockEntity) level.getBlockEntity(pos.south());
            provider.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.WIRELESS);
            provider.setWirelessDispatchMode(OverloadedPatternProviderBlockEntity.WirelessDispatchMode.EVEN_DISTRIBUTION);
            provider.setWirelessSpeedMode(OverloadedPatternProviderBlockEntity.WirelessSpeedMode.FAST);
            provider.setAdaptiveBatchEnabled(true);
            provider.setReturnMode(OverloadedPatternProviderBlockEntity.ReturnMode.OFF);
            var input = AEItemKey.of(RECIPE_POOL[line * 2]);
            var output = AEItemKey.of(RECIPE_POOL[line * 2 + 1]);
            provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(input, 1)), List.of(new GenericStack(output, 1))));
            provider.getLogic().updatePatterns();
            collector.setInterfaceMode(OverloadedInterfaceBlockEntity.InterfaceMode.WIRELESS);
            collector.setIOSpeedMode(OverloadedInterfaceBlockEntity.IOSpeedMode.FAST);
            collector.setExportMode(OverloadedInterfaceBlockEntity.ExportMode.OFF);
            collector.setImportMode(OverloadedInterfaceBlockEntity.ImportMode.AUTO);
            var filter = new ItemStack(ModItems.OVERLOADED_FILTER_COMPONENT.get());
            ((ICellWorkbenchItem) filter.getItem()).getConfigInventory(filter).setStack(0, new GenericStack(output, 1));
            collector.getFilterInv().setItemDirect(0, filter);
            var machines = new Container[TARGETS];
            for (int index = 0; index < TARGETS; index++) {
                int ordinal = line * TARGETS + index;
                var target = new BlockPos(ordinal % 64 - 16, 88, ordinal / 64 - 16);
                level.setBlockAndUpdate(target, Blocks.BARREL.defaultBlockState());
                var machine = (Container) level.getBlockEntity(target);
                for (int slot = 1; slot < machine.getContainerSize(); slot++) {
                    machine.setItem(slot, new ItemStack(Items.DIRT, 64));
                }
                machines[index] = machine;
                if (!provider.addOrUpdateConnection(level.dimension(), target, Direction.UP)
                        || !collector.addOrUpdateConnection(new OverloadedInterfaceBlockEntity.WirelessConnection(
                        level.dimension(), target, Direction.DOWN))) throw new IllegalStateException("Wireless binding failed");
            }
            state.providers.add(new ProviderEndpoint(provider, machines[0], input.getItem(), output.getItem(), false));
            state.lines.add(new WirelessLine(collector, input, output, machines, new long[TARGETS]));
        }
        return state;
    }

    private static void prestockAndWarmClassload(State s) {
        var grid = s.controller.getGrid();
        if (grid == null) return;
        var storage = grid.getStorageService().getInventory();
        long orderCopies = 200_000_000L;
        if (WIRELESS || SCENARIO.equals("S2")) {
            for (var ep : s.providers) {
                storage.insert(AEItemKey.of(ep.inputItem), orderCopies, Actionable.MODULATE, IActionSource.empty());
            }
        } else {
            var first = s.providers.getFirst();
            storage.insert(AEItemKey.of(first.inputItem), orderCopies, Actionable.MODULATE, IActionSource.empty());
        }
        if (WIRELESS) return;
        // Trigger one-time JVM classloading of TimeWheelCraftingCPU/Logic/ExecutionInputAllocator
        // during setupTicks (well before the 1,200-tick control period) so coldTick measures genuine
        // first-dispatch scheduling latency rather than first-ever JVM bytecode loading.
        var first = s.providers.getFirst();
        var patterns = first.provider.getLogic().getAvailablePatterns();
        if (!patterns.isEmpty()) {
            var pattern = patterns.getFirst();
            var inKey = AEItemKey.of(first.inputItem);
            var outKey = AEItemKey.of(first.outputItem);
            var used = new KeyCounter();
            used.add(inKey, 1L);
            var warmPlan = new CraftingPlan(new GenericStack(outKey, 1L), 64L,
                    false, false, used, new KeyCounter(), new KeyCounter(), Map.of(pattern, 1L));
            s.controller.getTimeWheelCraftingCpuPool().submitJob(grid, warmPlan, IActionSource.empty(), null);
        }
    }

    private static void clearWarmupClassloadJob(State s) {
        if (WIRELESS) return;
        s.controller.getTimeWheelCraftingCpuPool().cancelAll();
        var first = s.providers.getFirst();
        first.machine.clearContent();
        var grid = s.controller.getGrid();
        if (grid != null) {
            grid.getStorageService().getInventory().insert(
                    AEItemKey.of(first.inputItem), 1L, Actionable.MODULATE, IActionSource.empty());
        }
    }

    private static void submitScenarioOrders(State s) {
        var grid = s.controller.getGrid();
        var pool = s.controller.getTimeWheelCraftingCpuPool();
        long orderCopies = 200_000_000L;

        if (WIRELESS || SCENARIO.equals("S2")) {
            for (var ep : s.providers) {
                var patterns = ep.provider.getLogic().getAvailablePatterns();
                if (WIRELESS && (patterns.size() != 1 || !ep.provider.getMainNode().isActive())) {
                    throw new IllegalStateException("Wireless provider not ready");
                }
                if (patterns.isEmpty()) continue;
                var pattern = patterns.getFirst();
                var inKey = AEItemKey.of(ep.inputItem);
                var outKey = AEItemKey.of(ep.outputItem);
                var used = new KeyCounter();
                used.add(inKey, orderCopies);
                var plan = new CraftingPlan(new GenericStack(outKey, orderCopies), 1024L,
                        false, false, used, new KeyCounter(), new KeyCounter(), Map.of(pattern, orderCopies));
                var res = pool.submitJob(grid, plan, IActionSource.empty(), null);
                if (!res.successful()) {
                    throw new IllegalStateException("Failed to submit " + SCENARIO + " job: " + res);
                }
            }
        } else {
            // S1 (and fallback): one massive high-compute order across all ordinary providers.
            var first = s.providers.getFirst();
            IPatternDetails pattern = first.provider.getLogic().getAvailablePatterns().getFirst();
            var inKey = AEItemKey.of(first.inputItem);
            var outKey = AEItemKey.of(first.outputItem);
            var used = new KeyCounter();
            used.add(inKey, orderCopies);
            var plan = new CraftingPlan(new GenericStack(outKey, orderCopies), 1024L,
                    false, false, used, new KeyCounter(), new KeyCounter(), Map.of(pattern, orderCopies));
            var res = pool.submitJob(grid, plan, IActionSource.empty(), null);
            if (!res.successful()) {
                throw new IllegalStateException("Failed to submit S1 job: " + res);
            }
        }
    }

    private static void stepExternalMachines(State s, int wTick) {
        if (WIRELESS) {
            for (var line : s.lines) {
                if (!line.collector.getMainNode().isActive()) throw new IllegalStateException("Inactive interface");
                for (int index = 0; index < line.machines.length; index++) {
                    var machine = line.machines[index];
                    var stack = machine.getItem(0);
                    if (!line.input.matches(stack)) continue;
                    int count = stack.getCount();
                    machine.setItem(0, line.output.toStack(count));
                    if (wTick >= WARMUP_TICKS) {
                        line.processed[index] += count;
                        s.steadyFastCompleted += count;
                    } else s.warmupCompleted += count;
                }
            }
            return;
        }
        var storage = s.controller.getGrid().getStorageService().getInventory();
        for (var ep : s.providers) {
            if (ep.slowBlocked && wTick % 25 != 0) {
                continue;
            }
            var inv = ep.machine;
            int slots = ep.slowBlocked ? 1 : inv.getContainerSize();
            long converted = 0L;
            for (int slot = 0; slot < slots; slot++) {
                var stack = inv.getItem(slot);
                if (!stack.isEmpty() && stack.is(ep.inputItem)) {
                    int take = ep.slowBlocked ? Math.min(1, stack.getCount()) : stack.getCount();
                    stack.shrink(take);
                    inv.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
                    converted += take;
                }
            }
            if (converted > 0L) {
                storage.insert(AEItemKey.of(ep.outputItem), converted, Actionable.MODULATE, IActionSource.empty());
                if (wTick >= WARMUP_TICKS) {
                    if (ep.slowBlocked) s.steadyBlockedCompleted += converted;
                    else s.steadyFastCompleted += converted;
                } else {
                    s.warmupCompleted += converted;
                }
            }
        }
    }

    private static void reportAndHalt(MinecraftServer server, State s) {
        long[] controlSorted = s.controlTimes.clone();
        long[] steadySorted = s.steadyTimes.clone();
        Arrays.sort(controlSorted);
        Arrays.sort(steadySorted);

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
        double warmupMean = Arrays.stream(s.warmupTimes).average().orElse(0.0) / 1e6;
        double warmupMax = Arrays.stream(s.warmupTimes).max().orElse(0L) / 1e6;
        double bytesMean = Arrays.stream(s.steadyAlloc).average().orElse(0.0);
        int sendListTotal = 0;
        for (var ep : s.providers) {
            sendListTotal += ((com.moakiee.ae2lt.mixin.PatternProviderLogicAccessor) ep.provider.getLogic())
                    .getSendList().size();
        }
        boolean poolBatchEnabled = s.controller.getTimeWheelCraftingCpuPool().isNormalProviderAdaptiveBatchEnabled();
        int activeJobsEnd = s.controller.getTimeWheelCraftingCpuPool().getActiveCpus().size();

        var gcEnd = gcSnapshot();
        long gcCount = gcEnd[0] - s.gcStart[0];
        long gcPauseMs = gcEnd[1] - s.gcStart[1];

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
        if (over100 > 0) violations.add("over100=" + over100);
        if (s.steadyFastCompleted <= 0L) violations.add("noFastProgress");
        if (WIRELESS) {
            var stats = s.lines.stream().flatMapToLong(line -> Arrays.stream(line.processed)).summaryStatistics();
            var pool = s.controller.getTimeWheelCraftingCpuPool();
            long waiting = 0;
            long input = 0;
            long output = 0;
            for (var line : s.lines) {
                waiting += pool.getRequestedAmount(line.output);
                for (var machine : line.machines) {
                    var stack = machine.getItem(0);
                    if (line.input.matches(stack)) input += stack.getCount();
                    if (line.output.matches(stack)) output += stack.getCount();
                }
            }
            long pending = waiting - input;
            long completed = s.warmupCompleted + s.steadyFastCompleted;
            if (stats.getMin() == 0) violations.add("starved");
            if (pending < output || pending > completed || activeJobsEnd != PROVIDERS) violations.add("accounting");
            double tps = Math.min(20.0, SAMPLE_TICKS * 1e9 / (s.steadyWallNanos[SAMPLE_TICKS] - s.steadyWallNanos[0]));
            System.out.printf(Locale.ROOT, "TIANSHU_WIRELESS targets=%d tps=%.3f perTick=%.2f minTarget=%.2f "
                            + "maxTarget=%.2f completed=%d returned=%d pending=%d input=%d output=%d%n",
                    stats.getCount(), tps, (double) s.steadyFastCompleted / SAMPLE_TICKS,
                    (double) stats.getMin() / SAMPLE_TICKS, (double) stats.getMax() / SAMPLE_TICKS,
                    completed, completed - pending, pending, input, output);
        }

        var topSlow = new StringBuilder();
        var topIdx = new Integer[SAMPLE_TICKS];
        for (int i = 0; i < SAMPLE_TICKS; i++) topIdx[i] = i;
        Arrays.sort(topIdx, (a, b) -> Long.compare(s.steadyTimes[b], s.steadyTimes[a]));
        for (int i = 0; i < Math.min(3, SAMPLE_TICKS); i++) {
            int idx = topIdx[i];
            if (i > 0) topSlow.append(',');
            topSlow.append(String.format(Locale.ROOT, "t%d=%.2fms(step=%.2fms,alloc=%dKB)",
                    WARMUP_TICKS + idx, s.steadyTimes[idx] / 1e6, s.steadyStepNanos[idx] / 1e6,
                    s.steadyAlloc[idx] / 1024L));
        }
        double stepMean = Arrays.stream(s.steadyStepNanos).average().orElse(0.0) / 1e6;

        System.out.printf(Locale.ROOT,
                "TIANSHU_DEDICATED_BENCH scenario=%s normalBatch=%s(pool=%s) tier=%s bgTarget=%.1f providers=%d "
                        + "bgMean=%.3f bgP99=%.3f controlTps=%.2f "
                        + "workMean=%.3f workP95=%.3f workP99=%.3f workMax=%.3f "
                        + "meanDelta=%.3f(lim=%.1f) p99Delta=%.3f(lim=%.1f) stepMean=%.3f "
                        + "over50=%d over100=%d coldTick=%.3f(submit=%.2f) coldDelta=%.3f warmupMean=%.3f warmupMax=%.3f "
                        + "minTps1200=%.2f windowsBelow20=%d/%d longestDropWin=%d "
                        + "warmupDone=%d steadyFast=%d steadyBlocked=%d activeJobs=%d sendList=%d "
                        + "bytesMean=%.0f gcCount=%d gcPauseMs=%d topSlow=[%s] violations=%s%n",
                SCENARIO, NORMAL_BATCH, poolBatchEnabled, tier, BG_MS, s.providers.size(),
                bgMean, bgP99, controlTps,
                workMean, workP95, workP99, workMax,
                meanDelta, meanLimit, p99Delta, p99Limit, stepMean,
                over50, over100, coldTick, s.submitOrderNanos / 1e6, coldDelta, warmupMean, warmupMax,
                minWindowTps, windowsBelow20, totalWindows, longestDrop,
                s.warmupCompleted, s.steadyFastCompleted, s.steadyBlockedCompleted, activeJobsEnd, sendListTotal,
                bytesMean, gcCount, gcPauseMs, topSlow, violations);

        server.halt(false);
    }

    private static long[] gcSnapshot() {
        long count = 0L;
        long timeMs = 0L;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            long c = gc.getCollectionCount();
            long t = gc.getCollectionTime();
            if (c > 0) count += c;
            if (t > 0) timeMs += t;
        }
        return new long[] {count, timeMs};
    }

    private record WirelessLine(OverloadedInterfaceBlockEntity collector, AEItemKey input, AEItemKey output,
                                Container[] machines, long[] processed) {}

    private record ProviderEndpoint(
            PatternProviderBlockEntity provider,
            Container machine,
            Item inputItem,
            Item outputItem,
            boolean slowBlocked) {}

    private static final class State {
        final TianshuSupercomputerControllerBlockEntity controller;
        final List<ProviderEndpoint> providers;
        final List<WirelessLine> lines = new ArrayList<>();
        final long bgNanos;
        final com.sun.management.ThreadMXBean bean;
        final long threadId;
        final long[] controlTimes = new long[CONTROL_TICKS];
        final long[] warmupTimes = new long[WARMUP_TICKS];
        final long[] steadyTimes = new long[SAMPLE_TICKS];
        final long[] steadyStepNanos = new long[SAMPLE_TICKS];
        final long[] steadyWallNanos = new long[SAMPLE_TICKS + 1];
        final long[] steadyAlloc = new long[SAMPLE_TICKS];
        long controlStartWall;
        long controlEndWall;
        long submitOrderNanos;
        long prevAllocBytes;
        long[] gcStart = {0L, 0L};
        long warmupCompleted;
        long steadyFastCompleted;
        long steadyBlockedCompleted;
        int tick;
        boolean finished;

        State(TianshuSupercomputerControllerBlockEntity controller,
              List<ProviderEndpoint> providers,
              long bgNanos) {
            this.controller = controller;
            this.providers = providers;
            this.bgNanos = bgNanos;
            this.bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
            this.threadId = Thread.currentThread().threadId();
        }
    }
}
