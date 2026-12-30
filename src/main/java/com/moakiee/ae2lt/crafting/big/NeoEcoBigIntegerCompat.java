package com.moakiee.ae2lt.crafting.big;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import com.moakiee.thunderbolt.compat.neoeco.NeoEcoFastPathCompat;
import com.moakiee.thunderbolt.core.crafting.batch.BatchCopyLimitPattern;
import com.moakiee.thunderbolt.core.storage.big.BigAmounts;
import java.math.BigDecimal;
import java.math.BigInteger;
import net.minecraft.world.level.Level;

/** Exact physical handover to an ECO FX lane; the CPU continues to own escrow and waiting. */
final class NeoEcoBigIntegerCompat {
    private static final BigInteger MAX_AMOUNT = BigInteger.ONE.shiftLeft(BigAmounts.MAX_BITS).subtract(BigInteger.ONE);
    private static final BigDecimal MAX_POWER = new BigDecimal(Double.MAX_VALUE);

    private NeoEcoBigIntegerCompat() {}

    static boolean dispatch(BigCraftingJob job, BigProviderRecipe recipe, IPatternDetails pattern,
            ICraftingProvider provider, Level level, IEnergyService energy, Runnable changed) {
        if (job.dispatchFailed || job.returning || !recipe.sharedInputs().isEmpty()) return false;
        BigInteger requested = job.remainingStepCopies();
        if (pattern instanceof BatchCopyLimitPattern limit)
            requested = requested.min(BigInteger.valueOf(Math.max(1, limit.maxBatchCopies())));
        for (var input : recipe.inputs().entrySet())
            requested = requested.min(job.escrow.getOrDefault(input.getKey(), BigInteger.ZERO)
                    .divide(BigInteger.valueOf(input.getValue())));
        for (var output : recipe.outputs().entrySet())
            requested = requested.min(MAX_AMOUNT.subtract(job.waiting.getOrDefault(output.getKey(), BigInteger.ZERO))
                    .divide(BigInteger.valueOf(output.getValue())));
        if (requested.signum() <= 0 || fitsLongBatch(recipe, requested)) return false;
        double singlePower = 0;
        for (var input : recipe.inputs().entrySet())
            singlePower += (double) input.getValue() / Math.max(1, input.getKey().getAmountPerOperation());
        if (!Double.isFinite(singlePower) || singlePower < 0) return false;
        var unitPower = BigDecimal.valueOf(singlePower);
        if (singlePower > 0) {
            var wantedExact = unitPower.multiply(new BigDecimal(requested));
            double wanted = wantedExact.min(MAX_POWER).doubleValue();
            double available = energy.extractAEPower(wanted, Actionable.SIMULATE, PowerMultiplier.CONFIG);
            if (!Double.isFinite(available) || available <= 0) return false;
            if (available < wanted || wantedExact.compareTo(MAX_POWER) > 0)
                requested = requested.min(new BigDecimal(Math.min(wanted, available))
                        .divideToIntegralValue(unitPower).toBigIntegerExact());
        }
        if (requested.signum() <= 0 || fitsLongBatch(recipe, requested)) return false;
        NeoEcoFastPathCompat.ExactBatch batch;
        try {
            batch = NeoEcoFastPathCompat.prepareExact(provider, pattern, recipe.template(),
                    requested, level, job.id);
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
        if (batch == null) return false;
        var offered = BigCraftingTransfer.of(recipe, batch.craftCount());
        job.reserve(offered);
        changed.run();
        try {
            boolean accepted = batch.submit();
            job.settle(offered, accepted ? offered : BigCraftingTransfer.of(recipe, BigInteger.ZERO));
            if (accepted && singlePower > 0)
                energy.extractAEPower(unitPower.multiply(new BigDecimal(batch.craftCount())).doubleValue(),
                        Actionable.MODULATE, PowerMultiplier.CONFIG);
            changed.run();
            return accepted;
        } catch (RuntimeException | LinkageError uncertain) {
            job.failDispatch();
            changed.run();
            appeng.core.AELog.warn("[ae2lt] Exact order %s stopped after FX submission failure: %s",
                    job.id, uncertain);
            return false;
        }
    }

    private static boolean fitsLongTotals(java.util.Map<appeng.api.stacks.AEKey, Long> units, long count) {
        for (long unit : units.values()) if (count > Long.MAX_VALUE / unit) return false;
        return true;
    }

    private static boolean fitsLongBatch(BigProviderRecipe recipe, BigInteger count) {
        return count.bitLength() <= 63 && fitsLongTotals(recipe.inputs(), count.longValueExact())
                && fitsLongTotals(recipe.outputs(), count.longValueExact());
    }
}
