package com.moakiee.ae2lt.arc.engine;

import com.google.gson.*;
import com.mojang.serialization.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.stream.Stream;

import static com.moakiee.ae2lt.arc.engine.ArcProgram.*;

/** The wire format uses the same bounded, validated declarations as data packs. */
public final class ArcProgramCodec extends MapCodec<ArcProgram> {
    public static final ArcProgramCodec INSTANCE = new ArcProgramCodec();
    private static final int MAX_SIZE = 262144;
    private static final int MAX_ENTRIES = 1024;
    private static final String COMMON = "input_block on_tick factory no_factory";
    private static final String MATCH = "length_groups ingredients match require_surge priority ticks min_mse max_mse on_commit";

    private ArcProgramCodec() {}

    @Override
    public <T> Stream<T> keys(DynamicOps<T> ops) {
        return Arrays.stream((COMMON + " state_machine output_block " + MATCH).split(" ")).map(ops::createString);
    }

    @Override
    public <T> DataResult<ArcProgram> decode(DynamicOps<T> ops, MapLike<T> input) {
        try {
            JsonObject root = new JsonObject();
            input.entries().forEach(pair -> {
                var k = ops.getStringValue(pair.getFirst()).getOrThrow(false, message -> { throw new IllegalArgumentException(message); });
                if (!k.equals("type") && !k.equals("conditions")) {
                    var value = pair.getSecond();
                    root.add(k, value instanceof JsonElement j ? j : ops.convertTo(JsonOps.INSTANCE, value));
                }
            });
            return DataResult.success(parse(root, false));
        } catch (RuntimeException ex) {
            return DataResult.error(() -> "arc_processing " + ex.getMessage());
        }
    }

    @Override
    public <T> RecordBuilder<T> encode(ArcProgram program, DynamicOps<T> ops, RecordBuilder<T> builder) {
        JsonParser.parseString(program.source()).getAsJsonObject().entrySet()
                .forEach(e -> builder.add(e.getKey(), encodeValue(ops, e.getValue())));
        return builder;
    }

    private static <T> T encodeValue(DynamicOps<T> ops, JsonElement value) {
        // JsonOps' map stream maps JSON null to Java null, losing explicit empty targets.
        if (value.isJsonNull()) return ops.empty();
        if (value.isJsonObject()) {
            return ops.createMap(value.getAsJsonObject().entrySet().stream().map(e ->
                    com.mojang.datafixers.util.Pair.of(ops.createString(e.getKey()), encodeValue(ops, e.getValue()))));
        }
        if (value.isJsonArray()) {
            return ops.createList(value.getAsJsonArray().asList().stream().map(v -> encodeValue(ops, v)));
        }
        return JsonOps.INSTANCE.convertTo(ops, value);
    }

    public static void write(FriendlyByteBuf buf, ArcProgram program) {
        buf.writeBoolean(program.pureScript());
        buf.writeUtf(program.source(), MAX_SIZE);
    }

    public static ArcProgram read(FriendlyByteBuf buf) {
        boolean script = buf.readBoolean();
        return parse(JsonParser.parseString(buf.readUtf(MAX_SIZE)).getAsJsonObject(), script);
    }

