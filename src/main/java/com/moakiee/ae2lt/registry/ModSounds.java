package com.moakiee.ae2lt.registry;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 自定义音效注册。
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, AE2LightningTech.MODID);

    /** EHV1 / EHV2 子档蓄力释放的主音。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_FIRE_CHARGED =
            register("railgun.fire.charged");

    /** EHV3 满档蓄力释放的主音。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_FIRE_MAX =
            register("railgun.fire.max");

    /** 蓄力释放命中 / 地形破坏的电磁冲击波。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_FIRE_IMPACT =
            register("railgun.fire.impact");

    /** 左键持续光束的起束点亮音。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_BEAM_START =
            register("railgun.beam.start");

    /** 左键持续光束的链跳清脆电弧反馈。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_BEAM_CHAIN =
            register("railgun.beam.chain");

    /** 左键持续光束的无缝循环音。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_BEAM_LOOP =
            register("railgun.beam.loop");

    /** 右键蓄力中的一次性上升音。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_CHARGE_RAMP =
            register("railgun.charge.ramp");

    /** 右键满蓄后继续按住时的无缝维持循环音。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_CHARGE_SUSTAIN =
            register("railgun.charge.loop");

    /** 右键蓄力到达 EHV1 / EHV2 / EHV3 档位时的锁止提示音。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_CHARGE_TIER =
            register("railgun.charge.tier");

    /** 世界电弧加工：冷起弧点火清脆电火花。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_IGNITE =
            register("arc.ignite");
    /** 世界电弧加工：过载脉冲（1～4 刻）浑厚高压低鸣。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_SURGE =
            register("arc.surge");
    /** 世界电弧加工：稳态拉弧电流嘶嘶声。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_STEADY =
            register("arc.steady");
    /** 世界电弧加工：T1 合金合闸叮声。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_ALLOY_WELD =
            register("arc.alloy_weld");
    /** 世界电弧加工：T2/T3/T4/T5 成品结晶与锁相响应。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_CRYSTAL_FORM =
            register("arc.crystal_form");
    /** 世界电弧加工：T4/T5 预热与激发态谐振嗡鸣。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_PREHEAT =
            register("arc.preheat");
    /** 世界电弧加工：冷淬失谐焦糊爆裂声。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_SCORCH =
            register("arc.scorch");
    /** 世界电弧加工：断路器跳闸短路警报。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARC_SHORT_ALARM =
            register("arc.short_alarm");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        var id = ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, name);
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    private ModSounds() {
    }
}
