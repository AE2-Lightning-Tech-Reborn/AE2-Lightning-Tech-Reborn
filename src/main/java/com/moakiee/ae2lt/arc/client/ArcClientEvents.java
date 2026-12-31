package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket;
import com.moakiee.ae2lt.arc.network.ArcClientPacketBridge;
import com.moakiee.ae2lt.network.NetworkInit;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;
import java.util.Objects;

/**
 * Client-only event hooks for World Arc Processing on Forge 1.20.1.
 */
@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ArcClientEvents {
    private static final DustParticleOptions ION_PARTICLE = new DustParticleOptions(new Vector3f(0.22F, 0.74F, 0.97F), 0.55F);
    private static final DustParticleOptions CATALYST_PARTICLE = new DustParticleOptions(new Vector3f(0.96F, 0.62F, 0.04F), 0.75F);
    private static final DustParticleOptions FORM_SPARK_PARTICLE = new DustParticleOptions(new Vector3f(0.42F, 0.88F, 1.00F), 0.85F);

    private static @Nullable BlockPos lastQueriedPos;
    private static @Nullable ResourceKey<Level> lastDimension;
    private static long lastQueryGameTime = -100L;

    private ArcClientEvents() {
    }

    @Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        private ModBus() {
        }

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            ArcClientPacketBridge.registerClientHandlers(
                    pkt -> {
                        Minecraft mc = Minecraft.getInstance();
                        long gt = mc.level != null ? mc.level.getGameTime() : 0L;
                        double smoothTime = gt + mc.getFrameTime();
                        ArcClientState.updateVisuals(pkt, gt, smoothTime);
                        if (mc.level != null && pkt.formedCells() != null && !pkt.formedCells().isEmpty()) {
                            spawnFormationSparks(mc.level, pkt.formedCells());
                        }
                    },
                    pkt -> {
                        Minecraft mc = Minecraft.getInstance();
                        long gt = mc.level != null ? mc.level.getGameTime() : 0L;
                        ArcClientState.updateAnalyzerSnapshot(pkt, gt);
                    }
            );
        }

        @SubscribeEvent
        public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
            event.registerAbove(
                    VanillaGuiOverlay.CROSSHAIR.id(),
                    "arc_analyzer_hud",
                    ArcAnalyzerHudOverlay.INSTANCE
            );
        }
    }

    private static void spawnFormationSparks(Level level, List<BlockPos> positions) {
        int cap = Math.min(positions.size(), 16);
        var rng = level.random;
        for (int i = 0; i < cap; i++) {
            BlockPos pos = positions.get(i);
            double cx = pos.getX() + 0.5D;
            double cy = pos.getY() + 0.5D;
            double cz = pos.getZ() + 0.5D;
            for (int k = 0; k < 5; k++) {
                double dx = (rng.nextDouble() - 0.5D) * 2.0D;
                double dy = (rng.nextDouble() - 0.35D) * 1.8D;
                double dz = (rng.nextDouble() - 0.5D) * 2.0D;
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len < 1.0E-3D) continue;
                double speed = 0.07D + rng.nextDouble() * 0.08D;
                level.addParticle(ParticleTypes.END_ROD,
                        cx + dx / len * 0.48D,
                        cy + dy / len * 0.48D,
                        cz + dz / len * 0.48D,
                        dx / len * speed,
                        dy / len * speed + 0.02D,
                        dz / len * speed);
            }
            for (int k = 0; k < 7; k++) {
                double ox = (rng.nextDouble() - 0.5D) * 1.25D;
                double oy = (rng.nextDouble() - 0.5D) * 1.25D;
                double oz = (rng.nextDouble() - 0.5D) * 1.25D;
                level.addParticle(FORM_SPARK_PARTICLE,
                        cx + ox, cy + oy, cz + oz,
                        ox * 0.05D, 0.025D + rng.nextDouble() * 0.03D, oz * 0.05D);
            }
        }
    }

    @SubscribeEvent
    public static void onRecipesUpdated(net.minecraftforge.client.event.RecipesUpdatedEvent event) {
        ArcClientState.clear();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex.disconnect();
        ArcClientState.clear();
        lastQueriedPos = null;
        lastDimension = null;
        lastQueryGameTime = -100L;
    }

    @SubscribeEvent
    public static void onClientTickPost(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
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

        if (isHoldingAnalyzer(mc.player)) {
            BlockPos looked = null;
            HitResult hit = mc.hitResult;
            if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK) {
                looked = bhr.getBlockPos();
            }
            if (!Objects.equals(looked, lastQueriedPos) || Math.abs(gameTime - lastQueryGameTime) >= 10L) {
                lastQueriedPos = looked;
                lastQueryGameTime = gameTime;
                NetworkInit.sendToServer(new ArcAnalyzerQueryPacket(looked));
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
