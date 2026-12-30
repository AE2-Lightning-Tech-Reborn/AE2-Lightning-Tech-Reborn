package com.moakiee.ae2lt.menu;

import net.minecraft.resources.ResourceLocation;

import com.moakiee.ae2lt.AE2LightningTech;

/** Empty-slot sprite locations under {@code assets/ae2lt/textures/block/slot/*.png}. */
public final class Ae2ltSlotBackgrounds {

    public static final ResourceLocation ELECTRO_CHIME_CRYSTAL = sprite("electro_chime_crystal");
    public static final ResourceLocation FILTER_COMPONENT = sprite("filter_component");
    public static final ResourceLocation LIGHTNING_COLLAPSE_MATRIX = sprite("lightning_collapse_matrix");
    public static final ResourceLocation MINING_TOOL = sprite("mining_tool");
    public static final ResourceLocation MINING_BLOCK = sprite("mining_block");

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "block/slot/" + name);
    }

    private Ae2ltSlotBackgrounds() {
    }
}
