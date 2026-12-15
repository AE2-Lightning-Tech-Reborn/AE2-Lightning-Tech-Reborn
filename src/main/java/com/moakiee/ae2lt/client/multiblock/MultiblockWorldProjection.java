package com.moakiee.ae2lt.client.multiblock;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.render.Ae2ltRenderTypes;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;

import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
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
            for (var cell : recipe.cells()) {
                var pos = spec.worldPos(this.anchor, recipe.controller(), cell.localPos(), facing).immutable();
                var rotated = cell.state().isAir() ? cell.state() : cell.state().rotate(level, pos, rotation);
                boolean allowsAir = cell.alternatives().contains(Blocks.AIR);
                flat.add(new ProjectedCell(pos, rotated, cell.alternatives(), cell.state().isAir(), allowsAir));
            }
            this.allCells = List.copyOf(flat);
            int maxDim = Math.max(recipe.sizeX(), Math.max(recipe.sizeY(), recipe.sizeZ()));
            int radius = Math.max(64, maxDim * 8);
            this.maxDistanceSqr = radius * radius;
        }

        boolean matches(Identifier recipeId, BlockPos controller, Direction dir) {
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
                anchor = spec.freehandAnchor(basePos, recipe.controller());
                facing = spec.placementFacing(client.player.getDirection());
            }
        } else {
            var playerFacing = client.player.getDirection();
            int offset = Math.max(4, Math.max(recipe.sizeX(), recipe.sizeZ()) / 2 + 2);
            var basePos = client.player.blockPosition().relative(playerFacing, offset);
            anchor = spec.freehandAnchor(basePos, recipe.controller());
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
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(client.player, message, true);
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

    private record Quad(net.minecraft.client.resources.model.geometry.BakedQuad baked,
                        float x, float y, float z, int[] colors) {}
    private record Ghost(BlockPos pos, List<Quad> quads) {}
    private record Frame(List<Ghost> ghosts, List<BlockPos> wrong) {}
    private static final net.minecraft.util.context.ContextKey<Frame> PROJECTION =
            new net.minecraft.util.context.ContextKey<>(Identifier.fromNamespaceAndPath(
                    AE2LightningTech.MODID, "multiblock_projection"));

    @SubscribeEvent
    public static void extract(net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent event) {
        Session session = active;
        if (session == null) return;
        var client = Minecraft.getInstance();
        if (session.level != event.getLevel()) { clear(); return; }
        long now = Util.getMillis();
        if (now >= session.expiresAt) {
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.expired").withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (client.player == null || client.player.distanceToSqr(session.anchor.getCenter()) > session.maxDistanceSqr) return;
        Boolean optionalExampleSatisfied = null;
        var ghosts = new ArrayList<Ghost>();
        var wrong = new ArrayList<BlockPos>();
        boolean allLoaded = true;
        int satisfied = 0;
        var renderer = new net.minecraft.client.renderer.block.ModelBlockRenderer(false, false, client.getBlockColors());
        var models = client.getModelManager().getBlockStateModelSet();
        for (var cell : session.allCells) {
            if (!session.level.isLoaded(cell.worldPos())) { allLoaded = false; continue; }
            if (optionalExampleSatisfied == null && !cell.stateIsAir() && cell.allowsAir())
                optionalExampleSatisfied = hasOptionalAlternativePresent(session, cell);
            var status = evaluate(session, cell, optionalExampleSatisfied);
            if (status == CellStatus.SATISFIED) { satisfied++; continue; }
            if (status == CellStatus.WRONG_BLOCK) { wrong.add(cell.worldPos()); continue; }
            int alpha = status == CellStatus.MISSING_OPTIONAL_EXAMPLE ? 60 : 96;
            var quads = new ArrayList<Quad>();
            renderer.tesselateBlock((x, y, z, quad, instance) -> {
                int[] colors = new int[4];
                for (int i = 0; i < 4; i++) {
                    int color = net.minecraft.util.ARGB.multiply(instance.getColor(i), quad.bakedColors().color(i));
                    colors[i] = net.minecraft.util.ARGB.color(net.minecraft.util.ARGB.alpha(color) * alpha / 255,
                            net.minecraft.util.ARGB.red(color) * 3 / 5,
                            net.minecraft.util.ARGB.green(color), net.minecraft.util.ARGB.blue(color));
                }
                quads.add(new Quad(quad, x, y, z, colors));
            }, 0, 0, 0, session.level, cell.worldPos(), cell.rotatedState(),
                    models.get(cell.rotatedState()), cell.rotatedState().getSeed(cell.worldPos()));
            ghosts.add(new Ghost(cell.worldPos(), List.copyOf(quads)));
        }
        if (allLoaded && ghosts.isEmpty() && wrong.isEmpty()) {
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.complete", session.recipe.title())
                    .withStyle(ChatFormatting.GREEN));
            return;
        }
        if (session.lastSatisfiedCount >= 0 && satisfied > session.lastSatisfiedCount)
            session.expiresAt = now + DEFAULT_DURATION_MS;
        session.lastSatisfiedCount = satisfied;
        event.getRenderState().setRenderData(PROJECTION, new Frame(List.copyOf(ghosts), List.copyOf(wrong)));
    }

    @SubscribeEvent
    public static void submit(net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(PROJECTION);
        if (frame == null) return;
        var camera = event.getLevelRenderState().cameraRenderState.pos;
        var pose = event.getPoseStack();
        for (var ghost : frame.ghosts) {
            pose.pushPose();
            pose.translate(ghost.pos.getX() + .5 - camera.x, ghost.pos.getY() + .5 - camera.y, ghost.pos.getZ() + .5 - camera.z);
            pose.scale(GHOST_SCALE, GHOST_SCALE, GHOST_SCALE);
            pose.translate(-.5, -.5, -.5);
            event.getSubmitNodeCollector().submitCustomGeometry(pose,
                    com.moakiee.ae2lt.client.render.Ae2ltRenderTypes.getMultiblockGhost(), (transform, out) -> {
                        for (var quad : ghost.quads) {
                            var normal = quad.baked.direction().getUnitVec3f();
                            for (int i = 0; i < 4; i++) {
                                var vertex = quad.baked.position(i);
                                long uv = quad.baked.packedUV(i);
                                out.addVertex(transform, vertex.x() + quad.x, vertex.y() + quad.y, vertex.z() + quad.z)
                                        .setColor(quad.colors[i])
                                        .setUv(net.minecraft.client.model.geom.builders.UVPair.unpackU(uv),
                                                net.minecraft.client.model.geom.builders.UVPair.unpackV(uv))
                                        .setLight(net.minecraft.util.LightCoordsUtil.FULL_BRIGHT)
                                        .setOverlay(OverlayTexture.NO_OVERLAY).setNormal(transform, normal);
                            }
                        }
                    });
            pose.popPose();
        }
        for (var pos : frame.wrong) {
            pose.pushPose();
            pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            var shape = net.minecraft.world.phys.shapes.Shapes.create(new net.minecraft.world.phys.AABB(0, 0, 0, 1, 1, 1).inflate(.002));
            event.getSubmitNodeCollector().submitCustomGeometry(pose, appeng.client.render.AERenderTypes.AREA_OVERLAY_LINE,
                    (transform, out) -> shape.forAllEdges((x0, y0, z0, x1, y1, z1) -> {
                        var normal = new org.joml.Vector3f((float)(x1-x0), (float)(y1-y0), (float)(z1-z0)).normalize();
                        out.addVertex(transform, (float)x0, (float)y0, (float)z0).setColor(1F, .2F, .2F, .9F).setNormal(transform, normal).setLineWidth(2F);
                        out.addVertex(transform, (float)x1, (float)y1, (float)z1).setColor(1F, .2F, .2F, .9F).setNormal(transform, normal).setLineWidth(2F);
                    }));
            pose.popPose();
        }
    }


}
