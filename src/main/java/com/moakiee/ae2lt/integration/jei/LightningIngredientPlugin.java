package com.moakiee.ae2lt.integration.jei;

import com.moakiee.ae2lt.AE2LightningTech;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IModIngredientRegistration;
import net.minecraft.resources.ResourceLocation;

@JeiPlugin
public final class LightningIngredientPlugin implements IModPlugin {
    // EMI skips JEI plugins in the native EMI plugin's namespace. Other mods still need this type.
    private static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID + "_ingredients", "lightning");

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void registerIngredients(IModIngredientRegistration registration) {
        registration.register(
                LightningJeiIngredients.TYPE,
                LightningJeiIngredients.INGREDIENTS,
                LightningJeiIngredients.HELPER,
                LightningJeiIngredients.RENDERER,
                LightningJeiIngredients.CODEC);
    }
}
