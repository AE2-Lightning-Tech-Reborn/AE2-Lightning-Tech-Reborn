package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Future;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID)
final class PhaseOrders {
    private PhaseOrders() {}

    record Demand(Map<Item, Integer> items, Map<Item, Integer> missingGear, List<Component> manual) {}
    record Line(Item item, int required, int installed, int available, int pending, int amount, String status, boolean gearBody) {}
    private record Key(UUID scope, Item item) {}
    private record Source(IGridNode node, IActionSource source) implements ICraftingSimulationRequester {
        @Override public IGridNode getGridNode() { return node; }
        @Override public IActionSource getActionSource() { return source; }
    }
    private record Pending(PhaseSession session, UUID owner, long revision, IGrid grid, Line line, Source source,
                           Future<ICraftingPlan> plan, List<Preset> snapshotPresets) {}
    private record Submitted(IGrid grid, ICraftingCPU cpu, int count, UUID requester) {}

    private static final Map<Key, Pending> CALCULATING = new HashMap<>();
    private static final Map<Key, Submitted> SUBMITTED = new HashMap<>();

    static Demand demand(PhaseActions ctx, List<Preset> selected) {
        Map<Item, Integer> needed = new LinkedHashMap<>();
        Map<Item, Integer> missingGear = new LinkedHashMap<>();
        var manual = new LinkedHashMap<String, Component>();
        var gear = EnumSet.noneOf(Gear.class);
        var spells = PhaseEnchantments.index(ctx.books);
        for (var preset : selected) {
            gear.addAll(preset.targets().keySet());
            for (var target : preset.targets().entrySet()) {
                var setup = target.getValue();
                var tool = setup.tool();
                if (ModItems.MYTHIC_MODULE != null && setup.options().keySet().stream()
                        .anyMatch(id -> id.startsWith("gem/") || id.startsWith("affix/"))) {
                    needed.put(ModItems.MYTHIC_MODULE.get(), 1);
                }
                // Cross-version unsupported forms (e.g. mace/spear on 1.20.1) do not generate missing orders.
                Item required = target.getKey() == Gear.TOOL && !tool.hasUnsupportedForm()
                        ? PhaseResolver.requirement(tool.form()) : null;
                if (required != null) needed.put(required, 1);
                if (target.getKey() == Gear.TOOL && tool.a() == 0)
                    needed.put(ModItems.CONSTANT_MINING_MODULE.get(), 1);
                for (var key : tool.enabled()) {
                    if (key.startsWith("!")) continue;
                    needed.put(ModItems.ENCHANTMENT_MODULE.get(), 1);
                    int min = tool.minimum().getOrDefault(key, 1);
                    if (!spells.containsKey(key) || ctx.books.getOrDefault(spells.get(key), 0) < min) {
                        var label = PhaseEnchantments.label(key, min);
                        manual.putIfAbsent(label.getString(), label);
                    }
                }
                var gems = setup.options().entrySet().stream().filter(e -> e.getKey().startsWith("gem/"))
                        .map(Map.Entry::getValue).toList();
                if (ModItems.MYTHIC_MODULE != null) {
                    for (var label : MythicIntegration.missingGems(
                            target.getKey(), setup.tool(), setup.options(), ModuleInventory.expanded(ctx.bank.originals))) {
                        manual.putIfAbsent(label.getString(), label);
                    }
                    for (var label : MythicIntegration.missingAffixRanks(
                            target.getKey(), setup.tool(), setup.options(), ModuleInventory.expanded(ctx.bank.originals))) {
                        manual.putIfAbsent(label.getString(), label);
                    }
                } else if (!gems.isEmpty() || setup.options().keySet().stream().anyMatch(id -> id.startsWith("affix/"))) {
                    manual.putIfAbsent("Apotheosis", Component.literal("Apotheosis"));
                    for (var g : gems) manual.putIfAbsent(g, Component.literal(g));
                }
                setup.modules().forEach((id, count) -> {
                    var key = ResourceLocation.tryParse(id);
                    var item = key == null ? null : BuiltInRegistries.ITEM.get(key);
                    if (item instanceof OverloadDeviceModuleItem) needed.merge(item, count, Math::max);
                    else manual.putIfAbsent(id, Component.literal(id));
                });
            }
        }
        for (var slot : gear) {
            if (!ctx.equipment.containsKey(slot)) {
                missingGear.put(slot.item(), 1);
            }
        }
        if (!gear.isEmpty()) {
            needed.put(ModItems.ULTIMATE_OVERLOAD_CORE.get(), gear.size());
            needed.put(ModItems.PHASE_MODULE.get(), gear.size());
        }
        return new Demand(needed, missingGear, List.copyOf(manual.values()));
    }

