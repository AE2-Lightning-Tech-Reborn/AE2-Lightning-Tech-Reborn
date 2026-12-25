package com.moakiee.ae2lt.arc.engine;

import com.moakiee.ae2lt.AE2LightningTech;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

import java.util.Optional;

/**
 * Pure DataFixerUpper MapCodec for ae2lt:arc_processing JSON definitions.
 * Shared by ArcProcessingRecipe.Serializer and pure JUnit tests without triggering MC registry bootstrap.
 */
public final class ArcRecipeRuleCodec {
    public static final ResourceLocation DEFAULT_RULE_ID =
            new ResourceLocation(AE2LightningTech.MODID, "arc_processing");

    private record RawPreheat(int minLength, int maxLength, int ticks, int maxHold, ResourceLocation scorchedBlockId) {
    }

    private record RawRule(
            ResourceLocation inputBlockId,
            ResourceLocation outputBlockId,
            int minLength,
            boolean requireSurge,
            int minAxes,
            boolean allowSteppedAxes,
            boolean coldGapExempt,
            Optional<RawPreheat> preheat,
            ArcProductBehavior productBehavior
    ) {
    }

    private static final Codec<RawPreheat> RAW_PREHEAT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("min_length").forGetter(RawPreheat::minLength),
            Codec.INT.fieldOf("max_length").forGetter(RawPreheat::maxLength),
            Codec.INT.optionalFieldOf("ticks", ArcConstants.DEFAULT_PREHEAT_TICKS).forGetter(RawPreheat::ticks),
            Codec.INT.optionalFieldOf("max_hold", ArcConstants.DEFAULT_MAX_HOLD).forGetter(RawPreheat::maxHold),
            ResourceLocation.CODEC.fieldOf("scorched_block").forGetter(RawPreheat::scorchedBlockId)
    ).apply(instance, RawPreheat::new));

    private static DataResult<ArcPreheatSpec> validatePreheat(RawPreheat raw) {
        if (raw.minLength() <= 0 || raw.maxLength() < raw.minLength() || raw.maxLength() > ArcConstants.MAX_RAY_STEPS) {
            return DataResult.error(() -> "Invalid preheat length bounds: " + raw.minLength() + ".." + raw.maxLength());
        }
        if (raw.ticks() <= 0 || raw.maxHold() < 0) {
            return DataResult.error(() -> "Invalid preheat timing: ticks=" + raw.ticks() + ", max_hold=" + raw.maxHold());
        }
        return DataResult.success(new ArcPreheatSpec(
                raw.minLength(), raw.maxLength(), raw.ticks(), raw.maxHold(), raw.scorchedBlockId()));
    }

    public static final Codec<ArcPreheatSpec> PREHEAT_CODEC = RAW_PREHEAT_CODEC.flatXmap(
            ArcRecipeRuleCodec::validatePreheat,
            spec -> DataResult.success(new RawPreheat(
                    spec.minLength(), spec.maxLength(), spec.ticks(), spec.maxHold(), spec.scorchedBlockId()))
    );

    public static final MapCodec<ArcRecipeRule> MAP_CODEC = RecordCodecBuilder.<RawRule>mapCodec(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("input_block").forGetter(RawRule::inputBlockId),
            ResourceLocation.CODEC.fieldOf("output_block").forGetter(RawRule::outputBlockId),
            Codec.INT.fieldOf("min_length").forGetter(RawRule::minLength),
            Codec.BOOL.optionalFieldOf("require_surge", false).forGetter(RawRule::requireSurge),
            Codec.INT.optionalFieldOf("min_axes", 1).forGetter(RawRule::minAxes),
            Codec.BOOL.optionalFieldOf("allow_stepped_axes", false).forGetter(RawRule::allowSteppedAxes),
            Codec.BOOL.optionalFieldOf("cold_gap_exempt", false).forGetter(RawRule::coldGapExempt),
            RAW_PREHEAT_CODEC.optionalFieldOf("preheat").forGetter(RawRule::preheat),
            StringRepresentable.fromEnum(ArcProductBehavior::values)
                    .optionalFieldOf("product_behavior", ArcProductBehavior.INSULATOR)
                    .forGetter(RawRule::productBehavior)
    ).apply(instance, RawRule::new)).flatXmap(
            raw -> {
                if (raw.minLength() <= 0 || raw.minLength() > ArcConstants.MAX_RAY_STEPS) {
                    return DataResult.error(() -> "arc_processing min_length out of range 1.." + ArcConstants.MAX_RAY_STEPS + ": " + raw.minLength());
                }
                if (raw.minAxes() < 1 || raw.minAxes() > 3) {
                    return DataResult.error(() -> "arc_processing min_axes out of range 1..3: " + raw.minAxes());
                }
                if (raw.inputBlockId().equals(raw.outputBlockId())) {
                    return DataResult.error(() -> "arc_processing input_block and output_block must differ: " + raw.inputBlockId());
                }
                ArcPreheatSpec preheat = null;
                if (raw.preheat().isPresent()) {
                    DataResult<ArcPreheatSpec> validated = validatePreheat(raw.preheat().get());
                    if (validated.error().isPresent()) {
                        return DataResult.error(() -> validated.error().get().message());
                    }
                    preheat = validated.result().get();
                    if (preheat.maxLength() >= raw.minLength()) {
                        final int maxLen = preheat.maxLength();
                        return DataResult.error(() -> "arc_processing preheat.max_length (" + maxLen
                                + ") must be strictly less than min_length (" + raw.minLength() + ")");
                    }
                }
                return DataResult.success(new ArcRecipeRule(
                        DEFAULT_RULE_ID,
                        raw.inputBlockId(),
                        raw.outputBlockId(),
                        raw.minLength(),
                        raw.requireSurge(),
                        raw.minAxes(),
                        raw.allowSteppedAxes(),
                        raw.coldGapExempt(),
                        preheat,
                        raw.productBehavior()
                ));
            },
            rule -> DataResult.success(new RawRule(
                    rule.inputBlockId(),
                    rule.outputBlockId(),
                    rule.minLength(),
                    rule.requireSurge(),
                    rule.minAxes(),
                    rule.allowSteppedAxes(),
                    rule.coldGapExempt(),
                    Optional.ofNullable(rule.preheat()).map(spec -> new RawPreheat(
                            spec.minLength(), spec.maxLength(), spec.ticks(), spec.maxHold(), spec.scorchedBlockId())),
                    rule.productBehavior()
            ))
    );

    private ArcRecipeRuleCodec() {
    }
}
