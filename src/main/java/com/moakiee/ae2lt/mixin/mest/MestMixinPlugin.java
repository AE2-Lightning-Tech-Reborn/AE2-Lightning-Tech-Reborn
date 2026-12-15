package com.moakiee.ae2lt.mixin.mest;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.MixinEnvironment;

public final class MestMixinPlugin implements IMixinConfigPlugin {
    private boolean present;
    private String mixinPackage;
    @Override public void onLoad(String mixinPackage) {
        this.mixinPackage = mixinPackage;
        var mods = LoadingModList.get();
        present = mods != null && mods.getModFileById("mesplicedterminal") != null
                && getClass().getClassLoader().getResource(
                        "com/moakiee/ae2lt/integration/mest/MestCompat.class") != null;
    }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        return present && (!mixin.endsWith("MestJeiWorkstationMixin")
                || LoadingModList.get().getModFileById("jei") != null);
    }
    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() {
        if (!present) return List.of();
        var common = Stream.of("EmbeddedStorageMenuMixin", "EmbeddedMenuActionsMixin", "MestMenuMixin",
                "EmbeddedPickAllMixin", "MestReservedBlankMixin");
        var client = MixinEnvironment.getCurrentEnvironment().getSide() == MixinEnvironment.Side.CLIENT
                ? Stream.of("MestScreenMixin", "EmbeddedClientPacketMixin", "EmbeddedVanillaClickMixin",
                        "EmbeddedSubScreenMixin", "MestRecipeTargetMixin", "MestEncodingMixin", "MestUselessBridgeMixin",
                        "MestFrequencyButtonsMixin", "MestJeiWorkstationMixin") : Stream.<String>empty();
        return Stream.concat(common, client).filter(name -> getClass().getClassLoader().getResource(
                (mixinPackage + "." + name).replace('.', '/') + ".class") != null).toList();
    }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) {}
}
