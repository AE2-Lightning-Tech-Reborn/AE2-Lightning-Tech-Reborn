package com.moakiee.ae2lt.blockentity;

import com.moakiee.ae2lt.logic.world.PlayerWorldActions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.block.MatrixControllerBlock;
import com.moakiee.ae2lt.block.MatrixFormedBlock;
import com.moakiee.ae2lt.block.MatrixMultiblockComponentBlock;
import com.moakiee.ae2lt.block.MatrixMultiblockDirectionalBlock;
import com.moakiee.ae2lt.block.MatrixPatternStorageBlock;
import com.moakiee.ae2lt.logic.craft.MatrixAutoBuildPlan;
import com.moakiee.ae2lt.logic.multiblock.MultiblockAutoBuildSupport;
import com.moakiee.ae2lt.logic.multiblock.MultiblockAutoBuilder;
import com.moakiee.ae2lt.logic.craft.MatrixCraftCore;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingCluster;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingEnergy;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockComponent;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingMath;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingProfile;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingUnit;
import com.moakiee.ae2lt.logic.craft.MatrixPatternCore;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockMember;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanAttempt;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanIssue;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanResult;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanner;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockTemplate;
import com.moakiee.ae2lt.logic.persistence.ControllerMachineIdentity;
import com.moakiee.ae2lt.logic.persistence.ControllerMachineStateSavedData;
import com.moakiee.ae2lt.logic.persistence.ControllerMachineStateSavedData.MachineType;
import com.moakiee.ae2lt.logic.persistence.CompletePhysicalStorageSet;
import com.moakiee.ae2lt.network.MatrixControllerActionPacket;
import com.moakiee.ae2lt.network.MultiblockIssueHighlightPacket;
import net.neoforged.neoforge.network.PacketDistributor;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.util.NativeStackDropHelper;
import com.moakiee.ae2lt.crafting.matrix.core.CraftingCoreHost;
import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import com.moakiee.ae2lt.crafting.matrix.core.MolecularCopyAssembler;
import com.moakiee.thunderbolt.api.crafting.batch.BatchDispatchMode;

