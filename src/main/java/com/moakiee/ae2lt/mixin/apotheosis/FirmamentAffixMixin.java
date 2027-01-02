package com.moakiee.ae2lt.mixin.apotheosis;

import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.resources.ResourceLocation;

import dev.shadowsoffire.apotheosis.adventure.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry;

import com.moakiee.ae2lt.tiangong.FirmamentAffixes;
import com.moakiee.ae2lt.tiangong.FirmamentRarities;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.placebo.reload.DynamicRegistry", remap = false)
abstract class FirmamentAffixMixin {
    @ModifyVariable(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), argsOnly = true, require = 0)
    private Map<ResourceLocation, JsonElement> ae2lt$firmamentAffixes(Map<ResourceLocation, JsonElement> entries) {
        if ((Object) this instanceof RarityRegistry) {
            return FirmamentRarities.ensureOrdinalAboveOthers(entries);
        }
        if (!((Object) this instanceof AffixRegistry)
                || !RarityRegistry.INSTANCE.holder(FirmamentRarities.ID).isBound()) return entries;
        var extended = new LinkedHashMap<>(entries);
        for (var entry : extended.entrySet()) {
            if (entry.getKey().getNamespace().equals("apotheosis")) {
                entry.setValue(FirmamentAffixes.extend(entry.getKey().getPath(), entry.getValue()));
            }
        }
        return extended;
    }
}
