package com.moakiee.ae2lt.mixin.ae2wtlib;

import java.util.HashMap;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.integration.ae2wtlib.Ae2wtlibIntegration;
import de.mari_023.ae2wtlib.networking.s2c.RestockAmountPacket;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MagnetHandler.class, remap = false)
public abstract class MagnetHandlerHudMixin {
    @WrapOperation(method = "sendRestockAble(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(value = "NEW", target = "(Ljava/util/HashMap;)Lde/mari_023/ae2wtlib/networking/s2c/RestockAmountPacket;"),
            require = 1)
    private static RestockAmountPacket ae2lt$publishSelectionAndAmounts(HashMap<Item, Long> amounts,
            Operation<RestockAmountPacket> original, ServerPlayer player) {
        if (Ae2wtlibIntegration.usesSharedHud(player)) {
            Ae2wtlibIntegration.hudSelection(player).ae2lt$publishHudAmounts(amounts);
        }
        return original.call(amounts);
    }
}
