package com.moakiee.ae2lt.mixin.nativetree;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import appeng.crafting.CraftingTreeNode;
import appeng.crafting.CraftingTreeProcess;

@Mixin(value = CraftingTreeProcess.class, remap = false)
public interface NativeCraftingTreeProcessAccessor {
    @Accessor("nodes")
    Map<CraftingTreeNode, Long> ae2lt$getInputNodes();
}
