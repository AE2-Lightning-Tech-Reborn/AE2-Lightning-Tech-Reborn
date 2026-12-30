package com.moakiee.ae2lt.mixin;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.moakiee.ae2lt.ui.NativeMachineStackSlot;
import com.moakiee.ae2lt.ui.NativeProxiedStorageSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
public abstract class NativeMachineStackClickMixin {
    // Vanilla has no Slot callback before SWAP/direct replacement; keep only this scoped dispatch here.
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void ae2lt$clickMachineSlot(int index, int button, ClickType click, Player player, CallbackInfo ci) {
        var menu = (AbstractContainerMenu) (Object) this;
        if (!(menu instanceof ModularUIContainerMenu) || index < 0 || index >= menu.slots.size()) {
            return;
        }
        var slot = menu.getSlot(index);
        if (slot instanceof NativeProxiedStorageSlot proxy) {
            proxy.clicked(button, click, player);
            ci.cancel();
        } else if (slot instanceof NativeMachineStackSlot stack && stack.clicked(menu, button, click, player)) {
            ci.cancel();
        }
    }
}
