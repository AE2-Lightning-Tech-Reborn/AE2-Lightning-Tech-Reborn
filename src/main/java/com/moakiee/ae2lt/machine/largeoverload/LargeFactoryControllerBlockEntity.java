package com.moakiee.ae2lt.machine.largeoverload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.moakiee.ae2lt.blockentity.FirmamentConversionCoreBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Coordinates only this fixed factory; all physical job resources belong to individual hatches. */
public final class LargeFactoryControllerBlockEntity extends BlockEntity {
    private static final int WORKING_VISUAL_TICKS = 40;
    static final int PASSIVE_VISITS_PER_HATCH = 4;
    private final LargeFactoryBuilder builder = new LargeFactoryBuilder();
    private int[] missing = new int[2];
    private long passiveWorkTick = Long.MIN_VALUE;
    private int passiveVisits;
    private UUID machineId = UUID.randomUUID();
    private LargeFactoryStructureOwnership.Binding binding;
    private LargeFactoryStructure.ScanResult lastScan;
    private LargeFactoryComponent core;
    private LargeFactoryRecipeAccess access;
    private LargeFactoryOperationBudget budget;
    private List<LargeFactoryHatchBlockEntity> hatches = List.of();
    private List<LargeFactoryHatchBlockEntity> passiveHatches = List.of();
    private boolean scanRequested = true;
    private LargeFactoryStructure.Cursor scanCursor;
    private long nextScan;
    private boolean energyReleased;
    private LargeFactoryLedger ledger;
    private LargeFactoryLedger.Account cachedEnergyAccount;
    private boolean allowNetworkEnergy = true;
    private long lastOperationTick = Long.MIN_VALUE;
    private long lastDiagnoseTick = Long.MIN_VALUE;
    private long workingVisualUntil = Long.MIN_VALUE;
    private boolean executing;
    private int passiveCursor;
    private long nextPassiveWake;
    private boolean passiveScanPending;
    private boolean completionWake;
    private long capabilityVersion;
    private String status = "unformed";

    private boolean chunkUnloading;

