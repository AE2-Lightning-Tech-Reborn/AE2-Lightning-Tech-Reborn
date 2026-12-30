package com.moakiee.ae2lt.logic.tianshu.loop;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.crafting.CraftingPlan;
import com.moakiee.ae2lt.crafting.report.CraftingReportDiagnostics;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalHost;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.thunderbolt.api.crafting.PlanningRequest;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import com.moakiee.thunderbolt.core.crafting.loop.ClosedLoopPatternDetails;
import com.moakiee.thunderbolt.core.crafting.planner.CraftGraph;
import com.moakiee.thunderbolt.core.crafting.planner.PlanningCancellation;
import com.moakiee.thunderbolt.core.crafting.planner.V2LoopFallback;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.Level;

/** Uses the exported V2 catalog. Only the grid thread reads controllers and seed drives. */
public final class AutoLoopPlanning {
    private static final int MAX_ROOTS = 16;
    private static final int MAX_RECIPES = 16;
    private static final int MAX_HOSTS = 8;
    static final int MAX_LOOKUPS = 32768;

    private static final class SearchLimit extends RuntimeException {}

    private static final class SearchBudget implements Runnable {
        private int remaining;

        SearchBudget(int limit) {
            remaining = limit;
        }

        @Override
        public void run() {
            PlanningCancellation.check();
            if (--remaining < 0) throw new SearchLimit();
        }
    }

    record Host(UUID id, AutoLoopSettings settings, Map<AEKey, Long> seeds, long availableBytes) {
        Host(UUID id, AutoLoopSettings settings, Map<AEKey, Long> seeds) {
            this(id, settings, seeds, Long.MAX_VALUE);
        }
    }

    /** Only roots actually searched are final. A later external demand can revive a skipped member. */
    static final class SearchRoots {
        private final ArrayDeque<AEKey> pending;
        private final Set<AEKey> scheduled;
        private final Set<AEKey> covered = new HashSet<>();
        private final Set<AEKey> required = new HashSet<>();

        SearchRoots(Set<AEKey> initial) {
            pending = new ArrayDeque<>(initial);
            scheduled = new HashSet<>(initial);
        }

        void cover(AEKey key) {
            if (!required.contains(key)) covered.add(key);
        }

        void require(AEKey key) {
            required.add(key);
            covered.remove(key);
            if (scheduled.add(key)) pending.addFirst(key);
        }

        void follow(AEKey key) {
            if (!covered.contains(key) && scheduled.add(key)) pending.addLast(key);
        }

        AEKey next() {
            while (!pending.isEmpty()) {
                var key = pending.removeFirst();
                if (!covered.contains(key)) return key;
                scheduled.remove(key);
            }
            return null;
        }
    }

    private AutoLoopPlanning() {}

