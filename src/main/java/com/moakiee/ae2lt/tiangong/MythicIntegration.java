package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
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
import dev.shadowsoffire.apotheosis.adventure.socket.gem.cutting.GemCuttingMenu;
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
    private static final int SLOTS = 5;
    private static final String LEVEL = "mythic_level";
    private static final String SOCKET_COUNT = "mythic_socket_count";
    private static final int BASE_SOCKETS = 4;

    private MythicIntegration() {}

    static boolean accepts(ItemStack stack) {
        return ModItems.MYTHIC_MODULE != null && stack.is(ModItems.MYTHIC_MODULE.get()) || isGem(stack);
    }

    static boolean isGem(ItemStack stack) {
        return stack.is(Adventure.Items.GEM.get()) && GemInstance.unsocketed(stack).isValidUnsocketed();
    }

    private static ItemStack module(List<ItemStack> stock) {
        if (ModItems.MYTHIC_MODULE == null) return ItemStack.EMPTY;
        for (var stack : stock) if (stack.is(ModItems.MYTHIC_MODULE.get())) return stack;
        return ItemStack.EMPTY;
    }

    private static ItemStack sample(Form form) {
        if (form == Form.RAILGUN) return Items.NETHERITE_AXE.getDefaultInstance();
        return form.item().getDefaultInstance();
    }

    private static int categoryPriority(LootCategory cat) {
        int idx = LootCategory.VALUES.indexOf(cat);
        return idx < 0 ? Integer.MAX_VALUE : idx;
    }

    static Form compatibilityForm(ToolSettings tool) {
        if (tool.form() != Form.AUTO) return tool.form();
        return java.util.stream.Stream.concat(tool.mining().stream(), tool.use().stream()).distinct()
                .filter(form -> !LootCategory.forItem(sample(form)).isNone())
                .min(Comparator.comparingInt(form -> categoryPriority(LootCategory.forItem(sample(form)))))
                .orElse(Form.WRENCH);
    }

    public static LootCategory category(ToolSettings tool) {
        return category(compatibilityForm(tool));
    }

    private static LootCategory category(Form form) {
        if (form == Form.RAILGUN) return LootCategory.HEAVY_WEAPON;
        return LootCategory.forItem(sample(form));
    }

    public static LootCategory categoryForRailgun() {
        return category(Form.RAILGUN);
    }

    private static Form formFor(Gear gear, ToolSettings tool) {
        return gear == Gear.GUN ? Form.RAILGUN : compatibilityForm(tool);
    }

    private static boolean supportedRailgunAffix(String key) {
        return key.equals("affix/apotheosis:heavy_weapon/attribute/murderous")
                || key.equals("affix/apotheosis:heavy_weapon/special/executing")
                || key.equals("affix/apotheosis:telepathic");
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

    private static Map<AffixType, Integer> limits(Form form) {
        var limits = new EnumMap<AffixType, Integer>(AffixType.class);
        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        if (rarity.isBound()) {
            for (var rule : rarity.get().getRules()) {
                if (rule.type().needsValidation()) {
                    limits.merge(rule.type(), 1, Integer::sum);
                }
            }
        }
        return limits;
    }

    private static AffixInstance affix(Form form, String key, int level) {
        if (form == Form.RAILGUN && !supportedRailgunAffix(key)) return null;
        if (level < 1 || level > 5) return null;
        var id = ResourceLocation.tryParse(key.substring(6));
        if (id == null) return null;
        var holder = AffixRegistry.INSTANCE.holder(id);
        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        if (!holder.isBound() || !rarity.isBound()) return null;
        var sample = sample(form);
        if (!holder.get().canApplyTo(sample, category(form), rarity.get())) return null;
        return new AffixInstance(holder, sample, rarity, level / 5f);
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

    private static ItemStack gemStackFromId(String id) {
        if (id == null) return ItemStack.EMPTY;
        int split = id.lastIndexOf('@');
        if (split <= 0 || !id.substring(split + 1).matches("[0-9]+")) return ItemStack.EMPTY;
        var key = ResourceLocation.tryParse(id.substring(0, split));
        if (key == null) return ItemStack.EMPTY;
        var holder = GemRegistry.INSTANCE.holder(key);
        if (!holder.isBound()) return ItemStack.EMPTY;
        var rarity = rarityByOrdinal(Integer.parseInt(id.substring(split + 1)));
        if (!rarity.isBound()) return ItemStack.EMPTY;
        return GemRegistry.createGemStack(holder.get(), rarity.get());
    }

    static GemInstance gem(Form form, String id, int slot) {
        var gemStack = gemStackFromId(id);
        if (gemStack.isEmpty()) return null;
        var instance = GemInstance.socketed(category(form), gemStack);
        return instance.isValid() ? instance : null;
    }

    private static boolean knownGem(String id, int slot) {
        for (Form form : Form.values()) {
            if (gem(form, id, slot) != null) return true;
        }
        return false;
    }

    private static boolean knownAffix(String key, int level) {
        for (Form form : Form.values()) {
            if (affix(form, key, level) != null) return true;
        }
        return false;
    }

    static int socketCount(ItemStack module) {
        if (module.isEmpty() || ModItems.MYTHIC_MODULE == null || !module.is(ModItems.MYTHIC_MODULE.get())) return 0;
        int base = ModDataComponents.MYTHIC_SOCKET_BASE.getOrDefault(module, BASE_SOCKETS);
        int modifier = ModDataComponents.MYTHIC_SOCKET_MODIFIER.getOrDefault(module, 0);
        return Mth.clamp(base + modifier, 0, SLOTS);
    }

    static Component gemLabel(String id) {
        if (id == null) return Component.empty();
        var stack = gemStackFromId(id);
        return stack.isEmpty() ? Component.literal(id) : stack.getHoverName();
    }

    static Component affixLabel(Form form, String key, int rank) {
        int clamped = Mth.clamp(rank, 1, 5);
        var instance = affix(form, key, clamped);
        if (instance != null) return instance.getName(true);
        for (Form candidate : Form.values()) {
            instance = affix(candidate, key, clamped);
            if (instance != null) return instance.getName(true);
        }
        return Component.literal(key);
    }

    static Component moduleStatsLine(ItemStack module) {
        if (module.isEmpty() || ModItems.MYTHIC_MODULE == null || !module.is(ModItems.MYTHIC_MODULE.get())) return Component.empty();
        int level = ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0);
        int sockets = socketCount(module);
        int gems = (int) ModuleInventory.contents(module).stream().filter(MythicIntegration::isGem).count();
        return tr("tip.mythic_stats", (level + 1) * 20, sockets, SLOTS, gems, PhaseStorage.CAPACITY);
    }

    static Component optionSummary(Gear gear, ToolSettings tool, String key, String value) {
        if (key.equals(LEVEL) || key.equals(SOCKET_COUNT)) return null;
        Form form = formFor(gear, tool);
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
        Form form = formFor(gear, tool);
        var module = module(stock);
        if (module.isEmpty()) {
            if (ModItems.MYTHIC_MODULE != null) missing.add(ModItems.MYTHIC_MODULE.get().getDescription());
            return Map.of();
        }
        var result = new LinkedHashMap<String, String>();
        int level = ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0);
        int maximum = level + 1;
        int sockets = socketCount(module);
        var limits = limits(form);
        for (String key : requested.keySet().stream().sorted().toList()) {
            if (!key.startsWith("affix/")) continue;
            String selection = requested.get(key);
            int rank = selectedRank(selection, maximum);
            var instance = affix(form, key, rank);
            if (instance == null) {
                // A form change suspends previously chosen effects without erasing the selection.
                if (knownAffix(key, Mth.clamp(rank, 1, 5))) result.put(key, selection);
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
        selectGems(form, requested, stock, result, missing, sockets);
        if (!result.isEmpty()) {
            result.put(LEVEL, Integer.toString(level));
            result.put(SOCKET_COUNT, Integer.toString(sockets));
        }
        return result;
    }

    private static int selectedRank(String selection, int maximum) {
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
        int maximum = module.isEmpty() ? 0 : ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0) + 1;
        Form form = formFor(gear, tool);
        var missing = new ArrayList<Component>();
        for (var entry : requested.entrySet()) {
            if (!entry.getKey().startsWith("affix/")) continue;
            int rank = selectedRank(entry.getValue(), Math.max(1, maximum));
            if (rank > maximum && affix(form, entry.getKey(), rank) != null)
                missing.add(affixLabel(form, entry.getKey(), rank).copy().append(" · " + rank + "/" + maximum));
        }
        return missing;
    }

    private static void selectGems(Form form, Map<String, String> requested, List<ItemStack> stock,
                                   Map<String, String> result, List<Component> missing, int sockets) {
        if (requested.keySet().stream().noneMatch(k -> k.startsWith("gem/"))) return;
        var gems = new ArrayList<>(stock.stream().filter(MythicIntegration::isGem)
                .sorted(Comparator.comparingInt(i -> GemInstance.unsocketed(i).rarity().get().ordinal())).toList());
        var unique = new HashSet<ResourceLocation>();
        var slots = requested.keySet().stream().filter(k -> k.matches("gem/[0-4]"))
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
            int at = wanted.lastIndexOf('@');
            int wantedOrdinal = at > 0 && wanted.substring(at + 1).matches("[0-9]+")
                    ? Integer.parseInt(wanted.substring(at + 1)) : Integer.MAX_VALUE;
            for (var stack : gems) {
                var instance = GemInstance.unsocketed(stack);
                var id = instance.gem().getId();
                if (!wanted.startsWith(id + "@") || wantedOrdinal > instance.rarity().get().ordinal()
                        || gem(form, gemId(stack), index) == null) continue;
                if (instance.gem().get().isUnique() && !unique.add(id)) break;
                result.put(slot, gemId(stack));
                gems.remove(stack);
                break;
            }
            if (!result.containsKey(slot)) missing.add(gemLabel(wanted));
        }
    }

    static void publish(ItemStack stack, Gear gear, ToolSettings tool, Map<String, String> choices) {
        if (choices.isEmpty()) {
            ModDataComponents.MYTHIC_PLAN.remove(stack);
            clearProjection(stack);
            return;
        }
        ModDataComponents.MYTHIC_PLAN.remove(stack);

        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        int level = parseClamped(choices.get(LEVEL), 0, 4, 0);
        int sockets = parseClamped(choices.get(SOCKET_COUNT), 0, SLOTS, 0);
        if (!rarity.isBound()) {
            clearProjection(stack);
            return;
        }

        var affixes = new LinkedHashMap<DynamicHolder<? extends Affix>, AffixInstance>();
        Form form = gear == Gear.TOOL ? compatibilityForm(tool) : Form.RAILGUN;
        for (String key : choices.keySet()) {
            if (!key.startsWith("affix/")) continue;
            int rank = selectedRank(choices.get(key), level + 1);
            if (rank > level + 1) continue;
            var instance = affix(form, key, rank);
            if (instance != null) {
                affixes.put(instance.affix(), new AffixInstance(instance.affix(), stack, rarity, instance.level()));
            }
        }
        AffixHelper.setRarity(stack, rarity.get());
        AffixHelper.setAffixes(stack, affixes);

        SocketHelper.setSockets(stack, sockets);
        var gems = new ArrayList<GemInstance>(sockets);
        for (int i = 0; i < sockets; i++) {
            String id = choices.get("gem/" + i);
            var instance = id == null ? null : gem(form, id, i);
            if (instance == null) {
                gems.add(GemInstance.EMPTY);
                continue;
            }
            var gem = GemInstance.socketed(category(form), instance.gemStack().copy());
            gems.add(gem.isValid() ? gem : GemInstance.EMPTY);
        }
        SocketHelper.setGems(stack, new SocketedGems(gems));
    }

    static void clearProjection(ItemStack stack) {
        if (!(stack.getItem() instanceof TiangongItem)
                && !(stack.getItem() instanceof ElectromagneticRailgunItem)) return;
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

    /** Appends active shared mythic gem & affix summary lines into Tiangong / Railgun tooltips. */
    static void appendTooltipSummary(ItemStack stack, List<Component> out) {
        int sockets = SocketHelper.getSockets(stack);
        int activeGems = 0;
        var gemNames = new ArrayList<Component>();
        var socketed = SocketHelper.getGems(stack);
        for (var gem : socketed.streamValidGems().toList()) {
            activeGems++;
            gemNames.add(gem.gemStack().getHoverName());
        }
        var affixNames = new ArrayList<Component>();
        var affixes = AffixHelper.getAffixes(stack);
        float maxLevel = 0f;
        if (!affixes.isEmpty()) {
            for (var entry : affixes.entrySet().stream()
                    .sorted(Comparator.comparing(e -> e.getKey().getId().toString())).toList()) {
                var af = entry.getValue();
                if (af == null || !af.isValid()) continue;
                if (af.level() > maxLevel) maxLevel = af.level();
                affixNames.add(af.getName(true));
            }
        }
        if (activeGems > 0 || !affixNames.isEmpty()) {
            int percent = maxLevel > 0f ? Mth.clamp(Math.round(maxLevel * 100f), 20, 100) : 0;
            int displaySockets = Math.max(sockets, activeGems);
            out.add(Component.literal("  ")
                    .append(tr("tooltip.mythic_header", percent, activeGems, displaySockets, affixNames.size()))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            for (var g : gemNames) {
                out.add(Component.literal("    ").append(g).withStyle(ChatFormatting.AQUA));
            }
            for (var a : affixNames) {
                out.add(Component.literal("    ").append(a).withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
    }

    static void rows(PhaseSession s, PhaseRows menu) {
        Gear gear = s.station != null && s.gear != Gear.GUN ? Gear.TOOL : s.gear;
        if (gear != Gear.TOOL && gear != Gear.GUN) return;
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

    static void affixRowsForWheel(PhaseSession s, PhaseRows menu, Gear gear) {
        if (gear != Gear.TOOL && gear != Gear.GUN || !s.context.usable(gear)) return;
        var module = module(s.context.stock(gear));
        if (module.isEmpty()) return;
        int level = ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0);
        affixRows(s, menu, module, gear, s.context.current(gear), level);
    }

    private static void gemRows(PhaseSession s, PhaseRows menu, ItemStack module, Gear gear, Setup setup,
                                int level, boolean manage) {
        var stock = s.workbench == null ? ModuleInventory.expanded(s.station == null ? s.context.stock(gear) : s.context.bank.originals)
                : ModuleInventory.contents(module);
        var config = setup.options();
        var form = formFor(gear, setup.tool());
        int sockets = socketCount(module);
        // At a workstation these rows upgrade the module and refine gems; elsewhere they socket them.
        boolean forge = s.station != null;
        var page = forge ? Page.FORGE : Page.MODULES;
        int count = (int) config.keySet().stream().filter(k -> k.matches("gem/[0-4]"))
                .filter(k -> Integer.parseInt(k.substring(4)) < sockets).count();
        Predicate<Request> upgrade = !manage || level >= 4 ? null : r -> {
            var preview = tr("strength_preview", (level + 1) * 20, (level + 2) * 20).copy();
            for (var key : config.keySet()) {
                if (!key.startsWith("affix/")) continue;
                String selection = config.get(key);
                if (selection != null && !selection.equals("1") && !selection.equals("max")) continue;
                int rank = selectedRank(selection, level + 1);
                var current = affix(form, key, rank);
                var upgraded = affix(form, key, rank + 1);
                if (current == null || upgraded == null) continue;
                preview.append("\n").append(current.getDescription()).append(" → ")
                        .append(upgraded.getDescription());
            }
            int pearlSlot = s.player.getInventory().findSlotMatchingItem(Adventure.Items.MYTHIC_MATERIAL.get().getDefaultInstance());
            if (pearlSlot < 0) preview.append("\n").append(tr("pearl_missing"));
            if (!s.confirm("strength", preview)) return false;
            int slot = s.player.getInventory().findSlotMatchingItem(Adventure.Items.MYTHIC_MATERIAL.get().getDefaultInstance());
            if (slot < 0) {
                s.status = tr("pearl_missing");
                return false;
            }
            if (!s.context.bank.originals.contains(module)
                    || ModDataComponents.MYTHIC_LEVEL.getOrDefault(module, 0) != level) return false;
            s.player.getInventory().removeItem(slot, 1);
            ModDataComponents.MYTHIC_LEVEL.set(module, level + 1);
            s.context.bank.revision++;
            for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
            PhaseRuntime.notifyRestored(s.player.server, s.owner, s.context.bank);
            return true;
        };
        menu.line(page, "myth", module.getItem(), tr("myth", (level + 1) * 20, count, sockets))
                .hint(tr(level == 4 ? "max_strength" : manage ? "strength_hint" : "strength_station")).state(1)
                .button("upgrade", upgrade).add();
        int socketBase = ModDataComponents.MYTHIC_SOCKET_BASE.getOrDefault(module, BASE_SOCKETS);
        int socketModifier = ModDataComponents.MYTHIC_SOCKET_MODIFIER.getOrDefault(module, 0);
        Predicate<Request> socketUpgrade = !manage || sockets >= SLOTS ? null : r -> {
            int sigil = s.player.getInventory().findSlotMatchingItem(
                    Adventure.Items.SIGIL_OF_SOCKETING.get().getDefaultInstance());
            if (sigil < 0) {
                s.status = tr("socket_sigil_missing");
                return false;
            }
            var preview = tr("socket_preview", sockets, sockets + 1);
            if (!s.confirm("socket" + sockets, preview)) return false;
            if (!s.context.bank.originals.contains(module) || socketCount(module) != sockets
                    || ModDataComponents.MYTHIC_SOCKET_BASE.getOrDefault(module, BASE_SOCKETS) != socketBase
                    || ModDataComponents.MYTHIC_SOCKET_MODIFIER.getOrDefault(module, 0) != socketModifier
                    || ModDataComponents.MYTHIC_SOCKET_MODIFIER.getOrDefault(module, 0) >= 1) return false;
            s.player.getInventory().removeItem(sigil, 1);
            ModDataComponents.MYTHIC_SOCKET_MODIFIER.set(module, socketModifier + 1);
            s.context.bank.revision++;
            for (var member : s.player.server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
            PhaseRuntime.notifyRestored(s.player.server, s.owner, s.context.bank);
            return true;
        };
        menu.line(page, "myth", Adventure.Items.SIGIL_OF_SOCKETING.get(), tr("socket_count", sockets, SLOTS))
                .hint(tr(sockets >= SLOTS ? "max_sockets" : forge ? "socket_upgrade_hint" : "strength_station"))
                .state(sockets == SLOTS ? 1 : 0)
                .button("socket", socketUpgrade).add();
        for (int i = 0; i < SLOTS; i++) {
            String key = "gem/" + i;
            if (forge || !config.containsKey(key)) continue;
            String id = config.get(key);
            var instance = gem(form, id, i);
            var name = stock.stream().filter(MythicIntegration::isGem).filter(g -> gemId(g).equals(id))
                    .findFirst().map(ItemStack::getHoverName).orElse(Component.literal(id));
            var label = Component.literal((i + 1) + " · ").append(name);
            boolean locked = i >= sockets;
            if (locked) label.append(" · ").append(tr("socket_locked"));
            else if (instance == null) label.append(" · ").append(tr("paused"));
            menu.line(Page.MODULES, "sockets", Adventure.Items.GEM.get(), label).hint(tr("gem_remove"))
                    .state(locked || instance == null ? 0 : 1).button("remove", r -> edit(s, setup, key, null)).add();
        }

        // Group gems in storage by gem type, then expand rarities for the selected type.
        var byType = new LinkedHashMap<ResourceLocation, List<ItemStack>>();
        for (var original : stock) {
            if (!isGem(original)) continue;
            var typeId = GemInstance.unsocketed(original).gem().getId();
            byType.computeIfAbsent(typeId, k -> new ArrayList<>()).add(original);
        }
        int free = 0;
        while (free < sockets && config.containsKey("gem/" + free)) free++;
        boolean full = free == sockets;
        menu.line(page, "gems", Items.HOPPER, tr("gem_filter")).hint(tr("gem_filter_hint"))
                .check(s.filterCompatibleGems)
                .click(r -> { s.filterCompatibleGems = !s.filterCompatibleGems; return true; }).add();
        for (var groupEntry : byType.entrySet()) {
            var typeId = groupEntry.getKey();
            var stacks = groupEntry.getValue();
            boolean anyCompatible = stacks.stream().anyMatch(st -> gem(form, gemId(st), 0) != null);
            if (s.filterCompatibleGems && !anyCompatible) continue;
            var distinctRarities = new LinkedHashMap<String, ItemStack>();
            stacks.stream()
                    .sorted(Comparator.comparingInt((ItemStack st) -> GemInstance.unsocketed(st).rarity().get().ordinal()).reversed())
                    .forEach(st -> distinctRarities.putIfAbsent(gemId(st), st));
            String typeKey = typeId.toString();
            boolean expanded = typeKey.equals(s.expandedGemType) || distinctRarities.size() == 1;
            if (distinctRarities.size() > 1) {
                var representative = distinctRarities.values().iterator().next();
                var groupName = Component.translatable(representative.getDescriptionId());
                var title = Component.literal(expanded ? "▾ " : "▸ ")
                        .append(groupName).append(" ×" + stacks.size())
                        .append(" (" + distinctRarities.size() + ")");
                if (!anyCompatible) title.append(" · ").append(tr("unsupported"));
                menu.line(page, "gems", representative.getItem(), title).hint(tr("gem_group_hint"))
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
                int total = (int) stacks.stream().filter(g -> gemId(g).equals(id)).count();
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
                var prefix = distinctRarities.size() > 1 ? "  " : "";
                var title = Component.literal(prefix).append(original.getHoverName()).append(" ×" + total);
                if (instance == null) title.append(" · ").append(knownGem(id, 0) ? tr("paused") : tr("unsupported"));
                Predicate<Request> improve = !manage || total < 2 ? null : r -> improve(s, original);
                var hint = tr(forge ? "gem_forge_hint" : "gem_hint").copy();
                if (instance != null) hint.append("\n").append(instance.getSocketBonusTooltip());
                var line = menu.line(page, "gems", original.getItem(), title).hint(hint)
                        .state(instance == null ? -1 : 0);
                if (!forge && add != null && !full) line.button("socket_gem", add);
                if (!forge && add != null && full) for (int n = 1; n <= sockets; n++) line.menu("slot", n, add);
                line.button("improve", improve).add();
            }
        }
    }

    private static void affixRows(PhaseSession s, PhaseRows menu, ItemStack module, Gear gear, Setup setup, int level) {
        var config = setup.options();
        var form = formFor(gear, setup.tool());
        int maximum = level + 1;
        var limits = limits(form);
        for (var id : AffixRegistry.INSTANCE.getKeys().stream().sorted().toList()) {
            String key = "affix/" + id;
            boolean on = config.containsKey(key);
            int rank = on ? selectedRank(config.get(key), maximum) : maximum;
            var instance = affix(form, key, Mth.clamp(rank, 1, 5));
            if (instance == null) continue;
            var type = instance.affix().get().getType();
            int limit = limits.getOrDefault(type, 0);
            if (limit == 0) continue;
            var selected = config.keySet().stream().filter(k -> k.startsWith("affix/"))
                    .map(k -> affix(form, k, selectedRank(config.get(k), maximum))).filter(java.util.Objects::nonNull)
                    .filter(af -> af.affix().get().getType() == type)
                    .sorted(Comparator.comparing(af -> af.affix().getId())).toList();
            var title = tr(affixTypeKey(type)).copy().append(" " + selected.size() + "/" + limit + " · ")
                    .append(instance.getName(true));
            if (on) title.append(" · ").append(tr("affix_rank", rank, maximum));
            var member = new PhaseActions.Switch(gear, key, title, on);
            var hint = instance.getDescription().copy().append("\n")
                    .append(tr("affix_level_hint", maximum));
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
                next.put(key, explicitRank ? "rank:" + input : "max");
                return save(s, setup, next);
            };
            boolean crowded = !on && limit > 1 && selected.size() >= limit;
            if (crowded) for (int n = 0; n < selected.size(); n++)
                hint.append("\n" + (n + 1) + " · ").append(selected.get(n).getName(true));
            var line = menu.line(Page.MODULES, "affix", module.getItem(), title).hint(hint)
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

    static boolean improve(PhaseSession s, ItemStack first) {
        var originals = s.context.bank.originals;
        var module = s.workbench == null ? module(originals) : forgeModule(s);
        if (module.isEmpty() || !s.manages()) return false;
        boolean nested = !originals.contains(first);
        var stock = nested ? ModuleInventory.slots(module) : originals;
        if (nested) {
            var firstCopy = first;
            first = stock.stream().filter(item -> ItemStack.matches(item, firstCopy)).findFirst().orElse(ItemStack.EMPTY);
            if (first.isEmpty()) return false;
        }
        var gem = GemInstance.unsocketed(first);
        var selected = first;
        var other = stock.stream().filter(item -> item != selected && isGem(item) && gemId(item).equals(gemId(selected))).findFirst();
        if (other.isEmpty() || gem.isMaxRarity()) return false;
        var player = s.player;
        var materials = player.getInventory().items;
        for (int recipeIdx = 0; recipeIdx < GemCuttingMenu.RECIPES.size(); recipeIdx++) {
            var recipe = GemCuttingMenu.RECIPES.get(recipeIdx);
            for (var left : materials) {
                if (left.isEmpty() || !left.is(Adventure.Items.GEM_DUST.get())) continue;
                for (var right : materials) {
                    if (right == left || right.isEmpty() || !RarityRegistry.isMaterial(right.getItem())) continue;
                    var gemCopy = first.copy();
                    var leftCopy = left.copy();
                    var botCopy = other.get().copy();
                    var rightCopy = right.copy();
                    if (!recipe.matches(gemCopy, leftCopy, botCopy, rightCopy)) continue;
                    var output = recipe.getResult(gemCopy, leftCopy, botCopy, rightCopy);
                    if (!isGem(output) || output.getCount() != 1) return false;
                    recipe.decrementInputs(gemCopy, leftCopy, botCopy, rightCopy);
                    int a = left.getCount() - leftCopy.getCount();
                    int b = right.getCount() - rightCopy.getCount();
                    String key = "upgrade" + gemId(first) + recipeIdx + PhaseResolver.id(left) + a + PhaseResolver.id(right) + b;
                    var next = new ArrayList<>(stock);
                    next.set(next.indexOf(first), output);
                    if (nested) next.set(next.indexOf(other.get()), ItemStack.EMPTY);
                    else next.remove(other.get());
                    var message = tr("gem_upgrade", output.getHoverName(), left.getHoverName(), a, right.getHoverName(), b).copy();
                    var preview = next;
                    if (nested) {
                        var replacement = module.copy();
                        ModuleInventory.setContents(replacement, next);
                        preview = new ArrayList<>(originals);
                        preview.set(preview.indexOf(module), replacement);
                    }
                    if (!s.localForge()) message.append(" · ").append(PhaseImpact.preview(s, preview));
                    if (!s.confirm(key, message)) return false;
                    left.shrink(a);
                    right.shrink(b);
                    if (nested) ModuleInventory.setContents(module, next);
                    else {
                        stock.set(stock.indexOf(first), output);
                        stock.remove(other.get());
                    }
                    s.context.bank.revision++;
                    PhaseRuntime.recordDegradedAfterChange(player.getServer(), s.owner, s.context.bank);
                    for (var member : player.getServer().getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
                    PhaseRuntime.notifyRestored(player.getServer(), s.owner, s.context.bank);
                    return true;
                }
            }
        }
        s.status = tr("ingredients");
        return false;
    }
}
