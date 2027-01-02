package com.moakiee.ae2lt.mixin.apotheosis;

import java.util.List;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.shadowsoffire.apotheosis.adventure.loot.LootRarity;
import dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry;
import dev.shadowsoffire.placebo.reload.DynamicHolder;

import com.moakiee.ae2lt.tiangong.FirmamentRarities;

/**
 * Excludes the module-only {@code ae2lt:firmament} rarity from Apotheosis 7.x's contiguous
 * ordered ladder and guards ordinal/step lookups against out-of-bounds access.
 */
@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry", remap = false)
abstract class FirmamentRarityMixin {
    @ModifyExpressionValue(
            method = "onReload()V",
            at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;toList()Ljava/util/List;"),
            require = 0)
    private List<DynamicHolder<LootRarity>> ae2lt$excludeFirmamentFromOrdered(
            List<DynamicHolder<LootRarity>> ordered) {
        return FirmamentRarities.excludeFromOrdered(ordered, DynamicHolder::getId);
    }

    @WrapOperation(
            method = "byOrdinal(I)Ldev/shadowsoffire/placebo/reload/DynamicHolder;",
            at = @At(value = "INVOKE", target = "Ljava/util/List;get(I)Ljava/lang/Object;"),
            require = 0)
    private static Object ae2lt$resolveFirmamentByOrdinal(
            List<?> ordered, int ordinal, Operation<Object> original) {
        if (ordinal < 0 || ordinal >= ordered.size()) {
            DynamicHolder<LootRarity> firmament = RarityRegistry.INSTANCE.holder(FirmamentRarities.ID);
            if (firmament.isBound() && firmament.get().ordinal() == ordinal) {
                return firmament;
            }
        }
        return original.call(ordered, ordinal);
    }

    @Inject(method = "next(Ldev/shadowsoffire/placebo/reload/DynamicHolder;)Ldev/shadowsoffire/placebo/reload/DynamicHolder;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void ae2lt$guardNextFirmament(
            DynamicHolder<LootRarity> rarity, CallbackInfoReturnable<DynamicHolder<LootRarity>> cir) {
        if (rarity != null && FirmamentRarities.ID.equals(rarity.getId())) {
            cir.setReturnValue(rarity);
        }
    }

    @Inject(method = "prev(Ldev/shadowsoffire/placebo/reload/DynamicHolder;)Ldev/shadowsoffire/placebo/reload/DynamicHolder;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void ae2lt$guardPrevFirmament(
            DynamicHolder<LootRarity> rarity, CallbackInfoReturnable<DynamicHolder<LootRarity>> cir) {
        if (rarity != null && FirmamentRarities.ID.equals(rarity.getId())) {
            cir.setReturnValue(RarityRegistry.INSTANCE.getOrderedRarities().isEmpty()
                    ? rarity : RarityRegistry.getMaxRarity());
        }
    }
}
