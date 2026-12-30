package com.moakiee.ae2lt.mixin.recipeviewer;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import net.neoforged.fml.loading.LoadingModList;

/** Gates optional recipe-viewer mixins before their external API types are resolved. */
public final class RecipeViewerMixinPlugin implements IMixinConfigPlugin {
    private boolean jeiPresent;
    private boolean emiPresent;
    private boolean jeiSupplyPresent;
    private boolean jeiLegacyTransfer;
    private boolean jeiDecoratesCustomRenderers;
    private boolean uselessJeiPresent;

    @Override
    public void onLoad(String mixinPackage) {
        var mods = LoadingModList.get();
        configureJeiTransfer(mods.getModFileById("jei"));
        jeiPresent = mods.getModFileById("jei") != null
                && mods.getModFileById("ae2jeiintegration") != null;
        emiPresent = mods.getModFileById("emi") != null;
        uselessJeiPresent = mods.getModFileById("useless_mod") != null
                && mods.getModFileById("jei") != null;
    }

    void configureJeiTransfer(net.neoforged.neoforgespi.language.IModFileInfo jei) {
        jeiSupplyPresent = jei != null;
        // JEI 19.52 introduced RecipeTransferService and IRecipeTransferContext together.
        jeiLegacyTransfer = jeiSupplyPresent && !jeiAtLeast(jei, 19, 52);
        jeiDecoratesCustomRenderers = jeiAtLeast(jei, 19, 71);
    }

    private static boolean jeiAtLeast(net.neoforged.neoforgespi.language.IModFileInfo jei, int major, int minor) {
        if (jei == null || jei.getMods().isEmpty()) return false;
        return jei.getMods().get(0).getVersion().compareTo(new DefaultArtifactVersion(major + "." + minor + ".0")) >= 0;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".jei.JeiItemCountMixin")) return jeiDecoratesCustomRenderers;
        if (mixinClassName.endsWith(".jei.JeiMultiblockLayoutMixin")
                || mixinClassName.endsWith(".jei.JeiRecipeTransferButtonControllerMixin")) return jeiSupplyPresent;
        if (mixinClassName.endsWith(".jeisupply.JeiWirelessSupplyMixin")) return jeiLegacyTransfer;
        if (mixinClassName.endsWith(".jeisupply.JeiWirelessSupplyServiceMixin")
                || mixinClassName.endsWith(".jeisupply.JeiWirelessSupplyManagerMixin")) {
            return jeiSupplyPresent && !jeiLegacyTransfer;
        }

        // The server also builds this catalog, including when JEI is absent.
        if (mixinClassName.endsWith(".useless.UselessMaterialRecipesMixin")) {
            return usesLegacyNoteField(targetClassName);
        }
        if (mixinClassName.contains(".useless.")) return uselessJeiPresent;
        if (mixinClassName.contains(".jei.")) return jeiPresent;
        if (mixinClassName.contains(".emi.")) return emiPresent;
        return false;
    }

    // Inspect just this adapter without loading or initializing any optional mod classes.
    private static boolean usesLegacyNoteField(String targetClassName) {
        var mod = LoadingModList.get().getModFileById("useless_mod");
        if (mod == null) return false;
        var path = mod.getFile().findResource(targetClassName.replace('.', '/') + ".class");
        if (!Files.isRegularFile(path)) return false;
        try (var in = Files.newInputStream(path)) {
            var node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (var method : node.methods) {
                if (!method.name.equals("createMaterialRecipes") || !method.desc.equals("()Ljava/util/List;")) continue;
                for (var instruction : method.instructions) {
                    if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC
                            && field.owner.equals("com/moakiee/ae2lt/registry/ModItems")
                            && field.name.equals("RESEARCH_NOTE")
                            && field.desc.equals("Lnet/neoforged/neoforge/registries/DeferredItem;")) return true;
                }
            }
        } catch (IOException unavailable) {
            return false;
        }
        return false;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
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