import appeng.api.crafting.IPatternDetails;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class MatrixControllerBlockEntity extends BlockEntity
        implements CraftingCoreHost, MatrixCraftingEnergy {
    private static final double POWER_EPSILON = 0.01D;
    private static final long NO_SCHEDULED_SCAN = Long.MIN_VALUE;
    private static final int CHUNK_RECHECK_INTERVAL_TICKS = 20;
    private static final String TAG_FORMED = "Formed";
    private static final String TAG_ORIENTATION = "Orientation";
    private static final String TAG_PORT_POS = "PortPos";
    private static final String TAG_MIN_POS = "MinPos";
    private static final String TAG_MAX_POS = "MaxPos";
    private static final String TAG_MEMBER_COUNT = "MemberCount";
    private static final String TAG_PATTERN_STORAGE_COUNT = "PatternStorageCount";
    private static final String TAG_CRAFTING_UNIT_COUNT = "CraftingUnitCount";
    private static final String TAG_MACHINE_ID = "MachineId";
    private boolean formed;
    private Direction orientation = Direction.NORTH;
    private BlockPos portPos;
    private BlockPos minPos;
    private BlockPos maxPos;
    private int memberCount;
    private int patternStorageCount;
    private int craftingUnitCount;
    private MatrixMultiblockScanIssue primaryScanIssue;
    private UUID machineId = UUID.randomUUID();
    private boolean persistentStateOwner;
    private final MatrixPatternCore patternCore = new MatrixPatternCore() {
        @Override
        public List<IPatternDetails> getAvailablePatterns() {
            return collectAvailablePatterns();
        }

    };
    private final MatrixCraftCore craftCore = new MatrixCraftCore() {
        @Override
        public List<MatrixCraftingUnit> craftingUnits() {
            return findCraftingUnits();
        }
    };
    private final MatrixCraftingCluster cluster = new MatrixCraftingCluster(
            this::isFormed,
            List.of(patternCore),
            List.of(craftCore),
            this,
            new MolecularCopyAssembler(this::getLevel),
            AE2LightningTech.craftingCoreRegistry(),
            this);
    private UUID loadedRuntimeId;
    private List<BlockPos> patternStoragePositions = List.of();
    private List<MatrixPatternStorageBlockEntity> cachedPatternStorages = List.of();
    private Set<MatrixPatternStorageBlockEntity> cachedPatternStorageSet = Set.of();
    private List<CraftingUnitCacheEntry> craftingUnitCacheEntries = List.of();
    private List<MatrixCraftingUnit> cachedCraftingUnits = List.of();
    private boolean structureCacheValid;
    private boolean structureCacheValidationRequired = true;
    private boolean lastStructureCacheValidationResult;
    private long lastStructureCacheValidationTick = Long.MIN_VALUE;
    private boolean structureAvailable;
    private boolean waitingForChunks;
    private long scheduledScanTick = NO_SCHEDULED_SCAN;
    private long nextChunkCheckTick;
    private final MultiblockAutoBuilder<MatrixAutoBuildPlan.Target> autoBuilder =
            new MultiblockAutoBuilder<>(MultiblockAutoBuilder.Policy.STEP_BY_STEP);
    private final MultiblockAutoBuilder.Host<MatrixAutoBuildPlan.Target> autoBuildHost =
            new MultiblockAutoBuilder.Host<>() {
                @Override
                public BlockPos anchorPos() {
                    return worldPosition;
                }

                @Override
                public BlockPos worldPos(BlockPos localPos, Direction facing) {
                    return MatrixMultiblockScanner.worldPos(worldPosition, localPos, facing);
                }

                @Override
                public boolean isSatisfied(net.minecraft.world.level.Level lvl, BlockPos pos,
                                           MatrixAutoBuildPlan.Target target) {
                    return matchesAutoBuildTarget(MatrixMultiblockScanner.componentAt(lvl, pos), target);
                }

                @Override
                public boolean isAirForPlacement(net.minecraft.world.level.Level lvl, BlockPos pos) {
                    return MatrixMultiblockScanner.componentAt(lvl, pos) == MatrixMultiblockComponent.AIR;
                }

                @Override
                public MultiblockAutoBuilder.ResolvedPlacement resolvePlacement(
                        ServerPlayer player, BlockPos pos, Direction facing, MatrixAutoBuildPlan.Target target) {
                    if (target == MatrixAutoBuildPlan.Target.PATTERN_STORAGE && !player.getAbilities().instabuild) {
                        Item consumedItem = MultiblockAutoBuildSupport.findFirstMatching(
                                player, MatrixControllerBlockEntity.this::isPatternStorageItem);
                        BlockState state = stateForPatternStorageItem(consumedItem);
                        if (state == null) {
                            return MultiblockAutoBuilder.ResolvedPlacement.missing(
                                    Component.translatable("ae2lt.matrix.pattern_storage_any"));
                        }
                        return MultiblockAutoBuilder.ResolvedPlacement.of(state, consumedItem);
                    }
                    BlockState state = stateForAutoBuild(target);
                    if (state == null || state.isAir()) {
                        return null;
                    }
                    if (pos.equals(worldPosition)) {
                        return MultiblockAutoBuilder.ResolvedPlacement.of(
                                getBlockState().setValue(MatrixMultiblockDirectionalBlock.FACING, facing),
                                state.getBlock().asItem());
                    }
                    return MultiblockAutoBuilder.ResolvedPlacement.of(state);
                }

                @Override
                public void onSessionChanged() {
                    scheduledScanTick = NO_SCHEDULED_SCAN;
                    setChanged();
                }

                @Override
                public void onPlayerUnavailable() {
                    refreshStructure();
                }

                @Override
                public void onFinished(ServerPlayer player, int placedBlocks) {
                    finishAutoBuild(player, placedBlocks);
                }

                @Override
                public void onBlocked(ServerPlayer player, BlockPos pos) {
                    autoBuildPlacementFailed(player, pos);
                }

                @Override
                public void onMissingItem(ServerPlayer player, Component missingName) {
                    refreshStructure();
                    com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                            "ae2lt.matrix.build_interrupted_missing",
                            missingName).withStyle(ChatFormatting.RED), false);
                }
            };
    private long lastObservedClusterThreads = -1L;
    private final com.moakiee.ae2lt.logic.craft.migration.MatrixPatternMigration patternMigration =
            new com.moakiee.ae2lt.logic.craft.migration.MatrixPatternMigration(this);

    public MatrixControllerBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.MATRIX_CONTROLLER.get(), pos, blockState);
        orientation = orientationFromState(blockState);
    }

    public static void serverTick(net.minecraft.world.level.Level level,
                                  BlockPos pos,
                                  BlockState state,
                                  MatrixControllerBlockEntity be) {
        if (level.isClientSide()) {
            return;
        }
        be.patternMigration.tick();
        if (!be.persistentStateOwner) {
            if (be.formed) be.deform();
            return;
        }
        if ((be.formed || be.waitingForChunks) && level.getGameTime() >= be.nextChunkCheckTick) {
            be.nextChunkCheckTick = level.getGameTime() + CHUNK_RECHECK_INTERVAL_TICKS;
            be.checkChunkAvailability();
        }
        if (be.formed && be.structureAvailable && !be.structureCacheValid) {
            be.scheduleStructureCheck();
        }
        if (be.isAutoBuilding()) {
            be.tickAutoBuild();
        } else if (be.scheduledScanTick != NO_SCHEDULED_SCAN && level.getGameTime() >= be.scheduledScanTick) {
            be.scheduledScanTick = NO_SCHEDULED_SCAN;
            be.refreshStructure();
        }
        if (be.isFormed()) {
            be.cluster.tickLimiter();
        }
        be.persistRuntimeStateIfChanged();
        long clusterThreads = be.cluster.threadsInFlight();
        if (clusterThreads > 0 || clusterThreads != be.lastObservedClusterThreads) {
            be.setChanged();
        }
        be.lastObservedClusterThreads = clusterThreads;
        be.syncRenderState();
    }

    public boolean isFormed() {
        return formed && structureAvailable;
    }

    public Direction getOrientation() {
        return orientationFromState(getBlockState());
    }

    public BlockPos getPortPos() {
        return portPos;
    }

    public boolean ownsPort(BlockPos candidate) {
        return formed && candidate != null && candidate.equals(portPos);
    }

    public boolean isPortActive(BlockPos candidate) {
        return structureAvailable && ownsPort(candidate);
    }

    public int getMemberCount() {
        return memberCount;
    }

    public int getPatternStorageCount() {
        return patternStorageCount;
    }

    public int getCraftingUnitCount() {
        return craftingUnitCount;
    }

    public int getPrimaryIssueOrdinal() {
        return primaryScanIssue == null ? -1 : primaryScanIssue.ordinal();
    }

    public UUID getMachineId() {
        return machineId;
    }

    public boolean isPersistentStateOwner() {
        return persistentStateOwner;
    }

    public void initializeIdentityFromItem(ItemStack stack) {
        var itemId = ControllerMachineIdentity.read(stack);
        if (itemId != null && !itemId.equals(machineId)) {
            persistRuntimeStateIfChanged();
            suspendRuntime();
            releasePersistentState();
            machineId = itemId;
        }
        claimPersistentState();
        setChanged();
    }

    public int getPatternSlotCount() {
        int total = 0;
        for (var storage : findPatternStorages()) {
            total += storage.capacity();
        }
        return total;
    }

    public MatrixCraftingProfile getCraftingProfile() {
        return cluster.craftingProfile();
    }

    public MatrixCraftingMath.Snapshot getLimiterSnapshot() {
        return cluster.previewSnapshot();
    }

    public int getAvailableProviderCalls() {
        return cluster.availableProviderCalls();
    }

    public boolean isCraftingBusy() {
        return cluster.isBusy();
    }

    public boolean hasPendingMigrationWork() {
        return cluster.threadsInFlight() > 0;
    }

    public com.moakiee.ae2lt.logic.craft.migration.MatrixPatternMigration getPatternMigration() {
        return patternMigration;
    }

    public void performAction(MatrixControllerActionPacket.Action action, ServerPlayer player) {
        if (level == null || level.isClientSide() || !persistentStateOwner) {
            return;
        }
        switch (action) {
            case AUTO_BUILD -> autoBuild(player);
            case UPGRADE_PATTERN_STORAGE -> upgradePatternStorage(player);
            case RESCAN -> diagnose(player);
        }
    }

    public void diagnose(ServerPlayer player) {
        if (level == null || level.isClientSide()) {
            return;
        }
        var attempt = scanCurrent();
        if (attempt.chunksUnavailable()) {
            suspendForUnloadedChunks();
            PacketDistributor.sendToPlayer(player, new MultiblockIssueHighlightPacket(List.of()));
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.matrix.issue.chunks_unloaded")
                    .withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        if (attempt.formed()) {
            form(attempt.result());
            PacketDistributor.sendToPlayer(player, new MultiblockIssueHighlightPacket(List.of()));
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.multiblock.scan.ok")
                    .withStyle(ChatFormatting.GREEN), true);
            return;
        }
        deform();
        var orientation = getOrientation();
        var highlights = new ArrayList<MultiblockIssueHighlightPacket.Entry>();
        var positions = new ArrayList<BlockPos>();
        for (var entry : MatrixMultiblockTemplate.entries()) {
            var local = entry.localPos();
            var worldPos = MatrixMultiblockScanner.worldPos(worldPosition, local, orientation);
            if (!level.isLoaded(worldPos)) {
                continue;
            }
            var component = MatrixMultiblockScanner.componentAt(level, worldPos);
            if (!MatrixMultiblockScanner.accepts(entry.role(), component, local)) {
                highlights.add(new MultiblockIssueHighlightPacket.Entry(
                        worldPos, component == MatrixMultiblockComponent.AIR));
                positions.add(worldPos);
                if (highlights.size() >= MultiblockIssueHighlightPacket.MAX_ENTRIES) {
                    break;
                }
            }
        }
        if (highlights.isEmpty() && attempt.issues().contains(MatrixMultiblockScanIssue.MISSING_PORT)) {
            var defaultPort = MatrixMultiblockScanner.worldPos(worldPosition, new BlockPos(6, 5, 3), orientation);
            highlights.add(new MultiblockIssueHighlightPacket.Entry(defaultPort, true));
            positions.add(defaultPort);
        }
        PacketDistributor.sendToPlayer(player, new MultiblockIssueHighlightPacket(highlights));
        var primary = attempt.issues().isEmpty()
                ? Component.translatable("ae2lt.matrix.issue.unknown")
                : Component.translatable("ae2lt.matrix.issue."
                        + attempt.issues().getFirst().name().toLowerCase(java.util.Locale.ROOT));
        if (positions.isEmpty()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.multiblock.scan.failed", primary)
                    .withStyle(ChatFormatting.RED), false);
        } else {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.multiblock.scan.failed_at",
                            primary, MultiblockAutoBuildSupport.describePositions(positions))
                    .withStyle(ChatFormatting.RED), false);
        }
    }

    public void scheduleStructureCheck() {
        scheduleStructureCheck(1L);
    }

    private void scheduleStructureCheck(long delayTicks) {
        if (level == null || level.isClientSide()) {
            return;
        }
        // A neighbor update can invalidate a cache that was already checked earlier in this
        // tick. Force the next reader to validate it once, while still allowing the thousands of
        // pattern-menu slot reads that follow to share that result.
        structureCacheValidationRequired = true;
        long targetTick = level.getGameTime() + Math.max(1L, delayTicks);
        if (scheduledScanTick == NO_SCHEDULED_SCAN || targetTick < scheduledScanTick) {
            scheduledScanTick = targetTick;
        }
        setChanged();
    }

    public void clearStructureBindings() {
        setBoundsConnectedTextureFormed(false);
        clearBindingsInStoredBounds();
    }

    public void scanAndForm(ServerPlayer player) {
        if (!persistentStateOwner) return;
        var attempt = scanCurrent();
        if (attempt.chunksUnavailable()) {
            suspendForUnloadedChunks();
            return;
        }
        if (!attempt.formed()) {
            deform();
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                    "ae2lt.matrix.scan_failed",
                    describeIssues(attempt)).withStyle(ChatFormatting.RED), true);
            return;
        }

        form(attempt.result());
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                "ae2lt.matrix.formed",
                memberCount,
                patternStorageCount,
                craftingUnitCount).withStyle(ChatFormatting.GREEN), true);
    }

    public void autoBuild(ServerPlayer player) {
        if (level == null || level.isClientSide()) {
            return;
        }
        if (isAutoBuilding()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                    "ae2lt.matrix.build_in_progress").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        if (!ensureStructureChunksLoaded()) {
            return;
        }

        int patternStorageBudget = player.getAbilities().instabuild
                ? Integer.MAX_VALUE
                : MultiblockAutoBuildSupport.countMatching(player, this::isPatternStorageItem);
        var plan = createAutoBuildPlan(patternStorageBudget);
        if (!plan.blocked().isEmpty()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                    "ae2lt.matrix.build_blocked",
                    plan.blocked().size(),
                    describeBlockedPositions(plan.blocked())).withStyle(ChatFormatting.RED), false);
            return;
        }

        var requirements = autoBuildRequirementsForMissingBlocks(plan);
        if (!player.getAbilities().instabuild) {
            var missing = MultiblockAutoBuildSupport.findMissingRequirements(player, requirements);
            if (!missing.isEmpty() || plan.missingPatternStorages() > 0) {
                List<MultiblockAutoBuildSupport.NamedCount> extra = plan.missingPatternStorages() > 0
                        ? List.of(new MultiblockAutoBuildSupport.NamedCount(
                                Component.translatable("ae2lt.matrix.pattern_storage_any"),
                                plan.missingPatternStorages()))
                        : List.of();
                com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                        "ae2lt.matrix.build_missing",
                        MultiblockAutoBuildSupport.describeMissing(missing, extra)).withStyle(ChatFormatting.RED), false);
                return;
            }
        }

        var steps = plan.placements().stream()
                .map(p -> new MultiblockAutoBuilder.Step<>(p.localPos(), p.target()))
                .toList();
        if (steps.isEmpty()) {
            finishAutoBuild(player, 0);
            return;
        }

        autoBuilder.start(level, player, getOrientation(), steps, autoBuildHost);
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                "ae2lt.matrix.build_started",
                steps.size()).withStyle(ChatFormatting.GREEN), true);
    }

    private boolean isAutoBuilding() {
        return autoBuilder.active();
    }

    private void tickAutoBuild() {
        if (level != null) {
            autoBuilder.tick(level, autoBuildHost);
        }
    }

    private boolean matchesAutoBuildTarget(MatrixMultiblockComponent component, MatrixAutoBuildPlan.Target target) {
        return switch (target) {
            case CASING -> component == MatrixMultiblockComponent.MATRIX_CASING;
            case CONSTRAINT_FRAME -> component == MatrixMultiblockComponent.MATRIX_CONSTRAINT_FRAME;
            case GLASS -> component == MatrixMultiblockComponent.MATRIX_GLASS;
            case PORT -> component == MatrixMultiblockComponent.MATRIX_PORT;
            case PATTERN_STORAGE -> component.isPatternStorage();
        };
    }

    private void autoBuildPlacementFailed(ServerPlayer player, BlockPos pos) {
        refreshStructure();
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                "ae2lt.matrix.build_place_failed",
                MultiblockAutoBuildSupport.describePosition(pos)).withStyle(ChatFormatting.RED), false);
    }

    private void finishAutoBuild(ServerPlayer player, int placedBlocks) {
        var attempt = scanCurrent();
        if (attempt.chunksUnavailable()) {
            suspendForUnloadedChunks();
            return;
        }
        if (attempt.formed()) {
            form(attempt.result());
            Component message = placedBlocks == 0
                    ? Component.translatable("ae2lt.matrix.build_already_complete")
                    : Component.translatable("ae2lt.matrix.build_complete", placedBlocks);
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, message.copy().withStyle(ChatFormatting.GREEN), true);
            return;
        }

        deform();
        Component message = placedBlocks == 0
                ? Component.translatable("ae2lt.matrix.build_nothing_to_place")
                : Component.translatable("ae2lt.matrix.build_placed", placedBlocks);
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, message.copy().withStyle(ChatFormatting.GREEN), true);
    }

    public void upgradePatternStorage(ServerPlayer player) {
        var attempt = scanCurrent();
        if (attempt.chunksUnavailable()) {
            suspendForUnloadedChunks();
            return;
        }
        if (!attempt.formed()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                    "ae2lt.matrix.scan_failed",
                    describeIssues(attempt)).withStyle(ChatFormatting.RED), true);
            return;
        }

        var t1Storages = new ArrayList<MatrixPatternStorageBlockEntity>();
        var t2Storages = new ArrayList<MatrixPatternStorageBlockEntity>();
        for (var member : attempt.result().patternMembers()) {
            if (member.component() != MatrixMultiblockComponent.PATTERN_STORAGE_T1
                    && member.component() != MatrixMultiblockComponent.PATTERN_STORAGE_T2) {
                continue;
            }
            if (level.getBlockEntity(member.worldPos()) instanceof MatrixPatternStorageBlockEntity storage) {
                (member.component() == MatrixMultiblockComponent.PATTERN_STORAGE_T1
                        ? t1Storages : t2Storages).add(storage);
            }
        }

        if (t1Storages.isEmpty() && t2Storages.isEmpty()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.matrix.upgrade_none")
                    .withStyle(ChatFormatting.YELLOW), true);
            return;
        }

        int availableT1Upgrades = MultiblockAutoBuildSupport.countItem(
                player, ModItems.MATTER_WARPING_MATRIX_PATTERN_STORAGE_UPGRADE.get());
        int availableT2Upgrades = MultiblockAutoBuildSupport.countItem(
                player, ModItems.DENSE_TOPOLOGICAL_LATTICE.get());
        if (availableT1Upgrades <= 0 && availableT2Upgrades <= 0 && !player.getAbilities().instabuild) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.matrix.upgrade_missing")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }

        int t1Upgrades = player.getAbilities().instabuild ? t1Storages.size()
                : Math.min(availableT1Upgrades, t1Storages.size());
        int t2Upgrades = player.getAbilities().instabuild ? t2Storages.size()
                : Math.min(availableT2Upgrades, t2Storages.size());
        if (t1Upgrades == 0 && t2Upgrades == 0) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.matrix.upgrade_missing")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        for (int i = 0; i < t1Upgrades; i++) {
            upgradeStorageInPlace(t1Storages.get(i),
                    ModBlocks.MATTER_WARPING_MATRIX_PATTERN_STORAGE_T2.get());
        }
        for (int i = 0; i < t2Upgrades; i++) {
            upgradeStorageInPlace(t2Storages.get(i),
                    ModBlocks.MATTER_WARPING_MATRIX_PATTERN_STORAGE_T3.get());
        }
        if (!player.getAbilities().instabuild) {
            MultiblockAutoBuildSupport.consumeItem(
                    player, ModItems.MATTER_WARPING_MATRIX_PATTERN_STORAGE_UPGRADE.get(), t1Upgrades);
            MultiblockAutoBuildSupport.consumeItem(
                    player, ModItems.DENSE_TOPOLOGICAL_LATTICE.get(), t2Upgrades);
        }
        scanAndForm(player);
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                "ae2lt.matrix.upgraded_tiers", t1Upgrades, t2Upgrades)
                .withStyle(ChatFormatting.GREEN), true);
    }

    public List<MatrixPatternStorageBlockEntity> findPatternStorages() {
        if (level == null || !isFormed()) {
            return List.of();
        }
        ensureStructureCache();
        if (!validateStructureCacheForCurrentTick()) return List.of();
        return cachedPatternStorages;
    }

    public boolean ownsPatternStorage(MatrixPatternStorageBlockEntity storage) {
        if (storage == null || level == null || !isFormed()) return false;
        ensureStructureCache();
        return validateStructureCacheForCurrentTick() && cachedPatternStorageSet.contains(storage);
    }

    private void cachePatternStorages(List<MatrixPatternStorageBlockEntity> storages) {
        cachedPatternStorages = storages;
        var identities = Collections.newSetFromMap(
                new IdentityHashMap<MatrixPatternStorageBlockEntity, Boolean>());
        identities.addAll(storages);
        cachedPatternStorageSet = identities;
    }

    public List<MatrixCraftingUnit> findCraftingUnits() {
        if (level == null || !isFormed()) {
            return List.of();
        }
        ensureStructureCache();
        if (!validateStructureCacheForCurrentTick()) return List.of();
        return cachedCraftingUnits;
    }

    public List<IPatternDetails> getAvailablePatterns() {
        return cluster.getAvailablePatterns();
    }

    public boolean isMatrixBusy() {
        return cluster.isBusy();
    }

    /** Independent exact-quantity capability, available only on a formed multidimensional matrix. */
    public boolean isBigCraftingAvailable() {
        return isFormed() && cluster.batchDispatchMode() == BatchDispatchMode.UNBOUNDED;
    }

    /** Multidimensional dispatch is energy-free, just as on its legacy long path. */
    public java.math.BigInteger acceptBigCrafting(
            com.moakiee.ae2lt.crafting.big.BigMatrixRecipe recipe, java.math.BigInteger requested) {
        if (requested.signum() <= 0 || !validateBigRecipe(recipe)) return java.math.BigInteger.ZERO;
        var port = getLinkedPort();
        return port != null && port.isLinkConnected() && cluster.acceptExactProviderCall()
                ? requested : java.math.BigInteger.ZERO;
    }

    public boolean validateBigRecipe(com.moakiee.ae2lt.crafting.big.BigMatrixRecipe recipe) {
        if (!isBigCraftingAvailable() || level == null) return false;
        for (var storage : findPatternStorages()) {
            for (var pattern : storage.getPatternsByDefinition(recipe.definition())) {
                if (recipe.matches(pattern, level)) return true;
            }
        }
        return false;
    }

    public long getBatchCapacity(IPatternDetails details) {
        return cluster.getBatchCapacity(details);
    }

    public BatchDispatchMode getBatchDispatchMode() {
        return cluster.batchDispatchMode();
    }

    public long pushBatch(IPatternDetails details, KeyCounter[] oneCopyTemplate, long maxCraft) {
        return pushBatch(details, oneCopyTemplate, maxCraft, null);
    }

    public long pushBatch(IPatternDetails details, KeyCounter[] oneCopyTemplate, long maxCraft,
                          @Nullable DeferredCraftingProvider.OutputSink returns) {
        long remaining = cluster.pushBatch(details, oneCopyTemplate, maxCraft, returns);
        if (remaining != maxCraft) persistRuntimeStateIfChanged();
        return remaining;
    }

    public boolean pushPattern(IPatternDetails details, KeyCounter[] oneCopyTemplate) {
        return pushPattern(details, oneCopyTemplate, null);
    }

    public boolean pushPattern(IPatternDetails details, KeyCounter[] oneCopyTemplate,
                               @Nullable DeferredCraftingProvider.OutputSink returns) {
        boolean accepted = cluster.pushSingle(details, oneCopyTemplate, returns);
        if (accepted) persistRuntimeStateIfChanged();
        return accepted;
    }

    public boolean isWorking() {
        return formed && cluster.isWorking();
    }

    @Override
    public long getGameTime() {
        return level != null ? level.getGameTime() : 0L;
    }

    @Override
    public boolean isConnected() {
        var port = getLinkedPort();
        return port != null && port.isLinkConnected();
    }

    @Override
    public long affordableOperations(long requestedOperations) {
        if (isBigCraftingAvailable() && isConnected()) return Math.max(0L, requestedOperations);
        if (requestedOperations <= 0L) {
            return 0L;
        }
        var port = getLinkedPort();
        var grid = port != null && port.isLinkConnected() ? port.getGrid() : null;
        if (grid == null) {
            return 0L;
        }
        double requestedPower = (double) requestedOperations;
        double available = grid.getEnergyService().extractAEPower(
                requestedPower, Actionable.SIMULATE, PowerMultiplier.CONFIG);
        if (available == Double.POSITIVE_INFINITY
                || available >= requestedPower - POWER_EPSILON) {
            return requestedOperations;
        }
        if (!Double.isFinite(available)) {
            return 0L;
        }
        return Math.min(requestedOperations, Math.max(0L, (long) Math.floor(available)));
    }

    @Override
    public void consumeOperations(long acceptedOperations) {
        if (isBigCraftingAvailable()) return;
        if (acceptedOperations <= 0L) {
            return;
        }
        var port = getLinkedPort();
        var grid = port != null && port.isLinkConnected() ? port.getGrid() : null;
        if (grid != null) {
            grid.getEnergyService().extractAEPower(
                    (double) acceptedOperations,
                    Actionable.MODULATE,
                    PowerMultiplier.CONFIG);
        }
    }

    @Override
    public long insertToNetwork(AEKey key, long amount) {
        var port = getLinkedPort();
        return port != null ? port.insertToNetworkLink(key, amount) : 0L;
    }

    @Override
    public void spawnToWorld(AEKey key, long amount) {
        if (level == null || level.isClientSide() || key == null || amount <= 0) return;
        var drops = new ArrayList<ItemStack>();
        key.addDrops(amount, drops, level, worldPosition);
        for (var drop : drops) {
            if (!drop.isEmpty()) NativeStackDropHelper.popResource(level, worldPosition, drop);
        }
    }

    public void persistRuntimeStateIfChanged() {
        if (!persistentStateOwner || !machineId.equals(loadedRuntimeId)
                || !(level instanceof ServerLevel serverLevel)) return;
        var state = new CompoundTag();
        cluster.writeEngineTo(state, serverLevel.registryAccess());
        ControllerMachineStateSavedData.get(serverLevel)
                .setState(MachineType.MATRIX, machineId, state);
    }

    /**
     * Called only for an actual block replacement, before the port is unlinked.
     * Deliver every output accepted by the network and retain the remainder in
     * UUID-keyed SavedData.
     */
    public void prepareForControllerRemoval() {
        patternMigration.stop(com.moakiee.ae2lt.logic.craft.migration.PatternMigrationSnapshot.Reason.TARGET_CHANGED);
        patternMigration.dropRecovery();
        if (!persistentStateOwner || !(level instanceof ServerLevel)) return;
        cluster.tryReleaseOutputs();
        persistRuntimeStateIfChanged();
    }

    private void ensureRuntimeStateLoaded(MatrixPortBlockEntity port) {
        if (machineId.equals(loadedRuntimeId) || !(level instanceof ServerLevel serverLevel)) return;
        cluster.suspendRuntime();
        var data = ControllerMachineStateSavedData.get(serverLevel);
        boolean stored = data.hasState(MachineType.MATRIX, machineId);
        var legacy = port.copyLegacyClusterState();
        var state = stored ? data.getState(MachineType.MATRIX, machineId)
                : legacy != null ? legacy : new CompoundTag();
        cluster.readEngineFrom(state, serverLevel.registryAccess());
        loadedRuntimeId = machineId;
        if (!stored) persistRuntimeStateIfChanged();
        if (legacy != null) port.consumeLegacyClusterState();
    }

    private void suspendRuntime() {
        cluster.suspendRuntime();
        loadedRuntimeId = null;
    }

    private List<IPatternDetails> collectAvailablePatterns() {
        if (!isFormed() || level == null) return List.of();
        var result = new ArrayList<IPatternDetails>();
        for (var storage : findPatternStorages()) {
            result.addAll(storage.getAvailablePatterns());
        }
        return List.copyOf(result);
    }

    private MatrixMultiblockScanAttempt scanCurrent() {
        var attempt = MatrixMultiblockScanner.scan(level, worldPosition, getOrientation());
        primaryScanIssue = attempt.issues().isEmpty() ? null : attempt.issues().getFirst();
        return attempt;
    }

    private MatrixPortBlockEntity getLinkedPort() {
        if (level == null || !isFormed() || portPos == null || !level.isLoaded(portPos)) {
            return null;
        }
        return level.getBlockEntity(portPos) instanceof MatrixPortBlockEntity port
                && port.isLinkedTo(worldPosition, machineId) ? port : null;
    }

    private void form(MatrixMultiblockScanResult result) {
        persistRuntimeStateIfChanged();
        List<BlockPos> newPatternStoragePositions = result.patternMembers().stream()
                .map(member -> member.worldPos().immutable())
                .toList();
        boolean bindingLayoutChanged = !formed
                || orientation != result.orientation()
                || !result.portPos().equals(portPos)
                || !result.minPos().equals(minPos)
                || !result.maxPos().equals(maxPos)
                || !newPatternStoragePositions.equals(patternStoragePositions);
        if (bindingLayoutChanged) {
            setBoundsConnectedTextureFormed(false);
            clearBindingsInStoredBounds();
        }
        formed = true;
        primaryScanIssue = null;
        structureAvailable = true;
        waitingForChunks = false;
        nextChunkCheckTick = level.getGameTime() + CHUNK_RECHECK_INTERVAL_TICKS;
        orientation = result.orientation();
        portPos = result.portPos();
        minPos = result.minPos();
        maxPos = result.maxPos();
        memberCount = result.members().size();
        patternStorageCount = result.patternMembers().size();
        craftingUnitCount = result.craftingMembers().size();
        patternStoragePositions = newPatternStoragePositions;
        cachePatternStorages(resolvePatternStorages(result));
        craftingUnitCacheEntries = createCraftingUnitCacheEntries(result);
        cachedCraftingUnits = craftingUnitCacheEntries.stream()
                .map(CraftingUnitCacheEntry::unit)
                .toList();
        structureCacheValid = true;
        rememberStructureCacheValidation(true);

        if (level.getBlockEntity(result.portPos()) instanceof MatrixPortBlockEntity port) {
            ensureRuntimeStateLoaded(port);
        }
        bindMembers(result);
        setMembersFormed(result, true);
        setChangedAndUpdate();
    }

    private void deform() {
        persistRuntimeStateIfChanged();
        clearBindingsInStoredBounds();
        setBoundsConnectedTextureFormed(false);
        formed = false;
        structureAvailable = false;
        waitingForChunks = false;
        nextChunkCheckTick = 0L;
        portPos = null;
        minPos = null;
        maxPos = null;
        memberCount = 0;
        patternStorageCount = 0;
        craftingUnitCount = 0;
        patternStoragePositions = List.of();
        cachePatternStorages(List.of());
        craftingUnitCacheEntries = List.of();
        cachedCraftingUnits = List.of();
        structureCacheValid = false;
        rememberStructureCacheValidation(false);
        setChangedAndUpdate();
    }

    private List<MatrixPatternStorageBlockEntity> resolvePatternStorages(MatrixMultiblockScanResult result) {
        var storages = new ArrayList<MatrixPatternStorageBlockEntity>();
        for (var member : result.patternMembers()) {
            if (level.isLoaded(member.worldPos())
                    && level.getBlockEntity(member.worldPos()) instanceof MatrixPatternStorageBlockEntity storage) {
                storages.add(storage);
            }
        }
        return List.copyOf(storages);
    }

    private List<CraftingUnitCacheEntry> createCraftingUnitCacheEntries(
            MatrixMultiblockScanResult result) {
        var entries = new ArrayList<CraftingUnitCacheEntry>();
        for (var member : result.craftingMembers()) {
            var unit = member.component().toCraftingUnit(distanceToCraftingCenter(member.localPos()));
            if (unit != null) {
                entries.add(new CraftingUnitCacheEntry(
                        member.worldPos().immutable(), member.component(), unit));
            }
        }
        return List.copyOf(entries);
    }

    private boolean validateStructureCacheForCurrentTick() {
        if (level == null || !isFormed() || !structureCacheValid) {
            rememberStructureCacheValidation(false);
            return false;
        }

        long currentTick = level.getGameTime();
        if (!structureCacheValidationRequired && lastStructureCacheValidationTick == currentTick) {
            return lastStructureCacheValidationResult;
        }

        boolean valid = validateStructureCache();
        rememberStructureCacheValidation(valid);
        return valid;
    }

    private boolean validateStructureCache() {
        if (level == null || !isFormed() || !structureCacheValid) return false;

        var storages = CompletePhysicalStorageSet.resolve(patternStoragePositions, pos -> {
            if (!level.isLoaded(pos)) return null;
            var blockEntity = level.getBlockEntity(pos);
            return blockEntity instanceof MatrixPatternStorageBlockEntity storage
                    && !storage.isRemoved() && worldPosition.equals(storage.getControllerPos())
                    ? storage : null;
        });
        var units = CompletePhysicalStorageSet.resolve(craftingUnitCacheEntries, entry -> {
            if (!level.isLoaded(entry.pos())) return null;
            return MatrixMultiblockScanner.componentAt(level, entry.pos()) == entry.component()
                    ? entry.unit() : null;
        });
        if (storages.isEmpty() || units.isEmpty()) {
            suspendForUnloadedChunks();
            nextChunkCheckTick = level.getGameTime();
            return false;
        }
        cachePatternStorages(storages.orElseThrow());
        cachedCraftingUnits = units.orElseThrow();
        return true;
    }

    private void rememberStructureCacheValidation(boolean valid) {
        lastStructureCacheValidationTick = level != null
                ? level.getGameTime()
                : Long.MIN_VALUE;
        lastStructureCacheValidationResult = valid;
        structureCacheValidationRequired = false;
    }

    private static int distanceToCraftingCenter(BlockPos localPos) {
        var center = MatrixMultiblockTemplate.CRAFTING_CENTER_LOCAL;
        return Math.abs(localPos.getX() - center.getX())
                + Math.abs(localPos.getY() - center.getY())
                + Math.abs(localPos.getZ() - center.getZ());
    }

    private void refreshStructure() {
        var attempt = scanCurrent();
        if (attempt.chunksUnavailable()) {
            suspendForUnloadedChunks();
        } else if (attempt.formed()) {
            form(attempt.result());
        } else if (formed) {
            deform();
        }
    }

    private void ensureStructureCache() {
        if (!isFormed() || structureCacheValid || level == null || level.isClientSide()) {
            return;
        }
        refreshStructure();
    }

    private void checkChunkAvailability() {
        if (level == null || (!formed && !waitingForChunks)) {
            return;
        }
        if (!MatrixMultiblockScanner.areRequiredChunksLoaded(level, worldPosition, getOrientation())) {
            suspendForUnloadedChunks();
        } else if (!structureAvailable || waitingForChunks) {
            scheduleStructureCheck();
        }
    }

    private void suspendForUnloadedChunks() {
        boolean changed = !waitingForChunks || structureAvailable || structureCacheValid
                || !cachedPatternStorages.isEmpty() || !cachedCraftingUnits.isEmpty();
        waitingForChunks = true;
        structureAvailable = false;
        structureCacheValid = false;
        rememberStructureCacheValidation(false);
        cachePatternStorages(List.of());
        craftingUnitCacheEntries = List.of();
        cachedCraftingUnits = List.of();
        if (changed && level != null && portPos != null && level.isLoaded(portPos)
                && level.getBlockEntity(portPos) instanceof MatrixPortBlockEntity port) {
            port.suspendFromController(worldPosition);
        }
        if (changed) {
            setChangedAndUpdate();
        }
    }

    private boolean ensureStructureChunksLoaded() {
        if (MatrixMultiblockScanner.areRequiredChunksLoaded(level, worldPosition, getOrientation())) {
            return true;
        }
        suspendForUnloadedChunks();
        return false;
    }

    private void bindMembers(MatrixMultiblockScanResult result) {
        MatrixPortBlockEntity linkedPort = null;
        if (level.isLoaded(result.portPos())
                && level.getBlockEntity(result.portPos()) instanceof MatrixPortBlockEntity port) {
            linkedPort = port;
        }

        // Publishing the port refreshes AE2's crafting provider synchronously. Restore every
        // storage owner first so that the first getAvailablePatterns() call after a reload sees
        // the persisted patterns instead of caching an empty provider.
        for (MatrixMultiblockMember member : result.patternMembers()) {
            if (level.isLoaded(member.worldPos())
                    && level.getBlockEntity(member.worldPos()) instanceof MatrixPatternStorageBlockEntity storage) {
                storage.setControllerPos(worldPosition);
            }
        }
        if (linkedPort != null) {
            linkedPort.bindToController(worldPosition, machineId);
        }

        // Once the sole channel-consuming port is published, expose every physical storage as
        // an independent channel-free PatternContainer leaf.
        for (MatrixMultiblockMember member : result.patternMembers()) {
            if (level.isLoaded(member.worldPos())
                    && level.getBlockEntity(member.worldPos()) instanceof MatrixPatternStorageBlockEntity storage) {
                storage.bindToController(worldPosition, linkedPort);
            }
        }
    }

    private void clearBindingsInStoredBounds() {
        if (level == null || minPos == null || maxPos == null) {
            return;
        }
        for (int x = minPos.getX(); x <= maxPos.getX(); x++) {
            for (int y = minPos.getY(); y <= maxPos.getY(); y++) {
                for (int z = minPos.getZ(); z <= maxPos.getZ(); z++) {
                    var pos = new BlockPos(x, y, z);
                    if (!level.isLoaded(pos)) {
                        continue;
                    }
                    var be = level.getBlockEntity(pos);
                    if (be instanceof MatrixPortBlockEntity port && worldPosition.equals(port.getControllerPos())) {
                        port.bindToController(null);
                    } else if (be instanceof MatrixPatternStorageBlockEntity storage
                            && worldPosition.equals(storage.getControllerPos())) {
                        storage.setControllerPos(null);
                    }
                }
            }
        }
    }

    private void setMembersFormed(MatrixMultiblockScanResult result, boolean formedValue) {
        for (MatrixMultiblockMember member : result.members()) {
            setConnectedTextureFormed(member.worldPos(), formedValue);
        }
    }

    private void setBoundsConnectedTextureFormed(boolean formedValue) {
        if (level == null || minPos == null || maxPos == null) {
            return;
        }
        for (int x = minPos.getX(); x <= maxPos.getX(); x++) {
            for (int y = minPos.getY(); y <= maxPos.getY(); y++) {
                for (int z = minPos.getZ(); z <= maxPos.getZ(); z++) {
                    setConnectedTextureFormed(new BlockPos(x, y, z), formedValue);
                }
            }
        }
    }

    // Toggle FORMED on connected-texture matrix blocks. Client-only update.
    private void setConnectedTextureFormed(BlockPos pos, boolean formedValue) {
        if (level == null || !level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof MatrixMultiblockComponentBlock componentBlock
                && componentBlock.matrixComponent(state) != MatrixMultiblockComponent.MATRIX_CONTROLLER
                && state.hasProperty(MatrixFormedBlock.FORMED)
                && state.getValue(MatrixFormedBlock.FORMED) != formedValue) {
            level.setBlock(pos, state.setValue(MatrixFormedBlock.FORMED, formedValue), Block.UPDATE_CLIENTS);
        }
    }

    private void syncRenderState() {
        if (level == null || level.isClientSide()) {
            return;
        }
        BlockState state = getBlockState();
        if (!state.hasProperty(MatrixControllerBlock.FORMED) || !state.hasProperty(MatrixControllerBlock.WORKING)) {
            return;
        }
        boolean activeFormed = isFormed();
        boolean working = isWorking();
        if (state.getValue(MatrixControllerBlock.FORMED) != activeFormed
                || state.getValue(MatrixControllerBlock.WORKING) != working) {
            level.setBlock(worldPosition, state
                    .setValue(MatrixControllerBlock.FORMED, activeFormed)
                    .setValue(MatrixControllerBlock.WORKING, working), Block.UPDATE_CLIENTS);
        }
    }

    private MatrixAutoBuildPlan createAutoBuildPlan(int patternStorageBudget) {
        Direction facing = getOrientation();
        return MatrixAutoBuildPlan.create(local -> MatrixMultiblockScanner.componentAt(
                level,
                MatrixMultiblockScanner.worldPos(worldPosition, local, facing)), patternStorageBudget);
    }

    private java.util.Map<Item, Integer> autoBuildRequirementsForMissingBlocks(MatrixAutoBuildPlan plan) {
        var result = new java.util.LinkedHashMap<Item, Integer>();
        for (var placement : plan.placements()) {
            if (placement.target() == MatrixAutoBuildPlan.Target.PATTERN_STORAGE) {
                continue;
            }
            var state = stateForAutoBuild(placement.target());
            if (state == null || state.isAir()) {
                continue;
            }
            Item item = state.getBlock().asItem();
            if (item != net.minecraft.world.item.Items.AIR) {
                result.merge(item, 1, Integer::sum);
            }
        }
        return result;
    }

    private BlockState stateForAutoBuild(MatrixAutoBuildPlan.Target target) {
        return switch (target) {
            case CASING -> ModBlocks.MATTER_WARPING_MATRIX_CASING.get().defaultBlockState();
            case CONSTRAINT_FRAME -> ModBlocks.MATTER_WARPING_MATRIX_CONSTRAINT_FRAME.get().defaultBlockState();
            case GLASS -> ModBlocks.MATTER_WARPING_MATRIX_GLASS.get().defaultBlockState();
            case PORT -> ModBlocks.MATTER_WARPING_MATRIX_PORT.get().defaultBlockState();
            case PATTERN_STORAGE -> ModBlocks.MATTER_WARPING_MATRIX_PATTERN_STORAGE_T1.get().defaultBlockState();
        };
    }

    private BlockState stateForPatternStorageItem(Item item) {
        if (item instanceof BlockItem blockItem && blockItem.getBlock() instanceof MatrixPatternStorageBlock) {
            return blockItem.getBlock().defaultBlockState();
        }
        return null;
    }

    private boolean isPatternStorageItem(Item item) {
        return item instanceof BlockItem blockItem && blockItem.getBlock() instanceof MatrixPatternStorageBlock;
    }

    private void upgradeStorageInPlace(MatrixPatternStorageBlockEntity oldStorage, Block targetBlock) {
        var pos = oldStorage.getBlockPos();
        var contents = oldStorage.copyContents();
        level.setBlock(pos, targetBlock.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof MatrixPatternStorageBlockEntity newStorage) {
            newStorage.loadContents(contents);
            newStorage.setControllerPos(worldPosition);
        }
    }

    private Component describeBlockedPositions(List<BlockPos> localPositions) {
        Direction facing = getOrientation();
        var worldPositions = localPositions.stream()
                .map(local -> MatrixMultiblockScanner.worldPos(worldPosition, local, facing))
                .toList();
        return MultiblockAutoBuildSupport.describePositions(worldPositions);
    }

    private String describeIssues(MatrixMultiblockScanAttempt attempt) {
        if (attempt.issues().isEmpty()) {
            return "unknown";
        }
        return attempt.issues().stream().map(Enum::name).reduce((a, b) -> a + ", " + b).orElse("unknown");
    }

    private Direction orientationFromState(BlockState state) {
        if (state.hasProperty(MatrixMultiblockDirectionalBlock.FACING)) {
            Direction facing = state.getValue(MatrixMultiblockDirectionalBlock.FACING);
            if (facing.getAxis() != Direction.Axis.Y) {
                return facing;
            }
        }
        return Direction.NORTH;
    }

    private void setChangedAndUpdate() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        HolderLookup.Provider registries = this.level != null ? this.level.registryAccess() : net.minecraft.core.RegistryAccess.EMPTY;
        super.saveAdditional(output);
        patternMigration.writeTo(tag, registries);
        tag.putBoolean(TAG_FORMED, formed);
        tag.putInt(TAG_ORIENTATION, orientation.get3DDataValue());
        if (portPos != null) {
            tag.putLong(TAG_PORT_POS, portPos.asLong());
        }
        if (minPos != null) {
            tag.putLong(TAG_MIN_POS, minPos.asLong());
        }
        if (maxPos != null) {
            tag.putLong(TAG_MAX_POS, maxPos.asLong());
        }
        tag.putInt(TAG_MEMBER_COUNT, memberCount);
        tag.putInt(TAG_PATTERN_STORAGE_COUNT, patternStorageCount);
        tag.putInt(TAG_CRAFTING_UNIT_COUNT, craftingUnitCount);
        com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(tag, TAG_MACHINE_ID, machineId);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        HolderLookup.Provider registries = input.lookup();
        super.loadAdditional(input);
        patternMigration.readFrom(tag, registries);
        formed = tag.getBooleanOr(TAG_FORMED, false);
        structureCacheValid = false;
        structureCacheValidationRequired = true;
        lastStructureCacheValidationResult = false;
        lastStructureCacheValidationTick = Long.MIN_VALUE;
        structureAvailable = false;
        waitingForChunks = false;
        nextChunkCheckTick = 0L;
        patternStoragePositions = List.of();
        cachePatternStorages(List.of());
        craftingUnitCacheEntries = List.of();
        cachedCraftingUnits = List.of();
        orientation = Direction.from3DDataValue(tag.getIntOr(TAG_ORIENTATION, 0));
        if (orientation.getAxis() == Direction.Axis.Y) {
            orientation = Direction.NORTH;
        }
        portPos = com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_PORT_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLongOr(TAG_PORT_POS, 0L)) : null;
        minPos = com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_MIN_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLongOr(TAG_MIN_POS, 0L)) : null;
        maxPos = com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_MAX_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLongOr(TAG_MAX_POS, 0L)) : null;
        memberCount = tag.getIntOr(TAG_MEMBER_COUNT, 0);
        patternStorageCount = tag.getIntOr(TAG_PATTERN_STORAGE_COUNT, 0);
        craftingUnitCount = tag.getIntOr(TAG_CRAFTING_UNIT_COUNT, 0);
        if (com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.has(tag, TAG_MACHINE_ID)) machineId = com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.get(tag, TAG_MACHINE_ID);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        claimPersistentState();
        nextChunkCheckTick = level != null ? level.getGameTime() : 0L;
        scheduleStructureCheck();
    }

    @Override
    public void onChunkUnloaded() {
        patternMigration.stop(com.moakiee.ae2lt.logic.craft.migration.PatternMigrationSnapshot.Reason.TARGET_CHANGED);
        persistRuntimeStateIfChanged();
        suspendRuntime();
        releasePersistentState();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        patternMigration.stop(com.moakiee.ae2lt.logic.craft.migration.PatternMigrationSnapshot.Reason.TARGET_CHANGED);
        persistRuntimeStateIfChanged();
        suspendRuntime();
        releasePersistentState();
        super.setRemoved();
    }

    private void claimPersistentState() {
        if (level instanceof ServerLevel serverLevel) {
            persistentStateOwner = ControllerMachineStateSavedData.get(serverLevel)
                    .claim(MachineType.MATRIX, machineId, serverLevel, worldPosition);
        }
    }

    private void releasePersistentState() {
        if (persistentStateOwner && level instanceof ServerLevel serverLevel) {
            ControllerMachineStateSavedData.get(serverLevel)
                    .release(MachineType.MATRIX, machineId, serverLevel, worldPosition);
        }
        persistentStateOwner = false;
    }

    private record CraftingUnitCacheEntry(
            BlockPos pos,
            MatrixMultiblockComponent component,
            MatrixCraftingUnit unit) {
    }
    @Override
    public void preRemoveSideEffects(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState oldState) {
        prepareForControllerRemoval();
        clearStructureBindings();
        super.preRemoveSideEffects(pos, oldState);
    }

}
