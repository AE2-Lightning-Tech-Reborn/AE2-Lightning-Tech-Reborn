package com.moakiee.ae2lt.machine.largeoverload;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders;
import com.moakiee.ae2lt.me.key.LightningKey;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("ae2lt_arc")
@PrefixGameTestTemplate(false)
public final class ArcFactoryGameTests {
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
