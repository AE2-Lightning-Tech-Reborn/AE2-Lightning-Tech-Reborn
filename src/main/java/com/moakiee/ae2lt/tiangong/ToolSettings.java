package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;

public record ToolSettings(Form form, List<Form> mining, List<Form> use, int a, int b, List<String> enabled,
                           Map<String, Integer> minimum, String unsupportedForm) {
    public ToolSettings(Form form, List<Form> mining, List<Form> use, int a, int b, List<String> enabled) {
        this(form, mining, use, a, b, enabled, Map.of(), "");
    }

    public ToolSettings(Form form, List<Form> mining, List<Form> use, int a, int b, List<String> enabled,
                        Map<String, Integer> minimum) {
        this(form, mining, use, a, b, enabled, minimum, "");
    }

    public static final List<Form> MINING = List.of(Form.PICK, Form.AXE, Form.SHOVEL, Form.HOE, Form.SWORD, Form.SHEARS);
    public static final List<Form> USE = List.of(Form.AXE, Form.HOE, Form.SHOVEL, Form.SHEARS, Form.WRENCH);
    public static final ToolSettings DEFAULT = new ToolSettings(Form.AUTO, MINING.subList(0, 5),
            USE.subList(0, 3), 2, 0, List.of());
    private static final Codec<Form> FORM = StringRepresentable.fromEnum(Form::values);
    private static final Codec<String> RAW_FORM = Codec.string(1, 32).validate(s ->
            s.matches("[a-z0-9_\\-]+") ? DataResult.success(s) : DataResult.error(() -> "Invalid form id: " + s));

    public static final Codec<ToolSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            RAW_FORM.fieldOf("form").forGetter(ToolSettings::serializedForm),
            RAW_FORM.listOf(0, 16).fieldOf("mining").forGetter(t -> t.mining().stream().map(Form::getSerializedName).toList()),
            RAW_FORM.listOf(0, 16).fieldOf("use").forGetter(t -> t.use().stream().map(Form::getSerializedName).toList()),
            Codec.intRange(0, 100).fieldOf("a").forGetter(ToolSettings::a),
            Codec.intRange(0, 1200).fieldOf("b").forGetter(ToolSettings::b),
            Codec.string(1, 160).listOf(0, 128).fieldOf("enabled").forGetter(ToolSettings::enabled),
            Codec.unboundedMap(Codec.string(1, 160), Codec.intRange(1, 255))
                    .optionalFieldOf("minimum", Map.of()).forGetter(ToolSettings::minimum),
            Codec.string(0, 32).optionalFieldOf("unsupported_form", "").forGetter(ToolSettings::unsupportedForm)
    ).apply(i, ToolSettings::fromSerialized));

    private static Form parseKnownForm(String id) {
        for (Form f : Form.values()) {
            if (f.getSerializedName().equals(id)) return f;
        }
        return null;
    }

    private static ToolSettings fromSerialized(String formId, List<String> miningIds, List<String> useIds,
                                               int a, int b, List<String> enabled,
                                               Map<String, Integer> minimum, String unsupported) {
        Form known = parseKnownForm(formId);
        Form resolvedForm = known != null ? known : Form.AUTO;
        String resolvedUnsupported = known == null ? formId : (unsupported == null ? "" : unsupported);
        List<Form> resolvedMining = miningIds.stream().map(ToolSettings::parseKnownForm)
                .filter(java.util.Objects::nonNull).toList();
        List<Form> resolvedUse = useIds.stream().map(ToolSettings::parseKnownForm)
                .filter(java.util.Objects::nonNull).toList();
        return new ToolSettings(resolvedForm, resolvedMining, resolvedUse, a, b, enabled, minimum, resolvedUnsupported);
    }

    public String serializedForm() {
        return hasUnsupportedForm() ? unsupportedForm : form.getSerializedName();
    }

    public boolean hasUnsupportedForm() {
        return unsupportedForm != null && !unsupportedForm.isEmpty();
    }

    public ToolSettings {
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

    public boolean uses(Form candidate) {
        return form == candidate || form == Form.AUTO && use.contains(candidate);
    }

    public static int ticks(int a, int b, double hardness) {
        return Math.max(1, (int) Math.ceil(hardness * a + b));
    }

    public int ticks(double hardness) {
        return ticks(a, b, hardness);
    }

    public ToolSettings withForm(Form next) {
        return new ToolSettings(next, mining, use, a, b, enabled, minimum, "");
    }

    public ToolSettings withEffects(List<String> next) {
        return new ToolSettings(form, mining, use, a, b, next, minimum, unsupportedForm);
    }
}
