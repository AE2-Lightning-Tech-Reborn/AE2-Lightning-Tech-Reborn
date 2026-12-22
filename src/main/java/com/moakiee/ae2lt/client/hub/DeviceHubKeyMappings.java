package com.moakiee.ae2lt.client.hub;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.ArmorWearer;
import com.moakiee.ae2lt.client.phase.PhaseEntry;
import com.moakiee.ae2lt.client.phase.PhaseKeys;
import com.moakiee.ae2lt.network.DashPacket;
import com.moakiee.ae2lt.network.NetworkInit;
import com.moakiee.ae2lt.network.hub.OpenEntityDeviceHubPacket;
import com.moakiee.ae2lt.registry.ModItems;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DeviceHubKeyMappings {
    private static final String CATEGORY = "key.categories.ae2lt";

    public static final KeyMapping DASH = new KeyMapping(
            "key.ae2lt.dash",
            GLFW.GLFW_KEY_V,
            CATEGORY);

    public static final KeyMapping OPEN_CONFIG = new KeyMapping(
            "key.ae2lt.open_config",
            GLFW.GLFW_KEY_G,
            CATEGORY);

    private DeviceHubKeyMappings() {
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(DASH);
        event.register(OPEN_CONFIG);
    }

    @Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class DeviceHubRuntimeHandler {
        private DeviceHubRuntimeHandler() {
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            var minecraft = Minecraft.getInstance();
            if (minecraft.player == null || minecraft.screen != null) {
                return;
            }

            while (DASH.consumeClick()) {
                NetworkInit.sendToServer(new DashPacket());
            }

            while (OPEN_CONFIG.consumeClick()) {
                var player = minecraft.player;
                if (!player.getMainHandItem().is(ModItems.TIANGONG.get()) && !player.getOffhandItem().is(ModItems.TIANGONG.get())
                        && minecraft.hitResult instanceof EntityHitResult hit
                        && hit.getEntity() instanceof LivingEntity wearer
                        && ArmorWearer.isOwnedBy(wearer, player) && PhaseEntry.equipped(wearer)) {
                    if (useEquipmentKey(minecraft)) NetworkInit.sendToServer(new OpenEntityDeviceHubPacket(wearer.getId()));
                } else if (PhaseEntry.equipped(player) && useEquipmentKey(minecraft)) {
                    PhaseKeys.open();
                }
            }
        }

        private static boolean useEquipmentKey(Minecraft minecraft) {
            if (!OPEN_CONFIG.isDefault()) return true;
            for (var binding : minecraft.options.keyMappings) {
                if (!binding.getName().equals("key.curios.open.desc") || !binding.isDefault()
                        || !OPEN_CONFIG.getKey().equals(binding.getKey())) continue;
                if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) return false;
                binding.consumeClick();
                break;
            }
            return true;
        }
    }
}
