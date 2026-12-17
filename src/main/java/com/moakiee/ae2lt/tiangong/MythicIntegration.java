package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.ItemStackHandler;

import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.Affix;
import dev.shadowsoffire.apotheosis.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.affix.AffixType;
import dev.shadowsoffire.apotheosis.affix.AttributeAffix;
import dev.shadowsoffire.apotheosis.affix.effect.CleavingAffix;
import dev.shadowsoffire.apotheosis.affix.effect.EnchantmentAffix;
import dev.shadowsoffire.apotheosis.affix.effect.EnlightenedAffix;
import dev.shadowsoffire.apotheosis.affix.effect.ExecutingAffix;
import dev.shadowsoffire.apotheosis.affix.effect.MobEffectAffix;
import dev.shadowsoffire.apotheosis.affix.effect.MultiAttrAffix;
import dev.shadowsoffire.apotheosis.affix.effect.StoneformingAffix;
import dev.shadowsoffire.apotheosis.affix.effect.ThunderstruckAffix;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.loot.LootRule;
import dev.shadowsoffire.apotheosis.loot.RarityRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.GemInstance;
import dev.shadowsoffire.apotheosis.socket.gem.GemRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.Purity;
import dev.shadowsoffire.apotheosis.socket.gem.UnsocketedGem;
import dev.shadowsoffire.apotheosis.socket.gem.bonus.AttributeBonus;
import dev.shadowsoffire.apotheosis.socket.gem.bonus.EnchantmentBonus;
import dev.shadowsoffire.apotheosis.socket.gem.bonus.MobEffectBonus;
import dev.shadowsoffire.apotheosis.socket.gem.bonus.MultiAttrBonus;
import dev.shadowsoffire.apotheosis.socket.gem.bonus.special.AllStatsBonus;
import dev.shadowsoffire.apotheosis.socket.gem.bonus.special.LeechBlockBonus;
import dev.shadowsoffire.apotheosis.socket.gem.cutting.GemCuttingRecipe;
import dev.shadowsoffire.apotheosis.socket.gem.cutting.PurityUpgradeRecipe;
import dev.shadowsoffire.apothic_attributes.modifiers.StackAttributeModifiersEvent;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/** Optional bridge. Project only public gameplay callbacks, never socket contents or salvageable affixes. */
public final class MythicIntegration {
    private static final ResourceLocation MYTHIC = ResourceLocation.fromNamespaceAndPath("apotheosis", "mythic");
    private static final int SLOTS = 5;
    private static final String LEVEL = "mythic_level";
    private static final Set<Class<?>> AFFIXES = Set.of(AttributeAffix.class, MultiAttrAffix.class, EnchantmentAffix.class,
            EnlightenedAffix.class, StoneformingAffix.class, CleavingAffix.class, ExecutingAffix.class,
            MobEffectAffix.class, ThunderstruckAffix.class);
    private static final Set<Class<?>> BONUSES = Set.of(AttributeBonus.class, MultiAttrBonus.class, AllStatsBonus.class,
            EnchantmentBonus.class, LeechBlockBonus.class, MobEffectBonus.class);

