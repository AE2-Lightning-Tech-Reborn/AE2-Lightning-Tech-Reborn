package com.moakiee.ae2lt.integration.jei;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.me.key.LightningKey;
import mezz.jei.library.load.registration.IngredientManagerBuilder;
import org.junit.jupiter.api.Test;

class LightningIngredientPluginTest {
    @Test
    void lightningRemainsAvailableWhenEmiSkipsNativePluginNamespaces() {
        var registration = new IngredientManagerBuilder(null, null,
                new net.minecraft.util.context.ContextMap.Builder().create(new net.minecraft.util.context.ContextKeySet.Builder().build()));
        var plugin = new LightningIngredientPlugin();
        assertNotEquals(AE2LightningTech.MODID, plugin.getPluginUid().getNamespace());
        plugin.registerIngredients(registration);

        var manager = registration.build();
        var type = LightningJeiIngredients.TYPE;
        assertSame(LightningJeiIngredients.HELPER, manager.getIngredientHelper(type));
        assertTrue(manager.createTypedIngredient(type, LightningKey.HIGH_VOLTAGE, false).isPresent());
        assertTrue(manager.createTypedIngredient(type, LightningKey.EXTREME_HIGH_VOLTAGE, false).isPresent());
    }
}
