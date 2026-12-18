package com.moakiee.ae2lt.debug;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.crafting.CraftingPlan;
import appeng.me.service.CraftingService;

import com.moakiee.ae2lt.crafting.big.BigCraftingMenus;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPoolHost;
import com.moakiee.ae2lt.integration.pigmeecraft.CreativePigmeeCrafting;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.logic.tianshu.TianshuCraftingCpuHost;
import com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;
import com.moakiee.thunderbolt.core.storage.big.BigStorageOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_creative_pigmee")
@PrefixGameTestTemplate(false)
public final class CreativePigmeeGameTests {
    private static Block pigmee(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("pigmeecraft", name)).orElseThrow();
    }

    /** Energy cell, infinite cell drive and the given pigmee unit with a creative pigmee on top. */
    private static TimeWheelCraftingCpuPoolHost placeUnit(GameTestHelper h, String unit) {
        var level = h.getLevel();
        var hub = h.absolutePos(new BlockPos(5, 2, 11));
        level.setBlockAndUpdate(hub, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(hub.east(), AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(hub.east());
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));
        level.setBlockAndUpdate(hub.west(), pigmee(unit).defaultBlockState());
        level.setBlockAndUpdate(hub.west().above(), pigmee("creative_pigmee_fumo").defaultBlockState());
        return (TimeWheelCraftingCpuPoolHost) level.getBlockEntity(hub.west());
    }

    @GameTest(template = "workstation_test", timeoutTicks = 160)
    public static void ordinaryUnitBoost(GameTestHelper h) {
        var level = h.getLevel();
        var host = placeUnit(h, "pigmee_mentalmath_unit");
        var above = ((net.minecraft.world.level.block.entity.BlockEntity) host).getBlockPos().above();
        h.runAfterDelay(40, () -> {
            var grid = host.getGrid();
            var pool = host.getTimeWheelCraftingCpuPool();
            var storage = grid.getStorageService().getInventory();
            var crafting = (CraftingService) grid.getCraftingService();
            var src = IActionSource.empty();
            h.assertTrue(CreativePigmeeCrafting.boosted(host) && !CreativePigmeeCrafting.active(host), "boost only");
            h.assertTrue(pool.hasInfiniteStorage() && pool.getCoProcessors() == 16_383 && pool.hasUnboundedBatch(),
                    "unlimited storage and 16384 parallel");
            var dirt = AEItemKey.of(Items.DIRT);
            var star = AEItemKey.of(Items.NETHER_STAR);
            var pattern = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(dirt, 2)), List.of(new GenericStack(star, 1))), level);
            var calls = new AtomicInteger();
            crafting.addGlobalCraftingProvider(new ICraftingProvider() {
                public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                public boolean isBusy() { return false; }
                public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    calls.incrementAndGet();
                    return false;
                }
            });
            storage.insert(dirt, 40, Actionable.MODULATE, src);
            var used = new KeyCounter();
            used.add(dirt, 20);
            // The unit holds 256 bytes on its own: the first order fits, the second needs the doll.
            for (long bytes : new long[] {200, 512}) {
                var plan = new CraftingPlan(new GenericStack(star, 10), bytes, false, false, used,
                        new KeyCounter(), new KeyCounter(), Map.of(pattern, 10L));
                h.assertTrue(pool.submitJob(grid, plan, src, null).successful(), "order of " + bytes + " bytes");
            }
            pool.tickCraftingLogic(grid.getEnergyService(), crafting);
            h.assertTrue(calls.get() > 0 && pool.getActiveCpus().size() == 2
                    && storage.extract(star, 1, Actionable.SIMULATE, src) == 0, "boosted unit still dispatches");

            level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
            pool.tickCraftingLogic(grid.getEnergyService(), crafting);
            // The unit passes its PARALLELISM of 1 as the co-processor count.
            h.assertTrue(pool.getTotalStorage() == 256 && pool.getCoProcessors() == 1 && !pool.hasUnboundedBatch(),
                    "limits restored");
            h.assertTrue(pool.getActiveCpus().size() == 1 && pool.getActiveCpus().get(0).getCoProcessors() == 1
                    && pool.getAvailableStorage() == 56, "oversized order cancelled, fitting order kept");
            h.assertTrue(storage.extract(dirt, 41, Actionable.SIMULATE, src) == 20, "cancelled order refunded");
            var plan = new CraftingPlan(new GenericStack(star, 10), 512, false, false, used,
                    new KeyCounter(), new KeyCounter(), Map.of(pattern, 10L));
            h.assertTrue(!pool.submitJob(grid, plan, src, null).successful(), "too large without the doll");
            h.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 160)
    public static void arithmeticUnit(GameTestHelper h) {
        var level = h.getLevel();
        var host = placeUnit(h, "big_pigmee_mentalmath_unit");
        var pos = ((net.minecraft.world.level.block.entity.BlockEntity) host).getBlockPos();
        var doll = pigmee("creative_pigmee_fumo");
        h.runAfterDelay(40, () -> {
            h.assertTrue(CreativePigmeeCrafting.active(host) && host.isCpuActive(), "active CPU and doll");
            var grid = host.getGrid();
            var pool = host.getTimeWheelCraftingCpuPool();
            var storage = grid.getStorageService().getInventory();
            var crafting = (CraftingService) grid.getCraftingService();
            var src = IActionSource.empty();
            var dirt = AEItemKey.of(Items.DIRT);
            var star = AEItemKey.of(Items.NETHER_STAR);
            var extra = AEItemKey.of(Items.DIAMOND);
            var middle = AEItemKey.of(Items.GRAVEL);
            var first = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(dirt, 2)),
                    List.of(new GenericStack(middle, 3), new GenericStack(extra, 5))), level);
            var last = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(middle, 3)), List.of(new GenericStack(star, 2))), level);
            var calls = new AtomicInteger();
            crafting.addGlobalCraftingProvider(new ICraftingProvider() {
                public List<IPatternDetails> getAvailablePatterns() { return List.of(first, last); }
                public boolean isBusy() { return false; }
                public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs) {
                    calls.incrementAndGet();
                    return false;
                }
            });

            long n = 1_000_000_000L;
            var used = new KeyCounter();
            used.add(dirt, 2 * n);
            var plan = new CraftingPlan(new GenericStack(star, 2 * n - 1), 512, false, false, used,
                    new KeyCounter(), new KeyCounter(), Map.of(first, n, last, n));
            h.assertTrue(!pool.submitJob(grid, plan, src, null).successful(), "missing dirt rejected");
            storage.insert(dirt, 2 * n + 1, Actionable.MODULATE, src);
            var submitted = pool.submitJob(grid, plan, src, null);
            h.assertTrue(submitted.successful(), "ordinary order " + submitted);
            pool.tickCraftingLogic(grid.getEnergyService(), crafting);
            h.assertTrue(calls.get() == 0 && pool.getActiveCpus().isEmpty(), "one tick without dispatch");
            h.assertTrue(storage.extract(star, Long.MAX_VALUE, Actionable.MODULATE, src) == 2 * n
                    && storage.extract(extra, Long.MAX_VALUE, Actionable.MODULATE, src) == 5 * n
                    && storage.extract(middle, Long.MAX_VALUE, Actionable.SIMULATE, src) == 0
                    && storage.extract(dirt, Long.MAX_VALUE, Actionable.SIMULATE, src) == 1,
                    "net product, surplus, byproduct and debited raw stock");

            checkCake(h, host);
            checkSeed(h, host);
            var big = BigCraftingMenus.service(pool);
            var quantity = BigInteger.TEN.pow(35);
            var target = quantity.shiftLeft(1);
            h.assertTrue(BigStorageOps.insert(storage, dirt, target, Actionable.MODULATE, src).equals(target), "seed exact");
            var exact = big.preview(star, target, src).join();
            h.assertTrue(big.submit(star, target, exact, src), "submit exact " + exact);
            big.toggleSuspended();
            big.tick();
            h.assertTrue(big.busy() && calls.get() == 0, "paused order stays paused");
            big.toggleSuspended();
            big.tick();
            h.assertTrue(!big.busy() && calls.get() == 0, "one exact tick without dispatch");
            var amounts = BigStorageOps.snapshot(storage, src);
            h.assertTrue(target.equals(amounts.get(star)) && quantity.multiply(BigInteger.valueOf(5)).equals(amounts.get(extra))
                    && BigInteger.ONE.equals(amounts.get(dirt)) && !amounts.containsKey(middle), "exact balance " + amounts);

            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            h.assertTrue(!CreativePigmeeCrafting.active(host), "removed doll");
            level.setBlockAndUpdate(pos.above(2), doll.defaultBlockState());
            h.assertTrue(!CreativePigmeeCrafting.active(host), "one-block gap does not trigger");
            level.setBlockAndUpdate(pos.above(), pigmee("pigmee_fumo").defaultBlockState());
            h.assertTrue(!CreativePigmeeCrafting.active(host), "normal pigmee does not trigger");
            storage.insert(dirt, 2 * n, Actionable.MODULATE, src);
            h.assertTrue(pool.submitJob(grid, plan, src, null).successful(), "submit after removal");
            pool.tickCraftingLogic(grid.getEnergyService(), crafting);
            h.assertTrue(calls.get() > 0 && !pool.getActiveCpus().isEmpty(), "provider dispatch restored");
            var previous = calls.get();
            level.setBlockAndUpdate(pos.above(), doll.defaultBlockState());
            pool.tickCraftingLogic(grid.getEnergyService(), crafting);
            h.assertTrue(calls.get() == previous && pool.getActiveCpus().isEmpty(), "doll takes over blocked order");
            h.succeed();
        });
    }

    private static void checkCake(GameTestHelper h, TimeWheelCraftingCpuPoolHost host) {
        var level = h.getLevel();
        var recipe = level.getRecipeManager().byKey(ResourceLocation.withDefaultNamespace("cake")).orElseThrow();
        var slots = new Item[] {Items.MILK_BUCKET, Items.MILK_BUCKET, Items.MILK_BUCKET,
                Items.SUGAR, Items.EGG, Items.SUGAR, Items.WHEAT, Items.WHEAT, Items.WHEAT};
        var pattern = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeCraftingPattern(
                new RecipeHolder<>(recipe.id(), (CraftingRecipe) recipe.value()),
                Arrays.stream(slots).map(ItemStack::new).toArray(ItemStack[]::new), new ItemStack(Items.CAKE),
                false, false), level);
        var grid = host.getGrid();
        var pool = host.getTimeWheelCraftingCpuPool();
        var storage = grid.getStorageService().getInventory();
        var src = IActionSource.empty();
        var used = new KeyCounter();
        for (var item : slots) {
            used.add(AEItemKey.of(item), 100);
            storage.insert(AEItemKey.of(item), 100, Actionable.MODULATE, src);
        }
        var cake = AEItemKey.of(Items.CAKE);
        var plan = new CraftingPlan(new GenericStack(cake, 100), 512, false, false, used,
                new KeyCounter(), new KeyCounter(), Map.of(pattern, 100L));
        h.assertTrue(pool.submitJob(grid, plan, src, null).successful(), "crafting order");
        pool.tickCraftingLogic(grid.getEnergyService(), grid.getCraftingService());
        h.assertTrue(storage.extract(cake, 101, Actionable.MODULATE, src) == 100
                && storage.extract(AEItemKey.of(Items.BUCKET), 301, Actionable.MODULATE, src) == 300,
                "cake returns all milk containers");
    }

    private static void checkSeed(GameTestHelper h, TimeWheelCraftingCpuPoolHost host) {
        var level = h.getLevel();
        var seed = AEItemKey.of(Items.EMERALD);
        var raw = AEItemKey.of(Items.REDSTONE);
        var output = AEItemKey.of(Items.PAPER);
        var encoded = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(seed, 1), new GenericStack(raw, 1)),
                List.of(new GenericStack(seed, 1), new GenericStack(output, 1)));
        var payload = new ClosedLoopPatternPayload(
                List.of(new ClosedLoopMemberPattern(SourcePatternSnapshot.fromItemStack(encoded, level.registryAccess()), 1)),
                List.of(new GenericStack(seed, 1)), List.of(new GenericStack(raw, 1)),
                List.of(new GenericStack(output, 1)), 1, 1, true);
        var item = (ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get();
        var pattern = new Ae2ClosedLoopPatternDetails(AEItemKey.of(item.createStack(payload, level.registryAccess())), payload, level,
                ((TianshuCraftingCpuHost) host).getTianshuId());
        var grid = host.getGrid();
        var pool = host.getTimeWheelCraftingCpuPool();
        var storage = grid.getStorageService().getInventory();
        var src = IActionSource.empty();
        var used = new KeyCounter();
        used.add(seed, 1);
        used.add(raw, 1000);
        storage.insert(seed, 1, Actionable.MODULATE, src);
        storage.insert(raw, 1000, Actionable.MODULATE, src);
        var plan = LoopCraftingPlan.wrapIfNeeded(new CraftingPlan(new GenericStack(output, 1000), 512, false,
                false, used, new KeyCounter(), new KeyCounter(), Map.of(pattern, 1000L)));
        h.assertTrue(pool.submitJob(grid, plan, src, null).successful(), "closed loop order");
        pool.tickCraftingLogic(grid.getEnergyService(), grid.getCraftingService());
        h.assertTrue(host.extractReusableSeed(seed, 2, Actionable.SIMULATE) == 1
                && storage.extract(seed, 1, Actionable.SIMULATE, src) == 0
                && storage.extract(output, 1001, Actionable.MODULATE, src) == 1000, "one reusable seed returned");
    }

    @GameTest(template = "workstation_test")
    public static void tianshuAndHint(GameTestHelper h) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(1, 2, 1));
        var doll = pigmee("creative_pigmee_fumo");
        var fixture = TianshuDispatchOptimizationGameTests.buildTianshu(level, origin, true);
        level.setBlockAndUpdate(origin.above(), doll.defaultBlockState());
        fixture.controller().scanNow();
        h.assertTrue(fixture.controller().isFormed() && !CreativePigmeeCrafting.active(fixture.controller())
                && !CreativePigmeeCrafting.boosted(fixture.controller()), "multidimensional Tianshu is not affected");
        var tooltip = new ItemStack(doll).getTooltipLines(Item.TooltipContext.of(level), null, TooltipFlag.NORMAL);
        h.assertTrue(tooltip.stream().filter(line -> line.toString().contains("tooltip.ae2lt.creative_pigmee.")).count() == 2,
                "creative pigmee tooltip");
        h.succeed();
    }
}
