package com.moakiee.ae2lt.client.equipment;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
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
        if (event.getCamera().getEntity() != Minecraft.getInstance().player || !isActive()) {
            return;
        }
        event.setNearPlaneDistance(1_000_000.0F);
        event.setFarPlaneDistance(1_000_001.0F);
        event.setCanceled(true);
    }
}