    public LargeFactoryControllerBlockEntity(BlockPos pos, BlockState state) {
        super(LargeFactoryRegistration.CONTROLLER.get(), pos, state);
    }
    @Override public void onLoad() {
        super.onLoad();
        chunkUnloading = false;
        if (level != null && !level.isClientSide()) { LargeFactoryWorld.get(level).add(this);
            LargeFactoryWorkBudget.register((net.minecraft.server.level.ServerLevel) level, machineId); }
        scanRequested = true;
    }
    @Override public void onChunkUnloaded() {
        chunkUnloading = true;
        if (level != null && !level.isClientSide()) {
            var unloading = new net.minecraft.world.level.ChunkPos(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
            LargeFactoryWorld.removeIfPresent(level, this, unloading);
            LargeFactoryWorkBudget.unregister((net.minecraft.server.level.ServerLevel) level, machineId);
        }
        super.onChunkUnloaded();
    }
    @Override public void setRemoved() {
        if (level != null && !level.isClientSide()) {
            var unloading = chunkUnloading ? new net.minecraft.world.level.ChunkPos(worldPosition.getX() >> 4, worldPosition.getZ() >> 4) : null;
            LargeFactoryWorld.removeIfPresent(level, this, unloading);
            LargeFactoryWorkBudget.unregister((net.minecraft.server.level.ServerLevel) level, machineId);
        }
        super.setRemoved();
    }
    public UUID machineId() { return machineId; }
    @Override public void setBlockState(BlockState state) {
        var previous = getBlockState();
        super.setBlockState(state);
        if (level != null && !level.isClientSide() && previous.getValue(LargeFactoryControllerBlock.FACING) != state.getValue(LargeFactoryControllerBlock.FACING)) {
            builder.clear();
            LargeFactoryWorld.removeIfPresent(level, this);
            LargeFactoryWorld.get(level).add(this);
            requestScan();
        }
    }
    public Direction facing() { return getBlockState().getValue(LargeFactoryControllerBlock.FACING); }
    public boolean formed() { return binding != null && binding.isCurrent(); }
    public boolean owns(BlockPos position, UUID machine) {
        return machineId.equals(machine) && binding != null && binding.owns(position);
    }
    LargeFactoryStructureOwnership.Binding membership(BlockPos position, UUID machine) {
        return owns(position, machine) ? binding : null;
    }
    boolean owns(LargeFactoryStructureOwnership.Binding membership) {
        // Membership was checked when the hatch bound. Every member is revoked together;
        // an old token must not inherit a replacement formation on this controller.
        return membership != null && binding == membership && membership.isCurrent();
    }
    public boolean contains(BlockPos position) {
        var a = LargeFactoryStructure.worldPosition(worldPosition, BlockPos.ZERO, facing());
        var b = LargeFactoryStructure.worldPosition(worldPosition, LargeFactoryStructure.MAX_CORNER, facing());
        return position.getX() >= Math.min(a.getX(), b.getX()) && position.getX() <= Math.max(a.getX(), b.getX())
                && position.getY() >= Math.min(a.getY(), b.getY()) && position.getY() <= Math.max(a.getY(), b.getY())
                && position.getZ() >= Math.min(a.getZ(), b.getZ()) && position.getZ() <= Math.max(a.getZ(), b.getZ());
    }
    public void requestScan() { scanRequested = true; scanCursor = null; }
    public void diagnose(net.minecraft.server.level.ServerPlayer player) {
        if (level == null || level.isClientSide()) return;
        long tick = level.getGameTime();
        if (tick == lastDiagnoseTick) return;
        lastDiagnoseTick = tick;
        if (!formed() && !executing && !builder.active()) {
            requestScan();
            scan(0);
        }
        if (formed()) {
            var coreText = net.minecraft.network.chat.Component.translatable(
                    "ae2lt.large_factory.core." + core.name().toLowerCase(java.util.Locale.ROOT));
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                    "ae2lt.large_factory.diag.formed", coreText).withStyle(net.minecraft.ChatFormatting.GREEN));
            return;
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                "ae2lt.large_factory.diag.header",
                net.minecraft.network.chat.Component.translatable("ae2lt.large_factory.status." + status))
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        var diagnostics = lastScan == null ? List.<LargeFactoryStructure.Diagnostic>of() : lastScan.diagnostics();
        int shown = Math.min(5, diagnostics.size());
        for (int i = 0; i < shown; i++) {
            var d = diagnostics.get(i);
            String posText = d.position().toShortString();
            if (d.problem() == LargeFactoryStructure.Problem.WRONG_BLOCK) {
                var expected = net.minecraft.network.chat.Component.translatable(
                        "ae2lt.large_factory.role." + d.expected().name().toLowerCase(java.util.Locale.ROOT));
                if (d.actual() == LargeFactoryComponent.AIR) {
                    player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                            "ae2lt.large_factory.diag.missing_at", expected, posText)
                            .withStyle(net.minecraft.ChatFormatting.YELLOW));
                } else {
                    var actualName = level.isLoaded(d.position())
                            ? level.getBlockState(d.position()).getBlock().getName()
                            : net.minecraft.network.chat.Component.literal("?");
                    player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                            "ae2lt.large_factory.diag.wrong_at", actualName, expected, posText)
                            .withStyle(net.minecraft.ChatFormatting.RED));
                }
            } else {
                var issueText = net.minecraft.network.chat.Component.translatable(
                        "ae2lt.large_factory.issue." + d.problem().name().toLowerCase(java.util.Locale.ROOT));
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "ae2lt.large_factory.diag.issue_at", issueText, posText)
                        .withStyle(net.minecraft.ChatFormatting.RED));
            }
        }
        if (diagnostics.size() > shown) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                    "ae2lt.large_factory.diag.more", diagnostics.size() - shown)
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        if (missing[0] > 0 || missing[1] > 0) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                    "ae2lt.large_factory.diag.missing_summary", missing[0], missing[1])
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }
    }
    public void suspend() {
        suspend(null);
    }
    void suspend(@org.jetbrains.annotations.Nullable net.minecraft.world.level.ChunkPos unloadingChunk) {
        var previous = binding;
        var runtime = LargeFactoryWorld.getIfPresent(level);
        if (binding != null && runtime != null) runtime.ownership.release(binding);
        binding = null;
        for (var hatch : hatches) hatch.bind(null, null);
        hatches = List.of();
        passiveHatches = List.of();
        workingVisualUntil = Long.MIN_VALUE;
        capabilityVersion++;
        status = "unformed";
        if (previous != null) {
            for (var member : previous.formation().hatches()) {
                var pos = member.position();
                if (level != null && !inChunk(pos, unloadingChunk) && level.isLoaded(pos)
                        && level.getBlockEntity(pos) instanceof LargeFactoryAuxBlockEntity aux) {
                    aux.bind(null, null);
                }
            }
            for (var member : previous.formation().members()) {
                clearOrDeferVisual(member.position(), unloadingChunk, runtime);
            }
            if (runtime != null) runtime.notifyReleasedCandidates(previous, this);
        }
        clearOrDeferVisual(worldPosition, unloadingChunk, runtime);
    }
    private static boolean inChunk(BlockPos pos, @org.jetbrains.annotations.Nullable net.minecraft.world.level.ChunkPos chunk) {
        return chunk != null && (pos.getX() >> 4) == chunk.x() && (pos.getZ() >> 4) == chunk.z();
    }
    private void clearOrDeferVisual(BlockPos pos, @org.jetbrains.annotations.Nullable net.minecraft.world.level.ChunkPos unloadingChunk,
            @org.jetbrains.annotations.Nullable LargeFactoryWorld runtime) {
        if (level == null || level.isClientSide()) return;
        if (inChunk(pos, unloadingChunk) || !level.isLoaded(pos)) {
            if (runtime != null) runtime.deferVisualClear(pos);
            return;
        }
        setFormedVisual(pos, false);
    }
    static void clearFormedVisual(net.minecraft.world.level.Level level, BlockPos pos) {
        if (level == null || level.isClientSide() || !level.isLoaded(pos)) return;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof LargeFactoryRegistration.Part
                || state.getBlock() instanceof com.moakiee.ae2lt.block.FirmamentConversionCoreBlock)) return;
        var next = state.setValue(LargeFactoryPartBlock.FORMED, false);
        if (next.getBlock() instanceof LargeFactoryControllerBlock)
            next = next.setValue(LargeFactoryControllerBlock.ONLINE, false).setValue(LargeFactoryControllerBlock.WORKING, false);
        if (next != state) level.setBlock(pos, next, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }
    private void setFormedVisual(BlockPos pos, boolean formed) {
        if (level == null || level.isClientSide() || !level.isLoaded(pos)) return;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof LargeFactoryRegistration.Part
                || state.getBlock() instanceof com.moakiee.ae2lt.block.FirmamentConversionCoreBlock)) return;
        var next = state.setValue(LargeFactoryPartBlock.FORMED, formed);
        if (!formed && next.getBlock() instanceof LargeFactoryControllerBlock)
            next = next.setValue(LargeFactoryControllerBlock.ONLINE, false).setValue(LargeFactoryControllerBlock.WORKING, false);
        if (next != state) level.setBlock(pos, next, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }
    private void clearUnclaimedVisuals() {
        var runtime = LargeFactoryWorld.getIfPresent(level);
        if (runtime == null) return;
        var ownership = runtime.ownership;
        for (var cell : LargeFactoryStructure.cells()) {
            var pos = LargeFactoryStructure.worldPosition(worldPosition, cell.localPosition(), facing());
            if (ownership.at(pos) == null) setFormedVisual(pos, false);
        }
    }
    private void updateDisplay(boolean online, long tick) {
        if (!online) workingVisualUntil = Long.MIN_VALUE;
        boolean working = tick < workingVisualUntil;
        if (!working && status.equals("working")) status = "ready";
        var state = getBlockState();
        if (!isRemoved() && state.getValue(LargeFactoryPartBlock.FORMED)
                && (state.getValue(LargeFactoryControllerBlock.ONLINE) != online
                        || state.getValue(LargeFactoryControllerBlock.WORKING) != working)) {
            var next = state.setValue(LargeFactoryControllerBlock.ONLINE, online)
                    .setValue(LargeFactoryControllerBlock.WORKING, working);
            level.setBlock(worldPosition, next, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }
    public void tick() {
        long start = LargeFactoryTiming.begin();
        try { tickWork(); } finally { LargeFactoryTiming.end(this, "controller", start); }
    }
    private void tickWork() {
        long tick = level.getGameTime();
        builder.tick(this);
        if (scanRequested && tick >= nextScan && !executing && !builder.active()
                && LargeFactoryWorkBudget.take(this, LargeFactoryWorkBudget.Work.SCAN)) {
            nextScan = tick + 1;
            scan();
        }
        if (!formed()) return;
        if (!executing) budget.reconfigure(tick, LargeFactoryConfig.operations(core));
        boolean online = false;
        for (int i = 0, size = hatches.size(); i < size; i++) {
            var hatch = hatches.get(i);
            if (!online && hatch.getMainNode().isActive()) online = true;
            if (hatch.hasRetained()) hatch.flushRetained();
        }
        updateDisplay(online, tick);
        if (!passiveHatches.isEmpty() && (completionWake || passiveScanPending || tick >= nextPassiveWake) && !executing) {
            runPassive();
        } else if (passiveHatches.isEmpty()) {
            completionWake = false;
            passiveScanPending = false;
        }
    }
    private void scan() { scan(15_000); }
    private void scan(long sliceNanos) {
        if (formed()) { scanRequested = false; return; }
        if (scanCursor == null) scanCursor = new LargeFactoryStructure.Cursor(worldPosition, facing());
        var scanned = scanCursor.advance(32, sliceNanos, level::isLoaded,
                p -> LargeFactoryRegistration.component(level.getBlockState(p)), p -> {
                    if (!(level.getBlockEntity(p) instanceof FirmamentConversionCoreBlockEntity firmament)
                            || !firmament.isInsideFirmamentStarship()) return LargeFactoryStructure.FirmamentReadiness.OUTSIDE_STARSHIP;
                    return firmament.canJoinLargeFactory() ? LargeFactoryStructure.FirmamentReadiness.READY
                            : LargeFactoryStructure.FirmamentReadiness.INVENTORY_OR_JOB_PRESENT;
                });
        if (scanned == null) return;
        missing = scanCursor.missing();
        lastScan = scanned;
        scanCursor = null; scanRequested = false;
        if (lastScan.status() != LargeFactoryStructure.Status.VALID) {
            status = lastScan.status() == LargeFactoryStructure.Status.INCOMPLETE ? "chunk_unloaded" : "invalid_structure";
            clearUnclaimedVisuals();
            return;
        }
        var formation = lastScan.formation();
        if (energyAccount() == null) { status = "identity_conflict"; clearUnclaimedVisuals(); return; }
        if (core != null && core != formation.core() && lastOperationTick == level.getGameTime()) { requestScan(); return; }
        var claim = LargeFactoryWorld.get(level).ownership.claim(machineId, formation);
        if (claim.isEmpty()) { status = "overlap"; clearUnclaimedVisuals(); return; }
        binding = claim.get();
        boolean changedCore = core != formation.core();
        core = formation.core();
        access = new LargeFactoryRecipeAccess(core, java.util.Set.of());
        if (budget == null || changedCore) budget = new LargeFactoryOperationBudget(LargeFactoryConfig.operations(core));
        else budget.reconfigure(level.getGameTime(), LargeFactoryConfig.operations(core));
        var newHatches = new ArrayList<LargeFactoryHatchBlockEntity>();
        for (var member : formation.hatches()) {
            var be = level.getBlockEntity(member.position());
            if (be instanceof LargeFactoryHatchBlockEntity hatch) {
                hatch.bind(worldPosition, machineId);
                newHatches.add(hatch);
            } else if (be instanceof LargeFactoryAuxBlockEntity aux) aux.bind(worldPosition, machineId);
        }
        hatches = List.copyOf(newHatches);
        refreshPassiveHatches();
        permissionsChanged();
        nextPassiveWake = level.getGameTime() + Math.floorMod(worldPosition.hashCode(), 100);
        status = "ready";
        for (var member : formation.members()) setFormedVisual(member.position(), true);
        setChanged();
    }
    public void permissionsChanged() {
        if (!formed()) return;
        var unlocked = new java.util.HashSet<net.minecraft.resources.Identifier>();
        for (var member : binding.formation().hatches()) {
            if (member.component() != LargeFactoryComponent.PROCESS_CORE_HATCH) continue;
            if (level.getBlockEntity(member.position()) instanceof LargeFactoryAuxBlockEntity aux) {
                for (int i = 0; i < aux.inventory().getSlots(); i++) {
                    var processId = LargeFactoryProcessRegistry.matchProcess(aux.inventory().getStackInSlot(i));
                    if (processId != null) unlocked.add(processId);
                }
            }
        }
        access = LargeFactoryRecipeAccess.ofIds(core, unlocked);
        capabilityVersion++;
        hatches.forEach(LargeFactoryHatchBlockEntity::accessChanged);
        if (!passiveHatches.isEmpty()) wakeNextTick();
        setChanged();
    }
    public LargeFactoryRecipeAccess access() { return access; }
    public long capabilityVersion() { return capabilityVersion; }
    public LargeFactoryOperationBudget budget() { return budget; }
    public LargeFactoryComponent core() { return core; }
    public LargeFactoryComponent displayCore() {
        if (formed()) return core;
        if (level == null || level.isClientSide()) return null;
        var corePos = LargeFactoryStructure.worldPosition(worldPosition, LargeFactoryStructure.CORE, facing());
        if (!level.isLoaded(corePos)) return null;
        var detected = LargeFactoryRegistration.component(level.getBlockState(corePos));
        return detected.isCore() ? detected : null;
    }
    private LargeFactoryLedger.Account energyAccount() {
        if (energyReleased || !(level instanceof net.minecraft.server.level.ServerLevel server)) return null;
        if (ledger == null) ledger = LargeFactoryLedger.get(server);
        if (cachedEnergyAccount == null) cachedEnergyAccount = ledger.claim(machineId, server, worldPosition);
        return cachedEnergyAccount != null && !cachedEnergyAccount.parcel ? cachedEnergyAccount : null;
    }
    public long energyStored() { var account = energyAccount(); return account == null ? 0 : account.externalFE; }
    public void releaseEnergy() {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server) || energyReleased) return;
        var account = energyAccount();
        if (account != null) {
            boolean retained = !account.empty();
            LargeFactoryLedger.get(server).release(account);
            if (retained) net.minecraft.world.level.block.Block.popResource(level, worldPosition, LargeFactoryRecoveryItem.create(machineId));
        }
        energyReleased = true;
    }
    public long energyCapacity() { return core == null ? 0 : LargeFactoryConfig.capacity(core); }
    public int receiveEnergy(int requested, boolean simulate) {
        if (!formed() || core == LargeFactoryComponent.FIRMAMENT_CORE) return 0;
        var account = energyAccount();
        if (account == null) return 0;
        long accepted = Math.min(Math.max(0, requested), Math.max(0, energyCapacity() - account.externalFE));
        if (!simulate && accepted > 0) {
            account.externalFE += accepted;
            ledger.setDirty();
        }
        return (int) accepted;
    }
    public boolean allowNetworkEnergy() { return allowNetworkEnergy; }
    public void toggleNetworkEnergy() { allowNetworkEnergy = !allowNetworkEnergy; setChanged(); }
    public void consumeEnergy(long fromBuffer, long total) {
        var account = energyAccount();
        if (account == null || fromBuffer < 0 || fromBuffer > account.externalFE || total < fromBuffer) throw new IllegalStateException("Invalid factory energy commit");
        account.externalFE -= fromBuffer;
        ledger.setDirty();
        // FE is saved only by the ledger. No block NBT changed,
        // so a chunk/comparator notification for each committed copy is unnecessary.
    }
    public boolean enterExecution() {
        if (executing || !formed() || energyAccount() == null) return false;
        executing = true;
        return true;
    }
    public void leaveExecution() { executing = false; }
    public void wakeNextTick() {
        if (passiveHatches.isEmpty()) return;
        completionWake = true;
        if (level != null && !level.isClientSide()) LargeFactoryWorld.get(level).scheduleEndTick(this);
    }
    public void completed() {
        lastOperationTick = level.getGameTime();
        workingVisualUntil = lastOperationTick + WORKING_VISUAL_TICKS;
        if (!passiveHatches.isEmpty()) wakeNextTick();
        status = "working";
    }
    void passiveModesChanged() {
        refreshPassiveHatches();
        if (!passiveHatches.isEmpty()) wakeNextTick();
    }
    private void refreshPassiveHatches() {
        if (hatches.isEmpty()) { passiveHatches = List.of(); return; }
        ArrayList<LargeFactoryHatchBlockEntity> active = null;
        for (int i = 0, size = hatches.size(); i < size; i++) {
            var hatch = hatches.get(i);
            if (hatch.passive()) {
                if (active == null) active = new ArrayList<>(size);
                active.add(hatch);
            }
        }
        passiveHatches = active == null ? List.of() : List.copyOf(active);
    }
    private void runPassive() {
        var hatches = passiveHatches;
        int count = hatches.size();
        if (count == 0) return;
        long tick = level.getGameTime();
        boolean startPass = completionWake || !passiveScanPending;
        completionWake = false;
        if (passiveWorkTick != tick) { passiveWorkTick = tick; passiveVisits = 0; }
        int visits = Math.min(64 - passiveVisits, count * PASSIVE_VISITS_PER_HATCH);
        for (int i = 0; i < visits && budget.remainingOperations(tick) > 0; i++) {
            var hatch = hatches.get(Math.floorMod(passiveCursor++, count));
            if ((!startPass || i >= count) && !hatch.hasPendingPassiveScan()) continue;
            passiveVisits++;
            hatch.passiveStep();
        }
        // A shorter hatch waits for the others to finish the pass. A completion
        // can wake all hatches again because it may have supplied a missing input.
        passiveScanPending = false;
        for (int i = 0; i < count; i++) {
            if (hatches.get(i).hasPendingPassiveScan()) {
                passiveScanPending = true;
                break;
            }
        }
        if (!passiveScanPending) nextPassiveWake = tick + 100;
    }
    public void endTick() {
        long start = LargeFactoryTiming.begin();
        try { endTickWork(); } finally { LargeFactoryTiming.end(this, "completion", start); }
    }
    private void endTickWork() {
        if (!formed() || executing || !completionWake || passiveHatches.isEmpty()
                || passiveWorkTick == level.getGameTime() && passiveVisits >= 64) return;
        runPassive();
        // Exhausting this tick's resource/operation quota must not discard the completion wake.
        if (lastOperationTick == level.getGameTime() && !passiveHatches.isEmpty()) completionWake = true;
    }
    public void startBuild(net.minecraft.server.level.ServerPlayer player) {
        if (player == null || player.isSpectator() || !player.isAlive() || !player.getAbilities().mayBuild) return;
        if (!formed()) builder.start(player);
    }
    public int[] missing() { return missing.clone(); }
    public String status() { return builder.active() ? "building" : status; }
    public LargeFactoryStructure.ScanResult lastScan() { return lastScan; }
    public List<LargeFactoryHatchBlockEntity> hatches() { return hatches; }
    int passiveHatchCount() {
        return Math.max(1, passiveHatches.size());
    }

    @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        HolderLookup.Provider registries = level != null ? level.registryAccess() : net.minecraft.core.RegistryAccess.EMPTY;
        com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(tag, "Machine", machineId);
        tag.putInt("StructureVersion", 1);
        if (core != null) tag.putString("LastCore", core.name());
        tag.putLong("CapabilityVersion", capabilityVersion);
        tag.putBoolean("ExternalOnly", !allowNetworkEnergy);
    }
    @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        super.loadAdditional(input);
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        HolderLookup.Provider registries = input.lookup();
        machineId = com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.has(tag, "Machine") ? com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.get(tag, "Machine") : UUID.randomUUID();
        ledger = null; cachedEnergyAccount = null;
        core = null;
        try { core = LargeFactoryComponent.valueOf(tag.getStringOr("LastCore", "")); }
        catch (IllegalArgumentException ignored) { }
        if (core != null && !core.isCore()) core = null;
        capabilityVersion = Math.max(0, tag.getLongOr("CapabilityVersion", 0L));
        energyReleased = false;
        allowNetworkEnergy = !tag.getBooleanOr("ExternalOnly", false);
        binding = null; scanRequested = true; scanCursor = null; hatches = List.of(); passiveHatches = List.of();
    }
    @Override
    public void preRemoveSideEffects(net.minecraft.core.BlockPos pos,
            net.minecraft.world.level.block.state.BlockState oldState) {
        releaseEnergy();
        super.preRemoveSideEffects(pos, oldState);
    }
}
