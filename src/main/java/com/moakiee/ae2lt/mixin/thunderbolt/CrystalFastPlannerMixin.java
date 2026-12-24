package com.moakiee.ae2lt.mixin.thunderbolt;

import java.util.Collection;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.stacks.AEKey;
import appeng.crafting.inv.ChildCraftingSimulationState;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.machine.largeoverload.CrystalBatchPatterns;
import com.moakiee.thunderbolt.core.crafting.planner.FastCraftingPlanner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FastCraftingPlanner.class, remap = false)
abstract class CrystalFastPlannerMixin {
    private static final String ATTEMPT = "tryAttempt(Lappeng/api/networking/crafting/ICraftingService;"
            + "Lappeng/crafting/inv/CraftingSimulationState;Lnet/minecraft/world/level/Level;Lappeng/api/stacks/AEKey;JZ"
            + "Lcom/moakiee/thunderbolt/core/crafting/pattern/CraftingStockPolicy;"
            + "Lcom/moakiee/thunderbolt/core/crafting/planner/FastCraftingPlanner$CalculationSession;)"
            + "Lcom/moakiee/thunderbolt/core/crafting/planner/FastCraftingPlanner$FastAttempt;";

    @WrapOperation(method = ATTEMPT, at = @At(value = "INVOKE",
            target = "Lappeng/crafting/inv/ChildCraftingSimulationState;ignore(Lappeng/api/stacks/AEKey;)V"))
    private static void ae2lt$includeCrystalStock(ChildCraftingSimulationState inventory, AEKey key,
            Operation<Void> original, ICraftingService service) {
        if (!CrystalBatchPatterns.useStock(service, key)) original.call(inventory, key);
    }

    @ModifyExpressionValue(method = "buildGraph", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingService;getCraftingFor(Lappeng/api/stacks/AEKey;)Ljava/util/Collection;"))
    private static Collection<IPatternDetails> ae2lt$priceCrystalBatches(Collection<IPatternDetails> patterns) {
        return CrystalBatchPatterns.planning(patterns);
    }

    @ModifyReturnValue(method = ATTEMPT, at = @At("RETURN"))
    private static FastCraftingPlanner.FastAttempt ae2lt$sizeCrystalTail(
            FastCraftingPlanner.FastAttempt result, ICraftingService service) {
        CrystalBatchPatterns.finish(result.plan(), service);
        CrystalBatchPatterns.finish(result.simulationFallback(), service);
        return result;
    }
}
