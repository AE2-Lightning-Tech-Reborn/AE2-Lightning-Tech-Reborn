package com.moakiee.ae2lt.client.multiblock;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.render.Ae2ltRenderTypes;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/**
 * Shared client-side in-world multiblock blueprint projection renderer.
 *
 * <p>Projects the full structure from the same {@link MultiblockStructureRecipe} cells used by
 * JEI/EMI, hiding satisfied blocks, rendering missing blocks as translucent cyan ghosts,
 * outlining wrong blocks in red, and auto-clearing once every cell is satisfied.</p>
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class MultiblockWorldProjection {
    public static final long DEFAULT_DURATION_MS = 30_000L;
    private static final float GHOST_SCALE = 0.996f;

    public enum CellStatus {
        SATISFIED,
        MISSING_REQUIRED,
        MISSING_OPTIONAL_EXAMPLE,
        WRONG_BLOCK
    }

    private record ProjectedCell(
            BlockPos worldPos,
            BlockState rotatedState,
            List<Block> alternatives,
            boolean stateIsAir,
            boolean allowsAir) {
    }

    private static final class Session {
        final ClientLevel level;
        final MultiblockStructureRecipe recipe;
        final BlockPos anchor;
        final Direction facing;
        final List<ProjectedCell> allCells;
        final int maxDistanceSqr;
        long expiresAt;
        int lastSatisfiedCount = -1;

        Session(
                ClientLevel level,
                MultiblockStructureRecipe recipe,
                MultiblockProjectionSpec spec,
                BlockPos anchor,
                Direction facing) {
            this.level = level;
            this.recipe = recipe;
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.expiresAt = Util.getMillis() + DEFAULT_DURATION_MS;

            Rotation rotation = spec.rotation(facing);
            var flat = new ArrayList<ProjectedCell>(recipe.cells().size());
            var localController = controllerLocal(recipe, spec);
            for (var cell : recipe.cells()) {
                var pos = spec.worldPos(this.anchor, localController, cell.localPos(), facing).immutable();
                var rotated = cell.state().isAir() ? cell.state() : cell.state().rotate(level, pos, rotation);
                boolean allowsAir = cell.alternatives().contains(Blocks.AIR);
                flat.add(new ProjectedCell(pos, rotated, cell.alternatives(), cell.state().isAir(), allowsAir));
            }
            this.allCells = List.copyOf(flat);
            int maxDim = Math.max(recipe.sizeX(), Math.max(recipe.sizeY(), recipe.sizeZ()));
            int radius = Math.max(64, maxDim * 8);
            this.maxDistanceSqr = radius * radius;
        }

        boolean matches(ResourceLocation recipeId, BlockPos controller, Direction dir) {
            return recipe.id().equals(recipeId) && anchor.equals(controller) && facing == dir;
        }
    }

    @Nullable
    private static Session active;

    private MultiblockWorldProjection() {
    }

    public static boolean supports(MultiblockStructureRecipe recipe) {
        return MultiblockProjectionRegistry.supports(recipe);
    }

    public static boolean active() {
        var current = active;
        return current != null && current.level == Minecraft.getInstance().level;
    }

    public static boolean isActiveFor(MultiblockStructureRecipe recipe) {
        return active() && recipe != null && active.recipe.id().equals(recipe.id());
    }

    public static boolean isActiveFor(MultiblockStructureRecipe recipe, BlockPos controller, Direction direction) {
        return active() && recipe != null && controller != null && direction != null
                && active.matches(recipe.id(), controller, direction);
    }

    public static void clear() {
        active = null;
    }

    public static void toggle(MultiblockStructureRecipe recipe, BlockPos controller, Direction direction) {
        var client = Minecraft.getInstance();
        if (client.level == null || recipe == null || controller == null || direction == null) {
            return;
        }
        var spec = MultiblockProjectionRegistry.find(recipe).orElse(null);
        if (spec == null) {
            return;
        }
        if (active() && active.matches(recipe.id(), controller, direction)) {
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.disabled")
                    .withStyle(ChatFormatting.YELLOW));
            return;
        }
        activate(client, recipe, spec, controller, direction);
    }

    public static void toggleFromCrosshair(MultiblockStructureRecipe recipe) {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null || recipe == null) {
            return;
        }
        var spec = MultiblockProjectionRegistry.find(recipe).orElse(null);
        if (spec == null) {
            return;
        }
        if (active()) {
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.disabled")
                    .withStyle(ChatFormatting.YELLOW));
            client.player.closeContainer();
            return;
        }

        BlockPos anchor;
        Direction facing;
        if (client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var state = client.level.getBlockState(hit.getBlockPos());
            if (spec.matchesController(state)) {
                anchor = hit.getBlockPos();
                facing = spec.readFacing(state, spec.placementFacing(client.player.getDirection()));
            } else {
                var basePos = hit.getBlockPos().relative(hit.getDirection());
                anchor = spec.freehandAnchor(basePos, controllerLocal(recipe, spec));
                facing = spec.placementFacing(client.player.getDirection());
            }
        } else {
            var playerFacing = client.player.getDirection();
            int offset = Math.max(4, Math.max(recipe.sizeX(), recipe.sizeZ()) / 2 + 2);
            var basePos = client.player.blockPosition().relative(playerFacing, offset);
            anchor = spec.freehandAnchor(basePos, controllerLocal(recipe, spec));
            facing = spec.placementFacing(playerFacing);
        }

        activate(client, recipe, spec, anchor, facing);
        client.player.closeContainer();
    }

    private static void activate(
            Minecraft client,
            MultiblockStructureRecipe recipe,
            MultiblockProjectionSpec spec,
            BlockPos anchor,
            Direction facing) {
        active = new Session(client.level, recipe, spec, anchor, facing);
        announce(client, Component.translatable("ae2lt.multiblock.projection.enabled", recipe.title())
                .withStyle(ChatFormatting.AQUA));
    }

    private static void announce(Minecraft client, Component message) {
        if (client.player != null) {
            client.player.displayClientMessage(message, true);
        }
    }

    public static CellStatus classifyCell(
            Block actualBlock,
            boolean actualIsAir,
            boolean stateIsAir,
            List<Block> alternatives,
            boolean optionalSatisfiedElsewhere) {
        if (!actualIsAir && alternatives.contains(actualBlock)) {
            return CellStatus.SATISFIED;
        }
        if (actualIsAir) {
            if (stateIsAir) {
                return CellStatus.SATISFIED;
            }
            if (alternatives.contains(Blocks.AIR)) {
                return optionalSatisfiedElsewhere
                        ? CellStatus.SATISFIED
                        : CellStatus.MISSING_OPTIONAL_EXAMPLE;
            }
            return CellStatus.MISSING_REQUIRED;
        }
        return CellStatus.WRONG_BLOCK;
    }

    private static boolean hasOptionalAlternativePresent(Session session, ProjectedCell example) {
        for (var cell : session.allCells) {
            if (!cell.allowsAir() || !session.level.isLoaded(cell.worldPos())) {
                continue;
            }
            var state = session.level.getBlockState(cell.worldPos());
            if (!state.isAir() && example.alternatives().contains(state.getBlock())) {
                return true;
            }
        }
        return false;
    }

    private static CellStatus evaluate(Session session, ProjectedCell cell, Boolean optionalGroupSatisfied) {
        var actual = session.level.getBlockState(cell.worldPos());
        boolean satisfiedElsewhere = false;
        if (actual.isAir() && !cell.stateIsAir() && cell.allowsAir()) {
            satisfiedElsewhere = optionalGroupSatisfied != null
                    ? optionalGroupSatisfied
                    : hasOptionalAlternativePresent(session, cell);
        }
        return classifyCell(actual.getBlock(), actual.isAir(), cell.stateIsAir(), cell.alternatives(), satisfiedElsewhere);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || active == null) {
            return;
        }
        var client = Minecraft.getInstance();
        var session = active;
        if (session.level != client.level) {
            clear();
            return;
        }
        long now = Util.getMillis();
        if (now >= session.expiresAt) {
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.expired")
                    .withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (client.player == null || client.player.distanceToSqr(session.anchor.getCenter()) > session.maxDistanceSqr) {
            return;
        }

        Boolean optionalExampleSatisfied = null;
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var type = Ae2ltRenderTypes.multiblockGhost();
        var wrongPositions = new ArrayList<BlockPos>();
        boolean renderedGhost = false;
        boolean allLoaded = true;
        int satisfiedCount = 0;

        pose.pushPose();
        try {
            // Forge supplies the world view matrix here. Subtract the camera before converting to floats.
            for (var cell : session.allCells) {
                if (!session.level.isLoaded(cell.worldPos())) {
                    allLoaded = false;
                    continue;
                }
                if (optionalExampleSatisfied == null && !cell.stateIsAir() && cell.allowsAir()) {
                    optionalExampleSatisfied = hasOptionalAlternativePresent(session, cell);
                }
                var status = evaluate(session, cell, optionalExampleSatisfied);
                if (status == CellStatus.SATISFIED) {
                    satisfiedCount++;
                    continue;
                }
                if (status == CellStatus.WRONG_BLOCK) {
                    wrongPositions.add(cell.worldPos());
                    continue;
                }
                int alpha = status == CellStatus.MISSING_OPTIONAL_EXAMPLE ? 60 : 96;
                pose.pushPose();
                try {
                    var pos = cell.worldPos();
                    // Slightly inset each ghost block around its center so faces never Z-fight
                    // with adjacent ghosts, placed structure blocks, or the floor.
                    pose.translate(pos.getX() + 0.5 - camera.x, pos.getY() + 0.5 - camera.y, pos.getZ() + 0.5 - camera.z);
                    pose.scale(GHOST_SCALE, GHOST_SCALE, GHOST_SCALE);
                    pose.translate(-0.5, -0.5, -0.5);
                    client.getBlockRenderer().renderSingleBlock(
                            cell.rotatedState(),
                            pose,
                            ignored -> new GhostVertexConsumer(buffers.getBuffer(type), alpha),
                            LightTexture.FULL_BRIGHT,
                            OverlayTexture.NO_OVERLAY,
                            ModelData.EMPTY,
                            type);
                    renderedGhost = true;
                } finally {
                    pose.popPose();
                }
            }
            if (renderedGhost) {
                buffers.endBatch(type);
            }
            if (!wrongPositions.isEmpty()) {
                var lineBuffer = buffers.getBuffer(RenderType.lines());
                for (var pos : wrongPositions) {
                    pose.pushPose();
                    try {
                        pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
                        LevelRenderer.renderLineBox(pose, lineBuffer,
                                -0.002, -0.002, -0.002, 1.002, 1.002, 1.002, 1.0f, 0.2f, 0.2f, 0.9f);
                    } finally {
                        pose.popPose();
                    }
                }
                buffers.endBatch(RenderType.lines());
            }
        } finally {
            pose.popPose();
        }
        if (allLoaded && !renderedGhost && wrongPositions.isEmpty()) {
            var title = session.recipe.title();
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.complete", title)
                    .withStyle(ChatFormatting.GREEN));
            return;
        }
        if (session.lastSatisfiedCount >= 0 && satisfiedCount > session.lastSatisfiedCount) {
            session.expiresAt = now + DEFAULT_DURATION_MS;
        }
        session.lastSatisfiedCount = satisfiedCount;
    }

    private static BlockPos controllerLocal(MultiblockStructureRecipe recipe, MultiblockProjectionSpec spec) {
        return recipe.cells().stream().filter(cell -> cell.state().is(spec.controllerBlock()))
                .findFirst().orElseThrow().localPos();
    }

    /** Keep baked textures and normals while tinting every vertex translucent cyan. */
    private record GhostVertexConsumer(VertexConsumer delegate, int alphaScale) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            delegate.color(r * 3 / 5, g, b, a * alphaScale / 255);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }
        @Override public void endVertex() { delegate.endVertex(); }
        @Override public void defaultColor(int r, int g, int b, int a) { delegate.defaultColor(r * 3 / 5, g, b, a * alphaScale / 255); }
        @Override public void unsetDefaultColor() { delegate.unsetDefaultColor(); }
    }
}