    static int remaining(int need, int have, int stock, int pending) {
        return Math.max(0, need - have - stock - pending);
    }

    private static boolean isPersonal(Item item, boolean gearBody) {
        return gearBody || item == ModItems.PHASE_MODULE.get() || item == ModItems.ULTIMATE_OVERLOAD_CORE.get();
    }

    private static Key key(PhaseSession s, Item item, boolean gearBody) {
        return new Key(isPersonal(item, gearBody) ? s.player.getUUID() : s.owner, item);
    }

    static Line line(PhaseSession s, List<Preset> presets, Item item, int required) {
        return line(s, presets, item, required, false);
    }

    static Line line(PhaseSession s, List<Preset> presets, Item item, int required, boolean gearBody) {
        boolean personal = isPersonal(item, gearBody);
        int installed;
        if (gearBody) {
            installed = s.context.equipment.values().stream().anyMatch(st -> st.is(item)) ? 1 : 0;
        } else if (personal) {
            installed = (int) presets.stream().flatMap(p -> p.targets().keySet().stream())
                    .distinct().filter(gear -> item == ModItems.ULTIMATE_OVERLOAD_CORE.get()
                            ? gear.hasCore(s.context.equipment.getOrDefault(gear, ItemStack.EMPTY)) : s.context.linked(gear)).count();
        } else {
            installed = (int) s.context.bank.originals.stream()
                    .filter(stack -> PhaseProjection.satisfies(stack, item)).count();
        }
        int stock = 0;
        for (ItemStack stack : s.player.getInventory().items) {
            if (gearBody ? stack.is(item) : ItemStack.isSameItemSameTags(stack, item.getDefaultInstance())) {
                stock += stack.getCount();
            }
        }
        var grid = s.station != null && s.station.isActive() ? s.station.getGrid() : null;
        var request = key(s, item, gearBody);
        var queued = CALCULATING.get(request);
        var submitted = SUBMITTED.get(request);
        int pending = (queued != null ? queued.line.amount : 0) + (submitted != null ? submitted.count : 0);
        String status = "offline";
        if (grid != null) {
            var ae = AEItemKey.of(item);
            stock += (int) grid.getStorageService().getInventory().extract(ae, required, Actionable.SIMULATE,
                    IActionSource.ofPlayer(s.player));
            status = grid.getCraftingService().isCraftable(ae) ? "ready" : "pattern";
        }
        int amount = remaining(required, installed, stock, pending);
        if (pending > 0 && amount == 0) status = queued != null ? "calculating" : "submitted";
        else if (amount == 0) status = "enough";
        return new Line(item, required, installed, stock, pending, amount, status, gearBody);
    }

    static boolean isSelectedForOrder(PhaseSession s, Item item, boolean gearBody) {
        return gearBody ? s.includedGear.contains(item) : !s.excluded.contains(item);
    }

    static boolean order(PhaseSession s, List<Preset> presets) {
        if (s.station == null || !s.station.isActive() || !s.valid() || presets.isEmpty()) return false;
        var grid = s.station.getGrid();
        var node = s.station.getActionableNode();
        if (grid == null || node == null || !node.isActive()) return false;
        var demand = demand(s.context, presets);
        var snapshotPresets = List.copyOf(presets);
        int started = 0;
        started += startBatch(s, grid, node, snapshotPresets, demand.items(), false);
        started += startBatch(s, grid, node, snapshotPresets, demand.missingGear(), true);
        s.status = PhaseSession.tr("started", started);
        return started > 0;
    }

    private static int startBatch(PhaseSession s, IGrid grid, IGridNode node, List<Preset> presets,
                                  Map<Item, Integer> map, boolean gearBody) {
        int started = 0;
        for (var entry : map.entrySet()) {
            Item item = entry.getKey();
            if (!isSelectedForOrder(s, item, gearBody)) continue;
            var requestKey = key(s, item, gearBody);
            // Never overwrite an in-flight calculation for the same scope+item (concurrent players or double click).
            if (CALCULATING.containsKey(requestKey)) continue;
            var line = line(s, presets, item, entry.getValue(), gearBody);
            if (line.amount == 0 || !line.status.equals("ready")) continue;
            var source = new Source(node, IActionSource.ofPlayer(s.player));
            try {
                var plan = grid.getCraftingService().beginCraftingCalculation(s.player.serverLevel(), source,
                        AEItemKey.of(item), line.amount, CalculationStrategy.REPORT_MISSING_ITEMS);
                CALCULATING.put(requestKey, new Pending(s, s.owner, s.revision, grid, line, source, plan, presets));
                started++;
            } catch (RuntimeException failed) {
                report(s.player, item, "failed");
            }
        }
        return started;
    }

