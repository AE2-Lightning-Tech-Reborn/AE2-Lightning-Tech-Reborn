package com.moakiee.ae2lt.mixin.mest;

import appeng.menu.slot.FakeSlot;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.moakiee.ae2lt.integration.mest.MestSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractContainerMenu.class)
public abstract class EmbeddedPickAllMixin {
    @ModifyReturnValue(method = "canTakeItemForPickAll", at = @At("RETURN"))
    private boolean ae2lt$nativeResultPolicy(boolean original, ItemStack stack, Slot slot) {
        if (slot instanceof MestSlot proxy) {
            return !(proxy.original() instanceof FakeSlot)
                    && proxy.controller().canTakeItemForPickAll(stack, proxy.original());
        }
        return original;
    }
}
