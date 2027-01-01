package com.moakiee.ae2lt.integration;

import net.neoforged.fml.ModList;

public final class EquipmentIntegrations {
    public static final boolean MEKANISM = loaded("mekanism");
    public static final boolean AD_ASTRA = loaded("ad_astra");

    private EquipmentIntegrations() {}

    private static boolean loaded(String id) {
        return ModList.get() != null && ModList.get().isLoaded(id);
    }
}
