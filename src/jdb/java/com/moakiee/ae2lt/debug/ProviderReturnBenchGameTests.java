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

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessSpeedMode;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.registry.ModBlocks;

/**
 * Isolated single-variable return benchmark:
 * 1) filtered vs unfiltered on the exact same empty 27-slot barrels,
 * 2) multi-byproduct filtered return with unlisted filler and idle barrels.
 */
@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class ProviderReturnBenchGameTests {
    @GameTest(templateNamespace = "ae2lt_io", template = "wireless_io_empty", timeoutTicks = 1400)
    public static void returnFilterAndByproductOverhead(GameTestHelper helper) {
        boolean fast = Boolean.getBoolean("ae2lt.provider.fast");
        int count = 32;
        int phaseWarmup = 40;
        int phaseSample = 200;
        int phaseIdle = 12;
        int perMachine = 32;
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().getId();
        var level = helper.getLevel();
        var server = level.getServer();

        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        helper.setBlock(pos.west(), AEBlocks.DRIVE.block());
        var drive = (DriveBlockEntity) level.getBlockEntity(helper.absolutePos(pos.west()));
        for (int slot = 0; slot < 4; slot++) {
            drive.getInternalInventory().setItemDirect(slot, AEItems.ITEM_CELL_256K.stack());
        }
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        provider.setProviderMode(ProviderMode.WIRELESS);
        provider.setWirelessSpeedMode(fast ? WirelessSpeedMode.FAST : WirelessSpeedMode.NORMAL);
        provider.setAdaptiveBatchEnabled(true);
        provider.setReturnMode(ReturnMode.AUTO);

        var machines = new ArrayList<Container>();
        for (int i = 0; i < count; i++) {
            var machinePos = new BlockPos(2 + i % 8, 2, 4 + i / 8);
            helper.setBlock(machinePos, Blocks.BARREL);
            var target = helper.absolutePos(machinePos);
            machines.add((Container) level.getBlockEntity(target));
            helper.assertTrue(provider.addOrUpdateConnection(level.dimension(), target, Direction.NORTH),
                    "wireless binding failed");
        }
        var logic = (OverloadedPatternProviderLogic) provider.getLogic();
        var cobble = AEItemKey.of(Items.COBBLESTONE);
        var stone = AEItemKey.of(Items.STONE);
        var nugget = AEItemKey.of(Items.IRON_NUGGET);
        var singleInputs = new KeyCounter[] {new KeyCounter()};
        singleInputs[0].add(cobble, 1);
        var multiInputs = new KeyCounter[] {new KeyCounter()};
        multiInputs[0].add(cobble, 2);
        var singlePattern = PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(cobble, 1)}, new GenericStack[]{new GenericStack(stone, 1)});
        var multiPattern = PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(cobble, 2)},
                new GenericStack[]{new GenericStack(stone, 1), new GenericStack(nugget, 1)});

        String[] names = {"single_filtered", "single_unfiltered", "multi_byproduct_filler"};
        boolean[] filterFlags = {true, false, true};
        int[] stage = {0};
        int[] stageStartTick = {-1};
        int[] stageWaitIdle = {0};
        long[] producedStone = {0};
        long[] producedNugget = {0};
        long[] accepted = {0};
        int[] finalProd = {0};
        int[] observed = {0};
        int[] stageProduction = new int[phaseSample];
        int[] stageLatency = new int[phaseSample];
        long[] stageDispatch = new long[phaseSample];
        long[] stageAlloc = new long[phaseSample];
        long[] stageTickNanos = new long[phaseSample];

        Runnable configureStage = () -> {
            int s = stage[0];
            stored(provider, Items.STONE, Actionable.MODULATE);
            stored(provider, Items.IRON_NUGGET, Actionable.MODULATE);
            stored(provider, Items.DIRT, Actionable.MODULATE);
            for (var inv : machines) {
                inv.clearContent();
                if (s == 2) {
                    // 19 unlisted filler slots leave 8 working slots (max 512 cobble -> 4+4 output stacks).
                    for (int slot = 2; slot < 21; slot++) {
                        inv.setItem(slot, new ItemStack(Items.DIRT, 64));
                    }
                }
            }
            provider.setFilteredImport(filterFlags[s]);
            provider.getExposedPatternInventory().setItemDirect(0, s == 2 ? multiPattern.copy() : singlePattern.copy());
            logic.updatePatterns();
            producedStone[0] = 0;
            producedNugget[0] = 0;
            accepted[0] = 0;
            finalProd[0] = 0;
            observed[0] = 0;
            Arrays.fill(stageProduction, 0);
            Arrays.fill(stageLatency, 0);
            Arrays.fill(stageDispatch, 0);
            Arrays.fill(stageAlloc, 0);
            Arrays.fill(stageTickNanos, 0);
        };

        helper.startSequence().thenIdle(60).thenExecuteFor(1300, () -> {
            if (stage[0] >= names.length) return;
            int now = (int) helper.getTick() - 60;
            if (stageStartTick[0] < 0) {
                helper.assertTrue(provider.getMainNode().isActive(), "grid offline");
                configureStage.run();
                stageStartTick[0] = now;
                stageWaitIdle[0] = phaseIdle;
                return;
            }
            if (stageWaitIdle[0] > 0) {
                stageWaitIdle[0]--;
                if (stageWaitIdle[0] == 0) stageStartTick[0] = now + 1;
                return;
            }

            int s = stage[0];
            int t = now - stageStartTick[0];
            int end = phaseWarmup + phaseSample;
            if (t > phaseWarmup && t <= end) {
                var ring = server.tickTimes;
                stageTickNanos[t - phaseWarmup - 1] = ring[Math.floorMod(server.getTickCount() - 1, ring.length)];
            }

            long prevStone = producedStone[0];
            for (int i = 0; i < machines.size(); i++) {
                var inv = machines.get(i);
                // In multi-byproduct stage, keep two machines idle on 3/4 of ticks so
                // AUTO return repeatedly visits barrels holding only unlisted filler and empty slots.
                if (s == 2 && i >= count - 2 && (t % 4 != 0)) continue;
                if (s == 2) {
                    int totalCobble = 0;
                    int existingStone = 0;
                    int existingNugget = 0;
                    for (int slot = 0; slot < inv.getContainerSize(); slot++) {
                        if (slot >= 2 && slot < 21) continue;
                        var stack = inv.getItem(slot);
                        if (stack.is(Items.COBBLESTONE)) totalCobble += stack.getCount();
                        else if (stack.is(Items.STONE)) existingStone += stack.getCount();
                        else if (stack.is(Items.IRON_NUGGET)) existingNugget += stack.getCount();
                    }
                    int crafts = totalCobble / 2;
                    if (crafts <= 0) continue;
                    // Verify all outputs fit in the 8 working slots; if outputs are still pending, wait.
                    int neededSlots = (existingStone + crafts + 63) / 64 + (existingNugget + crafts + 63) / 64
                            + ((totalCobble - crafts * 2) > 0 ? 1 : 0);
                    if (neededSlots > 8) continue;
                    int nextStone = existingStone + crafts;
                    int nextNugget = existingNugget + crafts;
                    int remCobble = totalCobble - crafts * 2;
                    int[] workSlots = {0, 1, 21, 22, 23, 24, 25, 26};
                    int cursor = 0;
                    while (nextStone > 0) {
                        int take = Math.min(64, nextStone);
                        inv.setItem(workSlots[cursor++], new ItemStack(Items.STONE, take));
                        nextStone -= take;
                    }
                    while (nextNugget > 0) {
                        int take = Math.min(64, nextNugget);
                        inv.setItem(workSlots[cursor++], new ItemStack(Items.IRON_NUGGET, take));
                        nextNugget -= take;
                    }
                    if (remCobble > 0) {
                        inv.setItem(workSlots[cursor++], new ItemStack(Items.COBBLESTONE, remCobble));
                    }
                    while (cursor < workSlots.length) {
                        inv.setItem(workSlots[cursor++], ItemStack.EMPTY);
                    }
                    producedStone[0] += crafts;
                    producedNugget[0] += crafts;
                } else {
                    for (int slot = 0; slot < inv.getContainerSize(); slot++) {
                        var input = inv.getItem(slot);
                        if (!input.is(Items.COBBLESTONE)) continue;
                        int cnt = input.getCount();
                        inv.setItem(slot, new ItemStack(Items.STONE, cnt));
                        producedStone[0] += cnt;
                    }
                }
            }

            long retStone = stored(provider, Items.STONE, Actionable.SIMULATE);
            long retNugget = stored(provider, Items.IRON_NUGGET, Actionable.SIMULATE);
            long retDirt = stored(provider, Items.DIRT, Actionable.SIMULATE);
            helper.assertTrue(retDirt == 0, names[s] + " extracted unlisted filler dirt=" + retDirt);
            helper.assertTrue(retStone <= producedStone[0], names[s] + " excess stone returned");
            helper.assertTrue(retNugget <= producedNugget[0], names[s] + " excess nugget returned");
            if (producedStone[0] > prevStone) finalProd[0] = t;
            if (t > phaseWarmup && t <= end) {
                stageProduction[t - phaseWarmup - 1] = (int) producedStone[0];
            }
            long returnedBoth = s == 2 ? Math.min(retStone, retNugget) : retStone;
            while (observed[0] < phaseSample && observed[0] < t - phaseWarmup
                    && returnedBoth >= stageProduction[observed[0]]) {
                int idx = observed[0]++;
                stageLatency[idx] = t - (idx + phaseWarmup + 1);
            }

            int capacity = perMachine * (s == 2 ? count - 2 : count);
            long targetTotal = (long) capacity * end;
            if (t < end && accepted[0] < targetTotal) {
                long before = bean.getThreadAllocatedBytes(thread);
                long start = System.nanoTime();
                long request = Math.min(capacity, targetTotal - accepted[0]);
                long left = logic.pushBatch(logic.getAvailablePatterns().get(0),
                        s == 2 ? multiInputs : singleInputs, request);
                long elapsed = System.nanoTime() - start;
                if (t >= phaseWarmup) {
                    stageDispatch[t - phaseWarmup] = elapsed;
                    stageAlloc[t - phaseWarmup] = bean.getThreadAllocatedBytes(thread) - before;
                }
                helper.assertTrue(left >= 0 && left <= request, names[s] + " invalid remainder");
                accepted[0] += request - left;
            }

            boolean done = false;
            if (t >= end) {
                boolean anyCobble = false;
                for (var inv : machines) {
                    for (int slot = 0; slot < inv.getContainerSize(); slot++) {
                        if (inv.getItem(slot).is(Items.COBBLESTONE)) {
                            anyCobble = true;
                            break;
                        }
                    }
                    if (anyCobble) break;
                }
                done = !anyCobble && retStone == producedStone[0]
                        && (s != 2 || retNugget == producedNugget[0]);
            }
            if (!done && t < end + 80) return;

            int tailTicks = t - finalProd[0];
            Arrays.sort(stageDispatch);
            Arrays.sort(stageAlloc);
            Arrays.sort(stageTickNanos);
            Arrays.sort(stageLatency);
            int returnP99 = stageLatency[stageLatency.length * 99 / 100 - 1];
            System.out.printf(Locale.ROOT,
                    "PROVIDER_RETURN_BENCH case=%s targets=%d fast=%s filtered=%s produced=%d/%d "
                            + "dispatchMean=%.3f dispatchP99=%.3f bytesMean=%.0f tickMean=%.3f tickP99=%.3f "
                            + "returnP99=%d tail=%d%n",
                    names[s], count, fast, filterFlags[s], producedStone[0], accepted[0],
                    Arrays.stream(stageDispatch).average().orElseThrow() / 1e6,
                    stageDispatch[phaseSample * 99 / 100 - 1] / 1e6,
                    Arrays.stream(stageAlloc).average().orElseThrow(),
                    Arrays.stream(stageTickNanos).average().orElseThrow() / 1e6,
                    stageTickNanos[phaseSample * 99 / 100 - 1] / 1e6,
                    returnP99, tailTicks);
            helper.assertTrue(done && producedStone[0] == accepted[0], names[s] + " incomplete return");
            if (s == 2) {
                helper.assertTrue(producedNugget[0] == accepted[0], names[s] + " missing byproduct");
                for (var inv : machines) {
                    for (int slot = 2; slot < 21; slot++) {
                        var filler = inv.getItem(slot);
                        helper.assertTrue(filler.is(Items.DIRT) && filler.getCount() == 64,
                                names[s] + " damaged filler slot " + slot);
                    }
                }
            }
            int tailLimit = fast ? 2 : 4;
            int returnLimit = s == 2 ? (fast ? 4 : 8) : tailLimit;
            helper.assertTrue(observed[0] == phaseSample && returnP99 <= returnLimit,
                    names[s] + " delayed steady return p99=" + returnP99);
            helper.assertTrue(tailTicks <= tailLimit, names[s] + " delayed tail=" + tailTicks);

            stage[0]++;
            if (stage[0] < names.length) {
                configureStage.run();
                stageStartTick[0] = now;
                stageWaitIdle[0] = phaseIdle;
            } else {
                helper.succeed();
            }
        });
    }

    private static long stored(OverloadedPatternProviderBlockEntity provider, Item item, Actionable mode) {
        return provider.getMainNode().getGrid().getStorageService().getInventory()
                .extract(AEItemKey.of(item), Long.MAX_VALUE, mode, IActionSource.empty());
    }
}
