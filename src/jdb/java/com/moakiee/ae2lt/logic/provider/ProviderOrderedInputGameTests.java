package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandlerModifiable;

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
import appeng.capabilities.Capabilities;
import appeng.core.definitions.AEBlocks;
import appeng.util.SettingsFrom;
import com.moakiee.ae2lt.crafting.runtime.BatchProviderSettings;

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.item.OverloadPatternItem;
import com.moakiee.ae2lt.overload.pattern.PatternConversionService;
import com.moakiee.ae2lt.overload.runtime.pattern.Ae2PlainPatternResolver;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;

@GameTestHolder("ae2lt_overload_refill")
@PrefixGameTestTemplate(false)
public final class ProviderOrderedInputGameTests {
    // Stagger wireless batch starts so each test has its own server dispatch budget.
    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentSingle(GameTestHelper helper) {
        check(helper, false, false, 0, 1);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentBatch(GameTestHelper helper) {
        check(helper, false, true, 0, 2);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void wirelessSingle(GameTestHelper helper) {
        check(helper, true, false, 0, 2);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 2)
    public static void wirelessBatch(GameTestHelper helper) {
        check(helper, true, true, 0, 7);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentImmediate(GameTestHelper helper) {
        check(helper, false, true, 0, 0);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 4)
    public static void wirelessImmediate(GameTestHelper helper) {
        check(helper, true, true, 0, 0);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 6)
    public static void wirelessNextTick(GameTestHelper helper) {
        check(helper, true, true, 0, 1);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 8)
    public static void wirelessSlow(GameTestHelper helper) {
        check(helper, true, true, 0, 20);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentSlow(GameTestHelper helper) {
        check(helper, false, true, 0, 20);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary5(GameTestHelper helper) {
        check(helper, false, true, 0, 5);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 16)
    public static void wirelessRetryBoundary5(GameTestHelper helper) {
        check(helper, true, true, 0, 5);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary6(GameTestHelper helper) {
        check(helper, false, true, 0, 6);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 18)
    public static void wirelessRetryBoundary6(GameTestHelper helper) {
        check(helper, true, true, 0, 6);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary9(GameTestHelper helper) {
        check(helper, false, true, 0, 9);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 20)
    public static void wirelessRetryBoundary9(GameTestHelper helper) {
        check(helper, true, true, 0, 9);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary11(GameTestHelper helper) {
        check(helper, false, true, 0, 11);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 22)
    public static void wirelessRetryBoundary11(GameTestHelper helper) {
        check(helper, true, true, 0, 11);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void adjacentRetryBoundary21(GameTestHelper helper) {
        check(helper, false, true, 0, 21);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160, setupTicks = 24)
    public static void wirelessRetryBoundary21(GameTestHelper helper) {
        check(helper, true, true, 0, 21);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 280)
    public static void adjacentRetryBoundary99(GameTestHelper helper) {
        check(helper, false, true, 0, 99);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 280, setupTicks = 26)
    public static void wirelessRetryBoundary99(GameTestHelper helper) {
        check(helper, true, true, 0, 99);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 280)
    public static void adjacentRetryBoundary101(GameTestHelper helper) {
        check(helper, false, true, 0, 101);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 280, setupTicks = 28)
    public static void wirelessRetryBoundary101(GameTestHelper helper) {
        check(helper, true, true, 0, 101);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 520)
    public static void adjacentBlocked(GameTestHelper helper) {
        check(helper, false, true, 0, 400);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 520, setupTicks = 10)
    public static void wirelessBlocked(GameTestHelper helper) {
        check(helper, true, true, 0, 400);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void partialSecondInputMatchesVanilla(GameTestHelper helper) {
        check(helper, false, true, 1, 7);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 100)
    public static void itemOnlyTargetMustNotTakePrefixOfFluidPattern(GameTestHelper helper) {
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.south(), Blocks.BARREL);
        var barrel = (Container) helper.getBlockEntity(pos.south());
        var provider = placeProvider(helper, pos);
        provider.setAdaptiveBatchEnabled(true);
        var item = AEItemKey.of(Items.STICK);
        var fluid = AEFluidKey.of(Fluids.WATER);
        provider.getExposedPatternInventory().setItemDirect(0, encodeProcessingPattern(
                List.of(new GenericStack(item, 1), new GenericStack(fluid, 1000)),
                List.of(new GenericStack(AEItemKey.of(Items.STONE), 1))));
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(provider.getMainNode().isActive(), "provider offline");
            var logic = (OverloadedPatternProviderLogic) provider.getLogic();
            var inputs = new KeyCounter[]{new KeyCounter(), new KeyCounter()};
            inputs[0].add(item, 1);
            inputs[1].add(fluid, 1000);
            var pattern = logic.getAvailablePatterns().get(0);
            helper.assertTrue(logic.pushBatch(pattern, inputs, 64) == 64 && barrel.isEmpty(),
                    "item-only target took a mixed recipe");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void barrelClay(GameTestHelper helper) {
        checkRecipe(helper, "exdeorum:oak_barrel", "exdeorum:dust", "minecraft:water", 1000, "minecraft:clay", true);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 160)
    public static void barrelClayItemListedFirst(GameTestHelper helper) {
        checkRecipe(helper, "exdeorum:oak_barrel", "exdeorum:dust", "minecraft:water", 1000, "minecraft:clay", false);
    }

    private static void checkRecipe(GameTestHelper helper, String block, String ingredient, String fluidName,
            int amount, String result, boolean fluidFirst) {
        var id = new ResourceLocation(block);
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
                BuiltInRegistries.ITEM.getOptional(new ResourceLocation(ingredient)).orElseThrow()), 1);
        var fluid = new GenericStack(AEFluidKey.of(
                BuiltInRegistries.FLUID.getOptional(new ResourceLocation(fluidName)).orElseThrow()), amount);
        var output = BuiltInRegistries.ITEM.getOptional(new ResourceLocation(result)).orElseThrow();
        var ordered = fluidFirst ? List.of(fluid, item) : List.of(item, fluid);
        provider.getExposedPatternInventory().setItemDirect(0, encodeProcessingPattern(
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
                var pattern = logic.getAvailablePatterns().get(0);
                if (batch) {
                    helper.assertTrue(logic.pushBatch(pattern, inputs, 64) == 63, block + " rejected recipe");
                    helper.assertTrue(logic.pushBatch(pattern, inputs, 63) == 63, block + " accepted duplicate");
                } else {
                    helper.assertTrue(logic.pushPattern(pattern, inputs), block + " rejected single copy");
                }
            }).thenWaitUntil(() -> {
                var items = helper.getLevel().getBlockEntity(machine)
                        .getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.NORTH).orElse(null);
                helper.assertTrue(items != null && items.extractItem(0, 1, true).is(output), block + " waiting for output");
                helper.assertTrue(items.extractItem(0, 1, false).is(output), block + " failed extraction");
            });
        }
        sequence.thenSucceed();
    }

    private static OverloadedPatternProviderBlockEntity placeProvider(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.SOUTH)));
        return (OverloadedPatternProviderBlockEntity) helper.getBlockEntity(pos);
    }

    private static Machine placeMachine(GameTestHelper helper, BlockPos pos, long beforeA, int delay) {
        var level = helper.getLevel();
        var absolute = helper.absolutePos(pos);
        helper.setBlock(pos, Blocks.BARREL);
        var machine = new Machine(level::getGameTime, beforeA, delay);
        level.setBlockEntity(new BarrelBlockEntity(absolute, level.getBlockState(absolute)) {
            private final LazyOptional<MEStorage> storage = LazyOptional.of(() -> machine);

            @Override
            public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
                return cap == Capabilities.STORAGE && side == Direction.NORTH ? storage.cast() : LazyOptional.empty();
            }
        });
        return machine;
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", batch = "ordered_input_cold_budget", timeoutTicks = 160)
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
        var encoded = encodeProcessingPattern(
                List.of(new GenericStack(machine.a, 2), new GenericStack(machine.b, 3)),
                List.of(new GenericStack(AEItemKey.of(Items.STONE), 1)));
        provider.getExposedPatternInventory().setItemDirect(0, encoded.copy());
        if (beforeA > 0) {
            var other = pos.east(5);
            var control = placeMachine(helper, other.south(), beforeA, delay);
            helper.setBlock(other.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
            helper.setBlock(other, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                    .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.SOUTH)));
            var vanilla = ((PatternProviderBlockEntity) helper.getBlockEntity(other)).getLogic();
            vanilla.getPatternInv().setItemDirect(0, encoded);
            vanilla.updatePatterns();
            helper.runAfterDelay(39, () -> {
                helper.assertTrue(vanilla.pushPattern(vanilla.getAvailablePatterns().get(0), control.inputs())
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
            var pattern = logic.getAvailablePatterns().get(0);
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
                if (expected.get(expected.size() - 1) >= delay) break;
                expected.add(tick);
            }
            helper.assertTrue(elapsed == expected.get(expected.size() - 1), "incorrect retry deadline: " + elapsed);
            helper.assertTrue(machine.attemptTicks.equals(expected),
                    "duplicate or skipped retry: " + machine.attemptTicks + ", expected " + expected);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 180)
    public static void adjacentCompressorReceivesEveryTick(GameTestHelper helper) {
        compressor(helper, false, false, false);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 180)
    public static void wirelessCompressorReceivesEveryTick(GameTestHelper helper) {
        compressor(helper, true, false, false);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 500)
    public static void adjacentNeutronBatch(GameTestHelper helper) {
        compressor(helper, false, true, false);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 500, setupTicks = 12)
    public static void wirelessNeutronBatch(GameTestHelper helper) {
        compressor(helper, true, true, false);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 1300)
    public static void adjacentQuantumBatch(GameTestHelper helper) {
        compressor(helper, false, true, true);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 1300, setupTicks = 14)
    public static void wirelessQuantumBatch(GameTestHelper helper) {
        compressor(helper, true, true, true);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 180)
    public static void adjacentQuantumSingle(GameTestHelper helper) {
        compressor(helper, false, false, true);
    }

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 180)
    public static void wirelessQuantumSingle(GameTestHelper helper) {
        compressor(helper, true, false, true);
    }

    private static void compressor(GameTestHelper helper, boolean wireless, boolean batch, boolean quantum) {
        if (!ModList.get().isLoaded(quantum ? "extendedcrafting" : "avaritia")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var relative = new BlockPos(2, 2, 2);
        var pos = helper.absolutePos(relative);
        helper.setBlock(relative.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(relative, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.SOUTH)));
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(pos);
        var targetPos = wireless ? pos.south(3) : pos.south();
        var id = quantum ? "extendedcrafting:compressor" : "avaritia:neutron_compressor";
        var block = BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(id)).orElseThrow();
        level.setBlockAndUpdate(targetPos, block.defaultBlockState());
        var machine = level.getBlockEntity(targetPos);
        IItemHandlerModifiable handler;
        try {
            handler = (IItemHandlerModifiable) machine.getClass().getMethod("getInventory").invoke(machine);
        } catch (ReflectiveOperationException failure) {
            throw new RuntimeException(failure);
        }
        if (quantum) {
            // The default input limit only allows accumulation with a matching catalyst.
            var catalyst = BuiltInRegistries.ITEM.getOptional(
                    new ResourceLocation("extendedcrafting:ultimate_catalyst")).orElseThrow();
            // Only slot 1 accepts automation. Preload slot 2 as a player would.
            handler.setStackInSlot(2, new ItemStack(catalyst));
            var energy = machine.getCapability(ForgeCapabilities.ENERGY, Direction.NORTH).orElse(null);
            // The completion tick also requires positive stored energy after the 5M FE cost.
            helper.assertTrue(energy != null && energy.receiveEnergy(5_000_001, false) == 5_000_001,
                    "could not charge quantum compressor");
        } else {
            try {
                // Re-Avaritia starts with every side disabled. Enable its passive ports.
                var cycle = machine.getClass().getMethod("cycleSideModeForNeutronCollector", Direction.class);
                for (var direction : Direction.values()) cycle.invoke(machine, direction);
            } catch (ReflectiveOperationException failure) {
                throw new RuntimeException(failure);
            }
        }
        provider.setAdaptiveBatchEnabled(batch);
        provider.setReturnMode(OverloadedPatternProviderBlockEntity.ReturnMode.OFF);
        if (wireless) {
            provider.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.WIRELESS);
            helper.assertTrue(provider.addOrUpdateConnection(level.dimension(), targetPos, Direction.NORTH),
                    "compressor connected");
        }
        // Default iron recipes need 16 stacks (last 40) or 157 stacks (last 16).
        int recipeSize = quantum ? 10_000 : 1_000;
        int amount = batch ? recipeSize : 100_000;
        var singularity = BuiltInRegistries.ITEM.getOptional(new ResourceLocation(
                quantum ? "extendedcrafting:singularity" : "avaritia:singularity")).orElseThrow();
        var source = encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), amount)),
                List.of(new GenericStack(AEItemKey.of(singularity), 1)));
        var conversion = new PatternConversionService();
        var parsed = new Ae2PlainPatternResolver(level).resolve(source);
        var overload = conversion.createOverloadPatternStack((OverloadPatternItem) ModItems.OVERLOAD_PATTERN.get(),
                parsed, conversion.createDefaultEncoding(parsed));
        provider.getExposedPatternInventory().setItemDirect(0, overload);
        helper.runAfterDelay(40, () -> {
            var logic = (OverloadedPatternProviderLogic) provider.getLogic();
            logic.updatePatterns();
            var pattern = logic.getAvailablePatterns().get(0);
            var inputs = new KeyCounter[] {new KeyCounter()};
            inputs[0].add(AEItemKey.of(Items.IRON_INGOT), amount);
            helper.assertTrue(provider.getMainNode().isActive(), "provider offline");
            if (batch) {
                helper.assertTrue(logic.getBatchCapacity(pattern) > 1, "batch dispatch disabled");
                helper.assertTrue(logic.pushBatch(pattern, inputs, 64) == 63, id + " must accept one copy");
                helper.assertTrue(logic.pushBatch(pattern, inputs, 63) == 63, id + " took extra work");
            } else {
                helper.assertTrue(logic.pushPattern(pattern, inputs), "large input admitted with provider-owned remainder");
            }
        });
        int sample = quantum ? 60 : 14;
        helper.runAfterDelay(40 + sample, () -> {
            long received = materialCount(machine);
            System.out.println("OVERLOAD_REFILL_OBSERVED machine=" + id + " batch=" + batch
                    + " wireless=" + wireless + " elapsed=" + sample + " material=" + received);
            // EC looks up its recipe before copying the first stack to its material filter.
            helper.assertTrue(received == (sample - (quantum ? 1 : 0)) * 64L,
                    "machine missed a refill while consuming: " + received);
            if (!batch) helper.succeed();
        });
        if (!batch) return;
        int fillTicks = ((amount + 63) / 64) + (quantum ? 1 : 0);
        helper.runAfterDelay(40 + fillTicks, () -> {
            helper.assertTrue(materialCount(machine) == amount && handler.getStackInSlot(1).isEmpty(),
                    id + " lost or duplicated the tail after " + fillTicks + " ticks: " + materialCount(machine));
        });
        helper.succeedWhen(() -> {
            var output = handler.getStackInSlot(0);
            helper.assertTrue(output.getCount() == 1 && output.is(singularity),
                    id + " did not make a singularity: " + output);
            helper.assertTrue(materialCount(machine) == 0 && handler.getStackInSlot(1).isEmpty(),
                    id + " unexpected leftover iron");
            System.out.println("OVERLOAD_REFILL_COMPLETE machine=" + id + " wireless=" + wireless
                    + " fillTicks=" + fillTicks + " material=" + amount + " output=" + output);
        });
    }

    private static long materialCount(Object machine) {
        try {
            return ((Number) machine.getClass().getMethod("getMaterialCount").invoke(machine)).longValue();
        } catch (ReflectiveOperationException failure) {
            throw new RuntimeException(failure);
        }
    }

    private static ItemStack encodeProcessingPattern(List<GenericStack> inputs, List<GenericStack> outputs) {
        return PatternDetailsHelper.encodeProcessingPattern(
                inputs.toArray(GenericStack[]::new), outputs.toArray(GenericStack[]::new));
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

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 100)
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
            var card = new net.minecraft.nbt.CompoundTag();
            a.exportSettings(SettingsFrom.MEMORY_CARD, card, null);
            var settings = card;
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

    @GameTest(templateNamespace = "ae2lt_overload_refill", template = "wireless_io_empty", timeoutTicks = 140)
    public static void adaptiveSwitchFollowsLiveGridMergeAndSplit(GameTestHelper helper) {
        var center = new BlockPos(4, 2, 3);
        var state = ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.SOUTH));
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
                    helper.succeed();
                });
            });
        });
    }
}
