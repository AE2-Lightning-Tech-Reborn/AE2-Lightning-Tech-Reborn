package com.moakiee.ae2lt.mixin;

import appeng.api.inventories.InternalInventory;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.menu.slot.RestrictedInputSlot;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.menu.TianshuBlankPatternSlot;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PatternEncodingTermMenu.class)
public abstract class TianshuBlankPatternSlotMixin {
    // AE2 stores the same slot in a private final field and its semantic slot list.
    @WrapOperation(method = "<init>(Lnet/minecraft/world/inventory/MenuType;I"
            + "Lnet/minecraft/world/entity/player/Inventory;Lappeng/helpers/IPatternTerminalMenuHost;Z)V",
            at = @At(value = "NEW", target = "(Lappeng/menu/slot/RestrictedInputSlot$PlacableItemType;"
                    + "Lappeng/api/inventories/InternalInventory;I)Lappeng/menu/slot/RestrictedInputSlot;"))
    private RestrictedInputSlot ae2lt$createPatternSlot(RestrictedInputSlot.PlacableItemType type,
            InternalInventory inventory, int index, Operation<RestrictedInputSlot> original) {
        if (type == RestrictedInputSlot.PlacableItemType.BLANK_PATTERN
                && (Object) this instanceof TianshuPatternEncodingTermMenu) {
            return new TianshuBlankPatternSlot(inventory, index);
        }
        return original.call(type, inventory, index);
    }
}
