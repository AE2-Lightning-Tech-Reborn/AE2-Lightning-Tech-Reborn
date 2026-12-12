package com.moakiee.ae2lt.client.railgun;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.logic.railgun.RailgunFireService;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModSounds;

/** One-shot rising charge sound, scaled to acceleration modules and crossfaded into sustain. */
public final class RailgunChargeRampSound extends AbstractTickableSoundInstance {

    private static final int FADE_IN_TICKS = 2;
    private static final int FADE_OUT_TICKS = 4;
    private static final float TARGET_VOLUME = 0.68F;

    private final LocalPlayer player;
    private boolean active = true;
    private int fadeIn = 0;
    private int fadeOut = -1;
    private float fadeOutStartVolume = TARGET_VOLUME;

    public RailgunChargeRampSound(LocalPlayer player, ItemStack railgunStack) {
        super(ModSounds.RAILGUN_CHARGE_RAMP.get(), SoundSource.PLAYERS, RandomSource.create());
        this.player = player;
        this.looping = false;
        this.delay = 0;
        this.volume = 0.0F;
        this.pitch = rampPitchForStack(railgunStack);
        this.x = player.getX();
        this.y = player.getY() + player.getEyeHeight() * 0.5D;
        this.z = player.getZ();
        this.relative = false;
        this.attenuation = Attenuation.LINEAR;
    }

    private static float rampPitchForStack(ItemStack stack) {
        RailgunModuleEntries mods = stack.getOrDefault(
                ModDataComponents.RAILGUN_MODULE_ENTRIES.get(), RailgunModuleEntries.EMPTY);
        int accel = RailgunFireService.countAccelerationModules(mods);
        if (accel <= 0) {
            return 1.0F;
        }
        return accel == 1 ? 1.65F : 1.95F;
    }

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
        ItemStack using = player.getUseItem();
        if (!player.isUsingItem() || !(using.getItem() instanceof ElectromagneticRailgunItem)) {
            requestStop();
        }
        long chargeTicks = using.getOrDefault(ModDataComponents.RAILGUN_CHARGE_TICKS.get(), 0L);
        if (RailgunChargeSoundPhase.fromChargeTicks(chargeTicks, RailgunDefaults.CHARGE_TICKS_TIER3)
                == RailgunChargeSoundPhase.SUSTAIN) {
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
        } else if (fadeOut > 0) {
            fadeOut--;
            this.volume = fadeOutStartVolume * (fadeOut / (float) FADE_OUT_TICKS);
        } else {
            this.volume = 0.0F;
            stop();
        }
    }
}
