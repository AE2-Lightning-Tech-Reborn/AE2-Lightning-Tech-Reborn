package com.moakiee.ae2lt.client.render;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

import com.moakiee.ae2lt.block.FumoBlock;
import com.moakiee.ae2lt.blockentity.FumoBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Spins the default model and supports custom appearances through the native renderer contract. */
public final class FumoBlockRenderer implements BlockEntityRenderer<FumoBlockEntity, FumoBlockRenderer.State> {
    private static final Map<Block, BlockEntityRenderer<FumoBlockEntity, ?>> APPEARANCES = new IdentityHashMap<>();

    public static final class State extends BlockEntityRenderState {
        final BlockModelRenderState model = new BlockModelRenderState();
        @Nullable AppearanceFrame<?> appearance;
        float yRotation;
    }

    private record AppearanceFrame<S extends BlockEntityRenderState>(
            BlockEntityRenderer<FumoBlockEntity, S> renderer, S state) {
        void submit(PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
            renderer.submit(state, poses, collector, camera);
        }
    }

    public FumoBlockRenderer(BlockEntityRendererProvider.Context context) {}

    /** Register during client setup. The renderer extracts a separate state before submitting geometry. */
    public static void registerAppearance(Block block, BlockEntityRenderer<FumoBlockEntity, ?> appearance) {
        APPEARANCES.put(Objects.requireNonNull(block), Objects.requireNonNull(appearance));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(FumoBlockEntity entity, State state, float partialTick,
            Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, cameraPosition, breakProgress);
        var appearance = APPEARANCES.get(entity.getBlockState().getBlock());
        state.appearance = appearance == null ? null
                : extractAppearance(appearance, entity, partialTick, cameraPosition, breakProgress);
        if (state.appearance != null) return;
        BlockState original = entity.getBlockState();
        boolean spinning = entity.isSpinning();
        state.yRotation = spinning ? entity.getRenderYRot(partialTick) : 0.0F;
        BlockState rendered = spinning && original.hasProperty(FumoBlock.FACING)
                ? original.setValue(FumoBlock.FACING, Direction.NORTH) : original;
        state.model.clear();
        Minecraft.getInstance().getModelManager().getBlockModelSet().get(rendered).update(
                state.model, rendered, BlockDisplayContext.create(), entity.getBlockPos().asLong());
    }

    private static <S extends BlockEntityRenderState> AppearanceFrame<S> extractAppearance(
            BlockEntityRenderer<FumoBlockEntity, S> renderer, FumoBlockEntity entity, float partialTick,
            Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        S state = renderer.createRenderState();
        renderer.extractRenderState(entity, state, partialTick, cameraPosition, breakProgress);
        return new AppearanceFrame<>(renderer, state);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.appearance != null) {
            state.appearance.submit(poses, collector, camera);
            return;
        }
        poses.pushPose();
        if (state.yRotation != 0.0F) {
            poses.translate(0.5D, 0.0D, 0.5D);
            poses.mulPose(Axis.YP.rotationDegrees(state.yRotation));
            poses.translate(-0.5D, 0.0D, -0.5D);
        }
        state.model.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poses.popPose();
    }
}
