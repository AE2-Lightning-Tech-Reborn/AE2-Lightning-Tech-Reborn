package com.moakiee.ae2lt.client.multiblock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Shared through-wall pulsing outline renderer for multiblock scan diagnostics. */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class MultiblockIssueHighlighter {
    public static final long DEFAULT_DURATION_MS = 12_000L;

    private static ClientLevel issueLevel;
    private static List<IssueBox> issueBoxes = List.of();
    private static long issueExpires;

    public record IssueBox(BlockPos pos, boolean missing) {
        public IssueBox {
            pos = pos.immutable();
        }
    }

    private MultiblockIssueHighlighter() {
    }

    public static void highlightFromPacket(List<com.moakiee.ae2lt.network.MultiblockIssueHighlightPacket.Entry> entries) {
        if (entries == null || entries.isEmpty()) {
            clear();
            return;
        }
        var boxes = new ArrayList<IssueBox>(entries.size());
        for (var entry : entries) {
            boxes.add(new IssueBox(entry.pos(), entry.missing()));
        }
        highlight(boxes);
    }

    public static void highlight(List<IssueBox> boxes) {
        highlight(boxes, DEFAULT_DURATION_MS);
    }

    public static void highlight(List<IssueBox> boxes, long durationMs) {
        var client = Minecraft.getInstance();
        if (client.level == null || boxes == null || boxes.isEmpty() || durationMs <= 0L) {
            clear();
            return;
        }
        var seen = new HashSet<BlockPos>();
        var deduped = new ArrayList<IssueBox>(boxes.size());
        for (var box : boxes) {
            if (box != null && seen.add(box.pos())) {
                deduped.add(box);
            }
        }
        if (deduped.isEmpty()) {
            clear();
            return;
        }
        issueLevel = client.level;
        issueBoxes = List.copyOf(deduped);
        issueExpires = Util.getMillis() + durationMs;
    }

    public static void clear() {
        issueLevel = null;
        issueBoxes = List.of();
        issueExpires = 0L;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private record Frame(List<IssueBox> boxes, float pulse) {}
    private static final net.minecraft.util.context.ContextKey<Frame> ISSUES =
            new net.minecraft.util.context.ContextKey<>(net.minecraft.resources.Identifier.fromNamespaceAndPath(
                    AE2LightningTech.MODID, "multiblock_issues"));

    @SubscribeEvent
    public static void extract(net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent event) {
        long now = Util.getMillis();
        if (issueLevel != event.getLevel() || now >= issueExpires) { clear(); return; }
        if (issueBoxes.isEmpty()) return;
        float pulse = .55F + .35F * (float) Math.sin(now / 180.0);
        event.getRenderState().setRenderData(ISSUES, new Frame(issueBoxes, pulse));
    }

    @SubscribeEvent
    public static void submit(net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(ISSUES);
        if (frame == null) return;
        var camera = event.getLevelRenderState().cameraRenderState.pos;
        var pose = event.getPoseStack();
        for (var item : frame.boxes) {
            pose.pushPose();
            pose.translate(item.pos().getX() - camera.x, item.pos().getY() - camera.y, item.pos().getZ() - camera.z);
            var shape = net.minecraft.world.phys.shapes.Shapes.create(new AABB(0, 0, 0, 1, 1, 1).inflate(.005));
            for (boolean occluded : new boolean[]{true, false}) {
                int color = net.minecraft.util.ARGB.colorFromFloat(frame.pulse * (occluded ? .75F : 1F),
                        1F, item.missing() ? .72F : .2F, item.missing() ? .15F : .2F);
                event.getSubmitNodeCollector().submitCustomGeometry(pose,
                        occluded ? appeng.client.render.AERenderTypes.AREA_OVERLAY_LINE_OCCLUDED
                                : appeng.client.render.AERenderTypes.AREA_OVERLAY_LINE,
                        (transform, out) -> shape.forAllEdges((x0, y0, z0, x1, y1, z1) -> {
                            var normal = new org.joml.Vector3f((float)(x1-x0), (float)(y1-y0), (float)(z1-z0)).normalize();
                            out.addVertex(transform, (float)x0, (float)y0, (float)z0).setColor(color).setNormal(transform, normal).setLineWidth(2F);
                            out.addVertex(transform, (float)x1, (float)y1, (float)z1).setColor(color).setNormal(transform, normal).setLineWidth(2F);
                        }));
            }
            pose.popPose();
        }
    }
}
