package com.moakiee.ae2lt.mixin.thunderbolt;

import appeng.api.networking.IGridNode;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.thunderbolt.api.crafting.CraftingAlgorithmProvider;
import com.moakiee.thunderbolt.core.crafting.algorithm.CraftingPlanningService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = CraftingPlanningService.class, remap = false)
public abstract class TianshuAlgorithmProviderEligibilityMixin {
    @WrapOperation(method = "resolve", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/IGridNode;isOnline()Z"), require = 1)
    private boolean ae2lt$canContributeSelection(IGridNode node, Operation<Boolean> original) {
        return original.call(node)
                && (!(node.getService(CraftingAlgorithmProvider.class)
                        instanceof TianshuSupercomputerPortBlockEntity port)
                        || port.canProvideCraftingAlgorithm());
    }
}
