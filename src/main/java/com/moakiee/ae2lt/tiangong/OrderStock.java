package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import appeng.api.config.Actionable;
import appeng.api.config.FuzzyMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;

import com.moakiee.ae2lt.blockentity.workbench.DeviceWorkbenchAdapters;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.OrderData.Candidate;
import com.moakiee.ae2lt.tiangong.OrderData.Source;

final class OrderStock {
    private static final Map<Item, List<Item>> SUBSTITUTES = new HashMap<>();

    static final class Supply {
        int installed, bag, network, attached;
        boolean removable;
        String issue = "";

        void add(Source source, int count) {
            switch (source) {
                case SLOT -> installed += count;
                case BAG -> bag += count;
                case ME -> network = (int) Math.min(Integer.MAX_VALUE, (long) network + count);
            }
        }

        void accessory(Candidate candidate, boolean present) {
            if (present) {
                add(candidate.source(), 1);
                if (candidate.source() != Source.SLOT) attached++;
            } else if (!candidate.issue().isEmpty()) issue = candidate.issue();
        }
    }

    final Map<Item, Supply> supplies = new LinkedHashMap<>();
    private final Map<Item, List<Candidate>> candidates = new HashMap<>();
    private final PhaseActions context;
    private final OrderDemand demand;

    OrderStock(PhaseSession session, OrderDemand demand, IGrid grid, KeyCounter keys) {
        this.context = session.context;
        this.demand = demand;
        demand.bodies.keySet().forEach(item -> supplies.put(item, new Supply()));
        demand.quantities.keySet().forEach(item -> supplies.put(item, new Supply()));
        demand.bodies.forEach((item, gear) -> {
            candidates.put(item, new ArrayList<>());
            if (session.station != null) {
                var device = session.station.getInstalledDevice();
                if (device.is(item)) accept(item, device, Source.SLOT, 1);
            }
        });
        for (var original : context.bank.originals) collect(original, Source.SLOT);
        var inventory = session.player.getInventory();
        for (int index = 0; index < inventory.getContainerSize(); index++) collect(inventory.getItem(index), Source.BAG);
        if (grid != null) collectNetwork(grid, keys);
        for (var entry : candidates.entrySet()) {
            var chosen = Candidate.choose(entry.getValue());
            if (chosen == null) continue;
            var body = supplies.get(entry.getKey());
            body.issue = chosen.issue();
            if (!body.issue.isEmpty()) body.installed = 0;
            supplies.get(ModItems.ULTIMATE_OVERLOAD_CORE.get()).accessory(chosen, chosen.core());
            supplies.get(ModItems.PHASE_MODULE.get()).accessory(chosen, chosen.phase());
        }
        if (grid == null) supplies.values().forEach(supply -> supply.network = -1);
    }

    private void collect(ItemStack stack, Source source) {
        if (stack.isEmpty()) return;
        if (source != Source.SLOT && demand.bodies.containsKey(stack.getItem()))
            accept(stack.getItem(), stack, source, stack.getCount());
        for (var item : demand.quantities.keySet()) {
            if (source == Source.SLOT && PhaseOrders.personal(item, false)) continue;
            if (PhaseProjection.satisfies(stack, item)) accept(item, stack, source, stack.getCount());
        }
    }

    private void accept(Item item, ItemStack stack, Source source, int count) {
        if (count <= 0) return;
        var gear = demand.bodies.get(item);
        if (gear != null) {
            var options = candidates.get(item);
            if (options.size() < 2) {
                var candidate = context.orderCandidate(gear, stack, source);
                if (candidate.issue().equals("conflict")) removable(stack);
                options.add(candidate);
                if (count > 1) options.add(candidate);
            }
        }
        supplies.get(item).add(source, count);
    }

    private void removable(ItemStack device) {
        var modules = new ArrayList<>(ModuleInventory.installed(device));
        if (!device.is(ModItems.TIANGONG.get())) DeviceWorkbenchAdapters.get(device).ifPresent(adapter ->
                modules.addAll(adapter.listModuleEntries(device, context.player.level().registryAccess())));
        for (var item : demand.quantities.keySet()) {
            if (!PhaseOrders.personal(item, false) && modules.stream().anyMatch(module -> PhaseProjection.satisfies(module, item)))
                supplies.get(item).removable = true;
        }
    }

    private static List<Item> substitutes(Item item) {
        if (!(item instanceof OverloadDeviceModuleItem)) return List.of(item);
        return SUBSTITUTES.computeIfAbsent(item, required -> BuiltInRegistries.ITEM.stream()
                .filter(candidate -> candidate instanceof OverloadDeviceModuleItem
                        && PhaseProjection.satisfies(candidate.getDefaultInstance(), required)).toList());
    }

    static KeyCounter liveKeys(IGrid grid) {
        return grid == null ? null : grid.getStorageService().getInventory().getAvailableStacks();
    }

    private void collectNetwork(IGrid grid, KeyCounter keys) {
        var storage = grid.getStorageService().getInventory();
        if (keys == null) keys = grid.getStorageService().getCachedInventory();
        var source = IActionSource.ofPlayer(context.player);
        for (var item : supplies.keySet()) {
            for (var type : substitutes(item)) {
                for (var entry : keys.findFuzzy(AEItemKey.of(type), FuzzyMode.IGNORE_ALL)) {
                    if (!(entry.getKey() instanceof AEItemKey key) || entry.getLongValue() <= 0) continue;
                    var stack = key.toStack();
                    if (!PhaseProjection.satisfies(stack, item)) continue;
                    int count = (int) storage.extract(key, Math.min(Integer.MAX_VALUE, entry.getLongValue()),
                            Actionable.SIMULATE, source);
                    accept(item, stack, Source.ME, count);
                }
            }
        }
    }
}
