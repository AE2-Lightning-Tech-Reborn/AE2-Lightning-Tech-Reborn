package com.moakiee.ae2lt.mixin.mmcr;

import appeng.api.crafting.IPatternDetails;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.moakiee.ae2lt.compat.mmcr.MmcrBatchIntegration;
import java.util.LinkedHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Keep MMCR's material plan unchanged while dynamic consumers choose native start sizes at runtime. */
@Pseudo
@Mixin(targets = "cn.howxu.mmcr.compat.appliedenergistics2.loaded.PatternBatchPlanning", remap = false)
public abstract class PatternBatchPlanningMixin {
    @ModifyReturnValue(method = "rewrite", at = @At("RETURN"), require = 0)
    private static LinkedHashMap<IPatternDetails, Long> ae2lt$unitPatternTasks(
            LinkedHashMap<IPatternDetails, Long> original) {
        return MmcrBatchIntegration.normalizePlan(original);
    }
}