    private MythicIntegration() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(MythicIntegration::enchant);
        NeoForge.EVENT_BUS.addListener(MythicIntegration::attributes);
        NeoForge.EVENT_BUS.addListener(MythicIntegration::broken);
    }

    static boolean accepts(ItemStack stack) {
        return stack.is(ModItems.MYTHIC_MODULE) || isGem(stack);
    }

    static boolean isGem(ItemStack stack) {
        return stack.is(Apoth.Items.GEM.value()) && UnsocketedGem.of(stack).isValid();
    }

    private static ItemStack module(List<ItemStack> stock) {
        for (var stack : stock) if (stack.is(ModItems.MYTHIC_MODULE)) return stack;
        return ItemStack.EMPTY;
    }

    private static ItemStack sample(Form form) {
        return form.item().getDefaultInstance();
    }

    private static Map<AffixType, Integer> limits(Form form) {
        var limits = new EnumMap<AffixType, Integer>(AffixType.class);
        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        if (rarity.isBound()) {
            for (var rule : rarity.get().getRules(LootCategory.forItem(sample(form)))) {
                if (rule instanceof LootRule.AffixLootRule affix) limits.merge(affix.type(), 1, Integer::sum);
            }
        }
        return limits;
    }

    private static AffixInstance affix(Form form, String key, int level) {
        var id = ResourceLocation.tryParse(key.substring(6));
        if (id == null) return null;
        var holder = AffixRegistry.INSTANCE.holder(id);
        var rarity = RarityRegistry.INSTANCE.holder(MYTHIC);
        if (!holder.isBound() || !rarity.isBound() || !AFFIXES.contains(holder.get().getClass())) return null;
        var sample = sample(form);
        if (!holder.get().canApplyTo(sample, LootCategory.forItem(sample), rarity.get())) return null;
        return new AffixInstance(holder, (level + 1) * Affix.STANDARD_MAX_LEVEL / 5f, rarity, sample);
    }

    static String gemId(ItemStack stack) {
        var gem = UnsocketedGem.of(stack);
        return gem.gem().getId() + "@" + gem.purity().ordinal();
    }

    private static GemInstance gem(Form form, String id, int slot) {
        int split = id.lastIndexOf('@');
        if (split <= 0 || !id.substring(split + 1).matches("[0-5]")) return null;
        var key = ResourceLocation.tryParse(id.substring(0, split));
        if (key == null) return null;
        var holder = GemRegistry.INSTANCE.holder(key);
        if (!holder.isBound()) return null;
        var purity = Purity.values()[Integer.parseInt(id.substring(split + 1))];
        var instance = GemInstance.socketed(sample(form), holder.get().toStack(purity), slot);
        return instance.isValid() && instance.getBonus().filter(b -> BONUSES.contains(b.getClass())).isPresent()
                ? instance : null;
    }

    static Map<String, String> resolve(Form form, Map<String, String> requested, List<ItemStack> stock,
                                       List<Component> missing) {
        var module = module(stock);
        if (module.isEmpty()) {
            missing.add(ModItems.MYTHIC_MODULE.get().getDescription());
            return Map.of();
        }
        var result = new LinkedHashMap<String, String>();
        int level = module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0);
        var limits = limits(form);
        List<Affix> active = new ArrayList<>();
        for (String key : requested.keySet().stream().sorted().toList()) {
            if (!key.startsWith("affix/")) continue;
            var instance = affix(form, key, level);
            if (instance == null) {
                // A form change suspends previously chosen effects without erasing the selection.
                boolean known = ToolSettings.MINING.stream().anyMatch(other -> affix(other, key, level) != null);
                if (known) result.put(key, "1");
                else missing.add(Component.literal(key));
                continue;
            }
            var af = instance.getAffix();
            var type = af.definition().type();
            if (limits.getOrDefault(type, 0) == 0 || active.stream().anyMatch(other ->
                    !af.isCompatibleWith(other) || !other.isCompatibleWith(af))) {
                missing.add(Component.literal(key));
                continue;
            }
            limits.merge(type, -1, Integer::sum);
            active.add(af);
            result.put(key, "1");
        }
        selectGems(requested, stock, result, missing);
        if (!result.isEmpty()) result.put(LEVEL, Integer.toString(level));
        return result;
    }

    static int missingSlots(Map<String, String> requested, List<ItemStack> stock) {
        var missing = new ArrayList<Component>();
        selectGems(requested, stock, new LinkedHashMap<>(), missing);
        return missing.size();
    }

    static List<String> missingGems(Map<String, String> requested, List<ItemStack> stock) {
        var missing = new ArrayList<Component>();
        selectGems(requested, stock, new LinkedHashMap<>(), missing);
        var counts = new LinkedHashMap<String, Integer>();
        for (var name : missing) counts.merge(name.getString(), 1, Integer::sum);
        return counts.entrySet().stream().map(e -> e.getKey() + " ×" + e.getValue()).toList();
    }

    private static void selectGems(Map<String, String> requested, List<ItemStack> stock,
                                   Map<String, String> result, List<Component> missing) {
        if (requested.keySet().stream().noneMatch(k -> k.startsWith("gem/"))) return;
        var gems = new ArrayList<>(stock.stream().filter(MythicIntegration::isGem)
                .sorted(Comparator.comparingInt(i -> UnsocketedGem.of(i).purity().ordinal())).toList());
        var unique = new HashSet<ResourceLocation>();
        var slots = requested.keySet().stream().filter(k -> k.matches("gem/[0-4]"))
                .sorted(Comparator.comparing(requested::get).reversed()).toList();
        for (var slot : slots) {
            String wanted = requested.get(slot);
            for (var stack : gems) {
                var instance = UnsocketedGem.of(stack);
                var id = instance.gem().getId();
                if (!wanted.startsWith(id + "@") || !wanted.matches(".+@[0-5]")
                        || wanted.charAt(wanted.length() - 1) - '0' > instance.purity().ordinal()) continue;
                if (instance.gem().get().isUnique() && !unique.add(id)) break;
                result.put(slot, gemId(stack));
                gems.remove(stack);
                break;
            }
            if (!result.containsKey(slot)) missing.add(Component.literal(wanted));
        }
    }

    static void publish(ItemStack stack, Map<String, String> choices) {
        if (choices.isEmpty()) {
            stack.remove(ModDataComponents.MYTHIC_PLAN);
            return;
        }
        CompoundTag data = new CompoundTag();
        choices.forEach(data::putString);
        stack.set(ModDataComponents.MYTHIC_PLAN, CustomData.of(data));
    }

    private static void effects(ItemStack stack, Consumer<GemInstance> gems, Consumer<AffixInstance> affixes) {
        if (!(stack.getItem() instanceof TiangongItem)) return;
        var choices = stack.get(ModDataComponents.MYTHIC_PLAN);
        if (choices == null) return;
        var tag = choices.copyTag();
        var form = Form.of(stack);
        int level = Math.clamp(tag.getString(LEVEL).isEmpty() ? 0 : tag.getString(LEVEL).charAt(0) - '0', 0, 4);
        for (String key : tag.getAllKeys()) {
            if (key.startsWith("affix/")) {
                var af = affix(form, key, level);
                if (af != null) affixes.accept(af);
            } else if (key.matches("gem/[0-4]")) {
                var gem = gem(form, tag.getString(key), key.charAt(4) - '0');
                if (gem != null) gems.accept(gem);
            }
        }
    }

    private static void enchant(GetEnchantmentLevelEvent event) {
        effects(event.getStack(), g -> g.getEnchantmentLevels(event), a -> a.getEnchantmentLevels(event));
    }

    private static void attributes(StackAttributeModifiersEvent event) {
        effects(event.getItemStack(), g -> g.addModifiers(event), a -> a.addModifiers(event));
    }

    private static void broken(BlockEvent.BreakEvent event) {
        var player = event.getPlayer();
        effects(player.getMainHandItem(), g -> g.onBlockBreak(player, event.getLevel(), event.getPos(), event.getState()),
                a -> a.onBlockBreak(player, event.getLevel(), event.getPos(), event.getState()));
    }

    static void attack(ItemStack stack, LivingEntity attacker, LivingEntity target) {
        if (attacker.level().isClientSide()) return;
        effects(stack, g -> g.doPostAttack(attacker, target), a -> a.doPostAttack(attacker, target));
    }

    private static AttributeTooltipContext tooltip(PhaseSession session) {
        var player = session.player;
        return AttributeTooltipContext.of(player, Item.TooltipContext.of(player.level()), TooltipFlag.NORMAL);
    }

    static InteractionResult use(UseOnContext context) {
        var instances = new ArrayList<AffixInstance>();
        effects(context.getItemInHand(), g -> {}, instances::add);
        for (var instance : instances) {
            var result = instance.onItemUse(context);
            if (result != InteractionResult.PASS) return result;
        }
        return InteractionResult.PASS;
    }

    static void rows(PhaseSession s, List<Row> rows, PhaseRows menu) {
        var stock = s.context.bank.originals;
        var module = module(stock);
        if (module.isEmpty()) return;
        int level = module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0);
        var setup = s.context.profile.get(Gear.TOOL);
        boolean manage = s.station != null && s.player.getUUID().equals(s.owner);
        if (!s.wheel && s.gear == Gear.TOOL) gemRows(s, rows, module, setup, level, manage);
        if (!s.context.linked(Gear.TOOL)) return;
        affixRows(s, menu, module, setup, level);
    }

    private static void gemRows(PhaseSession s, List<Row> rows, ItemStack module, Setup setup, int level, boolean manage) {
        var stock = s.context.bank.originals;
        var config = setup.options();
        var form = setup.tool().form();
        int count = (int) config.keySet().stream().filter(k -> k.startsWith("gem/")).count();
        int upgrade = !manage || level >= 4 ? -1 : s.action(r -> {
            var preview = tr("strength_preview", (level + 1) * 20, (level + 2) * 20).copy();
            for (var key : config.keySet()) {
                if (!key.startsWith("affix/")) continue;
                var current = affix(form, key, level);
                var upgraded = affix(form, key, level + 1);
                if (current == null || upgraded == null) continue;
                preview.append("\n").append(current.getDescription(tooltip(s))).append(" → ")
                        .append(upgraded.getDescription(tooltip(s)));
            }
            if (!s.confirm("strength", preview)) return false;
            int slot = s.player.getInventory().findSlotMatchingItem(Apoth.Items.GODFORGED_PEARL.value().getDefaultInstance());
            if (slot < 0 || module.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) != level) return false;
            s.player.getInventory().removeItem(slot, 1);
            module.set(ModDataComponents.MYTHIC_LEVEL, level + 1);
            s.context.bank.revision++;
            return true;
        });
        rows.add(new Row(Page.MODULES, module.getItem(), tr("myth", (level + 1) * 20, count),
                tr(level == 4 ? "max_strength" : "strength_hint"), 1, upgrade, -1, -1, -1));
        for (int i = 0; i < SLOTS; i++) {
            String key = "gem/" + i;
            if (!config.containsKey(key)) continue;
            String id = config.get(key);
            var instance = gem(form, id, i);
            var name = stock.stream().filter(MythicIntegration::isGem).filter(g -> gemId(g).equals(id))
                    .findFirst().map(ItemStack::getHoverName).orElse(Component.literal(id));
            var label = Component.literal((i + 1) + " · ").append(name);
            if (instance == null) label.append(" · ").append(tr("paused"));
            rows.add(new Row(Page.MODULES, Apoth.Items.GEM.value(), label, tr("gem_remove"), instance == null ? 0 : 1,
                    s.action(r -> edit(s, setup, key, null)), -1, -1, -1));
        }
        var seen = new HashSet<String>();
        for (var original : stock) {
            if (!isGem(original)) continue;
            String id = gemId(original);
            if (!seen.add(id)) continue;
            int total = (int) stock.stream().filter(MythicIntegration::isGem).filter(g -> gemId(g).equals(id)).count();
            var instance = gem(form, id, 0);
            int add = instance == null ? -1 : s.action(r -> {
                int slot = 0;
                while (slot < SLOTS && config.containsKey("gem/" + slot)) slot++;
                if (slot == SLOTS) {
                    if (!r.input().matches("[1-5]")) {
                        s.status = tr("gem_replace");
                        return false;
                    }
                    slot = Integer.parseInt(r.input()) - 1;
                    if (!s.confirm("replace" + id + slot, tr("replace_confirm", slot + 1))) return false;
                }
                return edit(s, setup, "gem/" + slot, id);
            });
            var title = original.getHoverName().copy().append(" ×" + total);
            if (instance == null) title.append(" · ").append(tr("unsupported"));
            int improve = !manage || total < 2 ? -1 : s.action(r -> improve(s, original));
            var hint = tr("gem_hint").copy();
            if (instance != null) hint.append("\n").append(instance.getSocketBonusTooltip(tooltip(s)));
            rows.add(new Row(Page.MODULES, original.getItem(), title, hint, instance == null ? -1 : 0,
                    add, improve, -1, -1));
        }
    }

    private static void affixRows(PhaseSession s, PhaseRows menu, ItemStack module, Setup setup, int level) {
        var config = setup.options();
        var form = setup.tool().form();
        var limits = limits(form);
        for (var id : AffixRegistry.INSTANCE.getKeys().stream().sorted().toList()) {
            String key = "affix/" + id;
            var instance = affix(form, key, level);
            if (instance == null) continue;
            var type = instance.getAffix().definition().type();
            int limit = limits.getOrDefault(type, 0);
            if (limit == 0) continue;
            boolean on = config.containsKey(key);
            var selected = config.keySet().stream().filter(k -> k.startsWith("affix/"))
                    .map(k -> affix(form, k, level)).filter(java.util.Objects::nonNull)
                    .filter(af -> af.getAffix().definition().type() == type).sorted(Comparator.comparing(af -> af.affix().getId())).toList();
            var title = tr(type.getSerializedName()).copy().append(" " + selected.size() + "/" + limit + " · ")
                    .append(instance.getName(true));
            var member = new PhaseActions.Switch(Gear.TOOL, key, title, on);
            menu.affix(member, module.getItem(), instance.getDescription(tooltip(s)),
                    s.action(r -> {
                        if (on) return edit(s, setup, key, null);
                        var next = new LinkedHashMap<>(config);
                        var conflicts = new ArrayList<AffixInstance>();
                        for (var oldKey : config.keySet()) {
                            if (!oldKey.startsWith("affix/")) continue;
                            var other = affix(form, oldKey, level);
                            if (other != null && (!other.getAffix().isCompatibleWith(instance.getAffix())
                                    || !instance.getAffix().isCompatibleWith(other.getAffix()))) {
                                next.remove(oldKey);
                                conflicts.add(other);
                            }
                        }
                        if (selected.size() >= limit && selected.stream().noneMatch(conflicts::contains)) {
                            int replace = 0;
                            if (limit > 1) {
                                var choices = tr("choose").copy();
                                for (int n = 0; n < selected.size(); n++)
                                    choices.append(" " + (n + 1) + " ").append(selected.get(n).getName(true));
                                if (!r.input().matches("[1-9]") || Integer.parseInt(r.input()) > selected.size()) {
                                    s.status = choices;
                                    return false;
                                }
                                replace = Integer.parseInt(r.input()) - 1;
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
                        next.put(key, "1");
                        return save(s, setup, next);
                    }));
        }
    }

    private static boolean edit(PhaseSession s, Setup setup, String key, String value) {
        var next = new LinkedHashMap<>(setup.options());
        if (value == null) next.remove(key);
        else next.put(key, value);
        return save(s, setup, next);
    }

    private static boolean save(PhaseSession s, Setup setup, Map<String, String> options) {
        return s.context.linked(Gear.TOOL) && s.context.edit(Map.of(Gear.TOOL,
                new Setup(setup.tool(), setup.modules(), options, setup.gun())));
    }

    static boolean improve(PhaseSession s, ItemStack first) {
        var stock = s.context.bank.originals;
        var gem = UnsocketedGem.of(first);
        var other = stock.stream().filter(i -> i != first && isGem(i) && gemId(i).equals(gemId(first))).findFirst();
        if (other.isEmpty() || gem.isPerfect()) return false;
        var player = s.player;
        var materials = player.getInventory().items;
        for (var holder : player.getServer().getRecipeManager().getAllRecipesFor(Apoth.RecipeTypes.GEM_CUTTING)) {
            if (!(holder.value() instanceof PurityUpgradeRecipe recipe) || recipe.purity() != gem.purity()) continue;
            for (var left : materials) {
                if (left.isEmpty() || !GemCuttingRecipe.anyMatch(left, recipe.left())) continue;
                for (var right : materials) {
                    if (right == left || right.isEmpty() || !GemCuttingRecipe.anyMatch(right, recipe.right())) continue;
                    var inv = new ItemStackHandler(4);
                    inv.setStackInSlot(0, first.copy());
                    inv.setStackInSlot(1, other.get().copy());
                    inv.setStackInSlot(2, left.copy());
                    inv.setStackInSlot(3, right.copy());
                    var input = new GemCuttingRecipe.CuttingRecipeInput(inv);
                    if (!recipe.matches(input, player.level())) continue;
                    var output = recipe.assemble(input, player.registryAccess());
                    if (!isGem(output) || output.getCount() != 1) return false;
                    recipe.decrementInputs(input, player.level());
                    int a = left.getCount() - input.getLeft().getCount(), b = right.getCount() - input.getRight().getCount();
                    String key = "upgrade" + gemId(first) + holder.id() + PhaseResolver.id(left) + a + PhaseResolver.id(right) + b;
                    var next = new ArrayList<>(stock);
                    next.set(next.indexOf(first), output);
                    next.remove(other.get());
                    var message = tr("gem_upgrade", output.getHoverName(), left.getHoverName(), a, right.getHoverName(), b);
                    if (!s.confirm(key, message.copy().append(" · ").append(PhaseImpact.preview(s, next)))) return false;
                    left.shrink(a);
                    right.shrink(b);
                    stock.set(stock.indexOf(first), output);
                    stock.remove(other.get());
                    s.context.bank.revision++;
                    return true;
                }
            }
        }
        s.status = tr("ingredients");
        return false;
    }
}
