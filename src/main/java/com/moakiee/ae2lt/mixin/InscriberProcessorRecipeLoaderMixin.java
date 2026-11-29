package com.moakiee.ae2lt.mixin;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.InscriberProcessorRecipeLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.flag.FeatureFlags;
import net.neoforged.neoforge.common.conditions.ConditionContext;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Recipes in 26.3 are a data registry. Only amend the input files of that registry. */
@Mixin(ResourceManagerRegistryLoadTask.class)
public abstract class InscriberProcessorRecipeLoaderMixin<T> extends RegistryLoadTask<T> {
    @Shadow @Final private List<Registry.PendingTags<?>> pendingTags;
    @Unique private RegistryOps.RegistryInfoLookup ae2lt$recipeContext;

    protected InscriberProcessorRecipeLoaderMixin(RegistryDataLoader.RegistryData<T> data, Lifecycle lifecycle,
            Map<ResourceKey<?>, Exception> errors) { super(data, lifecycle, errors); }

    @Inject(method = "load", at = @At("HEAD"))
    private void ae2lt$captureContext(RegistryOps.RegistryInfoLookup context, Executor executor,
            CallbackInfoReturnable<CompletableFuture<?>> ci) {
        if (registryKey().equals(Registries.RECIPE)) ae2lt$recipeContext = context;
    }

    @ModifyExpressionValue(method = "lambda$load$0", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/resources/FileToIdConverter;listMatchingResources(Lnet/minecraft/server/packs/resources/ResourceManager;)Ljava/util/Map;"))
    private Map<Identifier, Resource> ae2lt$deriveProcessorRecipes(Map<Identifier, Resource> files, FileToIdConverter lister) {
        if (ae2lt$recipeContext == null) return files;
        var conditions = new ConditionContext(pendingTags, ae2lt$recipeContext, FeatureFlags.VANILLA_SET);
        return InscriberProcessorRecipeLoader.withDerived(files, lister,
                new ConditionalOps<>(RegistryOps.create(JsonOps.INSTANCE, ae2lt$recipeContext), conditions), conditions);
    }
}
