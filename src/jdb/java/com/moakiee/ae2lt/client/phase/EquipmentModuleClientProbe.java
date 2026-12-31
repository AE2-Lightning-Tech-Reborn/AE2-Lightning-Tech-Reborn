package com.moakiee.ae2lt.client.phase;

import java.nio.file.Files;
import java.util.List;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTabs;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.EquipmentTuningSubmodule;
import com.moakiee.ae2lt.celestweave.module.NightVisionSubmodule;
import com.moakiee.ae2lt.celestweave.state.ArmorPersistentData;
import com.moakiee.ae2lt.client.hub.DeviceHubKeyMappings;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhaseStorage;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class EquipmentModuleClientProbe {
    private static int ticks, stage, wait;
    private static volatile String failure;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) throws Exception {
        if (!Boolean.getBoolean("ae2lt.equipmentProbe") || stage < 0) return;
        var mc = Minecraft.getInstance();
        if (!mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("equipment-integration-client"))
            throw new IllegalStateException("Requires isolated test instance");
        if (stage == 0 && mc.screen instanceof BackupConfirmScreen confirmation) {
            for (var child : confirmation.children()) {
                if (child instanceof Button button && button.getMessage().equals(
                        Component.translatable("selectWorld.backupJoinSkipButton"))) {
                    button.onPress();
                    return;
                }
            }
            failure = "Cannot open copied QA world";
        }
        if (failure != null || ++ticks > 1200) {
            finish(mc, failure == null ? "Timeout at " + stage + " " + mc.screen : failure);
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null || wait-- > 0) return;
        var screen = mc.screen instanceof PhaseScreen open ? open : null;
        if (stage % 8 == 0 && mc.screen != null || stage % 8 > 1 && screen == null) return;
        boolean helmet = stage < 8;
        var gear = helmet ? Gear.HEAD : Gear.LEGS;
        switch (stage % 8) {
            case 0 -> {
                CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(), true, mc.level.registryAccess());
                var items = AE2LightningTech.MAIN_TAB.get().getDisplayItems();
                for (var module : List.of(ModItems.MODULE_COMPENSATION, ModItems.RAILGUN_MODULE_CHARGE,
                        ModItems.RAILGUN_MODULE_ACCELERATION, ModItems.RAILGUN_MODULE_RANGE)) {
                    if (items.stream().noneMatch(stack -> stack.is(module.get()))) {
                        finish(mc, "Missing from equipment tab " + module.getId());
                        return;
                    }
                }
                var server = mc.getSingleplayerServer();
                var uuid = mc.player.getUUID();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    player.getInventory().clearContent();
                    PhaseStorage.get(player).own(player).profile(player).current.remove(gear);
                    var stack = gear.item().getDefaultInstance();
                    ArmorPersistentData.setStructuralCore(stack, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
                    for (var module : List.of(ModItems.ENERGY_MODULE_T3.toStack(),
                            helmet ? ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.toStack() : ModItems.RAILGUN_MODULE_ACCELERATION.toStack(),
                            helmet ? ModItems.CELESTWEAVE_SUBMODULE_WATER_BREATHING.toStack() : ModItems.RAILGUN_MODULE_RANGE.toStack())) {
                        if (!CelestweaveArmorState.installOneModule(stack, player.registryAccess(), module))
                            failure = "Installation failed for " + module;
                    }
                    ArmorEnergyBuffer.write(stack, player.registryAccess(), 1_000_000_000L);
                    player.setItemSlot(helmet ? EquipmentSlot.HEAD : EquipmentSlot.LEGS, stack);
                });
            }
            case 1 -> {
                AE2LTClientConfig.rememberEquipmentPage(gear, Page.MODULES);
                KeyMapping.click(DeviceHubKeyMappings.OPEN_CONFIG.getKey());
            }
            case 2 -> {
                GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 32, 32);
                hit(screen, helmet ? "module:HEAD:@night_vision" : "module:LEGS:@acceleration");
            }
            case 3 -> hit(screen, helmet ? "module:HEAD:@water_breathing" : "module:LEGS:@range");
            case 4 -> hit(screen, helmet ? "check:HEAD:@night_vision/night_vision" : "next:LEGS:@acceleration/walk_speed_multiplier");
            case 5 -> {
                Screenshot.grab(mc.gameDirectory, helmet ? "helmet.png" : "leggings.png", mc.getMainRenderTarget(), ignored -> {});
                for (int i = 0; i < 4; i++) screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
                var server = mc.getSingleplayerServer();
                var uuid = mc.player.getUUID();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var stack = gear.find(player);
                    var functions = CelestweaveArmorState.collectSubmodules(stack, player.registryAccess());
                    if (helmet && NightVisionSubmodule.grantsNightVision(stack))
                        failure = "Night vision still on " + functions.getFirst().getConfigs(stack);
                    if (!helmet && EquipmentTuningSubmodule.SPEED
                            .multiplier(stack, "walk_speed_multiplier") != 1.5)
                        failure = "Walking speed did not change " + functions.getFirst().getConfigs(stack);
                });
            }
            case 6 -> {
                if (helmet && screen.height < 308)
                    Screenshot.grab(mc.gameDirectory, "life-support.png", mc.getMainRenderTarget(), ignored -> {});
                if (helmet && screen.hit("check:HEAD:@water_breathing/temperature") != ModList.get().isLoaded("ad_astra")) {
                    finish(mc, "Temperature control did not match Ad Astra availability");
                    return;
                }
            }
            case 7 -> {
                screen.onClose();
                if (!helmet) {
                    finish(mc, "PASS");
                    return;
                }
            }
        }
        stage++;
        wait = 15;
    }

    private static void hit(PhaseScreen screen, String target) {
        if (!screen.hit(target)) failure = "Missing control " + target;
    }

    private static void finish(Minecraft mc, String message) throws Exception {
        Files.writeString(mc.gameDirectory.toPath().resolve("equipment-integration-probe.txt"), message);
        stage = -1;
        mc.stop();
    }
}
