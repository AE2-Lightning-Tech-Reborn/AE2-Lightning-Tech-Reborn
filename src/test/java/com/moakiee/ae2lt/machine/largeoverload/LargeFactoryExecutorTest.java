package com.moakiee.ae2lt.machine.largeoverload;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class LargeFactoryExecutorTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @BeforeAll
    static void bootstrap() {
        if (net.neoforged.fml.loading.LoadingModList.get() == null) {
            net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.List.of(), Map.of());
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void entryRejectsPatternsWithEmptyOutputsBeforeMenuOrMatchingCanCrash() {
        var stone = AEItemKey.of(Items.STONE);
        var emptyOutputPattern = new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return stone; }
            @Override public IInput[] getInputs() { return new IInput[0]; }
            @Override public List<GenericStack> getOutputs() { return List.of(); }
            @Override public boolean supportsPushInputsToExternalInventory() { return true; }
        };
        assertThrows(IllegalArgumentException.class,
                () -> new LargeFactoryHatchBlockEntity.Entry(emptyOutputPattern, 0, null));
    }

    @Test
    void ieee754HalfUlpEnergyCreditRequiresNextUpToAvoidPermanentPaymentChangedLoop() {
        double needed = Math.scalb(1.0, 40) + Math.scalb(1.0, -12);
        double credit = Math.scalb(1.0, -13); // > 1e-6, survives ledger residual threshold
        assertTrue(credit > 1e-6);
        // Raw subtraction loses half an ULP on round-to-even, reproducing the stall before the fix.
        double rawShortfall = needed - credit;
        assertTrue(credit + rawShortfall < needed, "raw subtraction must demonstrate the IEEE-754 under-shoot");

        double safeShortfall = LargeFactoryExecutor.shortfallToReach(credit, needed);
        assertTrue(credit + safeShortfall >= needed, "adjusted shortfall must satisfy credit + shortfall >= needed");
        assertTrue(safeShortfall <= rawShortfall + Math.ulp(needed) * 2.0, "adjustment must stay within ULP bounds");
    }

    @Test
    void largeEnergyReceiptToleranceScalesWithUlpWhileRejectingOverExtraction() {
        double largeShortfall = 1.0e12;
        double oneUlp = Math.ulp(largeShortfall);
        assertTrue(oneUlp > 1e-7, "1 ULP at 1e12 AE exceeds the old fixed 1e-7 tolerance");
        assertTrue(oneUlp <= LargeFactoryExecutor.energyTolerance(largeShortfall),
                "1 ULP rounding at large T4 batches must not crash with Invalid ME energy receipt");
        assertTrue(1.0 > LargeFactoryExecutor.energyTolerance(largeShortfall),
                "significant over-extraction must still be rejected");
        assertEquals(1e-6, LargeFactoryExecutor.energyTolerance(100.0));
    }
}
