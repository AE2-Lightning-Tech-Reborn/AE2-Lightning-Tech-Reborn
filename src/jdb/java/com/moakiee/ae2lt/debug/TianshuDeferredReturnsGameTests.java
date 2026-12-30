package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.config.CpuSelectionMode;
import appeng.crafting.inv.NetworkCraftingSimulationState;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.thunderbolt.api.crafting.PlanningRequest;
import com.moakiee.thunderbolt.api.crafting.PlanningAttemptContext;
import com.moakiee.thunderbolt.api.crafting.PlanningDiagnosticSnapshot;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;
import com.moakiee.thunderbolt.core.crafting.planner.PlanningMetadataStore;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern;
import appeng.crafting.CraftingPlan;
import appeng.me.service.CraftingService;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.moakiee.ae2lt.blockentity.MatrixControllerBlockEntity;
import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import com.moakiee.ae2lt.crafting.timewheel.SeedRecoveryMenuState;
import com.moakiee.ae2lt.crafting.matrix.core.CraftingCoreHost;
import com.moakiee.ae2lt.crafting.matrix.core.CraftingCoreRegistry;
import com.moakiee.ae2lt.crafting.matrix.core.MolecularCopyAssembler;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuHost;
import com.moakiee.ae2lt.crafting.runtime.ExecuteLoopPattern;
import com.moakiee.thunderbolt.api.crafting.batch.BatchDispatchMode;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;
import com.moakiee.thunderbolt.core.crafting.batch.BatchCopyLimitPattern;
import com.moakiee.thunderbolt.core.crafting.batch.SharedBatchInputPattern;
import com.moakiee.thunderbolt.core.crafting.loop.ClosedLoopBatchPatternDetails;
import com.moakiee.thunderbolt.core.crafting.loop.ClosedLoopPatternDetails;
import com.moakiee.thunderbolt.core.crafting.pattern.FuzzyPatternInputs;
import com.moakiee.thunderbolt.core.crafting.loop.CraftingTaskPersistenceDefinition;
import com.moakiee.thunderbolt.core.crafting.loop.ISeedPreservingCraftingTask;
import com.moakiee.ae2lt.logic.craft.MatrixCraftCore;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingCluster;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingEnergy;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingUnit;
import com.moakiee.ae2lt.registry.ModBlocks;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Real AE2 recipes, transformed dispatch code, matrix controller/core and CPU accounting. */
@GameTestHolder("ae2lt_deferred")
@PrefixGameTestTemplate(false)
public final class TianshuDeferredReturnsGameTests {
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void nativeSubstitutionWaitsForAlternativeMaterialsWithoutPeriodicAttempts(GameTestHelper h) throws Exception {
        var details = pattern(h.getLevel(), "stick", new ItemStack(Items.STICK, 4),
                Map.of(0, new ItemStack(Items.OAK_PLANKS), 3, new ItemStack(Items.OAK_PLANKS)), true);
        h.assertTrue(details.getInputs()[0].getPossibleInputs().length > 1, "real alternative ingredient list");
        var fixture = new Fixture(h.getLevel(), true, List.of(details));
        var oak = AEItemKey.of(Items.OAK_PLANKS);
        var birch = AEItemKey.of(Items.BIRCH_PLANKS);
        submitMaterialTest(fixture, details, Map.of(oak, 2L));
        var inventory = fixture.cpu.getCraftingLogic().getInventory();
        inventory.extract(oak, 2, Actionable.MODULATE);
        fixture.run(32);
        int first = fixture.providerQueries;
        for (int tick = 1; tick <= 40; tick++) h.runAfterDelay(tick, () -> fixture.run(32));
        h.runAfterDelay(41, () -> {
            h.assertTrue(fixture.providerQueries == first, "substitution must not keep probing providers");
            inventory.insert(AEItemKey.of(Items.EMERALD), 1, Actionable.MODULATE);
            fixture.run(32);
            inventory.insert(birch, 1, Actionable.MODULATE);
            fixture.run(32);
            h.assertTrue(fixture.providerQueries == first, "unrelated or insufficient alternative return stays parked");
            inventory.insert(oak, 1, Actionable.MODULATE);
            h.assertTrue(fixture.run(32) == 1, "two alternative plank types must unlock one native craft");
            h.assertTrue(fixture.disk.items.get(AEItemKey.of(Items.STICK)) == 4 && !fixture.cpu.isBusy(),
                    "native mixed-alternative recipe completed");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void idOnlyOverloadWakesForANewComponentVariant(GameTestHelper h) throws Exception {
        var captured = new ItemStack(Items.IRON_INGOT, 2);
        captured.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("encoded"));
        var variant = new ItemStack(Items.IRON_INGOT);
        variant.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("returned"));
        var sourceKey = AEItemKey.of(captured);
        var actual = AEItemKey.of(variant);
        var output = AEItemKey.of(Items.DIAMOND);
        var source = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(sourceKey, 2)), List.of(new GenericStack(output, 1))), h.getLevel());
        var parsed = new com.moakiee.ae2lt.overload.runtime.pattern.ParsedPatternDefinition(
                new com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot(
                        ResourceLocation.fromNamespaceAndPath("ae2lt", "material_wake_test"), null, null),
                List.of(new com.moakiee.ae2lt.overload.runtime.pattern.ParsedPatternInput(0, captured)),
                List.of(new com.moakiee.ae2lt.overload.runtime.pattern.ParsedPatternOutput(
                        0, new ItemStack(Items.DIAMOND), true)));
        var metadata = com.moakiee.ae2lt.overload.runtime.model.EncodedOverloadPattern.builder()
                .input(0, com.moakiee.ae2lt.overload.runtime.model.MatchMode.ID_ONLY).build();
        var details = new com.moakiee.ae2lt.overload.runtime.pattern.Ae2OverloadPatternDetails(
                AEItemKey.of(Items.PAPER),
                new com.moakiee.ae2lt.overload.runtime.pattern.OverloadPatternDetails(parsed, metadata), source);
        var fixture = new Fixture(h.getLevel(), true, List.of(details));
        fixture.externalProvider = new ICraftingProvider() {
            public List<IPatternDetails> getAvailablePatterns() { return List.of(details); }
            public boolean isBusy() { return false; }
            public boolean pushPattern(IPatternDetails p, KeyCounter[] inputs) {
                h.assertTrue(inputs[0].get(actual) == 2, "actual returned components must reach provider unchanged");
                return true;
            }
        };
        submitMaterialTest(fixture, details, Map.of(sourceKey, 2L));
        var inventory = fixture.cpu.getCraftingLogic().getInventory();
        inventory.extract(sourceKey, 2, Actionable.MODULATE);
        fixture.run(32);
        int first = fixture.providerQueries;
        for (int tick = 1; tick <= 40; tick++) h.runAfterDelay(tick, () -> fixture.run(32));
        h.runAfterDelay(41, () -> {
            h.assertTrue(fixture.providerQueries == first, "ID_ONLY missing input must not keep probing");
            inventory.insert(actual, 1, Actionable.MODULATE);
            fixture.run(32);
            h.assertTrue(fixture.providerQueries == first, "partial same-id return must remain parked");
            inventory.insert(actual, 1, Actionable.MODULATE);
            h.assertTrue(fixture.run(32) == 1, "new component variant must unlock ID_ONLY input");
            h.assertTrue(fixture.cpu.getCraftingLogic().insert(output, 1, Actionable.MODULATE) == 1,
                    "physical output accepted");
            fixture.run(32);
            h.assertTrue(!fixture.cpu.isBusy(), "ID_ONLY task completed");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void unknownCandidateChangesRefreshWithoutRepeatedExtraction(GameTestHelper h) throws Exception {
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var output = AEItemKey.of(Items.DIAMOND);
        var choices = new GenericStack[][]{{new GenericStack(iron, 1)}};
        var matches = new int[1];
        var worldAllows = new boolean[]{false};
        var details = new IPatternDetails() {
            public IInput[] getInputs() { return new IInput[]{new IInput() {
                public GenericStack[] getPossibleInputs() { return choices[0]; }
                public long getMultiplier() { return 1; }
                public boolean isValid(AEKey key, Level level) {
                    matches[0]++;
                    return worldAllows[0]
                            && Arrays.stream(choices[0]).anyMatch(option -> option.what().equals(key));
                }
                public AEKey getRemainingKey(AEKey key) { return null; }
            }}; }
            public List<GenericStack> getOutputs() { return List.of(new GenericStack(output, 1)); }
            public AEItemKey getDefinition() { return AEItemKey.of(Items.PAPER); }
        };
        var fixture = new Fixture(h.getLevel(), true, List.of(details));
        var pushes = new int[1];
        fixture.externalProvider = new ICraftingProvider() {
            public List<IPatternDetails> getAvailablePatterns() { return List.of(details); }
            public boolean isBusy() { return false; }
            public boolean pushPattern(IPatternDetails p, KeyCounter[] inputs) { pushes[0]++; return true; }
        };
        // No iron has arrived yet; gold is already held when the candidate definition later changes.
        submitMaterialTest(fixture, details, Map.of(gold, 1L));
        fixture.providerQueries = 0;
        matches[0] = 0;
        for (int tick = 1; tick <= 73; tick++) h.runAfterDelay(tick, () -> fixture.run(32));
        h.runAfterDelay(40, () -> {
            h.assertTrue(matches[0] == 0 && fixture.providerQueries == 0,
                    "safety refresh must not call native matching, extraction or providers");
            choices[0] = new GenericStack[]{new GenericStack(gold, 1)};
        });
        h.runAfterDelay(66, () -> {
            h.assertTrue(matches[0] > 0 && pushes[0] == 0,
                    "funded candidate must still obey dynamic native validity");
            worldAllows[0] = true;
        });
        h.runAfterDelay(74, () -> {
            h.assertTrue(pushes[0] == 1,
                    "candidate and world-state changes must unlock already-held material without a return");
            h.assertTrue(fixture.cpu.getCraftingLogic().insert(output, 1, Actionable.MODULATE) == 1,
                    "physical dynamic output accepted");
            fixture.run(32);
            h.assertTrue(!fixture.cpu.isBusy(), "dynamic task completed");
            h.succeed();
        });
    }

    private static void submitMaterialTest(Fixture fixture, IPatternDetails details, Map<AEKey, Long> stock) {
        var used = new KeyCounter();
        stock.forEach(used::add);
        fixture.disk.items.addAll(used);
        var plan = new CraftingPlan(details.getPrimaryOutput(), 100,
                false, false, used, new KeyCounter(), new KeyCounter(), Map.of(details, 1L));
        if (!fixture.cpu.getCraftingLogic().trySubmitJob(
                fixture.host.getGrid(), plan, IActionSource.empty(), null).successful()) {
            throw new AssertionError("material test submission failed");
        }
    }

    @GameTest(template = "empty")
    public static void asynchronousReceiptListenerCannotDispatchBeforeReceiptCompletes(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        var raw = AEItemKey.of(Items.IRON_INGOT);
        var intermediate = AEItemKey.of(Items.GOLD_INGOT);
        var output = AEItemKey.of(Items.DIAMOND);
        var first = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(raw, 1)), List.of(new GenericStack(intermediate, 1))), helper.getLevel());
        var second = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(intermediate, 1)), List.of(new GenericStack(output, 1))), helper.getLevel());
        fixture.externalProvider = new ICraftingProvider() {
            public List<IPatternDetails> getAvailablePatterns() { return List.of(first, second); }
            public boolean isBusy() { return false; }
            public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) { return true; }
        };
        var used = new KeyCounter();
        used.add(raw, 1);
        fixture.disk.items.add(raw, 1);
        var plan = new CraftingPlan(new GenericStack(output, 1), 100,
                false, false, used, new KeyCounter(), new KeyCounter(), Map.of(first, 1L, second, 1L));
        helper.assertTrue(fixture.cpu.getCraftingLogic().trySubmitJob(
                fixture.host.getGrid(), plan, IActionSource.empty(), null).successful(), "submitted chain");
        helper.assertTrue(fixture.run(32) == 1, "upstream dispatched before physical return");
        var callbacks = new int[1];
        java.util.function.Consumer<AEKey> listener = key -> {
            callbacks[0]++;
            helper.assertTrue(fixture.run(32) == 0, "receipt callback must not recursively dispatch downstream");
        };
        fixture.cpu.getCraftingLogic().addListener(listener);
        helper.assertTrue(fixture.cpu.getCraftingLogic().insert(intermediate, 1, Actionable.MODULATE) == 1,
                "physical intermediate accepted");
        fixture.cpu.getCraftingLogic().removeListener(listener);
        helper.assertTrue(callbacks[0] > 0, "receipt must actually invoke listeners");
        helper.assertTrue(fixture.run(32) == 1, "downstream runs after receipt completes");
        helper.assertTrue(fixture.cpu.getCraftingLogic().insert(output, 1, Actionable.MODULATE) == 1,
                "physical final output accepted");
        fixture.run(32);
        helper.assertTrue(!fixture.cpu.isBusy() && fixture.disk.items.get(output) == 1, "one conserved output");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void missingMaterialWaitsForRelevantSufficientInventoryChange(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        fixture.submitProcessingJob(helper.getLevel());
        var inventory = fixture.cpu.getCraftingLogic().getInventory();
        var raw = AEItemKey.of(Items.OAK_LOG);
        helper.assertTrue(inventory.extract(raw, 2, Actionable.MODULATE) == 2, "remove funded material");
        fixture.providerQueries = 0;
        helper.assertTrue(fixture.run(32) == 0, "missing material cannot dispatch");
        int firstAttempt = fixture.providerQueries;
        for (int tick = 1; tick <= 40; tick++) {
            helper.runAfterDelay(tick, () -> fixture.run(32));
        }
        helper.runAfterDelay(41, () -> {
            helper.assertTrue(fixture.providerQueries == firstAttempt,
                    "no periodic provider/extraction probes after initial attempt: " + fixture.providerQueries);
            inventory.insert(AEItemKey.of(Items.EMERALD), 1, Actionable.MODULATE);
            fixture.run(32);
            helper.assertTrue(fixture.providerQueries == firstAttempt, "unrelated inventory change must not wake");
            inventory.insert(raw, 1, Actionable.MODULATE);
            fixture.run(32);
            helper.assertTrue(fixture.providerQueries == firstAttempt, "partial receipt must remain parked");
            // The inventory hook also covers input refunds; no explicit machine-return wake call.
            inventory.insert(raw, 1, Actionable.MODULATE);
            helper.assertTrue(fixture.run(32) == 1, "sufficient refund wakes immediately");
            fixture.deliverProcessingOutputs();
            fixture.run(32);
            helper.assertTrue(!fixture.cpu.isBusy(), "woken task completes");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void busyPowerAndRejectionRetryWithoutMaterialReturns(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        fixture.submitProcessingJob(helper.getLevel());
        fixture.providerBusy = true;
        helper.assertTrue(fixture.run(32) == 0, "busy provider waits");
        helper.runAfterDelay(1, () -> {
            fixture.providerBusy = false;
            fixture.energyAvailable = false;
            helper.assertTrue(fixture.run(32) == 0, "unpowered provider waits");
        });
        helper.runAfterDelay(5, () -> {
            fixture.energyAvailable = true;
            fixture.providerRejects = true;
            helper.assertTrue(fixture.run(32) == 0, "rejected input must be refunded");
        });
        helper.runAfterDelay(10, () -> {
            fixture.providerRejects = false;
            helper.assertTrue(fixture.run(32) == 1, "cooldown must retry without any machine return");
            fixture.deliverProcessingOutputs();
            fixture.run(32);
            helper.assertTrue(!fixture.cpu.isBusy(), "retry task completes");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void globalAdapterRunsThroughActualTimeWheelCpu(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        var nativeProvider = fixture.service.getProviders(fixture.patterns.getFirst()).iterator().next();
        fixture.service.removeGlobalCraftingProvider(nativeProvider);
        var ordinary = new ICraftingProvider() {
            @Override public List<IPatternDetails> getAvailablePatterns() { return nativeProvider.getAvailablePatterns(); }
            @Override public boolean isBusy() { return nativeProvider.isBusy(); }
            @Override public boolean pushPattern(IPatternDetails pattern, KeyCounter[] input) {
                throw new AssertionError("time-wheel CPU must use the global batch adapter");
            }
        };
        var id = ResourceLocation.fromNamespaceAndPath("ae2lt_global_batch", "timewheel");
        com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapters.register(id,
                (provider, pattern, job) -> provider == ordinary
                        ? (com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider) nativeProvider : null);
        fixture.service.addGlobalCraftingProvider(ordinary);
        try {
            fixture.submitChain();
            helper.assertTrue(fixture.run(32) == 3, "three batch calls through the global adapter");
            fixture.assertFinished(helper);
        } finally {
            com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapters.unregister(id);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void automaticLoopPlansAndDispatchesOrdinaryProcessingPatterns(GameTestHelper helper) {
        runAutomaticProcessingLoop(helper, false, false);
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void automaticLoopDeliversOneMoreThanItsNetworkSeed(GameTestHelper helper) {
        runAutomaticProcessingLoop(helper, true, false);
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void neoEcoComponentPolicyAndAutomaticLoopSurviveReload(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("neoecoae")) {
            helper.succeed();
            return;
        }
        runAutomaticProcessingLoop(helper, true, true);
    }

    @GameTest(template = "empty")
    public static void cancelLoopWithFirstReturnInFlight(GameTestHelper helper) {
        runCancellation(helper, CancelAt.IN_FLIGHT);
    }

    @GameTest(template = "empty")
    public static void cancelLoopAfterFirstReturn(GameTestHelper helper) {
        runCancellation(helper, CancelAt.RETURNED);
    }

    @GameTest(template = "empty")
    public static void cancelLoopWithSeedAlreadyInFlight(GameTestHelper helper) {
        runCancellation(helper, CancelAt.RECYCLING);
    }

    @GameTest(template = "empty")
    public static void cancelLoopAfterCompleteCycle(GameTestHelper helper) {
        runCancellation(helper, CancelAt.CYCLE_END);
    }

    @GameTest(template = "empty")
    public static void cancelledLoopRestoresSeedAfterReload(GameTestHelper helper) {
        runCancellation(helper, CancelAt.RELOAD);
    }

    @GameTest(template = "empty")
    public static void cancelledLinkRecoversMultipleSeedSteps(GameTestHelper helper) {
        runCancellation(helper, CancelAt.LINK);
    }

    @GameTest(template = "empty")
    public static void cancelLoopWithTwoSeedLoans(GameTestHelper helper) {
        runCancellation(helper, CancelAt.PARALLEL);
    }

    @GameTest(template = "empty")
    public static void cancelLoopWithNetworkSeed(GameTestHelper helper) {
        runCancellation(helper, CancelAt.NETWORK);
    }

    @GameTest(template = "empty")
    public static void secondCancellationReleasesCpuBeforeLateReturn(GameTestHelper helper) {
        runCancellation(helper, CancelAt.FORCE);
    }

    @GameTest(template = "empty")
    public static void recoveryFollowsSelectedCpuInStatusMenu(GameTestHelper helper) {
        runCancellation(helper, CancelAt.MENU);
    }

    @GameTest(template = "empty")
    public static void secondCancellationReturnsHeldItemsToNetwork(GameTestHelper helper) {
        runCancellation(helper, CancelAt.FORCE_HELD);
    }

    @GameTest(template = "empty")
    public static void cancellingLoopWaitsForSplitReturns(GameTestHelper helper) {
        runCancellation(helper, CancelAt.SPLIT);
    }

    @GameTest(template = "empty")
    public static void cancellingLoopRetriesFullSeedDriveAfterReload(GameTestHelper helper) {
        runCancellation(helper, CancelAt.FULL_DRIVE);
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void automaticChainedLoopsDispatchAndRecoverMidJob(GameTestHelper helper) {
        runChainedLoops(helper, false, false);
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void automaticLoopsWithOrdinaryConversionRecoverMidJob(GameTestHelper helper) {
        runChainedLoops(helper, true, false);
    }

    @GameTest(template = "empty")
    public static void cancellationOnlyClosesTheStartedLoop(GameTestHelper helper) {
        runChainedLoops(helper, true, true);
    }

    private static void runChainedLoops(GameTestHelper helper, boolean convert, boolean cancel) {
        var level = helper.getLevel();
        var seedA = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var midA = AEItemKey.of(Items.EMERALD);
        var fuelA = AEItemKey.of(Items.COAL);
        var seedB = AEItemKey.of(Items.BLAZE_POWDER);
        var midB = AEItemKey.of(Items.MAGMA_CREAM);

        var makeA = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(seedA, 1), new GenericStack(fuelA, 1)),
                List.of(new GenericStack(midA, 2))), level);
        var recoverA = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(midA, 2)),
                List.of(new GenericStack(seedA, 3))), level);
        var plate = AEItemKey.of(Items.DIAMOND);
        var makeB = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(seedB, 1), new GenericStack(convert ? plate : seedA, 1)),
                List.of(new GenericStack(midB, 2))), level);
        var recoverB = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(midB, 2)),
                List.of(new GenericStack(seedB, 3))), level);

        var patterns = new ArrayList<>(List.of(makeA, recoverA, makeB, recoverB));
        if (convert) {
            patterns.add(PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(seedA, 1)), List.of(new GenericStack(plate, 1))), level));
        }
        var catalog = new HashMap<AEKey, List<IPatternDetails>>();
        for (var pattern : patterns) catalog.put(pattern.getPrimaryOutput().what(), List.of(pattern));
        var initial = new KeyCounter();
        initial.add(seedA, 1);
        initial.add(seedB, 1);
        initial.add(fuelA, 10);

        if (cancel) {
            var run = submitAutomaticLoop(helper, catalog, patterns, initial, new Disk(), seedB, 20);
            run.tick();
            helper.assertTrue(run.pending().get(midA) == 2, "only upstream loop started");
            run.cpu().cancelJob();
            run.flush();
            run.tick();
            helper.assertTrue(run.pending().get(seedA) == 3, "one upstream recovery");
            run.flush();
            run.tick();
            helper.assertTrue(!run.cpu().isBusy() && run.pending().isEmpty(), "no new cycle or conversion");
            var items = run.disk().items;
            helper.assertTrue(items.get(seedA) == 3 && items.get(fuelA) == 9, "one upstream batch spent");
            helper.assertTrue(items.get(seedB) == 1 && items.get(plate) == 0, "downstream loop untouched");
            helper.succeed();
            return;
        }

        runAutomaticLoopJob(helper, catalog, patterns, initial, seedB, 20, disk -> {
            helper.assertTrue(disk.items.get(plate) == 0, "no stranded conversion output");
            helper.assertTrue(disk.items.get(seedB) == 21, "seedB delivered + restored: " + disk.items.get(seedB));
            helper.assertTrue(disk.items.get(seedA) == 1, "seedA restored: " + disk.items.get(seedA));
            helper.assertTrue(disk.items.get(fuelA) == 5, "exact 5 fuelA spent: " + disk.items.get(fuelA));
            helper.assertTrue(disk.items.get(midA) == 0 && disk.items.get(midB) == 0, "no stranded intermediates");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void automaticByproductLoopDispatchesAndRecoversMidJob(GameTestHelper helper) {
        var level = helper.getLevel();
        var seed = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var target = AEItemKey.of(Items.DIAMOND);
        var mid = AEItemKey.of(Items.EMERALD);
        var fuel = AEItemKey.of(Items.COAL);

        var make = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(seed, 1), new GenericStack(fuel, 1)),
                List.of(new GenericStack(target, 1), new GenericStack(mid, 2))), level);
        var recycle = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(mid, 2)),
                List.of(new GenericStack(seed, 2))), level);

        var catalog = Map.of(target, List.of(make), seed, List.of(recycle));
        var initial = new KeyCounter();
        initial.add(seed, 1);
        initial.add(fuel, 10);

        runAutomaticLoopJob(helper, catalog, List.of(make, recycle), initial, target, 5, disk -> {
            helper.assertTrue(disk.items.get(target) == 5, "5 diamonds delivered: " + disk.items.get(target));
            helper.assertTrue(disk.items.get(seed) == 6, "1 startup + 5 net seeds: " + disk.items.get(seed));
            helper.assertTrue(disk.items.get(fuel) == 5, "exact 5 fuel spent: " + disk.items.get(fuel));
            helper.assertTrue(disk.items.get(mid) == 0, "no stranded mid byproduct: " + disk.items.get(mid));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void automaticFluidLoopDispatchesAndRecoversMidJob(GameTestHelper helper) {
        var level = helper.getLevel();
        var water = AEFluidKey.of(Fluids.WATER);
        var lava = AEFluidKey.of(Fluids.LAVA);
        var fuel = AEItemKey.of(Items.COAL);

        var heat = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(water, 1000), new GenericStack(fuel, 1)),
                List.of(new GenericStack(lava, 2000))), level);
        var cool = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(lava, 1000)),
                List.of(new GenericStack(water, 1000))), level);

        var catalog = Map.of(lava, List.of(heat), water, List.of(cool));
        var initial = new KeyCounter();
        initial.add(water, 1000);
        initial.add(fuel, 10);

        runAutomaticLoopJob(helper, catalog, List.of(heat, cool), initial, lava, 5000, disk -> {
            helper.assertTrue(disk.items.get(lava) == 5000, "5000mB lava delivered: " + disk.items.get(lava));
            helper.assertTrue(disk.items.get(water) == 1000, "1000mB water seed restored: " + disk.items.get(water));
            helper.assertTrue(disk.items.get(fuel) == 5, "exact 5 coal spent: " + disk.items.get(fuel));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void automaticComponentVariantLoopDispatchesAndRecoversMidJob(GameTestHelper helper) {
        var level = helper.getLevel();
        var namedSeedStack = new ItemStack(Items.PRISMARINE_CRYSTALS);
        namedSeedStack.set(DataComponents.CUSTOM_NAME, Component.literal("Charged Crystal"));
        var namedMidStack = new ItemStack(Items.EMERALD);
        namedMidStack.set(DataComponents.CUSTOM_NAME, Component.literal("Charged Shard"));
        var namedSeed = AEItemKey.of(namedSeedStack);
        var namedMid = AEItemKey.of(namedMidStack);
        var plainSeed = AEItemKey.of(Items.PRISMARINE_CRYSTALS);
        var fuel = AEItemKey.of(Items.COAL);

        var charge = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(namedSeed, 1), new GenericStack(fuel, 1)),
                List.of(new GenericStack(namedMid, 2))), level);
        var recover = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(namedMid, 2)),
                List.of(new GenericStack(namedSeed, 3))), level);

        var catalog = Map.of(namedMid, List.of(charge), namedSeed, List.of(recover));
        var initial = new KeyCounter();
        initial.add(namedSeed, 1);
        initial.add(plainSeed, 10);
        initial.add(fuel, 10);

        runAutomaticLoopJob(helper, catalog, List.of(charge, recover), initial, namedSeed, 6, disk -> {
            helper.assertTrue(disk.items.get(namedSeed) == 7, "1 seed + 6 crafted: " + disk.items.get(namedSeed));
            helper.assertTrue(disk.items.get(plainSeed) == 10, "plain distractor untouched: " + disk.items.get(plainSeed));
            helper.assertTrue(disk.items.get(fuel) == 7, "exact 3 fuel spent: " + disk.items.get(fuel));
            helper.assertTrue(disk.items.get(namedMid) == 0, "no stranded namedMid: " + disk.items.get(namedMid));
        });
    }

    private static void runAutomaticLoopJob(
            GameTestHelper helper,
            Map<? extends AEKey, List<IPatternDetails>> catalog,
            List<IPatternDetails> patterns,
            KeyCounter initialStock,
            AEKey target,
            long amount,
            java.util.function.Consumer<Disk> verify) {
        var run = submitAutomaticLoop(helper, catalog, patterns, initialStock, new Disk(), target, amount);
        var logic = run.cpu().getCraftingLogic();
        var saved = new CompoundTag();
        helper.onEachTick(() -> {
            if (!run.pending().isEmpty() && saved.isEmpty()) {
                logic.writeToNBT(saved, helper.getLevel().registryAccess());
                logic.readFromNBT(saved, helper.getLevel().registryAccess());
                helper.assertTrue(logic.hasJob(), "restored while in flight");
            }
            run.flush();
            run.tick();
            if (!logic.hasJob()) {
                helper.assertTrue(!saved.isEmpty(), "exercised NBT save/reload mid-job");
                verify.accept(run.disk());
                helper.succeed();
            }
        });
    }

    private record LoopRun(TimeWheelCraftingCPU cpu, Disk disk, KeyCounter pending,
                           IEnergyService energy, CraftingService service) {
        void tick() {
            cpu.getCraftingLogic().tickCraftingLogic(energy, service, 32, Long.MAX_VALUE);
        }

        void flush() {
            for (var entry : pending) {
                long accepted = cpu.getCraftingLogic().insert(entry.getKey(), entry.getLongValue(), Actionable.MODULATE);
                disk.items.add(entry.getKey(), entry.getLongValue() - accepted);
            }
            pending.clear();
        }
    }

    private static LoopRun submitAutomaticLoop(
            GameTestHelper helper, Map<? extends AEKey, List<IPatternDetails>> catalog,
            List<IPatternDetails> patterns, KeyCounter initialStock, Disk drive, AEKey target, long amount) {
        var level = helper.getLevel();
        var disk = new Disk();
        for (var entry : initialStock) disk.items.add(entry.getKey(), entry.getLongValue());
        var network = new appeng.me.storage.NetworkStorage();
        network.mount(0, disk);
        var storage = proxy(IStorageService.class, Map.of("getInventory", network, "getCachedInventory", disk.items));
        var values = new HashMap<String, Object>();
        values.put("getStorageService", storage);
        var grid = loopGrid(values);
        var energy = (IEnergyService) Proxy.newProxyInstance(IEnergyService.class.getClassLoader(),
                new Class<?>[]{IEnergyService.class}, (p, method, args) ->
                        method.getName().equals("extractAEPower") ? args[0] : defaultValue(method.getReturnType()));
        values.put("getEnergyService", energy);
        var pending = new KeyCounter();
        var provider = new ICraftingProvider() {
            @Override public List<IPatternDetails> getAvailablePatterns() { return patterns; }
            @Override public boolean isBusy() { return false; }
            @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                for (var out : details.getOutputs()) {
                    pending.add(out.what(), out.amount());
                }
                return true;
            }
        };
        var service = new CraftingService(grid, storage, energy) {
            @Override public java.util.Collection<IPatternDetails> getCraftingFor(AEKey key) {
                return catalog.getOrDefault(key, List.of());
            }
            @Override public Iterable<ICraftingProvider> getProviders(IPatternDetails details) {
                return provider.getAvailablePatterns().contains(details) ? List.of(provider) : List.of();
            }
        };
        values.put("getCraftingService", service);
        var controller = new TianshuSupercomputerControllerBlockEntity(BlockPos.ZERO,
                ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get().defaultBlockState()) {
            @Override public boolean isCpuActive() { return true; }
            @Override public IGrid getGrid() { return grid; }
            @Override public void markCpuDirty() {}
            @Override public KeyCounter reusableSeedSnapshot() { return drive.items; }
            @Override public long extractReusableSeed(AEKey key, long count, Actionable mode) {
                return drive.extract(key, count, mode, IActionSource.empty());
            }
            @Override public KeyCounter extractReusableSeedVariants(AEKey key, long count,
                    java.util.function.Predicate<AEKey> accepts, Actionable mode) {
                var extracted = new KeyCounter();
                if (accepts.test(key)) extracted.add(key, extractReusableSeed(key, count, mode));
                return extracted;
            }
            @Override public long insertReusableSeed(AEKey key, long count, Actionable mode) {
                return drive.insert(key, count, mode, IActionSource.empty());
            }
        };
        controller.setLevel(level);
        var port = new TianshuSupercomputerPortBlockEntity(BlockPos.ZERO.above(),
                ModBlocks.TIANSHU_SUPERCOMPUTER_PORT.get().defaultBlockState()) {
            @Override public IGrid getGrid() { return grid; }
            @Override public boolean isLinkActive() { return true; }
            @Override public TianshuSupercomputerControllerBlockEntity getController() { return controller; }
            @Override public BlockPos getControllerPos() { return BlockPos.ZERO; }
        };
        port.setLevel(level);
        values.put("getActiveMachines", Set.of(port));
        port.setAutoLoopSettings(new AutoLoopSettings(true, 64, true));

        var plan = planAutomaticLoop(helper, grid, target, amount);
        var cpu = new TimeWheelCraftingCPU(controller, Long.MAX_VALUE, 31, Long.MAX_VALUE, false);
        var result = cpu.getCraftingLogic().trySubmitJob(grid, plan, IActionSource.empty(), null);
        helper.assertTrue(result.successful(), "submit automatic loop " + result);
        return new LoopRun(cpu, disk, pending, energy, service);
    }

    static LoopCraftingPlan planAutomaticLoop(GameTestHelper helper, IGrid grid, AEKey target, long amount) {
        var request = new PlanningRequest(helper.getLevel(), grid.getCraftingService(),
                new NetworkCraftingSimulationState(grid.getStorageService(), null),
                target, amount, null, null);
        var context = new PlanningAttemptContext() {
            public long deadlineNanos() { return Long.MAX_VALUE; }
            public void checkpoint() {}
            public void report(PlanningDiagnosticSnapshot snapshot) {}
        };
        var engine = ThunderboltV2PlanningEngine.INSTANCE;
        try (var session = engine.createSession(request, engine.capture(grid, request), context)) {
            var attempt = session.attempt(amount, false, context);
            helper.assertTrue(attempt.plan() != null, "automatic plan " + attempt.simulationFallback());
            session.finish(attempt.plan(), context);
            return (LoopCraftingPlan) LoopCraftingPlan.wrapIfNeeded(
                    attempt.plan(), PlanningMetadataStore.take(attempt.plan()));
        }
    }

    private enum CancelAt {
        IN_FLIGHT, RETURNED, RECYCLING, CYCLE_END, RELOAD, LINK, PARALLEL, NETWORK, FORCE, FORCE_HELD, MENU, SPLIT, FULL_DRIVE
    }

    private static void runCancellation(GameTestHelper helper, CancelAt stage) {
        var level = helper.getLevel();
        var seed = AEItemKey.of(Items.IRON_INGOT);
        var target = AEItemKey.of(Items.GOLD_INGOT);
        var middle = AEItemKey.of(Items.COPPER_INGOT);
        var make = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(seed, 2)), List.of(new GenericStack(target, 3))), level);
        var recycle = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(stage == CancelAt.LINK ? middle : target, 2)),
                List.of(new GenericStack(seed, 2))), level);
        var catalog = new HashMap<AEKey, List<IPatternDetails>>();
        catalog.put(target, List.of(make));
        catalog.put(seed, List.of(recycle));
        if (stage == CancelAt.LINK) {
            catalog.put(middle, List.of(PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(target, 1)), List.of(new GenericStack(middle, 1))), level)));
        }
        int sets = stage == CancelAt.PARALLEL ? 2 : 1;
        int reserve = stage == CancelAt.PARALLEL ? 2 : 0;
        var drive = new Disk();
        var stock = new KeyCounter();
        (stage == CancelAt.NETWORK ? stock : drive.items).add(seed, 2L * sets + reserve);
        var run = submitAutomaticLoop(helper, catalog, catalog.values().stream().flatMap(List::stream).toList(),
                stock, drive, target, 10);
        var logic = run.cpu().getCraftingLogic();
        helper.assertTrue(drive.items.get(seed) == reserve, "only smart reserve remains");
        run.disk().beforeExtract = () -> helper.fail("recovery extracted extra stock from ME");
        run.tick();
        helper.assertTrue(run.pending().get(target) == 3L * sets, "first batch dispatched");
        if (stage == CancelAt.RETURNED || stage == CancelAt.RECYCLING || stage == CancelAt.CYCLE_END) {
            run.flush();
            if (stage != CancelAt.RETURNED) {
                run.tick();
                helper.assertTrue(run.pending().get(seed) == 2, "recycling already dispatched");
                if (stage == CancelAt.CYCLE_END) run.flush();
            }
        }
        if (stage == CancelAt.MENU) {
            cancelViaStatusMenu(helper, run.cpu());
        } else if (stage == CancelAt.LINK) {
            logic.getLastLink().cancel();
            run.tick();
        } else {
            run.cpu().cancelJob();
        }
        if (stage == CancelAt.RELOAD) {
            var saved = new CompoundTag();
            logic.writeToNBT(saved, level.registryAccess());
            logic.readFromNBT(saved, level.registryAccess());
            helper.assertTrue(run.cpu().getDisplayedOutput() == null, "cancelled order stays hidden");
        }
        if (stage != CancelAt.CYCLE_END && stage != CancelAt.MENU) {
            helper.assertTrue(logic.isSoftCancelling(), "recovery active");
        }
        if (stage == CancelAt.SPLIT) {
            helper.assertTrue(logic.insert(target, 1, Actionable.MODULATE) == 1, "first unit returned");
            run.pending().remove(target, 1);
            run.tick();
            helper.assertTrue(run.pending().get(seed) == 0 && logic.isSoftCancelling(), "incomplete batch waits");
        }
        if (stage == CancelAt.FULL_DRIVE) {
            drive.remainingCapacity = 1;
            run.flush();
            run.tick();
            run.flush();
            helper.assertTrue(drive.items.get(seed) == 1 && logic.isSoftCancelling(), "one seed awaiting space");
            var saved = new CompoundTag();
            logic.writeToNBT(saved, level.registryAccess());
            logic.readFromNBT(saved, level.registryAccess());
            drive.remainingCapacity = 1;
        }
        boolean forced = stage == CancelAt.FORCE || stage == CancelAt.FORCE_HELD || stage == CancelAt.MENU;
        if (forced && stage != CancelAt.MENU) {
            if (stage == CancelAt.FORCE_HELD) {
                run.flush();
            } else {
                for (int tick = 0; tick < 20; tick++) run.tick();
            }
            helper.assertTrue(logic.isSoftCancelling(), "wait for late return");
            run.cpu().cancelJob();
            helper.assertTrue(!run.cpu().isBusy(), "second cancel immediately releases CPU");
        }
        for (int step = 0; step < 5; step++) {
            run.flush();
            run.tick();
            helper.assertTrue(run.pending().get(target) == 0, "no new production after cancellation");
        }
        helper.assertTrue(!run.cpu().isBusy(), "recovery completed");
        helper.assertTrue(drive.items.get(seed) == (stage == CancelAt.NETWORK || forced ? 0 : 2L * sets + reserve),
                "drive seed balance " + drive.items.get(seed));
        helper.assertTrue(run.disk().items.get(seed) == (stage == CancelAt.NETWORK ? 2 : 0), "ME seed balance");
        helper.assertTrue(run.disk().items.get(target) == (forced ? 3 : sets), "surplus in ME");
        helper.assertTrue(run.disk().items.get(middle) == 0, "no stranded intermediate");
        helper.succeed();
    }

    private static void runAutomaticProcessingLoop(GameTestHelper helper, boolean orderSeed,
                                                    boolean componentPolicy) {
        var level = helper.getLevel();
        var seed = AEItemKey.of(Items.IRON_INGOT);
        var target = AEItemKey.of(Items.GOLD_INGOT);
        var make = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(seed, 2)), List.of(new GenericStack(target, 3))), level);
        var recycle = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(target, 1)), List.of(new GenericStack(seed, 1))), level);
        var catalog = Map.of(target, List.of(make), seed, List.of(recycle));
        var disk = new Disk();
        disk.items.add(seed, 2);
        var network = new appeng.me.storage.NetworkStorage();
        network.mount(0, disk);
        var storage = proxy(IStorageService.class, Map.of("getInventory", network, "getCachedInventory", disk.items));
        var values = new HashMap<String, Object>();
        values.put("getStorageService", storage);
        var grid = loopGrid(values);
        var energy = (IEnergyService) Proxy.newProxyInstance(IEnergyService.class.getClassLoader(),
                new Class<?>[]{IEnergyService.class}, (p, method, args) ->
                        method.getName().equals("extractAEPower") ? args[0] : defaultValue(method.getReturnType()));
        values.put("getEnergyService", energy);
        var pending = new KeyCounter();
        var provider = new ICraftingProvider() {
            @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(make, recycle); }
            @Override public boolean isBusy() { return false; }
            @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                var output = details.getPrimaryOutput();
                pending.add(output.what(), output.amount());
                return true;
            }
        };
        var fuzzyItems = new java.util.HashSet<ResourceLocation>();
        var service = new CraftingService(grid, storage, energy) {
            // Override the optional ECOCraftingNetworkSettings hook without linking its types.
            public Set<ResourceLocation> neoecoae$getFuzzyPlanningItemIds() { return fuzzyItems; }

            @Override public java.util.Collection<IPatternDetails> getCraftingFor(AEKey key) {
                return catalog.getOrDefault(key, List.of());
            }
            @Override public Iterable<ICraftingProvider> getProviders(IPatternDetails details) {
                // Let the real service unwrap any NeoEco policy before querying physical providers.
                return provider.getAvailablePatterns().contains(details) ? List.of(provider) : super.getProviders(details);
            }
        };
        values.put("getCraftingService", service);
        var controller = new TianshuSupercomputerControllerBlockEntity(BlockPos.ZERO,
                ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get().defaultBlockState()) {
            @Override public boolean isCpuActive() { return true; }
            @Override public IGrid getGrid() { return grid; }
            @Override public void markCpuDirty() {}
        };
        controller.setLevel(level);
        var port = new TianshuSupercomputerPortBlockEntity(BlockPos.ZERO.above(),
                ModBlocks.TIANSHU_SUPERCOMPUTER_PORT.get().defaultBlockState()) {
            @Override public IGrid getGrid() { return grid; }
            @Override public boolean isLinkActive() { return true; }
            @Override public TianshuSupercomputerControllerBlockEntity getController() { return controller; }
            @Override public BlockPos getControllerPos() { return BlockPos.ZERO; }
        };
        port.setLevel(level);
        values.put("getActiveMachines", Set.of(port));
        int amount = orderSeed ? 1 : 10;
        var request = new PlanningRequest(level, service, new NetworkCraftingSimulationState(storage, null),
                orderSeed ? seed : target, amount, null, IActionSource::empty);
        var engine = ThunderboltV2PlanningEngine.INSTANCE;
        helper.assertTrue(engine.capture(grid, request) == null, "disabled by default");
        port.setAutoLoopSettings(new AutoLoopSettings(true, 64, true));
        controller.getTimeWheelCraftingCpuPool().reconfigure(4096, 31, Long.MAX_VALUE, false);
        var preferred = new TianshuSupercomputerControllerBlockEntity(BlockPos.ZERO.east(),
                ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get().defaultBlockState()) {
            @Override public boolean isCpuActive() { return true; }
            @Override public IGrid getGrid() { return grid; }
            @Override public void markCpuDirty() {}
            @Override public int getPriority() { return 100; }
            @Override public CpuSelectionMode getSelectionMode() {
                return orderSeed ? CpuSelectionMode.PLAYER_ONLY : CpuSelectionMode.ANY;
            }
        };
        preferred.setLevel(level);
        preferred.getTimeWheelCraftingCpuPool().reconfigure(orderSeed ? 4096 : 1, 31, Long.MAX_VALUE, false);
        var preferredPort = new TianshuSupercomputerPortBlockEntity(BlockPos.ZERO.east().above(),
                ModBlocks.TIANSHU_SUPERCOMPUTER_PORT.get().defaultBlockState()) {
            @Override public IGrid getGrid() { return grid; }
            @Override public boolean isLinkActive() { return true; }
            @Override public TianshuSupercomputerControllerBlockEntity getController() { return preferred; }
            @Override public BlockPos getControllerPos() { return preferred.getBlockPos(); }
        };
        preferredPort.setLevel(level);
        preferredPort.setAutoLoopSettings(new AutoLoopSettings(true, 64, true));
        values.put("getActiveMachines", Set.of(port, preferredPort));
        var context = new PlanningAttemptContext() {
            public long deadlineNanos() { return Long.MAX_VALUE; }
            public void checkpoint() {}
            public void report(PlanningDiagnosticSnapshot snapshot) {}
        };
        var cpu = new TimeWheelCraftingCPU(controller, Long.MAX_VALUE, 31, Long.MAX_VALUE, false);
        var logic = cpu.getCraftingLogic();
        if (componentPolicy) fuzzyItems.add(ResourceLocation.parse("minecraft:iron_ingot"));
        var captured = engine.capture(grid, request);
        fuzzyItems.clear(); // later network edits must not affect the submitted job
        try (var session = engine.createSession(request, captured, context)) {
            var attempt = session.attempt(amount, false, context);
            helper.assertTrue(attempt.plan() != null, "automatic plan " + attempt.simulationFallback());
            var plan = (LoopCraftingPlan) LoopCraftingPlan.wrapIfNeeded(attempt.plan());
            if (componentPolicy) {
                helper.assertTrue(plan.restrictions().stream()
                                .filter(ClosedLoopPatternDetails.class::isInstance)
                                .map(ClosedLoopPatternDetails.class::cast)
                                .flatMap(loop -> loop.memberPatterns().stream())
                                .anyMatch(member -> member instanceof FuzzyPatternInputs fuzzy
                                        && fuzzy.acceptsSameIdVariants(0)),
                        "the iron input keeps its captured component policy inside the loop");
            }
            helper.assertTrue(plan.canRunOn(controller) && !plan.canRunOn(preferred),
                    orderSeed ? "machine request skips player-only host" : "skip host with one byte free");
            port.setAutoLoopSettings(AutoLoopSettings.DEFAULT);
            helper.assertTrue(!plan.canRunOn(controller), "stale preview rejected");
            port.setAutoLoopSettings(new AutoLoopSettings(true, 64));
            helper.assertTrue(!plan.canRunOn(controller), "switching modes invalidates an old preview");
            port.setAutoLoopSettings(new AutoLoopSettings(true, 64, true));
            helper.assertTrue(plan.canRunOn(controller), "matching host accepts both members");
            disk.items.remove(seed, 1);
            var stale = logic.trySubmitJob(grid, plan, IActionSource.empty(), null);
            helper.assertTrue(!stale.successful() && !logic.hasJob(), "another request spent one seed after preview");
            helper.assertTrue(disk.items.get(seed) == 1, "failed submission leaves remaining seed in ME");
            disk.items.add(seed, 1);
            var result = logic.trySubmitJob(grid, plan, IActionSource.empty(), null);
            helper.assertTrue(result.successful(), "submit automatic processing loop " + result);
        }
        var saved = new CompoundTag();
        helper.onEachTick(() -> {
            if (!pending.isEmpty() && saved.isEmpty()) {
                logic.writeToNBT(saved, level.registryAccess());
                logic.readFromNBT(saved, level.registryAccess());
                helper.assertTrue(logic.hasJob(), "restored while first processing return is in flight");
            }
            for (var entry : pending) {
                long accepted = logic.insert(entry.getKey(), entry.getLongValue(), Actionable.MODULATE);
                disk.items.add(entry.getKey(), entry.getLongValue() - accepted);
            }
            pending.clear();
            logic.tickCraftingLogic(energy, service, 32, Long.MAX_VALUE);
            if (!logic.hasJob()) {
                helper.assertTrue(!saved.isEmpty(), "exercised the saved execution members");
                helper.assertTrue(disk.items.get(target) == (orderSeed ? 0 : amount), "net order delivered");
                helper.assertTrue(disk.items.get(seed) == (orderSeed ? 3 : 2),
                        "ME retains the startup seeds plus any ordered gain");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty")
    public static void sharedClosedLoopSeedReturnsBetweenBatchesInSameTick(GameTestHelper helper) throws Exception {
        runSeedTest(helper, false, 2);
    }

    @GameTest(template = "empty")
    public static void concreteSeedSinglePushReturnsAfterItsLedgerCommit(GameTestHelper helper) throws Exception {
        runSeedTest(helper, true, 4);
    }

    private static void runSeedTest(GameTestHelper helper, boolean alternatives, int expectedDispatches) throws Exception {
        var recipe = new CatalystPattern(alternatives);
        var fixture = new Fixture(helper.getLevel(), true, List.of(recipe));
        var seed = AEItemKey.of(Items.EMERALD);
        var consumer = UUID.randomUUID();
        var seedAmount = new KeyCounter();
        seedAmount.add(seed, 1);
        var task = new ExecuteLoopPattern(recipe, consumer, seedAmount, seedAmount, Map.of(consumer, seedAmount));
        var used = new KeyCounter();
        used.add(seed, 1);
        used.add(AEItemKey.of(Items.REDSTONE), 4);
        fixture.disk.items.add(seed, 1);
        fixture.disk.items.add(AEItemKey.of(Items.REDSTONE), 4);
        var plan = new CraftingPlan(new GenericStack(AEItemKey.of(Items.DIAMOND), 4), 100,
                false, false, used, new KeyCounter(), new KeyCounter(), Map.of(task, 4L));
        var result = fixture.cpu.getCraftingLogic().trySubmitJob(fixture.host.getGrid(), plan, IActionSource.empty(), null);
        helper.assertTrue(result.successful(), "seed task submitted");
        helper.assertTrue(fixture.run(32) == expectedDispatches, "seed must return before next dispatch");
        helper.assertTrue(!fixture.cpu.getCraftingLogic().hasJob(), "seed task completed");
        helper.assertTrue(fixture.disk.items.get(AEItemKey.of(Items.DIAMOND)) == 4, "four produced outputs");
        helper.assertTrue(fixture.returnedSeeds.get(seed) == 1, "exactly one private seed returned");
        helper.assertTrue(fixture.disk.items.get(seed) == 0, "seed remains private");
        helper.assertTrue(!fixture.cpu.isBusy(), "no seed or return remains stranded");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void storageCallbackCannotReenterDispatchOrDrain(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        fixture.submitChain();
        fixture.disk.beforeInsert = () -> helper.assertTrue(fixture.run(32) == 0, "recursive dispatch rejected");
        fixture.run(32);
        fixture.assertFinished(helper);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void threeLayerBatchChainCompletesWithoutAdvancingTick(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        fixture.submitChain();
        long tick = helper.getLevel().getGameTime();
        int operations = fixture.run(32);
        helper.assertTrue(operations == 3, "one batch dispatch per layer: " + operations);
        fixture.assertFinished(helper);
        helper.assertTrue(helper.getLevel().getGameTime() == tick, "execution must stay in one tick");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ordinaryPushPathAlsoCompletesInOneTick(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), false);
        fixture.submitChain();
        helper.assertTrue(fixture.run(32) == 8, "ordinary pushes charge all eight copies");
        fixture.assertFinished(helper);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lastDispatchBudgetStillDrainsItsReturn(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        fixture.submitChain();
        helper.assertTrue(fixture.run(1) == 1, "exactly one dispatch");
        helper.assertTrue(fixture.cpu.getCraftingLogic().getInventory().list.get(AEItemKey.of(Items.OAK_PLANKS)) == 8,
                "last-budget return already available inside CPU");
        helper.assertTrue(fixture.disk.items.get(AEItemKey.of(Items.OAK_PLANKS)) == 0,
                "intermediate output does not pass through network storage");
        helper.assertTrue(fixture.cluster.threadsInFlight() == 0, "matrix has no five-tick pending output");
        helper.runAfterDelay(1, () -> {
            fixture.run(32);
            fixture.assertFinished(helper);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void blockedFinalOutputSurvivesSaveAndReload(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        fixture.submitChain();
        fixture.disk.blocked = true;
        fixture.run(32);
        helper.assertTrue(!fixture.cpu.getCraftingLogic().hasJob(), "physical production completed");
        helper.assertTrue(fixture.cpu.isBusy(), "undelivered physical items keep the CPU alive");
        var data = new CompoundTag();
        fixture.cpu.getCraftingLogic().writeToNBT(data, helper.getLevel().registryAccess());
        helper.assertTrue(data.contains("deferredDeliveryRemainders"), "blocked direct outputs persisted");
        var restored = new TimeWheelCraftingCPU(fixture.host, Long.MAX_VALUE, 31, Long.MAX_VALUE, false);
        restored.getCraftingLogic().readFromNBT(data, helper.getLevel().registryAccess());
        helper.assertTrue(restored.getCraftingLogic().isCantStoreItems(), "loaded blocked output reports storage failure immediately");
        var items = new KeyCounter();
        restored.getCraftingLogic().getAllItems(items);
        helper.assertTrue(items.get(AEItemKey.of(Items.LADDER)) == 6, "reopened status includes buffered ladders");
        helper.assertTrue(restored.getCraftingLogic().getStored(AEItemKey.of(Items.LADDER)) == 6,
                "loaded status has the exact buffered ladder quantity");
        fixture.disk.blocked = false;
        restored.getCraftingLogic().tickCraftingLogic(fixture.energy, fixture.service);
        helper.assertTrue(fixture.disk.items.get(AEItemKey.of(Items.LADDER)) == 6, "all six ladders delivered once");
        helper.assertTrue(fixture.disk.items.get(AEItemKey.of(Items.STICK)) == 2, "surplus sticks preserved");
        helper.assertTrue(!restored.isBusy(), "restored CPU drains fully");
        helper.assertTrue(!restored.getCraftingLogic().isCantStoreItems(), "loaded storage warning clears after recovery");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void blockedDirectOutputUpdatesTheNativeCraftingMenu(GameTestHelper helper) throws Exception {
        runStorageStatusMenuTest(helper, false);
    }

    @GameTest(template = "empty")
    public static void blockedProcessingOutputUpdatesTheNativeCraftingMenu(GameTestHelper helper) throws Exception {
        runStorageStatusMenuTest(helper, true);
    }

    private static void cancelViaStatusMenu(GameTestHelper helper, TimeWheelCraftingCPU cpu) {
        var packets = new ArrayList<appeng.core.network.ClientboundPacket>();
        var player = recordingPlayer(helper, packets);
        class Monitor extends CraftingStatusMenu {
            Monitor() {
                super(27, player.getInventory(), null);
                setValidMenu(true);
            }
            void select(ICraftingCPU selected) {
                setCPU(selected);
                cpuList = new CraftingCpuList(List.of(new CraftingCpuListEntry(getSelectedCpuSerial(),
                        1024, 1, null, CpuSelectionMode.ANY, null, 0, 0)));
            }
        }
        var menu = new Monitor();
        var receiver = new Monitor();
        var state = (SeedRecoveryMenuState) receiver;
        var other = new net.pedroksl.advanced_ae.common.cluster.AdvCraftingCPU(null, UUID.randomUUID(), 1024) {
            int cancellations;
            @Override public void cancelJob() { cancellations++; }
            @Override public CpuSelectionMode getSelectionMode() { return CpuSelectionMode.ANY; }
        };
        try {
            menu.select(cpu);
            menu.cancelCrafting();
            menu.broadcastChanges();
            syncMenuFields(packets, receiver, helper.getLevel());
            helper.assertTrue(state.ae2lt$isRecoveringSeeds(), "first cancel synchronizes recovery");

            packets.clear();
            menu.select(other);
            menu.broadcastChanges();
            syncMenuFields(packets, receiver, helper.getLevel());
            helper.assertTrue(!state.ae2lt$isRecoveringSeeds(), "other CPU clears recovery");
            menu.cancelCrafting();
            helper.assertTrue(other.cancellations == 1 && cpu.getCraftingLogic().isSoftCancelling(),
                    "cancelling the other CPU leaves recovery running");

            packets.clear();
            menu.select(cpu);
            menu.broadcastChanges();
            syncMenuFields(packets, receiver, helper.getLevel());
            helper.assertTrue(state.ae2lt$isRecoveringSeeds(), "reselecting the CPU restores recovery");
            packets.clear();
            menu.cancelCrafting();
            menu.broadcastChanges();
            syncMenuFields(packets, receiver, helper.getLevel());
            helper.assertTrue(!state.ae2lt$isRecoveringSeeds() && !cpu.isBusy() && other.cancellations == 1,
                    "second cancel only ends the selected recovery");
        } finally {
            menu.removed(player);
        }
    }

    private static void runStorageStatusMenuTest(GameTestHelper helper, boolean processing) throws Exception {
        var fixture = new Fixture(helper.getLevel(), true);
        if (processing) fixture.submitProcessingJob(helper.getLevel());
        else fixture.submitChain();
        fixture.disk.blocked = true;
        fixture.run(32);
        if (processing) fixture.deliverProcessingOutputs();
        helper.assertTrue(!fixture.cpu.getCraftingLogic().hasJob() && fixture.cpu.isBusy(),
                "completed production keeps the CPU visible until all output is stored");

        var packets = new java.util.ArrayList<appeng.core.network.ClientboundPacket>();
        var player = recordingPlayer(helper, packets);
        var menu = new StatusMenu(player.getInventory());
        var receivingMenu = new StatusMenu(player.getInventory());
        menu.select(fixture.cpu);
        try {
            menu.broadcastChanges();
            helper.assertTrue(menu.isCantStoreItems(), "native menu reports storage failure on completion");
            syncMenuFields(packets, receivingMenu, helper.getLevel());
            helper.assertTrue(receivingMenu.isCantStoreItems(), "storage warning is synchronized to the client fields");
            var status = readStatus(packets, helper.getLevel());
            helper.assertTrue(status.isFullStatus(), "opening completed CPU sends full status");
            assertStoredOutput(helper, status, Items.LADDER, 6);
            assertStoredOutput(helper, status, Items.STICK, 2);

            packets.clear();
            menu.select(null);
            menu.broadcastChanges();
            helper.assertTrue(!menu.isCantStoreItems(), "leaving blocked CPU clears its warning");
            syncMenuFields(packets, receivingMenu, helper.getLevel());
            helper.assertTrue(!receivingMenu.isCantStoreItems(), "selection change clears synchronized warning");
            helper.assertTrue(readStatus(packets, helper.getLevel()).getEntries().isEmpty(), "selection change clears old rows");
            packets.clear();
            menu.select(fixture.cpu);
            menu.broadcastChanges();
            helper.assertTrue(menu.isCantStoreItems(), "reselecting blocked CPU restores its warning");
            status = readStatus(packets, helper.getLevel());
            assertStoredOutput(helper, status, Items.LADDER, 6);
            long ladderSerial = status.getEntries().stream()
                    .filter(entry -> AEItemKey.of(Items.LADDER).equals(entry.getWhat()))
                    .findFirst().orElseThrow().getSerial();

            packets.clear();
            fixture.disk.blocked = false;
            fixture.disk.remainingCapacity = 2;
            fixture.run(32);
            menu.broadcastChanges();
            helper.assertTrue(menu.isCantStoreItems(), "partial recovery retains storage warning");
            status = readStatus(packets, helper.getLevel());
            helper.assertTrue(!status.isFullStatus(), "open menu receives incremental quantity update");
            var remainder = status.getEntries().stream()
                    .filter(entry -> entry.getSerial() == ladderSerial).findFirst().orElseThrow();
            helper.assertTrue(remainder.getStoredAmount() == 4, "open menu sees four remaining ladders");

            packets.clear();
            fixture.disk.remainingCapacity = Long.MAX_VALUE;
            fixture.run(32);
            menu.broadcastChanges();
            helper.assertTrue(!menu.isCantStoreItems(), "storage warning clears after full recovery");
            syncMenuFields(packets, receivingMenu, helper.getLevel());
            helper.assertTrue(!receivingMenu.isCantStoreItems(), "warning removal is synchronized to client fields");
            status = readStatus(packets, helper.getLevel());
            helper.assertTrue(status.getEntries().size() == 2 && status.getEntries().stream().allMatch(entry -> entry.isDeleted()),
                    "both drained rows are removed from the open menu");
            fixture.assertFinished(helper);
        } finally {
            menu.removed(player);
        }
        helper.succeed();
    }

    private static void assertStoredOutput(GameTestHelper helper, appeng.menu.me.crafting.CraftingStatus status,
                                           net.minecraft.world.item.Item item, long amount) {
        var entry = status.getEntries().stream().filter(row -> AEItemKey.of(item).equals(row.getWhat()))
                .findFirst().orElseThrow();
        helper.assertTrue(entry.getStoredAmount() == amount && entry.getActiveAmount() == 0 && entry.getPendingAmount() == 0,
                "completed output is displayed as stored inventory: " + item);
    }

    private static appeng.menu.me.crafting.CraftingStatus readStatus(
            List<appeng.core.network.ClientboundPacket> packets, ServerLevel level) {
        var packet = packets.stream().filter(appeng.core.network.clientbound.CraftingStatusPacket.class::isInstance)
                .map(appeng.core.network.clientbound.CraftingStatusPacket.class::cast).findFirst().orElseThrow();
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        try {
            packet.write(buffer);
            return appeng.core.network.clientbound.CraftingStatusPacket.decode(buffer).status();
        } finally {
            buffer.release();
        }
    }

    private static net.minecraft.server.level.ServerPlayer recordingPlayer(GameTestHelper helper,
            List<appeng.core.network.ClientboundPacket> packets) {
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "StorageStatus"));
        new net.minecraft.server.network.ServerGamePacketListenerImpl(helper.getLevel().getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),
                player, net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {
                if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof appeng.core.network.ClientboundPacket payload) {
                    packets.add(payload);
                }
            }
        };
        return player;
    }

    private static void syncMenuFields(List<appeng.core.network.ClientboundPacket> packets,
                                       appeng.menu.AEBaseMenu menu, ServerLevel level) {
        var packet = packets.stream().filter(appeng.core.network.clientbound.GuiDataSyncPacket.class::isInstance)
                .map(appeng.core.network.clientbound.GuiDataSyncPacket.class::cast).findFirst().orElseThrow();
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(
                io.netty.buffer.Unpooled.wrappedBuffer(packet.syncData()), level.registryAccess());
        try {
            menu.receiveServerSyncData(buffer);
        } finally {
            buffer.release();
        }
    }

    private static final class StatusMenu extends appeng.menu.me.crafting.CraftingCPUMenu {
        StatusMenu(net.minecraft.world.entity.player.Inventory inventory) {
            super(TYPE, 27, inventory, null);
            setValidMenu(true);
        }
        void select(TimeWheelCraftingCPU cpu) { setCPU(cpu); }
    }

    private static final class Fixture {
        final Disk disk = new Disk();
        final appeng.me.storage.NetworkStorage network = new appeng.me.storage.NetworkStorage();
        final KeyCounter processingOutputs = new KeyCounter();
        ICraftingProvider externalProvider;
        int providerQueries;
        boolean providerBusy, providerRejects;
        boolean energyAvailable = true;
        final KeyCounter returnedSeeds = new KeyCounter();
        final IEnergyService energy;
        final CraftingService service;
        final TimeWheelCraftingCpuHost host;
        final TimeWheelCraftingCPU cpu;
        final MatrixCraftingCluster cluster;
        final List<IPatternDetails> patterns;

        Fixture(ServerLevel level, boolean batch) throws Exception {
            this(level, batch, null);
        }

        Fixture(ServerLevel level, boolean batch, List<IPatternDetails> customPatterns) throws Exception {
            patterns = customPatterns != null ? customPatterns : List.of(
                    pattern(level, "oak_planks", new ItemStack(Items.OAK_PLANKS, 4),
                            Map.of(0, new ItemStack(Items.OAK_LOG))),
                    pattern(level, "stick", new ItemStack(Items.STICK, 4),
                            Map.of(0, new ItemStack(Items.OAK_PLANKS), 3, new ItemStack(Items.OAK_PLANKS))),
                    pattern(level, "ladder", new ItemStack(Items.LADDER, 3),
                            Map.of(0, new ItemStack(Items.STICK), 2, new ItemStack(Items.STICK),
                                    3, new ItemStack(Items.STICK), 4, new ItemStack(Items.STICK),
                                    5, new ItemStack(Items.STICK), 6, new ItemStack(Items.STICK),
                                    8, new ItemStack(Items.STICK))));
            energy = (IEnergyService) Proxy.newProxyInstance(IEnergyService.class.getClassLoader(),
                    new Class<?>[]{IEnergyService.class}, (p, method, args) ->
                            method.getName().equals("extractAEPower")
                                    ? (energyAvailable ? args[0] : 0D) : defaultValue(method.getReturnType()));
            network.mount(0, disk);
            var storage = proxy(IStorageService.class, Map.of("getInventory", network, "getCachedInventory", disk.items));
            var gridValues = new HashMap<String, Object>();
            gridValues.put("getStorageService", storage);
            gridValues.put("getEnergyService", energy);
            var grid = proxy(IGrid.class, gridValues);
            var matrixHost = new CraftingCoreHost() {
                @Override public long getGameTime() { return level.getGameTime(); }
                @Override public boolean isRemoved() { return false; }
                @Override public boolean isConnected() { return true; }
                @Override public long insertToNetwork(AEKey key, long amount) {
                    throw new AssertionError("direct matrix chain must not use delayed network delivery");
                }
                @Override public void spawnToWorld(AEKey key, long amount) { throw new AssertionError("lost output"); }
            };
            var units = new MatrixCraftCore() {
                @Override public List<MatrixCraftingUnit> craftingUnits() {
                    return List.of(MatrixCraftingUnit.stableCore(), MatrixCraftingUnit.t2Threader());
                }
            };
            cluster = new MatrixCraftingCluster(() -> true, List.of(() -> patterns), List.of(units),
                    matrixHost, new MolecularCopyAssembler(level), new CraftingCoreRegistry(), MatrixCraftingEnergy.UNLIMITED);
            var controller = new MatrixControllerBlockEntity(BlockPos.ZERO,
                    ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER.get().defaultBlockState());
            var clusterField = MatrixControllerBlockEntity.class.getDeclaredField("cluster");
            clusterField.setAccessible(true);
            clusterField.set(controller, cluster);
            // World/structure discovery is outside this fixture; execute through the real controller.
            class MatrixProvider implements IBatchCraftingProvider, DeferredCraftingProvider {
                @Override public List<IPatternDetails> getAvailablePatterns() { return patterns; }
                @Override public boolean isBusy() { return controller.isMatrixBusy(); }
                @Override public long getBatchCapacity(IPatternDetails details) {
                    return batch ? controller.getBatchCapacity(details) : 0L;
                }
                @Override public BatchDispatchMode getBatchDispatchMode(IPatternDetails details) {
                    return controller.getBatchDispatchMode();
                }
                @Override public boolean supportsSharedBatchInputs() { return true; }
                @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long maxCraft) {
                    return controller.pushBatch(details, inputs, maxCraft);
                }
                @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long maxCraft,
                                                BatchJobView job) {
                    var returns = job instanceof DeferredCraftingProvider.Job deferred
                            ? deferred.deferredOutputSink() : null;
                    return controller.pushBatch(details, inputs, maxCraft, returns);
                }
                @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs, OutputSink returns) {
                    return controller.pushPattern(details, inputs, returns);
                }
                @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    return controller.pushPattern(details, inputs);
                }
            }
            var matrixProvider = new MatrixProvider();
            service = new CraftingService(grid, storage, energy) {
                @Override public Iterable<ICraftingProvider> getProviders(IPatternDetails details) {
                    providerQueries++;
                    return List.of(externalProvider != null ? externalProvider : matrixProvider);
                }
            };
            gridValues.put("getCraftingService", service);
            host = new TimeWheelCraftingCpuHost() {
                @Override public boolean isCpuActive() { return true; }
                @Override public IGrid getGrid() { return grid; }
                @Override public IActionSource getActionSource() { return IActionSource.empty(); }
                @Override public Level getLevel() { return level; }
                @Override public void markCpuDirty() { }
                @Override public Component getDisplayName() { return Component.literal("Deferred test CPU"); }
                @Override public long insertReusableSeed(AEKey key, long amount, Actionable mode) {
                    if (mode == Actionable.MODULATE) returnedSeeds.add(key, amount);
                    return amount;
                }
            };
            cpu = new TimeWheelCraftingCPU(host, Long.MAX_VALUE, 31, Long.MAX_VALUE, false);
            network.mount(Integer.MAX_VALUE, new MEStorage() {
                @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                    return cpu.getCraftingLogic().insert(key, amount, mode);
                }
                @Override public Component getDescription() { return Component.literal("Test CPU return routing"); }
            });
        }

        void submitProcessingJob(ServerLevel level) {
            var pattern = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(AEItemKey.of(Items.OAK_LOG), 2)),
                    List.of(new GenericStack(AEItemKey.of(Items.LADDER), 6),
                            new GenericStack(AEItemKey.of(Items.STICK), 2))), level);
            externalProvider = new ICraftingProvider() {
                @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
                @Override public boolean isBusy() { return providerBusy; }
                @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
                    if (providerRejects) return false;
                    if (inputs[0].get(AEItemKey.of(Items.OAK_LOG)) != 2) {
                        throw new AssertionError("processing recipe must receive both logs");
                    }
                    for (var output : details.getOutputs()) processingOutputs.add(output.what(), output.amount());
                    return true;
                }
            };
            var used = new KeyCounter();
            used.add(AEItemKey.of(Items.OAK_LOG), 2);
            disk.items.add(AEItemKey.of(Items.OAK_LOG), 2);
            var plan = new CraftingPlan(new GenericStack(AEItemKey.of(Items.LADDER), 6), 100,
                    false, false, used, new KeyCounter(), new KeyCounter(), Map.of(pattern, 1L));
            var result = cpu.getCraftingLogic().trySubmitJob(host.getGrid(), plan, IActionSource.empty(), null);
            if (!result.successful()) throw new AssertionError("processing submission failed: " + result);
        }

        void deliverProcessingOutputs() {
            for (var output : processingOutputs) {
                long accepted = network.insert(output.getKey(), output.getLongValue(), Actionable.MODULATE, IActionSource.empty());
                if (accepted != output.getLongValue()) throw new AssertionError("processing output left in machine");
            }
            processingOutputs.clear();
        }

        void submitChain() {
            var used = new KeyCounter();
            used.add(AEItemKey.of(Items.OAK_LOG), 2);
            disk.items.add(AEItemKey.of(Items.OAK_LOG), 2);
            var plan = new CraftingPlan(new GenericStack(AEItemKey.of(Items.LADDER), 6), 100,
                    false, false, used, new KeyCounter(), new KeyCounter(),
                    Map.of(patterns.get(0), 2L, patterns.get(1), 4L, patterns.get(2), 2L));
            var result = cpu.getCraftingLogic().trySubmitJob(host.getGrid(), plan, IActionSource.empty(), null);
            if (!result.successful()) throw new AssertionError("submission failed: " + result);
        }

        int run(int budget) {
            return cpu.getCraftingLogic().tickCraftingLogic(energy, service, budget, Long.MAX_VALUE)
                    .successfulDispatches();
        }

        void assertFinished(GameTestHelper helper) {
            helper.assertTrue(!cpu.getCraftingLogic().hasJob(), "chain completed");
            helper.assertTrue(disk.items.get(AEItemKey.of(Items.LADDER)) == 6, "six real crafted ladders");
            helper.assertTrue(disk.items.get(AEItemKey.of(Items.STICK)) == 2, "two surplus sticks");
            helper.assertTrue(cluster.threadsInFlight() == 0, "no matrix outputs left buffered");
            helper.assertTrue(!cpu.isBusy(), "no CPU state stranded");
        }
    }

    /** Deterministic test recipe with one reusable catalyst, also exercising actual-key seed dispatch. */
    private static final class CatalystPattern implements IMolecularAssemblerSupportedPattern,
            SharedBatchInputPattern, BatchCopyLimitPattern, ISeedPreservingCraftingTask,
            CraftingTaskPersistenceDefinition, ClosedLoopBatchPatternDetails {
        private final UUID group = UUID.randomUUID();
        private final boolean alternatives;
        private final AEItemKey seed = AEItemKey.of(Items.EMERALD);
        CatalystPattern(boolean alternatives) { this.alternatives = alternatives; }
        @Override public IInput[] getInputs() {
            return new IInput[]{input(seed, true), input(AEItemKey.of(Items.REDSTONE), false)};
        }
        private IInput input(AEItemKey key, boolean catalyst) {
            return new IInput() {
                @Override public GenericStack[] getPossibleInputs() {
                    return catalyst && alternatives
                            ? new GenericStack[]{new GenericStack(key, 1), new GenericStack(AEItemKey.of(Items.AMETHYST_SHARD), 1)}
                            : new GenericStack[]{new GenericStack(key, 1)};
                }
                @Override public long getMultiplier() { return 1; }
                @Override public boolean isValid(AEKey actual, Level level) {
                    return Arrays.stream(getPossibleInputs()).anyMatch(candidate -> candidate.what().equals(actual));
                }
                @Override public AEKey getRemainingKey(AEKey actual) { return catalyst ? actual : null; }
            };
        }
        @Override public List<GenericStack> getOutputs() { return List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1)); }
        @Override public AEItemKey getDefinition() { return AEItemKey.of(Items.PAPER); }
        @Override public void fillCraftingGrid(KeyCounter[] inputs, CraftingGridAccessor grid) {
            for (int slot = 0; slot < inputs.length; slot++) {
                for (var entry : inputs[slot]) {
                    if (entry.getLongValue() > 0) {
                        grid.set(slot, ((AEItemKey) entry.getKey()).toStack());
                        entry.setValue(entry.getLongValue() - 1);
                        break;
                    }
                }
            }
        }
        @Override public ItemStack assemble(CraftingInput input, Level level) { return new ItemStack(Items.DIAMOND); }
        @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
            var remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
            remaining.set(0, input.getItem(0).copy());
            return remaining;
        }
        @Override public boolean isItemValid(int slot, AEItemKey key, Level level) { return true; }
        @Override public boolean isSlotEnabled(int slot) { return slot < 2; }
        @Override public boolean isSharedBatchInput(int slot, AEKey key) { return slot == 0; }
        @Override public long maxBatchCopies() { return 2; }
        @Override public UUID reusableSeedGroupId() { return group; }
        @Override public Set<AEKey> reusableSeedCycleKeys() { return Set.of(seed); }
        @Override public boolean hasSingleSeedInputPerMember() { return true; }
        @Override public AEItemKey craftingTaskPersistenceDefinition() { return getDefinition(); }
    }

    private static IPatternDetails pattern(ServerLevel level, String id, ItemStack output,
                                            Map<Integer, ItemStack> slots) {
        return pattern(level, id, output, slots, false);
    }

    private static IPatternDetails pattern(ServerLevel level, String id, ItemStack output,
                                            Map<Integer, ItemStack> slots, boolean substitute) {
        var raw = level.getRecipeManager().byKey(ResourceLocation.withDefaultNamespace(id)).orElseThrow();
        var holder = new RecipeHolder<>(raw.id(), (CraftingRecipe) raw.value());
        var inputs = new ItemStack[9];
        Arrays.fill(inputs, ItemStack.EMPTY);
        slots.forEach((slot, stack) -> inputs[slot] = stack);
        return PatternDetailsHelper.decodePattern(
                PatternDetailsHelper.encodeCraftingPattern(holder, inputs, output, substitute, substitute), level);
    }

    private static final class Disk implements MEStorage {
        final KeyCounter items = new KeyCounter();
        boolean blocked;
        Runnable beforeInsert = () -> {};
        Runnable beforeExtract = () -> {};
        long remainingCapacity = Long.MAX_VALUE;
        @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (blocked) return 0;
            long accepted = Math.min(amount, remainingCapacity);
            if (mode == Actionable.MODULATE) {
                beforeInsert.run();
                items.add(key, accepted);
                remainingCapacity -= accepted;
            }
            return accepted;
        }
        @Override public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (mode == Actionable.MODULATE) beforeExtract.run();
            long taken = Math.min(amount, items.get(key));
            if (mode == Actionable.MODULATE) items.remove(key, taken);
            return taken;
        }
        @Override public void getAvailableStacks(KeyCounter out) {
            for (var entry : items) out.add(entry.getKey(), entry.getLongValue());
        }
        @Override public Component getDescription() { return Component.literal("Deferred return test storage"); }
    }

    private static IGrid loopGrid(Map<String, Object> values) {
        // Automatic loops discover the active ports by machine class, including fully allocated CPUs.
        values.put("getMachineClasses", List.of(TianshuSupercomputerPortBlockEntity.class));
        values.put("getMachineNodes", List.of());
        return proxy(IGrid.class, values);
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0D;
        if (type == Optional.class) return Optional.empty();
        return null;
    }

    private static <T> T proxy(Class<T> type, Map<String, Object> values) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (type == IGrid.class && method.getName().equals("getMachines")) {
                        // This grid only contains the active ports. Other machine types have an empty set.
                        var active = (Set<?>) values.getOrDefault("getActiveMachines", Set.of());
                        return active.stream().filter(((Class<?>) args[0])::isInstance)
                                .collect(java.util.stream.Collectors.toUnmodifiableSet());
                    }
                    return values.containsKey(method.getName())
                            ? values.get(method.getName()) : defaultValue(method.getReturnType());
                }));
    }
}
