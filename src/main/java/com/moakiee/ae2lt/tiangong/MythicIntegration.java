package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;

import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.Affix;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.affix.AffixType;
import dev.shadowsoffire.apotheosis.affix.ItemAffixes;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.loot.LootRule;
import dev.shadowsoffire.apotheosis.loot.RarityRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.GemInstance;
import dev.shadowsoffire.apotheosis.socket.gem.GemRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.Purity;
import dev.shadowsoffire.apotheosis.socket.gem.UnsocketedGem;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Request;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/** Optional projection of phase selections into Apotheosis' native item components. */
public final class MythicIntegration {
    private static final ResourceLocation MYTHIC = ResourceLocation.fromNamespaceAndPath("apotheosis", "mythic");
    private static final int SLOTS = 4;
    private static final String LEVEL = "mythic_level";
    private static final String SIGILS = "mythic_sigils";
    private static final String MALICE = "malice";
    private static final int SUPREME_RANK = 6;
    private static final int MALICE_RANK = 7;
    private static final String SOCKET_COUNT = "mythic_socket_count";
    private static final int UPGRADE_SIGILS = 64;
    private static final int UPGRADE_LEVELS = 600;

    private MythicIntegration() {}

    static boolean accepts(ItemStack stack) {
        return stack.is(ModItems.MYTHIC_MODULE) || isGem(stack);
    }

    static boolean isGem(ItemStack stack) {
        return stack.is(Apoth.Items.GEM.value()) && UnsocketedGem.of(stack).isValid();
    }

    static boolean uniqueGem(ItemStack stack) {
        return isGem(stack) && UnsocketedGem.of(stack).gem().get().isUnique();
    }

    static boolean nativeArmorUpgrades(ItemStack stack) {
        return stack.getItem() instanceof BaseCelestweaveArmorItem && !stack.has(ModDataComponents.MYTHIC_PLAN)
                && (stack.has(Apoth.Components.AFFIXES) || stack.has(Apoth.Components.RARITY)
                || stack.has(Apoth.Components.SOCKETS) || stack.has(Apoth.Components.SOCKETED_GEMS));
    }

    private static ItemStack module(List<ItemStack> stock) {
        for (var stack : stock) if (stack.is(ModItems.MYTHIC_MODULE)) return stack;
        return ItemStack.EMPTY;
    }

    private static ItemStack sample(Form form) {
        return form.item().getDefaultInstance();
    }

    static Form compatibilityForm(ToolSettings tool) {
        if (tool.form() != Form.AUTO) return tool.form();
        return java.util.stream.Stream.concat(tool.mining().stream(), tool.use().stream()).distinct()
                .filter(form -> !LootCategory.forItem(sample(form)).isNone())
                .min(Comparator.comparingInt(form -> LootCategory.forItem(sample(form)).priority()))
                .orElse(Form.WRENCH);
    }

    public static LootCategory category(ToolSettings tool) {
        return category(compatibilityForm(tool));
    }

    private static LootCategory category(Form form) {
        if (form == Form.RAILGUN) return LootCategory.forItem(Items.NETHERITE_SWORD.getDefaultInstance());
        return LootCategory.forItem(sample(form));
    }

    public static LootCategory categoryForRailgun() {
        return category(Form.RAILGUN);
    }

    private static Item formFor(Gear gear, ToolSettings tool) {
        return gear == Gear.TOOL ? compatibilityForm(tool).item() : gear.item();
    }

    private static boolean supportedRailgunAffix(String key) {
        return key.equals("affix/apotheosis:melee/attribute/violent")
                || key.equals("affix/apotheosis:melee/attribute/murderous")
                || key.equals("affix/apotheosis:melee/executing")
                || key.equals("affix/apotheosis:generic/telepathic");
    }

    private static Map<AffixType, Integer> limits(Item form) {
        var limits = new EnumMap<AffixType, Integer>(AffixType.class);
        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        if (rarity.isBound()) {
            for (var rule : rarity.get().getRules(LootCategory.forItem(form.getDefaultInstance()))) {
                if (rule instanceof LootRule.AffixLootRule affix) limits.merge(affix.type(), 1, Integer::sum);
            }
        }
        return limits;
    }