    public static ArcProgram parse(JsonObject root, boolean script) {
        String source = root.toString();
        require(source.length() <= MAX_SIZE, "definition too large");
        var input = id(root.get("input_block"), "input_block", false);
        var tick = callback(root, "on_tick");
        boolean disabled = bool(root, "no_factory");
        require(!root.has("no_factory") || disabled && !root.has("factory"), "no_factory must be true and excludes factory");
        List<Order> orders = new ArrayList<>();
        if (root.has("factory")) {
            for (var entry : array(root.get("factory"), "factory", 1, MAX_ENTRIES)) {
                JsonObject spec = object(entry, "factory");
                fields(spec, "inputs outputs energy highVoltage extremeHighVoltage");
                orders.add(new Order(amounts(spec, "inputs"), amounts(spec, "outputs"),
                        cost(spec, "energy"), cost(spec, "highVoltage"), cost(spec, "extremeHighVoltage")));
            }
        }
        if (script) {
            fields(root, COMMON + " on_commit");
            var commit = callback(root, "on_commit");
            require(tick != null || commit != null, "script requires on_tick or on_commit");
            return new ArcProgram(input, null, Map.of(), Map.of(), tick, commit, orders, disabled, false, source);
        }
        Map<String, Stage> stages = new LinkedHashMap<>();
        Map<String, ResourceLocation> results = new LinkedHashMap<>();
        String initial;
        if (root.has("state_machine")) {
            fields(root, COMMON + " state_machine");
            var machine = object(root.get("state_machine"), "state_machine");
            fields(machine, "initial states results");
            initial = string(machine.get("initial"), "initial");
            var states = object(machine.get("states"), "states");
            require(states.has(initial) && states.size() <= MAX_ENTRIES, "invalid initial or states");
            if (machine.has("results")) {
                var ends = object(machine.get("results"), "results");
                require(ends.size() <= MAX_ENTRIES, "too many results");
                ends.entrySet().forEach(e -> {
                    require(!e.getKey().isBlank() && !states.has(e.getKey()), "duplicate or empty result " + e.getKey());
                    results.put(e.getKey(), id(e.getValue(), "results." + e.getKey(), false));
                });
            }
            for (var entry : states.entrySet()) {
                String name = entry.getKey();
                require(!name.isBlank(), "empty state");
                var state = object(entry.getValue(), name);
                fields(state, "max_hold timeout transitions");
                var list = new ArrayList<Transition>();
                var special = EnumSet.noneOf(Kind.class);
                int hold = 0;
                for (var raw : array(state.get("transitions"), name + ".transitions", 1, MAX_ENTRIES)) {
                    try {
                        var t = transition(object(raw, "transition"), list.size(), false);
                        require(t.kind() == Kind.NORMAL || special.add(t.kind()), "duplicate " + t.kind());
                        hold = Math.max(hold, t.axisHold());
                        list.add(t);
                    } catch (RuntimeException ex) {
                        throw new IllegalArgumentException(name + ".transitions[" + list.size() + "] " + ex.getMessage(), ex);
                    }
                }
                stages.put(name, new Stage(integer(state, "max_hold", hold, 0),
                        state.has("timeout") ? string(state.get("timeout"), "timeout") : initial, list));
            }
        } else {
            fields(root, COMMON + " output_block " + MATCH);
            initial = "initial";
            results.put("formed", id(root.get("output_block"), "output_block", false));
            stages.put(initial, new Stage(0, initial, List.of(transition(root, 0, true))));
        }
        var program = new ArcProgram(input, initial, stages, results, tick, null, orders, disabled, root.has("state_machine"), source);
        boolean scripted = program.scripted();
        stages.forEach((name, state) -> {
            require(program.knownTarget(state.timeout()), name + ".timeout " + state.timeout());
            for (var t : state.transitions()) {
                String path = name + ".transitions[" + t.index() + "]";
                require(program.knownTarget(t.next()), path + ".next " + t.next());
                require(!scripted || t.axisHold() == 0, path + ".axis_hold_ticks cannot use callbacks");
            }
        });
        return program;
    }

    private static Transition transition(JsonObject o, int index, boolean simple) {
        Kind kind = bool(o, "idle") ? Kind.IDLE : bool(o, "fallback") ? Kind.FALLBACK : Kind.NORMAL;
        if (!simple) {
            fields(o, "next ticks on_commit " + switch (kind) {
                case NORMAL -> MATCH + " axis_hold_ticks";
                case IDLE -> "idle";
                case FALLBACK -> "fallback";
            });
        }
        var groups = new ArrayList<Group>();
        if (kind == Kind.NORMAL) {
            for (var raw : array(o.get("length_groups"), "length_groups", 1, 3)) {
                JsonObject g = raw.isJsonObject() ? raw.getAsJsonObject() : null;
                if (g != null) fields(g, "length ingredients");
                var values = array(g == null ? raw : g.get("length"), "length", 1, 3);
                int min = length(values.get(0));
                int max = values.size() == 1 ? ArcConstants.MAX_RAY_STEPS - 1 : length(values.get(values.size() - 1));
                int perfect = values.size() == 3 ? length(values.get(1)) : 0;
                require(min <= max && (perfect == 0 || min <= perfect && perfect <= max), "invalid length " + values);
                groups.add(new Group(min, perfect, max, g == null ? List.of() : columns(g)));
            }
        }
        int ticks = integer(o, "ticks", 1, 1);
        int hold = integer(o, "axis_hold_ticks", 0, 0);
        require(hold == 0 || groups.size() >= 2 && ticks == 1, "invalid axis_hold_ticks");
        String match = o.has("match") ? string(o.get("match"), "match") : "exact";
        require(match.equals("exact") || match.equals("contains"), "invalid match");
        double low = mse(o, "min_mse", 0), high = mse(o, "max_mse", Double.POSITIVE_INFINITY);
        require(low <= high && (!(o.has("min_mse") || o.has("max_mse"))
                || groups.stream().anyMatch(g -> g.perfect() > 0)), "invalid min_mse/max_mse");
        String next = simple ? "formed" : !o.has("next") || o.get("next").isJsonNull() ? null : string(o.get("next"), "next");
        return new Transition(index, kind, groups, columns(o), match.equals("contains"), bool(o, "require_surge"),
                low, high, integer(o, "priority", 0, Integer.MIN_VALUE), ticks, hold, next, callback(o, "on_commit"));
    }

