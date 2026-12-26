package com.moakiee.ae2lt.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;

public interface ImportFilter {
    Rules compile(ItemStack stack, HolderLookup.Provider registries);

    static Rules read(ItemStack stack, HolderLookup.Provider registries) {
        return stack.getItem() instanceof ImportFilter filter ? filter.compile(stack, registries) : Rules.ALL;
    }
}
