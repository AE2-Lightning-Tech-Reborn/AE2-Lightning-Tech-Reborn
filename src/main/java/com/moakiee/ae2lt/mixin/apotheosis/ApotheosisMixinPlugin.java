package com.moakiee.ae2lt.mixin.apotheosis;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import net.neoforged.fml.loading.LoadingModList;

/** Only applies Apotheosis protection mixins when Apotheosis is present. */
public final class ApotheosisMixinPlugin implements IMixinConfigPlugin {
    private boolean apotheosisPresent;

    @Override
    public void onLoad(String mixinPackage) {
        apotheosisPresent = LoadingModList.get().getModFileById("apotheosis") != null;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (targetClassName.startsWith("dev.shadowsoffire.apothic_enchanting.")) {
            return LoadingModList.get().getModFileById("apothic_enchanting") != null;
        }
        return apotheosisPresent;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
