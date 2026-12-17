package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;

import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;

@EventBusSubscriber(modid = "ae2lt")
final class PhaseOrders {
    private PhaseOrders() {}

    record Demand(Map<Item, Integer> items, List<String> manual) {}
    record Line(Item item, int required, int installed, int available, int pending, int amount, String status) {}
    private record Key(UUID scope, Item item) {}
    private record Source(IGridNode node, IActionSource source) implements ICraftingSimulationRequester {
        @Override public IGridNode getGridNode() { return node; }
        @Override public IActionSource getActionSource() { return source; }
    }
    private record Pending(PhaseSession session, UUID owner, long revision, IGrid grid, Line line, Source source,
                           Future<ICraftingPlan> plan) {}
    private record Submitted(IGrid grid, ICraftingCPU cpu, int count, UUID requester) {}

    private static final Map<Key, Pending> CALCULATING = new HashMap<>();
    private static final Map<Key, Submitted> SUBMITTED = new HashMap<>();

    static Demand demand(PhaseActions ctx, List<Preset> selected) {
        Map<Item, Integer> needed = new LinkedHashMap<>();
        var manual = new java.util.LinkedHashSet<String>();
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
                Item required = target.getKey() == Gear.TOOL ? PhaseResolver.requirement(tool.form()) : null;
                if (required != null) needed.put(required, 1);
                if (target.getKey() == Gear.TOOL && tool.a() == 0)
                    needed.put(ModItems.CONSTANT_MINING_MODULE.get(), 1);
                for (var key : tool.enabled()) {
                    if (key.startsWith("!")) continue;
                    int min = tool.minimum().getOrDefault(key, 1);
                    if (!spells.containsKey(key) || ctx.books.getLevel(spells.get(key)) < min) manual.add(key + " ≥ " + min);
                }
                var gems = setup.options().entrySet().stream().filter(e -> e.getKey().startsWith("gem/"))
                        .map(Map.Entry::getValue).toList();
                if (ModItems.MYTHIC_MODULE != null) manual.addAll(MythicIntegration.missingGems(
                        target.getKey(), setup.tool(), setup.options(), ctx.bank.originals));
                if (ModItems.MYTHIC_MODULE != null) manual.addAll(MythicIntegration.missingAffixRanks(
                        target.getKey(), setup.tool(), setup.options(), ctx.bank.originals));
                else if (!gems.isEmpty() || setup.options().keySet().stream().anyMatch(id -> id.startsWith("affix/"))) {
                    manual.add("Apotheosis");
                    manual.addAll(gems);
                }
                setup.modules().forEach((id, count) -> {
                    var key = ResourceLocation.tryParse(id);
                    var item = key == null ? null : BuiltInRegistries.ITEM.get(key);
                    if (item instanceof OverloadDeviceModuleItem) needed.merge(item, count, Math::max);
                    else manual.add(id);
                });
            }
        }
        for (var slot : gear) {
            if (!ctx.equipment.containsKey(slot)) manual.add(BuiltInRegistries.ITEM.getKey(slot.item()).toString());
        }
        if (!gear.isEmpty()) needed.put(ModItems.PHASE_MODULE.get(), gear.size());
        return new Demand(needed, List.copyOf(manual));
    }

    static int remaining(int need, int have, int stock, int pending) {
        return Math.max(0, need - have - stock - pending);
    }

    private static Key key(PhaseSession s, Item item) {
        return new Key(item == ModItems.PHASE_MODULE.get() ? s.player.getUUID() : s.owner, item);
    }

    static Line line(PhaseSession s, List<Preset> presets, Item item, int required) {
        boolean personal = item == ModItems.PHASE_MODULE.get();
        int installed = personal ? (int) presets.stream().flatMap(p -> p.targets().keySet().stream())
                .distinct().filter(s.context::linked).count()
                : (int) s.context.bank.originals.stream().filter(stack -> stack.is(item)).count();
        int stock = 0;
        for (ItemStack stack : s.player.getInventory().items) {
            if (ItemStack.isSameItemSameComponents(stack, item.getDefaultInstance())) stock += stack.getCount();
        }
        var grid = s.station != null && s.station.isActive() ? s.station.getGrid() : null;
        var request = key(s, item);
        var queued = CALCULATING.get(request);
        var submitted = SUBMITTED.get(request);
        int pending = queued != null ? queued.line.amount : submitted != null ? submitted.count : 0;
        String status = "offline";
        if (grid != null) {
            var ae = AEItemKey.of(item);
            stock += (int) grid.getStorageService().getInventory().extract(ae, required, Actionable.SIMULATE,
                    IActionSource.ofPlayer(s.player));
            status = grid.getCraftingService().isCraftable(ae) ? "ready" : "pattern";
        }
        int amount = remaining(required, installed, stock, pending);
        if (pending > 0) status = queued != null ? "calculating" : "submitted";
        else if (amount == 0) status = "enough";
        return new Line(item, required, installed, stock, pending, amount, status);
    }

    static boolean order(PhaseSession s, List<Preset> presets) {
        if (s.station == null || !s.station.isActive() || !s.valid()) return false;
        var grid = s.station.getGrid();
        var node = s.station.getActionableNode();
        if (grid == null || node == null || !node.isActive()) return false;
        int started = 0;
        for (var entry : demand(s.context, presets).items.entrySet()) {
            Item item = entry.getKey();
            if (s.excluded.contains(item)) continue;
            var line = line(s, presets, item, entry.getValue());
            if (line.amount == 0 || !line.status.equals("ready")) continue;
            var source = new Source(node, IActionSource.ofPlayer(s.player));
            try {
                var plan = grid.getCraftingService().beginCraftingCalculation(s.player.serverLevel(), source,
                        AEItemKey.of(item), line.amount, CalculationStrategy.REPORT_MISSING_ITEMS);
                CALCULATING.put(key(s, item), new Pending(s, s.owner, s.revision, grid, line, source, plan));
                started++;
            } catch (RuntimeException failed) {
                report(s.player, item, "failed");
            }
        }
        s.status = PhaseSession.tr("started", started);
        return started > 0;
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
        if (!session.owner.equals(job.owner) || session.revision != job.revision || !session.valid()
                || session.excluded.contains(job.line.item) || !session.station.isActive()
                || session.station.getGrid() != job.grid) return "stale";
        var plan = job.plan.get();
        if (plan.simulation()) return "ingredients";
        var item = job.line.item;
        var selected = session.context.profile.presets.stream().filter(p -> session.orderPresets.contains(p.name())).toList();
        int required = demand(session.context, selected).items.getOrDefault(item, 0);
        if (required < 1 || line(session, selected, item, required).amount != job.line.amount) return "stale";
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
        SUBMITTED.put(key(session, item), new Submitted(job.grid, target.orElse(null), job.line.amount, session.player.getUUID()));
        return "submitted";
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 10 != 0) return;
        if (SUBMITTED.isEmpty() && CALCULATING.isEmpty()) return;
        var refresh = new java.util.HashSet<UUID>();
        SUBMITTED.entrySet().removeIf(e -> {
            var active = e.getValue();
            var cpus = active.grid.getCraftingService().getCpus();
            boolean finished = active.cpu != null ? !cpus.contains(active.cpu) || !matches(active.cpu, e.getKey().item)
                    : cpus.stream().noneMatch(cpu -> matches(cpu, e.getKey().item));
            if (finished) refresh.add(active.requester);
            return finished;
        });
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
            var player = event.getServer().getPlayerList().getPlayer(uuid);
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
