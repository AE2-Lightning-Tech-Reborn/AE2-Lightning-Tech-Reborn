package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Future;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import appeng.api.config.CpuSelectionMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID)
final class PhaseOrders {
    private PhaseOrders() {}

    record Line(Item item, OrderData.Counts counts, boolean gearBody, int attached, String issue) {
        int installed() { return counts.installed(); }
        int available() { return counts.available(); }
        int pending() { return counts.pending(); }
        int amount() { return counts.amount(); }
        boolean craftable() { return counts.craftable(issue); }
        boolean canSubmitAs(Line current) { return craftable() && equals(current); }
        String section() { return counts.section(issue); }
    }

    record Quote(UUID owner, long revision, IGrid grid, ItemStack device, List<Preset> presets,
                 OrderDemand demand, Map<Item, Line> lines) {
        boolean matches(PhaseSession session, List<Preset> scope) {
            return owner.equals(session.owner) && revision == session.revision && grid == network(session)
                    && presets.equals(scope) && ItemStack.matches(device, session.station.getInstalledDevice());
        }
    }

    static final class Cache {
        private Quote quote;
        private int tick, inventoryVersion;
        private long jobs;
        private boolean manager;
        private boolean recheck;
        private final Map<Item, String> failures = new HashMap<>();

        void reset() {
            quote = null;
            failures.clear();
        }
    }

    private record Key(UUID scope, Item item) {}
    private record Source(IGridNode node, IActionSource source) implements ICraftingSimulationRequester {
        @Override public IGridNode getGridNode() { return node; }
        @Override public IActionSource getActionSource() { return source; }
    }
    private record Pending(PhaseSession session, Quote quote, Line line, Source source, Future<ICraftingPlan> plan) {}
    private record Submitted(IGrid grid, ICraftingCPU cpu, int count, UUID requester) {}

    private static final Map<Key, Pending> CALCULATING = new HashMap<>();
    private static final Map<Key, Submitted> SUBMITTED = new HashMap<>();
    private static long jobVersion;

    static OrderDemand demand(PhaseActions context, List<Preset> selected) {
        return new OrderDemand(context, selected);
    }

    static int remaining(int need, int have, int stock, int pending) {
        return OrderData.Counts.remaining(need, have, stock, pending);
    }

    static boolean personal(Item item, boolean gearBody) {
        return gearBody || item == ModItems.PHASE_MODULE.get() || item == ModItems.ULTIMATE_OVERLOAD_CORE.get();
    }

    private static Key key(PhaseSession session, Item item, boolean gearBody) {
        return new Key(personal(item, gearBody) ? session.player.getUUID() : session.owner, item);
    }

    private static IGrid network(PhaseSession session) {
        if (session.station == null || !session.station.isActive()) return null;
        var node = session.station.getActionableNode();
        return node == null || !node.isActive() ? null : session.station.getGrid();
    }

    static Quote view(PhaseSession session, List<Preset> presets) {
        var cache = session.orderCache;
        int tick = session.player.server.getTickCount();
        int version = session.player.getInventory().getTimesChanged();
        boolean manager = session.manages();
        if (cache.quote != null && (!cache.quote.matches(session, presets) || cache.manager != manager)) cache.reset();
        if (cache.quote == null || tick - cache.tick >= 20 || cache.inventoryVersion != version || cache.jobs != jobVersion) {
            cache.quote = quote(session, presets, cache.recheck);
            cache.recheck = false;
            cache.tick = tick;
            cache.inventoryVersion = version;
            cache.jobs = jobVersion;
            cache.manager = manager;
        }
        return cache.quote;
    }

    private static Quote quote(PhaseSession session, List<Preset> presets, boolean verify) {
        var grid = network(session);
        return quote(session, presets, grid, verify ? OrderStock.liveKeys(grid) : null);
    }

