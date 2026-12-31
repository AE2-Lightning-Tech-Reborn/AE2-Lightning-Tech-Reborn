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
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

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

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.item.OverloadPatternItem;
import com.moakiee.ae2lt.overload.pattern.PatternConversionService;
import com.moakiee.ae2lt.overload.runtime.pattern.Ae2PlainPatternResolver;
import com.moakiee.ae2lt.recipe.compat.LegacyItemHandlerView;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;

public final class ProviderOrderedInputGameTests {
    private static final Map<BellBlockEntity, Machine> MACHINES = new WeakHashMap<>();

    public static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(AECapabilities.ME_STORAGE, BlockEntityTypes.BELL,
                (bell, face) -> face == Direction.NORTH ? MACHINES.get(bell) : null);
    }

    public static void adaptiveSwitchAndCardOnlyInvalidateTheirOwnGrid(GameTestHelper helper) {
        var a = placeProvider(helper, new BlockPos(2, 2, 2));
        var b = placeProvider(helper, new BlockPos(7, 2, 2));
        helper.runAfterDelay(40, () -> {
            var first = BatchProviderSettings.get(a.getMainNode().getGrid());
            var second = BatchProviderSettings.get(b.getMainNode().getGrid());
            checkTrue(helper, first != null && second != null && first != second, "need two independent grids");
            long startA = BatchProviderSettings.revision(first);
            long startB = BatchProviderSettings.revision(second);
            long legacy = OverloadedPatternProviderLogic.adaptiveBatchToggleEpoch();
            a.setAdaptiveBatchEnabled(false);
            a.setAdaptiveBatchEnabled(false);
            checkTrue(helper, BatchProviderSettings.revision(first) == startA + 1
                    && BatchProviderSettings.revision(second) == startB, "toggle only invalidates A once");
            var card = DataComponentMap.builder();
            a.exportSettings(SettingsFrom.MEMORY_CARD, card, null);
            var settings = card.build();
            b.importSettings(SettingsFrom.MEMORY_CARD, settings, null);
            b.importSettings(SettingsFrom.MEMORY_CARD, settings, null);
            checkTrue(helper, !b.isAdaptiveBatchEnabled() && BatchProviderSettings.revision(second) == startB + 1
                    && BatchProviderSettings.revision(first) == startA + 1, "card only invalidates B once");
            checkTrue(helper, OverloadedPatternProviderLogic.adaptiveBatchToggleEpoch() == legacy + 2,
                    "legacy observers still see both changes");
            OverloadedPatternProviderLogic.notifyAdaptiveBatchToggled();
            checkTrue(helper, BatchProviderSettings.revision(first) == startA + 2
                    && BatchProviderSettings.revision(second) == startB + 2, "unscoped compatibility notification");
            helper.succeed();
        });
    }

    public static void adaptiveSwitchFollowsLiveGridMergeAndSplit(GameTestHelper helper) {
        var center = new BlockPos(4, 2, 3);
        var state = ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH);
        for (var pos : List.of(center.west(), center.east())) {
            helper.setBlock(pos.north(), AEBlocks.CREATIVE_ENERGY_CELL.block());
            helper.setBlock(pos, state);
        }
        var a = (OverloadedPatternProviderBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(center.west()));
        var b = (OverloadedPatternProviderBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(center.east()));
        helper.runAfterDelay(30, () -> {
            checkTrue(helper, a.getMainNode().isActive() && b.getMainNode().isActive()
                    && a.getMainNode().getGrid() != b.getMainNode().getGrid(), "expected two powered grids");
            helper.setBlock(center, AEBlocks.INTERFACE.block());
            helper.runAfterDelay(30, () -> {
                var shared = BatchProviderSettings.get(a.getMainNode().getGrid());
                checkTrue(helper, shared != null && shared == BatchProviderSettings.get(b.getMainNode().getGrid()),
                        "the bridge must merge both providers into one grid");
                long joined = BatchProviderSettings.revision(shared);
                a.setAdaptiveBatchEnabled(!a.isAdaptiveBatchEnabled());
                b.setAdaptiveBatchEnabled(!b.isAdaptiveBatchEnabled());
                checkTrue(helper, BatchProviderSettings.revision(shared) == joined + 2, "shared grid sees both edits");
                helper.setBlock(center, Blocks.AIR);
                helper.runAfterDelay(30, () -> {
                    var first = BatchProviderSettings.get(a.getMainNode().getGrid());
                    var second = BatchProviderSettings.get(b.getMainNode().getGrid());
                    checkTrue(helper, first != null && second != null && first != second, "grid services split");
                    long left = BatchProviderSettings.revision(first);
                    long right = BatchProviderSettings.revision(second);
                    b.setAdaptiveBatchEnabled(!b.isAdaptiveBatchEnabled());
                    checkTrue(helper, BatchProviderSettings.revision(first) == left
                            && BatchProviderSettings.revision(second) == right + 1, "the edit follows B after splitting");
                    helper.succeed();
                });
            });
        });
    }

    public static void adjacentSingle(GameTestHelper helper) {
        check(helper, false, false, 0, 1);
    }

    public static void adjacentBatch(GameTestHelper helper) {
        check(helper, false, true, 0, 2);
    }

    public static void wirelessSingle(GameTestHelper helper) {
        check(helper, true, false, 0, 2);
    }

    public static void wirelessBatch(GameTestHelper helper) {
        check(helper, true, true, 0, 7);
    }

    public static void adjacentImmediate(GameTestHelper helper) {
        check(helper, false, true, 0, 0);
    }

    public static void wirelessImmediate(GameTestHelper helper) {
        check(helper, true, true, 0, 0);
    }

    public static void wirelessNextTick(GameTestHelper helper) {
        check(helper, true, true, 0, 1);
    }

    public static void wirelessSlow(GameTestHelper helper) {
        check(helper, true, true, 0, 20);
    }

    public static void adjacentSlow(GameTestHelper helper) {
        check(helper, false, true, 0, 20);
    }

    public static void retryBoundary(GameTestHelper helper, boolean wireless, int delay) {
        check(helper, wireless, true, 0, delay);
    }

    public static void adjacentBlocked(GameTestHelper helper) {
        check(helper, false, true, 0, 400);
    }

    public static void wirelessBlocked(GameTestHelper helper) {
        check(helper, true, true, 0, 400);
    }

    public static void partialSecondInputMatchesVanilla(GameTestHelper helper) {
        check(helper, false, true, 1, 7);
    }

    public static void itemOnlyTargetMustNotTakePrefixOfFluidPattern(GameTestHelper helper) {
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.south(), Blocks.BARREL);
        var barrel = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(pos.south()));
        var provider = placeProvider(helper, pos);
        provider.setAdaptiveBatchEnabled(true);
        var item = AEItemKey.of(Items.STICK);
        var fluid = AEFluidKey.of(Fluids.WATER);
        provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(item, 1), new GenericStack(fluid, 1000)),
                List.of(new GenericStack(AEItemKey.of(Items.STONE), 1))));
        helper.runAfterDelay(40, () -> {
            checkTrue(helper, provider.getMainNode().isActive(), "provider offline");
            var logic = (OverloadedPatternProviderLogic) provider.getLogic();
            var inputs = new KeyCounter[]{new KeyCounter(), new KeyCounter()};
            inputs[0].add(item, 1);
            inputs[1].add(fluid, 1000);
            var pattern = logic.getAvailablePatterns().getFirst();
            checkTrue(helper, logic.pushBatch(pattern, inputs, 64) == 64 && barrel.isEmpty(),
                    "item-only target took a mixed recipe");
            helper.succeed();
        });
    }

    public static void castingTable(GameTestHelper helper) {
        checkRecipe(helper, "productivemetalworks:casting_table", "minecraft:ender_pearl",
                "productivemetalworks:molten_blaze", 100, "minecraft:ender_eye", false);
    }

    // Three 1000 mB casts take 750 ticks to cool at the default rate.
    public static void castingBasin(GameTestHelper helper) {
        checkRecipe(helper, "productivemetalworks:casting_basin", "productivemetalworks:black_fire_bricks",
                "productivemetalworks:molten_redstone", 1000, "productivemetalworks:black_foundry_capacitor", false);
    }

    public static void barrelClay(GameTestHelper helper) {
        checkRecipe(helper, "exdeorum:oak_barrel", "exdeorum:dust", "minecraft:water", 1000, "minecraft:clay", true);
    }

    public static void barrelClayItemListedFirst(GameTestHelper helper) {
        checkRecipe(helper, "exdeorum:oak_barrel", "exdeorum:dust", "minecraft:water", 1000, "minecraft:clay", false);
    }

    // Use the ordered_mods group with -Pae2ltJdbProbeMods and the matching machine mods.
    private static void checkRecipe(GameTestHelper helper, String block, String ingredient, String fluidName,
            int amount, String result, boolean fluidFirst) {
        var id = Identifier.parse(block);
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
                BuiltInRegistries.ITEM.getOptional(Identifier.parse(ingredient)).orElseThrow()), 1);
        var fluid = new GenericStack(AEFluidKey.of(
                BuiltInRegistries.FLUID.getOptional(Identifier.parse(fluidName)).orElseThrow()), amount);
        var output = BuiltInRegistries.ITEM.getOptional(Identifier.parse(result)).orElseThrow();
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
                    checkTrue(helper, logic.pushBatch(pattern, inputs, 64) == 63, block + " rejected recipe");
                    checkTrue(helper, logic.pushBatch(pattern, inputs, 63) == 63, block + " accepted duplicate");
                } else {
                    checkTrue(helper, logic.pushPattern(pattern, inputs), block + " rejected single copy");
                }
            }).thenWaitUntil(() -> {
                var handler = helper.getLevel().getCapability(Capabilities.Item.BLOCK, machine, Direction.NORTH);
                checkTrue(helper, handler != null, block + " missing output");
                var items = new LegacyItemHandlerView(handler);
                checkTrue(helper, items.extractItem(0, 1, true).is(output), block + " waiting for output");
                checkTrue(helper, items.extractItem(0, 1, false).is(output), block + " failed extraction");
            });
        }
        sequence.thenSucceed();
    }

    private static OverloadedPatternProviderBlockEntity placeProvider(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        return (OverloadedPatternProviderBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }

    private static Machine placeMachine(GameTestHelper helper, BlockPos pos, long beforeA, int delay) {
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, Blocks.BELL);
        var machine = new Machine(helper.getLevel()::getGameTime, beforeA, delay);
        MACHINES.put((BellBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos)), machine);
        return machine;
    }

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
            checkTrue(helper, provider.addOrUpdateConnection(helper.getLevel().dimension(),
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
            var vanilla = ((PatternProviderBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(other))).getLogic();
            vanilla.getPatternInv().setItemDirect(0, encoded);
            vanilla.updatePatterns();
            helper.runAfterDelay(39, () -> {
                checkTrue(helper, vanilla.pushPattern(vanilla.getAvailablePatterns().getFirst(), control.inputs())
                        && control.first == 2 && control.second == beforeA, "vanilla first transfer");
            });
            helper.runAfterDelay(109, () -> {
                checkTrue(helper, control.first == 2 && control.second == 3, "vanilla retry failed");
            });
        }
        var logic = (OverloadedPatternProviderLogic) provider.getLogic();
        if (exhaustFirstTick) {
            helper.runAfterDelay(39, () -> {
                checkTrue(helper, provider.getMainNode().isActive(), "provider offline before budget check");
                var server = helper.getLevel().getServer();
                var otherProvider = new ProviderDispatchBudget();
                otherProvider.begin(server);
                otherProvider.charge(server.tickRateManager().nanosecondsPerTick());
                checkTrue(helper, otherProvider.exhaustedBurst(), "expected a cold-start budget");
                var pattern = logic.getAvailablePatterns().getFirst();
                checkTrue(helper, logic.pushBatch(pattern, machine.inputs(), 64L) == 64L
                        && machine.first == 0 && machine.second == 0 && machine.attempts == 0,
                        "exhausted budget took inputs before retry");
            });
        }
        helper.runAfterDelay(40, () -> {
            checkTrue(helper, provider.getMainNode().isActive(), "provider offline");
            var pattern = logic.getAvailablePatterns().getFirst();
            var inputs = machine.inputs();
            if (batch) {
                checkTrue(helper, logic.pushBatch(pattern, inputs, 64L) == 63L, "must own exactly one copy");
                if (delay > 0) checkTrue(helper, logic.pushBatch(pattern, inputs, 63L) == 63L, "A was sent again");
            } else {
                checkTrue(helper, logic.pushPattern(pattern, inputs), "single copy rejected");
            }
            checkTrue(helper, machine.first == 2 && machine.second == (delay == 0 ? 3 : beforeA), "incorrect first transfer");
        });
        helper.runAfterDelay(110 + delay, () -> {
            long elapsed = machine.end - machine.start;
            System.out.println("ORDERED_TIMING wireless=" + wireless + " batch=" + batch + " delay=" + delay
                    + " elapsed=" + elapsed + " attempts=" + machine.attempts);
            checkTrue(helper, machine.first == 2 && machine.second == 3, "missing or duplicate inputs");
            var expected = new ArrayList<Long>();
            expected.add(0L);
            for (long tick : new long[] {1, 2, 3, 4, 5, 8, 10, 15, 20, 30, 40, 50,
                    60, 70, 80, 90, 100, 120, 140, 160, 180, 200, 220, 240, 260,
                    280, 300, 320, 340, 360, 380, 400}) {
                if (expected.getLast() >= delay) break;
                expected.add(tick);
            }
            checkTrue(helper, elapsed == expected.getLast(), "incorrect retry deadline: " + elapsed);
            checkTrue(helper, machine.attemptTicks.equals(expected),
                    "duplicate or skipped retry: " + machine.attemptTicks + ", expected " + expected);
            helper.succeed();
        });
    }

    public static void adjacentCompressorReceivesEveryTick(GameTestHelper helper) {
        compressor(helper, false, false, false);
    }

    public static void wirelessCompressorReceivesEveryTick(GameTestHelper helper) {
        compressor(helper, true, false, false);
    }

    public static void adjacentNeutronBatch(GameTestHelper helper) {
        compressor(helper, false, true, false);
    }

    public static void wirelessNeutronBatch(GameTestHelper helper) {
        compressor(helper, true, true, false);
    }

    public static void adjacentQuantumBatch(GameTestHelper helper) {
        compressor(helper, false, true, true);
    }

    public static void wirelessQuantumBatch(GameTestHelper helper) {
        compressor(helper, true, true, true);
    }

    public static void adjacentQuantumSingle(GameTestHelper helper) {
        compressor(helper, false, false, true);
    }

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
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(pos);
        var targetPos = wireless ? pos.south(3) : pos.south();
        var id = quantum ? "extendedcrafting:compressor" : "avaritia:neutron_compressor";
        var block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow();
        level.setBlockAndUpdate(targetPos, block.defaultBlockState());
        var machine = level.getBlockEntity(targetPos);
        java.util.function.IntFunction<ItemStack> slot;
        try {
            if (quantum) {
                var inventory = machine.getClass().getMethod("getInventory").invoke(machine);
                @SuppressWarnings("unchecked")
                var view = new LegacyItemHandlerView((ResourceHandler<ItemResource>) inventory);
                slot = view::getStackInSlot;
                var catalyst = BuiltInRegistries.ITEM.getOptional(
                        Identifier.parse("extendedcrafting:ultimate_catalyst")).orElseThrow();
                var energy = level.getCapability(Capabilities.Energy.BLOCK, targetPos, Direction.NORTH);
                try (var tx = Transaction.openRoot()) {
                    // Only the material slot accepts automation. Place the catalyst as a player would.
                    var insert = inventory.getClass().getMethod("insert", int.class, ItemResource.class,
                            int.class, TransactionContext.class, boolean.class);
                    checkTrue(helper, (int) insert.invoke(inventory, 2, ItemResource.of(catalyst), 1, tx, true) == 1,
                            "could not set catalyst");
                    checkTrue(helper, energy != null && energy.insert(5_000_001, tx) == 5_000_001,
                            "could not charge quantum compressor");
                    tx.commit();
                }
            } else {
                slot = ((Container) machine)::getItem;
                var cycle = machine.getClass().getMethod("cycleSideModeForNeutronCollector", Direction.class);
                for (var direction : Direction.values()) cycle.invoke(machine, direction);
            }
        } catch (ReflectiveOperationException failure) {
            throw new RuntimeException(failure);
        }
        provider.setAdaptiveBatchEnabled(batch);
        provider.setReturnMode(OverloadedPatternProviderBlockEntity.ReturnMode.OFF);
        if (wireless) {
            provider.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.WIRELESS);
            checkTrue(helper, provider.addOrUpdateConnection(level.dimension(), targetPos, Direction.NORTH),
                    "compressor connected");
        }
        // Default iron recipes need 16 stacks (last 40) or 157 stacks (last 16).
        int recipeSize = quantum ? 10_000 : 1_000;
        int amount = batch ? recipeSize : 100_000;
        var singularity = BuiltInRegistries.ITEM.getOptional(Identifier.parse(
                quantum ? "extendedcrafting:singularity" : "avaritia:singularity")).orElseThrow();
        var source = PatternDetailsHelper.encodeProcessingPattern(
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
            var pattern = logic.getAvailablePatterns().getFirst();
            var inputs = new KeyCounter[] {new KeyCounter()};
            inputs[0].add(AEItemKey.of(Items.IRON_INGOT), amount);
            checkTrue(helper, provider.getMainNode().isActive(), "provider offline");
            if (batch) {
                checkTrue(helper, logic.getBatchCapacity(pattern) > 1, "batch dispatch disabled");
                checkTrue(helper, logic.pushBatch(pattern, inputs, 64) == 63, id + " must accept one copy");
                checkTrue(helper, logic.pushBatch(pattern, inputs, 63) == 63, id + " took extra work");
            } else {
                checkTrue(helper, logic.pushPattern(pattern, inputs), "large input admitted with provider-owned remainder");
            }
        });
        int sample = quantum ? 60 : 14;
        helper.runAfterDelay(40 + sample, () -> {
            long received = materialCount(machine);
            System.out.println("OVERLOAD_REFILL_OBSERVED machine=" + id + " batch=" + batch
                    + " wireless=" + wireless + " elapsed=" + sample + " material=" + received);
            // EC looks up its recipe before copying the first stack to its material filter.
            checkTrue(helper, received == (sample - (quantum ? 1 : 0)) * 64L,
                    "machine missed a refill while consuming: " + received);
            if (!batch) helper.succeed();
        });
        if (!batch) return;
        int fillTicks = Math.ceilDiv(amount, 64) + (quantum ? 1 : 0);
        helper.runAfterDelay(40 + fillTicks, () -> {
            checkTrue(helper, materialCount(machine) == amount && slot.apply(1).isEmpty(),
                    id + " lost or duplicated the tail after " + fillTicks + " ticks: " + materialCount(machine));
        });
        helper.succeedWhen(() -> {
            var output = slot.apply(0);
            checkTrue(helper, output.getCount() == 1 && output.is(singularity),
                    id + " did not make a singularity: " + output);
            checkTrue(helper, materialCount(machine) == 0 && slot.apply(1).isEmpty(),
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

    private static void checkTrue(GameTestHelper helper, boolean condition, String message) {
        if (!condition) helper.fail(Component.literal(message));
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
