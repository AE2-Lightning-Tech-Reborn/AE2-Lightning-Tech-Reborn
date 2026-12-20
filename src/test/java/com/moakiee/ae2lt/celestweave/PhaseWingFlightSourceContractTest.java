package com.moakiee.ae2lt.celestweave;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class PhaseWingFlightSourceContractTest {
    @Test
    void bothFlightModulesProvideElytraCapabilityThroughBothChestRepresentations() throws Exception {
        String flightModuleItem = read("src/main/java/com/moakiee/ae2lt/item/FlightSubmoduleItem.java");
        String phaseModuleItem = read("src/main/java/com/moakiee/ae2lt/item/PhaseFlightSubmoduleItem.java");
        String chest = read("src/main/java/com/moakiee/ae2lt/item/CelestweaveCoreItem.java");
        String projection = read("src/main/java/com/moakiee/ae2lt/item/PhaseLockProjectionItem.java");
        String wing = read("src/main/java/com/moakiee/ae2lt/celestweave/PhaseWingFlight.java");
        String armorTick = read("src/main/java/com/moakiee/ae2lt/celestweave/service/ArmorTickService.java");
        String mirror = read("src/main/java/com/moakiee/ae2lt/celestweave/phase/PhaseLockProjectionSynchronizer.java");

        assertTrue(flightModuleItem.contains("new DeviceCapability.ElytraFlight()"));
        assertTrue(phaseModuleItem.contains("new DeviceCapability.ElytraFlight()"));
        assertTrue(chest.contains("extends BaseCelestweaveArmorItem"));
        assertTrue(armorTick.contains("PhaseWingFlight.syncGlider(player, armor, true)"));
        assertTrue(wing.contains("armor.set(DataComponents.GLIDER, Unit.INSTANCE)"));
        assertTrue(projection.contains(".equippable(equipmentSlot)"));
        assertTrue(projection.contains("return equipmentSlot;"));
        assertTrue(mirror.contains("replaceMirroredComponents(armor, projection, false)"));
    }

    @Test
    void phaseLockTransferDoesNotDeactivateLogicallyEquippedFlightArmor() throws Exception {
        String handler = read(
                "src/main/java/com/moakiee/ae2lt/celestweave/CelestweaveArmorUtilityHandler.java");
        String service = read(
                "src/main/java/com/moakiee/ae2lt/celestweave/phase/PhaseLockService.java");

        assertTrue(handler.contains("PhaseLockService.keepsLogicallyEquipped"));
        assertTrue(service.contains("TRANSFERRING_PLAYERS"));
        assertTrue(service.contains("privateArmor == removedArmor"));
        assertTrue(service.contains("removedId.equals(privateId)"));
    }

    @Test
    void remoteGlideNeverUsesTheObservingPlayersFlightCache() throws Exception {
        String wing = read("src/main/java/com/moakiee/ae2lt/celestweave/PhaseWingFlight.java");

        assertTrue(wing.contains("player.level().isClientSide() && PhaseFlightPlayerState.isLocalClientPlayer(player)"));
        assertTrue(wing.contains("player.level().isClientSide() && !PhaseFlightPlayerState.isLocalClientPlayer(player)"));
        assertTrue(wing.contains("return player.isFallFlying()"));
    }

    @Test
    void jumpInputDrivesThrustAndCrouchWithoutPerTickPackets() throws Exception {
        String client = read("src/main/java/com/moakiee/ae2lt/client/equipment/ClientPhaseFlightHandler.java");
        String state = read("src/main/java/com/moakiee/ae2lt/celestweave/CelestweaveArmorState.java");
        String packet = read("src/main/java/com/moakiee/ae2lt/network/PhaseFlightInputPacket.java");
        String rules = read("src/main/java/com/moakiee/ae2lt/celestweave/PhaseFlightControlRules.java");
        String network = read("src/main/java/com/moakiee/ae2lt/network/NetworkInit.java");

        assertTrue(client.contains("shouldSyncJumpInput"));
        assertTrue(client.contains("PhaseFlightInputPacket.jump(jumpHeld)"));
        assertTrue(client.contains("getClientFlightControlGeneration"));
        assertTrue(state.contains("CLIENT_FLIGHT_CONTROL_GENERATION.incrementAndGet()"));
        assertTrue(packet.contains("PhaseFlightPlayerState.setJumpHeld"));
        assertTrue(rules.contains("flightControlActive && jumpHeld && shiftHeld"));
        assertTrue(network.contains("PhaseFlightInputPacket.TYPE"));
    }

    @Test
    void glideParticipatesInTraversalEnergyPoseAndRendering() throws Exception {
        String module = read("src/main/java/com/moakiee/ae2lt/celestweave/module/PhaseFlightSubmodule.java");
        String wing = read("src/main/java/com/moakiee/ae2lt/celestweave/PhaseWingFlight.java");
        String energy = read("src/main/java/com/moakiee/ae2lt/celestweave/service/ArmorEnergyService.java");
        String playerMixin = read("src/main/java/com/moakiee/ae2lt/mixin/PlayerPhaseFlightMixin.java");
        String layer = read("src/main/java/com/moakiee/ae2lt/client/equipment/PhaseWingLayer.java");
        String renderers = read("src/main/java/com/moakiee/ae2lt/client/render/ModEntityRenderers.java");

        assertTrue(module.contains("PhaseWingFlight.isFlightActive(player)"));
        assertTrue(module.contains("player.setNoGravity(!player.isFallFlying())"));
        assertTrue(wing.contains("player.isFallFlying()"));
        assertTrue(energy.contains("!player.isFallFlying()"));
        assertTrue(playerMixin.contains("Pose.FALL_FLYING"));
        assertTrue(playerMixin.contains("Pose.STANDING"));
        assertTrue(layer.contains("EquipmentAssets.ELYTRA"));
        assertTrue(layer.contains("chestStack.set(DataComponents.EQUIPPABLE"));
        assertTrue(wing.contains("PhaseWingLayer.syncVisual(armor, active)"));
    }

    @Test
    void hoverAndGlideAreMutuallyExclusive() throws Exception {
        String clientMixin = read("src/main/java/com/moakiee/ae2lt/mixin/client/LocalPlayerPhaseMovementMixin.java");
        String inputPacket = read("src/main/java/com/moakiee/ae2lt/network/PhaseFlightInputPacket.java");

        assertTrue(clientMixin.contains("requestedFlying && player.isFallFlying()"));
        assertTrue(clientMixin.contains("player.stopFallFlying()"));
        assertTrue(inputPacket.contains("requestedFlying && player.isFallFlying()"));
        assertTrue(inputPacket.contains("player.stopFallFlying()"));
    }

    @Test
    void oneFlightLockControlsLandingAndExternalStateReconciliation() throws Exception {
        String phaseModule = read("src/main/java/com/moakiee/ae2lt/celestweave/module/PhaseFlightSubmodule.java");
        String lockModule = read("src/main/java/com/moakiee/ae2lt/celestweave/module/PhaseLockSubmodule.java");
        String state = read("src/main/java/com/moakiee/ae2lt/celestweave/PhaseFlightPlayerState.java");
        String clientMixin = read("src/main/java/com/moakiee/ae2lt/mixin/client/LocalPlayerPhaseMovementMixin.java");
        String clientHandler = read("src/main/java/com/moakiee/ae2lt/client/equipment/ClientPhaseFlightHandler.java");
        String inputPacket = read("src/main/java/com/moakiee/ae2lt/network/PhaseFlightInputPacket.java");
        String settingsPacket = read("src/main/java/com/moakiee/ae2lt/network/FlightInertiaSyncPacket.java");
        String mayFlyMixin = read("src/main/java/com/moakiee/ae2lt/mixin/PlayerMayFlyMixin.java");
        String menu = read("src/main/java/com/moakiee/ae2lt/menu/hub/DeviceHubMenu.java");
        String mixins = read("src/main/resources/ae2lt.mixins.json");

        assertTrue(lockModule.contains("FLIGHT_LOCK_CONFIG_KEY = \"flight_lock\""));
        assertTrue(lockModule.contains("isSubmoduleRuntimeActive(chest, INSTANCE.id())"));
        assertTrue(lockModule.contains("((IPlayerExtension) player).mayFly()"));
        assertFalse(lockModule.contains("|| PhaseWingFlight.canUse(player)"));
        assertTrue(mayFlyMixin.contains("priority = Integer.MAX_VALUE"));
        assertTrue(mayFlyMixin.contains("PhaseWingFlight.canUse(player)"));
        assertFalse(phaseModule.contains("FLIGHT_LOCK_CONFIG_KEY"));
        assertTrue(phaseModule.contains("PhaseLockSubmodule.isFlightLockEnabled(player)"));
        assertTrue(state.contains("ae2lt$isPhaseFlightLocked"));
        assertTrue(state.contains("access.ae2lt$setPhaseFlying(access.ae2lt$getVanillaFlying())"));
        assertTrue(state.contains("access.ae2lt$setVanillaFlying(access.ae2lt$isPhaseFlying())"));
        assertTrue(clientMixin.contains("preserveFlightOnLanding"));
        assertTrue(clientMixin.contains("useSinglePhaseFlightInputPath"));
        assertTrue(clientHandler.contains("flightModuleActive || PhaseFlightPlayerState.isFlightLocked(player)"));
        assertTrue(inputPacket.contains("!flightModuleActive && !flightLockActive"));
        assertTrue(settingsPacket.contains("payload.flightControlActive() || payload.flightLockEnabled()"));
        assertTrue(settingsPacket.contains("endControl(player, payload.flying())"));
        assertTrue(menu.contains("PhaseLockSubmodule.FLIGHT_LOCK_CONFIG_KEY.equals(config.key())"));
        assertFalse(mixins.contains("DraconicChargeUpPhaseFlightMixin"));
    }

    @Test
    void creativeFlightUsesSharedControlsWithoutLocalPhaseOrLockConfig() throws Exception {
        String module = read("src/main/java/com/moakiee/ae2lt/celestweave/module/FlightSubmodule.java");
        String state = read("src/main/java/com/moakiee/ae2lt/celestweave/CelestweaveArmorState.java");
        String recipe = read("src/main/resources/data/ae2lt/recipe/lightning_assembly/module_creative_flight.json");

        assertTrue(module.contains("return List.of(speedConfig(armor), inertiaConfig(armor), elytraConfig(armor))"));
        assertTrue(module.contains("PhaseLockSubmodule.isFlightLockEnabled(player)"));
        assertTrue(module.contains("PhaseWingFlight.tickThrust(player)"));
        assertFalse(module.contains("tickElytraBoost"));
        assertFalse(module.contains("PHASE_MODE_CONFIG_KEY"));
        assertFalse(module.contains("FLIGHT_LOCK_CONFIG_KEY"));
        assertTrue(state.contains("boolean flightControlActive = flightActive || phaseFlightActive"));
        assertTrue(state.contains("boolean flightLockActive = PhaseLockSubmodule.isFlightLockConfigured(player)"));
        assertTrue(state.contains("PhaseLockSubmodule.hasFlightSource(player)"));
        assertTrue(state.contains("syncFlightSettingsToClient(serverPlayer, armorId)"));
        assertTrue(state.contains("syncArmorId = fallbackArmorId"));
        assertTrue(state.contains("PhaseFlightControlRules.handoffFlying"));
        assertFalse(module.contains("abilities.mayfly"));
        assertTrue(recipe.contains("\"ingredient\": \"minecraft:elytra\""));
        assertTrue(recipe.contains("\"count\": 1"));
    }

    @Test
    void deactivatingOldFlightSourceResolvesCurrentLogicalArmorBeforeSync() throws Exception {
        String state = read("src/main/java/com/moakiee/ae2lt/celestweave/CelestweaveArmorState.java");
        int deactivation = state.indexOf("submodule.onDeactivated(player, dist, armor);");
        int sync = state.indexOf("syncFlightSettingsToClient((ServerPlayer) player, armorId);", deactivation);
        assertTrue(deactivation >= 0);
        assertTrue(sync > deactivation);
        assertFalse(state.substring(deactivation, sync).contains(
                "syncFlightSettingsToClient((ServerPlayer) player, armor, armorId)"));
    }

    private static String read(String path) throws Exception {
        return Files.readString(Path.of(path));
    }
}
