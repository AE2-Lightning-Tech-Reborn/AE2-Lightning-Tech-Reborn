package com.moakiee.ae2lt.tiangong;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/** Compare stock only. Offline players' equipment is not available for installation checks. */
final class PhaseImpact {
    private PhaseImpact() {}

    private record Stock(List<ItemStack> originals, Map<String, Integer> amounts, Map<String, Integer> levels) {
        static Stock of(List<ItemStack> originals) {
            var amounts = new HashMap<String, Integer>();
            for (var stack : originals) amounts.merge(PhaseResolver.id(stack), 1, Integer::sum);
            var levels = new HashMap<String, Integer>();
            for (var entry : PhaseEnchantments.books(originals).entrySet()) {
                levels.put(PhaseEnchantments.key(entry.getKey()), entry.getValue());
            }
            return new Stock(ModuleInventory.expanded(originals), amounts, levels);
        }

        int missing(Gear gear, Setup setup) {
            var tool = setup.tool();
            int count = 0;
            var item = gear == Gear.TOOL && !tool.hasUnsupportedForm() ? PhaseResolver.requirement(tool.form()) : null;
            if (item != null && originals.stream().noneMatch(s -> s.is(item))) count++;
            if (gear == Gear.TOOL && tool.a() == 0
                    && originals.stream().noneMatch(s -> s.is(ModItems.CONSTANT_MINING_MODULE.get()))) count++;
            for (var entry : setup.modules().entrySet()) {
                var key = ResourceLocation.tryParse(entry.getKey());
                var requiredItem = key == null ? null : BuiltInRegistries.ITEM.get(key);
                int available = requiredItem != null && requiredItem != Items.AIR
                        ? (int) originals.stream().filter(stack -> PhaseProjection.satisfies(stack, requiredItem)).count()
                        : amounts.getOrDefault(entry.getKey(), 0);
                count += Math.max(0, entry.getValue() - available);
            }
            for (var id : tool.enabled()) {
                if (!id.startsWith("!") && levels.getOrDefault(id, 0) < tool.minimum().getOrDefault(id, 1)) count++;
            }
            if (ModItems.MYTHIC_MODULE != null && setup.options().keySet().stream()
                    .anyMatch(k -> k.startsWith("affix/") || k.startsWith("gem/"))) {
                if (originals.stream().noneMatch(s -> s.is(ModItems.MYTHIC_MODULE.get()))) count++;
                count += MythicIntegration.missingSlots(gear, setup.tool(), setup.options(), originals);
            }
            return count;
        }
    }

    static Component preview(PhaseSession session, List<ItemStack> next) {
        return preview(session, next, false);
    }

    static Component preview(PhaseSession session, List<ItemStack> next, boolean onlyAffected) {
        var bank = session.context.bank;
        var before = Stock.of(bank.originals);
        var after = Stock.of(next);
        var text = Component.empty();
        int total = 0;
        for (var member : bank.profiles.entrySet()) {
            var id = member.getKey();
            var online = session.player.server.getPlayerList().getPlayer(id);
            var name = online == null ? id.toString().substring(0, 8) : online.getScoreboardName();
            var profile = member.getValue();
            var targets = new java.util.LinkedHashMap<Component, Map<Gear, Setup>>();
            targets.put(PhaseSession.tr("current"), profile.current);
            targets.put(PhaseSession.tr("custom"), profile.custom);
            for (var preset : profile.presets) targets.put(Component.literal(preset.name()), preset.targets());
            for (var target : targets.entrySet()) {
                for (var entry : target.getValue().entrySet()) {
                    int lost = after.missing(entry.getKey(), entry.getValue())
                            - before.missing(entry.getKey(), entry.getValue());
                    if (lost <= 0) continue;
                    if (++total <= 16) text.append("\n" + name + " · ").append(target.getKey()).append(" · ")
                            .append(entry.getKey().item().getDescription()).append(" −" + lost);
                }
            }
        }
        return total == 0 && onlyAffected ? Component.empty() : PhaseSession.tr("affected", total).copy().append(text);
    }
}
