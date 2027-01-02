package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.MythicRanks.maximumRank;
import static com.moakiee.ae2lt.tiangong.MythicRanks.selectedRank;
import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import dev.shadowsoffire.apotheosis.adventure.Adventure;
import dev.shadowsoffire.apotheosis.adventure.affix.Affix;
import dev.shadowsoffire.apotheosis.adventure.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.adventure.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.adventure.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.adventure.affix.AffixType;
import dev.shadowsoffire.apotheosis.adventure.loot.LootCategory;
import dev.shadowsoffire.apotheosis.adventure.loot.LootRarity;
import dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry;
import dev.shadowsoffire.apotheosis.adventure.socket.SocketHelper;
import dev.shadowsoffire.apotheosis.adventure.socket.SocketedGems;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.GemInstance;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.GemRegistry;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.AttributeBonus;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.DamageReductionBonus;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.DurabilityBonus;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.EnchantmentBonus;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.MultiAttrBonus;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.special.AllStatsBonus;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.special.DropTransformBonus;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.bonus.special.MageSlayerBonus;
import dev.shadowsoffire.placebo.reload.DynamicHolder;

import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Request;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/** Optional projection of phase selections into Apotheosis 7.x native item tags (1.20.1). */
public final class MythicIntegration {
    private static final ResourceLocation MYTHIC = new ResourceLocation("apotheosis", "mythic");
    private static final ResourceLocation FIRMAMENT = new ResourceLocation("ae2lt", "firmament");
    private static final String ASCENDED = "mythic_ascended";
    private static final int ASCENSION_COST = 64;
    private static final int SLOTS = 4;
    private static final int FIRMAMENT_SLOTS = 8;
    private static final String LEVEL = "mythic_level";
    private static final String SOCKET_COUNT = "mythic_socket_count";
    private static final int UPGRADE_SIGILS = 64;
    private static final int UPGRADE_LEVELS = 600;

    private MythicIntegration() {}

    static boolean accepts(ItemStack stack) {
        return ModItems.MODULE_MYTHIC_ENHANCEMENT != null && stack.is(ModItems.MODULE_MYTHIC_ENHANCEMENT.get()) || isGem(stack);
    }

    static boolean isGem(ItemStack stack) {
        return stack.is(Adventure.Items.GEM.get()) && GemInstance.unsocketed(stack).isValidUnsocketed();
    }

    static boolean uniqueGem(ItemStack stack) {
        return isGem(stack) && GemInstance.unsocketed(stack).gem().get().isUnique();
    }

    private static int uniqueLimit(int sockets, GemInstance gem) {
        if (sockets != FIRMAMENT_SLOTS || gem == null || !gem.isValid()) return 1;
        var bonus = gem.gem().get().getBonus(gem.cat(), gem.rarity().get()).orElse(null);
        if (bonus instanceof AttributeBonus
                || bonus instanceof MultiAttrBonus
                || bonus instanceof AllStatsBonus
                || bonus instanceof EnchantmentBonus
                || bonus instanceof DamageReductionBonus
                || bonus instanceof DurabilityBonus
                || bonus instanceof MageSlayerBonus
                || bonus instanceof DropTransformBonus) {
            return 2;
        }
        return 1;
    }

    static int gemStorageLimit(ItemStack module, ItemStack gem) {
        if (!uniqueGem(gem)) return socketCount(module);
        return quality(module).equals(FIRMAMENT) ? 2 : 1;
    }

    static void seal(ItemStack stack) {
        if (ModDataComponents.MYTHIC_PLAN.has(stack) || ModDataComponents.SEALED_MYTHIC.has(stack)) return;
        var afx = stack.getTagElement(AffixHelper.AFFIX_DATA);
        if (afx == null || afx.isEmpty()) return;
        ModDataComponents.SEALED_MYTHIC.set(stack, afx.copy());
        stack.removeTagKey(AffixHelper.AFFIX_DATA);
    }

    static void restore(ItemStack stack) {
        clearProjection(stack);
        if (!ModDataComponents.SEALED_MYTHIC.has(stack)) return;
        var original = ModDataComponents.SEALED_MYTHIC.get(stack);
        ModDataComponents.SEALED_MYTHIC.remove(stack);
        if (original != null && !original.isEmpty()) {
            stack.getOrCreateTag().put(AffixHelper.AFFIX_DATA, original.copy());
        }
    }

    private static ItemStack module(List<ItemStack> stock) {
        if (ModItems.MODULE_MYTHIC_ENHANCEMENT == null) return ItemStack.EMPTY;
        for (var stack : stock) if (stack.is(ModItems.MODULE_MYTHIC_ENHANCEMENT.get())) return stack;
        return ItemStack.EMPTY;
    }

    private static ItemStack sample(Item form) {
        if (form instanceof ElectromagneticRailgunItem) return Items.NETHERITE_AXE.getDefaultInstance();
        return form.getDefaultInstance();
    }

    private static int categoryPriority(LootCategory cat) {
        int idx = LootCategory.VALUES.indexOf(cat);
        return idx < 0 ? Integer.MAX_VALUE : idx;
    }

    static Form compatibilityForm(ToolSettings tool) {
        if (tool.form() != Form.AUTO) return tool.form();
        return java.util.stream.Stream.concat(tool.mining().stream(), tool.use().stream()).distinct()
                .filter(form -> !LootCategory.forItem(sample(form.item())).isNone())
                .min(Comparator.comparingInt(form -> categoryPriority(LootCategory.forItem(sample(form.item())))))
                .orElse(Form.WRENCH);
    }

    public static LootCategory category(ToolSettings tool) {
        return category(compatibilityForm(tool).item());
    }

    private static LootCategory category(Item form) {
        if (form instanceof ElectromagneticRailgunItem) return LootCategory.HEAVY_WEAPON;
        return LootCategory.forItem(sample(form));
    }