    public static List<Column> columns(JsonObject o) {
        if (!o.has("ingredients")) return List.of();
        var rows = array(o.get("ingredients"), "ingredients", 2, 2);
        var first = array(rows.get(0), "ingredients[0]", 1, MAX_ENTRIES);
        var second = array(rows.get(1), "ingredients[1]", 0, first.size());
        List<Column> list = new ArrayList<>();
        for (int i = 0; i < first.size(); i++) {
            int j = i + second.size() - first.size();
            list.add(new Column(id(first.get(i), "ingredients[0]", false),
                    j < 0 ? AIR : id(second.get(j), "ingredients[1]", true)));
        }
        return list;
    }

    private static List<Amount> amounts(JsonObject spec, String key) {
        List<Amount> list = new ArrayList<>();
        long total = 0;
        for (var el : array(spec.get(key), key, 1, key.equals("inputs") ? 32 : 8)) {
            String[] parts = string(el, key).split("x\\s+", 2);
            long count = parts.length == 1 ? 1 : Long.parseLong(parts[0]);
            require(count > 0, "factory." + key + " count");
            total = Math.addExact(total, count);
            list.add(new Amount(id(new JsonPrimitive(parts[parts.length - 1]), key, false), count));
        }
        return list;
    }

    private static Long cost(JsonObject o, String key) {
        if (!o.has(key)) return null;
        long value = whole(o.get(key), key);
        require(value >= 0, key);
        return value;
    }

    private static ResourceLocation callback(JsonObject o, String key) {
        return o.has(key) ? id(o.get(key), key, true) : null;
    }

    private static ResourceLocation id(JsonElement e, String key, boolean air) {
        String s = string(e, key);
        var id = ResourceLocation.tryParse(s);
        require(id != null && !id.getPath().isEmpty() && (air || !AIR.equals(id)), "invalid " + key + " " + s);
        return id;
    }

    private static void fields(JsonObject o, String allowed) {
        var keys = Arrays.asList(allowed.split(" "));
        for (var k : o.keySet()) require(keys.contains(k), "unexpected field " + k);
    }

    private static JsonObject object(JsonElement v, String k) {
        require(v != null && v.isJsonObject(), k + " must be an object");
        return v.getAsJsonObject();
    }

    private static JsonArray array(JsonElement v, String k, int min, int max) {
        require(v != null && v.isJsonArray(), k + " must be an array");
        var a = v.getAsJsonArray();
        require(a.size() >= min && a.size() <= max, k + " size outside " + min + ".." + max);
        return a;
    }

    private static String string(JsonElement v, String k) {
        require(v instanceof JsonPrimitive p && p.isString() && !p.getAsString().isBlank(), k + " requires a name");
        return v.getAsString();
    }

    private static boolean bool(JsonObject o, String k) {
        if (!o.has(k)) return false;
        require(o.get(k) instanceof JsonPrimitive p && p.isBoolean(), k + " must be boolean");
        return o.get(k).getAsBoolean();
    }

    private static long whole(JsonElement v, String k) {
        require(v instanceof JsonPrimitive p && p.isNumber(), k + " must be an integer");
        try {
            return v.getAsBigDecimal().longValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException(k + " must be an integer within range", ex);
        }
    }

    private static int length(JsonElement v) {
        long n = whole(v, "length");
        require(n > 0 && n < ArcConstants.MAX_RAY_STEPS, "length outside physical range");
        return (int) n;
    }

    private static int integer(JsonObject o, String k, int fallback, int min) {
        if (!o.has(k)) return fallback;
        long n = whole(o.get(k), k);
        require(n >= min && n <= Integer.MAX_VALUE, k + " out of range");
        return (int) n;
    }

    private static double mse(JsonObject o, String k, double fallback) {
        if (!o.has(k)) return fallback;
        require(o.get(k) instanceof JsonPrimitive p && p.isNumber(), k);
        double n = o.get(k).getAsDouble();
        require(Double.isFinite(n) && n >= 0, k);
        return n;
    }

    private static void require(boolean valid, String error) {
        if (!valid) throw new IllegalArgumentException(error);
    }
}
