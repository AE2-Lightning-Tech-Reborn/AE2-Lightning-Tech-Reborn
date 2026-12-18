package com.moakiee.ae2lt.client.railgun;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModSounds;

/**
 * Client-side sound controller for sustained railgun audio.
 *
 * <p>Ticks every frame: starts/stops {@link RailgunBeamLoopSound} (plus one-shot
 * beam ignition) based on {@link RailgunBeamRenderClient#isLocalFiring()}, and
 * manages {@link RailgunChargeRampSound}, {@link RailgunChargeLoopSound}, and
 * tier-lock cues based on {@code isUsingItem()}. Forced cleanup on
 * disconnect/reconnect.
 */
@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class RailgunSoundController {

    private static RailgunBeamLoopSound beamSound;
    private static RailgunChargeRampSound chargeRampSound;
    private static RailgunChargeLoopSound chargeSound;
    private static boolean wasBeamFiring = false;
    private static int lastChargeTierNotified = 0;

    private RailgunSoundController() {}

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.player != mc.player) return;
        LocalPlayer player = mc.player;

        // -- Beam ignition + loop --
        ItemStack localRailgun = localRailgunStack(player);
        boolean beamFiring = RailgunBeamRenderClient.isLocalFiring()
                && !localRailgun.isEmpty()
                && RailgunSettings.soundEnabled(localRailgun);
        if (beamFiring) {
            if (!wasBeamFiring && mc.level != null) {
                mc.level.playLocalSound(
                        player.getX(),
                        player.getY() + player.getEyeHeight() * 0.5D,
                        player.getZ(),
                        ModSounds.RAILGUN_BEAM_START.get(),
                        SoundSource.PLAYERS,
                        0.72F,
                        1.0F,
                        false);
            }
            if (beamSound == null || beamSound.isStopped() || !beamSound.isActive()) {
                beamSound = new RailgunBeamLoopSound(player);
                mc.getSoundManager().play(beamSound);
            }
        } else if (beamSound != null) {
            beamSound.requestStop();
            if (beamSound.isStopped()) {
                beamSound = null;
            }
        }
        wasBeamFiring = beamFiring;

        // -- Charge ramp + tier-lock cues + sustain loop --
        ItemStack using = player.getUseItem();
        boolean charging = player.isUsingItem()
                && using.getItem() instanceof ElectromagneticRailgunItem
                && RailgunSettings.soundEnabled(using);
        if (charging) {
            long chargeTicks = ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(using, 0L);
            int currentTier = chargeTierForTicks(chargeTicks);
            if (currentTier < lastChargeTierNotified) {
                lastChargeTierNotified = 0;
            }
            if (currentTier > lastChargeTierNotified && mc.level != null) {
                float tierVolume = switch (currentTier) {
                    case 1 -> 0.48F;
                    case 2 -> 0.56F;
                    default -> 0.68F;
                };
                float tierPitch = switch (currentTier) {
                    case 1 -> 0.78F;
                    case 2 -> 1.00F;
                    default -> 1.28F;
                };
                mc.level.playLocalSound(
                        player.getX(),
                        player.getY() + player.getEyeHeight() * 0.5D,
                        player.getZ(),
                        ModSounds.RAILGUN_CHARGE_TIER.get(),
                        SoundSource.PLAYERS,
                        tierVolume,
                        tierPitch,
                        false);
                lastChargeTierNotified = currentTier;
            }

            RailgunChargeSoundPhase phase = RailgunChargeSoundPhase.fromChargeTicks(
                    chargeTicks, RailgunDefaults.CHARGE_TICKS_TIER3);
            if (phase == RailgunChargeSoundPhase.RAMP) {
                if (chargeSound != null) {
                    chargeSound.requestStop();
                }
                if (chargeRampSound == null || chargeRampSound.isStopped()) {
                    chargeRampSound = new RailgunChargeRampSound(player, using);
                    mc.getSoundManager().play(chargeRampSound);
                }
            } else if (phase == RailgunChargeSoundPhase.SUSTAIN) {
                if (chargeRampSound != null) {
                    chargeRampSound.requestStop();
                }
                if (chargeSound == null || chargeSound.isStopped()) {
                    chargeSound = new RailgunChargeLoopSound(player);
                    mc.getSoundManager().play(chargeSound);
                }
            }
        } else {
            lastChargeTierNotified = 0;
            if (chargeRampSound != null) {
                chargeRampSound.requestStop();
                if (chargeRampSound.isStopped()) {
                    chargeRampSound = null;
                }
            }
            if (chargeSound != null) {
                chargeSound.requestStop();
                if (chargeSound.isStopped()) {
                    chargeSound = null;
                }
            }
        }
    }

    private static int chargeTierForTicks(long chargeTicks) {
        if (chargeTicks >= RailgunDefaults.CHARGE_TICKS_TIER3) {
            return 3;
        }
        if (chargeTicks >= RailgunDefaults.CHARGE_TICKS_TIER2) {
            return 2;
        }
        if (chargeTicks >= RailgunDefaults.CHARGE_TICKS_TIER1) {
            return 1;
        }
        return 0;
    }

    private static ItemStack localRailgunStack(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof ElectromagneticRailgunItem) {
            return main;
        }
        ItemStack offhand = player.getOffhandItem();
        return offhand.getItem() instanceof ElectromagneticRailgunItem ? offhand : ItemStack.EMPTY;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        forceStopAll();
    }

    @SubscribeEvent
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn e) {
        forceStopAll();
    }

    private static void forceStopAll() {
        wasBeamFiring = false;
        lastChargeTierNotified = 0;
        if (beamSound != null) {
            beamSound.requestStop();
            beamSound = null;
        }
        if (chargeRampSound != null) {
            chargeRampSound.requestStop();
            chargeRampSound = null;
        }
        if (chargeSound != null) {
            chargeSound.requestStop();
            chargeSound = null;
        }
    }
}
