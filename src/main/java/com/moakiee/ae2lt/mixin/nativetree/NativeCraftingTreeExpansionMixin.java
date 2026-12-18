package com.moakiee.ae2lt.mixin.nativetree;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import appeng.crafting.CraftingCalculation;
import appeng.crafting.CraftingTreeNode;

import com.moakiee.ae2lt.crafting.NativeCraftingTreeSize;

@Mixin(value = CraftingTreeNode.class, remap = false)
public abstract class NativeCraftingTreeExpansionMixin {
    @Shadow @Final
    private CraftingCalculation job;

    @ModifyArg(method = "buildChildPatterns", at = @At(value = "INVOKE",
            target = "Ljava/util/ArrayList;add(Ljava/lang/Object;)Z"), require = 1, allow = 1)
    private Object ae2lt$countNativeTreeNodes(Object branch) {
        var process = (NativeCraftingTreeProcessAccessor) branch;
        ((NativeCraftingTreeSize) job).ae2lt$addNativeTreeNodes(process.ae2lt$getInputNodes().size());
        return branch;
    }
}
