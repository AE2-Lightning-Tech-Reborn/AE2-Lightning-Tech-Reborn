package com.moakiee.ae2lt.mixin.nativetree;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import appeng.crafting.CraftingCalculation;
import appeng.crafting.CraftingTreeNode;

import com.moakiee.ae2lt.crafting.NativeCraftingTreeSize;

@Mixin(value = CraftingCalculation.class, remap = false)
public abstract class NativeCraftingTreeCapacityMixin implements NativeCraftingTreeSize {
    @Unique
    private long ae2lt$nativeTreeNodeCount = 1;

    @Override
    public void ae2lt$addNativeTreeNodes(int count) {
        ae2lt$nativeTreeNodeCount += count;
    }

    @Override
    public long ae2lt$getNativeTreeNodeCount() {
        return ae2lt$nativeTreeNodeCount;
    }

    @WrapOperation(method = "runCraftAttempt", at = @At(value = "INVOKE",
            target = "Lappeng/crafting/CraftingTreeNode;getNodeCount()J"), require = 1, allow = 1)
    private long ae2lt$useNativeTreeNodeCount(CraftingTreeNode tree, Operation<Long> original) {
        return ae2lt$getNativeTreeNodeCount();
    }
}
