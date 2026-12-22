package com.moakiee.ae2lt.client.hub;

import com.moakiee.ae2lt.client.Ae2ltKeyCategory;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.ArmorWearer;
import com.moakiee.ae2lt.client.phase.PhaseEntry;
import com.moakiee.ae2lt.client.phase.PhaseKeys;
import com.moakiee.ae2lt.network.DashPacket;
import com.moakiee.ae2lt.network.hub.OpenEntityDeviceHubPacket;
import com.moakiee.ae2lt.registry.ModItems;

@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class DeviceHubKeyMappings {
    private static final KeyMapping.Category CATEGORY = Ae2ltKeyCategory.INSTANCE;

    public static final KeyMapping DASH = new KeyMapping(
            "key.ae2lt.dash",
            InputConstants.KEY_V,
            CATEGORY);

    public static final KeyMapping OPEN_CONFIG = new KeyMapping(
            "key.ae2lt.open_config",
            InputConstants.KEY_G,
            CATEGORY);

    private DeviceHubKeyMappings() {
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(DASH);
        event.register(OPEN_CONFIG);
    }

    @EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
    public static final class RuntimeHandler {
        private RuntimeHandler() {
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onClientTick(ClientTickEvent.Post event) {
            var minecraft = Minecraft.getInstance();
            if (minecraft.player == null || minecraft.gui.screen() != null) {
                return;
            }

            while (DASH.consumeClick()) {
                ClientPacketDistributor.sendToServer(new DashPacket());
            }

            while (OPEN_CONFIG.consumeClick()) {
                var player = minecraft.player;
                if (!player.getMainHandItem().is(ModItems.TIANGONG) && !player.getOffhandItem().is(ModItems.TIANGONG)
                        && minecraft.hitResult instanceof EntityHitResult hit
                        && hit.getEntity() instanceof LivingEntity wearer
                        && ArmorWearer.isOwnedBy(wearer, player) && PhaseEntry.equipped(wearer)) {
                    if (useEquipmentKey(minecraft)) ClientPacketDistributor.sendToServer(new OpenEntityDeviceHubPacket(wearer.getId()));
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
                if (minecraft.hasShiftDown()) return false;
                binding.consumeClick();
                break;
            }
            return true;
        }
    }
}
