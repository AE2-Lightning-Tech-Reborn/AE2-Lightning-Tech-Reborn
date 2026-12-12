package com.moakiee.ae2lt.mixin.client;

import com.moakiee.ae2lt.item.FumoBlockItem;
import com.moakiee.ae2lt.registry.ModAttachmentTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LightningBoltRenderer;
import net.minecraft.client.renderer.entity.state.LightningBoltRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightningBoltRenderer.class)
public abstract class LightningBoltRendererMixin {
    @Unique
    private static final ContextKey<Boolean> AE2LT_PIGMEE_LIGHTNING =
            new ContextKey<>(Identifier.parse("ae2lt:pigmee_lightning"));

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LightningBolt;Lnet/minecraft/client/renderer/entity/state/LightningBoltRenderState;F)V",
            at = @At("TAIL"))
    private void ae2lt$checkPigmee(LightningBolt bolt, LightningBoltRenderState state,
            float partialTick, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        state.setRenderData(AE2LT_PIGMEE_LIGHTNING, player != null
                && Boolean.TRUE.equals(bolt.getExistingDataOrNull(ModAttachmentTypes.NATURAL_LIGHTNING))
                && FumoBlockItem.isWearingPigmee(player));
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "lambda$submit$0", at = @At("HEAD"),
            argsOnly = true, ordinal = 0)
    private static VertexConsumer ae2lt$tintNaturalLightning(VertexConsumer original, LightningBoltRenderState state,
            float[] xOffsets, float xOffset, float[] zOffsets, float zOffset, PoseStack.Pose pose, VertexConsumer consumer) {
        if (!Boolean.TRUE.equals(state.getRenderData(AE2LT_PIGMEE_LIGHTNING))) return original;
        // Vanilla now sets the colour on each vertex inside quad, rather than accepting RGB arguments.
        return new net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper(original) {
            @Override public VertexConsumer setColor(float red, float green, float blue, float alpha) {
                parent.setColor(1.0F, 186 / 255.0F, 211 / 255.0F, alpha);
                return this;
            }
        };
    }
}
