package com.moakiee.ae2lt.mixin;

import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.GenericStack;
import appeng.helpers.patternprovider.PatternProviderLogic;
import com.moakiee.ae2lt.logic.provider.NormalProviderAdaptiveBatchEngine;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.overload.runtime.pattern.OverloadedProviderOnlyPatternDetails;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

/**
 * Keeps overload patterns out of normal AE2 pattern providers.
 * <p>
 * OverloadedPatternProviderLogic rebuilds its pattern list separately and still
 * accepts these patterns.
 */
@Mixin(PatternProviderLogic.class)
public abstract class PatternProviderLogicMixin implements NormalProviderAdaptiveBatchEngine.EndpointHost {
    @Unique
    private WeakHashMap<NormalProviderAdaptiveBatchEngine, IBatchCraftingProvider> ae2lt$batchEndpoints;

    @Override
    public IBatchCraftingProvider ae2lt$batchEndpoint(NormalProviderAdaptiveBatchEngine engine) {
        if (ae2lt$batchEndpoints == null) {
            ae2lt$batchEndpoints = new WeakHashMap<>();
        }
        return ae2lt$batchEndpoints.computeIfAbsent(engine,
                ignored -> NormalProviderAdaptiveBatchEngine.createEndpoint((PatternProviderLogic) (Object) this));
    }

    @WrapOperation(
            method = "updatePatterns",
            at = @At(
                    value = "INVOKE",
                    target = "Lappeng/api/crafting/PatternDetailsHelper;decodePattern(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;)Lappeng/api/crafting/IPatternDetails;"
            ),
            remap = false
    )
    private @Nullable IPatternDetails ae2lt$rejectOverloadPatternsInNormalProviders(
            ItemStack stack, Level level, Operation<IPatternDetails> original) {
        var details = original.call(stack, level);
        return details instanceof OverloadedProviderOnlyPatternDetails ? null : details;
    }

    @Inject(method = "onStackReturnedToNetwork", at = @At("HEAD"), cancellable = true, remap = false)
    private void ae2lt$handleOverloadUnlockMatching(GenericStack genericStack, CallbackInfo ci) {
        if ((Object) this instanceof OverloadedPatternProviderLogic overloadedLogic
                && overloadedLogic.handleOverloadUnlockOnReturnedStack(genericStack)) {
            ci.cancel();
        }
    }

    @WrapMethod(method = "sendStacksOut", remap = false)
    private boolean ae2lt$scheduleOverloadedRefill(Operation<Boolean> original) {
        if ((Object) this instanceof OverloadedPatternProviderLogic logic) {
            if (!logic.canRetryLocalRefill()) return false;
            boolean progressed = original.call();
            logic.recordLocalRefillAttempt(progressed);
            return progressed;
        }
        return original.call();
    }
}
