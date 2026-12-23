package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket;
import com.moakiee.ae2lt.arc.network.ArcClientPacketBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;
import java.util.Objects;

/**
 * Client-only event hooks for World Arc Processing (packets, HUD layer, particles, analyzer polling).
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class ArcClientEvents {
    private static final DustParticleOptions ION_PARTICLE = new DustParticleOptions(new Vector3f(0.22F, 0.74F, 0.97F), 0.55F);
    private static final DustParticleOptions CATALYST_PARTICLE = new DustParticleOptions(new Vector3f(0.96F, 0.62F, 0.04F), 0.75F);

    private static @Nullable BlockPos lastQueriedPos;
    private static @Nullable ResourceKey<Level> lastDimension;
    private static long lastQueryGameTime = -100L;

    private ArcClientEvents() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ArcClientPacketBridge.registerClientHandlers(
                pkt -> {
                    Minecraft mc = Minecraft.getInstance();
                    long gt = mc.level != null ? mc.level.getGameTime() : 0L;
                    ArcClientState.updateVisuals(pkt, gt);
                },
                pkt -> {
                    Minecraft mc = Minecraft.getInstance();
                    long gt = mc.level != null ? mc.level.getGameTime() : 0L;
                    ArcClientState.updateAnalyzerSnapshot(pkt, gt);
                }
        );
    }

    @SubscribeEvent
    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(
                VanillaGuiLayers.CROSSHAIR,
                ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "arc_analyzer_hud"),
                ArcAnalyzerHudOverlay.INSTANCE
        );
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ArcClientState.clear();
        lastQueriedPos = null;
        lastDimension = null;
        lastQueryGameTime = -100L;
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) {
            return;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        if (!Objects.equals(dim, lastDimension)) {
            ArcClientState.clear();
            lastQueriedPos = null;
            lastQueryGameTime = -100L;
            lastDimension = dim;
        }
        long gameTime = mc.level.getGameTime();

        // Spawn quiet visual particles for ionization trails & T3 permanent catalysts
        if ((gameTime & 3L) == 0L) {
            List<BlockPos> ions = ArcClientState.getIonizedCells(gameTime);
            for (int i = 0, n = Math.min(ions.size(), 64); i < n; i++) {
                BlockPos p = ions.get(i);
                if (mc.level.random.nextInt(3) == 0) {
                    mc.level.addParticle(ION_PARTICLE,
                            p.getX() + 0.2 + mc.level.random.nextDouble() * 0.6,
                            p.getY() + 0.2 + mc.level.random.nextDouble() * 0.6,
                            p.getZ() + 0.2 + mc.level.random.nextDouble() * 0.6,
                            0.0, 0.01, 0.0);
                }
            }
            List<BlockPos> cats = ArcClientState.getCatalystCells(gameTime);
            for (int i = 0, n = Math.min(cats.size(), 32); i < n; i++) {
                BlockPos p = cats.get(i);
                mc.level.addParticle(CATALYST_PARTICLE,
                        p.getX() + 0.15 + mc.level.random.nextDouble() * 0.7,
                        p.getY() + 0.15 + mc.level.random.nextDouble() * 0.7,
                        p.getZ() + 0.15 + mc.level.random.nextDouble() * 0.7,
                        0.0, 0.015, 0.0);
            }
        }

        // On-demand crosshair query ONLY when player holds Arc Analyzer
        if (isHoldingAnalyzer(mc.player)) {
            BlockPos looked = null;
            HitResult hit = mc.hitResult;
            if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK) {
                looked = bhr.getBlockPos();
            }
            if (!Objects.equals(looked, lastQueriedPos) || Math.abs(gameTime - lastQueryGameTime) >= 10L) {
                lastQueriedPos = looked;
                lastQueryGameTime = gameTime;
                PacketDistributor.sendToServer(new ArcAnalyzerQueryPacket(looked));
            }
        } else {
            lastQueriedPos = null;
        }
    }

    public static boolean isHoldingAnalyzer(Player player) {
        return player.getMainHandItem().is(ArcRegistration.ARC_ANALYZER.get())
                || player.getOffhandItem().is(ArcRegistration.ARC_ANALYZER.get());
    }
}
