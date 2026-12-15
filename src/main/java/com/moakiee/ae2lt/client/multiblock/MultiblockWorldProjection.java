package com.moakiee.ae2lt.client.multiblock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;

import net.minecraft.ChatFormatting;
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
import net.minecraft.world.inventory.InventoryMenu;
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
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/**
 * Shared client-side in-world multiblock blueprint projection renderer.
 *
 * <p>Uses the exact {@link MultiblockStructureRecipe} definitions shared with JEI/EMI, precomputes
 * rotated world positions by layer on activation, and defaults every multiblock to automatic
 * layer-by-layer guidance ({@link ProjectionLayerMode#AUTO_LAYER}).</p>
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class MultiblockWorldProjection {
    public enum CellStatus {
        SATISFIED,
        MISSING_REQUIRED,
        MISSING_OPTIONAL_EXAMPLE,
        WRONG_BLOCK
    }

    private record ProjectedCell(
            BlockPos worldPos,
            int localY,
            BlockState rotatedState,
            List<Block> alternatives,
            boolean stateIsAir,
            boolean allowsAir) {
    }

    private static final class Session {
        final ClientLevel level;
        final MultiblockStructureRecipe recipe;
        final MultiblockProjectionSpec spec;
        final BlockPos anchor;
        final Direction facing;
        final ProjectionLayerMode mode;
        final int selectedLayer;
        final ProjectedCell[][] cellsByLayer;
        final List<ProjectedCell> allCells;
        final int maxDistanceSqr;
        int lastAnnouncedAutoLayer = -1;

        Session(
                ClientLevel level,
                MultiblockStructureRecipe recipe,
                MultiblockProjectionSpec spec,
                BlockPos anchor,
                Direction facing,
                ProjectionLayerMode mode,
                int selectedLayer) {
            this.level = level;
            this.recipe = recipe;
            this.spec = spec;
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.mode = mode;
            this.selectedLayer = clampLayer(selectedLayer, recipe.sizeY());

            Rotation rotation = spec.rotation(facing);
            @SuppressWarnings("unchecked")
            List<ProjectedCell>[] buckets = new List[recipe.sizeY()];
            for (int y = 0; y < recipe.sizeY(); y++) {
                buckets[y] = new ArrayList<>();
            }
            var flat = new ArrayList<ProjectedCell>(recipe.cells().size());
            for (var cell : recipe.cells()) {
                var pos = spec.worldPos(this.anchor, recipe.controller(), cell.localPos(), facing).immutable();
                var rotated = cell.state().isAir() ? cell.state() : cell.state().rotate(level, pos, rotation);
                boolean allowsAir = cell.alternatives().contains(Blocks.AIR);
                var projected = new ProjectedCell(
                        pos,
                        cell.localPos().getY(),
                        rotated,
                        cell.alternatives(),
                        cell.state().isAir(),
                        allowsAir);
                int y = projected.localY();
                if (y >= 0 && y < recipe.sizeY()) {
                    buckets[y].add(projected);
                }
                flat.add(projected);
            }
            this.cellsByLayer = new ProjectedCell[recipe.sizeY()][];
            for (int y = 0; y < recipe.sizeY(); y++) {
                this.cellsByLayer[y] = buckets[y].toArray(ProjectedCell[]::new);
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

    public static ProjectionLayerMode activeModeOrDefault(MultiblockStructureRecipe recipe) {
        if (isActiveFor(recipe)) {
            return active.mode;
        }
        return MultiblockProjectionRegistry.find(recipe)
                .map(MultiblockProjectionSpec::defaultLayerMode)
                .orElse(ProjectionLayerMode.AUTO_LAYER);
    }

    public static void clear() {
        active = null;
    }

    public static void toggle(
            MultiblockStructureRecipe recipe,
            BlockPos controller,
            Direction direction) {
        toggle(recipe, controller, direction, null, 0);
    }

    public static void toggle(
            MultiblockStructureRecipe recipe,
            BlockPos controller,
            Direction direction,
            @Nullable ProjectionLayerMode requestedMode,
            int selectedLayer) {
        var client = Minecraft.getInstance();
        if (client.level == null || recipe == null || controller == null || direction == null) {
            return;
        }
        var spec = MultiblockProjectionRegistry.find(recipe).orElse(null);
        if (spec == null) {
            return;
        }
        if (active() && active.matches(recipe.id(), controller, direction)
                && (requestedMode == null || active.mode == requestedMode)) {
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.disabled")
                    .withStyle(ChatFormatting.YELLOW));
            return;
        }
        var mode = requestedMode != null ? requestedMode : spec.defaultLayerMode();
        activate(client, recipe, spec, controller, direction, mode, selectedLayer);
    }

    public static void toggleFromCrosshair(MultiblockStructureRecipe recipe) {
        toggleFromCrosshair(recipe, null, 0);
    }

    public static void toggleFromCrosshair(
            MultiblockStructureRecipe recipe,
            @Nullable ProjectionLayerMode requestedMode,
            int selectedLayer) {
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

        var mode = requestedMode != null ? requestedMode : spec.defaultLayerMode();
        activate(client, recipe, spec, anchor, facing, mode, selectedLayer);
        client.player.closeContainer();
    }

    private static void activate(
            Minecraft client,
            MultiblockStructureRecipe recipe,
            MultiblockProjectionSpec spec,
            BlockPos anchor,
            Direction facing,
            ProjectionLayerMode mode,
            int selectedLayer) {
        active = new Session(client.level, recipe, spec, anchor, facing, mode, selectedLayer);
        Component message = mode == ProjectionLayerMode.AUTO_LAYER
                ? Component.translatable("ae2lt.multiblock.projection.enabled_simple", recipe.title())
                : Component.translatable("ae2lt.multiblock.projection.enabled",
                        recipe.title(), Component.translatable(mode.translationKey()));
        announce(client, message.copy().withStyle(ChatFormatting.AQUA));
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

    public static int lowestIncompleteLayer(int sizeY, IntPredicate layerIncomplete) {
        for (int y = 0; y < sizeY; y++) {
            if (layerIncomplete.test(y)) {
                return y;
            }
        }
        return -1;
    }

    private static int clampLayer(int layer, int sizeY) {
        if (sizeY <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(sizeY - 1, layer));
    }

    private static boolean hasOptionalAlternativePresent(Session session, ProjectedCell example) {
        for (var cell : session.allCells) {
            if (!cell.allowsAir()) {
                continue;
            }
            if (!session.level.isLoaded(cell.worldPos())) {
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
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || active == null) {
            return;
        }
        var client = Minecraft.getInstance();
        var session = active;
        if (session.level != client.level) {
            clear();
            return;
        }
        if (client.player == null || client.player.distanceToSqr(session.anchor.getCenter()) > session.maxDistanceSqr) {
            return;
        }

        // Compute optional-group satisfaction lazily once per frame if needed.
        Boolean optionalExampleSatisfied = null;
        int minLayer = 0;
        int maxLayer = session.recipe.sizeY() - 1;
        if (session.mode == ProjectionLayerMode.AUTO_LAYER) {
            int targetLayer = -1;
            for (int y = 0; y < session.recipe.sizeY(); y++) {
                boolean incomplete = false;
                for (var cell : session.cellsByLayer[y]) {
                    if (!session.level.isLoaded(cell.worldPos())) {
                        continue;
                    }
                    if (optionalExampleSatisfied == null && !cell.stateIsAir() && cell.allowsAir()) {
                        optionalExampleSatisfied = hasOptionalAlternativePresent(session, cell);
                    }
                    if (evaluate(session, cell, optionalExampleSatisfied) != CellStatus.SATISFIED) {
                        incomplete = true;
                        break;
                    }
                }
                if (incomplete) {
                    targetLayer = y;
                    break;
                }
            }
            if (targetLayer < 0) {
                var title = session.recipe.title();
                clear();
                announce(client, Component.translatable("ae2lt.multiblock.projection.complete", title)
                        .withStyle(ChatFormatting.GREEN));
                return;
            }
            if (session.lastAnnouncedAutoLayer >= 0 && targetLayer != session.lastAnnouncedAutoLayer) {
                announce(client, Component.translatable(
                        "ae2lt.multiblock.projection.layer_progress",
                        targetLayer + 1,
                        session.recipe.sizeY()).withStyle(ChatFormatting.AQUA));
            }
            session.lastAnnouncedAutoLayer = targetLayer;
            minLayer = targetLayer;
            maxLayer = targetLayer;
        } else if (session.mode == ProjectionLayerMode.SINGLE) {
            minLayer = session.selectedLayer;
            maxLayer = session.selectedLayer;
        } else if (session.mode == ProjectionLayerMode.UP_TO) {
            minLayer = 0;
            maxLayer = session.selectedLayer;
        }

        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS);
        var wrongPositions = new ArrayList<BlockPos>();
        boolean renderedGhost = false;
        boolean allLoaded = true;

        pose.pushPose();
        try {
            pose.translate(-camera.x, -camera.y, -camera.z);
            for (int y = minLayer; y <= maxLayer; y++) {
                for (var cell : session.cellsByLayer[y]) {
                    if (!session.level.isLoaded(cell.worldPos())) {
                        allLoaded = false;
                        continue;
                    }
                    if (optionalExampleSatisfied == null && !cell.stateIsAir() && cell.allowsAir()) {
                        optionalExampleSatisfied = hasOptionalAlternativePresent(session, cell);
                    }
                    var status = evaluate(session, cell, optionalExampleSatisfied);
                    if (status == CellStatus.SATISFIED) {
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
                        pose.translate(pos.getX(), pos.getY(), pos.getZ());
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
            }
            if (renderedGhost) {
                buffers.endBatch(type);
            }
            if (!wrongPositions.isEmpty()) {
                var lineBuffer = buffers.getBuffer(RenderType.lines());
                for (var pos : wrongPositions) {
                    pose.pushPose();
                    try {
                        pose.translate(pos.getX(), pos.getY(), pos.getZ());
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
        if (session.mode == ProjectionLayerMode.FULL && allLoaded && !renderedGhost && wrongPositions.isEmpty()) {
            var title = session.recipe.title();
            clear();
            announce(client, Component.translatable("ae2lt.multiblock.projection.complete", title)
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    /** Keep baked textures and normals while tinting every vertex translucent cyan. */
    private record GhostVertexConsumer(VertexConsumer delegate, int alphaScale) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            delegate.setColor(r * 3 / 5, g, b, a * alphaScale / 255);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }
}