    public static LootCategory categoryForRailgun() {
        return category(Form.RAILGUN.item());
    }

    private static Item formFor(Gear gear, ToolSettings tool) {
        return gear == Gear.TOOL ? compatibilityForm(tool).item() : gear.item();
    }

    private static boolean supportedRailgunAffix(String key) {
        return key.equals("affix/apotheosis:heavy_weapon/attribute/murderous")
                || key.equals("affix/apotheosis:heavy_weapon/special/executing")
                || key.equals("affix/apotheosis:sword/special/festive")
                || key.equals("affix/apotheosis:telepathic");
    }

    private static ResourceLocation quality(ItemStack module) {
        return ModDataComponents.FIRMAMENT_ASCENDED.getOrDefault(module, false) ? FIRMAMENT : MYTHIC;
    }

    private static String affixTypeKey(AffixType type) {
        return switch (type) {
            case STAT -> "stat";
            case POTION -> "mob_effect";
            case ABILITY -> "ability";
            case DURABILITY -> "durability";
            default -> type.name().toLowerCase(Locale.ROOT);
        };
    }

    private static Map<AffixType, Integer> limits(Item form, ResourceLocation quality) {
        var limits = new EnumMap<AffixType, Integer>(AffixType.class);
        var rarity = RarityRegistry.INSTANCE.holder(quality);
        if (rarity.isBound()) {
            for (var rule : rarity.get().getRules()) {
                if (rule.type().needsValidation()) {
                    limits.merge(rule.type(), 1, Integer::sum);
                }
            }
        }
        return limits;
    }

    private static AffixInstance affix(Item form, String key, int level, ResourceLocation quality) {
        if (form instanceof ElectromagneticRailgunItem && !supportedRailgunAffix(key)) return null;
        if (level < 1 || level > MythicRanks.NORMAL) return null;
        var id = ResourceLocation.tryParse(key.substring(6));
        if (id == null) return null;
        var holder = AffixRegistry.INSTANCE.holder(id);
        var rarity = RarityRegistry.INSTANCE.holder(quality);
        if (!holder.isBound() || !rarity.isBound()) return null;
        var sample = sample(form);
        if (!holder.get().canApplyTo(sample, category(form), rarity.get())) return null;
        return new AffixInstance(holder, sample, rarity, MythicRanks.strength(level));
    }

    static String gemId(ItemStack stack) {
        var gem = GemInstance.unsocketed(stack);
        return gem.gem().getId() + "@" + gem.rarity().get().ordinal();
    }

    private static DynamicHolder<LootRarity> rarityByOrdinal(int ordinal) {
        var ordered = RarityRegistry.INSTANCE.getOrderedRarities();
        if (ordinal < 0 || ordinal >= ordered.size()) return RarityRegistry.INSTANCE.emptyHolder();
        return RarityRegistry.byOrdinal(ordinal);
    }

    static ItemStack gemStack(String id) {
        if (id == null) return ItemStack.EMPTY;
        int split = id.lastIndexOf('@');
        if (split <= 0 || !id.substring(split + 1).matches("[0-9]+")) return ItemStack.EMPTY;
        var key = ResourceLocation.tryParse(id.substring(0, split));
        if (key == null) return ItemStack.EMPTY;
        var holder = GemRegistry.INSTANCE.holder(key);
        if (!holder.isBound()) return ItemStack.EMPTY;
        int ordinal;
        try {
            ordinal = Integer.parseInt(id.substring(split + 1));
        } catch (NumberFormatException invalid) {
            return ItemStack.EMPTY;
        }
        var rarity = rarityByOrdinal(ordinal);
        if (!rarity.isBound()) return ItemStack.EMPTY;
        return GemRegistry.createGemStack(holder.get(), rarity.get());
    }

    static GemInstance gem(Form form, String id, int slot) {
        return gem(form.item(), id, slot);
    }

    private static GemInstance gem(Item form, String id, int slot) {
        var gemStack = gemStack(id);
        if (gemStack.isEmpty()) return null;
        var instance = GemInstance.socketed(category(form), gemStack);
        return instance.isValid() ? instance : null;
    }

    private static boolean knownGem(String id, int slot) {
        for (var gear : Gear.values()) if (gear.armor() && gem(gear.item(), id, slot) != null) return true;
        for (Form form : Form.values()) {
            if (gem(form, id, slot) != null) return true;
        }
        return false;
    }

    private static boolean knownAffix(String key, int level, ResourceLocation quality) {
        for (var gear : Gear.values()) if (gear.armor() && affix(gear.item(), key, level, quality) != null) return true;
        for (Form form : Form.values()) {
            if (affix(form.item(), key, level, quality) != null) return true;
        }
        return false;
    }

    static int socketCount(ItemStack module) {
        if (module.isEmpty() || ModItems.MODULE_MYTHIC_ENHANCEMENT == null || !module.is(ModItems.MODULE_MYTHIC_ENHANCEMENT.get())) return 0;
        return quality(module).equals(FIRMAMENT) ? FIRMAMENT_SLOTS : SLOTS;
    }

    private static boolean socketKey(String key, int sockets) {
        return key.startsWith("gem/") && key.length() == 5 && key.charAt(4) >= '0' && key.charAt(4) < '0' + sockets;
    }

    static Component gemLabel(String id) {
        if (id == null) return Component.empty();
        var stack = gemStack(id);
        return stack.isEmpty() ? Component.literal(id) : stack.getHoverName();
    }

    static Component affixLabel(Item form, String key, int rank) {
        int clamped = Mth.clamp(rank, 1, MythicRanks.NORMAL);
        var instance = affix(form, key, clamped, MYTHIC);
        if (instance != null) return instance.getName(true);
        for (Form candidate : Form.values()) {
            instance = affix(candidate.item(), key, clamped, MYTHIC);
            if (instance != null) return instance.getName(true);
        }
        return Component.literal(key);
    }