    public static V2LoopFallback capture(IGrid grid, PlanningRequest request) {
        var hosts = new ArrayList<Host>();
        var source = request.requester() == null ? null : request.requester().getActionSource();
        var controllers = TianshuTerminalHost.availableTianshu(grid).stream()
                .map(endpoint -> endpoint instanceof TianshuSupercomputerPortBlockEntity port
                        ? port.getController() : null)
                .filter(controller -> controller != null && controller.isCpuActive()
                        && controller.allowsAutoLoop()
                        && (source == null || controller.getTimeWheelCraftingCpuPool().canBeAutoSelectedFor(source)))
                .distinct()
                .sorted(Comparator.comparingInt(TianshuSupercomputerControllerBlockEntity::getPriority).reversed())
                .limit(MAX_HOSTS).toList();
        for (var controller : controllers) {
            var stock = new LinkedHashMap<AEKey, Long>();
            for (var seed : controller.reusableSeedSnapshot()) {
                if (seed.getLongValue() > 0) stock.put(seed.getKey(), seed.getLongValue());
            }
            hosts.add(new Host(controller.getTianshuId(), controller.autoLoopSettings(),
                    Map.copyOf(stock), controller.getTimeWheelCraftingCpuPool().getAvailableStorage()));
        }
        if (hosts.isEmpty()) return null;
        var level = request.level();
        var item = (ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get();
        return fallback(level, hosts, item, MAX_LOOKUPS);
    }

    static V2LoopFallback fallback(Level level, List<Host> hosts, ClosedLoopPatternItem item, int maxLookups) {
        return new V2LoopFallback() {
            private boolean exhausted;

            @Override
            public List<Alternative> discover(CraftGraph<AEKey> graph, CraftingPlan incomplete) {
                var budget = new SearchBudget(maxLookups);
                var alternatives = AutoLoopPlanning.discover(level, hosts, graph, incomplete, item, budget);
                exhausted = budget.remaining < 0;
                return alternatives;
            }

            @Override
            public void onMissingPlan(CraftingPlan plan) {
                if (exhausted) CraftingReportDiagnostics.markLoopSearchLimit(plan);
            }
        };
    }

    private static Map<AEKey, List<IPatternDetails>> indexByproductProducers(CraftGraph<AEKey> graph) {
        if (!graph.hasByproducts()) return Map.of();
        var map = new LinkedHashMap<AEKey, List<IPatternDetails>>();
        for (var outputKey : graph.outputKeys()) {
            PlanningCancellation.check();
            for (var route : graph.patternsFor(outputKey)) {
                if (!(route.source() instanceof IPatternDetails pattern)) continue;
                for (var byproduct : route.byproducts()) {
                    var list = map.computeIfAbsent(byproduct.key(), ignored -> new ArrayList<>());
                    if (!list.contains(pattern)) list.add(pattern);
                }
            }
        }
        return map;
    }

    private static List<IPatternDetails> patterns(
            CraftGraph<AEKey> graph, Map<AEKey, List<IPatternDetails>> byproductProducers, AEKey key) {
        PlanningCancellation.check();
        var result = new LinkedHashSet<IPatternDetails>();
        for (var route : graph.patternsFor(key)) {
            if (route.source() instanceof IPatternDetails pattern) result.add(pattern);
        }
        var extra = byproductProducers.get(key);
        if (extra != null) result.addAll(extra);
        return List.copyOf(result);
    }

    private static List<ClosedLoopDiscoveryService.ResolvedCandidate> find(
            CraftGraph<AEKey> graph, Map<AEKey, List<IPatternDetails>> byproductProducers,
            AEKey root, SearchBudget budget) {
        var recipes = patterns(graph, byproductProducers, root);
        if (recipes.isEmpty() || recipes.stream().anyMatch(ClosedLoopPatternDetails.class::isInstance)) {
            return List.of();
        }
        return ClosedLoopDiscoveryService.resolveDirectCandidates(
                key -> patterns(graph, byproductProducers, key),
                template -> graph.outputKeys().stream()
                        .filter(key -> key.dropSecondary().equals(template.dropSecondary())).toList(), root, budget);
    }

    /** Keep ordinary conversions in the execution graph while searching their inputs for upstream loops. */
    private static void followConversions(CraftGraph<AEKey> graph,
            Map<AEKey, List<IPatternDetails>> byproductProducers, AEKey root, SearchRoots roots, SearchBudget budget) {
        for (var route : graph.patternsFor(root)) {
            if (route.source() instanceof ClosedLoopPatternDetails) continue;
            for (var input : route.inputs()) {
                budget.run();
                if (!graph.patternsFor(input.key()).isEmpty() || byproductProducers.containsKey(input.key())) {
                    roots.follow(input.key());
                }
            }
        }
        for (var producer : byproductProducers.getOrDefault(root, List.of())) {
            budget.run();
            if (!(producer instanceof ClosedLoopPatternDetails)) roots.follow(producer.getPrimaryOutput().what());
        }
    }

    private static List<V2LoopFallback.Alternative> discover(
            Level level, List<Host> hosts, CraftGraph<AEKey> graph, CraftingPlan incomplete,
            ClosedLoopPatternItem item, SearchBudget budget) {
        var byproductProducers = indexByproductProducers(graph);
        var finalOutput = incomplete.finalOutput().what();
        var queued = new LinkedHashSet<AEKey>();
        queued.add(finalOutput);
        boolean hasCraftableMissing = false;
        for (var missing : incomplete.missingItems()) {
            if (!graph.patternsFor(missing.getKey()).isEmpty()
                    || byproductProducers.containsKey(missing.getKey())) {
                hasCraftableMissing = true;
                queued.add(missing.getKey());
            }
            if (queued.size() >= MAX_ROOTS) break;
        }
        // A pure leaf shortage does not require walking the recipe tree.
        if (!hasCraftableMissing) return List.of();
        // A cut can report the seed instead of the intermediate that has a net gain.
        for (var pattern : ExactPlanReports.patterns(incomplete)) {
            if (queued.size() >= MAX_ROOTS) break;
            queued.add(pattern.getPrimaryOutput().what());
        }
        var roots = new SearchRoots(queued);
        Map<Object, List<Object>> consumers = null;
        var prepared = new ArrayList<ClosedLoopDiscoveryService.EncodedCandidate>();
        while (prepared.size() < MAX_RECIPES) {
            PlanningCancellation.check();
            var root = roots.next();
            if (root == null) break;
            List<ClosedLoopDiscoveryService.ResolvedCandidate> candidates;
            try {
                candidates = find(graph, byproductProducers, root, budget).stream()
                        .filter(candidate -> !hasAcyclicTail(candidate, level)).toList();
                if (candidates.isEmpty()) {
                    followConversions(graph, byproductProducers, root, roots, budget);
                    continue;
                }
            } catch (SearchLimit exhausted) {
                break;
            }
            var toEncode = new ArrayList<ClosedLoopDiscoveryService.ResolvedCandidate>();
            var externalDependencies = new LinkedHashSet<AEKey>();
            for (var candidate : candidates) {
                for (var external : candidate.analysis().externalInputs()) {
                    if (external != null && external.what() != null && external.amount() > 0
                            && (!graph.patternsFor(external.what()).isEmpty()
                                    || byproductProducers.containsKey(external.what()))) {
                        externalDependencies.add(external.what());
                    }
                }
            }
            for (var candidate : candidates) {
                var memberSet = Set.copyOf(candidate.members());
                var cycleOutputs = new LinkedHashSet<AEKey>();
                for (var member : candidate.members()) {
                    for (var out : member.getOutputs()) {
                        cycleOutputs.add(out.what());
                    }
                }
                var demanded = new LinkedHashSet<AEKey>();
                for (var key : cycleOutputs) {
                    if (key.equals(finalOutput) || externalDependencies.contains(key)) {
                        demanded.add(key);
                        continue;
                    }
                    if (consumers == null) consumers = indexConsumers(graph);
                    if (isExternallyDemanded(key, consumers, memberSet)) demanded.add(key);
                }
                if (demanded.isEmpty() || demanded.contains(root)) {
                    toEncode.add(candidate);
                }
                for (var key : cycleOutputs) {
                    if (demanded.contains(key)) roots.require(key);
                    else roots.cover(key);
                }
            }
            externalDependencies.forEach(roots::require);
            if (toEncode.isEmpty()) continue;
            var encoded = ClosedLoopDiscoveryService.encodeCandidatesWithMembers(level, root,
                    toEncode.subList(0, Math.min(toEncode.size(), MAX_RECIPES - prepared.size())));
            for (var candidate : encoded) {
                prepared.add(candidate);
                if (prepared.size() >= MAX_RECIPES) break;
            }
        }
        if (prepared.isEmpty()) return List.of();
        var alternatives = new ArrayList<V2LoopFallback.Alternative>();
        for (var host : hosts) {
            var recipes = new LinkedHashMap<AEKey, List<IPatternDetails>>();
            for (var encoded : prepared) {
                PlanningCancellation.check();
                var payload = encoded.payload().withExecutionSeedMultiplier(
                        host.settings().smart() ? 1 : host.settings().multiplier());
                var definition = AEItemKey.of(item.createStack(payload, level.registryAccess()));
                if (definition == null) continue;
                try {
                    var loop = new Ae2ClosedLoopPatternDetails(definition, payload, level, host.id(),
                            ignored -> host.seeds(), encoded.decodedMembers(), host.settings());
                    recipes.computeIfAbsent(loop.getPrimaryOutput().what(), ignored -> new ArrayList<>()).add(loop);
                } catch (IllegalArgumentException invalidRouting) {
                    // Ambiguous seed flows cannot be dispatched by the ledger.
                }
            }
            if (!recipes.isEmpty()) {
                alternatives.add(new V2LoopFallback.Alternative(
                        recipes, plan -> accepts(plan, host.id()), host.availableBytes()));
            }
        }
        return alternatives;
    }

    private static Object consumerKey(AEKey key) {
        return key instanceof AEItemKey || key instanceof AEFluidKey ? key.getPrimaryKey() : key.dropSecondary();
    }

    private static Map<Object, List<Object>> indexConsumers(CraftGraph<AEKey> graph) {
        var consumers = new HashMap<Object, List<Object>>();
        for (var outputKey : graph.outputKeys()) {
            PlanningCancellation.check();
            for (var route : graph.patternsFor(outputKey)) {
                for (var input : route.inputs()) {
                    consumers.computeIfAbsent(consumerKey(input.key()), ignored -> new ArrayList<>(1))
                            .add(route.source());
                }
            }
        }
        return consumers;
    }

    private static boolean isExternallyDemanded(
            AEKey key, Map<Object, List<Object>> consumers, Set<IPatternDetails> cycleMembers) {
        for (var source : consumers.getOrDefault(consumerKey(key), List.of())) {
            if (!(source instanceof IPatternDetails pattern) || !cycleMembers.contains(pattern)) return true;
        }
        return false;
    }

    private static boolean hasAcyclicTail(ClosedLoopDiscoveryService.ResolvedCandidate candidate, Level level) {
        var members = candidate.members();
        for (var member : members) {
            boolean feedsCycle = false;
            outer:
            for (var output : member.getOutputs()) {
                var key = output.what();
                for (var consumer : members) {
                    for (var input : consumer.getInputs()) {
                        if (input.isValid(key, level)) {
                            feedsCycle = true;
                            break outer;
                        }
                    }
                }
            }
            if (!feedsCycle) return true;
        }
        return false;
    }

    private static boolean accepts(CraftingPlan plan, UUID id) {
        boolean automatic = false;
        for (var pattern : ExactPlanReports.patterns(plan)) {
            if (pattern instanceof Ae2ClosedLoopPatternDetails loop) {
                if (!loop.ownedBy(id)) return false;
                automatic |= loop.automatic();
            }
        }
        return automatic;
    }
}
