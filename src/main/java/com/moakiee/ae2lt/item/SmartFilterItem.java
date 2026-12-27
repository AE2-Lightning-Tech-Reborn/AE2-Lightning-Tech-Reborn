package com.moakiee.ae2lt.item;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.*;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.item.SmartFilterTree.Node;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.thunderbolt.core.util.FastWildcardMatcher;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

/** Owns the full rule document. Deliberately not an ICellWorkbenchItem: vanilla copy mode is lossy. */
@EventBusSubscriber(modid = "ae2lt")
public final class SmartFilterItem extends Item implements ImportFilter, appeng.api.implementations.menuobjects.IMenuItem {
    @Override public com.moakiee.ae2lt.menu.SmartFilterMenu.Host getMenuHost(
            net.minecraft.world.entity.player.Player player, appeng.menu.locator.ItemMenuHostLocator locator,
            net.minecraft.world.phys.BlockHitResult hit) {
        return new com.moakiee.ae2lt.menu.SmartFilterMenu.Host(this, player, locator);
    }
    @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        if (!level.isClientSide()) appeng.menu.MenuOpener.open(com.moakiee.ae2lt.menu.SmartFilterMenu.TYPE,
                player, appeng.menu.locator.MenuLocators.forHand(player,hand));
        return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide());
    }

    private static volatile int tagEpoch;
    public static int epoch() { return tagEpoch; }
    public SmartFilterItem(Properties properties) { super(properties); }
    @SubscribeEvent public static void reloaded(TagsUpdatedEvent event) { tagEpoch++; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                List<net.minecraft.network.chat.Component> tooltip,
                                net.minecraft.world.item.TooltipFlag flag) {
        try {
            var tree = SmartFilterTree.read(document(stack));
            if (tree.leaves == 0) {
                tooltip.add(net.minecraft.network.chat.Component.translatable("ae2lt.panel.allowAll")
                        .withStyle(net.minecraft.ChatFormatting.AQUA));
            } else {
                tooltip.add(net.minecraft.network.chat.Component.translatable("ae2lt.panel.ruleSummary",
                        tree.nodes.size() - 1, tree.leaves).withStyle(net.minecraft.ChatFormatting.GREEN));
                var match = tree.fuzzy == null ? net.minecraft.network.chat.Component.translatable("ae2lt.panel.exact")
                        : tree.fuzzy == FuzzyMode.IGNORE_ALL ? net.minecraft.network.chat.Component.translatable("ae2lt.panel.allDamage")
                        : net.minecraft.network.chat.Component.literal("≈ " + tree.fuzzy.name().replace("PERCENT_", "") + "%");
                tooltip.add(match.withStyle(net.minecraft.ChatFormatting.GRAY));
            }
        } catch (IllegalArgumentException invalid) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("ae2lt.panel.invalid")
                    .withStyle(net.minecraft.ChatFormatting.RED));
        }
        tooltip.add(net.minecraft.network.chat.Component.translatable("ae2lt.panel.clickRight")
                .append(" · ").append(net.minecraft.network.chat.Component.translatable("ae2lt.panel.openFilter"))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    public static CompoundTag document(ItemStack stack) {
        var data = stack.get(ModDataComponents.SMART_FILTER.get());
        if (data != null) return data.copyTag();
        var empty = new CompoundTag();
        empty.putInt("version", 2);
        empty.put("rules", new ListTag());
        return empty;
    }

    @Override public Rules compile(ItemStack stack, HolderLookup.Provider registries) {
        return compile(document(stack), registries);
    }

    public static Rules compile(CompoundTag data, HolderLookup.Provider registries) {
        try {
            return evaluate(SmartFilterTree.read(data), registries).rules();
        } catch (RuntimeException invalid) { return Rules.INVALID; }
    }

    /** A menu keeps the individual plans for previews. Machines retain just the root matcher. */
    public static final class Evaluation {
        private final Plan[] plans;
        private final Rules rules;

        private Evaluation(Plan[] plans, Rules rules) {
            this.plans = plans;
            this.rules = rules;
        }

        public Rules rules() { return rules; }
        public boolean hit(int index, AEKey sample) {
            return index == 0 ? rules.matcher().test(sample) : plans[index].bind(sample).test(sample);
        }
    }

    public static Evaluation evaluate(SmartFilterTree tree, HolderLookup.Provider registries) {
        var compiler = new Compiler(tree, registries);
        try {
            if (tree.leaves == 0) return new Evaluation(compiler.plans, Rules.ALL);
            var top = tree.root.children.getFirst();
            var plan = compiler.compile(top);
            var keys = compiler.whitelist;
            var rules = keys != null ? new Rules(keys, false, keys::contains)
                    : new Rules(Set.of(), false, new Compiled(plan, compiler.tagged));
            return new Evaluation(compiler.plans, rules);
        } catch (RuntimeException invalid) {
            return new Evaluation(compiler.plans, Rules.INVALID);
        }
    }

    private static final Predicate<AEKey> YES = key -> true, NO = key -> false;

    /** Bind ID and tag checks once per primary key. The remaining expression only reads
     * variant data, and never expands AND/OR combinations into a cross product. */
    @FunctionalInterface
    private interface Plan {
        Predicate<AEKey> bind(AEKey key);
    }

    private static Plan combine(List<Plan> children, boolean and) {
        if (children.size() == 1) return children.getFirst();
        var stop = and ? NO : YES;
        var skip = and ? YES : NO;
        return key -> {
            List<Predicate<AEKey>> remaining = null;
            for (var child : children) {
                var check = child.bind(key);
                if (check == stop) return stop;
                if (check == skip) continue;
                if (remaining == null) remaining = new ArrayList<>();
                remaining.add(check);
            }
            if (remaining == null) return skip;
            if (remaining.size() == 1) return remaining.getFirst();
            var tests = remaining;
            return candidate -> {
                for (int i = 0; i < tests.size(); i++) if (tests.get(i).test(candidate) != and) return !and;
                return and;
            };
        };
    }

    private static final class Compiler {
        final HolderLookup.Provider registries;
        final FuzzyMode fuzzy;
        final Plan[] plans;
        Set<AEKey> whitelist;
        int cost;
        boolean tagged;

        Compiler(SmartFilterTree tree, HolderLookup.Provider registries) {
            this.registries = registries;
            fuzzy = tree.fuzzy;
            plans = new Plan[tree.nodes.size()];
        }

        Plan compile(Node node) {
            var row = node.row;
            String field = row.getString("field");
            boolean fluid = row.getBoolean("fluid");
            if (field.length() > 160 || row.getString("value").length() > 192) throw new IllegalArgumentException();
            Plan plan = switch (node.kind) {
                case "and", "or" -> branch(node);
                case "not" -> {
                    var child = compile(node.children.getFirst());
                    yield key -> {
                        var test = child.bind(key);
                        return test == YES ? NO : test == NO ? YES : test.negate();
                    };
                }
                case "sample" -> {
                    var sample = sample(node);
                    if (node.depth == 1 && fuzzy == null) whitelist = Set.of(sample);
                    cost++;
                    yield samplePlan(sample, fuzzy);
                }
                case "id", "tag" -> {
                    if (node.kind.equals("tag") && field.startsWith("#")) field = field.substring(1);
                    if (!FastWildcardMatcher.isValidPattern(field) || !field.equals(field.strip()))
                        throw new IllegalArgumentException();
                    var matcher = FastWildcardMatcher.compile(List.of(field));
                    Predicate<AEKey> match;
                    if (node.kind.equals("id")) match = key -> matcher.matches(key.getId().toString());
                    else {
                        tagged = true;
                        var members = new HashSet<Object>();
                        var registry = fluid ? BuiltInRegistries.FLUID : BuiltInRegistries.ITEM;
                        long matches = registry.getTags().filter(pair -> matcher.matches(pair.getFirst().location().toString()))
                                .peek(pair -> pair.getSecond().forEach(holder -> members.add(holder.value()))).count();
                        if (matches == 0 && !field.contains("*") && !field.contains("?")) throw new IllegalArgumentException();
                        match = key -> members.contains(key.getPrimaryKey());
                        cost += 16;
                    }
                    cost += 1 + field.length() / 16;
                    yield key -> applies(key, fluid) && match.test(key) ? YES : NO;
                }
                case "component", "nbt" -> {
                    var predicate = fieldPredicate(row, field, node.kind.equals("nbt"), registries);
                    cost += 4 + field.length() / 8;
                    yield key -> applies(key, fluid) ? predicate : NO;
                }
                default -> throw new IllegalArgumentException();
            };
            if (cost > 4096) throw new IllegalArgumentException();
            return plans[node.index] = plan;
        }

        private static Plan samplePlan(AEKey sample, FuzzyMode fuzzy) {
            Predicate<AEKey> test = key -> key.equals(sample) || fuzzy != null && key.fuzzyEquals(sample, fuzzy);
            return key -> test;
        }

        private AEKey sample(Node node) {
            var key = Objects.requireNonNull(AEKey.fromTagGeneric(registries, node.row.getCompound("sample")));
            if (key instanceof AEItemKey item && item.getItem() instanceof ImportFilter) throw new IllegalArgumentException();
            return key;
        }

        private Plan branch(Node node) {
            boolean and = node.kind.equals("and");
            var children = new ArrayList<Plan>();
            var samples = new HashSet<AEKey>();
            for (var child : node.children) {
                if (and || !child.kind.equals("sample")) children.add(compile(child));
                else {
                    var sample = sample(child);
                    samples.add(sample);
                    if (fuzzy != null) cost++;
                    plans[child.index] = samplePlan(sample, fuzzy);
                }
            }
            if (!samples.isEmpty()) {
                if (fuzzy == null) {
                    var keys = Set.copyOf(samples);
                    if (node.depth == 1 && children.isEmpty()) whitelist = keys;
                    Predicate<AEKey> test = keys::contains;
                    children.add(key -> test);
                } else {
                    var mode = fuzzy;
                    Map<Object, List<AEKey>> index = new IdentityHashMap<>();
                    for (var sample : samples) index.computeIfAbsent(sample.getPrimaryKey(), k -> new ArrayList<>()).add(sample);
                    children.add(key -> {
                        var candidates = index.get(key.getPrimaryKey());
                        if (candidates == null) return NO;
                        return candidate -> {
                            for (var sample : candidates) if (candidate.fuzzyEquals(sample, mode)) return true;
                            return false;
                        };
                    });
                }
            }
            return combine(children, and);
        }
    }

    private static boolean applies(AEKey key, boolean fluid) {
        return fluid ? key instanceof AEFluidKey : key instanceof AEItemKey;
    }

    private static Predicate<AEKey> fieldPredicate(CompoundTag row, String name, boolean nbt, HolderLookup.Provider access) {
        var type = nbt ? DataComponents.CUSTOM_DATA : Objects.requireNonNull(
                BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(name)));
        var path = nbt ? path(name) : List.of();
        java.util.function.Function<AEKey, Object> read = key -> {
            Object value = key.get(type);
            if (!nbt || !(value instanceof CustomData custom)) return value;
            Tag cursor = custom.getUnsafe();
            for (var segment : path) {
                if (segment instanceof Integer i && cursor instanceof CollectionTag<?> list && i < list.size()) cursor = list.get(i);
                else if (segment instanceof String s && cursor instanceof CompoundTag tag) cursor = tag.get(s);
                else return null;
            }
            return cursor;
        };
        String value = row.getString("value");
        return switch (row.getString("op")) {
            case "exists" -> key -> read.apply(key) != null;
            case "missing" -> key -> read.apply(key) == null;
            case "enchanted" -> key -> read.apply(key) instanceof ItemEnchantments e && !e.isEmpty();
            case "same" -> {
                var sample = Objects.requireNonNull(AEKey.fromTagGeneric(access, row.getCompound("sample")));
                if (sample instanceof AEItemKey item && item.getItem() instanceof ImportFilter
                        || !applies(sample,row.getBoolean("fluid")) || row.getCompound("sample").sizeInBytes()>32768)
                    throw new IllegalArgumentException();
                var expected = Objects.requireNonNull(read.apply(sample));
                yield key -> expected.equals(read.apply(key));
            }
            case "string" -> key -> {
                var raw = read.apply(key);
                if (raw instanceof StringTag t) return t.getAsString().equals(value);
                if (raw instanceof String s) return s.equals(value);
                if (raw instanceof net.minecraft.network.chat.Component c) return c.getString().equals(value);
                return false;
            };
            case "number", "range", "gt", "lt" -> {
                String[] bounds = value.split("\\.\\.", -1);
                var low = new java.math.BigDecimal(bounds[0]);
                var high = bounds.length == 2 ? new java.math.BigDecimal(bounds[1]) : low;
                if (bounds.length != (row.getString("op").equals("range")?2:1) || low.compareTo(high) > 0) throw new IllegalArgumentException();
                String op = row.getString("op");
                yield key -> {
                    var raw = read.apply(key);
                    var number = raw instanceof NumericTag t ? t.getAsNumber() : raw instanceof Number n ? n : null;
                    if (number == null || !Double.isFinite(number.doubleValue())) return false;
                    var actual = new java.math.BigDecimal(number.toString());
                    return op.equals("gt") ? actual.compareTo(low) > 0 : op.equals("lt") ? actual.compareTo(low) < 0
                            : actual.compareTo(low) >= 0 && actual.compareTo(high) <= 0;
                };
            }
            default -> throw new IllegalArgumentException();
        };
    }

    /** Dotted keys, escaped literal delimiters, and fixed non-negative list indices. */
    static List<Object> path(String s) {
        List<Object> parts = new ArrayList<>();
        for (int i = 0; i < s.length();) {
            var key = new StringBuilder();
            while (i < s.length() && s.charAt(i) != '.' && s.charAt(i) != '[') {
                if (s.charAt(i) == '\\') {
                    if (++i >= s.length()) throw new IllegalArgumentException();
                }
                key.append(s.charAt(i++));
            }
            if (key.isEmpty()) throw new IllegalArgumentException();
            parts.add(key.toString());
            while (i < s.length() && s.charAt(i) == '[') {
                int end = s.indexOf(']', ++i);
                if (end < 0) throw new IllegalArgumentException();
                int index = Integer.parseInt(s.substring(i, end));
                if (index < 0) throw new IllegalArgumentException();
                parts.add(index);
                i = end + 1;
            }
            if (i < s.length() && (s.charAt(i++) != '.' || i == s.length())) throw new IllegalArgumentException();
        }
        if (parts.isEmpty() || parts.size() > 12) throw new IllegalArgumentException();
        return List.copyOf(parts);
    }

    public static boolean stale(Rules rules) {
        return rules.matcher() instanceof Compiled c && c.tagged && c.epoch != tagEpoch;
    }

    private static final class Compiled implements Predicate<AEKey> {
        final int epoch = tagEpoch;
        final boolean tagged;
        final Plan root;
        final Cache<AEKey, Boolean> identity = CacheBuilder.newBuilder().weakKeys().maximumSize(256).concurrencyLevel(1).build();
        final Cache<Object, Predicate<AEKey>> types = CacheBuilder.newBuilder().maximumSize(128).concurrencyLevel(1).build();
        // Small custom_data is common on mob drops. Retain both negative and positive results,
        // limiting the bytes charged to each snapshot without serializing candidate stacks.
        final Cache<AEKey, Boolean> values = CacheBuilder.newBuilder().maximumWeight(131072)
                .weigher((AEKey key, Boolean allowed) -> weight(key)).concurrencyLevel(1).build();
        int misses;
        private static int weight(AEKey key) {
            var data=key.get(DataComponents.CUSTOM_DATA);
            return 1024+(data==null?0:data.getUnsafe().sizeInBytes());
        }
        Compiled(Plan root, boolean tagged) {
            this.root = root;
            this.tagged = tagged;
        }
        @Override public boolean test(AEKey key) {
            var cached = identity.getIfPresent(key);
            if (cached != null) return cached;
            var primary = key.getPrimaryKey();
            var plan = primary != null ? types.getIfPresent(primary) : null;
            if (plan == null) { plan = root.bind(key); if (primary != null) types.put(primary, plan); }
            boolean result = plan == YES;
            if (plan != YES && plan != NO) {
                boolean cache = (key instanceof AEItemKey || key instanceof AEFluidKey)
                        && key.get(DataComponents.CONTAINER) == null && key.get(DataComponents.BLOCK_ENTITY_DATA) == null
                        && key.get(DataComponents.ENTITY_DATA) == null && key.get(DataComponents.WRITTEN_BOOK_CONTENT) == null
                        && key.get(DataComponents.LORE) == null;
                cached = cache ? values.getIfPresent(key) : null;
                if (cached != null) { misses=0; identity.put(key, cached); return cached; }
                result = plan.test(key);
                if (cache && (++misses<=128 || (misses&15)==0) && weight(key)<=16384)
                    values.put(key, result);
            }
            identity.put(key, result);
            return result;
        }
    }
}
