package com.moakiee.ae2lt.debug;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.PhaseFlightPlayerState;
import com.moakiee.ae2lt.celestweave.PhaseWingFlight;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.module.FlightSubmodule;
import com.moakiee.ae2lt.celestweave.module.VisualEnhancementSubmodule;
import com.moakiee.ae2lt.celestweave.module.PhaseFlightMode;
import com.moakiee.ae2lt.celestweave.module.PhaseFlightSubmodule;
import com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector;
import com.moakiee.ae2lt.network.FlightInertiaSyncPacket;
import com.moakiee.ae2lt.registry.ModItems;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.common.extensions.IPlayerExtension;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class VisionFlightOptionsGameTests {
    @GameTest(template = "workstation_test")
    public static void creativeFlightCanDisableGlidingWithoutLosingHover(GameTestHelper h) {
        verifyFlight(h, false);
    }

    @GameTest(template = "workstation_test")
    public static void phaseFlightCanDisableGlidingWithoutLosingHover(GameTestHelper h) {
        verifyFlight(h, true);
    }

    private static void verifyFlight(GameTestHelper h, boolean phase) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "FlightOptionsQA"));
        var legs = new ItemStack(ModItems.CELESTWEAVE_CONDUIT.get());
        var chest = new ItemStack(ModItems.CELESTWEAVE_CORE.get());
        var moduleStack = new ItemStack(phase ? ModItems.CELESTWEAVE_SUBMODULE_PHASE_FLIGHT.get()
                : ModItems.CELESTWEAVE_SUBMODULE_FLIGHT.get());
        CelestweaveArmorSubmodule module = phase ? PhaseFlightSubmodule.INSTANCE : FlightSubmodule.INSTANCE;
        var registries = player.registryAccess();
        CelestweaveArmorState.setSlot(legs, registries, CelestweaveArmorState.SLOT_CORE,
                new ItemStack(ModItems.ULTIMATE_OVERLOAD_CORE.get()));
        h.assertTrue(CelestweaveArmorState.installOneModule(legs, registries, moduleStack), "flight install failed");
        CelestweaveArmorState.setSubmoduleEnabled(legs, module, true);
        player.setItemSlot(EquipmentSlot.LEGS, legs);
        player.setItemSlot(EquipmentSlot.CHEST, chest);
        CelestweaveArmorState.syncSubmoduleActiveState(player, legs, registries, true, Dist.DEDICATED_SERVER);
        try {
            h.assertTrue(PhaseWingFlight.canGlide(player), "existing armor must default to enabled gliding");
            h.assertTrue(module.setConfig(legs, FlightSubmodule.ELYTRA_CONFIG_KEY, ByteTag.valueOf(false)), "toggle rejected");
            ArmorCapabilityCollector.clearCache(player);
            h.assertTrue(!PhaseWingFlight.canGlide(player), "disabled module still authorized gliding");
            h.assertTrue(!PhaseWingFlight.canElytraFly(player), "disabled module still authorized the chest hook");
            h.assertTrue(PhaseWingFlight.canUse(player) && ((IPlayerExtension) player).mayFly(),
                    "disabling gliding removed creative flight authorization");
            PhaseFlightPlayerState.applyFlightInput(player, true);
            h.assertTrue(PhaseFlightPlayerState.isFlying(player), "hover input stopped working");
            PhaseFlightPlayerState.applyFlightInput(player, false);
            player.setOnGround(false);
            player.startFallFlying();
            h.assertTrue(!PhaseWingFlight.elytraFlightTick(player), "disabled option sustained an existing glide");
            player.stopFallFlying();
            h.assertTrue(module.setConfig(legs, FlightSubmodule.ELYTRA_CONFIG_KEY, ByteTag.valueOf(true)), "enable rejected");
            ArmorCapabilityCollector.clearCache(player);
            h.assertTrue(PhaseWingFlight.canElytraFly(player), "re-enabling did not restore the chest hook");
            CelestweaveArmorState.setSubmoduleEnabled(legs, module, false);
            CelestweaveArmorState.syncSubmoduleActiveState(player, legs, registries, true, Dist.DEDICATED_SERVER);
            ArmorCapabilityCollector.clearCache(player);
            h.assertTrue(!PhaseWingFlight.canGlide(player), "inactive module authorized gliding");
        } finally {
            CelestweaveArmorState.syncSubmoduleActiveState(player, legs, registries, false, Dist.DEDICATED_SERVER);
            player.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            CelestweaveArmorState.clearTransientRuntimeAndCaches(legs);
            ArmorCapabilityCollector.clearCache(player);
        }
        h.succeed();
    }

    @GameTest(template = "workstation_test")
    public static void fogOptionDefaultsOnAndPersistsIndependently(GameTestHelper h) {
        var helmet = new ItemStack(ModItems.CELESTWEAVE_OCULUS.get());
        var module = VisualEnhancementSubmodule.INSTANCE;
        h.assertTrue(VisualEnhancementSubmodule.isFogRemovalEnabled(helmet), "fog removal must default on");
        h.assertTrue(module.setConfig(helmet, VisualEnhancementSubmodule.REMOVE_FOG_CONFIG_KEY, ByteTag.valueOf(false)), "toggle rejected");
        h.assertTrue(!VisualEnhancementSubmodule.isFogRemovalEnabled(helmet.copy()), "fog choice did not persist");
        h.assertTrue(CelestweaveArmorState.isSubmoduleEnabled(helmet, module), "fog option disabled night vision");
        h.assertTrue(!module.setConfig(helmet, VisualEnhancementSubmodule.REMOVE_FOG_CONFIG_KEY, StringTag.valueOf("bad")), "bad value accepted");
        h.succeed();
    }

    @GameTest(template = "workstation_test")
    public static void fogClientStateDoesNotEnableFlightAndClearsOnReset(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        CelestweaveArmorState.clearClientActiveCache();
        CelestweaveArmorState.markClientActive(id, VisualEnhancementSubmodule.INSTANCE.id(), true);
        h.assertTrue(CelestweaveArmorState.isClientFogRemovalActive(), "fog sync ignored");
        h.assertTrue(!CelestweaveArmorState.isAnyClientFlightControlActive(), "night vision authorized flight");
        CelestweaveArmorState.forgetSubmoduleActiveCache(id);
        h.assertTrue(!CelestweaveArmorState.isClientFogRemovalActive(), "forgotten helmet retained fog removal");
        CelestweaveArmorState.markClientActive(id, VisualEnhancementSubmodule.INSTANCE.id(), true);
        CelestweaveArmorState.clearClientActiveCache();
        h.assertTrue(!CelestweaveArmorState.isClientFogRemovalActive(), "logout retained fog removal");
        h.succeed();
    }

    @GameTest(template = "workstation_test")
    public static void flightSettingsCodecKeepsBothElytraValues(GameTestHelper h) {
        for (boolean enabled : new boolean[]{false, true}) {
            var packet = new FlightInertiaSyncPacket(UUID.randomUUID(), false, true, true,
                    PhaseFlightMode.ALL, true, enabled);
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            try {
                FlightInertiaSyncPacket.STREAM_CODEC.encode(buf, packet);
                h.assertTrue(packet.equals(FlightInertiaSyncPacket.STREAM_CODEC.decode(buf)), "flight settings codec changed fields");
                h.assertTrue(buf.readableBytes() == 0, "codec left unread bytes");
            } finally {
                buf.release();
            }
        }
        h.succeed();
    }
}
