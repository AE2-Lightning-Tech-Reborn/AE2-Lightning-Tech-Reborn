package com.moakiee.ae2lt.machine.crystalcatalyzer;

import java.util.Optional;

import appeng.api.networking.ticking.TickRateModulation;

import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.machine.common.AbstractGridRecipeMachineLogic;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerLockedRecipe;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipeCandidate;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipeService;

/**
 * Grid/standalone tick driver for the crystal catalyzer. No speed card support —
 * {@link #getMaxEnergyPerTickForSpeedCards} returns a single constant cap.
 */
public final class CrystalCatalyzerLogic extends AbstractGridRecipeMachineLogic<
        CrystalCatalyzerBlockEntity,
        CrystalCatalyzerLockedRecipe,
        CrystalCatalyzerRecipeCandidate> {

    private static final long MAX_ENERGY_PER_TICK = 200_000L;

    private long lastStandaloneGameTime = Long.MIN_VALUE;
    private TickRateModulation lastStandaloneModulation = TickRateModulation.SLOWER;

    public CrystalCatalyzerLogic(CrystalCatalyzerBlockEntity host) {
        super(host);
    }

    public void tickStandalone() {
        if (host.getCatalyzerSettings().standalone()) {
            tickMachine();
        }
    }

    @Override
    protected TickRateModulation tickMachine() {
        if (host.getLevel() != null && !host.isRemoved() && !host.isClientSide()
                && !host.getRedstoneControl().isEnabled()) {
            host.setWorking(false);
            // Keep exporting completed stock so a level emitter can observe it.
            return host.pushOutResult() ? TickRateModulation.URGENT : TickRateModulation.SLOWER;
        }
        if (!host.getCatalyzerSettings().standalone()) {
            return super.tickMachine();
        }
        var level = host.getLevel();
        if (host.isRemoved() || level == null || level.isClientSide()) {
            return TickRateModulation.SLEEP;
        }
        // 加速器可能在同一世界刻重复调用 BE ticker 或 grid tick；每刻最多推进一次。
        // 不补算跳过的刻，缺水、堵输出和区块卸载期间不会积累加工进度。
        long gameTime = level.getGameTime();
        if (gameTime == lastStandaloneGameTime) {
            return lastStandaloneModulation;
        }
        lastStandaloneGameTime = gameTime;
        lastStandaloneModulation = super.tickMachine();
        return lastStandaloneModulation;
    }

    @Override
    protected int getMinProcessTicks() {
        return host.getMinimumProcessTicks();
    }

    @Override
    protected int minimumPoweredCycleTicks(CrystalCatalyzerLockedRecipe lockedRecipe) {
        return lockedRecipe.minProcessTicks() > 0 ? host.getMinimumProcessTicks() : 0;
    }

    @Override
    protected long getMaxEnergyPerTickForSpeedCards(int speedCards) {
        return MAX_ENERGY_PER_TICK;
    }

    @Override
    protected long getTotalEnergy(CrystalCatalyzerLockedRecipe lockedRecipe) {
        return host.getCatalyzerSettings().energyFree() ? 0L : lockedRecipe.totalEnergy();
    }

    @Override
    protected boolean shouldRechargeFromAppliedFlux() {
        return !host.getCatalyzerSettings().energyFree();
    }

    @Override
    protected void onEnergyFreeProcessingTick() {
        host.advanceEnergyFreeProcessingTick();
    }

    @Override
    protected Optional<CrystalCatalyzerRecipeCandidate> validateLockedRecipe(
            CrystalCatalyzerLockedRecipe lockedRecipe) {
        return CrystalCatalyzerRecipeService.findRecipeById(host.getLevel(), lockedRecipe.recipeId())
                .filter(candidate -> lockedRecipe.matchesRequirements(candidate.recipe().value()))
                .filter(candidate -> !host.getCatalyzerSettings().waterOnly()
                        || (candidate.recipe().value().isWaterRecipe()
                                && host.getInventory().getStackInSlot(CrystalCatalyzerInventory.SLOT_CATALYST).getCount()
                                        >= host.getCatalyzerSettings().minimumCatalysts()))
                .filter(candidate -> candidate.recipe().value().mode() == host.getMode())
                // Missing fluid pauses the locked cycle in canAcceptOutputThisTick;
                // it must not discard already paid energy or select a different fluid recipe.
                .filter(candidate -> candidate.recipe().value().catalystMatches(
                        host.getInventory().getStackInSlot(CrystalCatalyzerInventory.SLOT_CATALYST)));
    }

    @Override
    protected boolean canAcceptOutputThisTick(CrystalCatalyzerLockedRecipe lockedRecipe) {
        // Validate the saved fluid contract before waiting for resources. In particular,
        // a legacy water-based Fluxite snapshot must not wait forever after its recipe
        // changes to Strange Matter and the player supplies the new fluid.
        var candidate = CrystalCatalyzerRecipeService.findRecipeById(host.getLevel(), lockedRecipe.recipeId());
        if (candidate.isEmpty() || !lockedRecipe.matchesRequirements(candidate.get().recipe().value())
                || (host.getCatalyzerSettings().waterOnly() && !candidate.get().recipe().value().isWaterRecipe())) {
            host.abortProcessing();
            return false;
        }
        // Removing a required matrix pauses the original cycle without spending more resources.
        if (lockedRecipe.requiresMatrix() && !host.getInventory().hasLightningCollapseMatrix()) return false;
        return host.canAcceptLockedRecipeOutput(lockedRecipe)
                && host.canAdvanceLockedRecipe(lockedRecipe);
    }
}
