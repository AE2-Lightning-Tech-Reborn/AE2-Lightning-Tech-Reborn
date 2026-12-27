package com.moakiee.ae2lt.machine.largeoverload;

import java.util.*;
import java.util.function.Consumer;
import appeng.api.config.Actionable;
import appeng.api.config.PowerUnit;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.blockentity.FirmamentConversionCoreBlockEntity;
import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipes;
import com.moakiee.ae2lt.machine.crystalcatalyzer.CrystalCatalyzerInventory;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerLockedRecipe;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipeService;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.*;

/** Real blocks, structure scanner, AE2 grids and network storage; fixtures are excluded from the mod jar. */
@GameTestHolder("ae2lt_large_factory")
@PrefixGameTestTemplate(false)
public final class LargeFactoryGameTests {
    static final AEKey STONE = AEItemKey.of(Items.STONE), DIAMOND = AEItemKey.of(Items.DIAMOND);
    static final BlockPos CONTROLLER = new BlockPos(6, 4, 2);
    static final BlockPos PATTERN = new BlockPos(0, 0, 2), EXPANDED = new BlockPos(2, 0, 2);
    static final BlockPos PROCESS = new BlockPos(0, 2, 2), CRYSTAL = new BlockPos(2, 2, 2), ENERGY = new BlockPos(1, 1, 2);

