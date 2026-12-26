package com.moakiee.ae2lt.client.render;

import appeng.client.render.AERenderTypes;
import com.moakiee.ae2lt.logic.management.DeviceLocation;
import com.moakiee.ae2lt.client.gui.NetworkManagementScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** EAE-style temporary world outline, using AE2's own overlay render type. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class NetworkDeviceHighlight {
    private static DeviceLocation target;
    private static long expires;
    private static final java.util.Map<net.minecraft.world.level.block.entity.BlockEntity,AABB> VACUUMS =
            new java.util.WeakHashMap<>();

    public static void vacuum(net.minecraft.world.level.block.entity.BlockEntity owner,
                              com.moakiee.ae2lt.logic.VacuumArea area) {
        if (area == null) VACUUMS.remove(owner);
        else VACUUMS.put(owner,area.bounds(owner.getBlockPos()));
    }

    public static boolean locate(DeviceLocation location) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        boolean sameDimension = mc.level.dimension().identifier().toString().equals(location.dimension());
        String address = NetworkManagementScreen.address(location);
        var hover = new HoverEvent.ShowText(
                Component.translatable("ae2lt.management.copy_help").append("\n").append(address));
        var copy = new ClickEvent.CopyToClipboard( address);
        var coordinates = Component.literal("[" + location.pos().toShortString() + "]").withStyle(style ->
                style.withColor(ChatFormatting.GREEN).withClickEvent(copy).withHoverEvent(hover));
        var dimension = Component.literal(location.dimension()).withStyle(style ->
                style.withColor(ChatFormatting.AQUA).withClickEvent(copy).withHoverEvent(hover));
        var distance = sameDimension
                ? Component.translatable("ae2lt.management.location_distance", (int) Math.sqrt(mc.player.blockPosition().distSqr(location.pos())))
                : Component.translatable("ae2lt.management.location_other_dimension");
        mc.player.sendSystemMessage(Component.translatable("ae2lt.management.location_message", coordinates, dimension, distance));
        target = null;
        if (!sameDimension) return false;
        target = location;
        expires = net.minecraft.util.Util.getMillis() + 15_000;
        return true;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { target = null; VACUUMS.clear(); }
    @SubscribeEvent public static void render(SubmitCustomGeometryEvent event) {
        if (target == null && VACUUMS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        long now = net.minecraft.util.Util.getMillis();
        if (mc.level == null) return;
        if (!VACUUMS.isEmpty()) {
            var it = VACUUMS.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                var owner = entry.getKey();
                if (owner.isRemoved() || owner.getLevel() != mc.level) { it.remove(); continue; }
                var eye = event.getLevelRenderState().cameraRenderState.pos;
                if (owner.getBlockPos().distToCenterSqr(eye) < 96*96 || entry.getValue().distanceToSqr(eye) < 96*96)
                    outline(event,entry.getValue(),.15f,.92f,1f,.95f);
            }
        }
        if (target == null) return;
        if (expires < now || !mc.level.dimension().identifier().toString().equals(target.dimension())) {
            target = null; return;
        }
        float pulse = (now / 400 & 1) == 0 ? .4f : 1f;
        AABB box = new AABB(target.pos()).inflate(.005);
        if (target.face() >= 0) {
            double x = target.pos().getX(), y = target.pos().getY(), z = target.pos().getZ();
            box = switch (net.minecraft.core.Direction.values()[target.face()]) {
                case DOWN -> new AABB(x + .125, y - .005, z + .125, x + .875, y + .13, z + .875);
                case UP -> new AABB(x + .125, y + .87, z + .125, x + .875, y + 1.005, z + .875);
                case NORTH -> new AABB(x + .125, y + .125, z - .005, x + .875, y + .875, z + .13);
                case SOUTH -> new AABB(x + .125, y + .125, z + .87, x + .875, y + .875, z + 1.005);
                case WEST -> new AABB(x - .005, y + .125, z + .125, x + .13, y + .875, z + .875);
                case EAST -> new AABB(x + .87, y + .125, z + .125, x + 1.005, y + .875, z + .875);
            };
        }
        outline(event, box, 1f, .35f, .15f, pulse);
    }

    private static void outline(SubmitCustomGeometryEvent event, AABB box, float red, float green, float blue, float pulse) {
        var pose = event.getPoseStack();
        var camera = event.getLevelRenderState().cameraRenderState.pos;
        var shape = net.minecraft.world.phys.shapes.Shapes.create(box);
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        var collector = event.getSubmitNodeCollector();
        for (boolean occluded : new boolean[]{true, false}) {
            int color = net.minecraft.util.ARGB.colorFromFloat(pulse * (occluded ? .8f : 1f), red, green, blue);
            collector.submitCustomGeometry(pose, occluded ? AERenderTypes.AREA_OVERLAY_LINE_OCCLUDED : AERenderTypes.AREA_OVERLAY_LINE,
                    (transform, out) -> shape.forAllEdges((x0, y0, z0, x1, y1, z1) -> {
                        var normal = new org.joml.Vector3f((float)(x1-x0), (float)(y1-y0), (float)(z1-z0)).normalize();
                        out.addVertex(transform, (float)x0, (float)y0, (float)z0).setColor(color).setNormal(transform, normal).setLineWidth(2f);
                        out.addVertex(transform, (float)x1, (float)y1, (float)z1).setColor(color).setNormal(transform, normal).setLineWidth(2f);
                    }));
        }
        pose.popPose();
    }
}
