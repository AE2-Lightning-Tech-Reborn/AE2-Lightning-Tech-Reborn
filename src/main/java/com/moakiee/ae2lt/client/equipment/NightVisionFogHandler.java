package com.moakiee.ae2lt.client.equipment;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;

@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class NightVisionFogHandler {
    private static final float CLEAR_FOG_START = 1_000_000.0F;
    private static final float CLEAR_FOG_END = 1_000_001.0F;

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
        var fogData = event.getFogData();
        fogData.environmentalStart = CLEAR_FOG_START;
        fogData.environmentalEnd = CLEAR_FOG_END;
        fogData.renderDistanceStart = CLEAR_FOG_START;
        fogData.renderDistanceEnd = CLEAR_FOG_END;
        fogData.skyEnd = CLEAR_FOG_END;
        fogData.cloudEnd = CLEAR_FOG_END;
    }
}