    static final class Store implements MEStorage {
        final Map<AEKey, Long> items = new LinkedHashMap<>();
        boolean accept = true;
        long calls, enumerations, actualExtractions;
        AEKey shortKey;
        long actualLimit = Long.MAX_VALUE;
        long insertLimit = Long.MAX_VALUE;
        Runnable callback;
        long get(AEKey key) { return items.getOrDefault(key, 0L); }
        void put(AEKey key, long amount) { items.put(key, amount); }
        @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            calls++;
            if (!accept) return 0;
            long accepted = Math.min(amount, Long.MAX_VALUE - get(key));
            if (mode == Actionable.MODULATE) accepted = Math.min(accepted, insertLimit);
            if (mode == Actionable.MODULATE) items.merge(key, accepted, Math::addExact);
            return accepted;
        }
        @Override public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            calls++;
            long taken = Math.min(amount, get(key));
            if (mode == Actionable.MODULATE) {
                actualExtractions++;
                if (key.equals(shortKey)) taken = Math.min(taken, actualLimit);
                items.put(key, get(key) - taken);
                if (callback != null) { var run = callback; callback = null; run.run(); }
            }
            return taken;
        }
        @Override public void getAvailableStacks(KeyCounter counter) { enumerations++; items.forEach(counter::add); }
        @Override public Component getDescription() { return Component.literal("Factory integration storage"); }
    }
    static final class Fixture {
        final GameTestHelper h;
        final BlockPos offset;
        LargeFactoryControllerBlockEntity controller;
        LargeFactoryHatchBlockEntity hatch, expanded, crystal;
        LargeFactoryAuxBlockEntity process, energy;
        final Store store = new Store();
        Fixture(GameTestHelper h, boolean firmament, boolean pretendStarship) {
            this(h, firmament, pretendStarship, BlockPos.ZERO);
        }
        Fixture(GameTestHelper h, boolean firmament, boolean pretendStarship, BlockPos offset) {
            this.h = h; this.offset = offset;
            for (var cell : LargeFactoryStructure.cells()) {
                var part = switch (cell.role()) {
                    case FRAME -> LargeFactoryComponent.FRAME;
                    case CASING, HATCH -> LargeFactoryComponent.CASING;
                    case CORE -> LargeFactoryComponent.CORE_T1;
                    case CONTROLLER -> LargeFactoryComponent.CONTROLLER;
                    case AIR -> LargeFactoryComponent.AIR;
                };
                var local = cell.localPosition();
                if (local.equals(PATTERN)) part = LargeFactoryComponent.PATTERN_HATCH;
                if (local.equals(EXPANDED)) part = LargeFactoryComponent.EXPANDED_PATTERN_HATCH;
                if (local.equals(PROCESS)) part = LargeFactoryComponent.PROCESS_CORE_HATCH;
                if (local.equals(CRYSTAL)) part = LargeFactoryComponent.CRYSTAL_HATCH;
                if (local.equals(ENERGY)) part = LargeFactoryComponent.ENERGY_HATCH;
                h.setBlock(pos(local), part == LargeFactoryComponent.AIR ? Blocks.AIR : LargeFactoryRegistration.block(part));
            }
            if (firmament) {
                h.setBlock(pos(LargeFactoryStructure.CORE), ModBlocks.FIRMAMENT_CONVERSION_CORE.get());
                if (pretendStarship) {
                    // Only world-generation discovery is replaced; takeover and all runtime paths are production code.
                    try {
                        var f = FirmamentConversionCoreBlockEntity.class.getDeclaredField("insideStarship");
                        f.setAccessible(true); f.set(h.getBlockEntity(pos(LargeFactoryStructure.CORE)), true);
                    } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                }
            }
            for (var local : List.of(PATTERN, EXPANDED, CRYSTAL)) h.setBlock(pos(local).south(), AEBlocks.CREATIVE_ENERGY_CELL.block());
            controller = h.getBlockEntity(CONTROLLER.offset(offset));
            hatch = h.getBlockEntity(pos(PATTERN)); expanded = h.getBlockEntity(pos(EXPANDED)); crystal = h.getBlockEntity(pos(CRYSTAL));
            process = h.getBlockEntity(pos(PROCESS)); energy = h.getBlockEntity(pos(ENERGY));
        }
        BlockPos pos(BlockPos local) { return LargeFactoryStructure.worldPosition(CONTROLLER.offset(offset), local, Direction.NORTH); }
        void ready(Consumer<Fixture> run) {
            h.startSequence().thenWaitUntil(() -> {
                h.assertTrue(controller.formed(), "formation: " + controller.status() + " / " + controller.lastScan());
                h.assertTrue(hatch.ready() && expanded.ready() && crystal.ready(), "waiting for real powered AE2 hatch nodes");
            }).thenExecute(() -> {
                hatch.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(store, 0));
                run.accept(this);
            });
        }
        LargeFactoryHatchBlockEntity.Entry pattern(long operations) {
            var item = PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(STONE, operations)), List.of(new GenericStack(DIAMOND, operations * 2)));
            hatch.inventory().setItemDirect(0, item);
            return hatch.entries().getFirst();
        }
        KeyCounter[] inputs(long count) { var counter = new KeyCounter(); counter.add(STONE, count); return new KeyCounter[]{counter}; }
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void rearHatchesStayIndependentAndFrameChangesCloseImmediately(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            for (var cell : LargeFactoryStructure.cells()) {
                var state = h.getBlockState(f.pos(cell.localPosition()));
                h.assertTrue(state.getValue(LargeFactoryPartBlock.FORMED), "formed parts hide their standalone model");
                h.assertTrue(state.getRenderShape() == (cell.role() == LargeFactoryStructure.Role.CONTROLLER
                        ? net.minecraft.world.level.block.RenderShape.MODEL : net.minecraft.world.level.block.RenderShape.INVISIBLE),
                        "only the controller renders the composite model");
            }
            h.assertTrue(f.hatch.inventory().size() == 36 && f.expanded.inventory().size() == 144, "36 and 144 real slots");
            h.assertTrue(f.hatch.getMainNode().getGrid() != f.expanded.getMainNode().getGrid(), "adjacent hatches must not bridge external networks");
            h.assertTrue(f.hatch.getGridConnectableSides(null).equals(Set.of(Direction.SOUTH)), "rear connection only");
            var staleEnergy = f.energy.energy();
            h.assertTrue(staleEnergy.receiveEnergy(100, false) == 100, "real external FE capability");
            var binding = f.controller.membership(f.hatch.getBlockPos(), f.controller.machineId());
            h.setBlock(CONTROLLER, h.getBlockState(CONTROLLER).setValue(LargeFactoryControllerBlock.WORKING, true));
            h.assertTrue(f.controller.owns(binding) && f.hatch.ready(), "lighting changes must keep the live execution binding");
            h.setBlock(f.pos(BlockPos.ZERO), Blocks.STONE);
            h.assertTrue(!f.controller.formed() && !f.hatch.ready(), "frame change must revoke execution synchronously");
            h.assertTrue(!h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.ONLINE)
                    && !h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.WORKING), "dismantling clears the display");
            h.assertTrue(staleEnergy.receiveEnergy(100, false) == 0, "stale FE handle must stop immediately");
            for (var cell : LargeFactoryStructure.cells()) {
                var state = h.getBlockState(f.pos(cell.localPosition()));
                if (state.hasProperty(LargeFactoryPartBlock.FORMED))
                    h.assertTrue(!state.getValue(LargeFactoryPartBlock.FORMED), "dismantling restores standalone members immediately");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void displayFollowsAnyActiveProcessingHatch(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var binding = f.controller.membership(f.hatch.getBlockPos(), f.controller.machineId());
            h.setBlock(f.pos(PATTERN).south(), Blocks.AIR);
            h.setBlock(f.pos(EXPANDED).south(), Blocks.AIR);
            h.startSequence().thenWaitUntil(() -> {
                h.assertTrue(!f.hatch.ready() && !f.expanded.ready() && f.crystal.ready(), "only the crystal hatch is powered");
                h.assertTrue(h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.ONLINE)
                        && !h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.WORKING), "idle screen is lit");
            }).thenExecute(f.controller::completed).thenWaitUntil(() -> {
                h.assertTrue(h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.WORKING), "display is animating");
            }).thenExecute(() -> h.setBlock(f.pos(CRYSTAL).south(), Blocks.AIR)).thenWaitUntil(() -> {
                h.assertTrue(!f.crystal.ready() && !h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.ONLINE)
                        && !h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.WORKING), "last network disconnected");
            }).thenExecute(() -> h.setBlock(f.pos(PATTERN).south(), AEBlocks.CREATIVE_ENERGY_CELL.block())).thenWaitUntil(() -> {
                h.assertTrue(f.hatch.ready() && h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.ONLINE),
                        "reconnecting another hatch lights the display");
            }).thenExecute(() -> {
                h.assertTrue(!h.getBlockState(CONTROLLER).getValue(LargeFactoryControllerBlock.WORKING), "reconnect starts idle");
                h.assertTrue(f.controller.owns(binding), "display changes preserve factory ownership");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void batchCostsCountSourceOperationsAndReturnsFollowCommit(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(4);
            f.store.put(LightningKey.HIGH_VOLTAGE, 100);
            f.controller.receiveEnergy(10_000, false); f.controller.toggleNetworkEnergy();
            var input = f.inputs(4);
            var output = new KeyCounter();
            long accepted = LargeFactoryExecutor.execute(f.hatch, entry, Map.of(STONE, 4L), 8, produced -> {
                h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 68, "cost already committed when returns are queued");
                h.assertTrue(f.controller.budget().remainingOperations(h.getLevel().getGameTime()) == 1024 - 32, "one factory-wide operation budget");
                produced.forEach(stack -> output.add(stack.getKey(), stack.getLongValue()));
                return true;
            }, false);
            h.assertTrue(accepted == 8, "eight copies accepted: " + entry.status + " / " + f.hatch.status());
            h.assertTrue(output.get(DIAMOND) == 64 && f.hatch.account().resources.isEmpty(), "exactly 64 deferred products");
            h.assertTrue(f.controller.energyStored() == 9360 && input[0].get(STONE) == 4, "2x source FE and immutable caller template");
            h.assertTrue(f.hatch.account().commitSequence == 1 && f.hatch.account().lastOperations == 32
                    && f.hatch.account().lastEnergyFE == 640 && f.hatch.account().lastHigh == 32, "saved commit audit records the actual accepted cost");
            h.runAfterDelay(2, () -> {
                h.assertTrue(f.controller.formed() && f.controller.getBlockState().getValue(LargeFactoryControllerBlock.WORKING),
                        "a real committed recipe switches the formed model on");
                h.runAfterDelay(41, () -> {
                    h.assertTrue(f.controller.formed() && f.controller.getBlockState().getValue(LargeFactoryControllerBlock.ONLINE)
                                    && !f.controller.getBlockState().getValue(LargeFactoryControllerBlock.WORKING),
                            "idle timeout stops the animation and keeps the connected display lit");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void rejectedSingleOutputSinkRetainsExactlyOneCommittedProduct(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1);
            f.store.put(LightningKey.HIGH_VOLTAGE, 4);
            f.store.accept = false;
            var sink = new com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider.OutputSink() {
                @Override public boolean enqueue(KeyCounter outputs) { throw new AssertionError("single output must not need a counter"); }
                @Override public boolean enqueue(AEKey key, long amount) {
                    h.assertTrue(key.equals(DIAMOND) && amount == 2, "exact single output");
                    h.assertTrue(f.hatch.account().commitSequence == 1 && f.store.get(LightningKey.HIGH_VOLTAGE) == 3,
                            "ownership and payment committed before the sink callback");
                    return false;
                }
            };
            h.assertTrue(f.hatch.pushPattern(entry.pattern, f.inputs(1), sink), "processing committed despite rejected return");
            h.assertTrue(f.hatch.account().resources.getOrDefault(DIAMOND, 0L) == 2, "rejected output remains owned by factory");
            h.assertTrue(!f.hatch.pushPattern(entry.pattern, f.inputs(1), sink), "retained output blocks the next dispatch");
            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 3, "blocked retry cannot charge again");
            f.store.accept = true;
            h.runAfterDelay(2, () -> {
                f.hatch.flushRetained();
                h.assertTrue(f.store.get(DIAMOND) == 2 && f.hatch.account().empty(), "exactly one later delivery");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void passiveFirstSampleCountsOnceAndReturnsToItsOwnNetwork(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            f.pattern(1); f.store.put(STONE, 10); f.store.put(LightningKey.HIGH_VOLTAGE, 10);
            f.controller.receiveEnergy(200, false); f.controller.toggleNetworkEnergy(); f.hatch.togglePassive();
            h.assertTrue(f.hatch.passiveStep(), "passive transaction: " + f.hatch.status());
            h.assertTrue(f.store.get(STONE) == 0 && f.store.get(DIAMOND) == 20, "sample is copy one, never an extra production");
            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 0 && f.controller.energyStored() == 0, "ten source operations charged");
            h.assertTrue(f.hatch.account().empty() && f.hatch.getAvailablePatterns().isEmpty(), "passive hatch does not publish CPU patterns");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_sparse_passive", timeoutTicks = 500)
    public static void sparsePassiveHatchFindsLastPageAndKeepsProducing(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var bricks = AEItemKey.of(Items.BRICKS);
            var gold = AEItemKey.of(Items.GOLD_INGOT);
            f.expanded.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(f.store, 0));
            for (int slot = 0; slot < 143; slot++) {
                var pattern = PatternDetailsHelper.encodeProcessingPattern(
                        List.of(new GenericStack(bricks, slot + 1)), List.of(new GenericStack(gold, slot + 1)));
                f.expanded.inventory().setItemDirect(slot, pattern);
                if (slot < 17) f.hatch.inventory().setItemDirect(slot, pattern.copy());
            }
            f.expanded.inventory().setItemDirect(143, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(STONE, 1)), List.of(new GenericStack(DIAMOND, 2))));
            f.store.put(STONE, 1_000_000);
            f.store.put(LightningKey.HIGH_VOLTAGE, 1_000_000);
            f.controller.receiveEnergy(100_000_000, false);
            f.controller.toggleNetworkEnergy();
            h.startSequence().thenWaitUntil(() -> h.assertTrue(f.expanded.entries().size() == 144
                            && f.hatch.entries().size() == 17, "both catalogs indexed"))
                    .thenExecute(f.expanded::togglePassive)
                    .thenWaitUntil(() -> h.assertTrue(f.store.get(DIAMOND) == 2048, "last page found without idle delays"))
                    .thenExecuteAfter(5, () -> {
                        h.assertTrue(f.store.get(DIAMOND) == 6 * 2048, "one full T1 batch every tick with 143 missing inputs");
                        f.store.put(bricks, 1);
                    })
                    .thenWaitUntil(() -> h.assertTrue(f.store.get(gold) == 1, "round-robin still finds newly supplied recipes"))
                    .thenExecute(() -> {
                        f.expanded.toggleEntry(143);
                        f.hatch.togglePassive();
                    })
                    .thenExecuteAfter(50, () -> {
                        long calls = f.store.calls;
                        long produced = f.store.get(DIAMOND);
                        h.runAfterDelay(20, () -> {
                            h.assertTrue(f.store.calls == calls && f.store.get(DIAMOND) == produced,
                                    "unequal hatch sizes must finish the idle pass together");
                            h.succeed();
                        });
                    });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void cachedBindingSkipsUnfundedInputsAndPreservesPartialRealReceipt(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            f.pattern(1); f.store.put(STONE, 1); f.store.put(LightningKey.HIGH_VOLTAGE, 1);
            f.controller.receiveEnergy(20, false); f.controller.toggleNetworkEnergy(); f.hatch.togglePassive();
            h.assertTrue(f.hatch.passiveStep(), "initialize binding from one real paid sample");
            f.store.put(STONE, 10); f.store.put(LightningKey.HIGH_VOLTAGE, 10);
            h.runAfterDelay(1, () -> {
                long extractions = f.store.actualExtractions;
                h.assertTrue(!f.hatch.passiveStep() && f.hatch.status().equals("missing_energy") && f.store.actualExtractions == extractions,
                        "known binding with no FE must not take and refund another sample");
                f.controller.receiveEnergy(200, false); f.store.shortKey = STONE; f.store.actualLimit = 2; f.store.accept = false;
                h.assertTrue(!f.hatch.passiveStep(), "cached availability never substitutes for the real receipt");
                h.assertTrue(f.hatch.account().resources.getOrDefault(STONE, 0L) == 2 && f.store.get(STONE) == 8,
                        "only the two actually extracted inputs belong to the retained account: owned=" + f.hatch.account().resources
                                + ", stored=" + f.store.get(STONE) + ", status=" + f.hatch.status());
                h.assertTrue(f.controller.energyStored() == 200 && f.store.get(LightningKey.HIGH_VOLTAGE) == 10
                        && f.store.get(DIAMOND) == 2 && f.hatch.account().commitSequence == 1, "failed batch creates no output and spends no costs");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void changingAnAlreadyScannedCellRestartsFormationBeforeClaim(GameTestHelper h) {
        var f = new Fixture(h, false, false);
        h.runAfterDelay(5, () -> {
            h.setBlock(f.pos(BlockPos.ZERO), Blocks.AIR);
            h.assertTrue(!f.controller.formed(), "changing a scanned cell revokes formation immediately");
            h.startSequence().thenWaitUntil(() -> h.assertTrue(f.controller.lastScan() != null
                            && f.controller.missing()[0] == 1, "changed scan completes"))
                    .thenExecute(() -> {
                        h.assertTrue(!f.controller.formed() && f.controller.missing()[0] == 1, "stale scanned frame cannot form a factory");
                        h.setBlock(f.pos(BlockPos.ZERO), LargeFactoryRegistration.block(LargeFactoryComponent.FRAME));
                    }).thenWaitUntil(() -> h.assertTrue(f.hatch.ready(), "repaired structure forms through a fresh scan"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void partialRealLightningReceiptBecomesOneRecoverableParcel(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(4); f.store.put(LightningKey.HIGH_VOLTAGE, 100);
            f.store.shortKey = LightningKey.HIGH_VOLTAGE; f.store.actualLimit = 2; f.store.accept = false;
            f.controller.receiveEnergy(1000, false);
            h.assertTrue(f.hatch.pushPattern(entry.pattern, f.inputs(4)) == false, "partial actual payment must reject job");
            h.assertTrue(f.hatch.account().resources.getOrDefault(LightningKey.HIGH_VOLTAGE, 0L) == 2, "only actual receipt is owned");
            h.assertTrue(f.controller.energyStored() == 1000 && f.controller.budget().remainingOperations(h.getLevel().getGameTime()) == 1024, "failure consumes no FE or operation budget");
            UUID id = f.hatch.accountId(); f.hatch.releaseResources();
            var ledger = LargeFactoryLedger.get(h.getLevel());
            h.assertTrue(ledger.parcel(id) != null && ledger.parcel(id).resources.size() == 1, "single authoritative recovery account");
            f.store.accept = true;
            f.expanded.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(new Store(), 0));
            h.assertTrue(f.expanded.recoverParcel(id), "explicit parcel recovery may choose a new network");
            h.assertTrue(ledger.parcel(id) == null && !f.expanded.recoverParcel(id), "duplicated capsule cannot redeem twice");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void synchronousBreakDuringPaymentPreservesTheActualReceipt(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1); f.store.put(LightningKey.HIGH_VOLTAGE, 4);
            f.controller.receiveEnergy(1000, false); UUID id = f.hatch.accountId();
            f.store.callback = () -> h.setBlock(f.pos(PATTERN), Blocks.AIR);
            h.assertTrue(!f.hatch.pushPattern(entry.pattern, f.inputs(1)), "a broken hatch cannot accept CPU inputs");
            var parcel = LargeFactoryLedger.get(h.getLevel()).parcel(id);
            h.assertTrue(parcel != null && parcel.resources.getOrDefault(LightningKey.HIGH_VOLTAGE, 0L) == 1,
                    "onRemove must defer parcel creation until the extraction receipt is recorded");
            h.assertTrue(!parcel.resources.containsKey(DIAMOND), "no product exists before a commit");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void residentCatalystCreatesFluidPatternAndCoreRemovalWithdrawsIt(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            f.crystal.inventory().setItemDirect(0, new ItemStack(Items.BUDDING_AMETHYST));
            h.assertTrue(f.crystal.entries().isEmpty(), "catalyzer process is locked by default");
            f.process.inventory().setStackInSlot(0, new ItemStack(LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.CATALYZER).get()));
            var entry = f.crystal.entries().stream().filter(e -> e.virtualRecipe.equals(ResourceLocation.parse("ae2lt:crystal_catalyzer/budding_amethyst"))).findFirst().orElseThrow();
            var storage = new Store(); storage.put(LightningKey.HIGH_VOLTAGE, 1);
            f.crystal.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(storage, 0));
            f.controller.receiveEnergy(200_000, false);
            // Binding can resume across ticks when the catalogue exceeds its bounded matching quota.
            h.startSequence().thenWaitUntil(() -> {
                var water = AEFluidKey.of(Fluids.WATER);
                var input = new KeyCounter(); input.add(water, 1000);
                h.assertTrue(f.crystal.pushPattern(entry.pattern, new KeyCounter[]{input}, out -> true), "catalyzer binding: " + entry.status);
            }).thenExecute(() -> {
                h.assertTrue(f.crystal.inventory().getStackInSlot(0).is(Items.BUDDING_AMETHYST), "resident catalyst is not CPU input or consumed");
                h.assertTrue(storage.get(LightningKey.HIGH_VOLTAGE) == 0 && f.controller.energyStored() == 0, "one actual source operation");
                f.process.inventory().setStackInSlot(0, ItemStack.EMPTY);
                h.assertTrue(f.crystal.getAvailablePatterns().isEmpty(), "removing process core withdraws virtual recipes immediately");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void firmamentUses1024SharedOperationsAndOnlyHighToExtremeCompensation(GameTestHelper h) {
        new Fixture(h, true, true).ready(f -> {
            var output = Map.<AEKey, Long>of(DIAMOND, 1L, AEItemKey.of(Items.EMERALD), 2L, AEItemKey.of(Items.IRON_INGOT), 3L, AEItemKey.of(Items.GOLD_INGOT), 4L);
            var pattern = PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(STONE, 1)), LargeFactoryAmounts.stacks(output));
            f.hatch.inventory().setItemDirect(0, pattern); f.store.put(LightningKey.HIGH_VOLTAGE, 4096);
            h.startSequence().thenWaitUntil(() -> h.assertTrue(f.hatch.bindRecipe(f.hatch.entries().getFirst(), Map.of(STONE, 1L)) != null, "bounded firmament recipe binding"))
                    .thenExecute(() -> {
                        var entry = f.hatch.entries().getFirst(); var returned = new KeyCounter();
                        long accepted = LargeFactoryExecutor.execute(f.hatch, entry, Map.of(STONE, 1L), 1025, out -> { out.forEach(e -> returned.add(e.getKey(), e.getLongValue())); return true; }, false);
                        h.assertTrue(accepted == 1024 && returned.get(AEItemKey.of(Items.GOLD_INGOT)) == 4096, "1024 source operations and all four outputs");
                        h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 0 && f.controller.budget().remainingOperations(h.getLevel().getGameTime()) == 0, "4096 HV substitutes 1024 EHV, no extra allowance per hatch");
                        h.assertTrue(!f.controller.access().allows(LargeFactoryRecipeAccess.Process.OVERLOAD), "firmament does not inherit basic overload recipes");
                        FirmamentConversionCoreBlockEntity core = h.getBlockEntity(f.pos(LargeFactoryStructure.CORE));
                        h.assertTrue(core.isOwnedByLargeFactory() && core.getAutomationInventory().insertItem(0, new ItemStack(Items.STONE), false).getCount() == 1, "original core automation is closed during takeover");
                    }).thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void relocatedFirmamentCoreCannotFormOutsideNaturalStarship(GameTestHelper h) {
        var f = new Fixture(h, true, false);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(f.controller.lastScan() != null, "bounded formation scan finished"))
                .thenExecute(() -> {
            h.assertTrue(!f.controller.formed() && f.controller.lastScan().diagnostics().stream().anyMatch(d -> d.problem() == LargeFactoryStructure.Problem.FIRMAMENT_OUTSIDE_STARSHIP), "world structure restriction remains enforced");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void catalyzerAcceptsOnlyPermanentActiveBuddingBlocks(GameTestHelper h) {
        var inventory = new CrystalCatalyzerInventory(null);
        inventory.setLevel(h.getLevel());
        var items = BuiltInRegistries.ITEM;
        var factory = LargeFactoryRecipes.get(h.getLevel().getRecipeManager()).catalysts();
        int checked = 0;
        for (var id : items.keySet()) {
            String path = id.getPath();
            if (!path.contains("budding") && !path.endsWith("_mother_rock")) continue;
            boolean allowed;
            switch (id.getNamespace()) {
                case "ae2cs" -> allowed = (path.endsWith("_budding_rock") || path.endsWith("_mother_rock"))
                        && (!path.startsWith("energized_fluix_") || items.containsKey(ResourceLocation.parse("neoecoae:energized_fluix_crystal")))
                        && (!path.startsWith("entro_") || items.containsKey(ResourceLocation.parse("extendedae:entro_cluster")))
                        && (!path.startsWith("redstone_") || items.containsKey(ResourceLocation.parse("appflux:redstone_crystal")));
                case "geore" -> allowed = path.startsWith("budding_");
                case "create_crystal_industry" -> allowed = path.endsWith("_budding")
                        && !path.startsWith("inactive_") && !path.equals("fluix_budding");
                case "minecraft" -> allowed = path.equals("budding_amethyst");
                case "ae2" -> allowed = path.equals("flawless_budding_quartz");
                case "ae2lt" -> allowed = path.equals("flawless_budding_overload_crystal");
                case "appgen" -> allowed = path.equals("budding_ember_flawless");
                case "neoecoae" -> allowed = path.equals("flawless_budding_energized_crystal");
                case "extendedae_plus" -> allowed = path.equals("lattra_budding_fully");
                case "extendedae" -> allowed = false; // Even fully entroized budding decays.
                case "justdirethings" -> allowed = false;
                default -> { continue; }
            }
            var stack = new ItemStack(items.get(id));
            h.assertTrue(inventory.isItemValid(CrystalCatalyzerInventory.SLOT_CATALYST, stack) == allowed,
                    "catalyst eligibility " + id + " expected " + allowed);
            if (!allowed) continue;
            inventory.setStackInSlot(CrystalCatalyzerInventory.SLOT_CATALYST, stack);
            boolean geore = id.getNamespace().equals("geore");
            inventory.setStackInSlot(CrystalCatalyzerInventory.SLOT_MATRIX, ItemStack.EMPTY);
            h.assertTrue(CrystalCatalyzerRecipeService.findRecipe(h.getLevel(), inventory).isEmpty() == geore,
                    "only GeOre requires the matrix " + id);
            if (geore) inventory.setStackInSlot(CrystalCatalyzerInventory.SLOT_MATRIX,
                    new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get()));
            var candidate = CrystalCatalyzerRecipeService.findRecipe(h.getLevel(), inventory).orElseThrow();
            var recipe = candidate.recipe().value();
            var stackOut = recipe.getOutputTemplate();
            h.assertTrue(recipe.requiresMatrix() == geore && recipe.durationTicks() == (geore ? 160 : 40)
                    && recipe.catalystCount() == 1, "duration and matrix requirement " + id);
            h.assertTrue(geore ? stackOut.getCount() == 4 : stackOut.getCount() > 0 && stackOut.getCount() % 4 == 0,
                    "base harvest quantity " + id);
            var matches = factory.stream().filter(entry -> entry.id().equals(candidate.recipe().id())).toList();
            h.assertTrue(matches.size() == 1 && matches.getFirst().outputs().equals(
                    Map.of(AEItemKey.of(stackOut), (long) stackOut.getCount())), "crystal hatch base yield " + id);
            var buffer = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
            try {
                var packet = new ClientboundUpdateRecipesPacket(List.of(candidate.recipe()));
                ClientboundUpdateRecipesPacket.STREAM_CODEC.encode(buffer, packet);
                var copy = (CrystalCatalyzerRecipe) ClientboundUpdateRecipesPacket.STREAM_CODEC.decode(buffer)
                        .getRecipes().getFirst().value();
                h.assertTrue(buffer.readableBytes() == 0 && copy.requiresMatrix() == geore
                        && copy.durationTicks() == recipe.durationTicks()
                        && ItemStack.matches(copy.getOutputTemplate(), stackOut), "recipe sync " + id);
            } finally {
                buffer.release();
            }
            com.mojang.logging.LogUtils.getLogger().debug("Verified mother rock {} -> {}", id, recipe.getOutputTemplate());
            if (id.getNamespace().equals("geore")) {
                var expected = id.withPath(path.substring("budding_".length()) + "_shard");
                h.assertTrue(items.getKey(recipe.getOutputTemplate().getItem()).equals(expected),
                        "GeOre must follow the mature cluster drop for " + id);
                h.assertTrue(candidate.recipe().id().equals(ResourceLocation.parse("ae2lt:crystal_catalyzer/geore/" + path)),
                        "stable generated ID for " + id);
            }
            checked++;
        }
        if (items.containsKey(ResourceLocation.parse("justdirethings:time_crystal_budding_block"))) {
            var time = CrystalCatalyzerRecipeService.findRecipeById(h.getLevel(),
                    ResourceLocation.parse("ae2lt:crystal_catalyzer/time_crystal_block")).orElseThrow().recipe().value();
            h.assertTrue(BuiltInRegistries.FLUID.getKey(time.fluidInput().getFluid()).toString()
                    .equals("justdirethings:time_fluid_source") && time.fluidInput().getAmount() == 1000,
                    "time crystal still needs its dedicated fluid");
        }
        com.mojang.logging.LogUtils.getLogger().info("Verified {} active permanent catalyst items", checked);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void matrixVariantWinsOnlyWhenInstalledAndRespectsLongLowEnergyCycle(GameTestHelper h) {
        var pos = new BlockPos(2, 3, 2);
        h.setBlock(pos, ModBlocks.CRYSTAL_CATALYZER.get());
        h.setBlock(pos.below(), AEBlocks.CONTROLLER.block());
        h.setBlock(pos.below(2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        CrystalCatalyzerBlockEntity host = h.getBlockEntity(pos);
        var inv = host.getInventory();
        var store = new Store();
        store.put(LightningKey.HIGH_VOLTAGE, 1);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(host.getMainNode().isActive(), "powered catalyzer"))
                .thenExecute(() -> {
                    host.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(store, 0));
                    host.setAutoExportEnabled(false);
                    host.getTank().setFluid(new FluidStack(Fluids.WATER, 1000));
                    host.getEnergyStorage().receiveEnergy(1, false);
                    inv.setItemDirect(CrystalCatalyzerInventory.SLOT_CATALYST, new ItemStack(Items.PRISMARINE_BRICKS, 2));
                    var normal = host.findProcessableRecipe().orElseThrow().recipe().value();
                    h.assertTrue(!normal.requiresMatrix() && normal.durationTicks() == 20, "standard fallback");
                    inv.setItemDirect(CrystalCatalyzerInventory.SLOT_MATRIX, new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get()));
                    var special = host.findProcessableRecipe().orElseThrow().recipe().value();
                    h.assertTrue(special.requiresMatrix() && special.durationTicks() == 50, "native matrix variant");
                    Runnable tick = () -> host.getLogic().tickingRequest(host.getMainNode().getNode(), 1);
                    for (int i = 0; i < 49; i++) tick.run();
                    h.assertTrue(host.getConsumedEnergy() == 1 && host.getProgress() < 1
                            && inv.getStackInSlot(CrystalCatalyzerInventory.SLOT_OUTPUT).isEmpty(), "one FE cannot skip ticks");
                    tick.run();
                    var output = inv.getStackInSlot(CrystalCatalyzerInventory.SLOT_OUTPUT);
                    h.assertTrue(output.is(Items.PRISMARINE_CRYSTALS) && output.getCount() == 6,
                            "two parallel operations at base output");
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void catalyzerTimesAndScalesBuddingHarvest(GameTestHelper h) {
        runBuddingCycle(h, Items.BUDDING_AMETHYST, 40, 128, 16_384);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void georeRequiresMatrixAndPausesWithoutIt(GameTestHelper h) {
        var rock = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("geore:budding_diamond"));
        if (rock.isEmpty()) {
            h.succeed();
            return;
        }
        runBuddingCycle(h, rock.get(), 160, 256, 1024);
    }

    private static void runBuddingCycle(GameTestHelper h, Item rock, int ticks, int count, int expected) {
        var pos = new BlockPos(2, 3, 2);
        h.setBlock(pos, ModBlocks.CRYSTAL_CATALYZER.get());
        h.setBlock(pos.below(), AEBlocks.CONTROLLER.block());
        h.setBlock(pos.below(2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        CrystalCatalyzerBlockEntity host = h.getBlockEntity(pos);
        var inv = host.getInventory();
        var matrix = new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get());
        var store = new Store();
        store.put(LightningKey.HIGH_VOLTAGE, 1);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(host.getMainNode().isActive(), "powered catalyzer"))
                .thenExecute(() -> {
                    host.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(store, 0));
                    host.setAutoExportEnabled(false);
                    host.getTank().setFluid(new FluidStack(Fluids.WATER, 1000));
                    host.getEnergyStorage().receiveEnergy(100_000, false);
                    inv.setItemDirect(CrystalCatalyzerInventory.SLOT_CATALYST, new ItemStack(rock, count));
                    boolean geore = rock != Items.BUDDING_AMETHYST;
                    h.assertTrue(host.findProcessableRecipe().isEmpty() == geore, "matrix gate");
                    inv.setItemDirect(CrystalCatalyzerInventory.SLOT_MATRIX, matrix);
                    Runnable tick = () -> host.getLogic().tickingRequest(host.getMainNode().getNode(), 1);
                    tick.run();
                    var locked = host.getLockedRecipe().orElseThrow();
                    var access = h.getLevel().registryAccess();
                    var saved = CrystalCatalyzerLockedRecipe.fromTag(locked.toTag(access), access);
                    h.assertTrue(saved != null && saved.requiresMatrix() == geore && saved.minProcessTicks() == ticks
                            && saved.outputMultiplier() == expected / saved.output().getCount(), "lock persisted");
                    if (geore) {
                        inv.setItemDirect(CrystalCatalyzerInventory.SLOT_MATRIX, ItemStack.EMPTY);
                        tick.run();
                        h.assertTrue(host.getProcessingTicksSpent() == 1 && host.getConsumedEnergy() == 625,
                                "missing matrix must pause and retain paid FE");
                        inv.setItemDirect(CrystalCatalyzerInventory.SLOT_MATRIX, matrix);
                    }
                    for (int i = 1; i < ticks - 1; i++) tick.run();
                    h.assertTrue(host.getProcessingTicksSpent() == ticks - 1 && host.getMinimumProcessTicks() == ticks
                            && inv.getStackInSlot(CrystalCatalyzerInventory.SLOT_OUTPUT).isEmpty()
                            && host.getFluid().getAmount() == 1000 && store.get(LightningKey.HIGH_VOLTAGE) == 1,
                            "no early output or payment for " + rock);
                    tick.run();
                    h.assertTrue(inv.getStackInSlot(CrystalCatalyzerInventory.SLOT_OUTPUT).getCount() == expected
                            && inv.getStackInSlot(CrystalCatalyzerInventory.SLOT_CATALYST).getCount() == count
                            && inv.hasLightningCollapseMatrix() && host.getMachineStoredEnergy() == 0
                            && host.getFluid().isEmpty() && store.get(LightningKey.HIGH_VOLTAGE) == 0,
                            "one complete cycle for " + rock);
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void crystalSciencePatternsKeepFluidsProductsAndCore(GameTestHelper h) {
        var manager = h.getLevel().getRecipeManager();
        for (var process : List.of(LargeFactoryRecipeAccess.Process.CRYSTAL_INFUSER,
                LargeFactoryRecipeAccess.Process.PULSE_CENTRIFUGE,
                LargeFactoryRecipeAccess.Process.RESONATING_AGGREGATOR_FACTORY)) {
            boolean available = BuiltInRegistries.RECIPE_TYPE.containsKey(process.type());
            String core = "large_factory_" + process.name().toLowerCase(java.util.Locale.ROOT) + "_process_core";
            h.assertTrue(available == LargeFactoryRegistration.PROCESS_CORES.containsKey(process)
                    && available == LargeFactoryProcessRegistry.isRegistered(process.type())
                    && available == manager.byKey(ResourceLocation.parse("ae2lt:lightning_assembly/" + core)).isPresent(),
                    "process, core and assembly must follow the AE2CS recipe type for " + core);
        }
        var catalog = LargeFactoryRecipes.get(manager).recipes();
        var displays = LargeFactoryDisplayRecipes.collect(manager);
        for (var recipe : catalog) {
            if (!recipe.processId().getNamespace().equals("ae2cs")) continue;
            var view = displays.stream().filter(d -> d.sourceId().equals(recipe.id())
                    && d.processId().equals(recipe.processId())).findFirst().orElseThrow();
            h.assertTrue(recipe.processId().equals(LargeFactoryProcessRegistry.matchProcess(view.requiredCore())),
                    "wrong core for " + recipe.id());
            var inputs = new LinkedHashMap<AEKey, Long>();
            var outputs = new LinkedHashMap<AEKey, Long>();
            for (var in : view.inputs()) inputs.merge(in.keys().getFirst(), in.amount(), Math::addExact);
            for (var out : view.outputs()) outputs.merge(out.key(), out.amount(), Math::addExact);
            h.assertTrue(recipe.match(inputs, outputs) == 1, "displayed pattern must run " + recipe.id());
            for (var key : List.copyOf(inputs.keySet())) {
                if (key instanceof AEFluidKey) {
                    inputs.remove(key);
                    h.assertTrue(recipe.match(inputs, outputs) == 0, "missing fluid must reject " + recipe.id());
                }
            }
        }
        if (BuiltInRegistries.RECIPE_TYPE.containsKey(LargeFactoryRecipeAccess.Process.PULSE_CENTRIFUGE.type())) {
            var pulse = catalog.stream().filter(r -> r.id().toString().equals("a_large_factory:cs_pulse_products"))
                    .findFirst().orElseThrow();
            h.assertTrue(pulse.outputs().equals(Map.of(AEItemKey.of(Items.DIORITE), 2L, AEItemKey.of(Items.CALCITE), 3L,
                            AEFluidKey.of(Fluids.WATER), 250L)), "all pulse products including fluid");
        }
        if (BuiltInRegistries.RECIPE_TYPE.containsKey(LargeFactoryRecipeAccess.Process.RESONATING_AGGREGATOR_FACTORY.type())) {
            var heart = catalog.stream().filter(r -> r.id().toString().equals("ae2cs:resonating_aggregator_factory/heart_of_the_sea"))
                    .findFirst().orElseThrow();
            h.assertTrue(heart.inputs().size() == 10 && heart.inputs().stream()
                    .anyMatch(i -> i.amount() == 1000 && i.accepts().test(AEFluidKey.of(Fluids.WATER))),
                    "heart of the sea requires nine items and a bucket of water");
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void newCrystalScienceCoresRunEncodedPatternsInFormedFactory(GameTestHelper h) {
        var ids = Set.of("ae2cs:infuser/deepslate_charged_certus_quartz_ore",
                "a_large_factory:cs_pulse_products", "ae2cs:resonating_aggregator_factory/heart_of_the_sea");
        var examples = LargeFactoryDisplayRecipes.collect(h.getLevel().getRecipeManager()).stream()
                .filter(r -> ids.contains(r.sourceId().toString())).toList();
        if (BuiltInRegistries.RECIPE_TYPE.containsKey(LargeFactoryRecipeAccess.Process.RESONATING_AGGREGATOR_FACTORY.type())) {
            h.assertTrue(examples.size() == 3, "expected examples for all three new process cores");
        }
        if (examples.isEmpty()) {
            h.succeed();
            return;
        }
        new Fixture(h, false, false).ready(f -> {
            f.controller.toggleNetworkEnergy();
            f.controller.receiveEnergy(10_000_000, false);
            f.store.put(LightningKey.HIGH_VOLTAGE, examples.size());
            for (int i = 0; i < examples.size(); i++) {
                var view = examples.get(i);
                var inputs = view.inputs().stream().map(in -> new GenericStack(in.keys().getFirst(), in.amount())).toList();
                var outputs = view.outputs().stream().map(out -> new GenericStack(out.key(), out.amount())).toList();
                f.process.inventory().setStackInSlot(i, view.requiredCore().copy());
                f.hatch.inventory().setItemDirect(i, PatternDetailsHelper.encodeProcessingPattern(inputs, outputs));
            }
            h.startSequence().thenWaitUntil(() -> h.assertTrue(f.hatch.entries().size() == examples.size(),
                    "waiting for all encoded patterns to be indexed")).thenExecute(() -> {
                for (var entry : f.hatch.entries()) {
                    var view = examples.get(entry.slot);
                    var template = view.inputs().stream()
                            .map(in -> LargeFactoryAmounts.counter(Map.of(in.keys().getFirst(), in.amount())))
                            .toArray(KeyCounter[]::new);
                    var returned = new KeyCounter();
                    long before = f.controller.energyStored();
                    h.assertTrue(f.hatch.pushPattern(entry.pattern, template, produced -> {
                        produced.forEach(stack -> returned.add(stack.getKey(), stack.getLongValue()));
                        return true;
                    }), "failed to execute " + view.sourceId() + " / " + entry.status);
                    h.assertTrue(view.processId().equals(entry.bound().processId())
                            && LargeFactoryAmounts.flatten(new KeyCounter[]{returned}).equals(entry.outputs)
                            && before - f.controller.energyStored() == view.energy(), "products and cost for " + view.sourceId());
                }
                h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 0, "one high-voltage lightning per operation");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty")
    public static void registeredOptionalRecipeAdaptersUseRealFinalManagerRecipes(GameTestHelper h) {
        var catalog = LargeFactoryRecipes.get(h.getLevel().getRecipeManager()).recipes();
        for (var process : LargeFactoryRecipeAccess.Process.values()) {
            var sourceCount = h.getLevel().getRecipeManager().getRecipes().stream().filter(r -> process.type().equals(net.minecraft.core.registries.BuiltInRegistries.RECIPE_TYPE.getKey(r.value().getType()))).count();
            if (!process.base() && sourceCount > 0) {
                long adapted = catalog.stream().filter(r -> r.process() == process).count();
                h.assertTrue(adapted == sourceCount, "all real " + process + " recipes adapted: " + adapted + "/" + sourceCount);
                com.mojang.logging.LogUtils.getLogger().info("Large factory real recipe adapter {}: {}/{}", process, adapted, sourceCount);
            }
        }
        h.assertTrue(catalog.stream().anyMatch(r -> r.process() == LargeFactoryRecipeAccess.Process.REACTION), "AdvancedAE reaction catalogue present");
        for (var recipe : catalog) {
            String getter = switch (recipe.process()) {
                case INTEGRATED_WORKSTATION -> "energy";
                case CRYSTAL_AGGREGATOR, CRYSTAL_PULVERIZER,
                        CRYSTAL_INFUSER, PULSE_CENTRIFUGE, RESONATING_AGGREGATOR_FACTORY -> "energyCost";
                default -> null;
            };
            if (getter == null && recipe.process() != LargeFactoryRecipeAccess.Process.CRYSTAL_ASSEMBLER) continue;
            try {
                var source = h.getLevel().getRecipeManager().byKey(recipe.id()).orElseThrow().value();
                double nativeAE = getter == null ? 2000 : ((Number) source.getClass().getMethod(getter).invoke(source)).doubleValue();
                if (recipe.process() == LargeFactoryRecipeAccess.Process.INTEGRATED_WORKSTATION || getter == null)
                    nativeAE = appeng.api.config.PowerMultiplier.CONFIG.multiply(nativeAE);
                long expectedFE = (long) Math.ceil(appeng.api.config.PowerUnit.AE.convertTo(appeng.api.config.PowerUnit.FE, nativeAE));
                h.assertTrue(recipe.energy() == expectedFE, "native AE costs must be normalized to FE for " + recipe.id());
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void t1HasNoPerTickEnergyCeiling(GameTestHelper h) {
        assertNoPerTickEnergyCeiling(h, LargeFactoryComponent.CORE_T1);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void t2HasNoPerTickEnergyCeiling(GameTestHelper h) {
        assertNoPerTickEnergyCeiling(h, LargeFactoryComponent.CORE_T2);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void t3HasNoPerTickEnergyCeiling(GameTestHelper h) {
        assertNoPerTickEnergyCeiling(h, LargeFactoryComponent.CORE_T3);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void t4HasNoPerTickEnergyCeiling(GameTestHelper h) {
        assertNoPerTickEnergyCeiling(h, LargeFactoryComponent.CORE_T4);
    }

    private static void assertNoPerTickEnergyCeiling(GameTestHelper h, LargeFactoryComponent core) {
        var fixture = new Fixture(h, false, false);
        h.setBlock(fixture.pos(LargeFactoryStructure.CORE), LargeFactoryRegistration.block(core));
        fixture.ready(f -> {
            long tick = h.getLevel().getGameTime();
            long capacity = f.controller.energyCapacity();
            var port = f.energy.energy();
            h.assertTrue(port.receiveEnergy(Integer.MAX_VALUE, true) == Math.min(Integer.MAX_VALUE, capacity)
                    && f.controller.energyStored() == 0, "FE simulation is bounded only by buffer space and does not mutate it");
            fillEnergyBuffer(h, f);
            h.assertTrue(port.receiveEnergy(Integer.MAX_VALUE, false) == 0, "full buffer rejects additional FE");
            f.controller.toggleNetworkEnergy();
            var input = AEItemKey.of(Items.BRICKS); var result = AEItemKey.of(Items.GOLD_INGOT);
            f.hatch.inventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(input, 1)), List.of(new GenericStack(result, 1))));
            var entry = f.hatch.entries().getFirst();
            long cost = 2_000_000, copies = capacity / cost;
            f.store.put(LightningKey.HIGH_VOLTAGE, Long.MAX_VALUE);
            var quote = LargeFactoryExecutor.quote(f.hatch, entry, Map.of(input, 1L), Long.MAX_VALUE);
            h.assertTrue(quote != null && quote.copies() == copies && quote.energy() == copies * cost
                    && f.controller.energyStored() == capacity && f.store.get(LightningKey.HIGH_VOLTAGE) == Long.MAX_VALUE,
                    "unlimited demand and lightning cannot overflow the FE bill or spend resources during a quote");
            f.store.put(LightningKey.HIGH_VOLTAGE, copies * 2 + 1);
            var output = new KeyCounter();
            for (int batch = 0; batch < 2; batch++) {
                long accepted = LargeFactoryExecutor.execute(f.hatch, entry, Map.of(input, 1L), Long.MAX_VALUE,
                        produced -> { produced.forEach(stack -> output.add(stack.getKey(), stack.getLongValue())); return true; }, false);
                h.assertTrue(accepted == copies && f.controller.energyStored() == capacity - copies * cost,
                        "batch exceeds the former FE/t cap and pays exactly its affordable 2x recipe bill");
                h.assertTrue(f.hatch.account().lastEnergyFE == copies * cost && f.hatch.account().empty(),
                        "committed energy audit and resource account remain exact");
                if (batch == 0) fillEnergyBuffer(h, f);
            }
            h.assertTrue(output.get(result) == copies * 2 && f.store.get(LightningKey.HIGH_VOLTAGE) == 1,
                    "same-tick refill and second batch pay all lightning and produce exactly once");
            long remaining = f.controller.energyStored();
            h.assertTrue(LargeFactoryExecutor.execute(f.hatch, entry, Map.of(input, 1L), 1, produced -> true, false) == 0
                    && f.controller.energyStored() == remaining && f.store.get(LightningKey.HIGH_VOLTAGE) == 1
                    && f.hatch.account().empty(), "external-only mode still rejects an unaffordable recipe without charging it");
            f.controller.toggleNetworkEnergy();
            h.assertTrue(LargeFactoryExecutor.execute(f.hatch, entry, Map.of(input, 1L), 1, produced -> true, false) == 1
                    && f.controller.energyStored() == 0 && f.store.get(LightningKey.HIGH_VOLTAGE) == 0
                    && f.hatch.account().lastEnergyFE == cost && f.hatch.account().empty(),
                    "ME energy still funds only the actual external-buffer shortfall");
            h.assertTrue(h.getLevel().getGameTime() == tick, "all receipts and commits occurred in one physical tick");
            h.succeed();
        });
    }

    private static void fillEnergyBuffer(GameTestHelper h, Fixture f) {
        long remaining = f.controller.energyCapacity() - f.controller.energyStored();
        while (remaining > 0) {
            int expected = (int) Math.min(Integer.MAX_VALUE, remaining);
            h.assertTrue(f.energy.energy().receiveEnergy(Integer.MAX_VALUE, false) == expected,
                    "each real FE receipt is limited by buffer space, without a shared tick quota");
            remaining -= expected;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void passiveHighEnergyBatchUsesAvailableFEWithoutATickCeiling(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var input = AEItemKey.of(Items.BRICKS); var result = AEItemKey.of(Items.GOLD_INGOT);
            f.hatch.inventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(input, 1)), List.of(new GenericStack(result, 1))));
            fillEnergyBuffer(h, f);
            f.controller.toggleNetworkEnergy(); f.hatch.togglePassive();
            f.store.put(input, 100); f.store.put(LightningKey.HIGH_VOLTAGE, 100);
            long copies = f.controller.energyCapacity() / 2_000_000;
            h.assertTrue(f.hatch.passiveStep(), "passive high-energy batch executes");
            h.assertTrue(f.store.get(input) == 100 - copies && f.store.get(result) == copies
                    && f.store.get(LightningKey.HIGH_VOLTAGE) == 100 - copies
                    && f.controller.energyStored() == f.controller.energyCapacity() - copies * 2_000_000
                    && f.hatch.account().empty(), "passive sample is counted once and full resource costs are paid");
            long extractions = f.store.actualExtractions;
            h.assertTrue(!f.hatch.passiveStep() && f.store.actualExtractions == extractions && f.hatch.account().empty(),
                    "insufficient FE cannot extract a second sample or produce unpaid results");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void unlimitedT4AcceptsLargeBatchesWhileStillChargingRealResources(GameTestHelper h) {
        var fixture = new Fixture(h, false, false);
        h.setBlock(fixture.pos(LargeFactoryStructure.CORE), LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T4));
        fixture.ready(f -> {
            h.assertTrue(LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T1) == 1024
                    && LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T2) == 16_384
                    && LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T3) == 262_144
                    && LargeFactoryConfig.operations(LargeFactoryComponent.CORE_T4) == LargeFactoryOperationBudget.UNLIMITED,
                    "new default core capacities are loaded");
            var entry = f.pattern(1);
            f.controller.receiveEnergy(100_000_000, false); f.controller.toggleNetworkEnergy();
            f.store.put(LightningKey.HIGH_VOLTAGE, 2_000_000);
            var output = new KeyCounter();
            long accepted = LargeFactoryExecutor.execute(f.hatch, entry, Map.of(STONE, 1L), Long.MAX_VALUE, produced -> {
                produced.forEach(stack -> output.add(stack.getKey(), stack.getLongValue())); return true;
            }, false);
            h.assertTrue(accepted == 2_000_000 && output.get(DIAMOND) == 4_000_000,
                    "T4 exceeds the old cap and accepts only the resource-funded part");
            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 0 && f.controller.energyStored() == 60_000_000,
                    "unlimited operation budget still pays every lightning and FE cost");
            h.assertTrue(f.controller.budget().remainingOperations(h.getLevel().getGameTime()) == LargeFactoryOperationBudget.UNLIMITED,
                    "completed work cannot exhaust an unlimited core");
            h.assertTrue(LargeFactoryExecutor.execute(f.hatch, entry, Map.of(STONE, 1L), 1, produced -> true, false) == 0,
                    "unlimited core refuses unpaid work");
            // The hatch caches available stock per tick. Direct fixture writes bypass the hatch.
            f.store.put(LightningKey.HIGH_VOLTAGE, 4096);
            h.runAfterDelay(1, () -> {
                var provider = com.moakiee.ae2lt.integration.neoeco.NeoEcoIntegration.processingBatchProviders().apply(f.hatch);
                long offer = 3_000_000_000L;
                h.assertTrue(provider != null && provider.getBatchCapacity(entry.pattern) >= offer,
                        "ECO can offer a long-sized batch to a T4 hatch");
                long leftover = provider.pushBatch(entry.pattern, f.inputs(1), offer);
                h.assertTrue(leftover == offer - 4096, "ECO must receive the unpaid remainder, got " + leftover);
                h.assertTrue(f.hatch.account().resources.getOrDefault(DIAMOND, 0L) == 8192,
                        "the hatch must own the output of exactly 4096 copies");
                h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 0, "each accepted copy costs one HV lightning");
                h.assertTrue(f.controller.energyStored() == 60_000_000 - 4096 * 20,
                        "only accepted copies consume FE");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void ordinaryRecipesUseOnlyTheirOwnMeEnergyAndExternalOnlyStopsNewWithdrawals(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1); f.store.put(LightningKey.HIGH_VOLTAGE, 2);
            f.controller.toggleNetworkEnergy();
            h.assertTrue(!f.hatch.pushPattern(entry.pattern, f.inputs(1)), "external-only mode cannot borrow idle ME energy");
            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 2, "quote failure does not charge Lightning");
            f.controller.toggleNetworkEnergy();
            h.assertTrue(f.hatch.pushPattern(entry.pattern, f.inputs(1), out -> true), "automatic ME energy must power a recipe with no external FE");
            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 1 && f.hatch.account().energyCreditAE == 0, "ME cost commits once without keeping a reusable credit");
            h.assertTrue(f.controller.energyStored() == 0 && f.expanded.account().empty(), "other hatch and external buffer remain separate");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void blockedProductsDoNotFollowAHatchIntoANewNetwork(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1); f.store.put(LightningKey.HIGH_VOLTAGE, 1); f.store.accept = false;
            h.assertTrue(f.hatch.pushPattern(entry.pattern, f.inputs(1)), "production accepted before normal CPU return");
            var original = f.hatch.account().origin;
            h.setBlock(f.pos(PATTERN).south(), Blocks.AIR);
            h.runAfterDelay(2, () -> h.setBlock(f.pos(PATTERN).south(), AEBlocks.CREATIVE_ENERGY_CELL.block()));
            h.startSequence().thenWaitUntil(() -> {
                h.assertTrue(h.getTick() > 25 && f.hatch.ready(), "new network reconnects");
                h.assertTrue(!f.hatch.getMainNode().getGrid().getService(LargeFactoryNetworkIdentity.class).contains(original), "replacement node is a different external anchor");
            }).thenExecute(() -> {
                var newStore = new Store(); f.hatch.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(newStore, 0));
                f.hatch.flushRetained();
                h.assertTrue(newStore.get(DIAMOND) == 0 && f.hatch.account().resources.getOrDefault(DIAMOND, 0L) == 2,
                        "owned outputs stay with their original network until explicit recovery");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void failedStructureAndReformationKeepTheSameExternalReturnAnchor(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1); f.store.put(LightningKey.HIGH_VOLTAGE, 1); f.store.accept = false;
            h.assertTrue(f.hatch.pushPattern(entry.pattern, f.inputs(1)), "retained product fixture");
            var origin = f.hatch.account().origin;
            var corner = f.pos(BlockPos.ZERO);
            h.setBlock(corner, Blocks.AIR);
            h.runAfterDelay(3, () -> h.setBlock(corner, LargeFactoryRegistration.block(LargeFactoryComponent.FRAME)));
            h.startSequence().thenWaitUntil(() -> {
                h.assertTrue(h.getTick() > 25 && f.hatch.ready(), "same factory reconnects");
                h.assertTrue(f.hatch.getMainNode().getGrid().getService(LargeFactoryNetworkIdentity.class).contains(origin), "external anchor survives grid split and merge");
            }).thenExecute(() -> {
                f.store.accept = true;
                // Global test mounts belong to a particular grid instance; remount if AE2 chose the other grid during merge.
                var service = f.hatch.getMainNode().getGrid().getStorageService(); service.addGlobalStorageProvider(m -> m.mount(f.store, 0));
                f.hatch.flushRetained();
            }).thenWaitUntil(() -> {
                h.assertTrue(f.store.get(DIAMOND) == 2 && f.hatch.account().empty(), "return survives disassembly without re-execution");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_reload", timeoutTicks = 300)
    public static void recipeReplacementRevokesCachedSuccessBeforeAnyPayment(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1); f.store.put(LightningKey.HIGH_VOLTAGE, 10);
            h.assertTrue(f.hatch.bindRecipe(entry, Map.of(STONE, 1L)) != null, "initial successful binding");
            var manager = h.getLevel().getRecipeManager(); var original = List.copyOf(manager.getRecipes());
            try {
                manager.replaceRecipes(original.stream().filter(r -> !r.id().equals(ResourceLocation.parse("a_large_factory:base"))).toList());
                h.assertTrue(!f.hatch.pushPattern(entry.pattern, f.inputs(1)), "removed source cannot execute through cached pattern identity");
                h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 10 && f.hatch.account().empty(), "rejected stale recipe neither charges nor produces");
            } finally { manager.replaceRecipes(original); }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void dirtyModeSwitchMountsAndUnmountsExactlyOnce(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var service = (appeng.me.service.CraftingService) f.hatch.getMainNode().getGrid().getCraftingService();
            var item = PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(STONE, 1)), List.of(new GenericStack(DIAMOND, 2)));
            var pattern = PatternDetailsHelper.decodePattern(item, h.getLevel());
            f.hatch.togglePassive();
            f.hatch.inventory().setItemDirect(0, item);
            f.hatch.togglePassive();
            h.startSequence().thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing(), "pattern published"))
                    .thenExecute(() -> {
                        var providers = service.getProviders(pattern).iterator();
                        h.assertTrue(providers.hasNext() && providers.next() == f.hatch && !providers.hasNext(),
                                "mode switch must register the hatch exactly once");
                        f.hatch.inventory().setItemDirect(0, ItemStack.EMPTY);
                    }).thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing(), "pattern withdrawn"))
                    .thenExecute(() -> h.assertTrue(!service.getCraftingFor(DIAMOND).contains(pattern)
                                    && !service.getProviders(pattern).iterator().hasNext(),
                            "removal clears both the crafting plan and provider indexes"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void catalogIndexRejectsStaleAndForeignEntriesAndTracksCompaction(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var first = f.pattern(1);
            var retained = new LargeFactoryHatchBlockEntity.Entry[1];
            var two = PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(STONE, 2)), List.of(new GenericStack(DIAMOND, 4)));
            f.hatch.inventory().setItemDirect(1, two);
            f.expanded.inventory().setItemDirect(0, two.copy());
            h.startSequence().thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing() && !f.expanded.patternIndexing(), "replacement catalogs published"))
                    .thenExecute(() -> {
                        retained[0] = f.hatch.entries().getLast();
                        h.assertTrue(f.hatch.bindRecipe(retained[0], Map.of(STONE, 2L)) != null, "last entry binds");
                        h.assertTrue(f.hatch.bindRecipe(f.expanded.entries().getFirst(), Map.of(STONE, 2L)) == null, "same slot and pattern on another hatch is foreign");
                        f.hatch.inventory().setItemDirect(0, ItemStack.EMPTY);
                        h.assertTrue(f.hatch.bindRecipe(first, Map.of(STONE, 1L)) == null, "removed entry is revoked immediately");
                    }).thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing(), "compacted catalog published"))
                    .thenExecute(() -> {
                        h.assertTrue(f.hatch.entries().size() == 1 && f.hatch.entries().getFirst() == retained[0], "unchanged entry retained across compaction");
                        h.assertTrue(f.hatch.bindRecipe(retained[0], Map.of(STONE, 2L)) != null, "retained entry uses new index");
                        f.hatch.inventory().setItemDirect(1, PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(STONE, 3)), List.of(new GenericStack(DIAMOND, 6))));
                        h.assertTrue(f.hatch.bindRecipe(retained[0], Map.of(STONE, 2L)) == null, "replacement revokes old identity immediately");
                    }).thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing(), "new identity published"))
                    .thenExecute(() -> {
                        h.assertTrue(f.hatch.bindRecipe(retained[0], Map.of(STONE, 2L)) == null, "old index cannot authenticate replacement identity");
                        h.assertTrue(f.hatch.bindRecipe(f.hatch.entries().getFirst(), Map.of(STONE, 3L)) != null, "replacement binds normally");
                    }).thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void patternIdentityLookupIsInvalidatedByCatalogPublication(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1);
            var definitions = new java.util.concurrent.atomic.AtomicInteger();
            var caller = new appeng.api.crafting.IPatternDetails() {
                @Override public AEItemKey getDefinition() { definitions.incrementAndGet(); return entry.pattern.getDefinition(); }
                @Override public IInput[] getInputs() { return entry.pattern.getInputs(); }
                @Override public List<GenericStack> getOutputs() { return entry.pattern.getOutputs(); }
                @Override public boolean supportsPushInputsToExternalInventory() { return true; }
                @Override public int hashCode() { throw new AssertionError("identity lookup must not hash execution details"); }
                @Override public boolean equals(Object other) { throw new AssertionError("identity lookup must not compare execution details"); }
            };
            for (int i = 0; i < 1000; i++) h.assertTrue(f.hatch.find(caller) == entry, "equivalent execution object resolves");
            h.assertTrue(definitions.get() == 1, "definition matching occurs once per observed object");
            f.hatch.toggleEntry(0);
            h.assertTrue(f.hatch.find(caller) == null, "disabled entry is not retained by identity cache");
            f.hatch.toggleEntry(0);
            h.assertTrue(f.hatch.find(caller) == entry, "enabled entry resolves again");
            f.hatch.inventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(STONE, 2)), List.of(new GenericStack(DIAMOND, 4))));
            h.assertTrue(f.hatch.find(caller) == null, "replaced definition is not retained by identity cache");
            h.startSequence().thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing(), "replacement catalog published within native work budget"))
                    .thenExecute(() -> {
                        h.assertTrue(f.hatch.find(caller) == null, "old execution object stays revoked after publication");
                        var replacement = f.hatch.entries().getFirst();
                        h.assertTrue(f.hatch.find(replacement.pattern) == replacement, "replacement definition resolves normally");
                    }).thenSucceed();
        });
    }

    private static com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU createCpu(
            GameTestHelper h, appeng.api.networking.IGrid grid) {
        var host = new com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuHost() {
            @Override public boolean isCpuActive() { return true; }
            @Override public appeng.api.networking.IGrid getGrid() { return grid; }
            @Override public IActionSource getActionSource() { return IActionSource.empty(); }
            @Override public net.minecraft.world.level.Level getLevel() { return h.getLevel(); }
            @Override public void markCpuDirty() { }
            @Override public Component getDisplayName() { return Component.literal("Large factory CPU"); }
        };
        return new com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU(host, Long.MAX_VALUE, 31, Long.MAX_VALUE, false);
    }

    private static LargeFactoryHatchBlockEntity.Entry installCrystal(Fixture f) {
        f.process.inventory().setStackInSlot(0, new ItemStack(LargeFactoryRegistration.PROCESS_CORES
                .get(LargeFactoryRecipeAccess.Process.CATALYZER).get()));
        f.crystal.inventory().setItemDirect(0, new ItemStack(ModBlocks.FLAWLESS_BUDDING_OVERLOAD_CRYSTAL.get(), 8));
        return f.crystal.entries().stream().filter(e -> e.virtualRecipe.getPath()
                .equals("crystal_catalyzer/flawless_budding_overload_crystal")).findFirst().orElseThrow();
    }

    @GameTest(template = "empty", batch = "crystal_passive", timeoutTicks = 300)
    public static void passiveCrystalChargesTwoBatchesAndRetainsThePaidOutput(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = installCrystal(f);
            var grid = f.crystal.getMainNode().getGrid();
            grid.getStorageService().addGlobalStorageProvider(m -> m.mount(f.store, 0));
            var water = AEFluidKey.of(Fluids.WATER);
            var product = entry.pattern.getPrimaryOutput().what();
            f.store.put(water, 2000);
            f.store.put(LightningKey.HIGH_VOLTAGE, 2);
            f.controller.receiveEnergy(400_000, false);
            f.controller.toggleNetworkEnergy();
            f.store.accept = false;
            f.crystal.togglePassive();
            h.assertTrue(f.crystal.getAvailablePatterns().isEmpty(), "passive crystals publish no patterns");
            h.startSequence().thenWaitUntil(() -> {
                f.crystal.passiveStep();
                h.assertTrue(f.crystal.account().resources.getOrDefault(product, 0L) == 1024, "two full T1 batches");
            }).thenExecute(() -> {
                h.assertTrue(f.store.get(water) == 0 && f.store.get(LightningKey.HIGH_VOLTAGE) == 0
                        && f.controller.energyStored() == 0 && f.crystal.account().lastOperations == 2,
                        "pay once per batch");
                f.crystal.togglePassive();
                f.store.accept = true;
            }).thenWaitUntil(() -> h.assertTrue(f.store.get(product) == 1024 && f.crystal.account().empty(),
                    "paid output survives mode switch")).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_crystal_reload", timeoutTicks = 300)
    public static void pendingCrystalJobSurvivesUnchangedRecipeReload(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            f.process.inventory().setStackInSlot(0, new ItemStack(LargeFactoryRegistration.PROCESS_CORES
                    .get(LargeFactoryRecipeAccess.Process.CATALYZER).get()));
            f.crystal.inventory().setItemDirect(0, new ItemStack(Items.BUDDING_AMETHYST));
            var old = f.crystal.entries().getFirst();
            var output = old.pattern.getPrimaryOutput();
            var grid = f.crystal.getMainNode().getGrid();
            var crafting = (appeng.me.service.CraftingService) grid.getCraftingService();
            grid.getStorageService().addGlobalStorageProvider(m -> m.mount(f.store, 0));
            var water = AEFluidKey.of(Fluids.WATER);
            f.store.put(water, 1000);
            f.store.put(LightningKey.HIGH_VOLTAGE, 1);
            f.controller.receiveEnergy(200_000, false);
            f.controller.toggleNetworkEnergy();
            var cpu = createCpu(h, grid);
            var used = new KeyCounter();
            used.add(water, 1000);
            var plan = new appeng.crafting.CraftingPlan(output, 100, false, false, used,
                    new KeyCounter(), new KeyCounter(), Map.of(old.pattern, 1L));
            var result = cpu.getCraftingLogic().trySubmitJob(grid, plan, IActionSource.empty(), null);
            h.assertTrue(result.successful(), "crystal CPU submit: " + result);
            var manager = h.getLevel().getRecipeManager();
            manager.replaceRecipes(List.copyOf(manager.getRecipes()));
            h.startSequence().thenWaitUntil(() -> h.assertTrue(!f.crystal.entries().isEmpty(), "catalog rebuilt"))
                    .thenExecute(() -> {
                        var current = f.crystal.find(old.pattern);
                        h.assertTrue(current != null && current != old && crafting.getProviders(old.pattern).iterator().hasNext(),
                                "pending definition resolves to the new entry");
                    }).thenWaitUntil(() -> {
                        cpu.getCraftingLogic().tickCraftingLogic(grid.getEnergyService(), crafting, 32, Long.MAX_VALUE);
                        h.assertTrue(!cpu.getCraftingLogic().hasJob(), "pending order finishes after reload");
                    }).thenExecute(() -> h.assertTrue(f.store.get(output.what()) == output.amount()
                                    && f.store.get(water) == 0 && f.store.get(LightningKey.HIGH_VOLTAGE) == 0
                                    && f.controller.energyStored() == 0 && f.crystal.account().empty(),
                            "one order consumes and returns exactly one batch"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void realTimeWheelCpuFinishesDependentProcessingChainInOneTick(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var first = f.pattern(1).pattern;
            var emerald = AEItemKey.of(Items.EMERALD);
            f.hatch.inventory().setItemDirect(1, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(DIAMOND, 1)), List.of(new GenericStack(emerald, 3))));
            var second = PatternDetailsHelper.decodePattern(f.hatch.inventory().getStackInSlot(1), h.getLevel());
            f.store.put(STONE, 2); f.store.put(LightningKey.HIGH_VOLTAGE, 6);
            f.controller.receiveEnergy(120, false); f.controller.toggleNetworkEnergy();
            var grid = f.hatch.getMainNode().getGrid();
            var cpu = createCpu(h, grid);
            var used = new KeyCounter(); used.add(STONE, 2);
            var plan = new appeng.crafting.CraftingPlan(new GenericStack(emerald, 12), 100, false, false,
                    used, new KeyCounter(), new KeyCounter(), Map.of(first, 2L, second, 4L));
            var crafting = (appeng.me.service.CraftingService) grid.getCraftingService();
            h.startSequence().thenWaitUntil(() -> h.assertTrue(crafting.getProviders(first).iterator().hasNext()
                            && crafting.getProviders(second).iterator().hasNext(), "real AE2 pattern publication"))
                    .thenExecute(() -> {
                        var result = cpu.getCraftingLogic().trySubmitJob(grid, plan, IActionSource.empty(), null);
                        h.assertTrue(result.successful(), "real CPU submit: " + result);
                        long tick = h.getLevel().getGameTime();
                        cpu.getCraftingLogic().tickCraftingLogic(grid.getEnergyService(), (appeng.me.service.CraftingService) grid.getCraftingService(), 32, Long.MAX_VALUE);
                        h.assertTrue(!cpu.getCraftingLogic().hasJob() && !cpu.isBusy(), "dependent chain must fully finish in one CPU pass");
                        h.assertTrue(h.getLevel().getGameTime() == tick && f.store.get(emerald) == 12, "same-tick physical products reach ME storage once");
                        h.assertTrue(f.store.get(STONE) == 0 && f.store.get(DIAMOND) == 0 && f.store.get(LightningKey.HIGH_VOLTAGE) == 0, "chain materials and six fees settle exactly");
                        h.assertTrue(f.hatch.account().empty() && f.controller.energyStored() == 0, "no duplicated deferred products or leftover FE");
                    }).thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void ledgerRoundTripAndDuplicatedBlockNbtCannotCopyOwnedEnergy(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            f.controller.receiveEnergy(1000, false);
            var ledger = LargeFactoryLedger.get(h.getLevel());
            var saved = ledger.save(new CompoundTag(), h.getLevel().registryAccess());
            try {
                var load = LargeFactoryLedger.class.getDeclaredMethod("load", CompoundTag.class, HolderLookup.Provider.class);
                load.setAccessible(true);
                var restored = (LargeFactoryLedger) load.invoke(null, saved, h.getLevel().registryAccess());
                var position = f.controller.getBlockPos();
                h.assertTrue(restored.claim(f.controller.machineId(), h.getLevel(), position).externalFE == 1000, "authoritative FE survives SavedData round trip");
                h.assertTrue(restored.claim(f.controller.machineId(), h.getLevel(), position.east()) == null, "same copied identity cannot claim resources at a new location");
                var block = f.controller.saveWithoutMetadata(h.getLevel().registryAccess());
                h.assertTrue(!block.contains("ExternalFE"), "block NBT must not contain a second spendable FE amount");
                f.controller.releaseEnergy();
                var parcel = ledger.parcel(f.controller.machineId());
                h.assertTrue(parcel != null && parcel.energyCreditAE == appeng.api.config.PowerUnit.FE.convertTo(appeng.api.config.PowerUnit.AE, 1000), "controller removal retains exact recoverable energy");
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void eachEnergyAndProductionMutationDirtiesOnlyAuthoritativeResourceData(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1);
            f.store.put(LightningKey.HIGH_VOLTAGE, 8);
            f.controller.toggleNetworkEnergy();
            var ledger = LargeFactoryLedger.get(h.getLevel());
            var registry = h.getLevel().registryAccess();
            var controllerNbt = f.controller.saveWithoutMetadata(registry);
            var hatchNbt = f.hatch.saveWithoutMetadata(registry);
            ledger.setDirty(false);
            h.assertTrue(f.controller.receiveEnergy(1000, false) == 1000 && ledger.isDirty(), "FE receipt immediately dirties SavedData");
            var produced = new KeyCounter();
            for (int i = 0; i < 8; i++) {
                ledger.setDirty(false);
                h.assertTrue(f.hatch.pushPattern(entry.pattern, f.inputs(1), out -> {
                    h.assertTrue(ledger.isDirty(), "durable commit is dirty before the output callback");
                    out.forEach(e -> produced.add(e.getKey(), e.getLongValue())); return true;
                }), "successive single-copy commit");
                h.assertTrue(ledger.isDirty(), "every commit remains observable after a save clears dirty state");
            }
            h.assertTrue(produced.get(DIAMOND) == 16 && f.controller.energyStored() == 840 && f.hatch.account().empty(), "eight exact payments and returns");
            h.assertTrue(controllerNbt.equals(f.controller.saveWithoutMetadata(registry))
                    && hatchNbt.equals(f.hatch.saveWithoutMetadata(registry)), "resource execution does not mutate block NBT");
            try {
                var load = LargeFactoryLedger.class.getDeclaredMethod("load", CompoundTag.class, HolderLookup.Provider.class);
                load.setAccessible(true);
                var restored = (LargeFactoryLedger) load.invoke(null, ledger.save(new CompoundTag(), registry), registry);
                h.assertTrue(restored.claim(f.controller.machineId(), h.getLevel(), f.controller.getBlockPos()).externalFE == 840, "post-commit FE reloads from the ledger");
                var restoredHatch = restored.claim(f.hatch.accountId(), h.getLevel(), f.hatch.getBlockPos());
                h.assertTrue(restoredHatch.commitSequence == 8 && restoredHatch.empty(), "delivered outputs cannot reappear after reload");
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void capturedMembershipRejectsWrongOwnerAndOldFormation(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var old = f.controller.membership(f.hatch.getBlockPos(), f.controller.machineId());
            h.assertTrue(old != null && f.controller.owns(old), "valid member captures the live formation");
            h.assertTrue(f.controller.membership(f.hatch.getBlockPos(), UUID.randomUUID()) == null
                    && f.controller.membership(f.controller.getBlockPos().above(20), f.controller.machineId()) == null, "foreign id and position cannot acquire membership");
            f.hatch.bind(f.controller.getBlockPos(), UUID.randomUUID());
            h.assertTrue(f.hatch.controller() == null, "a public bind cannot forge ownership");
            f.hatch.bind(f.controller.getBlockPos(), f.controller.machineId());
            h.assertTrue(f.hatch.controller() == f.controller, "restored valid binding resolves");
            var frame = f.pos(BlockPos.ZERO);
            h.setBlock(frame, Blocks.STONE);
            h.assertTrue(!f.controller.owns(old) && f.hatch.controller() == null, "invalidation revokes captured membership synchronously");
            h.setBlock(frame, LargeFactoryRegistration.block(LargeFactoryComponent.FRAME));
            h.startSequence().thenWaitUntil(() -> h.assertTrue(f.controller.formed() && f.hatch.ready(), "factory reformed"))
                    .thenExecute(() -> h.assertTrue(!f.controller.owns(old)
                            && f.controller.membership(f.hatch.getBlockPos(), f.controller.machineId()) != old,
                            "an old member token never inherits the replacement formation"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void builderUsesActualInventoryAndHonorsCancelledPlacements(GameTestHelper h) {
        checkBuilder(h, false);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void creativeBuilderNeedsNoMaterialsAndHonorsCancelledPlacements(GameTestHelper h) {
        checkBuilder(h, true);
    }

    @SuppressWarnings("unchecked")
    private static void checkBuilder(GameTestHelper h, boolean creative) {
        h.setBlock(CONTROLLER, LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER));
        LargeFactoryControllerBlockEntity controller = h.getBlockEntity(CONTROLLER);
        var level = h.getLevel();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "FactoryBuilderQA"));
        player.setGameMode(creative ? net.minecraft.world.level.GameType.CREATIVE : net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(controller.getBlockPos().getX() + .5, controller.getBlockPos().getY(), controller.getBlockPos().getZ() - 1.5);
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
        if (!creative) player.getInventory().setItem(8, new ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.FRAME), 2));
        var protectedPos = LargeFactoryStructure.worldPosition(controller.getBlockPos(), BlockPos.ZERO, Direction.NORTH);
        Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent> denied = event -> {
            if (event.getLevel() == level && event.getPos().equals(protectedPos)) event.setCanceled(true);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(denied);
        Map<UUID, net.minecraft.server.level.ServerPlayer> players;
        try {
            var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); field.setAccessible(true);
            players = (Map<UUID, net.minecraft.server.level.ServerPlayer>) field.get(player.server.getPlayerList());
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        players.put(player.getUUID(), player);
        try {
            int buildBefore = LargeFactoryWorkBudget.snapshot(level)[LargeFactoryWorkBudget.Work.BUILD.ordinal()];
            var builder = new LargeFactoryBuilder(); builder.start(player); builder.tick(controller);
            h.assertTrue(level.getBlockState(protectedPos).isAir(), "cancelled placement cannot bypass protection");
            int placed = 0;
            for (var cell : LargeFactoryStructure.cells()) if (level.getBlockState(LargeFactoryStructure.worldPosition(controller.getBlockPos(), cell.localPosition(), Direction.NORTH))
                    .is(LargeFactoryRegistration.block(LargeFactoryComponent.FRAME))) placed++;
            h.assertTrue((creative ? placed > 2 : placed == 2) && player.getInventory().getItem(8).isEmpty(),
                    creative ? "creative places frames without material stacks" : "only two real frame items placed");
            if (creative) {
                var rear = LargeFactoryStructure.worldPosition(controller.getBlockPos(), new BlockPos(1, 0, 2), Direction.NORTH);
                h.assertTrue(level.getBlockState(rear).is(LargeFactoryRegistration.block(LargeFactoryComponent.CASING)),
                        "creative also fills rear casings without materials");
                h.assertTrue(level.getBlockState(LargeFactoryStructure.worldPosition(controller.getBlockPos(),
                        LargeFactoryStructure.CORE, Direction.NORTH)).isAir(), "builder leaves processing core to the player");
            }
            h.assertTrue(player.getMainHandItem().is(Items.DIAMOND), "held item restored after building");
            int buildUsed = LargeFactoryWorkBudget.snapshot(level)[LargeFactoryWorkBudget.Work.BUILD.ordinal()] - buildBefore;
            h.assertTrue(buildUsed > 0 && buildUsed <= 16, "bounded per-tick builder work: " + buildUsed);
        } finally { players.remove(player.getUUID()); net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(denied); }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void recipeViewerExamplesFormAndMatchTheirMaterialLists(GameTestHelper h) {
        for (boolean firmament : new boolean[]{false, true}) {
            var recipe = com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes.largeFactory(firmament);
            h.assertTrue(recipe.cells().size() == 27 && recipe.materials().stream().mapToInt(m -> m.count()).sum() == 27,
                    "preview has exactly 27 cells and matching material counts");
            for (var facing : Direction.Plane.HORIZONTAL) {
                Map<BlockPos, LargeFactoryComponent> parts = new HashMap<>();
                for (var cell : recipe.cells()) parts.put(LargeFactoryStructure.worldPosition(CONTROLLER, cell.localPos(), facing),
                        LargeFactoryRegistration.component(cell.state()));
                var scan = LargeFactoryStructure.scan(CONTROLLER, facing, p -> true, parts::get,
                        p -> LargeFactoryStructure.FirmamentReadiness.READY);
                h.assertTrue(scan.status() == LargeFactoryStructure.Status.VALID,
                        "recipe viewer example must satisfy the real scanner at " + facing + ": " + scan.diagnostics());
            }
        }
        h.succeed();
    }

    @GameTest(template = "wide", batch = "large_factory_performance", timeoutTicks = 800)
    public static void boundedWorkOn16FactoriesAnd32768NetworkKeys(GameTestHelper h) {
        var factories = new ArrayList<Fixture>();
        for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) factories.add(new Fixture(h, false, false, new BlockPos(x * 16, 0, z * 16)));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(factories.stream().allMatch(f -> f.expanded.ready()), "16 independent factories formed and powered"))
                .thenExecute(() -> {
                    var irrelevant = new ArrayList<AEKey>();
                    for (int i = 0; i < 2048; i++) {
                        var item = new ItemStack(Items.PAPER); final int index = i;
                        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, item, tag -> tag.putInt("FactoryPerfKey", index));
                        irrelevant.add(AEItemKey.of(item));
                    }
                    for (var f : factories) {
                        for (var key : irrelevant) f.store.put(key, 64);
                        f.expanded.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(f.store, 0));
                        for (int slot = 0; slot < 144; slot++) f.expanded.inventory().setItemDirect(slot, PatternDetailsHelper.encodeProcessingPattern(
                                List.of(new GenericStack(STONE, slot + 1)), List.of(new GenericStack(DIAMOND, 2L * (slot + 1)))));
                        f.expanded.togglePassive();
                    }
                }).thenWaitUntil(() -> h.assertTrue(factories.stream().noneMatch(f -> f.expanded.patternIndexing()), "all 2304 patterns indexed"))
                .thenExecute(() -> new PerformanceRun(h, factories).sample());
    }

    private static final class PerformanceRun {
        final GameTestHelper h; final List<Fixture> factories;
        final com.google.gson.JsonArray results = new com.google.gson.JsonArray();
        final List<Long> durations = new ArrayList<>();
        final List<Long> singleDurations = new ArrayList<>();
        final Map<String, Long> completeTickDurations = new java.util.HashMap<>();
        final Map<String, Long> sectionTotals = new java.util.HashMap<>();
        final Map<BlockPos, Integer> owners = new java.util.HashMap<>();
        long coldPeak;
        final java.lang.reflect.Field passiveFlag;
        int phase, tick; long calls, enumerations, produced, gcStart;
        PerformanceRun(GameTestHelper h, List<Fixture> factories) {
            this.h = h; this.factories = factories; gcStart = gc();
            try { passiveFlag = LargeFactoryHatchBlockEntity.class.getDeclaredField("passive"); passiveFlag.setAccessible(true); }
            catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            // Pause only automatic scheduling between samples so measured work includes the actual production.
            // The production passive executor, quotas, matching and every real AE2 call remain unchanged.
            factories.forEach(f -> mode(f, false));
            for (int index = 0; index < factories.size(); index++) {
                var f = factories.get(index);
                owners.put(f.controller.getBlockPos(), index);
                for (var hatch : f.controller.hatches()) owners.put(hatch.getBlockPos(), index);
            }
            LargeFactoryTiming.setReceiver((host, section, nanos) -> {
                var owner = owners.get(host.getBlockPos());
                if (owner == null || tick <= 5) return;
                String key = phase + ":" + host.getLevel().getGameTime() + ":" + owner;
                completeTickDurations.merge(key, nanos, Long::sum);
                sectionTotals.merge(section, nanos, Long::sum);
            });
        }
        void mode(Fixture f, boolean enabled) {
            try { passiveFlag.setBoolean(f.expanded, enabled); }
            catch (IllegalAccessException e) { throw new AssertionError(e); }
        }
        static long gc() { return java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(bean -> Math.max(0, bean.getCollectionTime())).sum(); }
        void sample() {
            long beforeCalls = factories.stream().mapToLong(f -> f.store.calls).sum();
            long beforeEnumerations = factories.stream().mapToLong(f -> f.store.enumerations).sum();
            long beforeOutput = factories.stream().mapToLong(f -> f.store.get(DIAMOND)).sum();
            long start = System.nanoTime();
            for (var f : factories) {
                long singleStart = System.nanoTime();
                long diagnostic = LargeFactoryTiming.begin();
                mode(f, phase != 1);
                try { for (int i = 0; i < 64; i++) {
                    if (phase == 1) f.expanded.flushRetained(); else f.expanded.passiveStep();
                } } finally { mode(f, false); LargeFactoryTiming.end(f.controller, "stress_64_calls", diagnostic); }
                long singleElapsed = System.nanoTime() - singleStart;
                if (tick >= 5) singleDurations.add(singleElapsed); else coldPeak = Math.max(coldPeak, singleElapsed);
            }
            long elapsed = System.nanoTime() - start;
            long newCalls = factories.stream().mapToLong(f -> f.store.calls).sum() - beforeCalls;
            long newEnumerations = factories.stream().mapToLong(f -> f.store.enumerations).sum() - beforeEnumerations;
            h.assertTrue(newEnumerations == 0, "factory hot path must not enumerate the network");
            h.assertTrue(LargeFactoryWorkBudget.snapshot(h.getLevel())[LargeFactoryWorkBudget.Work.NETWORK.ordinal()] <= 4096, "global actual network-call quota");
            if (tick++ >= 5) { durations.add(elapsed); calls += newCalls; enumerations += newEnumerations;
                produced += factories.stream().mapToLong(f -> f.store.get(DIAMOND)).sum() - beforeOutput; }
            if (durations.size() == 32) {
                durations.sort(Long::compare);
                var result = new com.google.gson.JsonObject();
                result.addProperty("scenario", List.of("missing_inputs", "full_output", "continuous_completions").get(phase));
                result.addProperty("factories", 16); result.addProperty("patterns", 2304); result.addProperty("network_keys", 32768);
                result.addProperty("warmup_ticks", 5); result.addProperty("sample_ticks", 32);
                result.addProperty("incremental_mean_ms", durations.stream().mapToLong(Long::longValue).average().orElseThrow() / 1_000_000.0);
                result.addProperty("incremental_p95_ms", durations.get(30) / 1_000_000.0);
                result.addProperty("incremental_max_ms", durations.get(31) / 1_000_000.0);
                singleDurations.sort(Long::compare);
                result.addProperty("single_factory_64_calls_mean_us", singleDurations.stream().mapToLong(Long::longValue).average().orElseThrow() / 1000.0);
                result.addProperty("single_factory_64_calls_p95_us", singleDurations.get((int) (singleDurations.size() * .95)) / 1000.0);
                result.addProperty("single_factory_64_calls_max_us", singleDurations.getLast() / 1000.0);
                result.addProperty("cold_factory_64_calls_max_us", coldPeak / 1000.0);
                var totals = new ArrayList<>(completeTickDurations.values()); totals.sort(Long::compare);
                if (!totals.isEmpty()) {
                    result.addProperty("complete_factory_tick_mean_us", totals.stream().mapToLong(Long::longValue).average().orElseThrow() / 1000.0);
                    result.addProperty("complete_factory_tick_p95_us", totals.get((int) (totals.size() * .95)) / 1000.0);
                    result.addProperty("complete_factory_tick_max_us", totals.getLast() / 1000.0);
                    result.addProperty("complete_factory_ticks_over_50us", totals.stream().filter(n -> n > 50_000).count());
                }
                result.add("profile_sections_total_ns", new com.google.gson.Gson().toJsonTree(sectionTotals));
                result.addProperty("actual_storage_calls", calls); result.addProperty("full_inventory_enumerations", enumerations);
                result.addProperty("produced_items_during_measured_work", produced);
                if (phase == 2) h.assertTrue(produced > 0, "continuous completion samples must include actual production");
                result.addProperty("process_gc_ms", gc() - gcStart); results.add(result);
                if (++phase == 3) {
                    LargeFactoryTiming.setReceiver(null);
                    try { java.nio.file.Files.writeString(java.nio.file.Path.of("large-factory-performance.json"), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(results) + "\n"); }
                    catch (java.io.IOException e) { throw new AssertionError(e); }
                    h.succeed(); return;
                }
                for (var f : factories) {
                    if (phase == 1) {
                        // Produce one real retained output before measuring blocked return attempts.
                        f.store.put(LightningKey.HIGH_VOLTAGE, 1); f.store.accept = false;
                    } else {
                        f.store.accept = true; f.expanded.flushRetained();
                        f.store.put(STONE, 10_000_000); f.store.put(LightningKey.HIGH_VOLTAGE, 10_000_000);
                    }
                }
                durations.clear(); singleDurations.clear(); completeTickDurations.clear(); sectionTotals.clear(); coldPeak = 0;
                tick = 0; calls = 0; enumerations = 0; produced = 0; gcStart = gc();
            }
            h.runAfterDelay(1, () -> {
                if (phase == 1) for (var f : factories) if (f.expanded.account().resources.isEmpty()) {
                    var entry = f.expanded.entries().getFirst();
                    f.expanded.pushPattern(entry.pattern, f.inputs(1));
                }
                sample();
            });
        }
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void passiveInputsCanComeFromAnActualAe2StorageBus(GameTestHelper h) {
        var f = new Fixture(h, false, false);
        var level = h.getLevel();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        var cable = h.absolutePos(f.pos(PATTERN).south());
        level.setBlockAndUpdate(cable, Blocks.AIR.defaultBlockState());
        appeng.api.parts.PartHelper.setPart(level, cable, null, player,
                appeng.core.definitions.AEParts.GLASS_CABLE.item(appeng.api.util.AEColor.TRANSPARENT));
        appeng.api.parts.PartHelper.setPart(level, cable, Direction.SOUTH, player, appeng.core.definitions.AEParts.STORAGE_BUS.asItem());
        level.setBlockAndUpdate(cable.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(cable.south(), Blocks.BARREL.defaultBlockState());
        var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) level.getBlockEntity(cable.south());
        barrel.setItem(0, new ItemStack(Items.STONE, 10));
        f.ready(ignored -> {
            f.pattern(1); f.store.put(LightningKey.HIGH_VOLTAGE, 10); f.controller.receiveEnergy(200, false);
            f.controller.toggleNetworkEnergy(); f.hatch.togglePassive();
            h.startSequence().thenWaitUntil(() -> h.assertTrue(f.hatch.passiveStep(), "real storage bus material receipt"))
                    .thenExecute(() -> {
                        long stones = 0, diamonds = f.store.get(DIAMOND);
                        for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
                            var item = barrel.getItem(slot);
                            if (item.is(Items.STONE)) stones += item.getCount();
                            if (item.is(Items.DIAMOND)) diamonds += item.getCount();
                        }
                        h.assertTrue(stones == 0 && diamonds == 20, "real bus withdrew ten inputs and returned twenty products once");
                        h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 0 && f.controller.energyStored() == 0, "bus path preserves recipe costs");
                    }).thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void crystalAndCoreHatchesExpandOldSavesTo36SlotsWithoutLosingContents(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var registries = h.getLevel().registryAccess();
            h.assertTrue(f.crystal.inventory().size() == 36 && f.process.inventory().getSlots() == 36, "new auxiliary hatches have 36 slots");
            var catalyst = new ItemStack(Items.BUDDING_AMETHYST, 8);
            f.crystal.inventory().setItemDirect(8, catalyst.copy());
            var oldCrystal = f.crystal.saveWithoutMetadata(registries); oldCrystal.putInt("SlotCount", 9);
            var crystal = new LargeFactoryHatchBlockEntity(f.crystal.getBlockPos(), f.crystal.getBlockState());
            crystal.loadWithComponents(oldCrystal, registries);
            h.assertTrue(crystal.inventory().size() == 36 && ItemStack.matches(crystal.inventory().getStackInSlot(8), catalyst),
                    "old nine-slot crystal hatch expands without moving or losing catalysts");
            crystal.inventory().setItemDirect(35, catalyst.copy());
            var crystalReloaded = new LargeFactoryHatchBlockEntity(f.crystal.getBlockPos(), f.crystal.getBlockState());
            crystalReloaded.loadWithComponents(crystal.saveWithoutMetadata(registries), registries);
            h.assertTrue(ItemStack.matches(crystalReloaded.inventory().getStackInSlot(35), catalyst), "crystal slot 36 survives save/reload");
            var processCore = new ItemStack(LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.SIMULATION).get());
            f.process.inventory().setStackInSlot(8, processCore.copy());
            var oldProcess = f.process.saveWithoutMetadata(registries); oldProcess.getCompound("ProcessCores").putInt("Size", 9);
            var process = new LargeFactoryAuxBlockEntity(f.process.getBlockPos(), f.process.getBlockState());
            process.loadWithComponents(oldProcess, registries);
            h.assertTrue(process.inventory().getSlots() == 36 && ItemStack.matches(process.inventory().getStackInSlot(8), processCore),
                    "old nine-slot core hatch expands without moving or losing cores");
            process.inventory().setStackInSlot(35, processCore.copy());
            var processReloaded = new LargeFactoryAuxBlockEntity(f.process.getBlockPos(), f.process.getBlockState());
            processReloaded.loadWithComponents(process.saveWithoutMetadata(registries), registries);
            h.assertTrue(ItemStack.matches(processReloaded.inventory().getStackInSlot(35), processCore), "core slot 36 survives save/reload");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void ae2MenuShiftClickCannotReadOrMergeIntoHiddenPages(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(h.getLevel(),
                    new com.mojang.authlib.GameProfile(UUID.randomUUID(), "FactoryMenuQA"));
            player.setPos(f.expanded.getBlockPos().getX(), f.expanded.getBlockPos().getY(), f.expanded.getBlockPos().getZ() + 1);
            player.getInventory().clearContent();
            var pattern = PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(STONE, 1)), List.of(new GenericStack(DIAMOND, 2)));
            for (int i = 0; i < 36; i++) f.expanded.inventory().setItemDirect(i, pattern.copy());
            f.expanded.inventory().setItemDirect(142, pattern.copy());
            try {
                var constructor = LargeFactoryMenu.class.getDeclaredConstructor(int.class, net.minecraft.world.entity.player.Inventory.class,
                        BlockPos.class, net.minecraft.world.level.block.entity.BlockEntity.class, LargeFactoryComponent.class,
                        net.neoforged.neoforge.items.IItemHandler.class);
                constructor.setAccessible(true);
                var menu = constructor.newInstance(1, player.getInventory(), f.expanded.getBlockPos(), f.expanded,
                        LargeFactoryComponent.EXPANDED_PATTERN_HATCH, f.expanded.inventory().toItemHandler());
                h.assertTrue(menu.pages() == 4 && menu.getSlots(appeng.menu.SlotSemantics.ENCODED_PATTERN).size() == 144, "AE2 semantic slots retain all four pages");
                menu.quickMoveStack(player, 142);
                h.assertTrue(f.expanded.inventory().getStackInSlot(142).getCount() == 1, "hidden source cannot be extracted");
                player.getInventory().setItem(9, pattern.copy());
                menu.quickMoveStack(player, menu.getSlots(appeng.menu.SlotSemantics.PLAYER_INVENTORY).getFirst().index);
                h.assertTrue(player.getInventory().getItem(9).getCount() == 1
                        && f.expanded.inventory().getStackInSlot(142).getCount() == 1
                        && f.expanded.inventory().getStackInSlot(36).isEmpty(), "full visible page cannot spill or merge into hidden pages");
                menu.setPage(3);
                menu.quickMoveStack(player, menu.getSlots(appeng.menu.SlotSemantics.PLAYER_INVENTORY).getFirst().index);
                h.assertTrue(player.getInventory().getItem(9).isEmpty() && f.expanded.inventory().getStackInSlot(108).getCount() == 1,
                        "visible fourth page accepts shift-insert");
                menu.quickMoveStack(player, 0);
                h.assertTrue(f.expanded.inventory().getStackInSlot(0).getCount() == 1, "previous page remains protected after navigation");
                menu.quickMoveStack(player, 108);
                h.assertTrue(f.expanded.inventory().getStackInSlot(108).isEmpty(), "visible fourth page allows shift-extraction");
                h.assertTrue(menu.clickMenuButton(player, LargeFactoryMenu.ENTRIES_VIEW) && menu.entriesView(),
                        "entries view toggles on the server");
                player.getInventory().setItem(9, pattern.copy());
                menu.quickMoveStack(player, menu.getSlots(appeng.menu.SlotSemantics.PLAYER_INVENTORY).getFirst().index);
                h.assertTrue(player.getInventory().getItem(9).getCount() == 1 && f.expanded.inventory().getStackInSlot(108).isEmpty(),
                        "entries view blocks server shift-insert into hidden slots");
                menu.quickMoveStack(player, 142);
                h.assertTrue(f.expanded.inventory().getStackInSlot(142).getCount() == 1,
                        "entries view blocks server shift-extract from hidden slots");
                h.assertTrue(menu.clickMenuButton(player, LargeFactoryMenu.ENTRIES_VIEW) && !menu.entriesView(),
                        "entries view toggles back off cleanly");
                menu.setPage(99);
                h.assertTrue(menu.page() == 3, "page is bounded");
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void all144PatternSlotsSurviveSaveAndAreDroppedOnRemoval(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            for (int slot = 0; slot < 144; slot++) f.expanded.inventory().setItemDirect(slot, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(STONE, slot + 1)), List.of(new GenericStack(DIAMOND, 2L * (slot + 1)))));
            var tag = f.expanded.saveWithoutMetadata(h.getLevel().registryAccess());
            var restored = new LargeFactoryHatchBlockEntity(f.expanded.getBlockPos(), f.expanded.getBlockState());
            restored.loadWithComponents(tag, h.getLevel().registryAccess());
            h.assertTrue(restored.inventory().size() == 144, "expanded capacity survives a normal block entity save");
            for (int slot = 0; slot < 144; slot++) h.assertTrue(ItemStack.matches(f.expanded.inventory().getStackInSlot(slot), restored.inventory().getStackInSlot(slot)), "saved page slot " + slot);
            var drops = new ArrayList<ItemStack>();
            f.expanded.addAdditionalDrops(h.getLevel(), f.expanded.getBlockPos(), drops);
            h.assertTrue(drops.stream().filter(PatternDetailsHelper::isEncodedPattern).count() == 144, "all hidden pages are included in removal drops");
            f.expanded.clearContent();
            h.assertTrue(f.expanded.getAvailablePatterns().isEmpty(), "cleared inventory withdraws every page");
            h.succeed();
        });
    }

    @GameTest(template = "wide", timeoutTicks = 300)
    public static void copiedControllerIdentityCannotFormAnotherSpendableFactory(GameTestHelper h) {
        var original = new Fixture(h, false, false);
        original.controller.energyStored(); // The original location owns its central energy account before either scan.
        var copied = new Fixture(h, false, false, new BlockPos(16, 0, 0));
        copied.controller.loadWithComponents(original.controller.saveWithoutMetadata(h.getLevel().registryAccess()), h.getLevel().registryAccess());
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(original.hatch.ready(), "original factory remains operational");
            h.assertTrue(copied.controller.status().equals("identity_conflict"), "copied identity is detected at formation");
        }).thenExecute(() -> {
            h.assertTrue(!copied.controller.formed() && !copied.controller.enterExecution(), "duplicate controller cannot reach even zero-FE commit paths");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void callbackRevokingEntryDuringPaymentCannotCommitOrDupe(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var entry = f.pattern(1);
            f.store.put(LightningKey.HIGH_VOLTAGE, 10);
            f.controller.receiveEnergy(1_000, false);
            f.controller.toggleNetworkEnergy();
            // Pre-bind so pushPattern enters the fast single-input active path as well.
            h.assertTrue(f.hatch.bindRecipe(entry, Map.of(STONE, 1L)) != null, "initial binding");
            // Case 1: ME extraction callback clears the entry binding (e.g. re-entrant catalog/reload invalidation).
            f.store.callback = entry::clearBinding;
            h.assertTrue(!f.hatch.pushPattern(entry.pattern, f.inputs(1)), "cleared binding during active payment must abort cleanly");
            h.assertTrue(!f.hatch.account().resources.containsKey(DIAMOND) && f.hatch.account().commitSequence == 0,
                    "aborted active payment must never create products or commit");
            h.assertTrue(f.controller.energyStored() == 1_000 && f.controller.budget().remainingOperations(h.getLevel().getGameTime()) == 1024,
                    "aborted active payment must not charge external FE or operation budget");
            f.hatch.flushRetained();
            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 10 && f.hatch.account().empty(), "withdrawn lightning returns cleanly");

            // Case 2: ME extraction callback mutates the pattern slot in place (sets dirtyPatterns without changing capabilityVersion).
            h.assertTrue(f.hatch.bindRecipe(entry, Map.of(STONE, 1L)) != null, "rebind");
            f.store.callback = () -> f.hatch.inventory().setItemDirect(0, ItemStack.EMPTY);
            h.assertTrue(!f.hatch.pushPattern(entry.pattern, f.inputs(1)), "removed pattern during payment must abort cleanly");
            h.assertTrue(!f.hatch.account().resources.containsKey(DIAMOND) && f.hatch.account().commitSequence == 0
                    && f.controller.energyStored() == 1_000, "no products or FE consumed when pattern disappears mid-payment");
            f.hatch.flushRetained();
            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 10 && f.hatch.account().empty(), "lightning returned after slot removal");

            // Case 3: Passive path execute() when callback clears entry binding during lightning withdrawal must not NPE.
            var passiveEntry = f.pattern(1);
            f.hatch.togglePassive();
            f.store.put(STONE, 1);
            h.assertTrue(f.hatch.bindRecipe(passiveEntry, Map.of(STONE, 1L)) != null, "passive bind");
            // First MODULATE extraction withdraws STONE; re-arm so the callback fires during lightning withdrawal inside execute().
            f.store.callback = () -> f.store.callback = passiveEntry::clearBinding;
            h.assertTrue(!f.hatch.passiveStep(), "cleared binding during passive payment must abort cleanly without NPE");
            h.assertTrue(f.store.get(DIAMOND) == 0 && f.store.get(STONE) == 1
                    && f.store.get(LightningKey.HIGH_VOLTAGE) == 10 && f.controller.energyStored() == 1_000
                    && f.hatch.account().empty(), "passive abort returns both inputs and lightning cleanly");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_fractional_credit", timeoutTicks = 300)
    public static void residualFractionalEnergyCreditCompletesWithoutRoundingStall(GameTestHelper h) {
        var fixture = new Fixture(h, false, false);
        h.setBlock(fixture.pos(LargeFactoryStructure.CORE), LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T4));
        fixture.ready(f -> {
            double previousRatio = PowerUnit.FE.conversionRatio;
            try {
                PowerUnit.FE.conversionRatio = 0.33;
                var entry = f.pattern(1);
                var account = f.hatch.account();
                account.origin = f.hatch.origin(f.hatch.getMainNode().getGrid());
                h.assertTrue(account.origin != null, "credit belongs to the connected network");
                double credit = 0.27;
                double needed = PowerUnit.FE.convertTo(PowerUnit.AE, 20);
                h.assertTrue(credit + (needed - credit) < needed, "raw shortfall underfunds the 20 FE bill");
                account.energyCreditAE = credit;
                f.store.put(LightningKey.HIGH_VOLTAGE, 2);
                f.controller.toggleNetworkEnergy();
                h.assertTrue(LargeFactoryExecutor.quote(f.hatch, entry, Map.of(STONE, 1L), 1) == null,
                        "credit alone cannot cover a full copy with network energy disabled");
                f.controller.toggleNetworkEnergy();
                var quote = LargeFactoryExecutor.quote(f.hatch, entry, Map.of(STONE, 1L), 1);
                h.assertTrue(quote != null && quote.energy() == 20 && account.energyCreditAE == credit,
                        "simulation covers the bill without spending the credit");
                h.assertTrue(f.hatch.pushPattern(entry.pattern, f.inputs(1), out -> true),
                        "active dispatch must accept the quoted bill: " + f.hatch.status());
                h.assertTrue(account.empty() && f.store.get(LightningKey.HIGH_VOLTAGE) == 1, "active bill paid once");
                account.energyCreditAE = credit;
                f.store.put(STONE, 1);
                f.hatch.togglePassive();
                h.assertTrue(f.hatch.passiveStep(), "passive dispatch must accept the same bill: " + f.hatch.status());
                h.assertTrue(account.empty() && account.commitSequence == 2 && f.store.get(LightningKey.HIGH_VOLTAGE) == 0
                                && f.store.get(STONE) == 0 && f.store.get(DIAMOND) == 2,
                        "both bills paid exactly once with no residual balance");
            } finally {
                PowerUnit.FE.conversionRatio = previousRatio;
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_partial_credit", timeoutTicks = 300)
    public static void fractionalCreditFundsOnlyTheAffordableCopies(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            double previousRatio = PowerUnit.FE.conversionRatio;
            try {
                PowerUnit.FE.conversionRatio = 0.7;
                f.controller.toggleNetworkEnergy();
                f.controller.receiveEnergy(17, false);
                f.store.put(LightningKey.HIGH_VOLTAGE, 2);
                var entry = f.pattern(1);
                var account = f.hatch.account();
                account.origin = f.hatch.origin(f.hatch.getMainNode().getGrid());
                double credit = PowerUnit.FE.convertTo(PowerUnit.AE, 3);
                h.assertTrue(PowerUnit.AE.convertTo(PowerUnit.FE, credit) < 3, "round trip loses a fraction of one FE");
                account.energyCreditAE = Math.nextDown(credit);
                h.assertTrue(LargeFactoryExecutor.quote(f.hatch, entry, Map.of(STONE, 1L), 2) == null,
                        "a credit below the payment threshold cannot round up to a full copy");
                account.energyCreditAE = credit;
                var quote = LargeFactoryExecutor.quote(f.hatch, entry, Map.of(STONE, 1L), 2);
                h.assertTrue(quote != null && quote.copies() == 1, "17 FE plus credit for 3 FE funds exactly one copy");
                h.assertTrue(f.hatch.pushBatch(entry.pattern, f.inputs(1), 2) == 1
                                && account.resources.getOrDefault(DIAMOND, 0L) == 2
                                && account.energyCreditAE == 0 && f.controller.energyStored() == 0
                                && f.store.get(LightningKey.HIGH_VOLTAGE) == 1,
                        "one copy committed, one returned, and only one bill paid");
            } finally {
                PowerUnit.FE.conversionRatio = previousRatio;
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_access_fallback", timeoutTicks = 300)
    public static void concurrentAccessAndSlotChangeClearsStaleBindingAndRebindsFallback(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            // Both processes can make 27 alloy, but only the simulation recipe accepts blanks and dust.
            var alloy = AEItemKey.of(ModItems.OVERLOAD_ALLOY.get());
            var simInputMap = Map.<AEKey, Long>of(AEItemKey.of(ModItems.OVERLOAD_ALLOY_BLANK.get()), 27L,
                    AEItemKey.of(ModItems.OVERLOAD_CRYSTAL_DUST.get()), 108L);
            var simPattern = PatternDetailsHelper.encodeProcessingPattern(LargeFactoryAmounts.stacks(simInputMap),
                    List.of(new GenericStack(alloy, 27)));
            var crafting = (appeng.me.service.CraftingService) f.hatch.getMainNode().getGrid().getCraftingService();
            f.process.inventory().setStackInSlot(0, new ItemStack(
                    LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.SIMULATION).get()));
            f.hatch.inventory().setItemDirect(0, simPattern);
            var simEntry = f.hatch.entries().getFirst();
            h.assertTrue(f.hatch.bindRecipe(simEntry, simInputMap) != null, "initial simulation binding succeeds");
            h.assertTrue(simEntry.bound().process() == LargeFactoryRecipeAccess.Process.SIMULATION
                    && simEntry.operations() == 27 && crafting.getProviders(simEntry.pattern).iterator().hasNext(),
                    "27x simulation pattern is initially available");

            // In the same tick, remove the SIMULATION core AND modify slot 1 so dirtyPatterns && accessChanged both trigger.
            f.process.inventory().setStackInSlot(0, ItemStack.EMPTY);
            f.hatch.inventory().setItemDirect(1, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(STONE, 1)), List.of(new GenericStack(DIAMOND, 2))));
            h.startSequence().thenWaitUntil(() -> h.assertTrue(!f.hatch.patternIndexing(), "both slots indexed"))
                    .thenExecute(() -> {
                        var refreshed = f.hatch.entries();
                        h.assertTrue(refreshed.size() == 2 && refreshed.getFirst() == simEntry
                                        && simEntry.bound() == null && "process_locked".equals(simEntry.status),
                                "unchanged slot drops its binding when the core is removed");
                        h.assertTrue(f.hatch.getAvailablePatterns().equals(List.of(refreshed.getLast().pattern))
                                        && !crafting.getCraftingFor(alloy).contains(simEntry.pattern)
                                        && !crafting.getProviders(simEntry.pattern).iterator().hasNext()
                                        && f.hatch.getBatchCapacity(simEntry.pattern) == 0,
                                "same outputs with different inputs cannot authorize a fallback");
                        LargeFactoryRecipes.invalidate();
                    }).thenWaitUntil(() -> h.assertTrue(f.hatch.entries().size() == 2, "catalog rebuilt"))
                    .thenExecute(() -> {
                        h.assertTrue(!crafting.getCraftingFor(alloy).contains(simEntry.pattern),
                                "rebuilding the catalog must keep the locked pattern withdrawn");
                        f.process.inventory().setStackInSlot(0, new ItemStack(
                                LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.SIMULATION).get()));
                    }).thenWaitUntil(() -> h.assertTrue(crafting.getProviders(simEntry.pattern).iterator().hasNext(),
                            "restoring the core republishes the original definition"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_shared_recipe", timeoutTicks = 300)
    public static void firmamentToOrdinaryCoreRebindsMatchingInputsAndOutputs(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var manager = h.getLevel().getRecipeManager();
            var original = List.copyOf(manager.getRecipes());
            try {
                var firmamentCopy = new com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionRecipe(
                        0,
                        List.of(new com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionIngredient(
                                net.minecraft.world.item.crafting.Ingredient.of(Items.STONE), 1)),
                        new ItemStack(Items.DIAMOND, 2),
                        20);
                var extended = new ArrayList<>(original);
                extended.add(new net.minecraft.world.item.crafting.RecipeHolder<>(
                        ResourceLocation.parse("a_large_factory:firmament_shared_diamond"), firmamentCopy));
                manager.replaceRecipes(extended);

                // Replace center core with starship Firmament core and reform.
                h.setBlock(f.pos(LargeFactoryStructure.CORE), ModBlocks.FIRMAMENT_CONVERSION_CORE.get());
                try {
                    var field = FirmamentConversionCoreBlockEntity.class.getDeclaredField("insideStarship");
                    field.setAccessible(true);
                    field.set(h.getBlockEntity(f.pos(LargeFactoryStructure.CORE)), true);
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                f.hatch.inventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                        List.of(new GenericStack(STONE, 1)), List.of(new GenericStack(DIAMOND, 2))));
                h.startSequence().thenWaitUntil(() -> h.assertTrue(f.controller.formed()
                                && f.controller.core() == LargeFactoryComponent.FIRMAMENT_CORE && f.hatch.ready(),
                                "reformed as firmament"))
                        .thenExecute(() -> {
                            var entry = f.hatch.entries().getFirst();
                            var bound = f.hatch.bindRecipe(entry, Map.of(STONE, 1L));
                            h.assertTrue(bound != null && bound.process() == LargeFactoryRecipeAccess.Process.FIRMAMENT,
                                    "bound to firmament recipe at higher candidate index");
                            // Swap back to T1 core on next tick (avoid same-tick core swap guard).
                        }).thenExecuteAfter(2, () -> h.setBlock(f.pos(LargeFactoryStructure.CORE),
                                LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T1)))
                        .thenWaitUntil(() -> h.assertTrue(f.controller.formed()
                                && f.controller.core() == LargeFactoryComponent.CORE_T1 && f.hatch.ready(),
                                "reformed as T1"))
                        .thenExecute(() -> {
                            try {
                                var entry = f.hatch.entries().getFirst();
                                h.assertTrue(f.hatch.getAvailablePatterns().size() == 1,
                                        "matching ordinary recipe must become available after the core change");
                                var rebound = f.hatch.bindRecipe(entry, Map.of(STONE, 1L));
                                h.assertTrue(rebound != null && rebound.process() == LargeFactoryRecipeAccess.Process.OVERLOAD,
                                        "must rebind to earlier OVERLOAD candidate instead of skipping searchCursor");
                            } finally {
                                manager.replaceRecipes(original);
                            }
                        }).thenSucceed();
            } catch (RuntimeException failure) {
                manager.replaceRecipes(original);
                throw failure;
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void orphanedFormedVisualsSelfHealOnPlacementAndFirmamentInteraction(GameTestHelper h) {
        var partPos = new BlockPos(2, 3, 2);
        var frameFormed = LargeFactoryRegistration.block(LargeFactoryComponent.FRAME).defaultBlockState()
                .setValue(LargeFactoryPartBlock.FORMED, true);
        h.setBlock(partPos, frameFormed);
        h.assertTrue(!h.getBlockState(partPos).getValue(LargeFactoryPartBlock.FORMED),
                "unowned formed part placed into the world (e.g. piston move) must immediately clear FORMED");

        // Simulate a stale FORMED=true loaded from disk on an unowned Firmament Core (bypassing onPlace).
        var corePos = new BlockPos(4, 3, 2);
        h.setBlock(corePos, ModBlocks.FIRMAMENT_CONVERSION_CORE.get());
        var absCore = h.absolutePos(corePos);
        h.getLevel().setBlock(absCore, h.getBlockState(corePos).setValue(com.moakiee.ae2lt.block.MultiblockStateProperties.FORMED, true),
                net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE | net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        h.assertTrue(h.getBlockState(corePos).getValue(com.moakiee.ae2lt.block.MultiblockStateProperties.FORMED), "stale FORMED fixture");

        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(h.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "FirmamentHealQA"));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 2));
        var hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(absCore), Direction.UP, absCore, false);
        h.getBlockState(corePos).useItemOn(player.getMainHandItem(), h.getLevel(), player,
                net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        h.assertTrue(!h.getBlockState(corePos).getValue(com.moakiee.ae2lt.block.MultiblockStateProperties.FORMED),
                "interacting with an unowned stale-FORMED firmament core must self-heal FORMED=false");
        FirmamentConversionCoreBlockEntity be = h.getBlockEntity(corePos);
        h.assertTrue(!be.getInventory().getStackInSlot(0).isEmpty(),
                "self-healed firmament core must accept standalone item insertion");

        // Verify deferred cross-chunk visual clear restores stale FORMED=true when ownership is absent.
        var deferredPos = new BlockPos(6, 3, 2);
        h.setBlock(deferredPos, LargeFactoryRegistration.block(LargeFactoryComponent.CASING));
        var absDeferred = h.absolutePos(deferredPos);
        h.getLevel().setBlock(absDeferred, h.getBlockState(deferredPos).setValue(LargeFactoryPartBlock.FORMED, true),
                net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE | net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        LargeFactoryWorld.get(h.getLevel()).deferVisualClear(absDeferred);
        LargeFactoryWorld.loadChunk(new net.neoforged.neoforge.event.level.ChunkEvent.Load(
                h.getLevel().getChunkAt(absDeferred), false));
        h.runAfterDelay(2, () -> {
            h.assertTrue(!h.getBlockState(deferredPos).getValue(LargeFactoryPartBlock.FORMED),
                    "deferred cross-chunk clear must restore FORMED=false after chunk reload");
            h.succeed();
        });
    }

    @GameTest(template = "wide", timeoutTicks = 300)
    public static void overlappingFactoryAutomaticallyFormsWhenOwnerBreaksOutsideItsFootprint(GameTestHelper h) {
        var first = new Fixture(h, false, false, BlockPos.ZERO);
        first.ready(f1 -> {
            // Build a second factory sharing f1's x=2 wall (offset +2 on X) so it starts in "overlap".
            var secondOffset = new BlockPos(2, 0, 0);
            for (var cell : LargeFactoryStructure.cells()) {
                var local = cell.localPosition();
                var targetPos = LargeFactoryStructure.worldPosition(CONTROLLER.offset(secondOffset), local, Direction.NORTH);
                if (first.controller.contains(h.absolutePos(targetPos))) continue;
                var part = switch (cell.role()) {
                    case FRAME -> LargeFactoryComponent.FRAME;
                    case CASING, HATCH -> LargeFactoryComponent.CASING;
                    case CORE -> LargeFactoryComponent.CORE_T1;
                    case CONTROLLER -> LargeFactoryComponent.CONTROLLER;
                    case AIR -> LargeFactoryComponent.AIR;
                };
                if (local.equals(PATTERN)) part = LargeFactoryComponent.PATTERN_HATCH;
                h.setBlock(targetPos, LargeFactoryRegistration.block(part));
            }
            LargeFactoryControllerBlockEntity secondController = h.getBlockEntity(CONTROLLER.offset(secondOffset));
            h.startSequence().thenWaitUntil(() -> h.assertTrue("overlap".equals(secondController.status()),
                            "second overlapping controller must initially fail with overlap: " + secondController.status()))
                    .thenExecute(() -> {
                        // Break f1's far-left frame at local (0, 0, 0), strictly OUTSIDE secondController's bounding box.
                        var nonOverlappingPos = f1.pos(BlockPos.ZERO);
                        h.assertTrue(!secondController.contains(h.absolutePos(nonOverlappingPos)),
                                "broken block must lie outside second factory footprint");
                        h.setBlock(nonOverlappingPos, Blocks.AIR);
                    }).thenWaitUntil(() -> h.assertTrue(!f1.controller.formed() && secondController.formed(),
                            "second controller must automatically rescan and form once first releases shared wall"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void menuAndRecoveryRejectSpectatorsProtectedClaimsAndCrossHostButtons(GameTestHelper h) {
        new Fixture(h, false, false).ready(f -> {
            var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(h.getLevel(),
                    new com.mojang.authlib.GameProfile(UUID.randomUUID(), "LargeFactoryPermQA"));
            player.setPos(f.controller.getBlockPos().getX(), f.controller.getBlockPos().getY(), f.controller.getBlockPos().getZ() + 1);
            player.getInventory().clearContent();
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);

            var account = f.hatch.account();
            account.resources.put(DIAMOND, 7L);
            var ledger = LargeFactoryLedger.get(h.getLevel());
            ledger.setDirty();

            LargeFactoryMenu hatchMenu;
            LargeFactoryMenu controllerMenu;
            try {
                var ctor = LargeFactoryMenu.class.getDeclaredConstructor(int.class, net.minecraft.world.entity.player.Inventory.class,
                        BlockPos.class, net.minecraft.world.level.block.entity.BlockEntity.class, LargeFactoryComponent.class,
                        net.neoforged.neoforge.items.IItemHandler.class);
                ctor.setAccessible(true);
                hatchMenu = ctor.newInstance(1, player.getInventory(), f.hatch.getBlockPos(), f.hatch,
                        LargeFactoryComponent.PATTERN_HATCH, f.hatch.inventory().toItemHandler());
                controllerMenu = ctor.newInstance(2, player.getInventory(), f.controller.getBlockPos(), f.controller,
                        LargeFactoryComponent.CONTROLLER, new net.neoforged.neoforge.items.ItemStackHandler(0));
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
            var framePos = h.absolutePos(f.pos(BlockPos.ZERO));

            // 1. Spectators cannot open menus or execute mutating menu buttons.
            player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            h.assertTrue(LargeFactoryMenu.open(h.getLevel(), f.controller.getBlockPos(), player) == net.minecraft.world.InteractionResult.FAIL,
                    "spectator cannot open controller menu");
            h.assertTrue(LargeFactoryMenu.openController(h.getLevel(), framePos, player) == net.minecraft.world.InteractionResult.FAIL,
                    "spectator cannot open controller via formed part");
            h.assertTrue(!hatchMenu.clickMenuButton(player, LargeFactoryMenu.RECOVER)
                            && !hatchMenu.clickMenuButton(player, LargeFactoryMenu.MODE)
                            && !hatchMenu.clickMenuButton(player, LargeFactoryMenu.POWER)
                            && !controllerMenu.clickMenuButton(player, LargeFactoryMenu.POWER)
                            && !controllerMenu.clickMenuButton(player, LargeFactoryMenu.BUILD),
                    "spectator cannot execute any mutating factory menu button");
            h.assertTrue(account.resources.getOrDefault(DIAMOND, 0L) == 7L,
                    "spectator RECOVER must not steal retained ledger resources");

            // 2. Spoofed controller-only buttons on hatch menu must be rejected even for survival players.
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            h.assertTrue(!hatchMenu.clickMenuButton(player, LargeFactoryMenu.BUILD)
                            && !hatchMenu.clickMenuButton(player, LargeFactoryMenu.SCAN),
                    "hatch menu must reject controller-only BUILD and SCAN buttons");

            // 3. Cross-claim protection on controller blocks openController from frame and POWER from hatch.
            var controllerPos = f.controller.getBlockPos();
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock> denyController = event -> {
                if (event.getEntity() == player && event.getPos().equals(controllerPos)) event.setCanceled(true);
            };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(denyController);
            try {
                h.assertTrue(LargeFactoryMenu.openController(h.getLevel(), framePos, player)
                                == net.minecraft.world.InteractionResult.FAIL,
                        "protected controller must reject openController from adjacent unprotected frame");
                boolean beforePower = f.controller.allowNetworkEnergy();
                h.assertTrue(!hatchMenu.clickMenuButton(player, LargeFactoryMenu.POWER)
                                && f.controller.allowNetworkEnergy() == beforePower,
                        "protected controller must reject POWER toggle initiated from hatch menu");
            } finally {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(denyController);
            }
            h.assertTrue(LargeFactoryMenu.openController(h.getLevel(), framePos, player).consumesAction(),
                    "authorized survival player can open controller via formed frame");

            // 4. Protected hatch blocks MODE, RECOVER, and recovery capsule redemption.
            var hatchPos = f.hatch.getBlockPos();
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock> denyHatch = event -> {
                if (event.getEntity() == player && event.getPos().equals(hatchPos)) event.setCanceled(true);
            };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(denyHatch);
            try {
                h.assertTrue(!hatchMenu.clickMenuButton(player, LargeFactoryMenu.MODE)
                                && !f.hatch.passive()
                                && !hatchMenu.clickMenuButton(player, LargeFactoryMenu.RECOVER)
                                && account.resources.getOrDefault(DIAMOND, 0L) == 7L,
                        "protected hatch must reject MODE and RECOVER");
            } finally {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(denyHatch);
            }

            // 5. Authorized survival player exports recovery capsule and redeems via onItemUseFirst (direct right-click).
            h.assertTrue(hatchMenu.clickMenuButton(player, LargeFactoryMenu.RECOVER),
                    "authorized survival player can export recovery capsule");
            ItemStack capsule = ItemStack.EMPTY;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                var s = player.getInventory().getItem(i);
                if (s.is(LargeFactoryRegistration.RECOVERY.get())) { capsule = s; break; }
            }
            h.assertTrue(!capsule.isEmpty(), "recovery capsule must be delivered to authorized player");
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, capsule);
            var hit = new net.minecraft.world.phys.BlockHitResult(
                    net.minecraft.world.phys.Vec3.atCenterOf(hatchPos), Direction.UP, hatchPos, false);
            var useCtx = new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);

            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(denyHatch);
            try {
                h.assertTrue(capsule.onItemUseFirst(useCtx) == net.minecraft.world.InteractionResult.FAIL
                                && !player.getMainHandItem().isEmpty()
                                && f.store.get(DIAMOND) == 0,
                        "protected hatch must reject recovery capsule redemption without consuming capsule");
            } finally {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(denyHatch);
            }

            var redeemed = capsule.onItemUseFirst(useCtx);
            h.assertTrue(redeemed.consumesAction() && player.getMainHandItem().isEmpty() && f.store.get(DIAMOND) == 7L,
                    "direct right-click via onItemUseFirst must redeem capsule into connected hatch network");

            // 6. broadcastChanges after host removal must not throw NPE.
            h.setBlock(f.pos(PATTERN), Blocks.AIR);
            hatchMenu.broadcastChanges();
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "large_factory_api_smelting", timeoutTicks = 240)
    public static void customProcessCoreImportsWholeVanillaSmeltingRecipeType(GameTestHelper h) {
        var processId = ResourceLocation.parse("ae2lt_qa:smelting_api");
        var coreItem = Items.NETHER_STAR;
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.registerProcessCore(processId, coreItem);
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.registerCookingRecipeType(
                processId.toString(), "minecraft:smelting", 500, 2, 0);
        new Fixture(h, false, false).ready(f -> {
            try {
                f.store.put(LightningKey.HIGH_VOLTAGE, 100);
                var cobble = AEItemKey.of(Items.COBBLESTONE);
                f.hatch.inventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                        List.of(new GenericStack(cobble, 2)), List.of(new GenericStack(STONE, 2))));
                h.startSequence()
                        .thenWaitUntil(() -> h.assertTrue(!f.hatch.entries().isEmpty() && !f.hatch.patternIndexing(),
                                "indexed smelting pattern"))
                        .thenExecute(() -> {
                            var entry = f.hatch.entries().getFirst();
                            var input = new KeyCounter();
                            input.add(cobble, 2);
                            h.assertTrue("process_locked".equals(entry.status),
                                    "smelting pattern must stay locked before installing custom process core: " + entry.status);
                            h.assertTrue(!f.hatch.pushPattern(entry.pattern, new KeyCounter[]{input}, out -> true),
                                    "locked custom process must reject dispatch");

                            // Insert custom core and verify duplicate rejection.
                            h.assertTrue(f.process.inventory().insertItem(0, new ItemStack(coreItem), false).isEmpty(),
                                    "process core hatch must accept registered custom process core");
                            h.assertTrue(!f.process.inventory().insertItem(1, new ItemStack(coreItem), false).isEmpty(),
                                    "process core hatch must reject duplicate custom process core");
                        })
                        .thenWaitUntil(() -> h.assertTrue(
                                f.controller.access().allows(processId) && !f.hatch.patternIndexing(),
                                "custom process core unlocked factory access"))
                        .thenExecute(() -> {
                            var entry = f.hatch.entries().getFirst();
                            var input = new KeyCounter();
                            input.add(cobble, 2);
                            long hvBefore = f.store.get(LightningKey.HIGH_VOLTAGE);
                            var produced = new LinkedHashMap<AEKey, Long>();
                            h.assertTrue(f.hatch.pushPattern(entry.pattern, new KeyCounter[]{input}, out -> {
                                        out.forEach(e -> produced.merge(e.getKey(), e.getLongValue(), Long::sum));
                                        return true;
                                    }),
                                    "unlocked custom smelting recipe must execute: " + entry.status);
                            h.assertTrue(produced.getOrDefault(STONE, 0L) == 2L,
                                    "smelting output must be delivered to sink: " + produced);
                            h.assertTrue(hvBefore - f.store.get(LightningKey.HIGH_VOLTAGE) == 4L,
                                    "2 operations * 2 HV must consume 4 HV lightning");
                        })
                        .thenExecute(() -> com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.unregisterProcess(processId))
                        .thenSucceed();
            } catch (RuntimeException failure) {
                com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.unregisterProcess(processId);
                throw failure;
            }
        });
    }

    @GameTest(template = "empty", batch = "large_factory_api_dedicated", timeoutTicks = 240)
    public static void customProcessCoreExecutesDedicatedRecipeWithMixedLightningCost(GameTestHelper h) {
        var processId = ResourceLocation.parse("ae2lt_qa:dedicated_lightning_api");
        var recipeId = ResourceLocation.parse("ae2lt_qa:emerald_synthesis");
        var coreItem = Items.HEART_OF_THE_SEA;
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.registerProcessCore(processId, coreItem);
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.addRecipe(processId, recipeId, b -> b
                .itemInput("minecraft:gold_ingot", 2)
                .itemOutput("minecraft:emerald", 1)
                .energy(1_000)
                .highVoltage(3)
                .extremeHighVoltage(2));
        new Fixture(h, false, false).ready(f -> {
            try {
                var gold = AEItemKey.of(Items.GOLD_INGOT);
                var emerald = AEItemKey.of(Items.EMERALD);
                f.process.inventory().insertItem(0, new ItemStack(coreItem), false);
                f.hatch.inventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                        List.of(new GenericStack(gold, 4)), List.of(new GenericStack(emerald, 2))));
                h.startSequence()
                        .thenWaitUntil(() -> h.assertTrue(
                                f.controller.access().allows(processId) && !f.hatch.entries().isEmpty()
                                        && !f.hatch.patternIndexing(),
                                "indexed custom dedicated recipe"))
                        .thenExecute(() -> {
                            var entry = f.hatch.entries().getFirst();
                            var input = new KeyCounter();
                            input.add(gold, 4);
                            var produced = new LinkedHashMap<AEKey, Long>();
                            // Insufficient lightning (need 6 HV + 4 EHV for 2 operations).
                            f.store.put(LightningKey.HIGH_VOLTAGE, 5);
                            f.store.put(LightningKey.EXTREME_HIGH_VOLTAGE, 4);
                            h.assertTrue(!f.hatch.pushPattern(entry.pattern, new KeyCounter[]{input}, out -> {
                                        out.forEach(e -> produced.merge(e.getKey(), e.getLongValue(), Long::sum));
                                        return true;
                                    }),
                                    "recipe must reject when HV lightning is short");
                            h.assertTrue(produced.isEmpty(), "no output on lightning shortfall");

                            // Provide exact lightning for the next tick so AE2 storage cache observes it.
                            f.store.put(LightningKey.HIGH_VOLTAGE, 10);
                            f.store.put(LightningKey.EXTREME_HIGH_VOLTAGE, 5);
                        })
                        .thenExecuteAfter(2, () -> {
                            var entry = f.hatch.entries().getFirst();
                            var input = new KeyCounter();
                            input.add(gold, 4);
                            var produced = new LinkedHashMap<AEKey, Long>();
                            h.assertTrue(f.hatch.pushPattern(entry.pattern, new KeyCounter[]{input}, out -> {
                                        out.forEach(e -> produced.merge(e.getKey(), e.getLongValue(), Long::sum));
                                        return true;
                                    }),
                                    "dedicated recipe with sufficient mixed lightning must execute: " + entry.status);
                            h.assertTrue(produced.getOrDefault(emerald, 0L) == 2L, "expected 2 emeralds: " + produced);
                            h.assertTrue(f.store.get(LightningKey.HIGH_VOLTAGE) == 4L,
                                    "expected 6 HV consumed (10 -> 4): " + f.store.get(LightningKey.HIGH_VOLTAGE));
                            h.assertTrue(f.store.get(LightningKey.EXTREME_HIGH_VOLTAGE) == 1L,
                                    "expected 4 EHV consumed (5 -> 1): " + f.store.get(LightningKey.EXTREME_HIGH_VOLTAGE));
                        })
                        .thenExecute(() -> com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.unregisterProcess(processId))
                        .thenSucceed();
            } catch (RuntimeException failure) {
                com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.unregisterProcess(processId);
                throw failure;
            }
        });
    }
}
