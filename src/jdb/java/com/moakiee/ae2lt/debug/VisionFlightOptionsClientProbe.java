package com.moakiee.ae2lt.debug;

import java.nio.file.Files;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.PhaseFlightPlayerState;
import com.moakiee.ae2lt.celestweave.PhaseWingFlight;
import com.moakiee.ae2lt.celestweave.module.FlightSubmodule;
import com.moakiee.ae2lt.celestweave.module.NightVisionSubmodule;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.module.PhaseLockSubmodule;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.celestweave.phase.PhaseLockService;
import com.moakiee.ae2lt.item.PhaseLockProjectionItem;
import com.moakiee.ae2lt.ui.DeviceHubUi;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.ByteTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IPlayerExtension;

/** Opt-in input, packet and fog renderer checks in an isolated integrated-server world. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class VisionFlightOptionsClientProbe {
    private static int phase, ticks, jumpTicks;
    private static boolean done;
    private static volatile boolean pending;
    private static volatile Throwable failure;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.visionFlightOptionsProbe") || done) return;
        var mc = Minecraft.getInstance();
        try {
            require(++ticks < 2000, "timed out in phase " + phase);
            if (failure != null) throw new AssertionError(failure);
            if (mc.player == null || mc.getSingleplayerServer() == null || pending) return;
            if (ticks % 100 == 0) {
                System.out.println("VISION_FLIGHT_OPTIONS_PROGRESS phase=" + phase + " ticks=" + ticks
                        + " fog=" + CelestweaveArmorState.isClientFogRemovalActive()
                        + " flight=" + CelestweaveArmorState.isAnyClientFlightControlActive()
                        + " ground=" + mc.player.onGround() + " pos=" + mc.player.position()
                        + " camera=" + (mc.gameRenderer.getMainCamera().getEntity() == mc.player)
                        + " hover=" + PhaseFlightPlayerState.isFlying(mc.player));
            }
            if (phase == 0) {
                require(mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("vision-flight-options-client"),
                        "probe requires the isolated game directory");
                mc.setScreen(null);
                onServer(() -> {
                    var player = serverPlayer();
                    PhaseLockService.release(player);
                    player.getInventory().clearContent();
                    player.removeAllEffects();
                    player.setGameMode(GameType.SURVIVAL);
                    for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                        player.serverLevel().setBlockAndUpdate(new BlockPos(x, 100, z), Blocks.STONE.defaultBlockState());
                    }
                    player.teleportTo(0.5, 101, 0.5);
                    var helmet = poweredArmor(new ItemStack(ModItems.CELESTWEAVE_OCULUS.get()));
                    var legs = poweredArmor(new ItemStack(ModItems.CELESTWEAVE_CONDUIT.get()));
                    require(CelestweaveArmorState.installOneModule(helmet, player.registryAccess(),
                            new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.get())), "night vision rejected");
                    require(CelestweaveArmorState.installOneModule(legs, player.registryAccess(),
                            new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_FLIGHT.get())), "flight rejected");
                    supplyLightning(player, legs);
                    player.setItemSlot(EquipmentSlot.HEAD, helmet);
                    player.setItemSlot(EquipmentSlot.LEGS, legs);
                    player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.CELESTWEAVE_CORE.get()));
                    player.inventoryMenu.broadcastChanges();
                });
                phase++;
            } else if (phase == 1) {
                if (!CelestweaveArmorState.isClientFogRemovalActive()
                        || !CelestweaveArmorState.isAnyClientFlightControlActive() || !mc.player.onGround()
                        || mc.gameRenderer.getMainCamera().getEntity() != mc.player) return;
                require(PhaseWingFlight.canElytraFly(mc.player), "default client glide unavailable");
                assertFog(true);
                for (var mode : FogRenderer.FogMode.values()) for (var type : FogType.values()) {
                    var fog = new ViewportEvent.RenderFog(mode, type, mc.gameRenderer.getMainCamera(), 0, 4, 16, FogShape.SPHERE);
                    NeoForge.EVENT_BUS.post(fog);
                    require(fog.isCanceled() && fog.getNearPlaneDistance() >= 1_000_000, "fog event not cleared for " + type);
                }
                onServer(() -> setOptions(false));
                phase++;
            } else if (phase == 2) {
                if (CelestweaveArmorState.isClientFogRemovalActive() || CelestweaveArmorState.getClientElytraEnabled()) return;
                require(mc.player.hasEffect(MobEffects.NIGHT_VISION), "fog option removed night vision");
                require(((IPlayerExtension) mc.player).mayFly(), "glide toggle revoked flight");
                require(!PhaseWingFlight.canElytraFly(mc.player), "disabled client glide still available");
                assertFog(false);
                phase++;
            } else if (phase == 3) {
                // Exercise LocalPlayer.aiStep with the actual jump key mapping over consecutive ticks.
                mc.options.keyJump.setDown(jumpTicks == 0 || jumpTicks == 2);
                if (++jumpTicks < 7) return;
                require(PhaseFlightPlayerState.isFlying(mc.player) && !mc.player.isFallFlying(),
                        "double-space did not enter hovering with gliding disabled");
                onServer(() -> {
                    PhaseFlightPlayerState.applyFlightInput(serverPlayer(), false);
                    setOptions(true);
                });
                phase++;
            } else if (phase == 4) {
                if (!CelestweaveArmorState.isClientFogRemovalActive() || !CelestweaveArmorState.getClientElytraEnabled()
                        || PhaseFlightPlayerState.isFlying(mc.player)) return;
                require(PhaseWingFlight.canElytraFly(mc.player), "client glide did not re-enable");
                assertFog(true);
                onServer(() -> serverPlayer().addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 600)));
                phase++;
            } else if (phase == 5) {
                if (!mc.player.hasEffect(MobEffects.BLINDNESS)) return;
                assertFog(false);
                onServer(() -> {
                    serverPlayer().removeEffect(MobEffects.BLINDNESS);
                    serverPlayer().addEffect(new MobEffectInstance(MobEffects.DARKNESS, 600));
                });
                phase++;
            } else if (phase == 6) {
                if (mc.player.hasEffect(MobEffects.BLINDNESS) || !mc.player.hasEffect(MobEffects.DARKNESS)) return;
                assertFog(false);
                onServer(() -> {
                    serverPlayer().removeEffect(MobEffects.DARKNESS);
                    CelestweaveArmorState.setSubmoduleEnabled(serverPlayer().getItemBySlot(EquipmentSlot.HEAD),
                            NightVisionSubmodule.INSTANCE, false);
                });
                phase++;
            } else if (phase == 7) {
                if (CelestweaveArmorState.isClientFogRemovalActive() || mc.player.hasEffect(MobEffects.NIGHT_VISION)) return;
                assertFog(false);
                onServer(() -> CelestweaveArmorState.setSubmoduleEnabled(serverPlayer().getItemBySlot(EquipmentSlot.HEAD),
                        NightVisionSubmodule.INSTANCE, true));
                phase++;
            } else if (phase == 8) {
                if (!CelestweaveArmorState.isClientFogRemovalActive()) return;
                assertFog(true);
                onServer(() -> serverPlayer().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY));
                phase++;
            } else if (phase == 9) {
                if (CelestweaveArmorState.isClientFogRemovalActive()) return;
                assertFog(false);
                onServer(() -> {
                    var player = serverPlayer();
                    var helmet = poweredArmor(new ItemStack(ModItems.CELESTWEAVE_OCULUS.get()));
                    var chest = poweredArmor(new ItemStack(ModItems.CELESTWEAVE_CORE.get()));
                    require(CelestweaveArmorState.installOneModule(helmet, player.registryAccess(),
                            new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.get())), "locked night vision rejected");
                    require(CelestweaveArmorState.installOneModule(chest, player.registryAccess(),
                            new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_PHASE_LOCK.get())), "phase lock rejected");
                    PhaseLockSubmodule.INSTANCE.setConfig(chest, PhaseLockSubmodule.FLIGHT_LOCK_CONFIG_KEY, ByteTag.valueOf(false));
                    player.setItemSlot(EquipmentSlot.HEAD, helmet);
                    player.setItemSlot(EquipmentSlot.CHEST, chest);
                });
                phase++;
            } else if (phase == 10) {
                if (!(mc.player.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof PhaseLockProjectionItem)
                        || !CelestweaveArmorState.isClientFogRemovalActive()) return;
                assertFog(true);
                onServer(() -> setOptions(false));
                phase++;
            } else if (phase == 11) {
                if (CelestweaveArmorState.isClientFogRemovalActive() || CelestweaveArmorState.getClientElytraEnabled()) return;
                assertFog(false);
                require(!PhaseWingFlight.canElytraFly(mc.player) && ((IPlayerExtension) mc.player).mayFly(),
                        "phase-locked glide toggle affected hovering");
                onServer(() -> setOptions(true));
                phase++;
            } else if (phase == 12) {
                if (!CelestweaveArmorState.isClientFogRemovalActive() || !CelestweaveArmorState.getClientElytraEnabled()) return;
                assertFog(true);
                onServer(() -> {
                    var player = serverPlayer();
                    var chest = CelestweaveEquipmentAccess.findArmor(player, EquipmentSlot.CHEST);
                    PhaseLockSubmodule.INSTANCE.setConfig(chest, PhaseLockSubmodule.ARMOR_LOCK_CONFIG_KEY, ByteTag.valueOf(false));
                    PhaseLockService.release(player);
                });
                phase++;
            } else if (phase == 13) {
                if (mc.player.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof PhaseLockProjectionItem) return;
                assertFog(true);
                onServer(() -> CelestweaveArmorState.setSlot(serverPlayer().getItemBySlot(EquipmentSlot.HEAD),
                        serverPlayer().registryAccess(), CelestweaveArmorState.SLOT_CORE, ItemStack.EMPTY));
                phase++;
            } else if (phase == 14) {
                if (CelestweaveArmorState.isClientFogRemovalActive()) return;
                assertFog(false);
                finish("VISION_FLIGHT_OPTIONS_PASS\nVerified fog renderer, sky/terrain and fluid events, device-hub toggles, native double-space hover, re-enable, blindness/darkness, disable, unequip, phase-lock projections and core removal.\n");
            }
        } catch (Throwable error) {
            finish("VISION_FLIGHT_OPTIONS_FAIL phase=" + phase + " ticks=" + ticks + "\n" + error + "\n");
        }
    }

    private static void assertFog(boolean removed) {
        var mc = Minecraft.getInstance();
        for (var mode : FogRenderer.FogMode.values()) {
            FogRenderer.setupFog(mc.gameRenderer.getMainCamera(), mode, 64, true, 0);
            require((RenderSystem.getShaderFogStart() >= 1_000_000) == removed, "wrong renderer fog start for " + mode);
            require((RenderSystem.getShaderFogEnd() >= 1_000_001) == removed, "wrong renderer fog end for " + mode);
        }
    }

    private static void setOptions(boolean enabled) {
        var player = serverPlayer();
        cycleHubOption(player, EquipmentSlot.HEAD, DeviceHubUi.TAB_HELMET,
                NightVisionSubmodule.INSTANCE, NightVisionSubmodule.REMOVE_FOG_CONFIG_KEY, enabled);
        cycleHubOption(player, EquipmentSlot.LEGS, DeviceHubUi.TAB_LEGGINGS,
                FlightSubmodule.INSTANCE, FlightSubmodule.ELYTRA_CONFIG_KEY, enabled);
    }

    private static void cycleHubOption(ServerPlayer player, EquipmentSlot slot, int tab,
            CelestweaveArmorSubmodule module, String key, boolean enabled) {
        var armor = CelestweaveEquipmentAccess.findArmor(player, slot);
        var modules = CelestweaveArmorState.collectSubmodules(armor, player.registryAccess());
        int moduleIndex = modules.indexOf(module);
        require(moduleIndex >= 0, "hub module missing");
        var configs = module.getConfigs(armor);
        for (int optionIndex = 0; optionIndex < configs.size(); optionIndex++) {
            var config = configs.get(optionIndex);
            if (!key.equals(config.key())) continue;
            if (((ByteTag) config.value()).getAsByte() != (enabled ? 1 : 0)) {
                var menu = DeviceHubUi.createServerMenu(0, player.getInventory(), tab, player);
                var session = DeviceHubUi.session(menu);
                session.selectModule(moduleIndex);
                session.cycleSelectedModuleConfig(optionIndex);
            }
            return;
        }
        throw new AssertionError("hub option missing " + key);
    }

    private static ItemStack poweredArmor(ItemStack stack) {
        var registries = serverPlayer().registryAccess();
        CelestweaveArmorState.setSlot(stack, registries, CelestweaveArmorState.SLOT_CORE,
                new ItemStack(ModItems.ULTIMATE_OVERLOAD_CORE.get()));
        require(CelestweaveArmorState.installOneModule(stack, registries, new ItemStack(ModItems.ENERGY_MODULE_T3.get())), "energy rejected");
        ArmorEnergyBuffer.write(stack, registries, 20_000_000_000L);
        return stack;
    }

    private static void supplyLightning(ServerPlayer player, ItemStack armor) {
        var level = player.serverLevel();
        var power = new BlockPos(0, 99, 0);
        var accessPoint = power.east();
        var drive = power.west();
        level.setBlockAndUpdate(power, appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(accessPoint, appeng.core.definitions.AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,
                        net.minecraft.core.Direction.EAST));
        level.setBlockAndUpdate(drive, appeng.core.definitions.AEBlocks.DRIVE.block().defaultBlockState());
        var cell = new ItemStack(ModItems.BULK_LIGHTNING_STORAGE_COMPONENT.get());
        var storage = appeng.api.storage.StorageCells.getCellInventory(cell, null);
        require(storage.insert(com.moakiee.ae2lt.me.key.LightningKey.HIGH_VOLTAGE, 100_000,
                appeng.api.config.Actionable.MODULATE,
                appeng.api.networking.security.IActionSource.ofPlayer(player)) == 100_000, "lightning fixture rejected");
        storage.persist();
        ((appeng.blockentity.storage.DriveBlockEntity) level.getBlockEntity(drive))
                .getInternalInventory().setItemDirect(0, cell);
        com.moakiee.ae2lt.device.network.ArmorNetworkBinding.INSTANCE.bind(armor,
                GlobalPos.of(level.dimension(), accessPoint));
    }

    private static ServerPlayer serverPlayer() {
        var mc = Minecraft.getInstance();
        return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
    }

    private static void onServer(Runnable action) {
        pending = true;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable error) { failure = error; } finally { pending = false; }
        });
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void finish(String result) {
        done = true;
        var mc = Minecraft.getInstance();
        mc.options.keyJump.setDown(false);
        try { Files.writeString(mc.gameDirectory.toPath().resolve("vision-flight-options-probe.txt"), result); }
        catch (Exception error) { throw new RuntimeException(error); }
        mc.stop();
    }
}