    /** Cancels pending calculations started by a session when it closes or switches base. */
    static void cancelSession(PhaseSession session) {
        CALCULATING.entrySet().removeIf(entry -> {
            if (entry.getValue().session == session) {
                entry.getValue().plan.cancel(false);
                return true;
            }
            return false;
        });
    }

    private static void report(ServerPlayer player, Item item, String result) {
        player.sendSystemMessage(item.getDescription().copy().append(" · ").append(PhaseSession.tr(result)));
    }

    private static boolean matches(ICraftingCPU cpu, Item item) {
        var job = cpu.getJobStatus();
        return job != null && job.crafting() != null && job.crafting().what().equals(AEItemKey.of(item));
    }

    private static String submit(Pending job) throws Exception {
        var session = job.session;
        var item = job.line.item;
        boolean gearBody = job.line.gearBody;
        if (!PhaseSession.isOpen(session) || !session.owner.equals(job.owner) || session.revision != job.revision
                || !session.valid() || !isSelectedForOrder(session, item, gearBody)
                || !session.station.isActive() || session.station.getGrid() != job.grid) {
            return "stale";
        }
        var plan = job.plan.get();
        if (plan.simulation()) return "ingredients";
        var currentSelected = session.selectedOrderPresets();
        var demand = demand(session.context, currentSelected);
        int required = (gearBody ? demand.missingGear() : demand.items()).getOrDefault(item, 0);
        if (required < 1 || line(session, currentSelected, item, required, gearBody).amount != job.line.amount) {
            return "stale";
        }
        var service = job.grid.getCraftingService();
        var existing = service.getCpus().stream().filter(cpu -> matches(cpu, item)).toList();
        var submitted = service.submitJob(plan, null, null, true, job.source.source);
        if (!submitted.successful()) {
            return switch (submitted.errorCode()) {
                case INCOMPLETE_PLAN, MISSING_INGREDIENT -> "ingredients";
                default -> "cpu";
            };
        }
        var target = service.getCpus().stream().filter(cpu -> !existing.contains(cpu) && matches(cpu, item)).findFirst();
        var reqKey = key(session, item, gearBody);
        // Merge in-flight count if an earlier order for the same scope+item is still active on another CPU.
        var prev = SUBMITTED.get(reqKey);
        int totalCount = job.line.amount + (prev != null && prev.grid == job.grid ? prev.count : 0);
        SUBMITTED.put(reqKey, new Submitted(job.grid, target.orElse(null), totalCount, session.player.getUUID()));
        return "submitted";
    }

    /** Clears finished or cancelled CPU orders immediately (used on tick and in tests). */
    static Set<UUID> pruneSubmitted() {
        var refresh = new java.util.HashSet<UUID>();
        SUBMITTED.entrySet().removeIf(e -> {
            var active = e.getValue();
            var cpus = active.grid.getCraftingService().getCpus();
            boolean finished = active.cpu != null ? !cpus.contains(active.cpu) || !matches(active.cpu, e.getKey().item)
                    : cpus.stream().noneMatch(cpu -> matches(cpu, e.getKey().item));
            if (finished) refresh.add(active.requester);
            return finished;
        });
        return refresh;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        if (server == null || server.getTickCount() % 10 != 0) return;
        if (SUBMITTED.isEmpty() && CALCULATING.isEmpty()) return;
        var refresh = pruneSubmitted();
        for (var key : new ArrayList<>(CALCULATING.keySet())) {
            var job = CALCULATING.get(key);
            if (!job.plan.isDone()) continue;
            CALCULATING.remove(key);
            refresh.add(job.session.player.getUUID());
            try {
                report(job.session.player, key.item, submit(job));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                report(job.session.player, key.item, "failed");
            } catch (Exception failure) {
                report(job.session.player, key.item, "failed");
            }
        }
        for (var uuid : refresh) {
            var player = server.getPlayerList().getPlayer(uuid);
            if (player != null) PhaseSession.refreshOrders(player);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        for (var job : CALCULATING.values()) job.plan.cancel(false);
        CALCULATING.clear();
        SUBMITTED.clear();
    }
}
