package com.moakiee.ae2lt.mixin.thunderbolt;

import java.util.Map;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.crafting.inv.ListCraftingInventory;
import com.moakiee.ae2lt.machine.largeoverload.CrystalBatchReplan;
import com.moakiee.ae2lt.machine.largeoverload.CrystalCpuJob;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.CrystalProgressAccessor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = {
        "appeng.crafting.execution.ExecutingCraftingJob",
        "net.pedroksl.advanced_ae.common.logic.ExecutingCraftingJob"
}, remap = false)
abstract class CrystalJobMixin implements CrystalCpuJob {
    @Shadow(remap = false) @Final private Map<IPatternDetails, CrystalProgressAccessor> tasks;
    @Shadow(remap = false) private boolean suspended;
    @Unique private final CrystalBatchReplan ae2lt$crystals = new CrystalBatchReplan();

    @Override
    public boolean ae2lt$refreshCrystalTasks(IGrid grid, IActionSource source, ListCraftingInventory inventory) {
        return !suspended && ae2lt$crystals.update(grid, source, inventory, tasks, CrystalProgressAccessor::ae2lt$copies,
                (pattern, copies) -> {
                    // Both CPUs use a package-private task class. Use the live job’s constructor for split tails.
                    try {
                        var ctor = tasks.values().iterator().next().getClass().getDeclaredConstructor();
                        ctor.setAccessible(true);
                        var progress = ctor.newInstance();
                        progress.ae2lt$copies(copies);
                        return progress;
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException("Unable to split crystal task", e);
                    }
                });
    }
}
