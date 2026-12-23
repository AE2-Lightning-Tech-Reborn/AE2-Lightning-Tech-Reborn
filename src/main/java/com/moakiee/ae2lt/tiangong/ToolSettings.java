package com.moakiee.ae2lt.tiangong;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

public record ToolSettings(Form form, List<Form> mining, List<Form> use, double a, int b, List<String> enabled,
                           Map<String, Integer> minimum, String unsupportedForm, MeleeSettings melee) {
    public ToolSettings(Form form, List<Form> mining, List<Form> use, double a, int b, List<String> enabled) {
        this(form, mining, use, a, b, enabled, Map.of());
    }

    public ToolSettings(Form form, List<Form> mining, List<Form> use, double a, int b, List<String> enabled,
                        Map<String, Integer> minimum) {
        this(form, mining, use, a, b, enabled, minimum, "", MeleeSettings.DEFAULT);
    }

    public static final List<Form> MINING = List.of(Form.PICK, Form.AXE, Form.SHOVEL, Form.HOE, Form.SWORD, Form.SHEARS);
    public static final List<Form> USE = List.of(Form.AXE, Form.HOE, Form.SHOVEL, Form.SHEARS, Form.WRENCH);
    private static final double NETHERITE_SPEED = 9.0;
    private static final int PRECISION_A = 3;
    public static final double STEP_A = 0.001;
    public static final double BASE_A = 0.1;
    public static final int MAX_B = 200;
    private static final int LEGACY_MAX_B = 1200;
    public static final ToolSettings DEFAULT = new ToolSettings(Form.AUTO, MINING.subList(0, 5),
            USE.subList(0, 3), BASE_A, 0, List.of());

    static Codec<String> boundedString(int min, int max) {
        return Codec.STRING.comapFlatMap(
                s -> s.length() >= min && s.length() <= max
                        ? DataResult.success(s)
                        : DataResult.error(() -> "String length out of bounds [" + min + "," + max + "]: " + s.length()),
                s -> s);
    }

    static <T> Codec<List<T>> boundedList(Codec<T> element, int min, int max) {
        return element.listOf().comapFlatMap(
                list -> list.size() >= min && list.size() <= max
                        ? DataResult.success(list)
                        : DataResult.error(() -> "List size out of bounds [" + min + "," + max + "]: " + list.size()),
                list -> list);
    }

    private static final Codec<Double> COEFFICIENT = Codec.of(Codec.doubleRange(0, 1),
            Codec.PASSTHROUGH.flatMap(raw -> raw.asNumber().flatMap(ToolSettings::readCoefficient)));
    private static final Codec<Integer> FIXED = Codec.of(Codec.intRange(0, MAX_B),
            Codec.DOUBLE.flatMap(value -> value >= 0 && value <= LEGACY_MAX_B && value == Math.rint(value)
                    ? DataResult.success(Math.min(MAX_B, value.intValue())) : DataResult.error(() -> "Invalid fixed mining time")));
    private static final Codec<String> RAW_FORM = boundedString(1, 32).comapFlatMap(
            s -> s.matches("[a-z0-9_\\-]+") ? DataResult.success(s) : DataResult.error(() -> "Invalid form id: " + s),
            s -> s);

    public static final Codec<ToolSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            RAW_FORM.fieldOf("form").forGetter(ToolSettings::serializedForm),
            boundedList(RAW_FORM, 0, 16).fieldOf("mining").forGetter(t -> t.mining().stream().map(Form::getSerializedName).toList()),
            boundedList(RAW_FORM, 0, 16).fieldOf("use").forGetter(t -> t.use().stream().map(Form::getSerializedName).toList()),
            COEFFICIENT.fieldOf("a").forGetter(ToolSettings::a),
            FIXED.fieldOf("b").forGetter(ToolSettings::b),
            boundedList(boundedString(1, 160), 0, 128).fieldOf("enabled").forGetter(ToolSettings::enabled),
            Codec.unboundedMap(boundedString(1, 160), Codec.intRange(1, 255))
                    .optionalFieldOf("minimum", Map.of()).forGetter(ToolSettings::minimum),
            boundedString(0, 32).optionalFieldOf("unsupported_form", "").forGetter(ToolSettings::unsupportedForm),
            MeleeSettings.CODEC.optionalFieldOf("melee", MeleeSettings.DEFAULT).forGetter(ToolSettings::melee)
    ).apply(i, ToolSettings::fromSerialized));

    private static DataResult<Double> readCoefficient(Number number) {
        double value = number.doubleValue();
        if (!Double.isFinite(value)) return DataResult.error(() -> "Invalid mining coefficient");
        if (value >= 1 && value <= 100 && number.toString().matches("[0-9]{1,3}")) {
            return DataResult.success(Mth.clamp(quantizeA(value / 30.0), BASE_A, 1.0));
        }
        if (value == 0) return DataResult.success(0.0);
        return value > 0 && value <= 1 ? DataResult.success(Math.max(STEP_A, quantizeA(value)))
                : DataResult.error(() -> "Invalid mining coefficient");
    }

    private static Form parseKnownForm(String id) {
        for (Form f : Form.values()) {
            if (f.getSerializedName().equals(id)) return f;
        }
        return null;
    }

    private static ToolSettings fromSerialized(String formId, List<String> miningIds, List<String> useIds,
                                               double a, int b, List<String> enabled,
                                               Map<String, Integer> minimum, String unsupported, MeleeSettings melee) {
        Form known = parseKnownForm(formId);
        Form resolvedForm = known != null ? known : Form.AUTO;
        String resolvedUnsupported = known == null ? formId : (unsupported == null ? "" : unsupported);
        List<Form> resolvedMining = miningIds.stream().map(ToolSettings::parseKnownForm)
                .filter(java.util.Objects::nonNull).toList();
        List<Form> resolvedUse = useIds.stream().map(ToolSettings::parseKnownForm)
                .filter(java.util.Objects::nonNull).toList();
        return new ToolSettings(resolvedForm, resolvedMining, resolvedUse, a, b, enabled, minimum, resolvedUnsupported, melee);
    }

    public String serializedForm() {
        return hasUnsupportedForm() ? unsupportedForm : form.getSerializedName();
    }

    public boolean hasUnsupportedForm() {
        return unsupportedForm != null && !unsupportedForm.isEmpty();
    }

    public ToolSettings {
        if (!Double.isFinite(a)) throw new IllegalArgumentException("Non-finite mining coefficient");
        a = a <= 0 ? 0.0 : Math.max(STEP_A, quantizeA(a));
        b = Mth.clamp(b, 0, MAX_B);
        mining = mining.stream().filter(MINING::contains).distinct().toList();
        use = use.stream().filter(USE::contains).distinct().toList();
        enabled = enabled.stream().distinct().toList();
        var levels = new LinkedHashMap<String, Integer>();
        for (var id : enabled) {
            if (!id.startsWith("!") && minimum.containsKey(id)) levels.put(id, minimum.get(id));
        }
        minimum = Map.copyOf(levels);
        unsupportedForm = unsupportedForm == null ? "" : unsupportedForm;
        if (!unsupportedForm.isEmpty() && form != Form.AUTO) {
            unsupportedForm = "";
        }
    }

    public Form select(BlockState state) {
        if (form != Form.AUTO) return form;
        for (Form candidate : mining) {
            if (candidate.effective(state)) return candidate;
        }
        return Form.AUTO;
    }

    boolean appliesMiningTime(BlockState state) {
        if (form != Form.AUTO) return form.effective(state);
        if (mining.isEmpty()) return false;
        if (select(state) != Form.AUTO) return true;
        return !state.requiresCorrectToolForDrops() && MINING.stream().noneMatch(candidate -> candidate.effective(state));
    }

    public boolean uses(Form candidate) {
        return form == candidate || form == Form.AUTO && use.contains(candidate);
    }

    public static double quantizeA(double coefficient) {
        return BigDecimal.valueOf(Mth.clamp(coefficient, 0.0, 1.0))
                .setScale(PRECISION_A, RoundingMode.HALF_UP)
                .doubleValue();
    }

    public static double minimumA(int efficiency, boolean constant) {
        if (constant) return 0;
        if (efficiency <= 0) return BASE_A;
        double exact = 1.0 / (NETHERITE_SPEED + (double) efficiency * efficiency + 1);
        return Math.max(STEP_A, quantizeA(exact));
    }

    public static String formatA(double coefficient) {
        return BigDecimal.valueOf(coefficient).setScale(PRECISION_A, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    public static int ticks(double coefficient, int fixed, double hardness) {
        if (hardness == (float) hardness && hardness != Math.rint(hardness)) {
            hardness = Double.parseDouble(Float.toString((float) hardness));
        }
        double scaled = 30.0 * hardness * coefficient;
        double whole = Math.rint(scaled);
        if (Math.abs(scaled - whole) <= 2 * Math.ulp(scaled)) scaled = whole;
        return Math.max(1, (int) (Math.ceil(scaled) + fixed));
    }

    public int ticks(double hardness) {
        return ticks(a, b, hardness);
    }

    public ToolSettings withTime(double coefficient, int fixed) {
        return new ToolSettings(form, mining, use, coefficient, fixed, enabled, minimum, unsupportedForm, melee);
    }

    ToolSettings forMining(double lowerBound) {
        return a < lowerBound ? withTime(lowerBound, b) : this;
    }

    ToolSettings parseTime(String input, double lowerBound) {
        if (input.length() > 40) return null;
        var values = input.strip().split(" *[,，] *| +", -1);
        if (values.length != 2 || !values[0].matches("(?:[0-9]+|[0-9]*[.][0-9]{1," + PRECISION_A + "})")
                || !values[1].matches("[0-9]{1,4}")) return null;
        double raw = Double.parseDouble(values[0]);
        int fixed = Integer.parseInt(values[1]);
        if (raw < lowerBound || raw > 1 || fixed > MAX_B) return null;
        double coefficient = quantizeA(raw);
        return withTime(coefficient == Math.max(a, lowerBound) ? a : coefficient, fixed);
    }

    public ToolSettings withForm(Form next) {
        return new ToolSettings(next, mining, use, a, b, enabled, minimum, "", melee);
    }

    public ToolSettings withMelee(MeleeSettings next) {
        return new ToolSettings(form, mining, use, a, b, enabled, minimum, unsupportedForm, next);
    }

    public ToolSettings withEffects(List<String> next) {
        return new ToolSettings(form, mining, use, a, b, next, minimum, unsupportedForm, melee);
    }
}
