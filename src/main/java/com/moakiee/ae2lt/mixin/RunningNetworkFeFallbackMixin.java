package com.moakiee.ae2lt.mixin;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.me.Grid;
import appeng.me.service.EnergyService;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.logic.energy.WirelessAeFallback;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = EnergyService.class, remap = false)
public abstract class RunningNetworkFeFallbackMixin {
    @Shadow @Final private Grid grid;
    @Shadow private boolean hasPower;
    @Shadow private boolean publicHasPower;
    @Shadow private double tickDrainPerTick;
    @Unique private int ae2lt$maintenanceDepth;

    @WrapOperation(method = "onServerEndTick", at = @At(value = "INVOKE",
            target = "Lappeng/me/service/EnergyService;extractAEPower(DLappeng/api/config/Actionable;Lappeng/api/config/PowerMultiplier;)D"))
    private double ae2lt$maintenanceRequest(EnergyService self, double amount, Actionable mode, PowerMultiplier multiplier,
                                            Operation<Double> original) {
        ae2lt$maintenanceDepth++;
        try { return original.call(self, amount, mode, multiplier); }
        finally { ae2lt$maintenanceDepth--; }
    }

    @ModifyReturnValue(method = "extractAEPower", at = @At("RETURN"))
    private double ae2lt$supplementRunningGrid(double original, double amount, Actionable mode, PowerMultiplier multiplier) {
        if (!hasPower || !publicHasPower || amount <= original || original < 0
                || !Double.isFinite(amount) || !Double.isFinite(original)) {
            return original;
        }
        double supplied = WirelessAeFallback.supplement(grid, true,
                amount, original, mode, multiplier, ae2lt$maintenanceDepth > 0);
        if (supplied == original) {
            return original;
        }
        if (mode == Actionable.MODULATE) tickDrainPerTick += multiplier.multiply(supplied - original);
        return supplied;
    }
}
