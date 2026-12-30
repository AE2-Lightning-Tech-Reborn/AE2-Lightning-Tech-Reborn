package com.moakiee.ae2lt.mixin;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.moakiee.ae2lt.ui.NativeMachineStackSlot;
import com.moakiee.ae2lt.ui.NativeProxiedStorageSlot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ModularUIContainerMenu.class, remap = false)
abstract class NativeMachineQuickMoveMixin {
    @Inject(method = "getQuickMoveDestinationSlots", at = @At("RETURN"), cancellable = true)
    private void ae2lt$machineDestinations(ItemStack stack, boolean fromPlayer,
            CallbackInfoReturnable<List<Slot>> cir) {
        if (!fromPlayer) return;
        var menu = (ModularUIContainerMenu) (Object) this;
        if (menu.slots.stream().noneMatch(slot -> slot instanceof NativeMachineStackSlot
                || slot instanceof NativeProxiedStorageSlot)) return;
        var destinations = cir.getReturnValue();
        if (!destinations.isEmpty()) {
            // LDLib sorts priorities but otherwise spills into ordinary inputs. Machines reserve this group.
            int priority = ae2lt$quickMovePriority(menu, destinations.getFirst());
            if (priority > 0) {
                cir.setReturnValue(destinations.stream()
                        .filter(slot -> ae2lt$quickMovePriority(menu, slot) == priority).toList());
                return;
            }
        }
        for (var slot : menu.slots) {
            if (slot instanceof NativeProxiedStorageSlot proxy && proxy.isQuickMoveDestination()) {
                // mayPlace deliberately rejects vanilla replacement/drag; only safeInsert can deposit here.
                var withProxy = new ArrayList<>(destinations);
                withProxy.add(proxy);
                cir.setReturnValue(withProxy);
                return;
            }
        }
    }

    @Unique
    private int ae2lt$quickMovePriority(ModularUIContainerMenu menu, Slot slot) {
        var element = menu.asModularUIHolderMenu().getItemSlot(slot);
        return element == null ? 0 : element.getSlotStyle().quickMovePriority();
    }
}
