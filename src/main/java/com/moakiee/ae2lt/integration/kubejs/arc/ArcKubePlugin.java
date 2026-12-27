package com.moakiee.ae2lt.integration.kubejs.arc;

import com.google.gson.*;
import com.moakiee.ae2lt.arc.recipe.ArcScripts;
import dev.latvian.mods.kubejs.core.LevelKJS;
import dev.latvian.mods.kubejs.core.RecipeManagerKJS;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.recipe.RecipesKubeEvent;
import dev.latvian.mods.kubejs.script.BindingRegistry;
import dev.latvian.mods.kubejs.script.ScriptManager;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.latvian.mods.kubejs.util.WrappedJS;
import dev.latvian.mods.rhino.*;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/** KubeJS 2101.7 integration. This class is loaded exclusively by the optional plugin loader. */
public final class ArcKubePlugin implements KubeJSPlugin {
    @Override
    public void beforeScriptsLoaded(ScriptManager manager) {
        if (manager.scriptType == ScriptType.SERVER) ArcScripts.reset();
    }

    @Override
    public void registerBindings(BindingRegistry bindings) {
        if (bindings.type() == ScriptType.SERVER) bindings.add("ArcEvents", new Events(bindings.context().factory));
    }

    public record Events(ContextFactory factory) {
        public void onTick(String id, Function function) { register(factory, true, ResourceLocation.parse(id), function); }
        public void onCommit(String id, Function function) { register(factory, false, ResourceLocation.parse(id), function); }
    }

    @Override
    public void beforeRecipeLoading(RecipesKubeEvent event, RecipeManagerKJS manager, Map<ResourceLocation, JsonElement> json) {
        var functions = event.getRecipes();
        var original = functions.get("ae2lt");
        functions.put("ae2lt", new Namespace(original instanceof Function fn ? fn : null));
    }

    private static final class Namespace extends BaseFunction implements WrappedJS {
        private final Function original;

        Namespace(Function original) { this.original = original; }

        @Override public Object get(Context cx, String name, Scriptable start) {
            if ("arc".equals(name)) return new BaseFunction() {
                @Override public Object call(Context context, Scriptable scope, Scriptable self, Object[] args) {
                    if (args.length != 1) throw new IllegalArgumentException("arc(input_block)");
                    return context.javaToJS(new Builder(context.factory, ResourceLocation.parse(args[0].toString())), scope);
                }
            };
            return original == null ? super.get(cx, name, start) : original.get(cx, name, original);
        }

        @Override public Object call(Context cx, Scriptable scope, Scriptable self, Object[] args) {
            return original == null ? super.call(cx, scope, self, args) : original.call(cx, scope, self, args);
        }
    }

    public static final class Builder {
        private final ContextFactory factory;
        private final JsonObject definition = new JsonObject();
        private final ResourceLocation id;

        Builder(ContextFactory factory, ResourceLocation input) {
            this.factory = factory;
            definition.addProperty("input_block", input.toString());
            id = ArcScripts.declare(input, definition);
        }

        public Builder onTick(Function fn) { return bind(true, fn); }
        public Builder onCommit(Function fn) { return bind(false, fn); }

        private Builder bind(boolean tick, Function fn) {
            register(factory, tick, id, fn);
            definition.addProperty(tick ? "on_tick" : "on_commit", id.toString());
            return this;
        }

        public Builder no_factory() {
            definition.addProperty("no_factory", true);
            return this;
        }

        public Builder factory(Object spec) {
            if (!definition.has("factory")) definition.add("factory", new JsonArray());
            definition.getAsJsonArray("factory").add(data(factory.enter(), spec, 0));
            return this;
        }
    }

    private static void register(ContextFactory factory, boolean tick, ResourceLocation id, Function fn) {
        ArcScripts.register(tick, id, (state, snapshot, access, level, pos) -> {
            Context cx = factory.enter();
            Scriptable scope = fn.getParentScope();
            var arc = (ScriptableObject) value(cx, scope, snapshot);
            arc.put(cx, "testIngredients", arc, new BaseFunction() {
                @Override public Object call(Context context, Scriptable s, Scriptable self, Object[] args) {
                    return context.newArray(s, access.test(data(context, args[0], 0)).toArray());
                }
            });
            if (!tick) arc.put(cx, "convertIngredients", arc, new BaseFunction() {
                @Override public Object call(Context context, Scriptable s, Scriptable self, Object[] args) {
                    return access.convert(data(context, args[0], 0), args[1].toString());
                }
            });
            for (String key : new String[]{"hits", "last"}) freeze(cx, arc.get(cx, key, arc));
            arc.sealObject(cx);
            Object input = value(cx, scope, JsonParser.parseString(state));
            Object[] args = tick ? new Object[]{input, arc} : new Object[]{input, arc,
                    cx.javaToJS(((LevelKJS) level).kjs$getBlock(pos), scope)};
            return data(cx, cx.callSync(fn, scope, scope, args), 0);
        });
    }

    private static void freeze(Context cx, Object value) {
        if (value instanceof ScriptableObject o) {
            for (var key : o.getIds(cx)) {
                freeze(cx, key instanceof Number n ? o.get(cx, n.intValue(), o) : o.get(cx, key.toString(), o));
            }
            o.sealObject(cx);
        }
    }

    private static Object value(Context cx, Scriptable scope, JsonElement element) {
        if (element.isJsonNull()) return null;
        if (element.isJsonArray()) return cx.newArray(scope,
                element.getAsJsonArray().asList().stream().map(e -> value(cx, scope, e)).toArray());
        if (element.isJsonObject()) {
            var object = cx.newObject(scope);
            element.getAsJsonObject().entrySet().forEach(e -> object.put(cx, e.getKey(), object, value(cx, scope, e.getValue())));
            return object;
        }
        var p = element.getAsJsonPrimitive();
        if (p.isBoolean()) return p.getAsBoolean();
        if (p.isNumber()) return p.getAsDouble();
        return p.getAsString();
    }

    private static JsonElement data(Context cx, Object value, int depth) {
        if (depth > 32) throw new IllegalArgumentException("Arc data is cyclic or too deep");
        if (value == null) return JsonNull.INSTANCE;
        if (value instanceof Boolean b) return new JsonPrimitive(b);
        if (value instanceof Number n && Double.isFinite(n.doubleValue())) return new JsonPrimitive(n);
        if (value instanceof CharSequence s) return new JsonPrimitive(s.toString());
        if (value instanceof NativeArray a && a.getLength() <= 4096) {
            var result = new JsonArray();
            for (int i = 0; i < a.getLength(); i++) result.add(data(cx, a.get(cx, i, a), depth + 1));
            return result;
        }
        if (value instanceof NativeObject o) {
            var result = new JsonObject();
            for (var key : o.getIds(cx)) {
                var item = key instanceof Number n ? o.get(cx, n.intValue(), o) : o.get(cx, key.toString(), o);
                result.add(key.toString(), data(cx, item, depth + 1));
            }
            return result;
        }
        throw new IllegalArgumentException("Expected serializable arc data, got " + value.getClass().getSimpleName());
    }
}
