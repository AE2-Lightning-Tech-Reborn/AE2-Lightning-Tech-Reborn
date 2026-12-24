package com.moakiee.ae2lt.mixin;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.CraftingCalculation;
import appeng.crafting.CraftingPlan;
import appeng.crafting.inv.ChildCraftingSimulationState;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.machine.largeoverload.CrystalBatchPatterns;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CraftingCalculation.class, remap = false)
abstract class CrystalCalculationMixin {
    @Unique private ICraftingService ae2lt$crafting;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$captureService(Level level, IGrid grid, ICraftingSimulationRequester requester,
            GenericStack output, CalculationStrategy strategy, CallbackInfo ci) {
        ae2lt$crafting = grid.getCraftingService();
    }

    @WrapOperation(method = "runCraftAttempt", at = @At(value = "INVOKE",
            target = "Lappeng/crafting/inv/ChildCraftingSimulationState;ignore(Lappeng/api/stacks/AEKey;)V"))
    private void ae2lt$includeCrystalStock(ChildCraftingSimulationState inventory, AEKey key, Operation<Void> original) {
        if (!CrystalBatchPatterns.useStock(ae2lt$crafting, key)) original.call(inventory, key);
    }

    @ModifyReturnValue(method = "runCraftAttempt", at = @At("RETURN"))
    private CraftingPlan ae2lt$sizeCrystalTail(CraftingPlan plan) {
        CrystalBatchPatterns.finish(plan, ae2lt$crafting);
        return plan;
    }
}
