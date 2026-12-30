package com.moakiee.ae2lt.machine.largeoverload;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryApi;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.arc.ArcProcessingGameTests;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders;
import com.moakiee.ae2lt.me.key.LightningKey;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("ae2lt_arc")
@PrefixGameTestTemplate(false)
public final class ArcFactoryGameTests {
    @GameTest(template = "empty", batch = "arc_factory_variants", timeoutTicks = 240)
    public static void executeAndWithdrawBothVariants(GameTestHelper h) {
        runVariants(h, ArcFactoryOrders.compile(ResourceLocation.parse("test:variants"), ArcProcessingGameTests.phaseOrders()));
    }

    @GameTest(template = "empty", batch = "arc_factory_automatic", timeoutTicks = 240)
    public static void executeAutomaticallyDerivedVariants(GameTestHelper helper) {
        var json = com.google.gson.JsonParser.parseString("""
                {"input_block":"clay","state_machine":{"initial":"raw","states":{
                  "raw":{"transitions":[{"length_groups":[[6]],"ingredients":[["gold_block","diamond_block"],
                      ["iron_ingot","diamond_block"]],"next":"warm"}]},
                  "warm":{"transitions":[
                    {"length_groups":[[4,4]],"ingredients":[["coal"],["charcoal"]],"next":"warm"},
                    {"length_groups":[[8,8]],"ticks":2,"ingredients":[["iron_ingot","copper_block","diamond_block"],
                      ["copper_ingot","diamond_block"]],"next":"light"},
                    {"length_groups":[[12]],"ingredients":[["iron_ingot","copper_block","diamond_block"],
                      ["copper_ingot","diamond_block"]],"next":"dark"}]}
                },"results":{"light":"prismarine","dark":"dark_prismarine"}}}
                """).getAsJsonObject();
        var program = com.moakiee.ae2lt.arc.engine.ArcProgramCodec.parse(json, false);
        var orders = ArcFactoryOrders.compile(ResourceLocation.parse("test:auto_variants"), program);
        helper.assertTrue(orders.size() == 2, "Expected exactly two automatic orders");
        runVariants(helper, orders);
    }

    private static void runVariants(GameTestHelper helper, List<LargeFactoryRecipeDefinition> orders) {
        var process = ArcFactoryOrders.PROCESS;
        new LargeFactoryGameTests.Fixture(helper, false, false).ready(f -> {
            for (var order : orders) LargeFactoryApi.addRecipe(process, order);
            var inputs = List.of(Items.CLAY, Items.GOLD_BLOCK, Items.COPPER_BLOCK, Items.DIAMOND_BLOCK).stream()
                    .map(item -> new GenericStack(AEItemKey.of(item), 1)).toList();
            var variants = List.of(Items.PRISMARINE, Items.DARK_PRISMARINE);
            f.process.inventory().setStackInSlot(0, new ItemStack(ArcRegistration.ARC_PROCESS_CORE.get()));
            f.store.put(LightningKey.HIGH_VOLTAGE, 2);
            for (int i = 0; i < variants.size(); i++) {
                var outputs = List.of(variants.get(i), Items.COPPER_INGOT, Items.DIAMOND_BLOCK).stream()
                        .map(item -> new GenericStack(AEItemKey.of(item), 1)).toList();
                f.hatch.inventory().setItemDirect(i, PatternDetailsHelper.encodeProcessingPattern(inputs, outputs));
            }
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(f.hatch.getAvailablePatterns().size() == 2
                    && !f.hatch.patternIndexing(), "Waiting for both variants"))
                    .thenExecute(() -> {
                        try {
                            for (var entry : f.hatch.entries()) {
                                var template = inputs.stream().map(in -> LargeFactoryAmounts.counter(
                                        java.util.Map.of(in.what(), in.amount()))).toArray(KeyCounter[]::new);
                                var returned = new KeyCounter();
                                helper.assertTrue(f.hatch.pushPattern(entry.pattern, template, out -> {
                                    out.forEach(e -> returned.add(e.getKey(), e.getLongValue()));
                                    return true;
                                }), "Dispatch " + entry.slot + " " + entry.status);
                                helper.assertTrue(returned.get(AEItemKey.of(variants.get(entry.slot))) == 1
                                        && returned.get(AEItemKey.of(variants.get(1 - entry.slot))) == 0
                                        && returned.get(AEItemKey.of(Items.COPPER_INGOT)) == 1
                                        && returned.get(AEItemKey.of(Items.DIAMOND_BLOCK)) == 1, "Wrong return");
                            }
                        } finally {
                            for (var order : orders) LargeFactoryApi.removeRecipe(process, order.id());
                        }
                    }).thenWaitUntil(() -> helper.assertTrue(f.hatch.getAvailablePatterns().isEmpty()
                            && f.hatch.entries().size() == 2 && f.hatch.entries().stream().allMatch(e -> e.bound() == null),
                            "Removed orders left stale bindings")).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "arc_factory_hatch", timeoutTicks = 240)
    public static void coreHatchControlsActualPatterns(GameTestHelper h) {
        new LargeFactoryGameTests.Fixture(h, false, false).ready(f -> {
            var blank = AEItemKey.of(ArcRegistration.IONIZED_ALLOY_BLANK.get());
            var alloy = AEItemKey.of(ArcRegistration.IONIZED_ALLOY_BLOCK.get());
            var core = ArcRegistration.ARC_PROCESS_CORE.get();
            var process = ArcFactoryOrders.PROCESS;
            f.hatch.inventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(blank, 2)), List.of(new GenericStack(alloy, 2))));
            h.startSequence().thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing()
                    && !f.hatch.entries().isEmpty(), "Index pattern"))
                    .thenExecute(() -> {
                        h.assertTrue(!f.controller.access().allows(process) && f.hatch.getAvailablePatterns().isEmpty(),
                                "Unlicensed pattern became available");
                        h.assertTrue(f.process.inventory().insertItem(0, new ItemStack(core), false).isEmpty(),
                                "Hatch rejected arc process core");
                    }).thenWaitUntil(() -> h.assertTrue(f.controller.access().allows(process)
                            && !f.hatch.getAvailablePatterns().isEmpty(), "Authorize pattern"))
                    .thenExecute(() -> {
                        var entry = f.hatch.entries().getFirst();
                        var inputs = new KeyCounter();
                        inputs.add(blank, 2);
                        var outputs = new KeyCounter();
                        f.store.put(LightningKey.HIGH_VOLTAGE, 2);
                        h.assertTrue(f.hatch.pushPattern(entry.pattern, new KeyCounter[]{inputs}, out -> {
                            out.forEach(e -> outputs.add(e.getKey(), e.getLongValue()));
                            return true;
                        }), "Execute double batch " + entry.status);
                        h.assertTrue(outputs.get(alloy) == 2 && f.store.get(LightningKey.HIGH_VOLTAGE) == 0,
                                "Wrong output or fee");
                        h.assertTrue(f.process.inventory().extractItem(0, 1, false).is(core), "Core was consumed");
                    }).thenWaitUntil(() -> h.assertTrue(!f.controller.access().allows(process)
                            && f.hatch.entries().getFirst().bound() == null && f.hatch.getAvailablePatterns().isEmpty(),
                            "Pattern stayed available after removal")).thenSucceed();
        });
    }
}
