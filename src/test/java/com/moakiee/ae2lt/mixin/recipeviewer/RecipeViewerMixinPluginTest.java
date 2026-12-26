package com.moakiee.ae2lt.mixin.recipeviewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;

import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RecipeViewerMixinPluginTest {
    private static final String MIXIN_PACKAGE = "com.moakiee.ae2lt.mixin.recipeviewer.jeisupply.";
    private static final String ITEM_COUNT_MIXIN = "com.moakiee.ae2lt.mixin.recipeviewer.jei.JeiItemCountDecorationMixin";

    @ParameterizedTest
    @CsvSource({"29.6.0.30, false", "29.53.0.120, false", "29.54.0.121, true", "29.60.0.130, true", "31.3.0.1, false"})
    void handlesItemCountsOnlyWhenJeiDecoratesCustomRenderers(String version, boolean enabled) {
        var plugin = new RecipeViewerMixinPlugin();
        plugin.configureJeiTransfer(modFile(version));
        assertEquals(enabled, plugin.shouldApplyMixin("unused", ITEM_COUNT_MIXIN));
    }

    @ParameterizedTest
    @CsvSource({
            "29.6.0.30",
            "29.47.0.109",
            "31.3.0.1"
    })
    void enablesTheNativeTransferService(String version) {
        var plugin = new RecipeViewerMixinPlugin();
        plugin.configureJeiTransfer(modFile(version));

        assertFalse(plugin.shouldApplyMixin("unused", ITEM_COUNT_MIXIN));
        assertFalse(applies(plugin, "JeiWirelessSupplyMixin"));
        assertTrue(applies(plugin, "JeiWirelessSupplyServiceMixin"));
        assertTrue(applies(plugin, "JeiWirelessSupplyManagerMixin"));
        assertFalse(applies(plugin, "JeiWirelessSupplyContextAccessor"));
        assertTrue(plugin.shouldApplyMixin("unused",
                "com.moakiee.ae2lt.mixin.recipeviewer.jei.JeiRecipeTransferButtonControllerMixin"));
        assertFalse(plugin.shouldApplyMixin("unused",
                "com.moakiee.ae2lt.mixin.recipeviewer.jei.JeiEncodePatternTransferMixin"));
    }

    @Test
    void absentJeiDisablesAllTransferHooks() {
        var plugin = new RecipeViewerMixinPlugin();
        plugin.configureJeiTransfer(null);

        assertFalse(plugin.shouldApplyMixin("unused", ITEM_COUNT_MIXIN));
        assertFalse(applies(plugin, "JeiWirelessSupplyMixin"));
        assertFalse(applies(plugin, "JeiWirelessSupplyServiceMixin"));
        assertFalse(applies(plugin, "JeiWirelessSupplyManagerMixin"));
        assertFalse(applies(plugin, "JeiWirelessSupplyContextAccessor"));
        assertFalse(plugin.shouldApplyMixin("unused",
                "com.moakiee.ae2lt.mixin.recipeviewer.jei.JeiRecipeTransferButtonControllerMixin"));
    }

    @Test
    void missingOptionalApiDisablesItsUncompiledMixinsEvenWhenTheModIsPresent() {
        var plugin = new RecipeViewerMixinPlugin();
        plugin.configureJeiTransfer(modFile("29.47.0.109"));
        plugin.configureOptionalViewers(true, true);
        for (var mixin : List.of("emi.EmiEncodePatternTransferMixin", "emi.EmiRecipeTransferResultAccessor",
                "useless.OmniversalPatternJeiTransferMixin")) {
            var name = "com.moakiee.ae2lt.mixin.recipeviewer." + mixin;
            boolean compiled = getClass().getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
            if (!compiled) assertFalse(plugin.shouldApplyMixin("unused", name));
        }
    }

    private static boolean applies(RecipeViewerMixinPlugin plugin, String mixin) {
        return plugin.shouldApplyMixin("unused", MIXIN_PACKAGE + mixin);
    }

    private static IModFileInfo modFile(String version) {
        var mod = (IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(), new Class<?>[] {IModInfo.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getVersion")) return new DefaultArtifactVersion(version);
                    throw new UnsupportedOperationException(method.getName());
                });
        return (IModFileInfo) Proxy.newProxyInstance(IModFileInfo.class.getClassLoader(),
                new Class<?>[] {IModFileInfo.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getMods")) return List.of(mod);
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