    private static AffixInstance affix(Item form, String key, int level) {
        if (form instanceof ElectromagneticRailgunItem && !supportedRailgunAffix(key)) return null;
        if (level < 1 || level > MALICE_RANK) return null;
        var id = ResourceLocation.tryParse(key.substring(6));
        if (id == null) return null;
        var holder = AffixRegistry.INSTANCE.holder(id);
        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        if (!holder.isBound() || !rarity.isBound()) return null;
        var sample = form.getDefaultInstance();
        if (!holder.get().canApplyTo(sample, LootCategory.forItem(sample), rarity.get())) return null;
        float strength = level == MALICE_RANK ? Affix.MAX_LEVEL : level == SUPREME_RANK ? 1.5f : level * Affix.STANDARD_MAX_LEVEL / 5f;
        return new AffixInstance(holder, strength, rarity, sample);
    }

    static String gemId(ItemStack stack) {
        var gem = UnsocketedGem.of(stack);
        return gem.gem().getId() + "@" + gem.purity().ordinal();
    }

    static GemInstance gem(Form form, String id, int slot) {
        return gem(form.item(), id, slot);
    }

    private static GemInstance gem(Item form, String id, int slot) {
        var stack = gemStack(id);
        if (stack.isEmpty()) return null;
        var instance = GemInstance.socketed(form.getDefaultInstance(), stack, slot);
        return instance.isValid() ? instance : null;
    }

    static ItemStack gemStack(String id) {
        if (id == null) return ItemStack.EMPTY;
        int split = id.lastIndexOf('@');
        if (split <= 0 || split != id.length() - 2) return ItemStack.EMPTY;
        int purity = id.charAt(split + 1) - '0';
        var purities = Purity.values();
        if (purity < 0 || purity >= purities.length) return ItemStack.EMPTY;
        var key = ResourceLocation.tryParse(id.substring(0, split));
        if (key == null) return ItemStack.EMPTY;
        var holder = GemRegistry.INSTANCE.holder(key);
        return holder.isBound() ? holder.get().toStack(purities[purity]) : ItemStack.EMPTY;
    }

    private static boolean knownGem(String id, int slot) {
        for (var gear : Gear.values()) if (gear.armor() && gem(gear.item(), id, slot) != null) return true;
        for (Form form : Form.values()) {
            if (gem(form, id, slot) != null) return true;
        }
        return false;
    }

    private static boolean knownAffix(String key, int level) {
        for (var gear : Gear.values()) if (gear.armor() && affix(gear.item(), key, level) != null) return true;
        for (Form form : Form.values()) {
            if (affix(form.item(), key, level) != null) return true;
        }
        return false;
    }

    static int socketCount(ItemStack module) {
        if (module.isEmpty() || !module.is(ModItems.MYTHIC_MODULE)) return 0;
        return SLOTS;
    }

    static Component gemLabel(String id) {
        if (id == null) return Component.empty();
        var stack = gemStack(id);
        return stack.isEmpty() ? Component.literal(id) : stack.getHoverName();
    }

    static Component affixLabel(Item form, String key, int rank) {
        int clamped = Math.clamp(rank, 1, 5);
        var instance = affix(form, key, clamped);
        if (instance != null) return instance.getName(true);
        for (Form candidate : Form.values()) {
            instance = affix(candidate.item(), key, clamped);
            if (instance != null) return instance.getName(true);
        }
        return Component.literal(key);
    }

    public record ModuleInfo(int strengthPercent, int sockets, int maxSockets, int gems, int capacity, int sigilStage) {}

    public record ProjectionSummary(int strengthPercent, int activeGems, int displaySockets,
                                    List<Component> gems, List<Component> affixes) {}

