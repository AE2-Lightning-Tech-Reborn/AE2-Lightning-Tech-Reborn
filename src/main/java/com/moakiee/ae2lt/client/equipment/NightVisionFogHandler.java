package com.moakiee.ae2lt.client.equipment;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;

@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class NightVisionFogHandler {
    private NightVisionFogHandler() {
    }

    public static boolean isActive() {
        var player = Minecraft.getInstance().player;
        if (player == null || player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.DARKNESS)) {
            return false;
        }
        // Phase lock can replace the actual helmet with a projection on the client.
        return CelestweaveArmorState.isClientFogRemovalActive();
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getCamera().entity() != Minecraft.getInstance().player || !isActive()) {
            return;
        }
        FogData fog = event.getFogData();
        fog.environmentalStart = 1_000_000.0F;
        fog.environmentalEnd = 1_000_001.0F;
        fog.renderDistanceStart = 1_000_000.0F;
        fog.renderDistanceEnd = 1_000_001.0F;
        fog.skyEnd = 1_000_001.0F;
        fog.cloudEnd = 1_000_001.0F;
    }
}
