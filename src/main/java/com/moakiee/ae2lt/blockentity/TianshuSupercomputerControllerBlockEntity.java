package com.moakiee.ae2lt.blockentity;

import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import com.moakiee.ae2lt.block.TianshuSupercomputerControllerBlock;
import com.moakiee.ae2lt.block.TianshuSupercomputerPortBlock;
import com.moakiee.ae2lt.block.TianshuSupercomputerStructureBlock;
import com.moakiee.ae2lt.crafting.big.BigCraftingPlanningPolicy;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanAttempt;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockComponent;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanResult;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanner;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanIssue;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.moakiee.ae2lt.logic.tianshu.TianshuAutoBuildPlan;
import com.moakiee.ae2lt.logic.multiblock.MultiblockAutoBuildSupport;
import com.moakiee.ae2lt.logic.multiblock.MultiblockAutoBuilder;
import com.moakiee.ae2lt.network.MultiblockIssueHighlightPacket;
import net.neoforged.neoforge.network.PacketDistributor;
import com.moakiee.ae2lt.logic.tianshu.CpuInternalCoreProfile;
import com.moakiee.ae2lt.logic.tianshu.CpuMainCoreTier;
import com.moakiee.ae2lt.logic.tianshu.TianshuFunctionProfile;
import com.moakiee.ae2lt.logic.tianshu.TianshuCraftingCpuHost;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternDecoder;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternRepository;
import com.moakiee.ae2lt.logic.tianshu.maintenance.TianshuInventoryMaintenanceHost;
import com.moakiee.ae2lt.logic.tianshu.maintenance.TianshuInventoryMaintenanceService;
import com.moakiee.ae2lt.logic.persistence.ControllerMachineIdentity;
import com.moakiee.ae2lt.logic.persistence.ControllerMachineStateSavedData;
import com.moakiee.ae2lt.logic.persistence.ControllerMachineStateSavedData.MachineType;
import com.moakiee.ae2lt.logic.persistence.CompletePhysicalStorageSet;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.util.NativeStackDropHelper;
import com.moakiee.thunderbolt.core.crafting.support.CraftingProviderChangeTracker;
import com.moakiee.thunderbolt.core.crafting.loop.ReusableSeedPattern;
import com.moakiee.thunderbolt.api.crafting.ConfigurableCraftingAlgorithmProvider;
import com.moakiee.thunderbolt.api.crafting.DefaultCraftingAlgorithmProviderState;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPoolHost;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import com.google.common.collect.ImmutableSet;
import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import appeng.me.service.CraftingService;
import appeng.helpers.IPriorityHost;
import appeng.menu.ISubMenu;
import appeng.menu.MenuOpener;
import com.moakiee.ae2lt.menu.TianshuSupercomputerControllerMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class TianshuSupercomputerControllerBlockEntity extends BlockEntity
        implements TimeWheelCraftingCpuPoolHost, TianshuInventoryMaintenanceHost,
        TianshuCraftingCpuHost, IPriorityHost {
    private static final long NO_SCAN = Long.MIN_VALUE;
    private static final int CHUNK_RECHECK_INTERVAL_TICKS = 20;
    private static final String TAG_FORMED = "Formed";
    private static final String TAG_PORT_POS = "PortPos";
    private static final String TAG_MIN_POS = "MinPos";
    private static final String TAG_MAX_POS = "MaxPos";
    private static final String TAG_MEMBER_COUNT = "MemberCount";
    private static final String TAG_MAIN_CORE = "MainCore";
    private static final String TAG_STORAGE_UNITS = "CapacityCores";
    private static final String TAG_PARALLEL_UNITS = "ParallelCores";
    private static final String TAG_AMPLIFIER_UNITS = "AmplifierCores";
    private static final String TAG_CLOSED_LOOP_STORAGES = "ClosedLoopStorages";
    private static final String TAG_SEED_STORAGES = "SeedStorages";
    private static final String TAG_MACHINE_ID = "MachineId";
    private static final String TAG_FAST_PLANNING = "FastPlanning";
    private static final String TAG_ADAPTIVE_BATCH_NORMAL_PROVIDERS = "AdaptiveBatchNormalProviders";
    private static final String TAG_CPU_PRIORITY = "CpuPriority";
    private static final String TAG_ALGORITHM_PROVIDER = "CraftingAlgorithmProvider";
    private static final String TAG_CPU_POOL = "CpuPool";
    private static final String TAG_MAINTENANCE = "InventoryMaintenance";
    private boolean formed;
    private BlockPos portPos;
    private BlockPos minPos;
    private BlockPos maxPos;
    private int memberCount;
    private CpuInternalCoreProfile coreProfile = CpuInternalCoreProfile.empty();
    private TianshuFunctionProfile functionProfile = TianshuFunctionProfile.empty();
    private final TimeWheelCraftingCpuPool cpuPool = new TimeWheelCraftingCpuPool(
            this, 0L, 0, 1L, false);
    private final ClosedLoopPatternRepository closedLoopPatterns =
            new ClosedLoopPatternRepository(() -> functionProfile.closedLoopPatternCapacity());
    private final IdentityHashMap<ClosedLoopPatternPayload, ClosedLoopPatternDecoder.DecodedPayload>
            decodedClosedLoopPatterns = new IdentityHashMap<>();
    private final TianshuInventoryMaintenanceService maintenance =
            new TianshuInventoryMaintenanceService(this);
    private List<BlockPos> patternStoragePositions = List.of();
    private List<BlockPos> seedStoragePositions = List.of();
    private UUID machineId = UUID.randomUUID();
    private boolean identityInitialized;
    private boolean persistentStateOwner;
    private UUID loadedRuntimeId;
    private boolean structureAvailable;
    private boolean waitingForChunks;
    private long scheduledScanTick = NO_SCAN;
    private long nextChunkCheckTick;
    private List<TianshuMultiblockScanIssue> lastIssues = List.of();
    private boolean fastPlanningEnabled = true;
    private boolean adaptiveBatchNormalProviders;
    private int cpuPriority;
    private final MultiblockAutoBuilder<TianshuAutoBuildPlan.Target> autoBuilder =
            new MultiblockAutoBuilder<>(MultiblockAutoBuilder.Policy.STEP_BY_STEP);
    private final MultiblockAutoBuilder.Host<TianshuAutoBuildPlan.Target> autoBuildHost =
            new MultiblockAutoBuilder.Host<>() {
                @Override
                public BlockPos anchorPos() {
                    return worldPosition;
                }

                @Override
                public BlockPos worldPos(BlockPos localPos, Direction facing) {
                    return TianshuMultiblockScanner.worldPos(worldPosition, localPos, facing);
                }

                @Override
                public boolean isSatisfied(Level lvl, BlockPos pos, TianshuAutoBuildPlan.Target target) {
                    return matchesAutoBuildTarget(TianshuMultiblockScanner.componentAt(lvl, pos), target);
                }

                @Override
                public boolean isAirForPlacement(Level lvl, BlockPos pos) {
                    return TianshuMultiblockScanner.componentAt(lvl, pos) == TianshuMultiblockComponent.AIR;
                }

                @Override
                public MultiblockAutoBuilder.ResolvedPlacement resolvePlacement(
                        ServerPlayer player, BlockPos pos, Direction facing, TianshuAutoBuildPlan.Target target) {
                    return MultiblockAutoBuilder.ResolvedPlacement.of(stateForAutoBuild(target));
                }

                @Override
                public void onSessionChanged() {
                    scheduledScanTick = NO_SCAN;
                    setChanged();
                }

                @Override
                public void onPlayerUnavailable() {
                    scanNow();
                }

                @Override
                public void onFinished(ServerPlayer player, int placedBlocks) {
                    finishAutoBuild(player, placedBlocks);
                }

                @Override
                public void onBlocked(ServerPlayer player, BlockPos pos) {
                    scanNow();
                    com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                            "ae2lt.tianshu.build_place_failed",
                            MultiblockAutoBuildSupport.describePosition(pos)).withStyle(ChatFormatting.RED), false);
                }

                @Override
                public void onMissingItem(ServerPlayer player, Component missingName) {
                    scanNow();
                    com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                            "ae2lt.tianshu.build_interrupted_missing",
                            missingName).withStyle(ChatFormatting.RED), false);
                }
            };
    private final com.moakiee.ae2lt.crafting.big.BigCraftingService bigCrafting = new com.moakiee.ae2lt.crafting.big.BigCraftingService(this);
    public com.moakiee.ae2lt.crafting.big.BigCraftingService bigCrafting() { return bigCrafting; }
    private boolean runtimeStateDirty;
    private long pendingStorage = -1L;
    private int pendingParallel = -1;
    private long pendingMaxCopiesPerTick = -1L;
    private boolean pendingUnboundedBatch;
    private Set<AEItemKey> publishedClosedLoopPatternDefinitions = Set.of();
    private final CraftingProviderChangeTracker closedLoopDependencyChanges =
            new CraftingProviderChangeTracker();
    private AutoLoopSettings autoLoopSettings = AutoLoopSettings.DEFAULT;
    private final DefaultCraftingAlgorithmProviderState algorithmProvider =
            new DefaultCraftingAlgorithmProviderState(
                    ThunderboltV2PlanningEngine.ID, BigCraftingPlanningPolicy.selectablePrivateEngines(),
                    0, this::algorithmProviderChanged);

    public TianshuSupercomputerControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TIANSHU_SUPERCOMPUTER_CONTROLLER.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  TianshuSupercomputerControllerBlockEntity controller) {
        if (!controller.persistentStateOwner) {
            if (controller.formed) controller.deform();
            controller.syncWorkingState();
            return;
        }
        if ((controller.formed || controller.waitingForChunks)
                && level.getGameTime() >= controller.nextChunkCheckTick) {
            controller.nextChunkCheckTick = level.getGameTime() + CHUNK_RECHECK_INTERVAL_TICKS;
            controller.checkChunkAvailability();
        }
        if (controller.isAutoBuilding()) {
            controller.tickAutoBuild();
        } else if (controller.scheduledScanTick != NO_SCAN && level.getGameTime() >= controller.scheduledScanTick) {
            controller.scheduledScanTick = NO_SCAN;
            controller.scanNow();
        }
        if (controller.isFormed() && controller.portPos != null
                && level.getBlockEntity(controller.portPos)
                        instanceof TianshuSupercomputerPortBlockEntity port) {
            controller.applyPendingProfile();
            controller.maintenance.tick();
            controller.refreshClosedLoopProviderForDependencyChanges(port);
        }
        controller.bigCrafting.tick();
        controller.syncWorkingState();
    }

    public boolean isFormed() {
        return formed && structureAvailable;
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

    public String issueText() {
        return lastIssues.isEmpty() ? profileText() : lastIssues.stream()
                .map(Object::toString).collect(Collectors.joining(", "));
    }

    private String profileText() {
        if (coreProfile.mainCore() == null) return "0";
        String storage = coreProfile.storageBytes() == Long.MAX_VALUE
                ? "∞" : Long.toString(coreProfile.storageBytes());
        return coreProfile.mainCore() + ", " + storage + " bytes, "
                + coreProfile.parallelism() + " parallel";
    }

    public CpuInternalCoreProfile getCoreProfile() {
        return coreProfile;
    }

    public TianshuFunctionProfile getFunctionProfile() {
        return functionProfile;
    }

    public UUID getMachineId() {
        return machineId;
    }

    @Override
    public UUID getTianshuId() {
        return machineId;
    }

    public boolean isPersistentStateOwner() {
        return persistentStateOwner;
    }

    public boolean isFastPlanningEnabled() {
        return fastPlanningEnabled;
    }

    public void toggleFastPlanning() {
        fastPlanningEnabled = !fastPlanningEnabled;
        cpuPool.setFastPlanningEnabled(fastPlanningEnabled);
        setChanged();
    }

    public boolean isAdaptiveBatchNormalProvidersEnabled() {
        return adaptiveBatchNormalProviders;
    }

    public void setAdaptiveBatchNormalProvidersEnabled(boolean enabled) {
        if (adaptiveBatchNormalProviders != enabled) {
            adaptiveBatchNormalProviders = enabled;
            cpuPool.setNormalProviderAdaptiveBatchEnabled(enabled);
            setChanged();
        }
    }

    public void toggleAdaptiveBatchNormalProviders() {
        setAdaptiveBatchNormalProvidersEnabled(!adaptiveBatchNormalProviders);
    }

    public AutoLoopSettings autoLoopSettings() {
        return autoLoopSettings;
    }

    public void setAutoLoopSettings(AutoLoopSettings settings) {
        if (!autoLoopSettings.equals(settings)) {
            autoLoopSettings = settings;
            setChanged();
        }
    }

    public boolean allowsAutoLoop() {
        return autoLoopSettings.enabled()
                && ThunderboltV2PlanningEngine.ID.equals(algorithmProvider.getSelectedAlgorithm());
    }

    public ConfigurableCraftingAlgorithmProvider getCraftingAlgorithmProvider() {
        return algorithmProvider;
    }

    public int getCraftingAlgorithmPriority() {
        return algorithmProvider.getPriority();
    }

    @Override
    public int getPriority() {
        return cpuPriority;
    }

    @Override
    public void setPriority(int priority) {
        if (cpuPriority != priority) {
            cpuPriority = priority;
            setChanged();
        }
    }

    @Override
    public int getCpuPriority() {
        return cpuPriority;
    }

    @Override
    public void returnToMainMenu(Player player, ISubMenu subMenu) {
        MenuOpener.returnTo(
                TianshuSupercomputerControllerMenu.TYPE, player, subMenu.getLocator());
    }

    @Override
    public ItemStack getMainMenuIcon() {
        return new ItemStack(ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get());
    }

    private void algorithmProviderChanged() {
        setChanged();
    }

    public void initializeIdentityFromItem(ItemStack stack) {
        var itemId = ControllerMachineIdentity.read(stack);
        identityInitialized = true;
        if (itemId != null) changeMachineId(itemId);
        claimPersistentState();
        setChanged();
    }

    public int getPrimaryIssueOrdinal() {
        if (lastIssues.isEmpty()) return -1;
        return lastIssues.getFirst().ordinal();
    }

    public int memberCount() {
        return memberCount;
    }

    public void scheduleStructureCheck() {
        if (level != null && !level.isClientSide()) {
            long targetTick = level.getGameTime() + 1L;
            if (scheduledScanTick == NO_SCAN || targetTick < scheduledScanTick) {
                scheduledScanTick = targetTick;
            }
        }
    }

    public void scanNow() {
        if (level == null || level.isClientSide()) return;
        if (!persistentStateOwner) {
            deform();
            return;
        }
        Direction orientation = getBlockState().getValue(TianshuSupercomputerControllerBlock.FACING);
        TianshuMultiblockScanAttempt attempt = TianshuMultiblockScanner.scan(level, worldPosition, orientation);
        lastIssues = attempt.issues();
        if (attempt.chunksUnavailable()) {
            suspendForUnloadedChunks();
        } else if (attempt.formed()) {
            form(attempt.result());
        } else {
            deform();
        }
    }

    public void diagnose(ServerPlayer player) {
        if (level == null || level.isClientSide()) {
            return;
        }
        scanNow();
        if (lastIssues.contains(TianshuMultiblockScanIssue.CHUNKS_UNLOADED)) {
            PacketDistributor.sendToPlayer(player, new MultiblockIssueHighlightPacket(List.of()));
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.tianshu.issue.chunks_unloaded")
                    .withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        if (isFormed()) {
            PacketDistributor.sendToPlayer(player, new MultiblockIssueHighlightPacket(List.of()));
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.multiblock.scan.ok")
                    .withStyle(ChatFormatting.GREEN), true);
            return;
        }
        var orientation = getBlockState().getValue(TianshuSupercomputerControllerBlock.FACING);
        var highlights = new java.util.ArrayList<MultiblockIssueHighlightPacket.Entry>();
        var positions = new java.util.ArrayList<BlockPos>();
        outer:
        for (int y = 0; y < TianshuMultiblockTemplate.SIZE; y++) {
            for (int x = 0; x < TianshuMultiblockTemplate.SIZE; x++) {
                for (int z = 0; z < TianshuMultiblockTemplate.SIZE; z++) {
                    var local = new BlockPos(x, y, z);
                    var role = TianshuMultiblockTemplate.roleAt(local);
                    if (role == com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockRole.IGNORED) {
                        continue;
                    }
                    var worldPos = TianshuMultiblockScanner.worldPos(worldPosition, local, orientation);
                    if (!level.isLoaded(worldPos)) {
                        continue;
                    }
                    var component = TianshuMultiblockScanner.componentAt(level, worldPos);
                    boolean valid = switch (role) {
                        case CONTROLLER -> component == TianshuMultiblockComponent.CONTROLLER;
                        case CASING -> component == TianshuMultiblockComponent.CASING;
                        case COOLING -> component.fillsCoolingPosition();
                        case GLASS -> component == TianshuMultiblockComponent.GLASS;
                        case PORT_CANDIDATE -> component == TianshuMultiblockComponent.PORT
                                || component.fillsCoolingPosition();
                        case CORE_RESERVED -> local.equals(new BlockPos(3, 3, 3))
                                ? (component == TianshuMultiblockComponent.MAIN_BASELINE
                                        || component == TianshuMultiblockComponent.MAIN_QUANTUM
                                        || component == TianshuMultiblockComponent.MAIN_OVERLOAD
                                        || component == TianshuMultiblockComponent.MAIN_MULTIDIMENSIONAL)
                                : (component == TianshuMultiblockComponent.BLANK_UNIT
                                        || component == TianshuMultiblockComponent.STORAGE_UNIT
                                        || component == TianshuMultiblockComponent.PARALLEL_UNIT
                                        || component == TianshuMultiblockComponent.AMPLIFIER_UNIT);
                        case IGNORED -> true;
                    };
                    if (!valid) {
                        highlights.add(new MultiblockIssueHighlightPacket.Entry(
                                worldPos, component == TianshuMultiblockComponent.AIR));
                        positions.add(worldPos);
                        if (highlights.size() >= MultiblockIssueHighlightPacket.MAX_ENTRIES) {
                            break outer;
                        }
                    }
                }
            }
        }
        if (highlights.isEmpty() && lastIssues.contains(TianshuMultiblockScanIssue.MISSING_PORT)) {
            var defaultPort = TianshuMultiblockScanner.worldPos(
                    worldPosition, TianshuMultiblockTemplate.UPPER_PORT, orientation);
            highlights.add(new MultiblockIssueHighlightPacket.Entry(defaultPort, true));
            positions.add(defaultPort);
        }
        PacketDistributor.sendToPlayer(player, new MultiblockIssueHighlightPacket(highlights));
        var primary = lastIssues.isEmpty()
                ? Component.translatable("ae2lt.tianshu.issue.unknown")
                : Component.translatable("ae2lt.tianshu.issue."
                        + lastIssues.getFirst().name().toLowerCase(java.util.Locale.ROOT));
        if (positions.isEmpty()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.multiblock.scan.failed", primary)
                    .withStyle(ChatFormatting.RED), false);
        } else {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.multiblock.scan.failed_at",
                            primary, MultiblockAutoBuildSupport.describePositions(positions))
                    .withStyle(ChatFormatting.RED), false);
        }
    }

    public void autoBuild(ServerPlayer player) {
        if (level == null || level.isClientSide()) return;
        if (isAutoBuilding()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                    "ae2lt.tianshu.build_in_progress").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        if (!ensureStructureChunksLoaded()) {
            return;
        }

        var plan = createAutoBuildPlan();
        if (!plan.blocked().isEmpty()) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                    "ae2lt.tianshu.build_blocked",
                    plan.blocked().size(),
                    describeBlockedPositions(plan.blocked())).withStyle(ChatFormatting.RED), false);
            return;
        }

        var requirements = autoBuildRequirements(plan);
        if (!player.getAbilities().instabuild) {
            var missing = MultiblockAutoBuildSupport.findMissingRequirements(player, requirements);
            if (!missing.isEmpty()) {
                com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                        "ae2lt.tianshu.build_missing",
                        MultiblockAutoBuildSupport.describeMissing(missing)).withStyle(ChatFormatting.RED), false);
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

        autoBuilder.start(level, player,
                getBlockState().getValue(TianshuSupercomputerControllerBlock.FACING),
                steps, autoBuildHost);
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(
                "ae2lt.tianshu.build_started",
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

    private boolean matchesAutoBuildTarget(
            TianshuMultiblockComponent component,
            TianshuAutoBuildPlan.Target target) {
        return switch (target) {
            case CASING -> component == TianshuMultiblockComponent.CASING;
            case COOLING -> component.fillsCoolingPosition();
            case GLASS -> component == TianshuMultiblockComponent.GLASS;
            case PORT -> component == TianshuMultiblockComponent.PORT;
        };
    }

    private void finishAutoBuild(ServerPlayer player, int placedBlocks) {
        scanNow();
        if (lastIssues.contains(TianshuMultiblockScanIssue.CHUNKS_UNLOADED)) {
            return;
        }
        Component message;
        if (isFormed()) {
            message = placedBlocks == 0
                    ? Component.translatable("ae2lt.tianshu.build_already_complete")
                    : Component.translatable("ae2lt.tianshu.build_complete", placedBlocks);
        } else {
            message = placedBlocks == 0
                    ? Component.translatable("ae2lt.tianshu.build_nothing_to_place")
                    : Component.translatable("ae2lt.tianshu.build_shell_complete", placedBlocks);
        }
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, message.copy().withStyle(ChatFormatting.GREEN), true);
    }

    private TianshuAutoBuildPlan createAutoBuildPlan() {
        Direction facing = getBlockState().getValue(TianshuSupercomputerControllerBlock.FACING);
        return TianshuAutoBuildPlan.create(local -> TianshuMultiblockScanner.componentAt(
                level, TianshuMultiblockScanner.worldPos(worldPosition, local, facing)));
    }

    private Map<Item, Integer> autoBuildRequirements(TianshuAutoBuildPlan plan) {
        var result = new java.util.LinkedHashMap<Item, Integer>();
        for (var placement : plan.placements()) {
            Item item = stateForAutoBuild(placement.target()).getBlock().asItem();
            if (item != net.minecraft.world.item.Items.AIR) result.merge(item, 1, Integer::sum);
        }
        return result;
    }

    private BlockState stateForAutoBuild(TianshuAutoBuildPlan.Target target) {
        return switch (target) {
            case CASING -> ModBlocks.TIANSHU_SUPERCOMPUTER_CASING.get().defaultBlockState();
            case COOLING -> ModBlocks.PHASE_CHANGE_COOLING_UNIT.get().defaultBlockState();
            case GLASS -> ModBlocks.TIANSHU_SUPERCOMPUTER_GLASS.get().defaultBlockState();
            case PORT -> ModBlocks.TIANSHU_SUPERCOMPUTER_PORT.get().defaultBlockState();
        };
    }

    private Component describeBlockedPositions(List<BlockPos> localPositions) {
        Direction facing = getBlockState().getValue(TianshuSupercomputerControllerBlock.FACING);
        var worldPositions = localPositions.stream()
                .map(local -> TianshuMultiblockScanner.worldPos(worldPosition, local, facing))
                .toList();
        return MultiblockAutoBuildSupport.describePositions(worldPositions);
    }

    private void form(TianshuMultiblockScanResult result) {
        if (!identityInitialized
                && level.getBlockEntity(result.portPos()) instanceof TianshuSupercomputerPortBlockEntity port
                && port.getLegacyTianshuId() != null) {
            identityInitialized = true;
            changeMachineId(port.getLegacyTianshuId());
        }
        if (!persistentStateOwner) {
            deform();
            return;
        }
        structureAvailable = true;
        waitingForChunks = false;
        nextChunkCheckTick = level.getGameTime() + CHUNK_RECHECK_INTERVAL_TICKS;
        if (formed && result.portPos().equals(portPos) && result.minPos().equals(minPos)
                && result.maxPos().equals(maxPos) && result.coreProfile().equals(coreProfile)
                && result.functionProfile().equals(functionProfile)
                && result.patternStoragePositions().equals(patternStoragePositions)
                && result.seedStoragePositions().equals(seedStoragePositions)) {
            for (BlockPos pos : result.members()) setMemberFormed(pos, true);
            bindFunctionalMembers(result);
            syncControllerState();
            return;
        }
        persistRuntimeStateIfChanged();
        clearStructureBindings();
        formed = true;
        portPos = result.portPos();
        minPos = result.minPos();
        maxPos = result.maxPos();
        memberCount = result.members().size();
        coreProfile = result.coreProfile();
        functionProfile = result.functionProfile();
        patternStoragePositions = result.patternStoragePositions();
        seedStoragePositions = result.seedStoragePositions();
        for (BlockPos pos : result.members()) setMemberFormed(pos, true);
        bindFunctionalMembers(result);
        syncControllerState();
    }

    private void bindFunctionalMembers(TianshuMultiblockScanResult result) {
        if (level.getBlockEntity(result.portPos()) instanceof TianshuSupercomputerPortBlockEntity port) {
            closedLoopDependencyChanges.reset();
            prepareRuntime(port);
            for (var patternStoragePos : result.patternStoragePositions()) {
                if (level.getBlockEntity(patternStoragePos) instanceof TianshuPatternStorageBlockEntity storage) {
                    storage.bindToPort(portPos);
                }
            }
            for (var seedStoragePos : result.seedStoragePositions()) {
                if (level.getBlockEntity(seedStoragePos) instanceof TianshuSeedStorageBlockEntity drive) {
                    drive.bindToPort(portPos);
                }
            }
            loadPatternsFromWarehouses(port);
            maintenance.functionCapacityChanged();
            cpuPool.resolvePendingLoad();
            // Publishing the port mounts its crafting provider synchronously. Finish restoring
            // every controller-owned service before AE2 calls getAvailablePatterns during mount.
            port.bindToController(worldPosition, machineId, cpuPool, coreProfile.mainCore());
            // The port is now authoritative and its AE node is ready to act as the sole
            // channel-consuming link. Rebind each physical warehouse as an independent,
            // channel-free PatternContainer leaf.
            for (var patternStoragePos : result.patternStoragePositions()) {
                if (level.getBlockEntity(patternStoragePos) instanceof TianshuPatternStorageBlockEntity storage) {
                    storage.bindToPort(portPos);
                }
            }
        }
    }

    private void deform() {
        persistRuntimeStateIfChanged();
        clearStructureBindings();
        formed = false;
        structureAvailable = false;
        waitingForChunks = false;
        nextChunkCheckTick = 0L;
        portPos = null;
        minPos = null;
        maxPos = null;
        memberCount = 0;
        coreProfile = CpuInternalCoreProfile.empty();
        functionProfile = TianshuFunctionProfile.empty();
        patternStoragePositions = List.of();
        seedStoragePositions = List.of();
        syncControllerState();
    }

    public void clearStructureBindings() {
        if (level == null || minPos == null || maxPos == null) return;
        for (BlockPos mutable : BlockPos.betweenClosed(minPos, maxPos)) {
            BlockPos pos = mutable.immutable();
            if (!level.isLoaded(pos)) {
                continue;
            }
            setMemberFormed(pos, false);
            if (level.getBlockEntity(pos) instanceof TianshuSupercomputerPortBlockEntity port
                    && worldPosition.equals(port.getControllerPos())) {
                port.bindToController(null);
            } else if (level.getBlockEntity(pos) instanceof TianshuPatternStorageBlockEntity storage) {
                storage.bindToPort(null);
            } else if (level.getBlockEntity(pos) instanceof TianshuSeedStorageBlockEntity drive) {
                drive.bindToPort(null);
            }
        }
    }

    private void setMemberFormed(BlockPos pos, boolean value) {
        if (level == null || !level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(TianshuSupercomputerStructureBlock.FORMED)
                && state.getValue(TianshuSupercomputerStructureBlock.FORMED) != value) {
            level.setBlock(pos, state.setValue(TianshuSupercomputerStructureBlock.FORMED, value), Block.UPDATE_CLIENTS);
        } else if (state.hasProperty(TianshuSupercomputerPortBlock.FORMED)
                && state.getValue(TianshuSupercomputerPortBlock.FORMED) != value) {
            level.setBlock(pos, state.setValue(TianshuSupercomputerPortBlock.FORMED, value), Block.UPDATE_CLIENTS);
        }
    }

    private void syncControllerState() {
        BlockState state = getBlockState();
        boolean activeFormed = isFormed();
        boolean activeWorking = activeFormed && hasActiveCpuTasks();
        if (state.getValue(TianshuSupercomputerControllerBlock.FORMED) != activeFormed
                || state.getValue(TianshuSupercomputerControllerBlock.WORKING) != activeWorking) {
            level.setBlock(
                    worldPosition,
                    state.setValue(TianshuSupercomputerControllerBlock.FORMED, activeFormed)
                            .setValue(TianshuSupercomputerControllerBlock.WORKING, activeWorking),
                    Block.UPDATE_CLIENTS);
        }
        setChanged();
    }

    private void syncWorkingState() {
        BlockState state = getBlockState();
        boolean activeWorking = isFormed() && hasActiveCpuTasks();
        if (state.getValue(TianshuSupercomputerControllerBlock.WORKING) != activeWorking) {
            level.setBlock(
                    worldPosition,
                    state.setValue(TianshuSupercomputerControllerBlock.WORKING, activeWorking),
                    Block.UPDATE_CLIENTS);
        }
    }

    private boolean hasActiveCpuTasks() {
        return bigCrafting.busy() || !cpuPool.getActiveCpus().isEmpty();
    }

    private void prepareRuntime(TianshuSupercomputerPortBlockEntity port) {
        if (!machineId.equals(loadedRuntimeId)) {
            maintenance.shutdownCalculations();
            clearTransientRuntime();
            reconfigureCpuPool(coreProfile);
            loadRuntimeState(port);
        } else if (cpuPool.getTotalStorage() != coreProfile.storageBytes()
                || cpuPool.getCoProcessors() != coreProfile.coProcessors()
                || cpuPool.getMaxCopiesPerTick() != coreProfile.maxCopiesPerTick()
                || cpuPool.hasUnboundedBatch() != coreProfile.unboundedBatch()) {
            pendingStorage = coreProfile.storageBytes();
            pendingParallel = coreProfile.coProcessors();
            pendingMaxCopiesPerTick = coreProfile.maxCopiesPerTick();
            pendingUnboundedBatch = coreProfile.unboundedBatch();
            applyPendingProfile();
        }
        cpuPool.setFastPlanningEnabled(fastPlanningEnabled);
        cpuPool.setNormalProviderAdaptiveBatchEnabled(adaptiveBatchNormalProviders);
    }

    private void applyPendingProfile() {
        if (pendingStorage >= 0L && !cpuPool.hasPersistentState()) {
            cpuPool.reconfigure(
                    pendingStorage,
                    pendingParallel,
                    pendingMaxCopiesPerTick,
                    pendingUnboundedBatch);
            pendingStorage = -1L;
            pendingParallel = -1;
            pendingMaxCopiesPerTick = -1L;
            pendingUnboundedBatch = false;
        }
        cpuPool.setNormalProviderAdaptiveBatchEnabled(adaptiveBatchNormalProviders);
    }

    private void reconfigureCpuPool(CpuInternalCoreProfile profile) {
        cpuPool.reconfigure(
                profile.storageBytes(),
                profile.coProcessors(),
                profile.maxCopiesPerTick(),
                profile.unboundedBatch());
    }

    public ClosedLoopPatternRepository getClosedLoopPatternRepository() {
        return isFormed() && patternStorages() != null ? closedLoopPatterns : null;
    }

    public TianshuInventoryMaintenanceService getInventoryMaintenance() {
        return maintenance;
    }

    @Override
    public TimeWheelCraftingCpuPool getTimeWheelCraftingCpuPool() {
        return cpuPool;
    }

    @Override
    public boolean isCpuActive() {
        var port = getLinkedPort();
        return persistentStateOwner && formed && port != null
                && port.isLinkActive();
    }

    @Override
    public IGrid getGrid() {
        var port = getLinkedPort();
        return port != null ? port.getGrid() : null;
    }

    @Override
    public IActionSource getActionSource() {
        var port = getPortLinkEndpoint();
        return port != null ? port.getActionSource() : IActionSource.empty();
    }

    @Override
    public IGridNode getActionableNode() {
        var port = getPortLinkEndpoint();
        return port != null ? port.getMainNode().getNode() : null;
    }

    @Override
    public void markCpuDirty() {
        markRuntimeStateDirty();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("ae2lt.tianshu.cpu_name");
    }

    @Override
    public void maintenanceStateChanged() {
        markRuntimeStateDirty();
    }

    public ImmutableSet<ICraftingLink> getRequestedJobs() {
        return maintenance.getRequestedJobs();
    }

    public long insertCraftedItems(
            ICraftingLink link, AEKey what, long amount, Actionable mode) {
        return maintenance.insertCraftedItems(link, what, amount, mode);
    }

    public void jobStateChange(ICraftingLink link) {
        maintenance.jobStateChange(link);
    }

    @Override
    public long extractReusableSeed(AEKey key, long amount, Actionable mode) {
        if (!isFormed() || !functionProfile.supportsClosedLoopSeeds()) return 0L;
        var drives = seedDrives();
        if (drives == null) return 0L;
        long remaining = Math.max(0L, amount);
        long extracted = 0L;
        for (var drive : drives) {
            long moved = drive.extract(key, remaining, mode, getActionSource());
            extracted = saturatingAdd(extracted, moved);
            remaining -= moved;
            if (remaining <= 0) break;
        }
        if (extracted > 0 && mode == Actionable.MODULATE) seedStorageChanged();
        return extracted;
    }

    @Override
    public KeyCounter extractReusableSeedVariants(
            AEKey planned,
            long amount,
            Predicate<AEKey> acceptsVariant,
            Actionable mode) {
        var result = new KeyCounter();
        if (!isFormed() || !functionProfile.supportsClosedLoopSeeds()
                || planned == null || amount <= 0 || acceptsVariant == null) {
            return result;
        }
        var available = reusableSeedSnapshot();
        var candidates = new java.util.ArrayList<AEKey>();
        if (available.get(planned) > 0 && acceptsVariant.test(planned)) candidates.add(planned);
        for (var entry : available) {
            if (!entry.getKey().equals(planned)
                    && entry.getLongValue() > 0
                    && acceptsVariant.test(entry.getKey())) {
                candidates.add(entry.getKey());
            }
        }
        candidates.sort(java.util.Comparator
                .comparing((AEKey key) -> key.getId().toString())
                .thenComparing(Object::toString));
        if (candidates.remove(planned)) candidates.addFirst(planned);

        long remaining = amount;
        for (var actual : candidates) {
            long extracted = extractReusableSeed(actual, remaining, mode);
            if (extracted > 0) {
                result.add(actual, extracted);
                remaining -= extracted;
            }
            if (remaining <= 0) break;
        }
        return result;
    }

    @Override
    public long insertReusableSeed(AEKey key, long amount, Actionable mode) {
        if (!isFormed() || !functionProfile.supportsClosedLoopSeeds()) return 0L;
        var drives = seedDrives();
        if (drives == null) return 0L;
        long remaining = Math.max(0L, amount);
        long inserted = 0L;
        for (var drive : drives) {
            long moved = drive.insert(key, remaining, mode, getActionSource());
            inserted = saturatingAdd(inserted, moved);
            remaining -= moved;
            if (remaining <= 0) break;
        }
        if (inserted > 0 && mode == Actionable.MODULATE) seedStorageChanged();
        return inserted;
    }

    public long reusableSeedAmount(AEKey key) {
        if (!isFormed() || !functionProfile.supportsClosedLoopSeeds()) return 0L;
        var drives = seedDrives();
        if (drives == null) return 0L;
        long amount = 0L;
        for (var drive : drives) {
            amount = saturatingAdd(amount, drive.amount(key, getActionSource()));
        }
        return amount;
    }

    public void seedStorageChanged() {
        var port = getLinkedPort();
        if (port != null) port.refreshCraftingProvider();
    }

    public void closedLoopPatternsChanged() {
        decodedClosedLoopPatterns.clear();
        if (!persistPatternsToWarehouses()) return;
        var port = getLinkedPort();
        if (port != null) port.refreshCraftingProvider();
    }

    /** Rebuilds the controller mirror after one physical warehouse was edited through AE2. */
    public void patternWarehouseChanged() {
        if (!reloadPatternsFromWarehouses()) return;
        var port = getLinkedPort();
        if (port != null) port.refreshCraftingProvider();
    }

    public List<IPatternDetails> getAvailablePatterns() {
        var available = collectAvailablePatterns();
        publishedClosedLoopPatternDefinitions = available.patternDefinitions();
        return available.patterns();
    }

    private AvailableClosedLoopPatterns collectAvailablePatterns() {
        if (!closedLoopPatternsReadyForPublication()) {
            return AvailableClosedLoopPatterns.EMPTY;
        }
        var result = new java.util.ArrayList<IPatternDetails>();
        var patternDefinitions = new java.util.LinkedHashSet<AEItemKey>();
        var availableSeeds = new ClosedLoopPublicationSupport.SeedSnapshotMemoizer(
                this::availableSeedsFor);
        for (var payload : closedLoopPatterns.activePatterns()) {
            var candidate = availableClosedLoopPatternCandidate(payload);
            if (candidate == null) continue;
            var details = createAvailableClosedLoopPatternDetails(candidate, availableSeeds);
            if (details != null) {
                result.add(details);
                patternDefinitions.add(details.getDefinition());
            }
        }
        return new AvailableClosedLoopPatterns(
                List.copyOf(result), Set.copyOf(patternDefinitions));
    }

    private Set<AEItemKey> collectAvailablePatternDefinitionsForDependencyChanges() {
        if (!closedLoopPatternsReadyForPublication()) return Set.of();

        var result = new java.util.LinkedHashSet<AEItemKey>();
        var availableSeeds = new ClosedLoopPublicationSupport.SeedSnapshotMemoizer(
                this::availableSeedsFor);
        for (var payload : closedLoopPatterns.activePatterns()) {
            var candidate = availableClosedLoopPatternCandidate(payload);
            if (candidate == null) continue;
            // Published definitions already passed details construction. Provider churn only
            // requires rechecking their member providers; newly returning definitions still
            // take the full construction path before they can trigger a provider refresh.
            var definition = ClosedLoopPublicationSupport.reusePublishedOrValidate(
                    candidate.definition(), publishedClosedLoopPatternDefinitions, () -> {
                        var details = createAvailableClosedLoopPatternDetails(
                                candidate, availableSeeds);
                        return details != null ? details.getDefinition() : null;
                    });
            if (definition != null) result.add(definition);
        }
        return Set.copyOf(result);
    }

    private boolean closedLoopPatternsReadyForPublication() {
        return isFormed() && level != null && functionProfile.supportsClosedLoopPatterns()
                && functionProfile.closedLoopPatternCapacity() > 0
                && patternStorages() != null
                && (!functionProfile.supportsClosedLoopSeeds() || seedDrives() != null);
    }

    private AvailableClosedLoopPatternCandidate availableClosedLoopPatternCandidate(
            ClosedLoopPatternPayload payload) {
        if (!payload.enabled()) return null;
        var decoded = decodedClosedLoopPatterns.computeIfAbsent(
                payload, candidate -> ClosedLoopPatternDecoder.decodePayload(candidate, level));
        if (!decoded.valid() || !membersAreAvailable(decoded.members())) return null;
        var item = (com.moakiee.ae2lt.item.ClosedLoopPatternItem)
                ModItems.CLOSED_LOOP_PATTERN.get();
        var definition = AEItemKey.of(item.createStack(payload, level.registryAccess()));
        return definition != null
                ? new AvailableClosedLoopPatternCandidate(definition, decoded)
                : null;
    }

    private IPatternDetails createAvailableClosedLoopPatternDetails(
            AvailableClosedLoopPatternCandidate candidate,
            Function<ReusableSeedPattern, Map<AEKey, Long>> availableSeeds) {
        try {
            return candidate.decoded().createDetails(
                    candidate.definition(), level, machineId, availableSeeds);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private void refreshClosedLoopProviderForDependencyChanges(
            TianshuSupercomputerPortBlockEntity port) {
        var grid = getGrid();
        if (grid == null
                || !closedLoopDependencyChanges.shouldRecheck(grid.getCraftingService())) {
            return;
        }

        var availableDefinitions = collectAvailablePatternDefinitionsForDependencyChanges();
        if (!availableDefinitions.equals(publishedClosedLoopPatternDefinitions)) {
            port.refreshCraftingProvider();
        }
    }

    private Map<AEKey, Long> availableSeedsFor(ReusableSeedPattern ignoredPattern) {
        var available = reusableSeedSnapshot();
        var variants = new java.util.LinkedHashMap<AEKey, Long>();
        for (var candidate : available) {
            if (candidate.getLongValue() > 0) {
                variants.put(candidate.getKey(), candidate.getLongValue());
            }
        }
        return Map.copyOf(variants);
    }

    public boolean membersAreAvailable(List<IPatternDetails> members) {
        var grid = getGrid();
        if (grid == null) return false;
        var crafting = (CraftingService) grid.getCraftingService();
        for (var details : members) {
            var providerPattern = com.moakiee.thunderbolt.core.crafting.support.CraftingPatternDelegates
                    .forProviderLookup(details);
            if (!crafting.getProviders(providerPattern).iterator().hasNext()) return false;
        }
        return true;
    }

    private record AvailableClosedLoopPatterns(
            List<IPatternDetails> patterns, Set<AEItemKey> patternDefinitions) {
        private static final AvailableClosedLoopPatterns EMPTY =
                new AvailableClosedLoopPatterns(List.of(), Set.of());
    }

    private record AvailableClosedLoopPatternCandidate(
            AEItemKey definition, ClosedLoopPatternDecoder.DecodedPayload decoded) {
    }

    public void persistRuntimeStateIfChanged() {
        if (!persistentStateOwner || !machineId.equals(loadedRuntimeId)
                || !(level instanceof ServerLevel serverLevel)) return;
        var state = createRuntimeStateSnapshot(serverLevel);
        ControllerMachineStateSavedData.get(serverLevel)
                .setOwnedState(MachineType.TIANSHU, machineId, state);
        runtimeStateDirty = false;
    }

    private CompoundTag createRuntimeStateSnapshot(ServerLevel serverLevel) {
        var state = new CompoundTag();
        var maintenanceTag = new CompoundTag();
        maintenance.writeTo(maintenanceTag, serverLevel.registryAccess());
        state.put(TAG_MAINTENANCE, maintenanceTag);
        state.put("bigCrafting", bigCrafting.save(serverLevel.registryAccess()));
        if (cpuPool.hasPersistentState()) {
            var poolTag = new CompoundTag();
            cpuPool.writeToNBT(poolTag, serverLevel.registryAccess());
            if (!poolTag.isEmpty()) state.put(TAG_CPU_POOL, poolTag);
        }
        return state;
    }

    private void markRuntimeStateDirty() {
        if (runtimeStateDirty) return;
        if (!persistentStateOwner || !machineId.equals(loadedRuntimeId)
                || !(level instanceof ServerLevel serverLevel)) return;
        runtimeStateDirty = true;
        ControllerMachineStateSavedData.get(serverLevel).deferStateSnapshot(
                MachineType.TIANSHU, machineId, this::takeDeferredRuntimeStateSnapshot);
    }

    private void flushRuntimeStateIfDirty() {
        if (runtimeStateDirty) persistRuntimeStateIfChanged();
    }

    private CompoundTag takeDeferredRuntimeStateSnapshot() {
        if (!runtimeStateDirty || !persistentStateOwner || !machineId.equals(loadedRuntimeId)
                || !(level instanceof ServerLevel serverLevel)) return null;
        var state = createRuntimeStateSnapshot(serverLevel);
        runtimeStateDirty = false;
        return state;
    }

    private void discardPendingRuntimeState() {
        if (runtimeStateDirty && level instanceof ServerLevel serverLevel) {
            ControllerMachineStateSavedData.get(serverLevel)
                    .cancelDeferredStateSnapshot(MachineType.TIANSHU, machineId);
        }
        runtimeStateDirty = false;
    }

    /**
     * Called only for an actual block replacement, while the port link is still
     * available. Release what can be returned now, then persist any unfinished
     * closed-loop cancellation under this controller UUID.
     */
    public void prepareForControllerRemoval() {
        if (!persistentStateOwner || !(level instanceof ServerLevel)) return;
        bigCrafting.cancel();
        cpuPool.tryReleaseContents();
        persistRuntimeStateIfChanged();
    }

    private void loadRuntimeState(TianshuSupercomputerPortBlockEntity port) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        var data = ControllerMachineStateSavedData.get(serverLevel);
        boolean stored = data.hasState(MachineType.TIANSHU, machineId);
        var legacy = port.copyLegacyRuntimeState();
        var state = stored ? data.getState(MachineType.TIANSHU, machineId)
                : legacy != null ? legacy : new CompoundTag();
        bigCrafting.load(state.getCompoundOrEmpty("bigCrafting"), serverLevel.registryAccess());
        maintenance.readFrom(state.getCompoundOrEmpty(TAG_MAINTENANCE), serverLevel.registryAccess());
        cpuPool.readFromNBT(state.getCompoundOrEmpty(TAG_CPU_POOL), serverLevel.registryAccess());
        loadedRuntimeId = machineId;
        if (!stored) markRuntimeStateDirty();
        if (legacy != null) port.consumeLegacyRuntimeState();
    }

    private void clearTransientRuntime() {
        discardPendingRuntimeState();
        loadedRuntimeId = null;
        if (level == null) return;
        bigCrafting.load(new CompoundTag(), level.registryAccess());
        maintenance.readFrom(new CompoundTag(), level.registryAccess());
        cpuPool.readFromNBT(new CompoundTag(), level.registryAccess());
        closedLoopPatterns.clear();
        decodedClosedLoopPatterns.clear();
        pendingStorage = -1L;
        pendingParallel = -1;
        pendingMaxCopiesPerTick = -1L;
        pendingUnboundedBatch = false;
    }

    private void suspendRuntime() {
        maintenance.shutdownCalculations();
        clearTransientRuntime();
    }

    private void loadPatternsFromWarehouses(TianshuSupercomputerPortBlockEntity port) {
        if (!reloadPatternsFromWarehouses()) return;
        var legacyState = port.copyLegacyPatternState();
        if (legacyState != null && level != null) {
            var legacy = new ClosedLoopPatternRepository(() -> Integer.MAX_VALUE);
            legacy.readFrom(legacyState, level.registryAccess());
            var item = (com.moakiee.ae2lt.item.ClosedLoopPatternItem)
                    ModItems.CLOSED_LOOP_PATTERN.get();
            for (var payload : legacy.patterns()) {
                var result = closedLoopPatterns.add(payload);
                if (result == ClosedLoopPatternRepository.PutResult.FULL
                        || result == ClosedLoopPatternRepository.PutResult.UNAVAILABLE) {
                    NativeStackDropHelper.popResource(level, port.getBlockPos(),
                            item.createStack(payload, level.registryAccess()));
                }
            }
            if (persistPatternsToWarehouses()) port.consumeLegacyPatternState();
        }
    }

    private boolean reloadPatternsFromWarehouses() {
        var storages = patternStorages();
        if (storages == null) return false;
        var merged = new java.util.ArrayList<
                com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload>();
        for (var storage : storages) merged.addAll(storage.patterns());
        closedLoopPatterns.replaceAll(merged);
        decodedClosedLoopPatterns.clear();
        return true;
    }

    private boolean persistPatternsToWarehouses() {
        var storages = patternStorages();
        if (storages == null) return false;
        var patterns = closedLoopPatterns.patterns();
        int offset = 0;
        for (var storage : storages) {
            int end = Math.min(patterns.size(),
                    offset + TianshuFunctionProfile.PATTERNS_PER_CLOSED_LOOP_STORAGE);
            storage.replacePatterns(offset < end ? patterns.subList(offset, end) : List.of());
            offset = end;
        }
        return true;
    }

    /** Detached snapshot of physical seed storage, excluding seeds loaned to active CPUs. */
    public KeyCounter reusableSeedSnapshot() {
        var result = new KeyCounter();
        var drives = seedDrives();
        if (drives != null) {
            for (var drive : drives) drive.getAvailableStacks(result);
        }
        return result;
    }

    private List<TianshuSeedStorageBlockEntity> seedDrives() {
        if (level == null) return null;
        var result = CompletePhysicalStorageSet.resolve(seedStoragePositions, pos -> {
            if (!level.isLoaded(pos)) return null;
            var blockEntity = level.getBlockEntity(pos);
            return blockEntity instanceof TianshuSeedStorageBlockEntity drive
                    && !drive.isRemoved() && portPos != null && portPos.equals(drive.getPortPos())
                    ? drive : null;
        });
        if (result.isEmpty()) suspendForUnavailablePhysicalStorage();
        return result.orElse(null);
    }

    private List<TianshuPatternStorageBlockEntity> patternStorages() {
        if (level == null) return null;
        var result = CompletePhysicalStorageSet.resolve(patternStoragePositions, pos -> {
            if (!level.isLoaded(pos)) return null;
            var blockEntity = level.getBlockEntity(pos);
            return blockEntity instanceof TianshuPatternStorageBlockEntity storage
                    && !storage.isRemoved() && portPos != null && portPos.equals(storage.getPortPos())
                    ? storage : null;
        });
        if (result.isEmpty()) suspendForUnavailablePhysicalStorage();
        return result.orElse(null);
    }

    private void suspendForUnavailablePhysicalStorage() {
        lastIssues = List.of(TianshuMultiblockScanIssue.CHUNKS_UNLOADED);
        suspendForUnloadedChunks();
        if (level != null) nextChunkCheckTick = level.getGameTime();
    }

    private TianshuSupercomputerPortBlockEntity getLinkedPort() {
        var port = getPortLinkEndpoint();
        return port != null
                && port.isLinkedTo(worldPosition, machineId) ? port : null;
    }

    private TianshuSupercomputerPortBlockEntity getPortLinkEndpoint() {
        if (!formed || portPos == null || level == null || !level.isLoaded(portPos)) return null;
        return level.getBlockEntity(portPos) instanceof TianshuSupercomputerPortBlockEntity port
                ? port : null;
    }

    private static long saturatingAdd(long left, long right) {
        if (right <= 0L) return left;
        return left >= Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right;
    }

    private void checkChunkAvailability() {
        if (level == null || (!formed && !waitingForChunks)) {
            return;
        }
        Direction facing = getBlockState().getValue(TianshuSupercomputerControllerBlock.FACING);
        if (!TianshuMultiblockScanner.areRequiredChunksLoaded(level, worldPosition, facing)) {
            lastIssues = List.of(TianshuMultiblockScanIssue.CHUNKS_UNLOADED);
            suspendForUnloadedChunks();
        } else if (!structureAvailable || waitingForChunks) {
            scheduleStructureCheck();
        }
    }

    private void suspendForUnloadedChunks() {
        boolean changed = !waitingForChunks || structureAvailable;
        waitingForChunks = true;
        structureAvailable = false;
        if (changed && level != null && portPos != null && level.isLoaded(portPos)
                && level.getBlockEntity(portPos) instanceof TianshuSupercomputerPortBlockEntity port) {
            port.suspendFromController(worldPosition);
        }
        if (changed && level != null && !level.isClientSide()) {
            syncControllerState();
        }
    }

    private boolean ensureStructureChunksLoaded() {
        Direction facing = getBlockState().getValue(TianshuSupercomputerControllerBlock.FACING);
        if (TianshuMultiblockScanner.areRequiredChunksLoaded(level, worldPosition, facing)) {
            return true;
        }
        lastIssues = List.of(TianshuMultiblockScanIssue.CHUNKS_UNLOADED);
        suspendForUnloadedChunks();
        return false;
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        HolderLookup.Provider registries = this.level != null ? this.level.registryAccess() : net.minecraft.core.RegistryAccess.EMPTY;
        super.saveAdditional(output);
        // SavedData normally materializes the deferred snapshot before its own write.
        // Keep this fallback for standalone chunk saves and unloads between world saves.
        flushRuntimeStateIfDirty();
        tag.putBoolean(TAG_FORMED, formed);
        if (portPos != null) tag.putLong(TAG_PORT_POS, portPos.asLong());
        if (minPos != null) tag.putLong(TAG_MIN_POS, minPos.asLong());
        if (maxPos != null) tag.putLong(TAG_MAX_POS, maxPos.asLong());
        tag.putInt(TAG_MEMBER_COUNT, memberCount);
        tag.putBoolean(TAG_FAST_PLANNING, fastPlanningEnabled);
        tag.putBoolean(TAG_ADAPTIVE_BATCH_NORMAL_PROVIDERS, adaptiveBatchNormalProviders);
        tag.putInt(TAG_CPU_PRIORITY, cpuPriority);
        var algorithmProviderTag = new CompoundTag();
        algorithmProvider.writeToNBT(algorithmProviderTag);
        autoLoopSettings.save(algorithmProviderTag);
        tag.put(TAG_ALGORITHM_PROVIDER, algorithmProviderTag);
        if (coreProfile.mainCore() != null) {
            tag.putString(TAG_MAIN_CORE, coreProfile.mainCore().name());
            tag.putInt(TAG_STORAGE_UNITS, coreProfile.storageUnitCount());
            tag.putInt(TAG_PARALLEL_UNITS, coreProfile.parallelUnitCount());
            tag.putInt(TAG_AMPLIFIER_UNITS, coreProfile.amplifierUnitCount());
        }
        tag.putInt(TAG_CLOSED_LOOP_STORAGES, functionProfile.closedLoopPatternStorageCount());
        tag.putInt(TAG_SEED_STORAGES, functionProfile.closedLoopSeedStorageCount());
        com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(tag, TAG_MACHINE_ID, machineId);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        HolderLookup.Provider registries = input.lookup();
        super.loadAdditional(input);
        formed = tag.getBooleanOr(TAG_FORMED, false);
        structureAvailable = false;
        waitingForChunks = false;
        nextChunkCheckTick = 0L;
        portPos = com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_PORT_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLongOr(TAG_PORT_POS, 0L)) : null;
        minPos = com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_MIN_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLongOr(TAG_MIN_POS, 0L)) : null;
        maxPos = com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_MAX_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLongOr(TAG_MAX_POS, 0L)) : null;
        memberCount = tag.getIntOr(TAG_MEMBER_COUNT, 0);
        fastPlanningEnabled = !com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_FAST_PLANNING, Tag.TAG_BYTE)
                || tag.getBooleanOr(TAG_FAST_PLANNING, false);
        adaptiveBatchNormalProviders = tag.getBooleanOr(TAG_ADAPTIVE_BATCH_NORMAL_PROVIDERS, false);
        cpuPriority = tag.getIntOr(TAG_CPU_PRIORITY, 0);
        cpuPool.setFastPlanningEnabled(fastPlanningEnabled);
        cpuPool.setNormalProviderAdaptiveBatchEnabled(adaptiveBatchNormalProviders);
        autoLoopSettings = AutoLoopSettings.load(tag.getCompoundOrEmpty(TAG_ALGORITHM_PROVIDER));
        if (com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_ALGORITHM_PROVIDER, Tag.TAG_COMPOUND)) {
            algorithmProvider.readFromNBT(tag.getCompoundOrEmpty(TAG_ALGORITHM_PROVIDER));
        }
        if (com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_MAIN_CORE, Tag.TAG_STRING)) {
            try {
                var tier = CpuMainCoreTier.valueOf(tag.getStringOr(TAG_MAIN_CORE, ""));
                coreProfile = com.moakiee.ae2lt.logic.tianshu.CpuInternalCoreCalculator.calculate(
                        tier,
                        tag.getIntOr(TAG_STORAGE_UNITS, 0),
                        tag.getIntOr(TAG_PARALLEL_UNITS, 0),
                        tag.getIntOr(TAG_AMPLIFIER_UNITS, 0));
            } catch (IllegalArgumentException ignored) {
                coreProfile = CpuInternalCoreProfile.empty();
            }
        }
        functionProfile = new TianshuFunctionProfile(
                Math.max(0, tag.getIntOr(TAG_CLOSED_LOOP_STORAGES, 0)),
                Math.max(0, tag.getIntOr(TAG_SEED_STORAGES, 0)));
        identityInitialized = com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.has(tag, TAG_MACHINE_ID);
        if (identityInitialized) machineId = com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.get(tag, TAG_MACHINE_ID);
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
        persistRuntimeStateIfChanged();
        suspendRuntime();
        releasePersistentState();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        persistRuntimeStateIfChanged();
        suspendRuntime();
        releasePersistentState();
        super.setRemoved();
    }

    private void changeMachineId(UUID newId) {
        if (newId == null || newId.equals(machineId)) return;
        persistRuntimeStateIfChanged();
        suspendRuntime();
        releasePersistentState();
        machineId = newId;
        claimPersistentState();
    }

    private void claimPersistentState() {
        if (level instanceof ServerLevel serverLevel) {
            persistentStateOwner = ControllerMachineStateSavedData.get(serverLevel)
                    .claim(MachineType.TIANSHU, machineId, serverLevel, worldPosition);
        }
    }

    private void releasePersistentState() {
        if (persistentStateOwner && level instanceof ServerLevel serverLevel) {
            ControllerMachineStateSavedData.get(serverLevel)
                    .release(MachineType.TIANSHU, machineId, serverLevel, worldPosition);
        }
        persistentStateOwner = false;
    }
    @Override
    public void preRemoveSideEffects(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState oldState) {
        prepareForControllerRemoval();
        clearStructureBindings();
        super.preRemoveSideEffects(pos, oldState);
    }

}