    private static Quote quote(PhaseSession session, List<Preset> presets, IGrid grid, KeyCounter keys) {
        var demand = demand(session.context, presets);
        var stock = new OrderStock(session, demand, grid, keys);
        var lines = new LinkedHashMap<Item, Line>();
        boolean manager = session.manages();
        boolean cpu = grid != null && grid.getCraftingService().getCpus().stream().anyMatch(PhaseOrders::available);
        stock.supplies.forEach((item, supply) -> lines.put(item, describe(session, grid, item, supply,
                demand.quantities.getOrDefault(item, 1), demand.bodies.containsKey(item), manager, cpu)));
        return new Quote(session.owner, session.revision, grid, session.station.getInstalledDevice().copy(),
                List.copyOf(presets), demand, lines);
    }

    private static boolean available(ICraftingCPU cpu) {
        return !cpu.isBusy() && cpu.getSelectionMode() != CpuSelectionMode.MACHINE_ONLY;
    }

    static Line line(PhaseSession session, List<Preset> presets, Item item, int required) {
        return line(session, presets, item, required, false);
    }

    static Line line(PhaseSession session, List<Preset> presets, Item item, int required, boolean gearBody) {
        var grid = network(session);
        var demand = demand(session.context, presets);
        if (!gearBody) demand.quantities.put(item, required);
        var stock = new OrderStock(session, demand, grid, OrderStock.liveKeys(grid));
        return describe(session, grid, item, stock.supplies.get(item), required, gearBody, session.manages(),
                grid != null && grid.getCraftingService().getCpus().stream().anyMatch(PhaseOrders::available));
    }

    private static Line describe(PhaseSession session, IGrid grid, Item item, OrderStock.Supply supply,
                                 int required, boolean gearBody, boolean manager, boolean cpu) {
        var request = key(session, item, gearBody);
        var queued = CALCULATING.get(request);
        var submitted = SUBMITTED.get(request);
        var counts = new OrderData.Counts(required, supply.installed, supply.bag, supply.network,
                queued == null ? 0 : queued.line.amount(), submitted == null ? 0 : submitted.count);
        String issue = supply.issue;
        if (issue.isEmpty() && counts.pending() == 0 && counts.installed() < required) {
            if (!manager && (!personal(item, gearBody) || counts.amount() > 0)) issue = "permission";
            else if (supply.removable && counts.amount() > 0) issue = "remove_store";
            else if (!personal(item, gearBody) && !session.context.bank.canDeposit(item.getDefaultInstance())) issue = "full";
            else if (counts.amount() > 0) {
                if (grid == null) issue = "offline";
                else if (!grid.getCraftingService().isCraftable(AEItemKey.of(item))) issue = "pattern";
                else if (!cpu) issue = "cpu";
                else issue = session.orderCache.failures.getOrDefault(item, "");
            }
        }
        return new Line(item, counts, gearBody, supply.attached, issue);
    }

    static boolean isSelectedForOrder(PhaseSession session, Item item, boolean gearBody) {
        return gearBody ? session.includedGear.contains(item) : !session.excluded.contains(item);
    }

    static List<Line> selected(PhaseSession session, Quote quote) {
        return quote.lines.values().stream().filter(Line::craftable)
                .filter(line -> isSelectedForOrder(session, line.item, line.gearBody)).toList();
    }

    static boolean refresh(PhaseSession session) {
        pruneSubmitted();
        session.orderCache.reset();
        session.orderCache.recheck = true;
        return true;
    }

    static boolean order(PhaseSession session, List<Preset> presets) {
        if (session.station == null || !session.valid() || presets.isEmpty()) return false;
        var current = quote(session, presets, true);
        return order(session, current, selected(session, current));
    }

    private static boolean stale(PhaseSession session) {
        session.orderCache.reset();
        session.orderCache.recheck = true;
        session.status = PhaseSession.tr("todo.stale");
        return false;
    }

