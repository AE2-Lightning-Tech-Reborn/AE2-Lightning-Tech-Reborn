package com.moakiee.ae2lt.mixin.recipeviewer;

import java.util.List;
import java.util.Set;

import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.MixinEnvironment;

import net.neoforged.fml.loading.LoadingModList;

/** Gates optional recipe-viewer mixins before their external API types are resolved. */
public final class RecipeViewerMixinPlugin implements IMixinConfigPlugin {
    private boolean jeiPresent;
    private boolean emiPresent;
    private boolean jeiSupplyPresent;
    private boolean jeiDecoratesCustomRenderers;
    private boolean uselessJeiPresent;
    private String mixinPackage;

    @Override
    public void onLoad(String mixinPackage) {
        this.mixinPackage = mixinPackage;
        var mods = LoadingModList.get();
        configureJeiTransfer(mods.getModFileById("jei"));
        configureOptionalViewers(mods.getModFileById("emi") != null,
                mods.getModFileById("useless_mod") != null && jeiPresent);
    }

    void configureJeiTransfer(net.neoforged.neoforgespi.language.IModFileInfo jei) {
        jeiPresent = jei != null;
        jeiSupplyPresent = jeiPresent;
        jeiDecoratesCustomRenderers = jeiAtLeast(jei, 31, 18);
    }

    private static boolean jeiAtLeast(net.neoforged.neoforgespi.language.IModFileInfo jei, int major, int minor) {
        if (jei == null || jei.getMods().isEmpty()) return false;
        var version = jei.getMods().getFirst().getVersion();
        // JEI uses four-part versions, which Maven can expose as a single qualifier.
        return version.compareTo(new DefaultArtifactVersion(major + "." + minor + ".0")) >= 0
                && version.compareTo(new DefaultArtifactVersion((major + 1) + ".0.0")) < 0;
    }

    void configureOptionalViewers(boolean emi, boolean uselessJei) {
        emiPresent = emi;
        uselessJeiPresent = uselessJei;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (getClass().getClassLoader().getResource(mixinClassName.replace('.', '/') + ".class") == null) return false;
        if (mixinClassName.endsWith(".jei.JeiItemCountDecorationMixin")) return jeiDecoratesCustomRenderers;
        if (mixinClassName.endsWith(".jei.JeiMultiblockLayoutMixin")
                || mixinClassName.endsWith(".jei.JeiRecipeTransferButtonControllerMixin")) return jeiSupplyPresent;
        if (mixinClassName.endsWith(".jeisupply.JeiWirelessSupplyServiceMixin")
                || mixinClassName.endsWith(".jeisupply.JeiWirelessSupplyManagerMixin")) {
            return jeiSupplyPresent;
        }

        if (mixinClassName.contains(".useless.")) return uselessJeiPresent;
        if (mixinClassName.contains(".jei.")) return jeiPresent;
        if (mixinClassName.contains(".emi.")) return emiPresent;
        return false;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        if (MixinEnvironment.getCurrentEnvironment().getSide() != MixinEnvironment.Side.CLIENT) return List.of();
        return List.of("useless.OmniversalPatternJeiTransferMixin", "jei.JeiRecipeTransferButtonControllerMixin",
                "jei.JeiItemCountDecorationMixin", "jei.JeiMultiblockLayoutMixin",
                "emi.EmiEncodePatternTransferMixin", "emi.EmiRecipeTransferResultAccessor",
                "jeisupply.JeiWirelessSupplyServiceMixin", "jeisupply.JeiWirelessSupplyManagerMixin").stream()
                .filter(name -> shouldApplyMixin("", mixinPackage + "." + name)).toList();
    }

    @Override
    public void preApply(
            String targetClassName, ClassNode targetClass,
            String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(
            String targetClassName, ClassNode targetClass,
            String mixinClassName, IMixinInfo mixinInfo) {
    }
}
