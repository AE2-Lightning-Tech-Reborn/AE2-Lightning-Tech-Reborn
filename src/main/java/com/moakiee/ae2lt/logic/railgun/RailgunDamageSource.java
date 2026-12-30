package com.moakiee.ae2lt.logic.railgun;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.ItemStack;

public final class RailgunDamageSource extends DamageSource {
    private final ItemStack weapon;

    RailgunDamageSource(Holder<DamageType> type, ServerPlayer player, ItemStack weapon) {
        super(type, player, player);
        this.weapon = weapon;
    }

    @Override
    public ItemStack getWeaponItem() {
        return weapon;
    }
}
