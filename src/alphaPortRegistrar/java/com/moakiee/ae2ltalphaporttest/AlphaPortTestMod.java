package com.moakiee.ae2ltalphaporttest;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity;
import com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.moakiee.ae2lt.lightning.LightningProtectionGameTests;
import com.moakiee.ae2lt.logic.provider.ProviderOrderedInputGameTests;
import com.moakiee.ae2lt.logic.provider.ProviderReturnGameTests;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.*;

/** 26.1 registration for the unchanged main regression scenarios. */
@Mod(AlphaPortTestMod.MODID)
public final class AlphaPortTestMod {
    public static final String MODID = "ae2lt_alpha_port_test";
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(BuiltInRegistries.TEST_FUNCTION, MODID);
    private static final List<Spec> TESTS = new ArrayList<>();
    static {
        add("arc_catalog_and_stand", "arc", 100, AlphaPortTestMod::arcCatalogAndStand);
        add("weather_lightning_ritual", "lightning", 100,
                LightningProtectionGameTests::weatherLightningTriggersNaturalRecipe);
        add("lightning_recipe_protection", "lightning", 100,
                LightningProtectionGameTests::protectsRecipeInputsAndOutputs);
        add("lightning_protection_cooldown", "lightning", 100,
                LightningProtectionGameTests::protectionOutlastsTransformLock);
        add("provider_returns", "returns", 100,
                h -> ProviderReturnGameTests.checkReturns(h, false));
        add("extended_provider_returns", "returns", 100,
                h -> ProviderReturnGameTests.checkReturns(h, true));
        add("adaptive_grid_card", "provider_grid", 100, ProviderOrderedInputGameTests::adaptiveSwitchAndCardOnlyInvalidateTheirOwnGrid);
        add("adaptive_grid_merge_split", "provider_grid", 140, ProviderOrderedInputGameTests::adaptiveSwitchFollowsLiveGridMergeAndSplit);
        add("wireless_budget_retry", "provider_grid", 160, ProviderOrderedInputGameTests::exhaustedWirelessBudgetDefersWithoutTakingInputs);
        add("adjacent_single", "ordered", 160, ProviderOrderedInputGameTests::adjacentSingle);
        add("adjacent_batch", "ordered", 160, ProviderOrderedInputGameTests::adjacentBatch);
        add("wireless_single", "ordered", 160, ProviderOrderedInputGameTests::wirelessSingle);
        add("wireless_batch", "ordered", 160, ProviderOrderedInputGameTests::wirelessBatch);
        add("adjacent_immediate", "ordered", 160, ProviderOrderedInputGameTests::adjacentImmediate);
        add("wireless_immediate", "ordered", 160, ProviderOrderedInputGameTests::wirelessImmediate);
        add("wireless_next_tick", "ordered", 160, ProviderOrderedInputGameTests::wirelessNextTick);
        add("wireless_slow", "ordered", 160, ProviderOrderedInputGameTests::wirelessSlow);
        add("adjacent_slow", "ordered", 160, ProviderOrderedInputGameTests::adjacentSlow);
        for (int delay : new int[] {5, 6, 9, 11, 21, 99, 101}) {
            int timeout = delay < 99 ? 160 : 280;
            add("adjacent_retry_" + delay, "ordered", timeout,
                    helper -> ProviderOrderedInputGameTests.retryBoundary(helper, false, delay));
            add("wireless_retry_" + delay, "ordered", timeout,
                    helper -> ProviderOrderedInputGameTests.retryBoundary(helper, true, delay));
        }
        add("adjacent_blocked", "ordered", 520, ProviderOrderedInputGameTests::adjacentBlocked);
        add("wireless_blocked", "ordered", 520, ProviderOrderedInputGameTests::wirelessBlocked);
        add("partial_second_input_matches_vanilla", "ordered", 160, ProviderOrderedInputGameTests::partialSecondInputMatchesVanilla);
        add("item_only_target_must_not_take_prefix_of_fluid_pattern", "ordered", 100, ProviderOrderedInputGameTests::itemOnlyTargetMustNotTakePrefixOfFluidPattern);
        add("casting_table", "ordered_mods", 600, ProviderOrderedInputGameTests::castingTable);
        add("casting_basin", "ordered_mods", 1000, ProviderOrderedInputGameTests::castingBasin);
        add("barrel_clay", "ordered_mods", 160, ProviderOrderedInputGameTests::barrelClay);
        add("barrel_clay_item_listed_first", "ordered_mods", 160, ProviderOrderedInputGameTests::barrelClayItemListedFirst);
        add("adjacent_compressor_receives_every_tick", "ordered_mods", 180, ProviderOrderedInputGameTests::adjacentCompressorReceivesEveryTick);
        add("wireless_compressor_receives_every_tick", "ordered_mods", 180, ProviderOrderedInputGameTests::wirelessCompressorReceivesEveryTick);
        add("adjacent_neutron_batch", "ordered_mods", 500, ProviderOrderedInputGameTests::adjacentNeutronBatch);
        add("wireless_neutron_batch", "ordered_mods", 500, ProviderOrderedInputGameTests::wirelessNeutronBatch);
        add("adjacent_quantum_batch", "ordered_mods", 1300, ProviderOrderedInputGameTests::adjacentQuantumBatch);
        add("wireless_quantum_batch", "ordered_mods", 1300, ProviderOrderedInputGameTests::wirelessQuantumBatch);
        add("adjacent_quantum_single", "ordered_mods", 180, ProviderOrderedInputGameTests::adjacentQuantumSingle);
        add("wireless_quantum_single", "ordered_mods", 180, ProviderOrderedInputGameTests::wirelessQuantumSingle);
        add("large_factory_t4_neoeco_batch_receipt", "large_factory", 300,
                com.moakiee.ae2lt.machine.largeoverload.LargeFactoryBatchGameTests::unlimitedT4AcceptsLargeBatchesWhileStillChargingRealResources);
        add("large_factory_native_ledger", "large_factory", 100,
                com.moakiee.ae2lt.machine.largeoverload.LargeFactoryNativeGameTests::ledgerKeepsNativeKeysLongAmountsAndExclusiveOwnership);
        add("large_factory_native_transactions_and_removal", "large_factory", 100,
                com.moakiee.ae2lt.machine.largeoverload.LargeFactoryNativeGameTests::processCoreCapabilityHonorsTransactionsAndRemoval);
        add("large_factory_native_value_io_migration", "large_factory", 100,
                com.moakiee.ae2lt.machine.largeoverload.LargeFactoryNativeGameTests::processCoreValueIoMigratesOldSlotCount);
        add("phase_lock_energy_snapshot", "phase_lock", 100,
                com.moakiee.ae2lt.debug.PhaseLockCreativeRecoveryGameTests::lockedArmorPublishesDisplayOnlyEnergy);
        add("phase_lock_allows_swimming_input", "phase_lock", 100,
                com.moakiee.ae2lt.debug.PhaseLockCreativeRecoveryGameTests::phaseLockAllowsSwimmingInput);
        add("phase_lock_empty_armor_survives_creative_projection_echo", "phase_lock", 100,
                com.moakiee.ae2lt.debug.PhaseLockCreativeRecoveryGameTests::emptyArmorSurvivesCreativeProjectionEcho);
        add("phase_lock_creative_echo_protection_preserves_real_edits", "phase_lock", 100,
                com.moakiee.ae2lt.debug.PhaseLockCreativeRecoveryGameTests::creativeEchoProtectionPreservesRealEdits);
        add("overload_parallel_recipe_large_counts", "recipe_sync", 100, com.moakiee.ae2lt.debug.OverloadProcessingRecipeSyncGameTests::parallelMachineResultsKeepLargeCounts);
        add("overload_programmatic_recipe_login_sync", "recipe_sync", 100, com.moakiee.ae2lt.debug.OverloadProcessingRecipeSyncGameTests::programmaticRecipesSurviveLoginSync);
        add("overload_datapack_recipe_large_counts", "recipe_sync", 100, com.moakiee.ae2lt.debug.OverloadProcessingRecipeSyncGameTests::datapackRecipesKeepLargeResults);
        add("overload_invalid_recipe_results_rejected", "recipe_sync", 100, com.moakiee.ae2lt.debug.OverloadProcessingRecipeSyncGameTests::invalidDatapackResultsAreRejected);
        add("overload_kubejs_recipe_login_sync", "recipe_sync", 100, com.moakiee.ae2lt.debug.OverloadProcessingRecipeSyncGameTests::kubeJsRecipesSurviveLoginSync);
        add("wireless_terminals_accept_fe", "wireless_binding", 100, com.moakiee.ae2lt.debug.TianshuWirelessChargingGameTests::wirelessTerminalsAcceptFe);
        add("wireless_access_point_binding", "wireless_binding", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::wirelessAccessPointBinding);
        add("upload_wired_full_target_retains_encoded_pattern", "upload", 150, com.moakiee.ae2lt.debug.TianshuPatternUploadGameTests::wiredFullTargetRetainsEncodedPattern);
        add("upload_wireless_full_target_retains_encoded_pattern", "upload", 150, com.moakiee.ae2lt.debug.TianshuPatternUploadGameTests::wirelessFullTargetRetainsEncodedPattern);
        add("clprobe_matrix", "clprobe", 300, helper -> { try { com.moakiee.ae2lt.debug.TianshuClosedLoopPublishProbeGameTests.publishViaMatrix(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("clprobe_publish", "clprobe", 200, helper -> { try { com.moakiee.ae2lt.debug.TianshuClosedLoopPublishProbeGameTests.publish(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("seed_reconcile_through_real_controller_and_me_network", "seed", 200, helper -> { try { com.moakiee.ae2lt.debug.TianshuSeedRefillGameTests.reconcileThroughRealControllerAndMeNetwork(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("quantum_pattern_menu_survives_stale_bridge", "quantum", 100, helper -> { try { com.moakiee.ae2lt.debug.TianshuQuantumBridgeGameTests.patternMenuSurvivesStaleBridge(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("quantum_crafting_menu_survives_stale_bridge", "quantum", 100, helper -> { try { com.moakiee.ae2lt.debug.TianshuQuantumBridgeGameTests.craftingMenuSurvivesStaleBridge(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("quantum_status_and_connection_refresh_discard_stale_bridge", "quantum", 100, helper -> { try { com.moakiee.ae2lt.debug.TianshuQuantumBridgeGameTests.statusAndConnectionRefreshDiscardStaleBridge(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("quantum_real_bridge_rebuild_and_wireless_crafting", "quantum", 240, helper -> { try { com.moakiee.ae2lt.debug.TianshuQuantumBridgeGameTests.realBridgeRebuildAndWirelessCrafting(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("quantum_real_bridge_loss_falls_back_to_local_access_point", "quantum", 140, helper -> { try { com.moakiee.ae2lt.debug.TianshuQuantumBridgeGameTests.realBridgeLossFallsBackToLocalAccessPoint(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("railgun_charged_percentages_are_ordinary_damage_and_never_double_apply", "railgun", 100, helper -> { try { com.moakiee.ae2lt.logic.railgun.RailgunCombatGameTests.chargedPercentagesAreOrdinaryDamageAndNeverDoubleApply(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("railgun_modes_modules_and_settings_stay_independent", "railgun", 100, helper -> { try { com.moakiee.ae2lt.logic.railgun.RailgunCombatGameTests.modesModulesAndSettingsStayIndependent(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("railgun_real_me_beam_pays_ehv_and_honors_continuous_damage", "railgun", 160, helper -> { try { com.moakiee.ae2lt.logic.railgun.RailgunCombatGameTests.realMeBeamPaysEhvAndHonorsContinuousDamage(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_optional_recipe_data_and_codecs", "fluid", 100, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.optionalRecipeDataAndCodecs(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_same_catalyst_different_fluids_select_correct_output", "fluid", 100, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.sameCatalystDifferentFluidsSelectCorrectOutput(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_legacy_water2048", "fluid", 1000, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.legacyWater2048(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_fluxite2048", "fluid", 1000, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.fluxite2048(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_uranium2048", "fluid", 1000, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.uranium2048(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_time_crystal2048", "fluid", 1000, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.timeCrystal2048(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_saved_cycle_waits_for_fluid_and_output", "fluid", 300, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.savedCycleWaitsForFluidAndOutput(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_changed_recipe_fluid_does_not_strand_saved_cycle", "fluid", 100, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.changedRecipeFluidDoesNotStrandSavedCycle(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("fluid_normal_still_requires_energy_and_lightning", "fluid", 400, helper -> { try { com.moakiee.ae2lt.blockentity.CrystalCatalyzerFluidGameTests.normalStillRequiresEnergyAndLightning(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("appgen_ignix_catalysis", "appgen", 100, com.moakiee.ae2lt.debug.AppGenProcessorGameTests::ignixCatalysisFollowsAvailableAppGenItems);
        add("appgen_ignix_synthesis", "appgen", 100, helper -> { try { com.moakiee.ae2lt.debug.AppGenProcessorGameTests.ignixSynthesisPreservesUpstreamReaction(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("appgen_ignix_duplication", "appgen", 100, helper -> { try { com.moakiee.ae2lt.debug.AppGenProcessorGameTests.ignixDuplicationPreservesUpstreamReaction(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("appgen_origination_processor_loads_matches_and_syncs_only_with_app_gen", "appgen", 100, helper -> { try { com.moakiee.ae2lt.debug.AppGenProcessorGameTests.originationProcessorLoadsMatchesAndSyncsOnlyWithAppGen(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("appgen_ember_synthesis_preserves_upstream_reaction", "appgen", 100, helper -> { try { com.moakiee.ae2lt.debug.AppGenProcessorGameTests.emberSynthesisPreservesUpstreamReaction(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("appgen_ember_duplication_preserves_upstream_reaction", "appgen", 100, helper -> { try { com.moakiee.ae2lt.debug.AppGenProcessorGameTests.emberDuplicationPreservesUpstreamReaction(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("appgen_ember_charging_preserves_upstream_reaction", "appgen", 100, helper -> { try { com.moakiee.ae2lt.debug.AppGenProcessorGameTests.emberChargingPreservesUpstreamReaction(helper); } catch (Exception e) { throw new RuntimeException(e); } });
        add("jei_wireless_craft_missing", "jei", 200, com.moakiee.ae2lt.debug.JeiWirelessSupplyGameTests::craftMissingIngredient);
        add("jei_wireless_supply", "jei", 200, com.moakiee.ae2lt.debug.JeiWirelessSupplyGameTests::supplyAndNativeTransfer);
        add("workstation_workstations", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::workstations);
        add("cell_workbench_client_sync", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::cellWorkbenchClientSync);
        add("smart_tree_and_variants", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::smartTreeAndVariants);
        add("smart_empty_branches", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::smartEmptyBranches);
        add("smart_tree_moves", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::smartTreeMoves);
        add("smart_legacy_and_corruption", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::smartLegacyAndCorruption);
        add("wireless_offline_supply", "workstation", 80, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::wirelessOfflineSupply);
        add("wireless_supply_migrates_settings_only", "workstation", 80, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::wirelessSupplyMigratesSettingsOnly);
        add("wireless_migrate_full_supply_list", "workstation", 80, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::wirelessMigrateFullSupplyList);
        add("immediate_mouse_supply", "workstation", 140, com.moakiee.ae2lt.debug.SupplyActionGameTests::immediateMouseSupply);
        add("immediate_offhand_shift_click", "workstation", 140, com.moakiee.ae2lt.debug.SupplyActionGameTests::immediateOffhandShiftClick);
        add("ten_totems_one_tick", "workstation", 140, com.moakiee.ae2lt.debug.SupplyActionGameTests::tenTotemsOneTick);
        add("refill_on_actual_use", "workstation", 140, com.moakiee.ae2lt.debug.SupplyActionGameTests::refillOnActualUse);
        add("exact_and_fuzzy_return_actual_key", "workstation", 140, com.moakiee.ae2lt.debug.SupplyActionGameTests::exactAndFuzzyReturnActualKey);
        add("independent_masks_and_filter_priority", "workstation", 140, com.moakiee.ae2lt.debug.SupplyActionGameTests::independentMasksAndFilterPriority);
        add("fluid_rule_uses_only_marked_slots", "workstation", 140, com.moakiee.ae2lt.debug.SupplyFluidGameTests::fluidRuleUsesOnlyMarkedSlots);
        add("supply_whole_buckets_only", "workstation", 140, com.moakiee.ae2lt.debug.SupplyFluidGameTests::supplyWholeBucketsOnly);
        add("supply_fluid_escrow_survives_retry", "workstation", 140, com.moakiee.ae2lt.debug.SupplyFluidGameTests::supplyFluidEscrowSurvivesRetry);
        add("workstation_cell_workbench", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::cellWorkbench);
        add("workstation_native_anvil_callbacks", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::nativeAnvilCallbacks);
        add("workstation_wireless", "workstation", 100, com.moakiee.ae2lt.debug.TianshuCraftingGameTests::wireless);
        add("workstation_shared_workstations_invalidate_other_viewers", "workstation", 100, com.moakiee.ae2lt.debug.TianshuWorkCraftingGameTests::sharedWorkstationsInvalidateOtherViewers);
        add("workstation_wireless_workstations_survive_item_save_and_reload", "workstation", 100, com.moakiee.ae2lt.debug.TianshuWorkCraftingGameTests::wirelessWorkstationsSurviveItemSaveAndReload);
        add("workstation_wired_part_saves_and_drops_only_real_inputs", "workstation", 100, com.moakiee.ae2lt.debug.TianshuWorkCraftingGameTests::wiredPartSavesAndDropsOnlyRealInputs);
        add("workstation_manual_inputs_persist_across_close", "workstation", 100, com.moakiee.ae2lt.debug.TianshuWorkCraftingGameTests::manualInputsPersistAcrossClose);
        add("workstation_ae2_click_parity", "workstation", 100, com.moakiee.ae2lt.debug.TianshuWorkCraftingGameTests::ae2ClickParity);
        add("workstation_work_input_and_result_boundaries", "workstation", 100, com.moakiee.ae2lt.debug.TianshuWorkCraftingGameTests::workInputAndResultBoundaries);
        add("workstation_smithing_and_anvil_batch_callbacks", "workstation", 100, com.moakiee.ae2lt.debug.TianshuWorkCraftingGameTests::smithingAndAnvilBatchCallbacks);
        add("transaction_network_extraction", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::transactionalExtractionUsesLiveNetworkAcrossConfiguredSlots);
        add("transaction_rollback_nested_commit", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::transactionalRollbackAndNestedCommitKeepOwnership);
        add("transaction_shared_capacity_power", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::transactionsReserveSharedCapacityAndPower);
        add("normal_passive_input_flushes_with_automatic_io_disabled", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::normalPassiveInputFlushesWithAutomaticIoDisabled);
        add("wireless_passive_input_flushes_with_no_remote_connections", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::wirelessPassiveInputFlushesWithNoRemoteConnections);
        add("rejecting_network_retains_input_through_save_reload_and_recovery", "blockentity", 180, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::rejectingNetworkRetainsInputThroughSaveReloadAndRecovery);
        add("finite_buffer_backpressure_filter_and_removal_conserve_items", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::finiteBufferBackpressureFilterAndRemovalConserveItems);
        add("partially_full_cell_retains_remainder_across_reload_and_capacity_recovery", "blockentity", 180, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::partiallyFullCellRetainsRemainderAcrossReloadAndCapacityRecovery);
        add("energy_charged_once_and_inactive_grid_rejects_input", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::energyChargedOnceAndInactiveGridRejectsInput);
        add("fluids_persist_and_network_reentry_is_rejected_while_gui_remains_immediate", "blockentity", 160, com.moakiee.ae2lt.blockentity.OverloadedInterfacePassiveInputGameTests::fluidsPersistAndNetworkReentryIsRejectedWhileGuiRemainsImmediate);
        add("recipe_mining_and_loot_are_registered", "block", 100, com.moakiee.ae2lt.block.OverloadAlloyAnvilGameTests::recipeMiningAndLootAreRegistered);
        add("native_menu_honors_callbacks_and_xp_without_alloy_wear", "block", 100, com.moakiee.ae2lt.block.OverloadAlloyAnvilGameTests::nativeMenuHonorsCallbacksAndXpWithoutAlloyWear);
        add("unsupported_anvils_fall_and_keep_all_four_facings", "block", 100, com.moakiee.ae2lt.block.OverloadAlloyAnvilGameTests::unsupportedAnvilsFallAndKeepAllFourFacings);
        add("support_prevents_falling_until_removed", "block", 100, com.moakiee.ae2lt.block.OverloadAlloyAnvilGameTests::supportPreventsFallingUntilRemoved);
        add("heavy_impact_hurts_entities_without_destroying_alloy_and_survives_reload", "block", 100, com.moakiee.ae2lt.block.OverloadAlloyAnvilGameTests::heavyImpactHurtsEntitiesWithoutDestroyingAlloyAndSurvivesReload);
        add("torch_landing_drops_exactly_one_alloy_anvil", "block", 100, com.moakiee.ae2lt.block.OverloadAlloyAnvilGameTests::torchLandingDropsExactlyOneAlloyAnvil);
        add("ordinary_anvils_still_wear_on_impact", "block", 100, com.moakiee.ae2lt.block.OverloadAlloyAnvilGameTests::ordinaryAnvilsStillWearOnImpact);
    }
    private static void add(String name, String group, int ticks, Consumer<GameTestHelper> action) {
        TESTS.add(new Spec(name, group, ticks, FUNCTIONS.register(name, () -> helper -> {
            try { action.accept(helper); }
            catch (AssertionError error) { helper.fail(net.minecraft.network.chat.Component.literal(error.toString())); }
        })));
    }
    public AlphaPortTestMod(IEventBus bus) {
        FUNCTIONS.register(bus);
        bus.addListener(ProviderOrderedInputGameTests::capabilities);
        bus.addListener(this::registerTests);
    }
    private void registerTests(RegisterGameTestsEvent event) {
        // All groups use the same empty environment. A shared holder prevents 26.1's
        // runner from repeatedly replacing chunk tickets while earlier batches still load.
        var environment = event.registerEnvironment(id("regression"),
                new TestEnvironmentDefinition.AllOf(List.of()));
        for (var spec : TESTS) {
            String groupFilter = System.getProperty("ae2lt.alphaPortTestGroup", "");
            if (!groupFilter.isEmpty() && !groupFilter.equals(spec.group)) continue;
            var template = java.util.Set.of("workstation", "seed", "clprobe", "quantum", "upload", "wireless_binding").contains(spec.group) ? Identifier.fromNamespaceAndPath("ae2lt", "workstation_test") : Identifier.fromNamespaceAndPath(switch (spec.group) {
                case "appgen" -> "ae2lt_alpha_port";
                case "fluid" -> "ae2lt_catalyzer";
                case "railgun" -> "ae2lt_railgun";
                case "jei" -> "ae2lt_jei_supply";
                case "block" -> "ae2lt_anvil";
                case "blockentity" -> "ae2lt_interface_input";
                default -> "ae2lt_alpha_port";
            }, "empty");
            event.registerTest(id(spec.name), new FunctionGameTestInstance(spec.function.getKey(),
                    new TestData<>(environment, template, spec.ticks, 0, true)));
        }
    }
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(MODID, name); }
    private record Spec(String name, String group, int ticks, DeferredHolder<Consumer<GameTestHelper>, Consumer<GameTestHelper>> function) {}

    private static void arcCatalogAndStand(GameTestHelper helper) {
        var catalog = ArcRecipeIndex.get(helper.getLevel());
        if (!catalog.byInputBlock().containsKey(ArcRegistration.PHASE_CRYSTAL_BLANK.get())
                || catalog.orders().isEmpty() || catalog != ArcRecipeIndex.get(helper.getLevel())) {
            throw new AssertionError("Missing or unstable arc catalog and generated factory orders");
        }

        var recipes = LargeFactoryRecipes.get(helper.getLevel().recipeAccess()).recipes();
        for (var order : catalog.orders()) {
            if (recipes.stream().noneMatch(recipe -> ArcFactoryOrders.PROCESS.equals(recipe.processId())
                    && order.id().equals(recipe.id()) && order.energy() == recipe.energy())) {
                throw new AssertionError("Missing factory order or incorrect cost for " + order.id());
            }
        }

        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ArcRegistration.ARC_STAND.get());
        var stand = (ArcStandBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
        var input = new ItemStack(Items.IRON_INGOT, 2);
        if (stand.insertItem(0, input, true).getCount() != 1 || !stand.getStackInSlot(0).isEmpty()
                || stand.insertItem(0, input, false).getCount() != 1 || !stand.extractItem(0, 1, false).isEmpty()) {
            throw new AssertionError("Stand must hold one input until processing finishes");
        }
        stand.replace(new ItemStack(Items.GOLD_INGOT), true);
        if (!stand.extractItem(0, 1, true).is(Items.GOLD_INGOT)
                || !stand.extractItem(0, 1, false).is(Items.GOLD_INGOT) || !stand.getStackInSlot(0).isEmpty()) {
            throw new AssertionError("Stand must release its finished product exactly once");
        }
        helper.succeed();
    }
}
