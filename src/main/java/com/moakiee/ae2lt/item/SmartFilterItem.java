package com.moakiee.ae2lt.item;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.*;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.thunderbolt.core.util.FastWildcardMatcher;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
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
    @Override public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        if (!level.isClientSide()) appeng.menu.MenuOpener.open(com.moakiee.ae2lt.menu.SmartFilterMenu.TYPE,
                player, appeng.menu.locator.MenuLocators.forHand(player,hand));
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    private static volatile int tagEpoch;
    public static int epoch() { return tagEpoch; }
    public SmartFilterItem(Properties properties) { super(properties); }
    @SubscribeEvent public static void reloaded(TagsUpdatedEvent event) { tagEpoch++; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                net.minecraft.world.item.component.TooltipDisplay display,
                                java.util.function.Consumer<net.minecraft.network.chat.Component> tooltip,
                                net.minecraft.world.item.TooltipFlag flag) {
        var doc = document(stack);
        if (doc.getIntOr("version", 0) != 1 || !(doc.get("rules") instanceof ListTag rules)) {
            tooltip.accept(net.minecraft.network.chat.Component.translatable("ae2lt.panel.invalid")
                    .withStyle(net.minecraft.ChatFormatting.RED));
        } else if (rules.isEmpty()) {
            tooltip.accept(net.minecraft.network.chat.Component.translatable("ae2lt.panel.allowAll")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        } else {
            var groups = new HashSet<Integer>();
            for (var entry : rules) if (entry instanceof CompoundTag row) groups.add(row.getIntOr("group", 0));
            tooltip.accept(net.minecraft.network.chat.Component.translatable("ae2lt.panel.ruleSummary", groups.size(), rules.size())
                    .withStyle(net.minecraft.ChatFormatting.GREEN));
            boolean inverse = doc.getBooleanOr("inverse", false);
            String fuzzy = doc.getStringOr("fuzzy", "");
            var match = fuzzy.isEmpty() ? net.minecraft.network.chat.Component.translatable("ae2lt.panel.exact")
                    : fuzzy.equals("IGNORE_ALL") ? net.minecraft.network.chat.Component.translatable("ae2lt.panel.allDamage")
                    : net.minecraft.network.chat.Component.literal("≈ " + fuzzy.replace("PERCENT_", "") + "%");
            tooltip.accept(net.minecraft.network.chat.Component.translatable("ae2lt.panel.inverse")
                    .append(": ").append(net.minecraft.network.chat.Component.translatable(inverse ? "ae2lt.panel.on" : "ae2lt.panel.off"))
                    .append(" · ").append(match)
                    .withStyle(inverse ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.GRAY));
        }
        tooltip.accept(net.minecraft.network.chat.Component.translatable("ae2lt.panel.clickRight")
                .append(" · ").append(net.minecraft.network.chat.Component.translatable("ae2lt.panel.openFilter"))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    public static CompoundTag document(ItemStack stack) {
        var data = stack.get(ModDataComponents.SMART_FILTER.get());
        if (data != null) return data.copyTag();
        var empty = new CompoundTag();
        empty.putInt("version", 1);
        empty.put("rules", new ListTag());
        return empty;
    }

    @Override public Rules compile(ItemStack stack, HolderLookup.Provider registries) {
        return compile(document(stack), registries);
    }

    public static Rules compile(CompoundTag data, HolderLookup.Provider registries) {
        try {
            if (data.getIntOr("version", 0) != 1 || !(data.get("rules") instanceof ListTag rows)
                    || rows.size() > 4096 || data.sizeInBytes() > 524288) return Rules.INVALID;
            var fuzzy = data.contains("fuzzy") ? FuzzyMode.valueOf(data.getStringOr("fuzzy", "")) : null;
            if (rows.isEmpty()) return Rules.ALL;
            boolean inverse = data.getBooleanOr("inverse", false), all = data.getBooleanOr("all", false);
            var groups = new LinkedHashMap<Integer, Group>();
            int cost = 0;
            boolean tagged = false;
            for (var entry : rows) {
                var row = (CompoundTag) entry;
                int group = row.getIntOr("group", 0);
                if (group < 0 || group > 4095) return Rules.INVALID;
                var g = groups.computeIfAbsent(group, id -> new Group(data.getBooleanOr("and" + id, false)));
                String kind = row.getStringOr("kind", "");
                boolean fluid = row.getBooleanOr("fluid", false);
                String field = row.getStringOr("field", "");
                if (field.length() > 160 || row.getStringOr("value", "").length() > 192) return Rules.INVALID;
                switch (kind) {
                    case "sample" -> {
                        var sample = Objects.requireNonNull(com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(registries, row.getCompoundOrEmpty("sample")));
                        if (sample instanceof AEItemKey item && item.getItem() instanceof ImportFilter) return Rules.INVALID;
                        g.samples.add(sample);
                        if (fuzzy != null || g.and) cost++;
                    }
                    case "id", "tag" -> {
                        if (kind.equals("tag") && field.startsWith("#")) field = field.substring(1);
                        if (!FastWildcardMatcher.isValidPattern(field) || !field.equals(field.strip())) return Rules.INVALID;
                        var matcher = FastWildcardMatcher.compile(List.of(field));
                        Predicate<AEKey> match;
                        if (kind.equals("id")) match = key -> matcher.matches(key.getId().toString());
                        else {
                            tagged = true;
                            var members = new HashSet<Object>();
                            var registry = fluid ? BuiltInRegistries.FLUID : BuiltInRegistries.ITEM;
                            long matches = registry.getTags().filter(pair -> matcher.matches(pair.key().location().toString()))
                                    .peek(pair -> pair.forEach(holder -> members.add(holder.value()))).count();
                            if (matches == 0 && !field.contains("*") && !field.contains("?")) return Rules.INVALID;
                            match = key -> members.contains(key.getPrimaryKey());
                            cost += 16;
                        }
                        g.types.add(key -> applies(key, fluid) && match.test(key));
                        cost += 1 + field.length() / 16;
                    }
                    case "component", "nbt" -> {
                        var predicate = fieldPredicate(row, field, kind.equals("nbt"), registries);
                        g.fields.add(key -> applies(key, fluid) && predicate.test(key));
                        cost += 4 + field.length() / 8;
                    }
                    default -> { return Rules.INVALID; }
                }
                if (cost > 4096 || groups.size() > 512) return Rules.INVALID;
            }
            if (groups.size() == 1) {
                var g = groups.values().iterator().next();
                if (!g.and && g.types.isEmpty() && g.fields.isEmpty() && !inverse && fuzzy == null) {
                    var keys = Set.copyOf(g.samples);
                    return new Rules(keys, false, keys::contains);
                }
            }
            for (var g : groups.values()) g.finish(fuzzy);
            return new Rules(Set.of(), false, new Compiled(List.copyOf(groups.values()), all, inverse, tagged));
        } catch (RuntimeException invalid) { return Rules.INVALID; }
    }

    private static boolean applies(AEKey key, boolean fluid) {
        return fluid ? key instanceof AEFluidKey : key instanceof AEItemKey;
    }

    private static Predicate<AEKey> fieldPredicate(CompoundTag row, String name, boolean nbt, HolderLookup.Provider access) {
        var type = nbt ? DataComponents.CUSTOM_DATA : Objects.requireNonNull(
                BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse(name)));
        var path = nbt ? path(name) : List.of();
        java.util.function.Function<AEKey, Object> read = key -> {
            Object value = key.get(type);
            if (!nbt || !(value instanceof CustomData custom)) return value;
            Tag cursor = custom.copyTag();
            for (var segment : path) {
                if (segment instanceof Integer i && cursor instanceof CollectionTag list && i < list.size()) cursor = list.get(i);
                else if (segment instanceof String s && cursor instanceof CompoundTag tag) cursor = tag.get(s);
                else return null;
            }
            return cursor;
        };
        String value = row.getStringOr("value", "");
        return switch (row.getStringOr("op", "")) {
            case "exists" -> key -> read.apply(key) != null;
            case "missing" -> key -> read.apply(key) == null;
            case "enchanted" -> key -> read.apply(key) instanceof ItemEnchantments e && !e.isEmpty();
            case "same" -> {
                var sample = Objects.requireNonNull(com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(access, row.getCompoundOrEmpty("sample")));
                if (sample instanceof AEItemKey item && item.getItem() instanceof ImportFilter
                        || !applies(sample,row.getBooleanOr("fluid", false)) || row.getCompoundOrEmpty("sample").sizeInBytes()>32768)
                    throw new IllegalArgumentException();
                var expected = Objects.requireNonNull(read.apply(sample));
                yield key -> expected.equals(read.apply(key));
            }
            case "string" -> key -> {
                var raw = read.apply(key);
                if (raw instanceof StringTag t) return t.value().equals(value);
                if (raw instanceof String s) return s.equals(value);
                if (raw instanceof net.minecraft.network.chat.Component c) return c.getString().equals(value);
                return false;
            };
            case "number", "range", "gt", "lt" -> {
                String[] bounds = value.split("\\.\\.", -1);
                var low = new java.math.BigDecimal(bounds[0]);
                var high = bounds.length == 2 ? new java.math.BigDecimal(bounds[1]) : low;
                if (bounds.length != (row.getStringOr("op", "").equals("range")?2:1) || low.compareTo(high) > 0) throw new IllegalArgumentException();
                String op = row.getStringOr("op", "");
                yield key -> {
                    var raw = read.apply(key);
                    var number = raw instanceof NumericTag t ? t.box() : raw instanceof Number n ? n : null;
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

    private static final class Group {
        final boolean and;
        final Set<AEKey> samples = new HashSet<>();
        final List<Predicate<AEKey>> types = new ArrayList<>(), fields = new ArrayList<>();
        Group(boolean and) { this.and = and; }
        void finish(FuzzyMode fuzzy) {
            if (samples.isEmpty()) return;
            if (and) {
                for (var sample : samples) fields.add(key -> key.equals(sample) || fuzzy != null && key.fuzzyEquals(sample, fuzzy));
            } else if (fuzzy == null) fields.add(samples::contains);
            else {
                Map<Object, List<AEKey>> index = new IdentityHashMap<>();
                for (var sample : samples) index.computeIfAbsent(sample.getPrimaryKey(), k -> new ArrayList<>()).add(sample);
                fields.add(key -> {
                    var candidates = index.get(key.getPrimaryKey());
                    if (candidates != null) for (var sample : candidates) if (key.fuzzyEquals(sample, fuzzy)) return true;
                    return false;
                });
            }
        }
        boolean test(List<Predicate<AEKey>> predicates, AEKey key) {
            for (var predicate : predicates) if (predicate.test(key) != and) return !and;
            return and;
        }
    }

    public static boolean stale(Rules rules) {
        return rules.matcher() instanceof Compiled c && c.tagged && c.epoch != tagEpoch;
    }

    private record Plan(List<Group> remaining, boolean result) {}
    private static final class Compiled implements Predicate<AEKey> {
        final int epoch = tagEpoch;
        final boolean all, inverse, tagged;
        final List<Group> groups;
        final Cache<AEKey, Boolean> identity = CacheBuilder.newBuilder().weakKeys().maximumSize(256).concurrencyLevel(1).build();
        final Cache<Object, Plan> types = CacheBuilder.newBuilder().maximumSize(128).concurrencyLevel(1).build();
        // Small custom_data is common on mob drops. Retain both negative and positive results,
        // limiting the bytes charged to each snapshot without serializing candidate stacks.
        final Cache<AEKey, Boolean> values = CacheBuilder.newBuilder().maximumWeight(131072)
                .weigher((AEKey key, Boolean allowed) -> weight(key)).concurrencyLevel(1).build();
        int misses;
        private static int weight(AEKey key) {
            var data=key.get(DataComponents.CUSTOM_DATA);
            return 1024+(data==null?0:data.copyTag().sizeInBytes());
        }
        Compiled(List<Group> groups, boolean all, boolean inverse, boolean tagged) {
            this.groups = groups; this.all = all; this.inverse = inverse; this.tagged = tagged;
        }
        private Plan plan(AEKey key) {
            List<Group> remaining = new ArrayList<>();
            for (var group : groups) {
                boolean result = group.test(group.types, key);
                if (result == group.and && !group.fields.isEmpty()) remaining.add(group);
                else if (result != all) return new Plan(List.of(), !all);
            }
            return new Plan(List.copyOf(remaining), all);
        }
        @Override public boolean test(AEKey key) {
            var cached = identity.getIfPresent(key);
            if (cached != null) return cached;
            var primary = key.getPrimaryKey();
            var plan = primary != null ? types.getIfPresent(primary) : null;
            if (plan == null) { plan = plan(key); if (primary != null) types.put(primary, plan); }
            boolean result = plan.result();
            if (!plan.remaining().isEmpty()) {
                boolean cache = (key instanceof AEItemKey || key instanceof AEFluidKey)
                        && key.get(DataComponents.CONTAINER) == null && key.get(DataComponents.BLOCK_ENTITY_DATA) == null
                        && key.get(DataComponents.ENTITY_DATA) == null && key.get(DataComponents.WRITTEN_BOOK_CONTENT) == null
                        && key.get(DataComponents.LORE) == null;
                cached = cache ? values.getIfPresent(key) : null;
                if (cached != null) { misses=0; identity.put(key, cached); return cached; }
                for (var group : plan.remaining()) {
                    if (group.test(group.fields, key) != all) { result = !all; break; }
                }
                if (cache && (++misses<=128 || (misses&15)==0) && weight(key)<=16384)
                    values.put(key, result != inverse);
            }
            identity.put(key, result != inverse);
            return result != inverse;
        }
    }
}
