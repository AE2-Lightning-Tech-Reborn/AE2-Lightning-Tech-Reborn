package com.moakiee.ae2lt.registry;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

/**
 * 自定义音效注册。
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, AE2LightningTech.MODID);

    /** EHV1 / EHV2 子档蓄力释放的主音。 */
    public static final RegistryObject<SoundEvent> RAILGUN_FIRE_CHARGED =
            register("railgun.fire.charged");

    /** EHV3 满档蓄力释放的主音。 */
    public static final RegistryObject<SoundEvent> RAILGUN_FIRE_MAX =
            register("railgun.fire.max");

    /** 蓄力释放命中 / 地形破坏的电磁冲击波。 */
    public static final RegistryObject<SoundEvent> RAILGUN_FIRE_IMPACT =
            register("railgun.fire.impact");

    /** 左键持续光束的起束点亮音。 */
    public static final RegistryObject<SoundEvent> RAILGUN_BEAM_START =
            register("railgun.beam.start");

    /** 左键持续光束的链跳清脆电弧反馈。 */
    public static final RegistryObject<SoundEvent> RAILGUN_BEAM_CHAIN =
            register("railgun.beam.chain");

    /** 左键持续光束的无缝循环音。 */
    public static final RegistryObject<SoundEvent> RAILGUN_BEAM_LOOP =
            register("railgun.beam.loop");

    /** 右键蓄力中的一次性上升音。 */
    public static final RegistryObject<SoundEvent> RAILGUN_CHARGE_RAMP =
            register("railgun.charge.ramp");

    /** 右键满蓄后继续按住时的无缝维持循环音。 */
    public static final RegistryObject<SoundEvent> RAILGUN_CHARGE_SUSTAIN =
            register("railgun.charge.loop");

    /** 右键蓄力到达 EHV1 / EHV2 / EHV3 档位时的锁止提示音。 */
    public static final RegistryObject<SoundEvent> RAILGUN_CHARGE_TIER =
            register("railgun.charge.tier");

    // --- World Arc Processing (v4) ---
    public static final RegistryObject<SoundEvent> ARC_IGNITE = register("arc.ignite");
    public static final RegistryObject<SoundEvent> ARC_SURGE = register("arc.surge");
    public static final RegistryObject<SoundEvent> ARC_STEADY = register("arc.steady");
    public static final RegistryObject<SoundEvent> ARC_ALLOY_WELD = register("arc.alloy_weld");
    public static final RegistryObject<SoundEvent> ARC_CRYSTAL_FORM = register("arc.crystal_form");
    public static final RegistryObject<SoundEvent> ARC_PREHEAT = register("arc.preheat");
    public static final RegistryObject<SoundEvent> ARC_SCORCH = register("arc.scorch");
    public static final RegistryObject<SoundEvent> ARC_SHORT_ALARM = register("arc.short_alarm");

    private static RegistryObject<SoundEvent> register(String name) {
        var id = new ResourceLocation(AE2LightningTech.MODID, name);
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    private ModSounds() {
    }
}
