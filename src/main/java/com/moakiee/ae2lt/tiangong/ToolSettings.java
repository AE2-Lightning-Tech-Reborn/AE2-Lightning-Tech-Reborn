package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;

public record ToolSettings(Form form, List<Form> mining, List<Form> use, int a, int b, List<String> enabled,
                           Map<String, Integer> minimum) {
    public ToolSettings(Form form, List<Form> mining, List<Form> use, int a, int b, List<String> enabled) {
        this(form, mining, use, a, b, enabled, Map.of());
    }

    public static final List<Form> MINING = List.of(Form.PICK, Form.AXE, Form.SHOVEL, Form.HOE, Form.SWORD, Form.SHEARS);
    public static final List<Form> USE = List.of(Form.AXE, Form.HOE, Form.SHOVEL, Form.SHEARS, Form.WRENCH);
    public static final ToolSettings DEFAULT = new ToolSettings(Form.AUTO, MINING.subList(0, 5),
            USE.subList(0, 3), 2, 0, List.of());
    private static final Codec<Form> FORM = StringRepresentable.fromEnum(Form::values);
    public static final Codec<ToolSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            FORM.fieldOf("form").forGetter(ToolSettings::form),
            FORM.listOf(0, MINING.size()).fieldOf("mining").forGetter(ToolSettings::mining),
            FORM.listOf(0, USE.size()).fieldOf("use").forGetter(ToolSettings::use),
            Codec.intRange(0, 100).fieldOf("a").forGetter(ToolSettings::a),
            Codec.intRange(0, 1200).fieldOf("b").forGetter(ToolSettings::b),
            Codec.string(1, 160).listOf(0, 128).fieldOf("enabled").forGetter(ToolSettings::enabled),
            Codec.unboundedMap(Codec.string(1, 160), Codec.intRange(1, 255))
                    .optionalFieldOf("minimum", Map.of()).forGetter(ToolSettings::minimum)
    ).apply(i, ToolSettings::new));

    public ToolSettings {
        mining = mining.stream().filter(MINING::contains).distinct().toList();
        use = use.stream().filter(USE::contains).distinct().toList();
        enabled = enabled.stream().distinct().toList();
        var levels = new LinkedHashMap<String, Integer>();
        for (var id : enabled) {
            if (!id.startsWith("!") && minimum.containsKey(id)) levels.put(id, minimum.get(id));
        }
        minimum = Map.copyOf(levels);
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

    /** Constant mining takes at least two ticks, so it never breaks every block in a single tick. */
    public static int ticks(int a, int b, double hardness) {
        return Math.max(a == 0 ? 2 : 1, (int) Math.ceil(hardness * a + b));
    }

    public int ticks(double hardness) {
        return ticks(a, b, hardness);
    }

    public ToolSettings withForm(Form next) {
        return new ToolSettings(next, mining, use, a, b, enabled, minimum);
    }

    public ToolSettings withEffects(List<String> next) {
        return new ToolSettings(form, mining, use, a, b, next, minimum);
    }
}
