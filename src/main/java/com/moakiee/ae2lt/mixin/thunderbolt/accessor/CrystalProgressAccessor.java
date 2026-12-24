package com.moakiee.ae2lt.mixin.thunderbolt.accessor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = {
        "appeng.crafting.execution.ExecutingCraftingJob$TaskProgress",
        "net.pedroksl.advanced_ae.common.logic.ExecutingCraftingJob$TaskProgress"
}, remap = false)
public interface CrystalProgressAccessor {
    @Accessor(value = "value", remap = false) long ae2lt$copies();
    @Accessor(value = "value", remap = false) void ae2lt$copies(long value);
}
