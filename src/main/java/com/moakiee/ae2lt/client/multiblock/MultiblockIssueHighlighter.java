package com.moakiee.ae2lt.client.multiblock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import appeng.client.render.overlay.OverlayRenderType;
import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;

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

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (issueBoxes.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        var client = Minecraft.getInstance();
        long now = Util.getMillis();
        if (client.level == null || client.level != issueLevel || now > issueExpires) {
            clear();
            return;
        }
        float pulse = (now / 350 & 1) == 0 ? 0.45f : 1.0f;
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        pose.pushPose();
        try {
            // Forge supplies the world view matrix here. Subtract the camera before converting to floats.
            var occluded = buffers.getBuffer(OverlayRenderType.getBlockHilightLine());
            for (var item : issueBoxes) {
                var box = new AABB(item.pos()).move(-camera.x, -camera.y, -camera.z).inflate(0.005);
                if (item.missing()) {
                    LevelRenderer.renderLineBox(pose, occluded, box, 1.0f, 0.72f, 0.15f, pulse * 0.75f);
                } else {
                    LevelRenderer.renderLineBox(pose, occluded, box, 1.0f, 0.2f, 0.2f, pulse * 0.75f);
                }
            }
            buffers.endBatch(OverlayRenderType.getBlockHilightLine());
            var direct = buffers.getBuffer(net.minecraft.client.renderer.RenderType.lines());
            for (var item : issueBoxes) {
                var box = new AABB(item.pos()).move(-camera.x, -camera.y, -camera.z).inflate(0.005);
                if (item.missing()) {
                    LevelRenderer.renderLineBox(pose, direct, box, 1.0f, 0.72f, 0.15f, pulse);
                } else {
                    LevelRenderer.renderLineBox(pose, direct, box, 1.0f, 0.2f, 0.2f, pulse);
                }
            }
            buffers.endBatch(net.minecraft.client.renderer.RenderType.lines());
        } finally {
            pose.popPose();
        }
    }
}
