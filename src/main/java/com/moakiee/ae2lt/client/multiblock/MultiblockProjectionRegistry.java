package com.moakiee.ae2lt.client.multiblock;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.block.MatrixMultiblockDirectionalBlock;
import com.moakiee.ae2lt.block.TianshuSupercomputerControllerBlock;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryControllerBlock;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRegistration;
import com.moakiee.ae2lt.registry.ModBlocks;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/** Client-side registry of all multiblock structures that support in-world projection. */
public final class MultiblockProjectionRegistry {
    private static final Map<ResourceLocation, MultiblockProjectionSpec> CUSTOM = new LinkedHashMap<>();
    private static Map<ResourceLocation, MultiblockProjectionSpec> builtins;

    private MultiblockProjectionRegistry() {
    }

    public static void register(MultiblockProjectionSpec spec) {
        Objects.requireNonNull(spec, "spec");
        CUSTOM.put(spec.recipeId(), spec);
    }

    public static boolean supports(MultiblockStructureRecipe recipe) {
        return recipe != null && find(recipe.id()).isPresent();
    }

    public static Optional<MultiblockProjectionSpec> find(MultiblockStructureRecipe recipe) {
        return recipe == null ? Optional.empty() : find(recipe.id());
    }

    public static Optional<MultiblockProjectionSpec> find(ResourceLocation recipeId) {
        if (recipeId == null) {
            return Optional.empty();
        }
        var custom = CUSTOM.get(recipeId);
        if (custom != null) {
            return Optional.of(custom);
        }
        return Optional.ofNullable(builtins().get(recipeId));
    }

    private static Map<ResourceLocation, MultiblockProjectionSpec> builtins() {
        if (builtins == null) {
            var map = new LinkedHashMap<ResourceLocation, MultiblockProjectionSpec>();
            addBuiltin(map, new MultiblockProjectionSpec(
                    id("tianshu_matter_warping_matrix"),
                    ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER.get(),
                    MatrixMultiblockDirectionalBlock.FACING,
                    Direction.EAST,
                    false,
                    ProjectionLayerMode.AUTO_LAYER));
            addBuiltin(map, new MultiblockProjectionSpec(
                    id("tianshu_supercomputer"),
                    ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get(),
                    TianshuSupercomputerControllerBlock.FACING,
                    Direction.WEST,
                    false,
                    ProjectionLayerMode.AUTO_LAYER));
            var factoryController = LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER);
            addBuiltin(map, new MultiblockProjectionSpec(
                    id("large_overload_factory"),
                    factoryController,
                    LargeFactoryControllerBlock.FACING,
                    Direction.NORTH,
                    true,
                    ProjectionLayerMode.AUTO_LAYER));
            addBuiltin(map, new MultiblockProjectionSpec(
                    id("large_overload_factory_firmament"),
                    factoryController,
                    LargeFactoryControllerBlock.FACING,
                    Direction.NORTH,
                    true,
                    ProjectionLayerMode.AUTO_LAYER));
            builtins = Map.copyOf(map);
        }
        return builtins;
    }

    private static void addBuiltin(
            Map<ResourceLocation, MultiblockProjectionSpec> map,
            MultiblockProjectionSpec spec) {
        map.put(spec.recipeId(), spec);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, path);
    }
}
