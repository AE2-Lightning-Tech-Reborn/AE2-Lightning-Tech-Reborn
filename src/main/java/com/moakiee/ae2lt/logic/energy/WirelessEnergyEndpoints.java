package com.moakiee.ae2lt.logic.energy;

import appeng.api.config.Actionable;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.logic.management.PowerTelemetry;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

/** FE endpoints never create grid nodes/connections. All access is on the server thread. */
public final class WirelessEnergyEndpoints extends SavedData {
    private static final int WORLD_LIMIT = 8192;
    private static final int MIN_BATCH_SIZE = 32;
    private static final int MAX_BATCH_SIZE = 512;
    private static final long MIN_EMA_NANOS_PER_ENDPOINT = 200L;
    private static final int CONTEXT_IDLE_EVICT_TICKS = 100;
    private static final int MISSING_FE_GRACE_TICKS = 20;
    public record BulkResult(boolean bind, int changed, int unchanged, Map<String, Integer> skippedReasons,
                             boolean unloaded, String error) {
        public BulkResult {
            skippedReasons = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(skippedReasons));
        }
        public int skipped() { return skippedReasons.values().stream().mapToInt(Integer::intValue).sum(); }
    }
    public record Location(ResourceKey<Level> dimension, BlockPos pos) {
        public Location { pos = pos.immutable(); }
    }
    public enum State { WAITING, UNLOADED, NO_CONTROLLER, NO_PERMISSION, NO_FE, BLOCKED, ACTIVE, FAULTED }
    public record View(UUID id, int frequency, Location location, Direction face, UUID actor,
                       State state, long lastVisitedTick, long lastDelivered, long totalDelivered, String block) {}
    private static final class Endpoint {
        final UUID id;
        final int frequency;
        final Location location;
        final Direction face;
        final UUID actor;
        final int spreadSeed;
        String block;
        boolean registered = true;
        String source = "manual";
        State state = State.WAITING;
        int scheduleDelay = 1;
        long nextVisitTick;
        long lastVisitedTick = Long.MIN_VALUE, lastDelivered, totalDelivered;
        long revision;
        long validationTick = Long.MAX_VALUE, missingFeSince = Long.MIN_VALUE;
        boolean chunkUnloaded;
        transient PowerTelemetry.Key telemetryKey;
        // Direct meter handle; re-resolved when stale or when the dispatch context's meter table changed.
        transient PowerTelemetry.Meter telemetryMeter;
        transient Map<PowerTelemetry.Key, PowerTelemetry.Meter> telemetryMeterOwner;
        // Forge invalidation listeners expire the capability together with its owning machine.
        transient LazyOptional<IEnergyStorage> capabilityCache;
        transient LazyOptional<IEnergyStorage> observedCapability;
        transient NonNullConsumer<LazyOptional<IEnergyStorage>> capabilityListener;
        transient BlockEntity capabilityOwner;
        // Listener-invalidated live chunk/BE handle; validated via isRemoved() + FullChunkStatus.FULL.
        transient ServerLevel cachedLevel;
        transient LevelChunk cachedChunk;
        transient BlockEntity cachedBe;
        transient boolean cachedSimpleNotExcluded;
        transient boolean cachedNeverBackfeedType;
        final transient EndpointTargetAccess access = new EndpointTargetAccess();
        Endpoint(UUID id, int frequency, Location location, Direction face, UUID actor, String block) {
            this.id = id; this.frequency = frequency; this.location = location; this.face = face;
            this.actor = actor; this.block = block;
            long packed = location.pos().asLong();
            int h = (int) (packed ^ (packed >>> 32));
            h ^= (h >>> 16);
            h *= 0x7feb352d;
            h ^= (h >>> 15);
            this.spreadSeed = h;
        }
        PowerTelemetry.Key telemetry() {
            var t = telemetryKey;
            if (t == null) {
                t = new PowerTelemetry.Key(PowerTelemetry.Kind.WIRELESS,
                        new PowerTelemetry.Target(location.dimension().location().toString(),
                                location.pos(), face.ordinal()), id);
                telemetryKey = t;
            }
            return t;
        }
        View view() { return new View(id, frequency, location, face, actor, state, lastVisitedTick, lastDelivered, totalDelivered, block); }
    }

    private static final class EndpointTargetAccess implements TargetAccess {
        IEnergyStorage target;
        @Override public long simulateReceive(long max) { return target.receiveEnergy((int) Math.min(Integer.MAX_VALUE, max), true); }
        @Override public long receive(long amount) { return target.receiveEnergy((int) amount, false); }
    }

    /** One endpoint's validated demand, awaiting the per-frequency batch dispatch. */
    private static final class Pending {
        Endpoint endpoint;
        com.moakiee.ae2lt.grid.WirelessFrequency frequency;
        ServerLevel level;
        LevelChunk chunk;
        BlockEntity blockEntity;
        IEnergyStorage target;
        long demand;
        long revision;
        int managerAccessVersion;
        int frequencyAccessVersion;
        void prepare(Endpoint endpoint, com.moakiee.ae2lt.grid.WirelessFrequency frequency, ServerLevel level,
                     LevelChunk chunk, BlockEntity blockEntity, IEnergyStorage target, long demand,
                     int managerAccessVersion, int frequencyAccessVersion) {
            this.endpoint = endpoint; this.frequency = frequency; this.level = level;
            this.chunk = chunk; this.blockEntity = blockEntity; this.target = target; this.demand = demand;
            this.revision = endpoint.revision;
            this.managerAccessVersion = managerAccessVersion;
            this.frequencyAccessVersion = frequencyAccessVersion;
        }
        void clear() {
            endpoint = null; frequency = null; level = null; chunk = null; blockEntity = null; target = null;
            demand = 0;
        }
    }

    /**
     * Reusable per-frequency controller snapshot: node, budget service,
     * escrow and one guarded ME batch buffer shared by every visit of that
     * frequency across ticks until the controller/grid/inventory changes.
     */
    private final class DispatchContext implements WirelessEnergyDistributor.NormalBatch {
        final AdvancedWirelessOverloadedControllerBlockEntity controller;
        final int frequency;
        final IGridNode node;
        final IGrid grid;
        final WirelessEnergyGridService service;
        final EnergyEscrow escrow;
        final IActionSource source;
        final appeng.api.storage.MEStorage inventory;
        final GuardedEnergyStorage guarded;
        final BufferedMEStorage buffer;
        final Map<PowerTelemetry.Key, PowerTelemetry.Meter> telemetryMeters;
        final ArrayList<Pending> pending = new ArrayList<>();
        long totalDemand;
        long lastUsedTick;
        // Same-tick maintenanceReserveFe memoization; invalidated on tick, topology, switch, or AE store change.
        long maintenanceTick = Long.MIN_VALUE;
        long maintenanceTopologyRev = Long.MIN_VALUE;
        double maintenanceAeStored = Double.NaN;
        boolean maintenanceControllerEnabled;
        long maintenanceReserveCached;
        // Bound only during an active dispatchBatch call.
        WirelessFrequencyManager activeManager;
        WirelessEnergyWorkBudget activeWork;
        long activeNow;
        boolean activeAnyDelivered;
        DispatchContext(AdvancedWirelessOverloadedControllerBlockEntity controller, int frequency, IGridNode node,
                        IGrid grid, WirelessEnergyGridService service, EnergyEscrow escrow, IActionSource source,
                        appeng.api.storage.MEStorage inventory, GuardedEnergyStorage guarded, BufferedMEStorage buffer,
                        Map<PowerTelemetry.Key, PowerTelemetry.Meter> telemetryMeters) {
            this.controller = controller; this.frequency = frequency; this.node = node; this.grid = grid;
            this.service = service; this.escrow = escrow; this.source = source; this.inventory = inventory;
            this.guarded = guarded; this.buffer = buffer; this.telemetryMeters = telemetryMeters;
        }
        boolean valid() {
            if (controller.isRemoved() || controller.getFrequencyId() != frequency || !controller.isFrequencyActive()) return false;
            var currentGrid = controller.getMainNode().getGrid();
            return currentGrid == grid && controller.getMainNode().isActive()
                    && currentGrid.getStorageService().getInventory() == inventory;
        }
        long maintenanceReserveFe(long now) {
            long topoRev = service.topologyRevision();
            boolean enabled = controller.isFeToAeEnabled();
            double aeStored = grid.getEnergyService().getStoredPower();
            if (maintenanceTick == now && maintenanceTopologyRev == topoRev
                    && maintenanceControllerEnabled == enabled
                    && Double.doubleToRawLongBits(maintenanceAeStored) == Double.doubleToRawLongBits(aeStored)) {
                return maintenanceReserveCached;
            }
            long computed = service.maintenanceReserveFe();
            maintenanceTick = now;
            maintenanceTopologyRev = topoRev;
            maintenanceControllerEnabled = enabled;
            maintenanceAeStored = aeStored;
            maintenanceReserveCached = computed;
            return computed;
        }
        @Override public int size() { return pending.size(); }
        @Override public long demand(int i) { return pending.get(i).demand; }
        @Override public boolean canContinue() { return activeWork.canDispatch(); }
        @Override public TargetAccess target(int i) {
            activeWork.dispatched();
            return resolvePending(activeManager, this, pending.get(i));
        }
        @Override public void noEnergy(int i) { pending.get(i).endpoint.state = State.NO_FE; }
        @Override public void transferred(int i, long delivered) {
            var e = pending.get(i).endpoint;
            e.access.target = null;
            if (recordDelivered(this, e, delivered, activeNow)) {
                activeAnyDelivered = true;
            }
        }
        @Override public void failed(int i, RuntimeException failure) {
            var e = pending.get(i).endpoint;
            e.access.target = null;
            fault(e, failure);
        }
    }
    private final Map<Location, Endpoint> endpoints = new LinkedHashMap<>();
    private final TreeMap<Long, LinkedHashSet<Endpoint>> validations = new TreeMap<>();
    private final WirelessEnergyBulkConnections bulkConnections = new WirelessEnergyBulkConnections();
    private final WirelessEnergySchedule<Endpoint> schedule = new WirelessEnergySchedule<>(e -> e.nextVisitTick);
    private long lastTick = Long.MIN_VALUE;
    private boolean scheduleDirty = true;
    private boolean ticking;
    private int adaptiveBatchSize = 64;
    private long emaNanosPerEndpoint = 600L;
    private long lastContextPruneTick = Long.MIN_VALUE;
    // Reused across ticks; pending lists and per-tick references are cleared every tick.
    private final ArrayList<Endpoint> visitScratch = new ArrayList<>();
    private final Pending[] pendingScratch = new Pending[MAX_BATCH_SIZE];
    private int pendingCount;
    {
        for (int i = 0; i < pendingScratch.length; i++) pendingScratch[i] = new Pending();
    }
    private final Int2ObjectOpenHashMap<DispatchContext> contexts = new Int2ObjectOpenHashMap<>();
    private final ArrayList<DispatchContext> batches = new ArrayList<>();
    // Short-lived per-batch lookup caches cleared before/after any external delivery callback.
    private @Nullable ResourceKey<Level> tickLastDim;
    private @Nullable ServerLevel tickLastLevel;
    private @Nullable ServerLevel batchLastChunkLevel;
    private long batchLastChunkKey = Long.MIN_VALUE;
    private @Nullable LevelChunk batchLastChunk;
    private int batchLastFreqId = Integer.MIN_VALUE;
    private int batchLastAccessStateVer = Integer.MIN_VALUE;
    private @Nullable com.moakiee.ae2lt.grid.WirelessFrequency batchLastFreq;
    private @Nullable DispatchContext batchLastCtx;
    private @Nullable UUID batchLastActor;
    private int batchLastFreqAccessVer = Integer.MIN_VALUE;
    private boolean batchLastCanUse;
    private static WirelessEnergyEndpoints instance;
    private static MinecraftServer owner;

    public static WirelessEnergyEndpoints get(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        if (owner != server) {
            owner = server;
            instance = server.overworld().getDataStorage().computeIfAbsent(
                    WirelessEnergyEndpoints::load, WirelessEnergyEndpoints::new, "ae2lt_wireless_energy_endpoints");
            for (var e : instance.endpoints.values()) instance.listen(server, e);
        }
        return instance;
    }
    public static void stop() {
        if (instance != null) for (var e : instance.endpoints.values()) detachCapability(e);
        instance = null;
        owner = null;
    }

    private static void detachCapability(Endpoint e) {
        if (e.observedCapability != null) e.observedCapability.removeListener(e.capabilityListener);
        e.observedCapability = null;
        e.capabilityCache = null;
        e.capabilityOwner = null;
    }

    /** Placement probes belong to an instance; established FE bindings belong to a coordinate. */
    public static void onRemoved(ServerLevel level, BlockPos pos) {
        onBlockChanged(level, pos);
        WirelessEnergyAdmissions.onRemoved(level, pos);
    }

    private record ChunkLocation(ResourceKey<Level> dimension, long pos) {}
    private final Map<ChunkLocation, LinkedHashSet<Endpoint>> endpointsByChunk = new HashMap<>();

    private static ChunkLocation chunkLocation(Location location) {
        return new ChunkLocation(location.dimension(), net.minecraft.world.level.ChunkPos.asLong(
                location.pos().getX() >> 4, location.pos().getZ() >> 4));
    }

    private void listen(MinecraftServer server, Endpoint e) {
        endpointsByChunk.computeIfAbsent(chunkLocation(e.location), ignored -> new LinkedHashSet<>()).add(e);
        e.capabilityListener = expired -> {
            if (e.registered && instance == this && owner == server && e.observedCapability == expired) {
                e.observedCapability = null;
                invalidate(e, server.getTickCount());
            }
        };
        queueValidation(e, server.getTickCount());
    }

    private void invalidate(Endpoint e, long tick) {
        e.revision++;
        e.cachedBe = null;
        e.cachedChunk = null;
        e.cachedLevel = null;
        e.cachedSimpleNotExcluded = false;
        e.cachedNeverBackfeedType = false;
        e.scheduleDelay = WirelessEnergyBackoff.MIN_DELAY;
        e.capabilityCache = null;
        e.capabilityOwner = null;
        queueValidation(e, tick);
    }

    /** Forge world events and existing removal notifications only enqueue affected coordinates. */
    public static void onBlockChanged(ServerLevel level, BlockPos pos) {
        if (instance == null || owner != level.getServer()) return;
        var e = instance.endpoints.get(new Location(level.dimension(), pos));
        if (e != null) instance.invalidate(e, owner.getTickCount());
    }

    public static void onChunkChanged(ServerLevel level, net.minecraft.world.level.ChunkPos pos, boolean loaded) {
        var server = level.getServer();
        if (!server.isSameThread()) {
            server.execute(() -> onChunkChanged(level, pos, loaded));
            return;
        }
        if (instance == null || owner != server) return;
        var indexed = instance.endpointsByChunk.get(new ChunkLocation(level.dimension(), pos.toLong()));
        if (indexed == null) return;
        for (var e : indexed) {
            e.chunkUnloaded = !loaded;
            instance.invalidate(e, server.getTickCount());
        }
    }

    private void cancelValidation(Endpoint e) {
        var bucket = validations.get(e.validationTick);
        if (bucket != null) {
            bucket.remove(e);
            if (bucket.isEmpty()) validations.remove(e.validationTick);
        }
        e.validationTick = Long.MAX_VALUE;
    }

    private void queueValidation(Endpoint e, long tick) {
        if (!e.registered || tick >= e.validationTick) return;
        cancelValidation(e);
        e.validationTick = tick;
        validations.computeIfAbsent(tick, ignored -> new LinkedHashSet<>()).add(e);
    }

    /** Only invalidated coordinates and one-shot grace deadlines are examined, never the endpoint table. */
    public void tickValidations(MinecraftServer server) {
        long now = server.getTickCount();
        if (validations.isEmpty() || validations.firstKey() > now) return;
        // Snapshot due work so callbacks during a lookup cannot cause an unbounded same-tick loop.
        var due = new ArrayList<Endpoint>();
        while (!validations.isEmpty() && validations.firstKey() <= now) {
            for (var e : validations.pollFirstEntry().getValue()) {
                e.validationTick = Long.MAX_VALUE;
                due.add(e);
            }
        }
        for (var e : due) {
            if (!e.registered) continue;
            try { validate(server, e, now); }
            catch (RuntimeException ex) { fault(e, ex); }
        }
    }

    private void validate(MinecraftServer server, Endpoint e, long now) {
        long revision = e.revision;
        var level = server.getLevel(e.location.dimension());
        var pos = e.location.pos();
        var chunk = level == null ? null : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || e.chunkUnloaded) {
            e.missingFeSince = Long.MIN_VALUE;
            if (e.state != State.FAULTED) e.state = State.UNLOADED;
            return; // The chunk-load capability notification will resume validation.
        }
        var state = chunk.getBlockState(pos);
        if (state.isAir()) { remove(e.location); return; }
        var block = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!block.equals(e.block)) { e.block = block; setDirty(); }
        var be = chunk.getBlockEntity(pos, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK);
        // An absent Forge capability has no live invalidation listener. Recheck it only on
        // a world event or the one-shot grace deadline, never during normal FE dispatch.
        if (e.capabilityCache != null && !e.capabilityCache.isPresent()) e.capabilityCache = null;
        var target = cachedEnergyTarget(e, level);
        // A provider may itself replace the block or invalidate capabilities during lookup.
        if (!e.registered || revision != e.revision) return;
        if (target == null || excludedVisit(be, e.face)) {
            if (e.missingFeSince == Long.MIN_VALUE) e.missingFeSince = now;
            long deadline = e.missingFeSince + MISSING_FE_GRACE_TICKS;
            if (now >= deadline) remove(e.location);
            else queueValidation(e, deadline);
        } else {
            e.missingFeSince = Long.MIN_VALUE;
            cancelValidation(e);
        }
    }

    private void remove(Location location) {
        var removed = endpoints.remove(location);
        if (removed != null) {
            removed.registered = false;
            cancelValidation(removed);
            detachCapability(removed);
            var key = chunkLocation(removed.location);
            var indexed = endpointsByChunk.get(key);
            if (indexed != null) {
                indexed.remove(removed);
                if (indexed.isEmpty()) endpointsByChunk.remove(key);
            }
            removed.cachedBe = null;
            removed.cachedChunk = null;
            removed.cachedLevel = null;
            removed.cachedSimpleNotExcluded = false;
            removed.cachedNeverBackfeedType = false;
            scheduleDirty = true;
            setDirty();
        }
    }
    public List<View> inspect(int frequency, UUID viewer) {
        var manager = WirelessFrequencyManager.get();
        var f = manager == null ? null : manager.getFrequency(frequency);
        if (f == null || !f.getPlayerAccess(viewer).canUse()) return List.of();
        return endpoints.values().stream().filter(e -> e.frequency == frequency).map(Endpoint::view).toList();
    }
    public @Nullable View inspectTarget(ServerLevel level, BlockPos pos, UUID viewer) {
        var e = endpoints.get(new Location(level.dimension(), pos));
        if (e == null) return null;
        var manager = WirelessFrequencyManager.get(level.getServer());
        var f = manager == null ? null : manager.getFrequency(e.frequency);
        return f != null && f.getPlayerAccess(viewer).canUse() ? e.view() : null;
    }
    /** Removes exactly the displayed generation, including unloaded targets, without touching FE accounts. */
    public String disconnect(ServerPlayer player, int frequency, UUID endpointId) {
        var manager = WirelessFrequencyManager.get(player.server);
        var f = manager == null ? null : manager.getFrequency(frequency);
        if (player.isSpectator() || !player.mayBuild() || f == null
                || !f.getPlayerAccess(player).canUse()) return "no_permission";
        var endpoint = endpoints.values().stream()
                .filter(e -> e.frequency == frequency && e.id.equals(endpointId)).findFirst().orElse(null);
        if (endpoint == null) return "disconnected"; // A stale ID must never remove a replacement.
        if (!endpoint.actor.equals(player.getUUID()) && !f.getPlayerAccess(player).isManager()) return "no_permission";
        WirelessEnergyAdmissions.get(player.server).manualOverride(endpoint.location, endpoint.actor,
                frequency, endpoint.face);
        remove(endpoint.location);
        return "disconnected";
    }

    public boolean isBound(ServerLevel level, BlockPos pos, int frequency) {
        var e = endpoints.get(new Location(level.dimension(), pos));
        return e != null && e.frequency == frequency;
    }
    boolean hasEndpoint(Location location) { return endpoints.containsKey(location); }
    /** Do not refresh UNKNOWN chunk tickets while polling an already-loaded endpoint. */
    static @Nullable BlockEntity loadedBlockEntity(ServerLevel level, BlockPos pos) {
        // getChunkNow only returns full-status chunks, so a null chunk already means "not loaded".
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockEntity(pos, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK);
    }
    static @Nullable IEnergyStorage energyInput(ServerLevel level, BlockPos pos, Direction face) {
        return energyInput(level, pos, loadedBlockEntity(level, pos), face);
    }

    /** The sender already validated this loaded instance; capability resolution is still fresh. */
    private static @Nullable IEnergyStorage energyInput(ServerLevel level, BlockPos pos, @Nullable BlockEntity be, Direction face) {
        if (be == null || be.isRemoved() || excludedInput(be)) return null;
        if (be instanceof appeng.api.parts.IPartHost host && excludedInput(host.getPart(face))) return null;
        return be.getCapability(ForgeCapabilities.ENERGY, face).orElse(null);
    }

    private static boolean excludedInput(@Nullable Object host) {
        return host instanceof appeng.helpers.InterfaceLogicHost
                || host instanceof appeng.helpers.patternprovider.PatternProviderLogicHost;
    }

    /** Per-visit freshness gate on the already-validated BE; only the capability instance itself is cached. */
    private static boolean excludedVisit(@Nullable BlockEntity be, Direction face) {
        return be == null || be.isRemoved() || excludedInput(be)
                || (be instanceof appeng.api.parts.IPartHost host && excludedInput(host.getPart(face)));
    }

    /**
     * Cached FE capability per endpoint. The chunk lookup plus provider-chain
     * iteration of {@code Level#getCapability} runs once per invalidation
     * instead of once per phase per visit; invalidation (block-entity removal,
     * capability rebuild, chunk unload/load) re-resolves on the next call, so a
     * replaced capability never keeps its old identity past the next visit.
     */
    private @Nullable IEnergyStorage cachedEnergyTarget(Endpoint e, ServerLevel level) {
        var be = loadedBlockEntity(level, e.location.pos());
        if (be == null || be.isRemoved() || e.chunkUnloaded) return null;
        var cache = e.capabilityCache;
        if (cache == null || e.capabilityOwner != be) {
            e.capabilityOwner = be;
            cache = be.getCapability(ForgeCapabilities.ENERGY, e.face);
            e.capabilityCache = cache;
            if (cache != e.observedCapability) {
                if (e.observedCapability != null) e.observedCapability.removeListener(e.capabilityListener);
                e.observedCapability = null;
                if (cache.isPresent()) {
                    e.observedCapability = cache;
                    cache.addListener(e.capabilityListener);
                }
            }
        }
        return cache.orElse(null);
    }

    /** Select an input without sending or simulating FE; keep the clicked face preferred. */
    public @Nullable Direction findInputFace(ServerLevel level, BlockPos pos, @Nullable Direction preferred) {
        if (preferred != null) {
            var input = energyInput(level, pos, preferred);
            if (input != null && input.canReceive()) return preferred;
        }
        for (var face : Direction.values()) {
            if (face == preferred) continue;
            var input = energyInput(level, pos, face);
            if (input != null && input.canReceive()) return face;
        }
        return null;
    }

    public boolean isPotentialTarget(ServerLevel level, BlockPos pos, Direction face) {
        return findInputFace(level, pos, face) != null;
    }

    /** Queues a server-derived group operation; completion runs on a later server tick. */
    public BulkResult toggleConnected(ServerPlayer player, int frequency, ServerLevel level, BlockPos seed,
                                      Direction preferred, java.util.function.Consumer<BulkResult> completion) {
        return bulkConnections.queue(this, player, frequency, level, seed, preferred, completion);
    }

    public void tickBulkConnections(MinecraftServer server) {
        bulkConnections.tick(this, server);
    }

    /** Idempotent desired state supports a later link-management UI without replaying card toggles. */
    public String setBound(ServerPlayer player, int frequency, ServerLevel level, BlockPos pos, Direction face,
                           boolean bind) {
        return setBound(player, frequency, level, pos, face, bind, "manual");
    }
    String setBound(ServerPlayer player, int frequency, ServerLevel level, BlockPos pos, Direction face,
                    boolean bind, String source) {
        return setBound(player, frequency, level, pos, face, bind, source, true, null);
    }
    String setBound(ServerPlayer player, int frequency, ServerLevel level, BlockPos pos, Direction face,
                    boolean bind, String source, boolean requireNearby, @Nullable BlockEntity expected) {
        if (player.serverLevel() != level || player.isSpectator() || !player.mayBuild()
                || !level.isLoaded(pos) || (requireNearby && !com.moakiee.ae2lt.logic.world.PlayerWorldActions.withinReach(player, pos))
                || !level.mayInteract(player, pos)
                || !com.moakiee.ae2lt.logic.world.PlayerWorldActions.mayInteract(player, level, pos)) return "no_permission";
        var manager = WirelessFrequencyManager.get(level.getServer());
        var f = manager == null ? null : manager.getFrequency(frequency);
        if (f == null || !f.getPlayerAccess(player.getUUID()).canUse()) return "no_permission";
        if (expected != null && (expected.isRemoved() || loadedBlockEntity(level, pos) != expected)) return "target_changed";
        var location = new Location(level.dimension(), pos);
        var old = endpoints.get(location);
        if (old != null && old.frequency != frequency) return "other_frequency";
        if (old != null && !old.actor.equals(player.getUUID()) && !f.getPlayerAccess(player).isManager()) return "no_permission";
        if (source.equals("manual")) WirelessEnergyAdmissions.get(level.getServer()).manualOverride(location, player.getUUID(), frequency, face);
        if (!bind) { remove(location); return "disconnected"; }
        BlockEntity be = loadedBlockEntity(level, pos);
        var capability = energyInput(level, pos, face);
        if (be == null || capability == null || !capability.canReceive()) return "unsupported";
        if (be.isRemoved() || loadedBlockEntity(level, pos) != be) return "target_changed";
        if (old != null) return "connected";
        if (!AppFluxBridge.canUseEnergyHandler() || AppFluxBridge.FE_KEY == null) return "unavailable";
        var controller = controller(level.getServer(), frequency);
        if (controller == null) return "no_controller";
        if (endpoints.size() >= WORLD_LIMIT) return "limit";
        if (isBackfeed(be, controller.getMainNode().getGrid())) return "backfeed";
        var endpoint = new Endpoint(UUID.randomUUID(), frequency, location, face, player.getUUID(),
                BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString());
        endpoint.source = source;
        endpoints.put(location, endpoint);
        listen(level.getServer(), endpoint);
        scheduleDirty = true;
        setDirty();
        // Manual admission deliberately calls neither simulateReceive nor receiveEnergy.
        return "connected";
    }

    /** Automatic admission keeps its small, one-shot probe; normal output follows target demand. */
    long sendProbe(ServerPlayer player, int frequency, ServerLevel level, BlockPos pos, Direction face, TargetAccess target,
                   java.util.function.BooleanSupplier current) {
        if (!current.getAsBoolean() || !AppFluxBridge.canUseEnergyHandler() || AppFluxBridge.FE_KEY == null) return 0;
        var c = controller(level.getServer(), frequency);
        if (c == null || !c.getMainNode().isActive()) return 0;
        var node = c.getMainNode().getNode();
        var grid = c.getMainNode().getGrid();
        var be = loadedBlockEntity(level, pos);
        if (node == null || grid == null || be == null || isBackfeed(be, grid)) return 0;
        var service = grid.getService(WirelessEnergyGridService.class);
        if (service.topologyPaused(level.getServer().getTickCount())) return 0;
        long limit = WirelessEnergyAdmissions.PROBE_LIMIT;
        long demand = Math.min(limit, Math.max(0, target.simulateReceive(limit)));
        if (demand <= 0 || !current.getAsBoolean()) return 0;
        var inventory = new GuardedEnergyStorage(grid.getStorageService().getInventory(),
                () -> c.getMainNode().getGrid() == grid && !c.isRemoved());
        var source = IActionSource.ofMachine(c);
        var escrow = service.escrow(node);
        long available = inventory.extract(AppFluxBridge.FE_KEY, demand + WirelessEnergySettings.reserveFe.get(), Actionable.SIMULATE, source);
        long fromNetwork = Math.max(0, available - WirelessEnergySettings.reserveFe.get());
        demand = Math.min(demand, Math.min(Long.MAX_VALUE - fromNetwork, escrow.available()) + fromNetwork);
        if (demand <= 0) return 0;
        var buffer = new BufferedMEStorage(inventory, null, null, escrow);
        try {
            long pulled = buffer.beginMemoryBatch(AppFluxBridge.FE_KEY, demand, source);
            if (pulled <= 0 || !current.getAsBoolean() || c.getMainNode().getGrid() != grid || c.getFrequencyId() != frequency) return 0;
            long accepted = AppFluxBridge.sendToTargetKnownDemand(target, buffer, source, pulled);
            com.moakiee.ae2lt.logic.management.PowerTelemetry.record(node,
                    com.moakiee.ae2lt.logic.management.PowerTelemetry.Kind.WIRELESS,
                    new com.moakiee.ae2lt.logic.management.PowerTelemetry.Target(level.dimension().location().toString(), pos, face.ordinal()),
                    null, accepted);
            return accepted;
        } finally {
            if (c.getMainNode().getGrid() == grid) buffer.endBatch(AppFluxBridge.FE_KEY, source);
        }
    }
    @Nullable private static AdvancedWirelessOverloadedControllerBlockEntity controller(MinecraftServer server, int f) {
        var manager = WirelessFrequencyManager.get(server);
        var t = manager == null ? null : manager.findTransmitter(f);
        if (t == null || !t.advanced()) return null;
        var level = server.getLevel(t.dimension());
        if (level == null || !level.isLoaded(t.pos())) return null;
        return loadedBlockEntity(level, t.pos()) instanceof AdvancedWirelessOverloadedControllerBlockEntity c
                && c.getFrequencyId() == f && c.isFrequencyActive() ? c : null;
    }
    /** Backfeed gateways identified by registry singleton instead of per-visit key-string building. */
    private static final class BackfeedTypes {
        static final BlockEntityType<?> FLUX_ACCESSOR = resolve("appflux:flux_accessor");
        static final BlockEntityType<?> ENERGY_ACCEPTOR = resolve("ae2:energy_acceptor");
        private static BlockEntityType<?> resolve(String id) {
            var key = ResourceLocation.tryParse(id);
            return key == null ? null : BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(key).orElse(null);
        }
    }
    private static boolean isBackfeed(BlockEntity be, @Nullable IGrid grid) {
        // Reject known network power/storage gateways only. Independent FE machines on the same grid remain valid.
        var type = be.getType();
        if (type != BackfeedTypes.FLUX_ACCESSOR && type != BackfeedTypes.ENERGY_ACCEPTOR
                && !(be instanceof com.moakiee.ae2lt.blockentity.OverloadedControllerBlockEntity)) return false;
        var host = GridHelper.getNodeHost(be.getLevel(), be.getBlockPos());
        var node = host == null ? null : host.getGridNode(Direction.UP);
        return node != null && node.getGrid() == grid;
    }
    /** Adaptive ME batches share one global time budget, including demand simulation and delivery. */
    public void tick(MinecraftServer server) {
        if (ticking || !AppFluxBridge.canUseEnergyHandler() || AppFluxBridge.FE_KEY == null) return;
        long now = server.getTickCount();
        if (lastTick == now && !scheduleDirty) return;
        lastTick = now;
        ticking = true;
        var work = new WirelessEnergyWorkBudget(WirelessEnergySettings.tickBudgetMillis.get());
        var manager = WirelessFrequencyManager.get(server);
        boolean anyDelivered = false;
        boolean anyDeferred = false;
        try {
            if (scheduleDirty) {
                schedule.rebuild(endpoints.values(), now); scheduleDirty = false;
            }
            schedule.advance(now);
            int remaining = schedule.readyCount();
            var visited = visitScratch;
            visited.clear();
            while (remaining > 0 && (visited.isEmpty() || work.hasTime())) {
                int maxBatch = Math.min(adaptiveBatchSize, MAX_BATCH_SIZE - pendingCount);
                if (!visited.isEmpty()) {
                    long remNanos = work.remainingNanos();
                    long estCost = Math.max(MIN_EMA_NANOS_PER_ENDPOINT, emaNanosPerEndpoint);
                    int budgetCap = (int) Math.min(maxBatch, remNanos / estCost);
                    if (budgetCap < 4) {
                        // Avoid starting an doomed tail batch that would simulate, pull, and refund ME FE.
                        break;
                    }
                    maxBatch = budgetCap;
                }
                int pendingTarget = maxBatch;
                int maxScans = Math.min(remaining, Math.max(pendingTarget, MAX_BATCH_SIZE * 2));
                long batchStart = work.elapsedNanos();
                int scanned = 0;
                int beforePending = pendingCount;
                boolean planCutShort = false;
                while (scanned < maxScans && pendingCount - beforePending < pendingTarget) {
                    if (scanned > 0 && !work.hasTime()) {
                        planCutShort = true;
                        break;
                    }
                    Endpoint e = schedule.remove();
                    remaining--;
                    scanned++;
                    if (!e.registered || e.state == State.FAULTED) continue;
                    e.lastVisitedTick = now;
                    e.lastDelivered = 0;
                    e.state = State.BLOCKED;
                    visited.add(e);
                    try {
                        if (planVisit(server, manager, e, now)) {
                            anyDeferred = true;
                        }
                    } catch (RuntimeException ex) {
                        fault(e, ex);
                    }
                }
                int plannedPending = pendingCount - beforePending;
                if (dispatchBatches(manager, work, now)) {
                    anyDelivered = true;
                }
                clearBatchCaches();
                boolean dispatchCutShort = !batches.isEmpty() && !work.canDispatch();
                if (dispatchCutShort) {
                    anyDeferred = true;
                }
                for (var ctx : batches) {
                    ctx.pending.clear();
                    ctx.totalDemand = 0;
                    ctx.activeManager = null;
                    ctx.activeWork = null;
                }
                batches.clear();
                clearPending();
                long batchNanos = Math.max(1L, work.elapsedNanos() - batchStart);
                if (plannedPending > 0 && !dispatchCutShort) {
                    long perEndpoint = Math.max(MIN_EMA_NANOS_PER_ENDPOINT, batchNanos / plannedPending);
                    emaNanosPerEndpoint = (emaNanosPerEndpoint * 3L + perEndpoint) >>> 2;
                }
                // Only shrink adaptiveBatchSize when slow callbacks cut short a non-tail batch;
                // normal budget exhaustion at the end of a fast tick is sized cleanly by budgetCap.
                if ((planCutShort && plannedPending < pendingTarget / 2)
                        || (dispatchCutShort && plannedPending >= MIN_BATCH_SIZE && batchNanos > work.elapsedNanos() / 2)) {
                    adaptiveBatchSize = Math.max(MIN_BATCH_SIZE, Math.max(plannedPending, adaptiveBatchSize >>> 1));
                } else if (!planCutShort && !dispatchCutShort
                        && plannedPending == pendingTarget && pendingTarget == adaptiveBatchSize
                        && adaptiveBatchSize < MAX_BATCH_SIZE
                        && work.remainingNanos() > batchNanos) {
                    adaptiveBatchSize = Math.min(MAX_BATCH_SIZE, adaptiveBatchSize << 1);
                }
            }
            if (anyDelivered) {
                setDirty();
            }
        } finally {
            // Deferred deliveries precede serviced endpoints next tick. The ready
            // backlog already precedes both, so slow grids cannot starve later grids.
            if (anyDeferred) {
                for (var e : visitScratch) if (e.state == State.WAITING) requeue(e, now);
                for (var e : visitScratch) if (e.state != State.WAITING) requeue(e, now);
            } else {
                for (var e : visitScratch) requeue(e, now);
            }
            // Release per-tick world/capability references even when callbacks fail.
            for (var ctx : batches) {
                ctx.pending.clear();
                ctx.totalDemand = 0;
                ctx.activeManager = null;
                ctx.activeWork = null;
            }
            batches.clear();
            visitScratch.clear();
            clearPending();
            clearBatchCaches();
            tickLastDim = null;
            tickLastLevel = null;
            if (!contexts.isEmpty() && (lastContextPruneTick == Long.MIN_VALUE
                    || now - lastContextPruneTick >= CONTEXT_IDLE_EVICT_TICKS)) {
                contexts.values().removeIf(ctx -> now - ctx.lastUsedTick >= CONTEXT_IDLE_EVICT_TICKS || !ctx.valid());
                lastContextPruneTick = now;
            }
            ticking = false;
        }
    }

    private void clearBatchCaches() {
        batchLastChunkLevel = null;
        batchLastChunkKey = Long.MIN_VALUE;
        batchLastChunk = null;
        batchLastFreqId = Integer.MIN_VALUE;
        batchLastAccessStateVer = Integer.MIN_VALUE;
        batchLastFreq = null;
        batchLastCtx = null;
        batchLastActor = null;
        batchLastFreqAccessVer = Integer.MIN_VALUE;
        batchLastCanUse = false;
    }

    private void clearPending() {
        for (int i = 0; i < pendingCount; i++) pendingScratch[i].clear();
        pendingCount = 0;
    }

    private void requeue(Endpoint e, long now) {
        if (!e.registered || e.state == State.FAULTED) return;
        int prevDelay = e.scheduleDelay;
        int nextDelay = WirelessEnergyBackoff.nextDelay(
                prevDelay, e.state == State.ACTIVE || e.state == State.WAITING);
        e.scheduleDelay = nextDelay;
        int steps = nextDelay == WirelessEnergyBackoff.MAX_DELAY && prevDelay < WirelessEnergyBackoff.MAX_DELAY
                ? WirelessEnergyBackoff.alignedPhaseSteps(now, e.spreadSeed)
                : nextDelay;
        e.nextVisitTick = now + steps;
        schedule.schedule(e);
    }

    private void fault(Endpoint e, RuntimeException ex) {
        e.state = State.FAULTED;
        e.telemetryMeter = null;
        e.telemetryMeterOwner = null;
        setDirty();
        com.mojang.logging.LogUtils.getLogger().warn("Wireless FE endpoint {} failed; ambiguous delivery is quarantined", e.id, ex);
    }

    @Nullable
    private DispatchContext contextFor(MinecraftServer server, int frequency, long now) {
        var cached = contexts.get(frequency);
        if (cached != null) {
            if (cached.valid()) {
                cached.lastUsedTick = now;
                return cached;
            }
            contexts.remove(frequency);
        }
        var c = controller(server, frequency);
        if (c == null || !c.getMainNode().isActive()) return null;
        var node = c.getMainNode().getNode();
        var grid = c.getMainNode().getGrid();
        if (node == null || grid == null) return null;
        var service = grid.getService(WirelessEnergyGridService.class);
        var inventory = grid.getStorageService().getInventory();
        var guarded = new GuardedEnergyStorage(inventory,
                () -> c.getMainNode().getGrid() == grid && !c.isRemoved());
        var escrow = service.escrow(node);
        var ctx = new DispatchContext(c, frequency, node, grid, service, escrow,
                IActionSource.ofMachine(c), inventory, guarded,
                new BufferedMEStorage(guarded, null, null, escrow), PowerTelemetry.sourceMeters(node));
        ctx.lastUsedTick = now;
        contexts.put(frequency, ctx);
        return ctx;
    }

    @Nullable
    private ServerLevel resolveTickLevel(MinecraftServer server, ResourceKey<Level> dimension) {
        if (dimension == tickLastDim) {
            return tickLastLevel;
        }
        ServerLevel level = server.getLevel(dimension);
        tickLastDim = dimension;
        tickLastLevel = level;
        return level;
    }

    /** Returns true if the endpoint stays WAITING without entering a dispatch batch (e.g. topology pause). */
    private boolean planVisit(MinecraftServer server, @Nullable WirelessFrequencyManager manager, Endpoint e, long now) {
        if (manager == null) { remove(e.location); return false; }
        int managerVer = manager.getAccessStateVersion();
        com.moakiee.ae2lt.grid.WirelessFrequency f;
        DispatchContext ctx;
        if (e.frequency == batchLastFreqId && managerVer == batchLastAccessStateVer && batchLastFreq != null) {
            f = batchLastFreq;
            ctx = batchLastCtx != null && batchLastCtx.valid() ? batchLastCtx : contextFor(server, e.frequency, now);
            batchLastCtx = ctx;
        } else {
            f = manager.getFrequency(e.frequency);
            if (f == null) { remove(e.location); return false; }
            ctx = contextFor(server, e.frequency, now);
            batchLastFreqId = e.frequency;
            batchLastAccessStateVer = managerVer;
            batchLastFreq = f;
            batchLastCtx = ctx;
            batchLastActor = null;
        }
        int freqAccessVer = f.getAccessVersion();
        boolean canUse;
        if (e.actor.equals(batchLastActor) && freqAccessVer == batchLastFreqAccessVer
                && managerVer == batchLastAccessStateVer) {
            canUse = batchLastCanUse;
        } else {
            canUse = f.getPlayerAccess(e.actor).canUse();
            batchLastActor = e.actor;
            batchLastFreqAccessVer = freqAccessVer;
            batchLastCanUse = canUse;
        }
        if (!canUse) { e.state = State.NO_PERMISSION; return false; }
        var level = resolveTickLevel(server, e.location.dimension());
        if (level == null || e.chunkUnloaded) { e.state = State.UNLOADED; return false; }
        LevelChunk chunk;
        BlockEntity be;
        if (e.cachedLevel == level && e.cachedBe != null && !e.cachedBe.isRemoved()
                && e.cachedChunk != null && e.cachedChunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)) {
            chunk = e.cachedChunk;
            be = e.cachedBe;
        } else {
            var pos = e.location.pos();
            int cx = pos.getX() >> 4;
            int cz = pos.getZ() >> 4;
            long chunkKey = ChunkPos.asLong(cx, cz);
            if (level == batchLastChunkLevel && chunkKey == batchLastChunkKey
                    && batchLastChunk != null && batchLastChunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)) {
                chunk = batchLastChunk;
            } else {
                chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    e.cachedLevel = null;
                    e.cachedChunk = null;
                    e.cachedBe = null;
                    e.cachedSimpleNotExcluded = false;
                    e.cachedNeverBackfeedType = false;
                    e.state = State.UNLOADED;
                    return false;
                }
                batchLastChunkLevel = level;
                batchLastChunkKey = chunkKey;
                batchLastChunk = chunk;
            }
            be = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
            if (be == null || be.isRemoved()) {
                e.cachedLevel = null;
                e.cachedChunk = null;
                e.cachedBe = null;
                e.cachedSimpleNotExcluded = false;
                e.cachedNeverBackfeedType = false;
                e.state = State.BLOCKED;
                return false;
            }
            e.cachedLevel = level;
            e.cachedChunk = chunk;
            e.cachedBe = be;
            e.cachedSimpleNotExcluded = !(be instanceof appeng.api.parts.IPartHost) && !excludedInput(be);
            var type = be.getType();
            e.cachedNeverBackfeedType = type != BackfeedTypes.FLUX_ACCESSOR
                    && type != BackfeedTypes.ENERGY_ACCEPTOR
                    && !(be instanceof com.moakiee.ae2lt.blockentity.OverloadedControllerBlockEntity);
        }
        if (ctx == null) {
            // Drop the meter handle so a dead controller's meter table is not pinned.
            e.state = State.NO_CONTROLLER;
            e.telemetryMeter = null;
            e.telemetryMeterOwner = null;
            return false;
        }
        if (!e.cachedNeverBackfeedType && isBackfeed(be, ctx.grid)) { e.state = State.BLOCKED; return false; }
        if (ctx.service.topologyPaused(now)) { e.state = State.WAITING; return true; }
        // Per-visit freshness gates stay on the validated BE; the capability
        // instance itself comes from the endpoint's invalidation-backed cache.
        if (!e.cachedSimpleNotExcluded && excludedVisit(be, e.face)) { e.state = State.BLOCKED; return false; }
        IEnergyStorage target = cachedEnergyTarget(e, level);
        if (target == null || !target.canReceive()) { e.state = State.BLOCKED; return false; }
        long demand;
        e.access.target = target;
        try { demand = WirelessEnergyDistributor.simulateNormalDemand(e.access); }
        finally { e.access.target = null; }
        if (demand == 0 || be.isRemoved() || !e.registered
                || ctx.controller.getMainNode().getGrid() != ctx.grid) { e.state = State.BLOCKED; return false; }
        // Allocate fixed identity before dispatch allocates the larger histories.
        if (e.telemetryKey == null) e.telemetry();
        if (ctx.pending.isEmpty()) batches.add(ctx);
        var pending = pendingScratch[pendingCount++];
        pending.prepare(e, f, level, chunk, be, target, demand,
                manager.getAccessStateVersion(), f.getAccessVersion());
        ctx.pending.add(pending);
        e.state = State.WAITING;
        ctx.totalDemand = saturatingAdd(ctx.totalDemand, demand);
        return false;
    }

    private boolean dispatchBatches(@Nullable WirelessFrequencyManager manager, WirelessEnergyWorkBudget work, long now) {
        boolean anyDelivered = false;
        for (var ctx : batches) {
            if (!work.canDispatch()) break;
            try {
                if (dispatchBatch(manager, ctx, work, now)) {
                    anyDelivered = true;
                }
            } catch (RuntimeException ex) {
                faultContext(ctx, ex);
            }
        }
        return anyDelivered;
    }

    private boolean dispatchBatch(@Nullable WirelessFrequencyManager manager, DispatchContext ctx,
                                  WirelessEnergyWorkBudget work, long now) {
        var feKey = AppFluxBridge.FE_KEY;
        long reserve = saturatingAdd(WirelessEnergySettings.reserveFe.get(), ctx.maintenanceReserveFe(now));
        long available = ctx.guarded.extract(feKey, saturatingAdd(ctx.totalDemand, reserve),
                Actionable.SIMULATE, ctx.source);
        long fromNetwork = Math.max(0, available - reserve);
        long budget = Math.min(Long.MAX_VALUE - fromNetwork, ctx.escrow.available()) + fromNetwork;
        long requested = Math.min(ctx.totalDemand, budget);
        ctx.activeManager = manager;
        ctx.activeWork = work;
        ctx.activeNow = now;
        ctx.activeAnyDelivered = false;
        try {
            WirelessEnergyDistributor.dispatchNormalBatch(ctx.buffer, ctx.source, requested, ctx);
        } finally {
            // Never refund through an inventory captured from an obsolete grid.
            if (ctx.controller.getMainNode().getGrid() == ctx.grid) {
                ctx.buffer.endBatch(feKey, ctx.source);
            }
            ctx.activeManager = null;
            ctx.activeWork = null;
        }
        return ctx.activeAnyDelivered;
    }

    /** The shared NORMAL sender asks the host to validate its prepared target before each receipt. */
    private @Nullable TargetAccess resolvePending(@Nullable WirelessFrequencyManager manager, DispatchContext ctx, Pending p) {
        var e = p.endpoint;
        // ME callbacks may replace/unload a target, revoke access, or move the controller into a new grid.
        if (p.blockEntity.isRemoved() || !e.registered || p.revision != e.revision
                || ctx.controller.getMainNode().getGrid() != ctx.grid
                || ctx.controller.getFrequencyId() != e.frequency
                || manager == null
                || e.chunkUnloaded
                || !p.chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)) {
            return null;
        }
        if (manager.getAccessStateVersion() != p.managerAccessVersion
                || p.frequency.getAccessVersion() != p.frequencyAccessVersion) {
            if (manager.getFrequency(e.frequency) != p.frequency
                    || !p.frequency.getPlayerAccess(e.actor).canUse()) {
                return null;
            }
        }
        var cache = e.capabilityCache;
        if (cache == null || e.capabilityOwner != p.blockEntity || cache.orElse(null) != p.target) {
            return null;
        }
        var access = e.access;
        access.target = p.target;
        return access;
    }

    private boolean recordDelivered(DispatchContext ctx, Endpoint e, long delivered, long now) {
        if (delivered > 0) {
            // Equivalent to a keyed meter lookup: the handle is dropped exactly
            // when the meter table's own 1200-tick expiry would evict it.
            var meter = e.telemetryMeter;
            if (!PowerTelemetry.live(meter, now) || e.telemetryMeterOwner != ctx.telemetryMeters) {
                e.telemetryMeter = meter = PowerTelemetry.meterFor(ctx.telemetryMeters, e.telemetry(), now);
                e.telemetryMeterOwner = ctx.telemetryMeters;
            }
            PowerTelemetry.record(meter, delivered, now);
        }
        e.lastDelivered = delivered;
        e.totalDelivered = Math.min(Long.MAX_VALUE - delivered, e.totalDelivered) + delivered;
        e.state = delivered > 0 ? State.ACTIVE : State.BLOCKED;
        return delivered > 0;
    }

    private void faultContext(DispatchContext ctx, RuntimeException ex) {
        for (var p : ctx.pending) fault(p.endpoint, ex);
    }

    private static long saturatingAdd(long a, long b) {
        long r = a + b;
        return ((a ^ r) & (b ^ r)) < 0L ? Long.MAX_VALUE : r;
    }
    static WirelessEnergyEndpoints load(CompoundTag root) {
        var data = new WirelessEnergyEndpoints();
        var list = root.getList("endpoints", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var row = list.getCompound(i);
            var dimension = ResourceLocation.tryParse(row.getString("dimension"));
            var face = Direction.byName(row.getString("face"));
            if (dimension == null || face == null || !row.hasUUID("id") || !row.hasUUID("actor")) continue;
            var location = new Location(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(row.getLong("pos")));
            var e = new Endpoint(row.getUUID("id"), row.getInt("frequency"), location, face, row.getUUID("actor"),
                    row.getString("block"));
            e.totalDelivered = Math.max(0, row.getLong("delivered"));
            e.source = row.getString("source").equals("automatic") ? "automatic" : "manual";
            if (row.getBoolean("faulted")) e.state = State.FAULTED;
            data.endpoints.putIfAbsent(location, e);
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root) {
        var list = new ListTag();
        for (var e : endpoints.values()) {
            var row = new CompoundTag();
            row.putUUID("id", e.id); row.putInt("frequency", e.frequency); row.putUUID("actor", e.actor);
            row.putString("dimension", e.location.dimension().location().toString()); row.putLong("pos", e.location.pos().asLong());
            row.putString("face", e.face.getName()); row.putString("block", e.block);
            row.putString("source", e.source); row.putLong("delivered", e.totalDelivered); row.putBoolean("faulted", e.state == State.FAULTED);
            list.add(row);
        }
        root.put("endpoints", list);
        return root;
    }
}