    static boolean order(PhaseSession session, Quote shown, List<Line> requested) {
        if (requested.isEmpty() || shown.grid == null || !PhaseSession.isOpen(session) || !session.valid()
                || !session.manages() || !shown.matches(session, session.selectedOrderPresets())
                || !selected(session, shown).equals(requested)) return stale(session);
        pruneSubmitted();
        var current = quote(session, shown.presets, true);
        for (var line : requested) {
            if (!line.canSubmitAs(current.lines.get(line.item))) return stale(session);
        }
        var source = new Source(session.station.getActionableNode(), IActionSource.ofPlayer(session.player));
        int started = 0;
        for (var line : requested) {
            var request = key(session, line.item, line.gearBody);
            if (CALCULATING.containsKey(request) || SUBMITTED.containsKey(request)) continue;
            try {
                var plan = shown.grid.getCraftingService().beginCraftingCalculation(session.player.serverLevel(), source,
                        AEItemKey.of(line.item), line.amount(), CalculationStrategy.REPORT_MISSING_ITEMS);
                CALCULATING.put(request, new Pending(session, current, line, source, plan));
                started++;
            } catch (RuntimeException failure) {
                session.orderCache.failures.put(line.item, "failed");
            }
        }
        jobVersion++;
        session.status = started > 0 ? PhaseSession.tr("started", started) : PhaseSession.tr("todo.failed");
        return started > 0;
    }

    /** Cancels pending calculations started by a session when it closes or switches base. */
    static void cancelSession(PhaseSession session) {
        CALCULATING.entrySet().removeIf(entry -> {
            if (entry.getValue().session == session) {
                entry.getValue().plan.cancel(false);
                jobVersion++;
                return true;
            }
            return false;
        });
    }

    private static void report(Pending job, String result) {
        var session = job.session;
        if (!session.owner.equals(job.quote.owner)) return;
        boolean success = result.equals("submitted");
        if (!success) session.orderCache.failures.put(job.line.item, result);
        session.status = job.line.item.getDescription().copy().append(" · ").append(PhaseSession.tr("todo." + result));
        session.failed = !success;
    }

    private static boolean matches(ICraftingCPU cpu, Item item) {
        var job = cpu.getJobStatus();
        return job != null && job.crafting() != null && job.crafting().what().equals(AEItemKey.of(item));
    }

    private static String submit(Pending job, Map<IGrid, KeyCounter> inventories) throws Exception {
        var session = job.session;
        var item = job.line.item;
        boolean gearBody = job.line.gearBody;
        if (!PhaseSession.isOpen(session) || !session.valid() || !session.manages()
                || !isSelectedForOrder(session, item, gearBody) || session.station.getActionableNode() != job.source.node
                || !job.quote.matches(session, session.selectedOrderPresets()) || SUBMITTED.containsKey(key(session, item, gearBody))) {
            return "stale";
        }
        var keys = inventories.computeIfAbsent(job.quote.grid, OrderStock::liveKeys);
        var verified = quote(session, job.quote.presets, job.quote.grid, keys).lines.get(item);
        if (verified == null || !verified.counts.equals(job.line.counts)) return "stale";
        if (!verified.craftable()) return verified.issue.isEmpty() ? "stale" : verified.issue;
        if (!job.line.canSubmitAs(verified)) return "stale";
        var plan = job.plan.get();
        if (plan.simulation()) return "ingredients";
        if (!AEItemKey.of(item).equals(plan.finalOutput().what()) || plan.finalOutput().amount() != job.line.amount())
            return "stale";
        var service = job.quote.grid.getCraftingService();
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
        SUBMITTED.put(reqKey, new Submitted(job.quote.grid, target.orElse(null), job.line.amount(), session.player.getUUID()));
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
            if (finished) {
                refresh.add(active.requester);
                jobVersion++;
            }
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
        var inventories = new HashMap<IGrid, KeyCounter>();
        for (var key : new ArrayList<>(CALCULATING.keySet())) {
            var job = CALCULATING.get(key);
            if (job == null || !job.plan.isDone()) continue;
            CALCULATING.remove(key);
            jobVersion++;
            refresh.add(job.session.player.getUUID());
            try {
                report(job, submit(job, inventories));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                report(job, "failed");
            } catch (Exception failure) {
                report(job, "failed");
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
