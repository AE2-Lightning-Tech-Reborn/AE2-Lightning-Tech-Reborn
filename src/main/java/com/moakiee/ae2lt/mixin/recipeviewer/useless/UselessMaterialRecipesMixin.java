package com.moakiee.ae2lt.mixin.recipeviewer.useless;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.moakiee.ae2lt.registry.ModBlocks;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;

/** Useless 2.4 looks up the pre-split field while building the entire LT furnace catalog. */
@Pseudo
@Mixin(targets = "com.sorrowmist.useless.content.recipe.adapters.ae.ae2lt.AELightningTechCompatProvider", remap = false)
abstract class UselessMaterialRecipesMixin {
    // A lookup only. The addon owns the item and its legacy registry alias.
    @Unique
    private static final DeferredItem<Item> ae2lt$researchNote =
            DeferredItem.createItem(ResourceLocation.parse("ae2lt:research_note"));

    // The overload TNT check guards just the note recipe. Without its output, leave the
    // other material and converted recipes in the catalog.
    @ModifyExpressionValue(method = "createMaterialRecipes()Ljava/util/List;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/DefaultedRegistry;getOptional(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional;"))
    private static Optional<Item> ae2lt$requireNoteOutput(Optional<Item> ingredient) {
        return ingredient.orElse(null) == ModBlocks.OVERLOAD_TNT.asItem() && !ae2lt$researchNote.isBound()
                ? Optional.empty() : ingredient;
    }

    @Redirect(method = "createMaterialRecipes()Ljava/util/List;", require = 0,
            at = @At(value = "FIELD", target = "Lcom/moakiee/ae2lt/registry/ModItems;RESEARCH_NOTE:Lnet/neoforged/neoforge/registries/DeferredItem;"))
    private static DeferredItem<Item> ae2lt$resolveNote() {
        return ae2lt$researchNote;
    }
}
