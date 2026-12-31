package com.moakiee.ae2lt.mixin;

import java.util.function.IntSupplier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import appeng.helpers.patternprovider.PatternProviderReturnInventory;
import com.moakiee.ae2lt.logic.provider.UnlimitedReturnInventory;

@Mixin(value = PatternProviderReturnInventory.class, remap = false)
abstract class PatternProviderReturnSizeMixin {
    @ModifyArg(method = "<init>(Ljava/lang/Runnable;)V", index = 1,
            at = @At(value = "INVOKE", target = "Lappeng/helpers/externalstorage/GenericStackInv;<init>(Ljava/lang/Runnable;I)V"))
    private static int ae2lt$returnSlots(Runnable listener, int original) {
        // Only LT's private sized listener opts in. Other mods can also implement
        // IntSupplier and must retain their normal AE2 slot count.
        return listener instanceof IntSupplier size && listener.getClass().isNestmateOf(UnlimitedReturnInventory.class)
                ? size.getAsInt() : original;
    }
}
