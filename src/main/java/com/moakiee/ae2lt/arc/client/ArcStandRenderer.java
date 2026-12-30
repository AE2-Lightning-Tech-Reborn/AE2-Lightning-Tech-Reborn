package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;

public final class ArcStandRenderer implements BlockEntityRenderer<ArcStandBlockEntity> {
    private final ItemRenderer renderer;

    public ArcStandRenderer(BlockEntityRendererProvider.Context context) {
        renderer = context.getItemRenderer();
    }

    @Override
    public void render(ArcStandBlockEntity stand, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var stack = stand.getStackInSlot(0);
        if (stack.isEmpty() || stand.getLevel() == null) return;
        float time = (stand.getLevel().getGameTime() % 3600) + partial;
        pose.pushPose();
        pose.translate(0.5, 0.72 + Math.sin(time / 10) * 0.025, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time * 2));
        pose.scale(0.8F, 0.8F, 0.8F);
        renderer.renderStatic(stack, ItemDisplayContext.GROUND, light, overlay, pose, buffers, stand.getLevel(), 0);
        pose.popPose();
    }
}