    public static ModuleInfo moduleInfo(ItemStack module) {
        if (module.isEmpty() || !module.is(ModItems.MYTHIC_MODULE)) {
            return new ModuleInfo(0, 0, SLOTS, 0, PhaseStorage.CAPACITY, 0);
        }
        int level = module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0);
        int stage = sigils(module);
        int sockets = socketCount(module);
        int gems = (int) ModuleInventory.contents(module).stream().filter(MythicIntegration::isGem).count();
        return new ModuleInfo(strengthPercent(level, stage), sockets, SLOTS, gems, PhaseStorage.CAPACITY, stage);
    }

    static Component moduleStatsLine(ItemStack module) {
        if (module.isEmpty() || !module.is(ModItems.MYTHIC_MODULE)) return Component.empty();
        var info = moduleInfo(module);
        return tr("tip.mythic_stats", info.strengthPercent(), info.sockets(), info.maxSockets(), info.gems(), info.capacity());
    }

    private static int sigils(ItemStack module) {
        return module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) == 4 ? module.getOrDefault(ModDataComponents.MYTHIC_SIGILS, 0) : 0;
    }

    private static int strengthPercent(int level, int stage) {
        return stage > 0 ? 150 : (level + 1) * 20;
    }

    private static int maximumRank(int level, int stage) {
        return stage > 0 ? SUPREME_RANK : level + 1;
    }

    static Component optionSummary(Gear gear, ToolSettings tool, String key, String value) {
        if (key.startsWith("mythic_") || key.equals("gem/4")) return null;
        var form = formFor(gear, tool);
        if (key.startsWith("gem/")) {
            int slot = key.length() == 5 && Character.isDigit(key.charAt(4)) ? key.charAt(4) - '0' + 1 : 0;
            var label = gemLabel(value);
            return slot > 0 ? Component.literal(slot + " · ").append(label) : label;
        }
        if (key.startsWith("affix/")) {
            int rank = selectedRank(value, 5);
            return affixLabel(form, key, rank);
        }
        return null;
    }

    static Map<String, String> resolve(Gear gear, ToolSettings tool, Map<String, String> requested,
                                       List<ItemStack> stock, List<Component> missing) {
        var form = formFor(gear, tool);
        var module = module(stock);
        if (module.isEmpty()) {
            missing.add(ModItems.MYTHIC_MODULE.get().getDescription());
            return Map.of();
        }
        var result = new LinkedHashMap<String, String>();
        int level = module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0);
        int stage = sigils(module);
        int maximum = maximumRank(level, stage);
        int sockets = socketCount(module);
        var limits = limits(form);
        String charged = null;
        List<Affix> active = new ArrayList<>();
        for (String key : requested.keySet().stream().sorted().toList()) {
            if (!key.startsWith("affix/")) continue;
            String selection = requested.get(key);
            int rank = selectedRank(selection, maximum);
            var instance = affix(form, key, rank);
            if (instance == null) {
                // A form change suspends previously chosen effects without erasing the selection.
                if (knownAffix(key, Math.clamp(rank, 1, 5))) result.put(key, selection);
                else missing.add(affixLabel(form, key, rank));
                continue;
            }
            if (rank == MALICE_RANK && (stage < 2 || charged != null || instance.isLevelIndependent())) {
                missing.add(tr("malice_unavailable"));
                selection = "max";
            } else if (rank != MALICE_RANK && rank > maximum) {
                result.put(key, selection);
                missing.add(affixLabel(form, key, rank).copy().append(" · " + rank + "/" + maximum));
                continue;
            }
            var af = instance.getAffix();
            var type = af.definition().type();
            if (limits.getOrDefault(type, 0) == 0 || active.stream().anyMatch(other ->
                    !af.isCompatibleWith(other) || !other.isCompatibleWith(af))) {
                missing.add(affixLabel(form, key, rank));
                continue;
            }
            limits.merge(type, -1, Integer::sum);
            active.add(af);
            if (MALICE.equals(selection)) charged = key;
            result.put(key, selection);
        }
        if (charged != null && limits.values().stream().noneMatch(remaining -> remaining > 0)) {
            result.put(charged, "max");
            missing.add(tr("malice_full"));
        }
        selectGems(form, requested, stock, result, missing, sockets);
        if (!result.isEmpty()) {
            result.put(LEVEL, Integer.toString(level));
            result.put(SIGILS, Integer.toString(stage));
            result.put(SOCKET_COUNT, Integer.toString(sockets));
        }
        return result;
    }

    private static int selectedRank(String selection, int maximum) {
        if (MALICE.equals(selection)) return MALICE_RANK;
        if (selection == null || selection.equals("1") || selection.equals("max")) return maximum;
        if (selection.startsWith("rank:") && selection.substring(5).matches("[1-5]"))
            return Integer.parseInt(selection.substring(5));
        return maximum;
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
        int maximum = module.isEmpty() ? 0 : maximumRank(module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0), sigils(module));
        var form = formFor(gear, tool);
        var missing = new ArrayList<Component>();
        for (var entry : requested.entrySet()) {
            if (!entry.getKey().startsWith("affix/")) continue;
            int rank = selectedRank(entry.getValue(), Math.max(1, maximum));
            if (rank == MALICE_RANK && sigils(module) == 2) continue;
            if (rank > maximum && affix(form, entry.getKey(), rank) != null)
                missing.add(affixLabel(form, entry.getKey(), rank).copy().append(" · " + rank + "/" + maximum));
        }
        return missing;
    }

    private static void selectGems(Item form, Map<String, String> requested, List<ItemStack> stock,
                                   Map<String, String> result, List<Component> missing, int sockets) {
        if (requested.keySet().stream().noneMatch(k -> k.startsWith("gem/"))) return;
        var gems = new ArrayList<>(stock.stream().filter(MythicIntegration::isGem)
                .sorted(Comparator.comparingInt(i -> UnsocketedGem.of(i).purity().ordinal()))
                .map(ItemStack::copy).toList());
        var unique = new HashSet<ResourceLocation>();
        var slots = requested.keySet().stream().filter(k -> k.matches("gem/[0-3]"))
                .sorted(Comparator.comparing(requested::get).reversed()).toList();
        for (var slot : slots) {
            String wanted = requested.get(slot);
            int index = Integer.parseInt(slot.substring(4));
            if (index >= SLOTS || !knownGem(wanted, index)) {
                missing.add(gemLabel(wanted));
                continue;
            }
            // Keep valid selections dormant when the module has fewer sockets or the current form
            // has no matching gem category. They become active again when the requirement changes.
            if (index >= sockets || gem(form, wanted, index) == null) {
                result.put(slot, wanted);
                continue;
            }
            for (var iterator = gems.iterator(); iterator.hasNext();) {
                var stack = iterator.next();
                var instance = UnsocketedGem.of(stack);
                var id = instance.gem().getId();
                if (!wanted.startsWith(id + "@") || !wanted.matches(".+@[0-5]")
                        || wanted.charAt(wanted.length() - 1) - '0' > instance.purity().ordinal()
                        || gem(form, gemId(stack), index) == null) continue;
                if (instance.gem().get().isUnique() && !unique.add(id)) break;
                result.put(slot, gemId(stack));
                stack.shrink(1);
                if (stack.isEmpty()) iterator.remove();
                break;
            }
            if (!result.containsKey(slot)) missing.add(gemLabel(wanted));
        }
    }

    static void publish(ItemStack stack, Gear gear, ToolSettings tool, Map<String, String> choices) {
        if (nativeArmorUpgrades(stack)) return;
        if (!choices.containsKey(LEVEL)) {
            clearProjection(stack);
            return;
        }

        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        int level = parseClamped(choices.get(LEVEL), 0, 4, 0);
        int stage = level == 4 ? parseClamped(choices.get(SIGILS), 0, 2, 0) : 0;
        int maximum = maximumRank(level, stage);
        int sockets = parseClamped(choices.get(SOCKET_COUNT), 0, SLOTS, 0);
        if (!rarity.isBound()) {
            clearProjection(stack);
            return;
        }

        var affixes = ItemAffixes.EMPTY.toBuilder();
        var form = formFor(gear, tool);
        for (String key : choices.keySet()) {
            if (!key.startsWith("affix/")) continue;
            int rank = selectedRank(choices.get(key), maximum);
            if (rank > maximum && !(rank == MALICE_RANK && stage == 2)) continue;
            var instance = affix(form, key, rank);
            if (instance != null) affixes.put(instance.affix(), instance.level());
        }
        AffixHelper.setRarity(stack, rarity.get());
        AffixHelper.setAffixes(stack, affixes.build());

        stack.set(Apoth.Components.SOCKETS, sockets);
        var gems = new ArrayList<ItemStack>(sockets);
        for (int i = 0; i < sockets; i++) {
            String id = choices.get("gem/" + i);
            var instance = id == null ? null : gem(form, id, i);
            if (instance == null) {
                gems.add(ItemStack.EMPTY);
                continue;
            }
            var gem = GemInstance.socketed(stack, instance.gemStack().copy(), i);
            gems.add(gem.isValid() ? gem.gemStack() : ItemStack.EMPTY);
        }
        stack.set(Apoth.Components.SOCKETED_GEMS, ItemContainerContents.fromItems(gems));
        var summary = new CompoundTag();
        summary.putInt(LEVEL, level);
        summary.putInt(SIGILS, stage);
        stack.set(ModDataComponents.MYTHIC_PLAN, CustomData.of(summary));
    }

    static void clearProjection(ItemStack stack) {
        if (!stack.has(ModDataComponents.MYTHIC_PLAN) && !(stack.getItem() instanceof TiangongItem)
                && !(stack.getItem() instanceof ElectromagneticRailgunItem)) return;
        stack.remove(ModDataComponents.MYTHIC_PLAN);
        stack.remove(Apoth.Components.AFFIXES);
        stack.remove(Apoth.Components.AFFIX_NAME);
        stack.remove(Apoth.Components.RARITY);
        stack.remove(Apoth.Components.SOCKETS);
        stack.remove(Apoth.Components.SOCKETED_GEMS);
    }

    private static int parseClamped(String value, int min, int max, int fallback) {
        if (value == null) return fallback;
        try {
            return Math.clamp(Integer.parseInt(value), min, max);
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    public static ProjectionSummary projectionSummary(ItemStack stack) {
        int sockets = stack.getOrDefault(Apoth.Components.SOCKETS, 0);
        int activeGems = 0;
        var gemNames = new ArrayList<Component>();
        var socketed = stack.get(Apoth.Components.SOCKETED_GEMS);
        if (socketed != null) {
            for (var gemStack : socketed.nonEmptyItems()) {
                activeGems++;
                gemNames.add(gemStack.getHoverName());
            }
        }
        var affixNames = new ArrayList<Component>();
        var affixes = AffixHelper.getAffixes(stack);
        if (!affixes.isEmpty()) {
            for (var entry : affixes.entrySet().stream()
                    .sorted(Comparator.comparing(e -> e.getKey().getId().toString())).toList()) {
                var af = entry.getValue();
                if (af == null) continue;
                affixNames.add(af.getName(true));
            }
        }
        if (activeGems == 0 && affixNames.isEmpty()) return null;
        var summary = stack.getOrDefault(ModDataComponents.MYTHIC_PLAN, CustomData.EMPTY);
        var tag = summary.copyTag();
        int percent = strengthPercent(tag.getInt(LEVEL), tag.getInt(SIGILS));
        return new ProjectionSummary(percent, activeGems, Math.max(sockets, activeGems),
                List.copyOf(gemNames), List.copyOf(affixNames));
    }

    /** Appends active shared mythic gem & affix summary lines into Tiangong / Railgun tooltips. */
    static void appendTooltipSummary(ItemStack stack, Item.TooltipContext context, List<Component> out) {
        var info = projectionSummary(stack);
        if (info == null) return;
        out.add(Component.literal("  ")
                .append(tr("tooltip.mythic_header", info.strengthPercent(), info.activeGems(),
                        info.displaySockets(), info.affixes().size()))
                .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        for (var g : info.gems()) {
            out.add(Component.literal("    ").append(g).withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        for (var a : info.affixes()) {
            out.add(Component.literal("    ").append(a).withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        }
    }

    private static AttributeTooltipContext tooltip(PhaseSession session) {
        var player = session.player;
        return AttributeTooltipContext.of(player, Item.TooltipContext.of(player.level()), TooltipFlag.NORMAL);
    }

    static void rows(PhaseSession s, PhaseRows menu) {
        Gear gear = s.gear;
        var stock = s.station == null ? s.context.stock(gear) : s.context.bank.originals;
        var module = s.workbench == null ? module(stock) : forgeModule(s);
        if (module.isEmpty()) return;
        int level = module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0);
        var setup = s.context.current(gear);
        boolean manage = s.manages();
        if (!s.wheel) gemRows(s, menu, module, gear, setup, level, manage);
        // Affixes are chosen from the equipment; the workstation only handles what costs items.
        if (s.station != null || !s.context.usable(gear)) return;
        affixRows(s, menu, module, gear, setup, level);
    }

    static void affixRowsForWheel(PhaseSession s, PhaseRows menu, Gear gear) {
        if (!s.context.usable(gear)) return;
        var module = module(s.context.stock(gear));
        if (module.isEmpty()) return;
        int level = module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0);
        affixRows(s, menu, module, gear, s.context.current(gear), level);
    }

    private static void gemRows(PhaseSession s, PhaseRows menu, ItemStack module, Gear gear, Setup setup,
                                int level, boolean manage) {
        var stock = s.workbench == null ? ModuleInventory.expanded(s.station == null ? s.context.stock(gear) : s.context.bank.originals)
                : ModuleInventory.contents(module);
        var config = setup.options();
        var form = formFor(gear, setup.tool());
        int sockets = socketCount(module);
        boolean forge = s.station != null;
        var page = forge ? Page.FORGE : Page.MYTHIC;
        int count = (int) config.keySet().stream().filter(k -> k.matches("gem/[0-3]")).count();
        var cost = tr("strength_hint", UPGRADE_SIGILS, UPGRADE_LEVELS);
        Predicate<Request> upgrade = !manage || level >= 4 ? null : r -> {
            if (!s.manages() || !s.context.bank.originals.contains(module)
                    || module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) != level) return false;
            var inventory = s.player.getInventory();
            var sigil = Apoth.Items.SIGIL_OF_ENHANCEMENT.value();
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
                int rank = selectedRank(selection, level + 1);
                var current = affix(form, key, rank);
                var upgraded = affix(form, key, rank + 1);
                if (current == null || upgraded == null) continue;
                preview.append("\n").append(current.getAugmentingText(tooltip(s))).append(" → ")
                        .append(upgraded.getAugmentingText(tooltip(s)));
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
            module.set(ModDataComponents.MYTHIC_LEVEL, level + 1);
            s.context.bank.revision++;
            for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
            PhaseRuntime.notifyRestored(s.player.server, s.owner, s.context.bank);
            return true;
        };
        menu.line(page, "myth", module.getItem(), tr("myth", strengthPercent(level, sigils(module)), count, sockets))
                .hint(level >= 4 ? tr("max_strength") : manage ? cost : tr("strength_station")).state(1)
                .button("upgrade", upgrade).add();
        if (forge) {
            sigilRows(s, menu, module, manage);
            return;
        }
        var context = tooltip(s);
        for (int i = 0; i < SLOTS; i++) {
            String key = "gem/" + i;
            if (!config.containsKey(key)) continue;
            String id = config.get(key);
            var instance = gem(form, id, i);
            var name = instance == null ? gemLabel(id) : instance.gemStack().getHoverName();
            var label = Component.literal((i + 1) + " · ").append(name);
            if (instance == null) label.append(" · ").append(tr("paused"));
            menu.line(page, "sockets", Apoth.Items.GEM.value(), label).optionKey(id)
                    .hint(instance == null ? Component.empty() : instance.getSocketBonusTooltip(context))
                    .state(instance == null ? 0 : 1).button("remove", r -> edit(s, setup, key, null)).add();
        }

        // Group gems in storage by gem type, then expand purities for the selected type.
        var byType = new LinkedHashMap<ResourceLocation, List<ItemStack>>();
        for (var original : stock) {
            if (!isGem(original)) continue;
            var typeId = UnsocketedGem.of(original).gem().getId();
            byType.computeIfAbsent(typeId, k -> new ArrayList<>()).add(original);
        }
        int free = 0;
        while (free < sockets && config.containsKey("gem/" + free)) free++;
        boolean full = free == sockets;
        menu.line(page, "gems", Items.HOPPER, tr("gem_filter"))
                .check(s.filterCompatibleGems)
                .click(r -> { s.filterCompatibleGems = !s.filterCompatibleGems; return true; }).add();
        for (var groupEntry : byType.entrySet()) {
            var typeId = groupEntry.getKey();
            var stacks = groupEntry.getValue();
            boolean anyCompatible = stacks.stream().anyMatch(st -> gem(form, gemId(st), 0) != null);
            if (s.filterCompatibleGems && !anyCompatible) continue;
            var distinctPurities = new LinkedHashMap<String, ItemStack>();
            stacks.stream()
                    .sorted(Comparator.comparingInt((ItemStack st) -> UnsocketedGem.of(st).purity().ordinal()).reversed())
                    .forEach(st -> distinctPurities.putIfAbsent(gemId(st), st));
            String typeKey = typeId.toString();
            boolean expanded = typeKey.equals(s.expandedGemType) || distinctPurities.size() == 1;
            if (distinctPurities.size() > 1) {
                var representative = distinctPurities.values().iterator().next();
                var groupName = Component.translatable(representative.getDescriptionId());
                var title = Component.literal(expanded ? "▾ " : "▸ ")
                        .append(groupName).append(" ×" + stacks.stream().mapToInt(ItemStack::getCount).sum())
                        .append(" (" + distinctPurities.size() + ")");
                if (!anyCompatible) title.append(" · ").append(tr("unsupported"));
                menu.line(page, "gems", representative.getItem(), title).optionKey(gemId(representative))
                        .hint(tr("gem_group_hint"))
                        .state(anyCompatible ? (expanded ? 1 : 0) : -1)
                        .click(r -> {
                            s.expandedGemType = expanded ? "" : typeKey;
                            return true;
                        }).add();
            }
            if (!expanded) continue;
            for (var purityEntry : distinctPurities.entrySet()) {
                String id = purityEntry.getKey();
                var original = purityEntry.getValue();
                int total = stacks.stream().filter(g -> gemId(g).equals(id)).mapToInt(ItemStack::getCount).sum();
                var instance = knownGem(id, 0) ? gem(form, id, 0) : null;
                if (s.filterCompatibleGems && instance == null) continue;
                // The button's position is the socket to replace; 0 takes the first free one.
                Predicate<Request> add = instance == null || sockets == 0 ? null : r -> {
                    int slot = 0;
                    while (slot < sockets && config.containsKey("gem/" + slot)) slot++;
                    if (r.position() > 0 || slot == sockets) {
                        if (r.position() < 1 || r.position() > sockets) {
                            s.status = tr("gem_replace", sockets);
                            return false;
                        }
                        slot = r.position() - 1;
                        if (config.containsKey("gem/" + slot)
                                && !s.confirm("replace" + id + slot, tr("replace_confirm", slot + 1))) return false;
                    }
                    return edit(s, setup, "gem/" + slot, id);
                };
                var prefix = distinctPurities.size() > 1 ? "  " : "";
                var title = Component.literal(prefix).append(original.getHoverName()).append(" ×" + total);
                if (instance == null) title.append(" · ").append(knownGem(id, 0) ? tr("paused") : tr("unsupported"));
                var line = menu.line(page, "gems", original.getItem(), title).optionKey(id)
                        .hint(instance == null ? Component.empty() : instance.getSocketBonusTooltip(context))
                        .state(instance == null ? -1 : 0);
                if (add != null && !full) line.button("socket_gem", add);
                if (add != null && full) for (int n = 1; n <= sockets; n++) line.menu("slot", n, add);
                line.add();
            }
        }
    }

    private static void sigilRows(PhaseSession session, PhaseRows menu, ItemStack module, boolean manage) {
        int stage = sigils(module);
        for (int index = 0; index < 2; index++) {
            var item = index == 0 ? Apoth.Items.SIGIL_OF_SUPREMACY.value() : Apoth.Items.SIGIL_OF_MALICE.value();
            var description = tr(index == 0 ? "supremacy" : "malice");
            boolean unlocked = stage > index;
            boolean available = manage && stage == index && module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) == 4;
            var title = description.copy();
            if (unlocked) title.append(" · ").append(tr("sigil_unlocked"));
            var hint = tr(index == 0 ? "supremacy_hint" : "malice_hint");
            menu.line(Page.FORGE, "myth", item, title).hint(hint).state(unlocked ? 1 : 0)
                    .button("unlock_sigil", !available ? null : request -> {
                        var bank = session.context.bank;
                        if (!session.manages() || !bank.originals.contains(module) || sigils(module) != stage
                                || module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) != 4) return false;
                        int slot = session.player.getInventory().findSlotMatchingItem(item.getDefaultInstance());
                        if (slot < 0) {
                            session.status = tr("sigil_missing", item.getDescription());
                            return false;
                        }
                        if (!session.confirm("sigil:" + stage, tr("sigil_confirm", item.getDescription(), description).copy()
                                .append("\n").append(hint))) return false;
                        session.player.getInventory().removeItem(slot, 1);
                        module.set(ModDataComponents.MYTHIC_SIGILS, stage + 1);
                        bank.revision++;
                        for (var member : session.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                        PhaseRuntime.notifyRestored(session.player.server, session.owner, bank);
                        return true;
                    }).add();
        }
    }

    private static void affixRows(PhaseSession s, PhaseRows menu, ItemStack module, Gear gear, Setup setup, int level) {
        var config = setup.options();
        var form = formFor(gear, setup.tool());
        int stage = sigils(module);
        int maximum = maximumRank(level, stage);
        int normalRank = level + 1;
        var limits = limits(form);
        int capacity = limits.values().stream().mapToInt(Integer::intValue).sum();
        var enabled = config.entrySet().stream().filter(entry -> entry.getKey().startsWith("affix/"))
                .map(entry -> affix(form, entry.getKey(), selectedRank(entry.getValue(), maximum)))
                .filter(java.util.Objects::nonNull).toList();
        boolean charged = stage == 2 && enabled.stream().anyMatch(instance -> instance.level() == Affix.MAX_LEVEL);
        int used = enabled.size() + (charged ? 1 : 0);
        if (!s.wheel) {
            var rules = tr("affix_level_hint", normalRank).copy();
            if (stage >= 1) rules.append("\n").append(tr("supremacy_effect"));
            if (stage == 2) rules.append("\n").append(tr("malice_effect"));
            menu.line(Page.MYTHIC, "affix", module.getItem(), tr("affix_slots", used, capacity, charged ? 1 : 0))
                    .hint(rules).add();
        }
        var context = tooltip(s);
        for (var id : AffixRegistry.INSTANCE.getKeys().stream().sorted().toList()) {
            String key = "affix/" + id;
            boolean on = config.containsKey(key);
            int rank = on ? selectedRank(config.get(key), maximum) : maximum;
            var instance = affix(form, key, rank);
            if (instance == null) continue;
            var type = instance.getAffix().definition().type();
            int limit = limits.getOrDefault(type, 0);
            if (limit == 0) continue;
            var selected = enabled.stream()
                    .filter(af -> af.getAffix().definition().type() == type).sorted(Comparator.comparing(af -> af.affix().getId())).toList();
            var title = tr(type.getSerializedName()).copy().append(" " + selected.size() + "/" + limit + " · ")
                    .append(instance.getName(true));
            if (on) title.append(" · ").append(rank == MALICE_RANK ? tr("malice") : rank == SUPREME_RANK ? tr("supremacy")
                    : tr("affix_rank", rank, normalRank));
            var member = new PhaseActions.Switch(gear, key, title, on);
            var hint = Component.empty().append(instance.getAugmentingText(context));
            Predicate<Request> choose = r -> {
                        String input = r.input().strip();
                        boolean explicitRank = input.matches("[1-5]");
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
                        if (on && input.isEmpty()) return edit(s, setup, key, null);
                        if (on && explicitRank) return edit(s, setup, key, "rank:" + input);
                        if (on && input.equalsIgnoreCase("max")) return edit(s, setup, key, "max");
                        if (on) {
                            s.status = tr("affix_rank_hint", maximum);
                            return false;
                        }
                        var next = new LinkedHashMap<>(config);
                        var conflicts = new ArrayList<AffixInstance>();
                        for (var oldKey : config.keySet()) {
                            if (!oldKey.startsWith("affix/")) continue;
                            var other = affix(form, oldKey, selectedRank(config.get(oldKey), maximum));
                            if (other != null && (!other.getAffix().isCompatibleWith(instance.getAffix())
                                    || !instance.getAffix().isCompatibleWith(other.getAffix()))) {
                                next.remove(oldKey);
                                conflicts.add(other);
                            }
                        }
                        if (selected.size() >= limit && selected.stream().noneMatch(conflicts::contains)) {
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
                        next.put(key, explicitRank ? "rank:" + input : "max");
                        return save(s, setup, next);
                    };
            boolean crowded = !on && limit > 1 && selected.size() >= limit;
            if (crowded) {
                hint.append("\n").append(tr("replace_affix").copy().withColor(0xA8E2FF));
                for (int n = 0; n < selected.size(); n++)
                    hint.append("\n" + (n + 1) + " · ").append(selected.get(n).getName(true));
            }
            var line = menu.line(Page.MYTHIC, "affix", module.getItem(), title).hint(hint)
                    .click(r -> choose.test(with(r, "")));
            for (int n = 1; n <= normalRank; n++) {
                String value = Integer.toString(n);
                line.menu("rank", n, r -> choose.test(with(r, value)));
            }
            line.menu("rank_max", 0, r -> choose.test(with(r, "max")));
            if (on && stage == 2 && !instance.isLevelIndependent()) {
                boolean active = MALICE.equals(config.get(key));
                line.menu(active ? "malice_off" : "malice_on", 0, request -> {
                    if (!active && !charged && used >= capacity) {
                        s.status = tr("malice_full");
                        return false;
                    }
                    var next = new LinkedHashMap<>(config);
                    next.replaceAll((option, value) -> option.startsWith("affix/") && MALICE.equals(value) ? "max" : value);
                    if (!active) next.put(key, MALICE);
                    return save(s, setup, next);
                });
            }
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

    private static boolean edit(PhaseSession s, Setup setup, String key, String value) {
        var next = new LinkedHashMap<>(setup.options());
        if (value == null) next.remove(key);
        else next.put(key, value);
        return save(s, setup, next);
    }

    private static boolean save(PhaseSession s, Setup setup, Map<String, String> options) {
        return s.context.usable(s.gear) && s.context.edit(Map.of(s.gear,
                new Setup(setup.tool(), setup.modules(), options, setup.gun())));
    }

    private static ItemStack forgeModule(PhaseSession session) {
        var originals = session.context.bank.originals;
        int index = session.forgeIndex;
        return index >= 0 && index < originals.size() && ModuleInventory.mythic(originals.get(index))
                ? originals.get(index) : ItemStack.EMPTY;
    }
}
