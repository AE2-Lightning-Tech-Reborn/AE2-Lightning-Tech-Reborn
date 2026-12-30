package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import appeng.api.AECapabilities;
import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.util.SettingsFrom;

import com.moakiee.ae2lt.crafting.runtime.BatchProviderSettings;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.registry.ModBlocks;

@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = "ae2lt")
public final class ProviderOrderedInputGameTests {
    private static final Map<BellBlockEntity, Machine> MACHINES = new WeakHashMap<>();

    @SubscribeEvent
    public static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(AECapabilities.ME_STORAGE, BlockEntityType.BELL,
                (bell, face) -> face == Direction.NORTH ? MACHINES.get(bell) : null);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 100)
    public static void adaptiveSwitchAndCardOnlyInvalidateTheirOwnGrid(GameTestHelper helper) {
        var a = placeProvider(helper, new BlockPos(2, 2, 2));
        var b = placeProvider(helper, new BlockPos(7, 2, 2));
        helper.runAfterDelay(40, () -> {
            var first = BatchProviderSettings.get(a.getMainNode().getGrid());
            var second = BatchProviderSettings.get(b.getMainNode().getGrid());
            helper.assertTrue(first != null && second != null && first != second, "need two independent grids");
            long startA = BatchProviderSettings.revision(first);
            long startB = BatchProviderSettings.revision(second);
            long legacy = OverloadedPatternProviderLogic.adaptiveBatchToggleEpoch();
            a.setAdaptiveBatchEnabled(false);
            a.setAdaptiveBatchEnabled(false);
            helper.assertTrue(BatchProviderSettings.revision(first) == startA + 1
                    && BatchProviderSettings.revision(second) == startB, "toggle only invalidates A once");
            var card = DataComponentMap.builder();
            a.exportSettings(SettingsFrom.MEMORY_CARD, card, null);
            var settings = card.build();
            b.importSettings(SettingsFrom.MEMORY_CARD, settings, null);
            b.importSettings(SettingsFrom.MEMORY_CARD, settings, null);
            helper.assertTrue(!b.isAdaptiveBatchEnabled() && BatchProviderSettings.revision(second) == startB + 1
                    && BatchProviderSettings.revision(first) == startA + 1, "card only invalidates B once");
            helper.assertTrue(OverloadedPatternProviderLogic.adaptiveBatchToggleEpoch() == legacy + 2,
                    "legacy observers still see both changes");
            OverloadedPatternProviderLogic.notifyAdaptiveBatchToggled();
            helper.assertTrue(BatchProviderSettings.revision(first) == startA + 2
                    && BatchProviderSettings.revision(second) == startB + 2, "unscoped compatibility notification");
            helper.succeed();
        });
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 140)
    public static void adaptiveSwitchFollowsLiveGridMergeAndSplit(GameTestHelper helper) {
        var center = new BlockPos(4, 2, 3);
        var state = ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH);
        for (var pos : List.of(center.west(), center.east())) {
            helper.setBlock(pos.north(), AEBlocks.CREATIVE_ENERGY_CELL.block());
            helper.setBlock(pos, state);
        }
        var a = (OverloadedPatternProviderBlockEntity) helper.getBlockEntity(center.west());
        var b = (OverloadedPatternProviderBlockEntity) helper.getBlockEntity(center.east());
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(a.getMainNode().isActive() && b.getMainNode().isActive()
                    && a.getMainNode().getGrid() != b.getMainNode().getGrid(), "expected two powered grids");
            helper.setBlock(center, AEBlocks.INTERFACE.block());
            helper.runAfterDelay(30, () -> {
                var shared = BatchProviderSettings.get(a.getMainNode().getGrid());
                helper.assertTrue(shared != null && shared == BatchProviderSettings.get(b.getMainNode().getGrid()),
                        "the bridge must merge both providers into one grid");
                long joined = BatchProviderSettings.revision(shared);
                a.setAdaptiveBatchEnabled(!a.isAdaptiveBatchEnabled());
                b.setAdaptiveBatchEnabled(!b.isAdaptiveBatchEnabled());
                helper.assertTrue(BatchProviderSettings.revision(shared) == joined + 2, "shared grid sees both edits");
                helper.setBlock(center, Blocks.AIR);
                helper.runAfterDelay(30, () -> {
                    var first = BatchProviderSettings.get(a.getMainNode().getGrid());
                    var second = BatchProviderSettings.get(b.getMainNode().getGrid());
                    helper.assertTrue(first != null && second != null && first != second, "grid services split");
                    long left = BatchProviderSettings.revision(first);
                    long right = BatchProviderSettings.revision(second);
                    b.setAdaptiveBatchEnabled(!b.isAdaptiveBatchEnabled());
                    helper.assertTrue(BatchProviderSettings.revision(first) == left
                            && BatchProviderSettings.revision(second) == right + 1, "the edit follows B after splitting");
                    System.out.println("LT_ADAPTIVE_GRID_PASS grids=2->1->2 shared=2 afterSplit=0,1");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentSingle(GameTestHelper helper) {
        check(helper, false, false, 0, 1);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentBatch(GameTestHelper helper) {
        check(helper, false, true, 0, 2);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void wirelessSingle(GameTestHelper helper) {
        check(helper, true, false, 0, 2);
    }

    // All wireless batches on a server share a wall-clock cold-start budget.
    // Stagger their first submissions, keeping the exact per-machine retry deadlines.
    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 1)
    public static void wirelessBatch(GameTestHelper helper) {
        check(helper, true, true, 0, 7);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentImmediate(GameTestHelper helper) {
        check(helper, false, true, 0, 0);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 2)
    public static void wirelessImmediate(GameTestHelper helper) {
        check(helper, true, true, 0, 0);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 3)
    public static void wirelessNextTick(GameTestHelper helper) {
        check(helper, true, true, 0, 1);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 4)
    public static void wirelessSlow(GameTestHelper helper) {
        check(helper, true, true, 0, 20);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentSlow(GameTestHelper helper) {
        check(helper, false, true, 0, 20);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary5(GameTestHelper helper) {
        check(helper, false, true, 0, 5);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 5)
    public static void wirelessRetryBoundary5(GameTestHelper helper) {
        check(helper, true, true, 0, 5);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary6(GameTestHelper helper) {
        check(helper, false, true, 0, 6);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 6)
    public static void wirelessRetryBoundary6(GameTestHelper helper) {
        check(helper, true, true, 0, 6);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary9(GameTestHelper helper) {
        check(helper, false, true, 0, 9);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 7)
    public static void wirelessRetryBoundary9(GameTestHelper helper) {
        check(helper, true, true, 0, 9);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary11(GameTestHelper helper) {
        check(helper, false, true, 0, 11);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 8)
    public static void wirelessRetryBoundary11(GameTestHelper helper) {
        check(helper, true, true, 0, 11);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary21(GameTestHelper helper) {
        check(helper, false, true, 0, 21);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 9)
    public static void wirelessRetryBoundary21(GameTestHelper helper) {
        check(helper, true, true, 0, 21);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 280)
    public static void adjacentRetryBoundary99(GameTestHelper helper) {
        check(helper, false, true, 0, 99);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 280, setupTicks = 10)
    public static void wirelessRetryBoundary99(GameTestHelper helper) {
        check(helper, true, true, 0, 99);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 280)
    public static void adjacentRetryBoundary101(GameTestHelper helper) {
        check(helper, false, true, 0, 101);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 280, setupTicks = 11)
    public static void wirelessRetryBoundary101(GameTestHelper helper) {
        check(helper, true, true, 0, 101);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 520)
    public static void adjacentBlocked(GameTestHelper helper) {
        check(helper, false, true, 0, 400);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 520, setupTicks = 12)
    public static void wirelessBlocked(GameTestHelper helper) {
        check(helper, true, true, 0, 400);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void partialSecondInputMatchesVanilla(GameTestHelper helper) {
        check(helper, false, true, 1, 7);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 100)
    public static void itemOnlyTargetMustNotTakePrefixOfFluidPattern(GameTestHelper helper) {
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.south(), Blocks.BARREL);
        var barrel = (Container) helper.getBlockEntity(pos.south());
        var provider = placeProvider(helper, pos);
        provider.setAdaptiveBatchEnabled(true);
        var item = AEItemKey.of(Items.STICK);
        var fluid = AEFluidKey.of(Fluids.WATER);
        provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(item, 1), new GenericStack(fluid, 1000)),
                List.of(new GenericStack(AEItemKey.of(Items.STONE), 1))));
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(provider.getMainNode().isActive(), "provider offline");
            var logic = (OverloadedPatternProviderLogic) provider.getLogic();
            var inputs = new KeyCounter[]{new KeyCounter(), new KeyCounter()};
            inputs[0].add(item, 1);
            inputs[1].add(fluid, 1000);
            var pattern = logic.getAvailablePatterns().getFirst();
            helper.assertTrue(logic.pushBatch(pattern, inputs, 64) == 64 && barrel.isEmpty(),
                    "item-only target took a mixed recipe");
            helper.succeed();
        });
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 600)
    public static void castingTable(GameTestHelper helper) {
        checkRecipe(helper, "productivemetalworks:casting_table", "minecraft:ender_pearl",
                "productivemetalworks:molten_blaze", 100, "minecraft:ender_eye", false);
    }

    // Three 1000 mB casts take 750 ticks to cool at the default rate.
    @GameTest(template = "wireless_io_empty", timeoutTicks = 1000)
    public static void castingBasin(GameTestHelper helper) {
        checkRecipe(helper, "productivemetalworks:casting_basin", "productivemetalworks:black_fire_bricks",
                "productivemetalworks:molten_redstone", 1000, "productivemetalworks:black_foundry_capacitor", false);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void barrelClay(GameTestHelper helper) {
        checkRecipe(helper, "exdeorum:oak_barrel", "exdeorum:dust", "minecraft:water", 1000, "minecraft:clay", true);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 160)
    public static void barrelClayItemListedFirst(GameTestHelper helper) {
        checkRecipe(helper, "exdeorum:oak_barrel", "exdeorum:dust", "minecraft:water", 1000, "minecraft:clay", false);
    }

    // Enable real recipes with -Pae2ltJdbProbeMods=/path/to/productivemetalworks.jar:/path/to/exdeorum.jar
    private static void checkRecipe(GameTestHelper helper, String block, String ingredient, String fluidName,
            int amount, String result, boolean fluidFirst) {
        var id = ResourceLocation.parse(block);
        if (!ModList.get().isLoaded(id.getNamespace())) {
            helper.succeed();
            return;
        }
        var pos = new BlockPos(2, 2, 2);
        var machine = helper.absolutePos(pos.south());
        helper.setBlock(pos.south(), BuiltInRegistries.BLOCK.getOptional(id).orElseThrow());
        var provider = placeProvider(helper, pos);
        provider.setAdaptiveBatchEnabled(true);
        provider.setReturnMode(ReturnMode.OFF);
        var item = new GenericStack(AEItemKey.of(
                BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(ingredient)).orElseThrow()), 1);
        var fluid = new GenericStack(AEFluidKey.of(
                BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(fluidName)).orElseThrow()), amount);
        var output = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(result)).orElseThrow();
        var ordered = fluidFirst ? List.of(fluid, item) : List.of(item, fluid);
        provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                ordered, List.of(new GenericStack(AEItemKey.of(output), 1))));
        var logic = (OverloadedPatternProviderLogic) provider.getLogic();
        var sequence = helper.startSequence().thenIdle(40);
        // Reuse the machine after two batches, then exercise ordinary single-copy dispatch.
        for (boolean batch : new boolean[]{true, true, false}) {
            sequence.thenExecute(() -> {
                provider.setAdaptiveBatchEnabled(batch);
                var inputs = new KeyCounter[]{new KeyCounter(), new KeyCounter()};
                for (int i = 0; i < inputs.length; i++) {
                    inputs[i].add(ordered.get(i).what(), ordered.get(i).amount());
                }
                var pattern = logic.getAvailablePatterns().getFirst();
                if (batch) {
                    helper.assertTrue(logic.pushBatch(pattern, inputs, 64) == 63, block + " rejected recipe");
                    helper.assertTrue(logic.pushBatch(pattern, inputs, 63) == 63, block + " accepted duplicate");
                } else {
                    helper.assertTrue(logic.pushPattern(pattern, inputs), block + " rejected single copy");
                }
            }).thenWaitUntil(() -> {
                var items = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, machine, Direction.NORTH);
                helper.assertTrue(items != null && items.extractItem(0, 1, true).is(output), block + " waiting for output");
                helper.assertTrue(items.extractItem(0, 1, false).is(output), block + " failed extraction");
            });
        }
        sequence.thenSucceed();
    }

    private static OverloadedPatternProviderBlockEntity placeProvider(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        return (OverloadedPatternProviderBlockEntity) helper.getBlockEntity(pos);
    }

    private static Machine placeMachine(GameTestHelper helper, BlockPos pos, long beforeA, int delay) {
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, Blocks.BELL);
        var machine = new Machine(helper.getLevel()::getGameTime, beforeA, delay);
        MACHINES.put((BellBlockEntity) helper.getBlockEntity(pos), machine);
        return machine;
    }

    @GameTest(template = "wireless_io_empty", batch = "ordered_input_cold_budget", timeoutTicks = 160)
    public static void exhaustedWirelessBudgetDefersWithoutTakingInputs(GameTestHelper helper) {
        check(helper, true, true, 0, 1, true);
    }

    private static void check(GameTestHelper helper, boolean wireless, boolean batch, int beforeA, int delay) {
        check(helper, wireless, batch, beforeA, delay, false);
    }

    private static void check(GameTestHelper helper, boolean wireless, boolean batch, int beforeA, int delay,
            boolean exhaustFirstTick) {
        var pos = new BlockPos(2, 2, 2);
        var machinePos = pos.south(wireless ? 3 : 1);
        var machine = placeMachine(helper, machinePos, beforeA, delay);
        var provider = placeProvider(helper, pos);
        provider.setProviderMode(wireless ? ProviderMode.WIRELESS : ProviderMode.NORMAL);
        provider.setAdaptiveBatchEnabled(batch);
        provider.setReturnMode(ReturnMode.OFF);
        if (wireless) {
            helper.assertTrue(provider.addOrUpdateConnection(helper.getLevel().dimension(),
                    helper.absolutePos(machinePos), Direction.NORTH), "binding failed");
        }
        var encoded = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(machine.a, 2), new GenericStack(machine.b, 3)),
                List.of(new GenericStack(AEItemKey.of(Items.STONE), 1)));
        provider.getExposedPatternInventory().setItemDirect(0, encoded.copy());
        if (beforeA > 0) {
            var other = pos.east(5);
            var control = placeMachine(helper, other.south(), beforeA, delay);
            helper.setBlock(other.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
            helper.setBlock(other, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                    .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
            var vanilla = ((PatternProviderBlockEntity) helper.getBlockEntity(other)).getLogic();
            vanilla.getPatternInv().setItemDirect(0, encoded);
            vanilla.updatePatterns();
            helper.runAfterDelay(39, () -> {
                helper.assertTrue(vanilla.pushPattern(vanilla.getAvailablePatterns().getFirst(), control.inputs())
                        && control.first == 2 && control.second == beforeA, "vanilla first transfer");
            });
            helper.runAfterDelay(109, () -> {
                helper.assertTrue(control.first == 2 && control.second == 3, "vanilla retry failed");
            });
        }
        var logic = (OverloadedPatternProviderLogic) provider.getLogic();
        if (exhaustFirstTick) {
            helper.runAfterDelay(39, () -> {
                helper.assertTrue(provider.getMainNode().isActive(), "provider offline before budget check");
                var server = helper.getLevel().getServer();
                var otherProvider = new ProviderDispatchBudget();
                otherProvider.begin(server);
                otherProvider.charge(server.tickRateManager().nanosecondsPerTick());
                helper.assertTrue(otherProvider.exhaustedBurst(), "expected a cold-start budget");
                var pattern = logic.getAvailablePatterns().getFirst();
                helper.assertTrue(logic.pushBatch(pattern, machine.inputs(), 64L) == 64L
                        && machine.first == 0 && machine.second == 0 && machine.attempts == 0,
                        "exhausted budget took inputs before retry");
            });
        }
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(provider.getMainNode().isActive(), "provider offline");
            var pattern = logic.getAvailablePatterns().getFirst();
            var inputs = machine.inputs();
            if (batch) {
                long remaining = logic.pushBatch(pattern, inputs, 64L);
                helper.assertTrue(remaining == 63L, "must own exactly one copy, remaining=" + remaining
                        + ", received=" + machine.first + "/" + machine.second);
                if (delay > 0) helper.assertTrue(logic.pushBatch(pattern, inputs, 63L) == 63L, "A was sent again");
            } else {
                helper.assertTrue(logic.pushPattern(pattern, inputs), "single copy rejected");
            }
            helper.assertTrue(machine.first == 2 && machine.second == (delay == 0 ? 3 : beforeA), "incorrect first transfer");
        });
        helper.runAfterDelay(110 + delay, () -> {
            long elapsed = machine.end - machine.start;
            System.out.println("ORDERED_TIMING wireless=" + wireless + " batch=" + batch + " delay=" + delay
                    + " elapsed=" + elapsed + " attempts=" + machine.attempts);
            helper.assertTrue(machine.first == 2 && machine.second == 3, "missing or duplicate inputs");
            var expected = new ArrayList<Long>();
            expected.add(0L);
            for (long tick : new long[] {1, 2, 3, 4, 5, 8, 10, 15, 20, 30, 40, 50,
                    60, 70, 80, 90, 100, 120, 140, 160, 180, 200, 220, 240, 260,
                    280, 300, 320, 340, 360, 380, 400}) {
                if (expected.getLast() >= delay) break;
                expected.add(tick);
            }
            helper.assertTrue(elapsed == expected.getLast(), "incorrect retry deadline: " + elapsed);
            helper.assertTrue(machine.attemptTicks.equals(expected),
                    "duplicate or skipped retry: " + machine.attemptTicks + ", expected " + expected);
            helper.succeed();
        });
    }

    private static final class Machine implements MEStorage {
        final AEItemKey a = AEItemKey.of(Items.STICK);
        final AEItemKey b = AEItemKey.of(Items.COBBLESTONE);
        long first;
        long second;
        final LongSupplier clock;
        final long beforeA;
        final int delay;
        long start;
        long end;
        int attempts;
        final List<Long> attemptTicks = new ArrayList<>();

        Machine(LongSupplier clock, long beforeA, int delay) {
            this.clock = clock;
            this.beforeA = beforeA;
            this.delay = delay;
        }

        KeyCounter[] inputs() {
            var inputs = new KeyCounter[]{new KeyCounter(), new KeyCounter()};
            inputs[0].add(a, 2);
            inputs[1].add(b, 3);
            return inputs;
        }

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (a.equals(key)) {
                long accepted = Math.min(amount, 128 - first);
                if (mode == Actionable.MODULATE) {
                    if (first == 0) start = clock.getAsLong();
                    first += accepted;
                }
                return accepted;
            }
            if (b.equals(key)) {
                long now = clock.getAsLong();
                boolean ready = first == 2 && now - start >= delay;
                long accepted = Math.min(amount, Math.max(0, (ready ? 3 : beforeA) - second));
                if (mode == Actionable.MODULATE) {
                    attempts++;
                    attemptTicks.add(now - start);
                    second += accepted;
                    if (second == 3) end = now;
                }
                return accepted;
            }
            return 0;
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            if (first > 0) out.add(a, first);
            if (second > 0) out.add(b, second);
        }

        @Override
        public Component getDescription() {
            return Component.literal("Ordered input test");
        }
    }
}
