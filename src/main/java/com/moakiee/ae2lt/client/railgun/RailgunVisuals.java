package com.moakiee.ae2lt.client.railgun;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;

/** Model-space muzzle anchors for charge effects and shots in both camera perspectives. */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class RailgunVisuals {
    // ItemRenderer centers the 16px model at (8, 8, 8) after applying its display transform.
    private static final Vector3f MUZZLE = new Vector3f(8.0F, 10.5F, -10.0F)
            .div(16.0F).sub(0.5F, 0.5F, 0.5F);
    private static final Matrix4f RIGHT_GRIP = firstPersonGrip(HumanoidArm.RIGHT);
    private static final Matrix4f LEFT_GRIP = firstPersonGrip(HumanoidArm.LEFT);
    private static double worldFov = 70.0D;
    private static double handFov = 70.0D;

    private RailgunVisuals() {}

    private static Matrix4f firstPersonGrip(HumanoidArm arm) {
        PoseStack stack = new PoseStack();
        RailgunClientExtensions.applyGrip(stack, arm, 0.0F);
        return new Matrix4f(stack.last().pose()).scale(0.72F);
    }

    // The world pass uses the configured FOV. Hands are drawn afterwards with
    // their own projection (normally 70 degrees), so retain the last hand FOV.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(ViewportEvent.ComputeFov event) {
        double fov = event.getFOV();
        if (!(fov > 0.0D && fov < 180.0D)) return;
        if (event.usedConfiguredFov()) worldFov = fov;
        else handFov = fov;
    }

    /** World-space muzzle position for the given player at the current frame. */
    public static Vec3 computeBarrelOrigin(Player player, float partialTick) {
        if (isLocalFirstPerson(player)) {
            return Minecraft.getInstance().gameRenderer.getMainCamera().position()
                    .add(firstPersonOffset(player, partialTick, false));
        }
        return computeThirdPersonBarrelOrigin(player, partialTick);
    }

    /** Charge rings follow the bore, even when the shot will converge on a nearby target. */
    public static Vec3 computeBarrelDirection(Player player, float partialTick) {
        if (isLocalFirstPerson(player)) {
            return firstPersonOffset(player, partialTick, true).normalize();
        }
        float yaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float pitch = thirdPersonArmPitch(player, partialTick) + Mth.HALF_PI;
        return Vec3.directionFromRotation(pitch * Mth.RAD_TO_DEG, yaw);
    }

    /** Current frame's partial tick from Minecraft's delta tracker. */
    public static float currentPartialTick() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
    }

    private static boolean isLocalFirstPerson(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player && mc.options.getCameraType().isFirstPerson();
    }

    private static Vec3 firstPersonOffset(Player player, float partialTick, boolean direction) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Matrix4f grip = holdingArm(player) == HumanoidArm.LEFT ? LEFT_GRIP : RIGHT_GRIP;
        Vector3f offset = direction ? grip.transformDirection(new Vector3f(0, 0, -1))
                : grip.transformPosition(new Vector3f(MUZZLE));
        if (player instanceof LocalPlayer lp) {
            // ItemInHandRenderer's pitch/yaw lag operates in hand space before projection.
            float pitch = lp.getViewXRot(partialTick) - Mth.lerp(partialTick, lp.xBobO, lp.xBob);
            float yaw = lp.getViewYRot(partialTick) - Mth.lerp(partialTick, lp.yBobO, lp.yBob);
            offset.rotateY(yaw * 0.1F * Mth.DEG_TO_RAD).rotateX(pitch * 0.1F * Mth.DEG_TO_RAD);
        }
        float scale = (float) (Math.tan(Math.toRadians(worldFov * 0.5D))
                / Math.tan(Math.toRadians(handFov * 0.5D)));
        return new Vec3(offset.mul(scale, scale, 1.0F).rotate(camera.rotation()));
    }

    private static float thirdPersonArmPitch(Player player, float partialTick) {
        float pitch = player.getFallFlyingTicks() > 4 ? -45.0F
                : Mth.lerp(partialTick, player.xRotO, player.getXRot());
        return RailgunClientExtensions.MAIN_ARM_X_ROT_BASE + pitch * Mth.DEG_TO_RAD;
    }

    /** Replays the player arm, vanilla hand-layer, item-display, and player-model transforms. */
    private static Vec3 computeThirdPersonBarrelOrigin(Player player, float partialTick) {
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float headYawRelativeToBody = Mth.wrapDegrees(headYaw - bodyYaw);
        HumanoidArm arm = holdingArm(player);
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        boolean slimArms = player instanceof AbstractClientPlayer clientPlayer
                && clientPlayer.getSkin().model() == PlayerModelType.SLIM;
        float armPivotX = -side * 5.0F / 16.0F + (slimArms ? side * 0.5F / 16.0F : 0.0F);
        float armPivotY = (player.isCrouching() ? 5.2F : 2.0F) / 16.0F;
        float armPitchRadians = thirdPersonArmPitch(player, partialTick);
        float armYawRadians = (float) Math.toRadians(headYawRelativeToBody);

        // ItemInHandLayer first attaches to the posed arm, then applies the
        // vanilla hand rotation/translation. ItemTransform applies its JSON
        // translation and scale before the model vertices are rendered.
        Matrix4f handTransform = new Matrix4f()
                .translate(armPivotX, armPivotY, 0.0F)
                .rotateZYX(0.0F, armYawRadians, armPitchRadians)
                .rotateX((float) Math.toRadians(-90.0D))
                .rotateY((float) Math.toRadians(180.0D))
                .translate(side / 16.0F, 0.125F, -0.625F)
                .translate(0.0F, 1.5F / 16.0F, -3.5F / 16.0F)
                .scale(0.6F);
        Vector3f muzzle = handTransform.transformPosition(new Vector3f(MUZZLE));

        // LivingEntityRenderer's model root is translated by -1.501, flipped,
        // rotated by 180° - bodyYaw, and PlayerRenderer scales its model by 0.9375.
        muzzle.add(0.0F, -1.501F, 0.0F)
                .mul(0.9375F)
                .mul(-1.0F, -1.0F, 1.0F)
                .rotate(new Quaternionf().rotationY((float) Math.toRadians(180.0F - bodyYaw)))
                .mul(player.getScale());

        // PlayerRenderer also offsets the entire crouching model before the model scale.
        double renderOffsetY = player.isCrouching() ? -2.0D / 16.0D * player.getScale() : 0.0D;
        return player.getPosition(partialTick).add(muzzle.x(), muzzle.y() + renderOffsetY, muzzle.z());
    }

    private static HumanoidArm holdingArm(Player player) {
        if (ElectromagneticRailgunItem.active(player.getMainHandItem())) {
            return player.getMainArm();
        }
        if (ElectromagneticRailgunItem.active(player.getOffhandItem())) {
            return player.getMainArm().getOpposite();
        }
        return player.getUsedItemHand() == InteractionHand.OFF_HAND
                ? player.getMainArm().getOpposite()
                : player.getMainArm();
    }
}
