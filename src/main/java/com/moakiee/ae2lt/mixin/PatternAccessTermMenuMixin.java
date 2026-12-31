package com.moakiee.ae2lt.mixin;

import appeng.core.sync.BasePacket;
import appeng.menu.implementations.PatternAccessTermMenu;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.logic.provider.PatternUpdateBatches;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PatternAccessTermMenu.class, remap = false)
public abstract class PatternAccessTermMenuMixin {
    @WrapOperation(method = {"sendFullUpdate", "sendIncrementalUpdate"}, at = @At(value = "INVOKE",
            target = "Lappeng/menu/implementations/PatternAccessTermMenu;sendPacketToClient(Lappeng/core/sync/BasePacket;)V"))
    private void ae2lt$sendPatternUpdates(PatternAccessTermMenu menu, BasePacket packet, Operation<Void> send) {
        send.call(menu, packet);
        if (packet instanceof PatternUpdateBatches batches) {
            for (var update : batches.ae2lt$additionalUpdates()) send.call(menu, update);
        }
    }
}
