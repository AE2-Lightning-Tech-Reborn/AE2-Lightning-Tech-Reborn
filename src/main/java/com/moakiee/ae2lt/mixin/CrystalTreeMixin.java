package com.moakiee.ae2lt.mixin;

import java.util.Collection;
import appeng.api.crafting.IPatternDetails;
import appeng.crafting.CraftingTreeNode;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.moakiee.ae2lt.machine.largeoverload.CrystalBatchPatterns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = CraftingTreeNode.class, remap = false)
abstract class CrystalTreeMixin {
    @ModifyExpressionValue(method = "buildChildPatterns", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingService;getCraftingFor(Lappeng/api/stacks/AEKey;)Ljava/util/Collection;"))
    private Collection<IPatternDetails> ae2lt$priceCrystalBatches(Collection<IPatternDetails> patterns) {
        return CrystalBatchPatterns.planning(patterns);
    }
}
