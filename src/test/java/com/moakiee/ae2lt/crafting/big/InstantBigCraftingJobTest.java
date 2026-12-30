package com.moakiee.ae2lt.crafting.big;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.moakiee.thunderbolt.core.crafting.big.BigExecutionProgram;
import com.moakiee.thunderbolt.core.crafting.planner.CraftInput;
import com.moakiee.thunderbolt.core.crafting.planner.CraftPattern;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class InstantBigCraftingJobTest {
    @BeforeAll static void bootstrap() {
        BigCraftingPlanBytesTest.bootstrapMinecraft();
    }

    @Test void takesOverOnlyTheUnsentSuffixOfARepeatedBlock() {
        AEKey raw = AEItemKey.of(Items.DIRT);
        AEKey middle = AEItemKey.of(Items.GRAVEL);
        AEKey out = AEItemKey.of(Items.NETHER_STAR);
        var n = BigInteger.TEN.pow(100);
        var first = new CraftPattern<>(middle, 1, List.of(CraftInput.of(raw, 1)), null);
        var last = new CraftPattern<>(out, 1, List.of(CraftInput.of(middle, 2)), null);
        var program = BigExecutionProgram.of(List.of(BigExecutionProgram.block(List.of(
                new BigExecutionProgram.Step<>(first, BigInteger.TWO),
                new BigExecutionProgram.Step<>(last, BigInteger.ONE)), n)));
        var job = new BigCraftingJob(out, n, program);
        assertFalse(job.settleRemaining());
        assertTrue(job.escrow.isEmpty());
        job.escrow.putAll(program.required());
        job.beginStreaming();
        var slice = new BigCraftingTransfer(BigInteger.ONE, Map.of(raw, BigInteger.ONE), Map.of(middle, BigInteger.ONE));
        job.reserve(slice);
        job.settle(slice, slice);
        assertFalse(job.settleRemaining());
        assertEquals(n.shiftLeft(1).subtract(BigInteger.ONE), job.escrow.get(raw));
        assertEquals(1, job.receive(middle, 1, Actionable.MODULATE));
        assertTrue(job.settleRemaining());
        assertTrue(job.returning);
        assertEquals(Map.of(out, n), job.escrow);
        assertFalse(job.settleRemaining());
        assertEquals(Map.of(out, n), job.escrow);
    }
}
