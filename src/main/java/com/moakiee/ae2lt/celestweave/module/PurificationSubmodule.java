package com.moakiee.ae2lt.celestweave.module;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorUtilityHandler;
import com.moakiee.ae2lt.integration.EquipmentIntegrations;

public final class PurificationSubmodule extends AbstractCelestweaveArmorSubmodule {

    public static final PurificationSubmodule INSTANCE = new PurificationSubmodule();

    private PurificationSubmodule() {
    }

    @Override
    public String id() {
        return "purification";
    }

    @Override
    public String nameKey() {
        return "ae2lt.celestweave.feature.purification.name";
    }

    @Override
    public String descriptionKey() {
        return EquipmentIntegrations.MEKANISM
                ? "ae2lt.celestweave.feature.purification.mekanism"
                : "ae2lt.celestweave.feature.purification.desc";
    }

    @Override
    public boolean defaultEnabled() {
        return true;
    }

    @Override
    public int getMaxInstallAmount() {
        return 1;
    }

    @Override
    public void onActivated(@Nullable LivingEntity wearer, Dist dist, ItemStack armor) {
        if (wearer != null && dist == Dist.DEDICATED_SERVER) {
            CelestweaveArmorUtilityHandler.purifyEffects(wearer, Integer.MAX_VALUE);
            wearer.clearFire();
        }
    }
}
