package com.moakiee.ae2lt.integration;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;

public final class EquipmentIntegrations {
    public static final boolean MEKANISM = loaded("mekanism");
    public static final boolean AD_ASTRA = loaded("ad_astra");

    private EquipmentIntegrations() {}

    private static boolean loaded(String modId) {
        var modList = ModList.get();
        if (modList != null) {
            return modList.isLoaded(modId);
        }
        var loading = FMLLoader.getLoadingModList();
        return loading != null && loading.getModFileById(modId) != null;
    }
}
