package com.moakiee.ae2lt.client.railgun;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModSounds;

/**
 * Looping sound for the left-click sustained beam.
 *
 * <p>Follows the local player position (updated every tick). Self-manages its
 * lifecycle based on holding the railgun (main or offhand) and player liveness,
 * with smooth fade-in / fade-out to avoid click artifacts.
 */
public final class RailgunBeamLoopSound extends AbstractTickableSoundInstance {

    private static final int FADE_IN_TICKS = 4;
    private static final int FADE_OUT_TICKS = 6;
    private static final float TARGET_VOLUME = 0.72F;

    private final LocalPlayer player;
    private boolean active = true;
    private int fadeIn = 0;
    private int fadeOut = -1;
    private float fadeOutStartVolume = TARGET_VOLUME;

    public RailgunBeamLoopSound(LocalPlayer player) {
        super(ModSounds.RAILGUN_BEAM_LOOP.get(), SoundSource.PLAYERS, RandomSource.create());
        this.player = player;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0F;
        this.pitch = 1.0F;
        this.x = player.getX();
        this.y = player.getY() + player.getEyeHeight() * 0.5D;
        this.z = player.getZ();
        this.relative = false;
        this.attenuation = Attenuation.LINEAR;
    }

    public boolean isActive() {
        return this.active;
    }

    /** Trigger fade-out; the sound will self-stop once volume reaches zero. */
    public void requestStop() {
        this.active = false;
        if (this.fadeOut < 0) {
            this.fadeOut = FADE_OUT_TICKS;
            this.fadeOutStartVolume = this.volume;
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (player.isRemoved() || !player.isAlive() || mc.level == null) {
            stop();
            return;
        }
        boolean holdingRailgun = player.getMainHandItem().getItem() instanceof ElectromagneticRailgunItem
                || player.getOffhandItem().getItem() instanceof ElectromagneticRailgunItem;
        if (!holdingRailgun) {
            requestStop();
        }
        this.x = player.getX();
        this.y = player.getY() + player.getEyeHeight() * 0.5D;
        this.z = player.getZ();

        if (active) {
            if (fadeIn < FADE_IN_TICKS) {
                fadeIn++;
            }
            this.volume = TARGET_VOLUME * (fadeIn / (float) FADE_IN_TICKS);
        } else {
            if (fadeOut > 0) {
                fadeOut--;
                this.volume = fadeOutStartVolume * (fadeOut / (float) FADE_OUT_TICKS);
            } else {
                this.volume = 0.0F;
                stop();
            }
        }
    }
}