    public record ModuleInfo(boolean firmament, int strengthPercent, int sockets, int maxSockets, int gems, int capacity) {}

    public static ModuleInfo moduleInfo(ItemStack module) {
        if (module.isEmpty() || ModItems.MODULE_MYTHIC_ENHANCEMENT == null || !module.is(ModItems.MODULE_MYTHIC_ENHANCEMENT.get())) {
            return new ModuleInfo(false, 0, 0, SLOTS, 0, PhaseStorage.CAPACITY);
        }
        int level = Mth.clamp(ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0), 0, 4);
        int sockets = socketCount(module);
        int gems = (int) ModuleInventory.contents(module).stream().filter(MythicIntegration::isGem).count();
        return new ModuleInfo(quality(module).equals(FIRMAMENT), (level + 1) * 20, sockets, sockets, gems, PhaseStorage.CAPACITY);
    }

    static Component moduleStatsLine(ItemStack module) {
        if (module.isEmpty() || ModItems.MODULE_MYTHIC_ENHANCEMENT == null || !module.is(ModItems.MODULE_MYTHIC_ENHANCEMENT.get())) return Component.empty();
        var info = moduleInfo(module);
        var stats = tr("tip.mythic_stats", info.strengthPercent(), info.sockets(), info.maxSockets(), info.gems(), info.capacity());
        return info.firmament() ? stats.copy().append(" · ").append(tr("firmament")) : stats;
    }

    public static List<Component> moduleTips(ItemStack module) {
        if (!quality(module).equals(FIRMAMENT)) return List.of(tr("tip.module_mythic_enhancement"));
        return List.of(tr("tip.firmament_module"), tr("tip.firmament_storage"), tr("tip.firmament_unique"));
    }

    static Component optionSummary(Gear gear, ToolSettings tool, String key, String value) {
        if (key.startsWith("mythic_")) return null;
        var form = formFor(gear, tool);
        if (key.startsWith("gem/")) {
            int slot = key.length() == 5 && Character.isDigit(key.charAt(4)) ? key.charAt(4) - '0' + 1 : 0;
            var label = gemLabel(value);
            return slot > 0 ? Component.literal(slot + " · ").append(label) : label;
        }
        if (key.startsWith("affix/")) {
            int rank = selectedRank(value, MythicRanks.NORMAL);
            return affixLabel(form, key, rank);
        }
        return null;
    }

    static Map<String, String> resolve(Gear gear, ToolSettings tool, Map<String, String> requested,
                                       List<ItemStack> stock, List<Component> missing) {
        var form = formFor(gear, tool);
        var module = module(stock);
        if (module.isEmpty()) {
            if (ModItems.MODULE_MYTHIC_ENHANCEMENT != null) missing.add(ModItems.MODULE_MYTHIC_ENHANCEMENT.get().getDescription());
            return Map.of();
        }
        int level = ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0);
        int maximum = maximumRank(level);
        int sockets = socketCount(module);
        var quality = quality(module);
        var result = selectAffixes(form, requested, maximum, quality, missing);
        selectGems(form, requested, stock, result, missing, sockets);
        if (!result.isEmpty()) {
            result.put(LEVEL, Integer.toString(level));
            if (quality.equals(FIRMAMENT)) result.put(ASCENDED, "1");
            result.put(SOCKET_COUNT, Integer.toString(sockets));
        }
        return result;
    }

    private static Map<String, String> selectAffixes(Item form, Map<String, String> requested, int maximum,
                                                     ResourceLocation quality, List<Component> missing) {
        var result = new LinkedHashMap<String, String>();
        var limits = limits(form, quality);
        for (String key : requested.keySet().stream().sorted().toList()) {
            if (!key.startsWith("affix/")) continue;
            String selection = requested.get(key);
            int rank = selectedRank(selection, Math.max(1, maximum));
            var instance = affix(form, key, rank, quality);
            if (instance == null) {
                // A form change suspends previously chosen effects without erasing the selection.
                if (knownAffix(key, Mth.clamp(rank, 1, MythicRanks.NORMAL), quality)) result.put(key, selection);
                else missing.add(affixLabel(form, key, rank));
                continue;
            }
            if (rank > maximum) {
                result.put(key, selection);
                missing.add(affixLabel(form, key, rank).copy().append(" · " + rank + "/" + maximum));
                continue;
            }
            var type = instance.affix().get().getType();
            if (limits.getOrDefault(type, 0) == 0) {
                missing.add(affixLabel(form, key, rank));
                continue;
            }
            limits.merge(type, -1, Integer::sum);
            result.put(key, selection);
        }
        return result;
    }

    static Map<String, String> resolve(Form form, Map<String, String> requested, List<ItemStack> stock,
                                       List<Component> missing) {
        return resolve(Gear.TOOL, ToolSettings.DEFAULT.withForm(form), requested, stock, missing);
    }

    static int missingSlots(Gear gear, ToolSettings tool, Map<String, String> requested, List<ItemStack> stock) {
        var missing = new ArrayList<Component>();
        selectGems(formFor(gear, tool), requested, stock, new LinkedHashMap<>(), missing, socketCount(module(stock)));
        return missing.size();
    }

    static List<Component> missingGems(Gear gear, ToolSettings tool, Map<String, String> requested, List<ItemStack> stock) {
        var missing = new ArrayList<Component>();
        selectGems(formFor(gear, tool), requested, stock, new LinkedHashMap<>(), missing, socketCount(module(stock)));
        var counts = new LinkedHashMap<String, Integer>();
        var labels = new LinkedHashMap<String, Component>();
        for (var name : missing) {
            String key = name.getString();
            counts.merge(key, 1, Integer::sum);
            labels.putIfAbsent(key, name);
        }
        return counts.entrySet().stream()
                .map(e -> (Component) labels.get(e.getKey()).copy().append(" ×" + e.getValue())).toList();
    }

    static List<Component> missingAffixRanks(Gear gear, ToolSettings tool, Map<String, String> requested,
                                             List<ItemStack> stock) {
        var module = module(stock);
        int maximum = module.isEmpty() ? 0 : maximumRank(ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0));
        var missing = new ArrayList<Component>();
        selectAffixes(formFor(gear, tool), requested, maximum, quality(module), missing);
        return missing;
    }

    private static List<String> orderedSockets(Map<String, String> choices, int sockets) {
        return choices.keySet().stream().filter(key -> socketKey(key, sockets))
                .sorted(Comparator.<String, String>comparing(choices::get).reversed().thenComparing(Comparator.naturalOrder()))
                .toList();
    }

    private static void selectGems(Item form, Map<String, String> requested, List<ItemStack> stock,
                                   Map<String, String> result, List<Component> missing, int sockets) {
        var slots = orderedSockets(requested, sockets);
        if (slots.isEmpty()) return;
        var gems = new ArrayList<>(stock.stream().filter(MythicIntegration::isGem)
                .sorted(Comparator.comparingInt(i -> GemInstance.unsocketed(i).rarity().get().ordinal()))
                .map(ItemStack::copy).toList());
        var unique = new HashMap<ResourceLocation, Integer>();
        int uniqueCopies = sockets == FIRMAMENT_SLOTS ? 2 : 1;
        for (var slot : slots) {
            String wanted = requested.get(slot);
            int index = slot.charAt(4) - '0';
            if (!knownGem(wanted, index)) {
                missing.add(gemLabel(wanted));
                continue;
            }
            if (gem(form, wanted, index) == null) {
                result.put(slot, wanted);
                continue;
            }
            int at = wanted.lastIndexOf('@');
            int wantedOrdinal = at > 0 && wanted.substring(at + 1).matches("[0-9]+")
                    ? Integer.parseInt(wanted.substring(at + 1)) : Integer.MAX_VALUE;
            for (var iterator = gems.iterator(); iterator.hasNext();) {
                var stack = iterator.next();
                var instance = GemInstance.unsocketed(stack);
                var id = instance.gem().getId();
                if (!wanted.startsWith(id + "@") || wantedOrdinal > instance.rarity().get().ordinal()
                        || gem(form, gemId(stack), index) == null) continue;
                if (instance.gem().get().isUnique() && unique.merge(id, 1, Integer::sum) > uniqueCopies) break;
                result.put(slot, gemId(stack));
                stack.shrink(1);
                if (stack.isEmpty()) iterator.remove();
                break;
            }
            if (!result.containsKey(slot)) missing.add(gemLabel(wanted));
        }
    }

    private static Map<String, GemInstance> activeGems(Item form, Map<String, String> choices, int sockets) {
        var active = new LinkedHashMap<String, GemInstance>();
        var unique = new HashMap<ResourceLocation, Integer>();
        for (String key : orderedSockets(choices, sockets)) {
            var instance = gem(form, choices.get(key), key.charAt(4) - '0');
            if (instance == null) continue;
            if (instance.gem().get().isUnique()
                    && unique.merge(instance.gem().getId(), 1, Integer::sum) > uniqueLimit(sockets, instance)) continue;
            active.put(key, instance);
        }
        return active;
    }

    static void publish(ItemStack stack, Gear gear, ToolSettings tool, Map<String, String> choices) {
        if (!choices.containsKey(LEVEL)) {
            clearProjection(stack);
            return;
        }

        int level = parseClamped(choices.get(LEVEL), 0, 4, 0);
        boolean ascended = level == 4 && "1".equals(choices.get(ASCENDED));
        var quality = ascended ? FIRMAMENT : MYTHIC;
        var rarity = RarityRegistry.INSTANCE.holder(quality);
        int maximum = maximumRank(level);
        int sockets = parseClamped(choices.get(SOCKET_COUNT), 0, ascended ? FIRMAMENT_SLOTS : SLOTS, 0);
        if (!rarity.isBound()) {
            clearProjection(stack);
            return;
        }

        var affixes = new LinkedHashMap<DynamicHolder<? extends Affix>, AffixInstance>();
        var form = formFor(gear, tool);
        for (String key : choices.keySet()) {
            if (!key.startsWith("affix/")) continue;
            int rank = selectedRank(choices.get(key), maximum);
            if (rank > maximum) continue;
            var instance = affix(form, key, rank, quality);
            if (instance != null) {
                affixes.put(instance.affix(), new AffixInstance(instance.affix(), stack, rarity, instance.level()));
            }
        }
        seal(stack);
        AffixHelper.setRarity(stack, rarity.get());
        AffixHelper.setAffixes(stack, affixes);

        SocketHelper.setSockets(stack, sockets);
        var active = activeGems(form, choices, sockets);
        var gems = new ArrayList<GemInstance>(sockets);
        for (int i = 0; i < sockets; i++) {
            var instance = active.get("gem/" + i);
            if (instance == null) {
                gems.add(GemInstance.EMPTY);
                continue;
            }
            var gem = GemInstance.socketed(category(form), instance.gemStack().copy());
            gems.add(gem.isValid() ? gem : GemInstance.EMPTY);
        }
        SocketHelper.setGems(stack, new SocketedGems(gems));
        var summary = new CompoundTag();
        summary.putInt(LEVEL, level);
        if (ascended) summary.putBoolean(ASCENDED, true);
        ModDataComponents.MYTHIC_PLAN.set(stack, summary);
    }

    static void clearProjection(ItemStack stack) {
        if (!ModDataComponents.MYTHIC_PLAN.has(stack)) return;
        ModDataComponents.MYTHIC_PLAN.remove(stack);
        stack.removeTagKey(AffixHelper.AFFIX_DATA);
    }

    private static int parseClamped(String value, int min, int max, int fallback) {
        if (value == null) return fallback;
        try {
            return Mth.clamp(Integer.parseInt(value), min, max);
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    static PhaseTooltip.MythicSummary projectionSummary(ItemStack stack) {
        int sockets = SocketHelper.getSockets(stack);
        var gemNames = new ArrayList<Component>();
        var socketed = SocketHelper.getGems(stack);
        for (var gem : socketed.streamValidGems().toList()) {
            gemNames.add(gem.gemStack().getHoverName());
        }
        var affixNames = new ArrayList<Component>();
        var affixes = AffixHelper.getAffixes(stack);
        if (!affixes.isEmpty()) {
            for (var entry : affixes.entrySet().stream()
                    .sorted(Comparator.comparing(e -> e.getKey().getId().toString())).toList()) {
                var af = entry.getValue();
                if (af == null || !af.isValid()) continue;
                affixNames.add(af.getName(true));
            }
        }
        if (gemNames.isEmpty() && affixNames.isEmpty()) return null;
        var tag = ModDataComponents.MYTHIC_PLAN.get(stack);
        int percent = (Mth.clamp(tag != null ? tag.getInt(LEVEL) : 0, 0, 4) + 1) * 20;
        boolean ascended = tag != null && tag.getBoolean(ASCENDED);
        return new PhaseTooltip.MythicSummary(ascended, percent, Math.max(sockets, gemNames.size()),
                List.copyOf(gemNames), List.copyOf(affixNames));
    }

    static void rows(PhaseSession s, PhaseRows menu) {
        Gear gear = s.gear;
        var stock = s.station == null ? s.context.stock(gear) : s.context.bank.originals;
        var module = s.workbench == null ? module(stock) : forgeModule(s);
        if (module.isEmpty()) return;
        int level = ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0);
        var setup = s.context.current(gear);
        boolean manage = s.manages();
        if (!s.wheel) gemRows(s, menu, module, gear, setup, level, manage);
        // Affixes are chosen from the equipment; the workstation only handles what costs items.
        if (s.station != null || !s.context.usable(gear)) return;
        affixRows(s, menu, module, gear, setup, level);
    }

    static void linkedAffixRows(PhaseSession s, PhaseRows menu, Gear gear) {
        if (!s.context.usable(gear)) return;
        var module = module(s.context.stock(gear));
        if (module.isEmpty()) return;
        int level = ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0);
        affixRows(s, menu, module, gear, s.context.current(gear), level);
    }

    private static void gemRows(PhaseSession s, PhaseRows menu, ItemStack module, Gear gear, Setup setup,
                                int level, boolean manage) {
        var config = setup.options();
        var form = formFor(gear, setup.tool());
        int sockets = socketCount(module);
        boolean forge = s.station != null;
        var page = forge ? Page.FORGE : Page.MYTHIC;
        int count = (int) config.keySet().stream().filter(key -> socketKey(key, sockets)).count();
        var cost = tr("strength_hint", UPGRADE_SIGILS, UPGRADE_LEVELS);
        Predicate<Request> upgrade = !manage || level >= 4 ? null : r -> {
            if (!s.manages() || !s.context.bank.originals.contains(module)
                    || ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0) != level) return false;
            var inventory = s.player.getInventory();
            var sigil = Adventure.Items.SIGIL_OF_ENHANCEMENT.get();
            int available = inventory.items.stream().filter(stack -> stack.is(sigil)).mapToInt(ItemStack::getCount).sum();
            int levels = s.player.experienceLevel;
            var preview = tr("strength_preview", (level + 1) * 20, (level + 2) * 20).copy()
                    .append("\n").append(cost).append("\n").append(tr("strength_available", available, levels));
            boolean insufficient = available < UPGRADE_SIGILS || levels < UPGRADE_LEVELS;
            var missing = tr("strength_missing", Math.max(0, UPGRADE_SIGILS - available), Math.max(0, UPGRADE_LEVELS - levels));
            if (insufficient) preview.append("\n").append(missing);
            for (var key : config.keySet()) {
                if (!key.startsWith("affix/")) continue;
                String selection = config.get(key);
                if (selection != null && !selection.equals("1") && !selection.equals("max")) continue;
                int rank = maximumRank(level);
                var current = affix(form, key, rank, MYTHIC);
                var upgraded = affix(form, key, rank + 2, MYTHIC);
                if (current == null || upgraded == null) continue;
                preview.append("\n").append(current.getAugmentingText()).append(" → ")
                        .append(upgraded.getAugmentingText());
            }
            if (!s.confirm("strength", preview)) return false;
            if (insufficient) {
                s.status = missing;
                return false;
            }
            int remaining = UPGRADE_SIGILS;
            for (int slot = 0; slot < inventory.items.size() && remaining > 0; slot++) {
                if (inventory.items.get(slot).is(sigil)) remaining -= inventory.removeItem(slot, remaining).getCount();
            }
            s.player.setExperienceLevels(levels - UPGRADE_LEVELS);
            ModDataComponents.MYTHIC_LEVEL.set(module, level + 1);
            refreshModule(s);
            return true;
        };
        boolean ascended = quality(module).equals(FIRMAMENT);
        menu.line(page, "myth", module.getItem(), tr(ascended ? "firmament_stats" : "myth", (level + 1) * 20, count, sockets))
                .hint(level >= 4 ? tr("max_strength") : manage ? cost : tr("strength_station")).state(1)
                .button("upgrade", upgrade).add();
        if (forge) {
            ascensionRow(s, menu, module, manage, ascended);
            return;
        }
        var stock = ModuleInventory.expanded(s.context.stock(gear));
        var usage = new GemUsage(form, config, stock);
        int selected = s.selectedSocket < sockets ? s.selectedSocket : -1;
        int free = sockets;
        for (int slot = 0; slot < sockets; slot++) {
            if (free == sockets && !config.containsKey("gem/" + slot)) free = slot;
            socketRow(s, menu, gear, setup, usage, slot);
        }
        int target = selected >= 0 ? selected : free < sockets ? free : -1;
        int preview = Math.max(0, target);

        // Group gems in storage by gem type, then expand rarities for the selected type.
        var byType = new LinkedHashMap<ResourceLocation, List<ItemStack>>();
        for (var original : stock) {
            if (!isGem(original)) continue;
            var typeId = GemInstance.unsocketed(original).gem().getId();
            byType.computeIfAbsent(typeId, k -> new ArrayList<>()).add(original);
        }
        menu.line(page, "gems", Items.HOPPER, tr("gem_filter"))
                .check(s.filterCompatibleGems)
                .click(r -> { s.filterCompatibleGems = !s.filterCompatibleGems; return true; }).add();
        for (var groupEntry : byType.entrySet()) {
            var typeId = groupEntry.getKey();
            var stacks = groupEntry.getValue();
            var distinctRarities = new LinkedHashMap<String, ItemStack>();
            stacks.stream()
                    .sorted(Comparator.comparingInt((ItemStack st) -> GemInstance.unsocketed(st).rarity().get().ordinal()).reversed())
                    .forEach(st -> distinctRarities.putIfAbsent(gemId(st), st));
            boolean anyCompatible = distinctRarities.keySet().stream().anyMatch(id -> gem(form, id, preview) != null);
            if (s.filterCompatibleGems && !anyCompatible) continue;
            String typeKey = typeId.toString();
            boolean expanded = typeKey.equals(s.expandedGemType) || distinctRarities.size() == 1;
            if (distinctRarities.size() > 1) {
                var representative = distinctRarities.values().iterator().next();
                var groupName = Component.translatable(representative.getDescriptionId());
                int used = distinctRarities.keySet().stream().mapToInt(usage::used).sum();
                int total = stacks.stream().mapToInt(ItemStack::getCount).sum();
                var occupied = uniqueGem(representative) ? usage.uniqueProblem(gem(form, gemId(representative), preview), -1) : null;
                var title = Component.literal(expanded ? "▾ " : "▸ ")
                        .append(groupName).append(" (" + distinctRarities.size() + ") · ").append(tr("gem_usage", used, total));
                if (!anyCompatible) title.append(" · ").append(tr("unsupported"));
                else if (occupied != null) title.append(" · ").append(occupied);
                else if (used >= total) title.append(" · ").append(tr("gem_shortage"));
                menu.line(page, "gems", representative.getItem(), title).optionKey(gemId(representative)).value(groupName)
                        .hint(tr("gem_group_hint"))
                        .state(anyCompatible ? (expanded ? 1 : 0) : -1)
                        .click(r -> {
                            s.expandedGemType = expanded ? "" : typeKey;
                            return true;
                        }).add();
            }
            if (!expanded) continue;
            for (var rarityEntry : distinctRarities.entrySet()) {
                String id = rarityEntry.getKey();
                var original = rarityEntry.getValue();
                var instance = gem(form, id, preview);
                if (s.filterCompatibleGems && instance == null) continue;
                var prefix = distinctRarities.size() > 1 ? "  " : "";
                var gemName = original.getHoverName();
                var title = Component.literal(prefix).append(gemName).append(" · ").append(usage.label(id));
                var line = menu.line(page, "gems", original.getItem(), title).optionKey(id).value(gemName);
                Component blocked = usage.problem(id, instance, target);
                if (target < 0 && instance != null) {
                    for (int slot = 0; slot < sockets; slot++) {
                        if (usage.problem(id, instance, slot) != null) continue;
                        int position = slot + 1;
                        line.menu("slot", position, request -> request.position() == position
                                && socketGem(s, gear, setup, selected, position - 1, id));
                        blocked = null;
                    }
                } else if (blocked == null) {
                    Predicate<Request> add = request -> request.position() == 0 && socketGem(s, gear, setup, selected, target, id);
                    line.click(add).button("socket_gem", add);
                }
                if (blocked != null) title.append(" · ").append(blocked);
                var hint = (blocked != null ? blocked : selected >= 0 ? tr("gem_target", target + 1)
                        : target < 0 ? tr("gem_replace", sockets) : tr("gem_hint")).copy();
                if (instance != null) hint.append("\n").append(instance.getSocketBonusTooltip());
                line.hint(hint).state(blocked == null ? 0 : -1).add();
            }
        }
    }

    private static final class GemUsage {
        private final Map<String, String> config;
        private final int sockets;
        private final Map<String, String> active = new LinkedHashMap<>();
        private final Map<String, Integer> totals = new LinkedHashMap<>();

        GemUsage(Item form, Map<String, String> config, List<ItemStack> stock) {
            this.config = config;
            this.sockets = socketCount(module(stock));
            for (var stack : stock) {
                if (isGem(stack)) totals.merge(gemId(stack), stack.getCount(), Integer::sum);
            }
            selectGems(form, config, stock, active, new ArrayList<>(), sockets);
            active.keySet().retainAll(activeGems(form, active, sockets).keySet());
        }

        int used(String id) {
            return java.util.Collections.frequency(active.values(), id);
        }

        Component label(String id) {
            return tr("gem_usage", used(id), totals.getOrDefault(id, 0));
        }

        Component uniqueProblem(GemInstance instance, int except) {
            if (instance == null || !instance.gem().get().isUnique()) return null;
            int limit = uniqueLimit(sockets, instance);
            int occupied = 0;
            String prefix = instance.gem().getId() + "@";
            var used = limit == 1 && sockets == FIRMAMENT_SLOTS ? active : config;
            for (int slot = 0; slot < sockets; slot++) {
                if (slot == except || !used.getOrDefault("gem/" + slot, "").startsWith(prefix)) continue;
                if (++occupied < limit) continue;
                if (limit == 2) return tr("gem_pair_full");
                return sockets == FIRMAMENT_SLOTS ? tr("gem_single_effect", slot + 1) : tr("gem_unique_used", slot + 1);
            }
            return null;
        }

        Component problem(String id, GemInstance instance, int slot) {
            if (instance == null) return tr("unsupported");
            var uniqueProblem = uniqueProblem(instance, slot);
            if (uniqueProblem != null) return uniqueProblem;
            if (id.equals(active.get("gem/" + slot))) return tr("gem_equipped");
            return used(id) >= totals.getOrDefault(id, 0) ? tr("gem_shortage") : null;
        }
    }

    private static void socketRow(PhaseSession session, PhaseRows menu, Gear gear, Setup setup, GemUsage usage, int slot) {
        String key = "gem/" + slot;
        String id = usage.active.getOrDefault(key, setup.options().get(key));
        boolean selected = session.selectedSocket == slot;
        var title = id == null ? tr("gem_empty") : gemLabel(id);
        var hint = tr(selected ? "gem_selected" : "gem_select", slot + 1).copy();
        var line = menu.line(Page.MYTHIC, "sockets", Adventure.Items.GEM.get(), title).state(selected ? 1 : 0)
                .click(request -> {
                    if (request.position() != 0 || session.gear != gear) return false;
                    session.selectedSocket = session.selectedSocket == slot ? -1 : slot;
                    return true;
                });
        if (id != null) {
            line.optionKey(id);
            var instance = gem(formFor(gear, setup.tool()), id, slot);
            hint.append("\n").append(usage.label(id));
            if (instance == null) hint.append(" · ").append(tr("paused"));
            else if (!usage.active.containsKey(key)) {
                var problem = usage.problem(id, instance, slot);
                hint.append(" · ").append(problem == null ? tr("gem_shortage") : problem);
            } else hint.append("\n").append(instance.getSocketBonusTooltip());
            hint.append("\n").append(tr("gem_remove"));
            line.button("remove", request -> {
                if (request.position() != 0 || session.gear != gear || !setup.equals(session.context.current(gear))
                        || !edit(session, gear, setup, key, null)) return false;
                if (session.selectedSocket == slot) session.selectedSocket = -1;
                return true;
            });
        }
        line.hint(hint).add();
    }

    private static boolean socketGem(PhaseSession session, Gear gear, Setup setup, int selected, int slot, String id) {
        if (session.gear != gear || session.selectedSocket != selected || !session.context.usable(gear)
                || !setup.equals(session.context.current(gear))) return false;
        var stock = ModuleInventory.expanded(session.context.stock(gear));
        if (slot < 0 || slot >= socketCount(module(stock))) return false;
        var form = formFor(gear, setup.tool());
        var usage = new GemUsage(form, setup.options(), stock);
        var problem = usage.problem(id, gem(form, id, slot), slot);
        if (problem != null) {
            session.status = problem;
            return false;
        }
        String key = "gem/" + slot;
        if (setup.options().containsKey(key)) {
            var before = usage.active.getOrDefault(key, setup.options().get(key));
            var prompt = tr("replace_confirm", slot + 1).copy().append("\n").append(gemLabel(before)).append(" → ").append(gemLabel(id));
            if (!session.confirm("replace" + id + slot, prompt)) return false;
        }
        if (!edit(session, gear, setup, key, id)) return false;
        session.selectedSocket = -1;
        return true;
    }

    private static boolean firmamentAvailable() {
        return RarityRegistry.INSTANCE.holder(FIRMAMENT).isBound()
                && affix(Items.NETHERITE_SWORD, "affix/apotheosis:sword/attribute/violent", MythicRanks.NORMAL, FIRMAMENT) != null
                && affix(Items.NETHERITE_PICKAXE, "affix/apotheosis:breaker/attribute/destructive", MythicRanks.NORMAL, FIRMAMENT) != null;
    }

    private static void ascensionRow(PhaseSession session, PhaseRows menu, ItemStack module, boolean manage, boolean ascended) {
        if (ModItems.FIRMAMENT_MARROW == null) return;
        var marrow = ModItems.FIRMAMENT_MARROW.get();
        boolean available = firmamentAvailable();
        var hint = available ? tr("ascend_hint", ASCENSION_COST) : tr("ascend_unavailable");
        menu.line(Page.FORGE, "myth", marrow, tr(ascended ? "ascended" : "ascend")).hint(hint).state(ascended ? 1 : 0)
                .button("ascend", !manage || ascended || !available ? null : request -> {
                    var bank = session.context.bank;
                    if (!session.manages() || !bank.originals.contains(module) || quality(module).equals(FIRMAMENT)
                            || !firmamentAvailable()) return false;
                    var inventory = session.player.getInventory();
                    int owned = inventory.items.stream().filter(stack -> stack.is(marrow)).mapToInt(ItemStack::getCount).sum();
                    if (owned < ASCENSION_COST) {
                        session.status = tr("ascend_missing", ASCENSION_COST - owned);
                        return false;
                    }
                    if (!session.confirm("firmament:" + session.forgeIndex, hint)) return false;
                    int needed = ASCENSION_COST;
                    for (int slot = 0; slot < inventory.items.size() && needed > 0; slot++) {
                        if (inventory.items.get(slot).is(marrow)) needed -= inventory.removeItem(slot, needed).getCount();
                    }
                    ModDataComponents.MYTHIC_LEVEL.set(module, 4);
                    ModDataComponents.FIRMAMENT_ASCENDED.set(module, true);
                    refreshModule(session);
                    return true;
                }).add();
    }

    private static void refreshModule(PhaseSession session) {
        var bank = session.context.bank;
        bank.revision++;
        for (var member : session.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
        PhaseRuntime.notifyRestored(session.player.server, session.owner, bank);
    }

    private static void affixRows(PhaseSession s, PhaseRows menu, ItemStack module, Gear gear, Setup setup, int level) {
        var config = setup.options();
        var form = formFor(gear, setup.tool());
        int maximum = maximumRank(level);
        var quality = quality(module);
        var limits = limits(form, quality);
        int capacity = limits.values().stream().mapToInt(Integer::intValue).sum();
        var enabled = config.entrySet().stream().filter(entry -> entry.getKey().startsWith("affix/"))
                .map(entry -> affix(form, entry.getKey(), selectedRank(entry.getValue(), maximum), quality))
                .filter(java.util.Objects::nonNull).toList();
        if (!s.wheel && s.gear == gear) menu.line(Page.MYTHIC, "affix", module.getItem(), tr("affix_slots", enabled.size(), capacity))
                .hint(tr("affix_level_hint", maximum)).add();
        for (var id : AffixRegistry.INSTANCE.getKeys().stream().sorted().toList()) {
            String key = "affix/" + id;
            boolean on = config.containsKey(key);
            int rank = on ? selectedRank(config.get(key), maximum) : maximum;
            var instance = affix(form, key, Mth.clamp(rank, 1, MythicRanks.NORMAL), quality);
            if (instance == null) continue;
            var type = instance.affix().get().getType();
            int limit = limits.getOrDefault(type, 0);
            if (limit == 0) continue;
            var selected = enabled.stream()
                    .filter(af -> af.affix().get().getType() == type)
                    .sorted(Comparator.comparing(af -> af.affix().getId())).toList();
            var affixName = instance.getName(true);
            var title = tr(affixTypeKey(type)).copy().append(" " + selected.size() + "/" + limit + " · ")
                    .append(affixName);
            if (on) title.append(" · ").append(tr("affix_rank", rank, maximum));
            var member = new PhaseActions.Switch(gear, key, title, on);
            var hint = Component.empty().append(instance.getAugmentingText());
            Predicate<Request> choose = r -> {
                String input = r.input().strip();
                boolean explicitRank = input.matches("[1-9]|10");
                boolean replaceSelection = input.matches("replace:[1-9]");
                if (!input.isEmpty() && !explicitRank && !input.equalsIgnoreCase("max")
                        && !replaceSelection) {
                    s.status = tr("affix_rank_hint", maximum);
                    return false;
                }
                if (explicitRank && Integer.parseInt(input) > maximum) {
                    s.status = tr("affix_rank_locked", maximum, Integer.parseInt(input));
                    return false;
                }
                if (on && input.isEmpty()) return edit(s, gear, setup, key, null);
                if (on && explicitRank) return edit(s, gear, setup, key, "tenth:" + input);
                if (on && input.equalsIgnoreCase("max")) return edit(s, gear, setup, key, "max");
                if (on) {
                    s.status = tr("affix_rank_hint", maximum);
                    return false;
                }
                var next = new LinkedHashMap<>(config);
                var conflicts = new ArrayList<AffixInstance>();
                if (selected.size() >= limit) {
                    int replace = 0;
                    if (limit > 1) {
                        if (replaceSelection && Integer.parseInt(input.substring(8)) <= selected.size()) {
                            replace = Integer.parseInt(input.substring(8)) - 1;
                        } else {
                            var choices = tr("choose").copy();
                            for (int n = 0; n < selected.size(); n++)
                                choices.append(" " + (n + 1) + " ").append(selected.get(n).getName(true));
                            s.status = choices;
                            return false;
                        }
                    }
                    var old = selected.get(replace);
                    next.remove("affix/" + old.affix().getId());
                    conflicts.add(old);
                }
                if (!conflicts.isEmpty()) {
                    var note = tr("disable").copy();
                    conflicts.forEach(a -> note.append(a.getName(true)).append(" "));
                    s.status = note;
                }
                next.put(key, explicitRank ? "tenth:" + input : "max");
                return save(s, gear, setup, next);
            };
            boolean crowded = !on && limit > 1 && selected.size() >= limit;
            boolean conflict = !on && selected.size() >= limit;
            if (conflict && !crowded) {
                hint.append("\n").append(tr("disable"));
                for (var other : selected) hint.append(other.getName(true)).append(" ");
            }
            if (crowded) {
                hint.append("\n").append(tr("replace_affix").copy().withStyle(style -> style.withColor(0xA8E2FF)));
                for (int n = 0; n < selected.size(); n++)
                    hint.append("\n" + (n + 1) + " · ").append(selected.get(n).getName(true));
            }
            var line = menu.line(Page.MYTHIC, "affix", module.getItem(), title).value(affixName).hint(hint).state(conflict ? 2 : 0)
                    .click(r -> choose.test(with(r, "")));
            for (int n = 1; n <= maximum; n++) {
                String value = Integer.toString(n);
                line.menu("rank", n, r -> choose.test(with(r, value)));
            }
            line.menu("rank_max", 0, r -> choose.test(with(r, "max")));
            if (crowded) for (int n = 1; n <= selected.size(); n++) {
                String value = "replace:" + n;
                line.menu("replace", n, r -> choose.test(with(r, value)));
            }
            menu.effect(member, line);
        }
    }

    private static Request with(Request request, String input) {
        return new Request(request.session(), request.action(), request.shift(), input, 0);
    }

    private static boolean edit(PhaseSession session, Gear gear, Setup setup, String key, String value) {
        var next = new LinkedHashMap<>(setup.options());
        if (value == null) next.remove(key);
        else next.put(key, value);
        return save(session, gear, setup, next);
    }

    private static boolean save(PhaseSession session, Gear gear, Setup setup, Map<String, String> options) {
        return session.context.usable(gear) && session.context.edit(Map.of(gear,
                new Setup(setup.tool(), setup.modules(), options, setup.gun())));
    }

    private static ItemStack forgeModule(PhaseSession session) {
        var originals = session.context.bank.originals;
        int index = session.forgeIndex;
        return index >= 0 && index < originals.size() && ModuleInventory.mythic(originals.get(index))
                ? originals.get(index) : ItemStack.EMPTY;
    }
}
