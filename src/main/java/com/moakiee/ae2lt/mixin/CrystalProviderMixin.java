package com.moakiee.ae2lt.mixin;

import appeng.api.crafting.IPatternDetails;
import appeng.me.service.CraftingService;
import com.moakiee.ae2lt.machine.largeoverload.CrystalBatchPatterns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = CraftingService.class, remap = false)
abstract class CrystalProviderMixin {
    @ModifyVariable(method = "getProviders", at = @At("HEAD"), argsOnly = true)
    private IPatternDetails ae2lt$resolveCrystalBatch(IPatternDetails pattern) {
        return CrystalBatchPatterns.provider((CraftingService) (Object) this, pattern);
    }
}
