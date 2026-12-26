package com.moakiee.ae2lt.registry;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.lightning.LightningTransformRecipe;
import com.moakiee.ae2lt.lightning.strike.LightningStrikeRecipe;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionRecipe;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.machine.lightningchamber.recipe.LightningSimulationRecipe;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipe;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.ExactItemTemplateIngredient;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.common.crafting.IngredientType;

public final class ModRecipeTypes {
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, AE2LightningTech.MODID);
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, AE2LightningTech.MODID);
    public static final DeferredRegister<IngredientType<?>> INGREDIENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.INGREDIENT_TYPES, AE2LightningTech.MODID);
    public static final DeferredHolder<IngredientType<?>, IngredientType<ExactItemTemplateIngredient>>
            EXACT_ITEM_TEMPLATE_INGREDIENT = INGREDIENT_TYPES.register("exact_item_template",
                    () -> new IngredientType<>(ExactItemTemplateIngredient.CODEC));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<net.minecraft.world.item.crafting.ShapelessRecipe>> TIANSHU_UPGRADE =
            RECIPE_SERIALIZERS.register("tianshu_upgrade", () -> com.moakiee.ae2lt.recipe.TianshuUpgradeRecipe.SERIALIZER);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LightningTransformRecipe>>
            LIGHTNING_TRANSFORM_SERIALIZER =
                    RECIPE_SERIALIZERS.register("lightning_transform", () -> LightningTransformRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeType<?>, RecipeType<LightningTransformRecipe>> LIGHTNING_TRANSFORM_TYPE =
            RECIPE_TYPES.register(
                    "lightning_transform",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "lightning_transform")));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<FirmamentConversionRecipe>>
            FIRMAMENT_CONVERSION_SERIALIZER =
                    RECIPE_SERIALIZERS.register("firmament_conversion", () -> FirmamentConversionRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeType<?>, RecipeType<FirmamentConversionRecipe>> FIRMAMENT_CONVERSION_TYPE =
            RECIPE_TYPES.register(
                    "firmament_conversion",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "firmament_conversion")));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LightningSimulationRecipe>>
            LIGHTNING_SIMULATION_SERIALIZER =
                    RECIPE_SERIALIZERS.register("lightning_simulation", () -> LightningSimulationRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeType<?>, RecipeType<LightningSimulationRecipe>> LIGHTNING_SIMULATION_TYPE =
            RECIPE_TYPES.register(
                    "lightning_simulation",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "lightning_simulation")));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LightningAssemblyRecipe>>
            LIGHTNING_ASSEMBLY_SERIALIZER =
                    RECIPE_SERIALIZERS.register("lightning_assembly", () -> LightningAssemblyRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeType<?>, RecipeType<LightningAssemblyRecipe>> LIGHTNING_ASSEMBLY_TYPE =
            RECIPE_TYPES.register(
                    "lightning_assembly",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "lightning_assembly")));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<OverloadProcessingRecipe>>
            OVERLOAD_PROCESSING_SERIALIZER =
                    RECIPE_SERIALIZERS.register("overload_processing", () -> OverloadProcessingRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeType<?>, RecipeType<OverloadProcessingRecipe>> OVERLOAD_PROCESSING_TYPE =
            RECIPE_TYPES.register(
                    "overload_processing",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "overload_processing")));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<CrystalCatalyzerRecipe>>
            CRYSTAL_CATALYZER_SERIALIZER =
                    RECIPE_SERIALIZERS.register("crystal_catalyzer", () -> CrystalCatalyzerRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LightningStrikeRecipe>>
            LIGHTNING_STRIKE_SERIALIZER =
                    RECIPE_SERIALIZERS.register("lightning_strike", () -> LightningStrikeRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeType<?>, RecipeType<LightningStrikeRecipe>> LIGHTNING_STRIKE_TYPE =
            RECIPE_TYPES.register(
                    "lightning_strike",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "lightning_strike")));

    public static final DeferredHolder<RecipeType<?>, RecipeType<CrystalCatalyzerRecipe>> CRYSTAL_CATALYZER_TYPE =
            RECIPE_TYPES.register(
                    "crystal_catalyzer",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "crystal_catalyzer")));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe>>
            ARC_PROCESSING_SERIALIZER =
                    RECIPE_SERIALIZERS.register("arc_processing", () -> com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe.Serializer.INSTANCE);

    public static final DeferredHolder<RecipeType<?>, RecipeType<com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe>> ARC_PROCESSING_TYPE =
            RECIPE_TYPES.register(
                    "arc_processing",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(
                            AE2LightningTech.MODID,
                            "arc_processing")));

    private ModRecipeTypes() {
    }
}
