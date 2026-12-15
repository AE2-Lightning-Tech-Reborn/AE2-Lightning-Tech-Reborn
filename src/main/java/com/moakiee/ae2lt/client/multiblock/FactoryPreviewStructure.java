package com.moakiee.ae2lt.client.multiblock;

import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;

import java.util.ArrayList;
import java.util.List;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRegistration;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryStructure;
import com.moakiee.ae2lt.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Structure variants available from the factory controller. */
public final class FactoryPreviewStructure {
    public static MultiblockStructureRecipe largeFactory(boolean firmament) {
        Block frame = LargeFactoryRegistration.block(LargeFactoryComponent.FRAME);
        Block casing = LargeFactoryRegistration.block(LargeFactoryComponent.CASING);
        Block controller = LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER);
        Block pattern = LargeFactoryRegistration.block(LargeFactoryComponent.PATTERN_HATCH);
        List<Block> cores = firmament ? List.of(ModBlocks.FIRMAMENT_CONVERSION_CORE.get()) : List.of(
                LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T1),
                LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T2),
                LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T3),
                LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T4));
        List<Block> hatches = List.of(casing, pattern,
                LargeFactoryRegistration.block(LargeFactoryComponent.EXPANDED_PATTERN_HATCH),
                LargeFactoryRegistration.block(LargeFactoryComponent.CRYSTAL_HATCH),
                LargeFactoryRegistration.block(LargeFactoryComponent.PROCESS_CORE_HATCH),
                LargeFactoryRegistration.block(LargeFactoryComponent.ENERGY_HATCH));
        var cells = new ArrayList<MultiblockStructureRecipe.Cell>();
        for (var entry : LargeFactoryStructure.cells()) {
            BlockPos pos = entry.localPosition();
            switch (entry.role()) {
                case FRAME -> cells.add(cell(pos, frame, role("constraint_frame"), List.of(frame), true));
                case CASING -> cells.add(cell(pos, casing, role("casing"), List.of(casing), true));
                case CONTROLLER -> cells.add(cell(pos, facing(controller, Direction.NORTH), role("controller"),
                        List.of(controller), List.of(), false));
                case CORE -> cells.add(cell(pos, cores.get(0), role("main_core"), cores,
                        List.of(rule(firmament ? "large_factory_firmament" : "large_factory_core")), false));
                case HATCH -> cells.add(cell(pos, facing(pos.equals(new BlockPos(1, 1, 2)) ? pattern : casing,
                        Direction.SOUTH), role("large_factory_hatch"), hatches,
                        List.of(rule("large_factory_hatch"), rule("large_factory_network")), false));
                case AIR -> { }
            }
        }
        return MultiblockStructureRecipe.create(
                id(firmament ? "large_overload_factory_firmament" : "large_overload_factory"),
                Component.translatable("jei.ae2lt.multiblock." + (firmament ? "large_factory_firmament" : "large_factory")),
                LargeFactoryStructure.WIDTH,
                LargeFactoryStructure.HEIGHT,
                LargeFactoryStructure.DEPTH,
                cells,
                List.of(
                        material(frame),
                        material(casing),
                        material(controller),
                        material(cores.get(0), rule(firmament ? "large_factory_firmament" : "large_factory_core")),
                        material(pattern, rule("large_factory_hatch"))));
    }

    private static MultiblockStructureRecipe.Cell cell(
            BlockPos pos,
            Block block,
            Component role,
            List<Block> alternatives,
            boolean shell) {
        return cell(pos, block.defaultBlockState(), role, alternatives, List.of(), shell);
    }

    private static MultiblockStructureRecipe.Cell cell(
            BlockPos pos,
            Block block,
            Component role,
            List<Block> alternatives,
            List<Component> rules,
            boolean shell) {
        return cell(pos, block.defaultBlockState(), role, alternatives, rules, shell);
    }

    private static MultiblockStructureRecipe.Cell cell(
            BlockPos pos,
            BlockState state,
            Component role,
            List<Block> alternatives,
            List<Component> rules,
            boolean shell) {
        return new MultiblockStructureRecipe.Cell(pos.immutable(), state, role, alternatives, rules, shell);
    }

    private static BlockState facing(Block block, Direction direction) {
        BlockState state = block.defaultBlockState();
        return state.hasProperty(HorizontalDirectionalBlock.FACING)
                ? state.setValue(HorizontalDirectionalBlock.FACING, direction)
                : state;
    }

    private static Component role(String path) {
        return Component.translatable("jei.ae2lt.multiblock.role." + path);
    }


    private static Component rule(String path) {
        return Component.translatable("jei.ae2lt.multiblock.rule." + path);
    }

    private static MultiblockStructureRecipe.MaterialSpec material(Block block) {
        return MultiblockStructureRecipe.MaterialSpec.of(block);
    }

    private static MultiblockStructureRecipe.MaterialSpec material(Block block, Component note) {
        return MultiblockStructureRecipe.MaterialSpec.of(block, note);
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AE2LightningTech.MODID, path);
    }

    private FactoryPreviewStructure() {
    }
}
