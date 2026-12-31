package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcProcessingConfig;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.block.ArcBlankBlock;
import com.moakiee.ae2lt.arc.block.ArcConductorBlock;
import com.moakiee.ae2lt.arc.block.ArcDischargerBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcSensorBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcAxis;
import com.moakiee.ae2lt.arc.engine.ArcBlankState;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcHit;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.engine.ArcMatcher;
import com.moakiee.ae2lt.arc.engine.ArcProgress;
import com.moakiee.ae2lt.arc.recipe.ArcScripts;
import com.moakiee.ae2lt.arc.engine.ArcMatchPlan;
import net.minecraft.core.registries.BuiltInRegistries;
import com.moakiee.ae2lt.arc.engine.ArcRayResult;
import com.moakiee.ae2lt.arc.engine.ArcRayStep;
import com.moakiee.ae2lt.arc.engine.ArcRecipeEvaluator;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.item.ArcAnalyzerBindings;
import com.moakiee.ae2lt.arc.item.ArcAnalyzerItem;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.registry.ModDamageTypes;
import com.moakiee.ae2lt.registry.ModSounds;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dimension-level deterministic Arc Tick manager (ServerTickEvent.Post).
 * Runs strictly on global gameTime % ARC_TICK_INTERVAL == 0 boundaries so all dischargers,
 * sequencers, pistons, and AE2 planes align in phase with zero BlockEntity tick-order dependency.
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class WorldArcTickManager {

    private static final long OWNER_NONE = Long.MAX_VALUE;
    private static final long OWNER_SHORT = Long.MIN_VALUE;

    private static final Map<ResourceKey<Level>, DimensionState> DIMENSIONS = new HashMap<>();
    private static final Map<UUID, BlockPos> PLAYER_LOOKED_POS = new HashMap<>();

    static {
        ArcTopologyHooks.setListener(new ArcTopologyHooks.Listener() {
            @Override
            public void onBlockTopologyChanged(ServerLevel level, BlockPos pos) {
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim != null) {
                    BlockState state = level.getBlockState(pos);
                    dim.challenge.topologyChanged(level, pos, state);
                    dim.invalidateBlockPaths(pos.asLong());
                    dim.markDirtyIfConductiveRelevant(level, pos, state, true);
                }
            }

            @Override
            public void onDischargerControlChanged(ServerLevel level, BlockPos pos) {
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim != null) {
                    dim.challenge.controlChanged(pos.asLong());
                    dim.invalidatePaths(pos.asLong());
                }
            }

            @Override
            public void onDischargerLoaded(ServerLevel level, BlockPos pos) {
                DimensionState dim = getOrCreate(level);
                dim.loadedDischargers.add(pos.asLong());
                dim.topologyDirtyAll = true;
            }

            @Override
            public void onDischargerUnloaded(ServerLevel level, BlockPos pos) {
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim != null) {
                    dim.invalidatePaths(pos.asLong());
                    dim.challenge.unloaded(pos.asLong());
                    dim.loadedDischargers.remove(pos.asLong());
                    dim.lastTraces.remove(pos.asLong());
                    dim.topologyDirtyAll = true;
                }
            }

            @Override
            public void onSequencerLoaded(ServerLevel level, BlockPos pos) {
                getOrCreate(level).loadedSequencers.add(pos.asLong());
            }

            @Override
            public void onSequencerUnloaded(ServerLevel level, BlockPos pos) {
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim != null) {
                    dim.loadedSequencers.remove(pos.asLong());
                }
            }

            @Override
            public void onCatalystAdded(ServerLevel level, BlockPos pos) {
                WorldArcSavedData.get(level).addCatalyst(pos.asLong());
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim != null) dim.challenge.catalystChanged(pos);
            }

            @Override
            public void onCatalystRemoved(ServerLevel level, BlockPos pos) {
                WorldArcSavedData.get(level).removeCatalyst(pos.asLong());
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim != null) dim.challenge.catalystChanged(pos);
            }

            @Override
            public void onBlankRemoved(ServerLevel level, BlockPos pos) {
                long key = pos.asLong();
                WorldArcSavedData.get(level).removeBlankState(key);
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim != null) {
                    dim.lastBlankDiagnostics.remove(key);
                }
            }

            @Override
            public @Nullable BlockPos resolveOwningDischarger(ServerLevel level, BlockPos pos) {
                DimensionState dim = DIMENSIONS.get(level.dimension());
                if (dim == null) {
                    return null;
                }
                dim.ensureTopologyCurrent(level, ArcRecipeIndex.get(level));
                long owner = dim.nodeOwner.getOrDefault(pos.asLong(), OWNER_NONE);
                if (owner == OWNER_NONE || owner == OWNER_SHORT) {
                    return null;
                }
                return BlockPos.of(owner);
            }
        });
    }

    private WorldArcTickManager() {
    }

    private static DimensionState getOrCreate(ServerLevel level) {
        return DIMENSIONS.computeIfAbsent(level.dimension(), k -> new DimensionState());
    }

    public static void forgetSensor(ServerLevel level, BlockPos pos) {
        DimensionState dim = DIMENSIONS.get(level.dimension());
        if (dim != null) dim.litSensors.remove(pos.asLong());
    }

    public static void handleAnalyzerQuery(ServerPlayer player, @Nullable BlockPos lookedPos) {
        if (lookedPos != null
                && player.distanceToSqr(lookedPos.getX() + 0.5, lookedPos.getY() + 0.5, lookedPos.getZ() + 0.5) > 64.0 * 64.0) {
            lookedPos = null;
        }
        if (lookedPos == null) {
            PLAYER_LOOKED_POS.remove(player.getUUID());
        } else {
            PLAYER_LOOKED_POS.put(player.getUUID(), lookedPos);
        }
        if (player.level() instanceof ServerLevel serverLevel) {
            sendAnalyzerSnapshotToPlayer(serverLevel, player);
        }
    }

    /**
     * Explicit single-step entrypoint useful for GameTests and deterministic diagnostics.
     */
    public static void runArcTickNow(ServerLevel level, long arcTick) {
        DimensionState dim = DIMENSIONS.get(level.dimension());
        if (dim != null) {
            dim.stepArcTick(level, arcTick);
        }
    }

    @SubscribeEvent
    public static void onServerTickPost(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int interval = ArcProcessingConfig.arcTickInterval();
        for (ServerLevel level : server.getAllLevels()) {
            DimensionState dim = DIMENSIONS.get(level.dimension());
            if (dim == null) {
                continue;
            }
            long gameTime = level.getGameTime();
            dim.endSequencerPulses(gameTime);
            if (gameTime % interval != 0L) {
                dim.tickActive(level, gameTime);
                continue;
            }
            long arcTick = gameTime / interval;
            dim.stepArcTick(level, arcTick);
        }
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            for (var dim : DIMENSIONS.values()) dim.topologyDirtyAll = true;
        }
    }

    @SubscribeEvent
    public static void onBlockNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            DimensionState dim = DIMENSIONS.get(serverLevel.dimension());
            if (dim != null) {
                dim.challenge.neighborUpdate(event.getPos().asLong(), event.getState());
                dim.markDirtyIfConductiveRelevant(serverLevel, event.getPos(), event.getState(), false);
            }
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        DimensionState dim = DIMENSIONS.get(level.dimension());
        if (dim == null || dim.active.isEmpty()) return;
        var chunk = event.getChunk().getPos();
        for (long key : dim.pathWatches.keySet()) {
            if (chunk.equals(new net.minecraft.world.level.ChunkPos(BlockPos.getX(key) >> 4, BlockPos.getZ(key) >> 4))) dim.invalidatePaths(key);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            DIMENSIONS.remove(serverLevel.dimension());
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYER_LOOKED_POS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        DIMENSIONS.clear();
        PLAYER_LOOKED_POS.clear();
        ArcScripts.reset();
    }

    private static boolean isHoldingAnalyzer(Player player) {
        return player.getMainHandItem().is(ArcRegistration.ARC_ANALYZER.get())
                || player.getOffhandItem().is(ArcRegistration.ARC_ANALYZER.get());
    }

    private static ItemStack getAnalyzerStack(Player player) {
        if (player.getMainHandItem().is(ArcRegistration.ARC_ANALYZER.get())) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().is(ArcRegistration.ARC_ANALYZER.get())) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    private static void sendAnalyzerSnapshotToPlayer(ServerLevel level, ServerPlayer player) {
        ItemStack analyzer = getAnalyzerStack(player);
        if (analyzer.isEmpty()) {
            return;
        }
        DimensionState dim = DIMENSIONS.get(level.dimension());
        long arcTick = level.getGameTime() / ArcProcessingConfig.arcTickInterval();
        ArcRecipeIndex.Snapshot recipes = ArcRecipeIndex.get(level);
        if (dim != null) {
            dim.ensureTopologyCurrent(level, recipes);
        }

        ArcAnalyzerBindings bindings = ArcAnalyzerItem.getBindings(analyzer);
        BlockPos looked = PLAYER_LOOKED_POS.get(player.getUUID());
        boolean boundMode = !bindings.isEmpty();

        List<BlockPos> watchedDischargers = new ArrayList<>(ArcConstants.MAX_ANALYZER_BINDINGS);
        if (boundMode) {
            for (GlobalPos gp : bindings.dischargers()) {
                if (gp.dimension().equals(level.dimension()) && watchedDischargers.size() < ArcConstants.MAX_ANALYZER_BINDINGS) {
                    watchedDischargers.add(gp.pos());
                }
            }
        } else if (looked != null && dim != null && level.isLoaded(looked)) {
            long owner = dim.nodeOwner.getOrDefault(looked.asLong(), OWNER_NONE);
            if (owner != OWNER_NONE && owner != OWNER_SHORT) {
                watchedDischargers.add(BlockPos.of(owner));
            } else if (level.getBlockEntity(looked) instanceof ArcDischargerBlockEntity) {
                watchedDischargers.add(looked);
            }
        }

        List<ArcAnalyzerSnapshotPacket.CircuitSnapshot> circuitSnaps = new ArrayList<>(watchedDischargers.size());
        if (dim != null) {
            for (int i = 0; i < watchedDischargers.size(); i++) {
                BlockPos dPos = watchedDischargers.get(i);
                if (!level.isLoaded(dPos) || !(level.getBlockEntity(dPos) instanceof ArcDischargerBlockEntity be)) {
                    continue;
                }
                long key = dPos.asLong();
                CircuitNetwork net = dim.networks.get(key);
                int matCount = net != null ? net.matrixCount : be.getLastMatrixCount();
                boolean shorted = net != null ? net.shorted : be.isLastShorted();
                CircuitTrace trace = shorted ? null : dim.lastTraces.get(key);
                boolean partial = net != null ? net.partialUnloaded : be.isLastPartialUnloaded();
                circuitSnaps.add(new ArcAnalyzerSnapshotPacket.CircuitSnapshot(
                        i,
                        dPos,
                        be.getEnergy(),
                        be.getEffectiveMaxEnergy(matCount),
                        trace != null && trace.selection().hysteresisLatched(),
                        be.getEffectiveMaxPower(matCount),
                        matCount,
                        be.isArcActive(),
                        be.getLastAge(),
                        be.isInSurge(),
                        shorted,
                        partial,
                        be.getLastStatus(),
                        be.getLastDetailRequired(),
                        be.getLastDetailLimit(),
                        trace == null ? List.of() : trace.snapshots()
                ));
            }
        }

        ArcAnalyzerSnapshotPacket.TargetBlockHint targetHint = buildTargetHint(level, dim, recipes, looked);
        ArcAnalyzerSnapshotPacket.StandHint standHint = null;
        if (looked != null && level.isLoaded(looked)
                && level.getBlockEntity(looked) instanceof com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity stand) {
            var stack = stand.getStackInSlot(0);
            var item = stack.isEmpty() ? "" : stack.getItem().getDescriptionId();
            var hits = dim == null ? null : dim.lastStandHits.get(looked.asLong());
            var summary = hits == null ? "" : hits.stream().limit(8)
                    .map(hit -> hit.axis().name() + hit.length() + (hit.surge() ? "⚡" : ""))
                    .collect(java.util.stream.Collectors.joining(" / "));
            standHint = new ArcAnalyzerSnapshotPacket.StandHint(item.substring(0, Math.min(256, item.length())),
                    stand.finished(), summary);
        }
        PacketDistributor.sendToPlayer(player, new ArcAnalyzerSnapshotPacket(arcTick, boundMode, circuitSnaps, targetHint, standHint));
    }

    private static @Nullable ArcAnalyzerSnapshotPacket.TargetBlockHint buildTargetHint(
            ServerLevel level,
            @Nullable DimensionState dim,
            ArcRecipeIndex.Snapshot recipes,
            @Nullable BlockPos looked
    ) {
        if (looked == null || !level.isLoaded(looked)) {
            return null;
        }
        BlockState state = level.getBlockState(looked);
        Block block = state.getBlock();
        ArcProcessingRecipe recipe = recipes.byInputBlock().get(block);
        if (recipe == null) {
            return null;
        }
        WorldArcSavedData saved = WorldArcSavedData.get(level);
        var raw = saved.getBlankState(looked.asLong());
        var st = recipe.version().equals(raw.version()) ? raw : ArcBlankState.COLD;
        BlankDiag diag = dim != null ? dim.lastBlankDiagnostics.get(looked.asLong()) : null;
        if (diag != null && !diag.version.equals(recipe.version())) diag = null;
        var program = recipe.program();
        var current = st.progress().current(program);
        var stage = program.states().get(current);
        if (stage == null) return null;
        int index = diag != null && current.equals(diag.stage) ? diag.index : st.progress().winner();
        var transition = stage.transitions().stream().filter(t -> t.index() == index).findFirst()
                .orElseGet(() -> stage.transitions().stream().filter(t -> !"scorched".equals(t.next()))
                        .findFirst().orElse(stage.transitions().getFirst()));
        var hold = st.progress().holds().get(transition.index());
        int mask = diag == null ? 0 : diag.axes;
        if (transition.axisHold() > 0) {
            mask = 0;
            if (hold != null) for (var axis : hold.axes()) mask |= axis.axis().bit();
        }
        String ranges = transition.groups().stream().map(g -> g.min() + "–" + g.max())
                .collect(java.util.stream.Collectors.joining(" / "));
        var history = dim != null && state.is(ArcRegistration.CELESTIAL_BLANK.get())
                ? dim.challenge.preview(looked.asLong()) : null;
        var failure = history != null ? history.firstFailure() : null;
        return new ArcAnalyzerSnapshotPacket.TargetBlockHint(
                looked,
                block.getDescriptionId(),
                st.progress().count(),
                transition.ticks(),
                st.idleTicks(),
                stage.maxHold(),
                mask,
                transition.axisHold() > 0,
                transition.groups().size(),
                transition.surge(),
                diag == null ? "" : diag.diagnosticKey,
                hold == null ? 0 : hold.age(),
                transition.axisHold(),
                history == null ? "" : failure == null ? "eligible" : failure.reason(),
                failure == null ? 0 : history.elapsed(failure.tick()),
                failure == null ? BlockPos.ZERO : BlockPos.of(failure.position()),
                current.substring(0, Math.min(64, current.length())),
                ranges,
                diag == null ? "" : diag.selection,
                diag == null ? "" : diag.missingItem,
                diag == null ? null : diag.stand
        );
    }

    private static ArcAnalyzerSnapshotPacket.RaySnapshot toRaySnapshot(ArcRayResult r, boolean fired) {
        StringBuilder directions = new StringBuilder();
        for (ArcRayStep step : r.steps()) {
            if (step.kind() == ArcRayStep.StepKind.DEFLECTOR_ON || step.kind() == ArcRayStep.StepKind.DEFLECTOR_OFF
                    || step.kind() == ArcRayStep.StepKind.PHASE_PRISM) {
                if (!directions.isEmpty()) directions.append(" ");
                directions.append(step.dirIn().name()).append("→").append(step.dirOut().name());
            }
        }
        List<BlockPos> pts = extractPolylinePoints(r);
        return new ArcAnalyzerSnapshotPacket.RaySnapshot(
                r.valid(),
                r.breakdown(),
                r.length(),
                r.resistance(),
                r.coldGapCount(),
                fired ? r.cost() : 0,
                fired,
                directions.toString(),
                r.blockReason(),
                new BlockPos(r.blockedX(), r.blockedY(), r.blockedZ()),
                pts
        );
    }

    private static List<BlockPos> extractPolylinePoints(ArcRayResult r) {
        List<BlockPos> pts = new ArrayList<>(r.steps().size() + 2);
        pts.add(new BlockPos(r.fromX(), r.fromY(), r.fromZ()));
        List<ArcRayStep> steps = r.steps();
        for (int i = 0, n = steps.size(); i < n; i++) {
            ArcRayStep s = steps.get(i);
            if (s.dirIn() != s.dirOut()) {
                pts.add(new BlockPos(s.x(), s.y(), s.z()));
            }
        }
        if (r.valid()) {
            pts.add(new BlockPos(r.toX(), r.toY(), r.toZ()));
        } else if (!steps.isEmpty()) {
            ArcRayStep last = steps.get(steps.size() - 1);
            pts.add(new BlockPos(last.x(), last.y(), last.z()));
        } else {
            pts.add(new BlockPos(r.blockedX(), r.blockedY(), r.blockedZ()));
        }
        return pts;
    }

    private record BlankDiag(String version, String stage, int index, String diagnosticKey, int axes,
                             String selection, String missingItem, BlockPos stand) {
        static BlankDiag describe(ArcProcessingRecipe recipe, ArcProgress before, ArcMatchPlan plan,
                                  ArcMaterialLedger ledger, List<ArcHit> hits, boolean rejected) {
            var stage = before.current(recipe.program());
            var reason = plan.reason();
            var t = plan.winner();
            if (t == null && stage != null) {
                for (var candidate : recipe.program().states().get(stage).transitions()) {
                    if (plan.rejected().get(candidate.index()) == reason
                            || reason == ArcMatchPlan.Reason.HOLDING && plan.progress().holds().containsKey(candidate.index())) {
                        t = candidate;
                        break;
                    }
                }
            }
            var selection = plan.winner() == null ? "" : "#" + (t.index() + 1) + "  P" + t.priority()
                    + (plan.scored() > 0 ? "  MSE " + plan.squares() + "/" + plan.scored() : "");
            String key = rejected ? "rejected" : switch (reason) {
                case MATCH, COUNTING, IDLE -> "";
                default -> reason.name().toLowerCase(java.util.Locale.ROOT);
            };
            var shortage = reason == ArcMatchPlan.Reason.MATERIAL ? ledger.shortage(t) : null;
            String item = shortage == null ? "" : BuiltInRegistries.ITEM.getValue(shortage.column().input()).getDescriptionId();
            int axes = 0;
            if (t != null) for (var hit : hits) {
                if ((!t.surge() || hit.surge()) && t.groups().stream().anyMatch(g -> g.accepts(hit.length())))
                    axes |= hit.axis().bit();
            }
            return new BlankDiag(recipe.version(), stage, t == null ? -1 : t.index(),
                    key.isEmpty() ? "" : "hud.ae2lt.arc.match." + key, axes, selection,
                    item.substring(0, Math.min(256, item.length())),
                    shortage == null || shortage.position() == null ? null : BlockPos.of(shortage.position()));
        }
    }

    private record Work(BlockPos pos, BlockState state, ArcProcessingRecipe recipe, List<ArcHit> hits) {}

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            getOrCreate(level).savedWork = WorldArcSavedData.get(level);
        }
    }

    public static void blockChanged(ServerLevel level, BlockPos pos, BlockState previous, BlockState state) {
        if (!level.getServer().isSameThread()) return;
        DimensionState dim = DIMENSIONS.get(level.dimension());
        if (dim == null) return;
        long key = pos.asLong();
        boolean replaced = previous.getBlock() != state.getBlock();
        if (replaced) {
            dim.challenge.blockReplaced(key);
            dim.invalidateBlockPaths(key);
            cancelWork(level, pos);
        }
        if (dim.loadedDischargers.isEmpty()) return;
        var before = WorldArcMediumClassifier.taggedBehavior(previous);
        var after = WorldArcMediumClassifier.taggedBehavior(state);
        if (before == null && after == null) return;
        if (!replaced && before == after && (after != ArcProductBehavior.PHASE_PRISM
                || WorldArcMediumClassifier.phaseKind(previous) == WorldArcMediumClassifier.phaseKind(state))) return;
        var inputs = ArcRecipeIndex.get(level).byInputBlock();
        if (inputs.containsKey(previous.getBlock())) before = null;
        if (inputs.containsKey(state.getBlock())) after = null;
        if (before == null && after == null) return;
        dim.challenge.topologyChanged(level, pos, state);
        if (before == ArcProductBehavior.CONDUCTOR_BRIDGE || after == ArcProductBehavior.CONDUCTOR_BRIDGE) {
            dim.markDirtyNear(pos);
        }
        if (before == ArcProductBehavior.IONIZING_CATALYST || after == ArcProductBehavior.IONIZING_CATALYST) {
            dim.challenge.catalystChanged(pos);
        }
        if (!replaced) dim.invalidateBlockPaths(key);
    }

    public static void cancelWork(ServerLevel level, BlockPos pos) {
        var dim = DIMENSIONS.get(level.dimension());
        if (dim == null || !level.getServer().isSameThread()) return;
        long key = pos.asLong();
        dim.lastStandHits.remove(key);
        dim.lastBlankDiagnostics.remove(key);
        dim.pending.remove(key);
        dim.active.remove(key);
        if (dim.savedWork != null) dim.savedWork.removeBlankState(key);
    }

    // Conductive products can trigger a topology rebuild between settlement and the HUD query.
    record CircuitTrace(List<ArcRayResult> rays, ArcRouteSelector.SelectionResult selection) {
        List<ArcAnalyzerSnapshotPacket.RaySnapshot> snapshots() {
            int limit = Math.min(rays.size(), ArcAnalyzerSnapshotPacket.MAX_RAYS);
            var result = new ArrayList<ArcAnalyzerSnapshotPacket.RaySnapshot>(limit);
            if (selection.status() == ArcRouteSelector.CircuitStatus.FOREIGN_OBSTRUCTION) {
                for (ArcRayResult ray : rays) {
                    if (ray.blockReason() == ArcBlockReason.FOREIGN_OBSTRUCTION) {
                        result.add(toRaySnapshot(ray, false));
                        if (result.size() == limit) return result;
                    }
                }
            }
            // The HUD shows only the first two paths. Preserve paid branches before trimming.
            for (ArcRayResult ray : selection.firedPaths()) {
                if (result.size() == limit) return result;
                result.add(toRaySnapshot(ray, true));
            }
            for (ArcRayResult ray : rays) {
                if (result.size() == limit) break;
                if (selection.status() == ArcRouteSelector.CircuitStatus.FOREIGN_OBSTRUCTION
                        && ray.blockReason() == ArcBlockReason.FOREIGN_OBSTRUCTION) continue;
                if (!selection.firedPaths().contains(ray)) result.add(toRaySnapshot(ray, false));
            }
            return result;
        }
    }

    private static final class CircuitNetwork {
        final long dischargerPosLong;
        final LongOpenHashSet nodes = new LongOpenHashSet();
        final List<BlockPos> posElectrodes = new ArrayList<>();
        List<ArcRayResult> rays = List.of();
        int matrixCount;
        @Nullable BlockPos enhancement;
        boolean shorted;
        boolean partialUnloaded;
        boolean dirty = true;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        CircuitNetwork(long dischargerPosLong) {
            this.dischargerPosLong = dischargerPosLong;
        }

        void expandBounds(int x, int y, int z) {
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (z < minZ) minZ = z;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
            if (z > maxZ) maxZ = z;
        }

        boolean nearBounds(int x, int y, int z) {
            if (minX > maxX) return true;
            return x >= minX - 1 && x <= maxX + 1
                    && y >= minY - 1 && y <= maxY + 1
                    && z >= minZ - 1 && z <= maxZ + 1;
        }
    }

    private static final class DimensionState {
        final StaticArcChallenge challenge = new StaticArcChallenge();
        final LongOpenHashSet loadedDischargers = new LongOpenHashSet();
        final LongOpenHashSet loadedSequencers = new LongOpenHashSet();
        final List<ArcSequencerBlockEntity> pulsingSequencers = new ArrayList<>();
        long pulseStartGameTime;
        final LongOpenHashSet litSensors = new LongOpenHashSet();
        final Long2ByteOpenHashMap sensorReadings = new Long2ByteOpenHashMap();
        final Long2ObjectOpenHashMap<CircuitNetwork> networks = new Long2ObjectOpenHashMap<>();
        final Long2LongOpenHashMap nodeOwner = new Long2LongOpenHashMap();
        final LongOpenHashSet arcIonized = new LongOpenHashSet();
        final Long2ObjectOpenHashMap<CircuitTrace> lastTraces = new Long2ObjectOpenHashMap<>();
        private void conflict(WorldArcSavedData saved, long key, ArcProcessingRecipe recipe, ArcBlankState before,
                              ArcMatchPlan plan, ArcMaterialLedger ledger, List<ArcHit> hits) {
            if (recipe.program().pureScript()) return;
            var failed = ArcMatcher.conflict(recipe.program(), before.progress(), plan);
            var state = ArcBlankState.of(recipe.program(), failed.progress(), recipe.version());
            if (recipe.program().scripted()) state = state.withScript(recipe.version(), before.scriptState(),
                    before.lastBeat(), before.last(), false);
            saved.setBlankState(key, state);
            lastBlankDiagnostics.put(key, BlankDiag.describe(recipe, before.progress(), failed, ledger, hits, false));
        }

        final Long2ObjectOpenHashMap<List<ArcHit>> lastStandHits = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<BlankDiag> lastBlankDiagnostics = new Long2ObjectOpenHashMap<>();

        // Reusable zero-GC scratch structures for raycasting and BFS
        final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();
        final WorldArcMediumClassifier.ProbeResult scratchProbe = new WorldArcMediumClassifier.ProbeResult();
        final Long2ByteOpenHashMap scratchVisitedAxis = new Long2ByteOpenHashMap();
        final LongArrayFIFOQueue scratchBfsQueue = new LongArrayFIFOQueue();

        boolean topologyDirtyAll = true;
        private ArcRecipeIndex.Snapshot topologyRecipes;
        private final BlockPos.MutableBlockPos catalystProbe = new BlockPos.MutableBlockPos();
        private boolean taggedCatalysts;
        private record Active(Work work, String last, ArcMaterialLedger ledger, UUID generation) {}
        final Map<Long, Active> active = new java.util.TreeMap<>();
        final Map<Long, Set<Long>> pathWatches = new HashMap<>();
        final Set<Long> broken = new HashSet<>();
        final Map<String, Long> lastError = new HashMap<>();
        long lastUpdate = Long.MIN_VALUE;
        WorldArcSavedData savedWork;
        final Map<Long, Work> pending = new java.util.TreeMap<>();
        long lastSettledArcTick = Long.MIN_VALUE;

        DimensionState() {
            nodeOwner.defaultReturnValue(OWNER_NONE);
            scratchVisitedAxis.defaultReturnValue((byte) 0);
        }

        void markDirtyIfConductiveRelevant(
                ServerLevel level, BlockPos pos, BlockState newState, boolean allowConductiveSwap
        ) {
            if (topologyDirtyAll || loadedDischargers.isEmpty()) {
                return;
            }
            long posLong = pos.asLong();
            boolean wasNode = nodeOwner.containsKey(posLong);
            ArcRecipeIndex.Snapshot recipes = ArcRecipeIndex.get(level);
            BlockState effective = newState.is(net.minecraft.world.level.block.Blocks.MOVING_PISTON)
                    ? WorldArcMediumClassifier.resolveEffectiveState(level, pos)
                    : newState;
            boolean isNowConductive = WorldArcMediumClassifier.isConductiveState(effective, recipes);
            if (!wasNode && !isNowConductive) {
                // Non-conductive update (redstone, sequencer, prism, blank/T2-T5) cannot alter conductive topology
                return;
            }
            if (!allowConductiveSwap && wasNode && isNowConductive) {
                // NeighborNotify from an already-owned conductive block toggling pure visual state (POWERED/SURGE/ACTIVE)
                return;
            }
            markDirtyNear(pos);
        }

        void markDirtyNear(BlockPos pos) {
            if (topologyDirtyAll) {
                return;
            }
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            for (CircuitNetwork net : networks.values()) {
                if (!net.dirty && net.nearBounds(x, y, z)) {
                    net.dirty = true;
                    // Marking any network dirty triggers a clean merged rebuild so cross-circuit shorts are always exact
                    topologyDirtyAll = true;
                    return;
                }
            }
        }

        void ensureTopologyCurrent(ServerLevel level, ArcRecipeIndex.Snapshot recipes) {
            if (!topologyDirtyAll && topologyRecipes == recipes) {
                return;
            }
            rebuildAllNetworks(level, recipes);
            topologyRecipes = recipes;
            taggedCatalysts = BuiltInRegistries.BLOCK.getTagOrEmpty(WorldArcMediumClassifier.CATALYST).iterator().hasNext();
            topologyDirtyAll = false;
        }

        private void rebuildAllNetworks(ServerLevel level, ArcRecipeIndex.Snapshot recipes) {
            networks.clear();
            nodeOwner.clear();
            if (loadedDischargers.isEmpty()) {
                return;
            }

            int maxNodes = ArcProcessingConfig.maxNetworkNodes();
            LongOpenHashSet globallyVisited = new LongOpenHashSet();
            long[] sortedDischargers = loadedDischargers.toLongArray();
            Arrays.sort(sortedDischargers);

            for (long dLong : sortedDischargers) {
                if (globallyVisited.contains(dLong)) {
                    continue;
                }
                scratchPos.set(dLong);
                if (!level.isLoaded(scratchPos) || !(level.getBlockEntity(scratchPos) instanceof ArcDischargerBlockEntity)) {
                    continue;
                }

                // BFS from this discharger across all 6-adjacent conductive blocks
                scratchBfsQueue.clear();
                scratchBfsQueue.enqueue(dLong);
                globallyVisited.add(dLong);

                LongOpenHashSet compNodes = new LongOpenHashSet();
                LongOpenHashSet foundDischargers = new LongOpenHashSet();
                List<BlockPos> posElectrodes = new ArrayList<>();
                int matrixCount = 0;
                BlockPos enhancement = null;
                boolean partialUnloaded = false;
                int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
                int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

                while (!scratchBfsQueue.isEmpty() && compNodes.size() < maxNodes) {
                    long cur = scratchBfsQueue.dequeueLong();
                    compNodes.add(cur);
                    int cx = BlockPos.getX(cur);
                    int cy = BlockPos.getY(cur);
                    int cz = BlockPos.getZ(cur);
                    if (cx < minX) minX = cx;
                    if (cy < minY) minY = cy;
                    if (cz < minZ) minZ = cz;
                    if (cx > maxX) maxX = cx;
                    if (cy > maxY) maxY = cy;
                    if (cz > maxZ) maxZ = cz;

                    scratchPos.set(cx, cy, cz);
                    BlockState st = WorldArcMediumClassifier.resolveEffectiveState(level, scratchPos);
                    Block blk = st.getBlock();
                    if (blk == ArcRegistration.ARC_DISCHARGER.get()) {
                        foundDischargers.add(cur);
                    } else if (blk instanceof ArcElectrodeBlock electrode && electrode.isPositive()) {
                        posElectrodes.add(new BlockPos(cx, cy, cz));
                        if (enhancement == null && blk == ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get()) {
                            enhancement = scratchPos.immutable();
                        }
                    } else if (blk == ArcRegistration.INSTANT_DISCHARGE_MATRIX.get()) {
                        matrixCount++;
                        if (enhancement == null) enhancement = scratchPos.immutable();
                    }

                    for (ArcDirection d : ArcDirection.VALUES) {
                        int nx = cx + d.dx(), ny = cy + d.dy(), nz = cz + d.dz();
                        scratchPos.set(nx, ny, nz);
                        if (!level.isLoaded(scratchPos)) {
                            partialUnloaded = true;
                            continue;
                        }
                        long nLong = BlockPos.asLong(nx, ny, nz);
                        if (globallyVisited.contains(nLong)) {
                            continue;
                        }
                        if (WorldArcMediumClassifier.isConductive(level, scratchPos, recipes)) {
                            globallyVisited.add(nLong);
                            scratchBfsQueue.enqueue(nLong);
                        }
                    }
                }

                boolean shorted = foundDischargers.size() > 1;
                long ownerValue = shorted ? OWNER_SHORT : dLong;
                LongIterator nodeIt = compNodes.iterator();
                while (nodeIt.hasNext()) {
                    nodeOwner.put(nodeIt.nextLong(), ownerValue);
                }

                LongIterator genIt = foundDischargers.iterator();
                while (genIt.hasNext()) {
                    long genLong = genIt.nextLong();
                    CircuitNetwork net = new CircuitNetwork(genLong);
                    net.nodes.addAll(compNodes);
                    if (!shorted) {
                        net.posElectrodes.addAll(posElectrodes);
                        net.matrixCount = matrixCount;
                        net.enhancement = enhancement;
                    }
                    net.shorted = shorted;
                    net.partialUnloaded = partialUnloaded;
                    net.dirty = false;
                    net.minX = minX; net.minY = minY; net.minZ = minZ;
                    net.maxX = maxX; net.maxY = maxY; net.maxZ = maxZ;
                    networks.put(genLong, net);
                }
            }
        }

        private boolean discoverCatalyst(ServerLevel level, BlockPos pos, ArcRecipeIndex.Snapshot recipes) {
            for (var direction : ArcDirection.VALUES) {
                catalystProbe.setWithOffset(pos, direction.toMcDirection());
                if (!level.isLoaded(catalystProbe)) continue;
                var neighbor = WorldArcMediumClassifier.resolveEffectiveState(level, catalystProbe);
                if (WorldArcMediumClassifier.isCatalyst(neighbor, recipes)) {
                    WorldArcSavedData.get(level).addCatalyst(catalystProbe.asLong());
                    return true;
                }
            }
            return false;
        }

        LongOpenHashSet buildEffectiveIonized(ServerLevel level, ArcRecipeIndex.Snapshot recipes) {
            LongOpenHashSet eff = new LongOpenHashSet(arcIonized);
            WorldArcSavedData saved = WorldArcSavedData.get(level);
            if (saved.catalystPositions().isEmpty()) {
                return eff;
            }
            LongOpenHashSet stale = null;
            LongIterator it = saved.catalystPositions().iterator();
            while (it.hasNext()) {
                long cLong = it.nextLong();
                scratchPos.set(cLong);
                if (!level.isLoaded(scratchPos)) {
                    continue; // Never synchronously load chunks
                }
                BlockState st = WorldArcMediumClassifier.resolveEffectiveState(level, scratchPos);
                if (!WorldArcMediumClassifier.isCatalyst(st, recipes)) {
                    if (WorldArcMediumClassifier.behavior(st, null) == ArcProductBehavior.IONIZING_CATALYST) continue;
                    if (stale == null) stale = new LongOpenHashSet();
                    stale.add(cLong);
                    continue;
                }
                eff.add(cLong);
                int cx = BlockPos.getX(cLong), cy = BlockPos.getY(cLong), cz = BlockPos.getZ(cLong);
                for (ArcDirection d : ArcDirection.VALUES) {
                    int nx = cx + d.dx(), ny = cy + d.dy(), nz = cz + d.dz();
                    scratchPos.set(nx, ny, nz);
                    if (level.isLoaded(scratchPos)) {
                        eff.add(BlockPos.asLong(nx, ny, nz));
                    }
                }
            }
            if (stale != null) {
                LongIterator rm = stale.iterator();
                while (rm.hasNext()) {
                    saved.removeCatalyst(rm.nextLong());
                }
            }
            return eff;
        }

        List<ArcRayResult> traceAllElectrodes(
                ServerLevel level,
                CircuitNetwork net,
                ArcRecipeIndex.Snapshot recipes,
                LongOpenHashSet effectiveIonized
        ) {
            List<ArcRayResult> results = new ArrayList<>(net.posElectrodes.size());
            for (BlockPos pos : net.posElectrodes) {
                if (!level.isLoaded(pos)) continue;
                BlockState st = level.getBlockState(pos);
                if (!(st.getBlock() instanceof ArcElectrodeBlock electrode) || !electrode.isPositive()) continue;
                ArcDirection dir = ArcDirection.fromMcDirection(st.getValue(ArcElectrodeBlock.FACING));
                results.add(traceSingleRay(level, pos, dir, net.dischargerPosLong, recipes, effectiveIonized,
                        st.is(ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get())));
            }
            return results;
        }

        ArcRayResult traceSingleRay(
                ServerLevel level,
                BlockPos startPos,
                ArcDirection startDir,
                long circuitKey,
                ArcRecipeIndex.Snapshot recipes,
                LongOpenHashSet effectiveIonized,
                boolean breakdown
        ) {
            int sx = startPos.getX(), sy = startPos.getY(), sz = startPos.getZ();
            int cx = sx, cy = sy, cz = sz;
            ArcDirection dir = startDir;
            int bounces = 0;
            List<ArcRayStep> steps = new ArrayList<>(16);
            scratchVisitedAxis.clear();

            for (int stepIdx = 0; stepIdx < ArcConstants.MAX_RAY_STEPS; stepIdx++) {
                cx += dir.dx();
                cy += dir.dy();
                cz += dir.dz();
                scratchPos.set(cx, cy, cz);

                if (cy < level.getMinY() || cy >= level.getMaxY() + 1) {
                    return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                            cx - dir.dx(), cy - dir.dy(), cz - dir.dz(), ArcBlockReason.OUT_OF_BOUNDS);
                }
                if (!level.isLoaded(scratchPos)) {
                    return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                            cx, cy, cz, ArcBlockReason.UNLOADED_CHUNK);
                }

                long cellLong = BlockPos.asLong(cx, cy, cz);
                BlockState rawState = level.getBlockState(scratchPos);
                boolean isIon = effectiveIonized.contains(cellLong) || taggedCatalysts
                        && (WorldArcMediumClassifier.isCatalyst(rawState, recipes) || discoverCatalyst(level, scratchPos, recipes));
                WorldArcMediumClassifier.classify(level, scratchPos, rawState, recipes, isIon, scratchProbe);

                switch (scratchProbe.type) {
                    case BLOCKED -> {
                        return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                                cx, cy, cz, scratchProbe.blockReason);
                    }
                    case NEGATIVE_ELECTRODE -> {
                        long negOwner = nodeOwner.getOrDefault(cellLong, OWNER_NONE);
                        if (negOwner == circuitKey && scratchProbe.negFacing == dir.opposite() && !steps.isEmpty()) {
                            return ArcRayResult.open(circuitKey, sx, sy, sz, startDir,
                                    cx, cy, cz, scratchProbe.negFacing, steps, breakdown);
                        }
                        ArcBlockReason reason = negOwner == OWNER_NONE ? ArcBlockReason.NEG_UNPOWERED
                                : negOwner == OWNER_SHORT ? ArcBlockReason.NEG_SHORTED
                                : negOwner != circuitKey ? ArcBlockReason.NEG_OTHER_CIRCUIT
                                : scratchProbe.negFacing != dir.opposite() ? ArcBlockReason.NEG_WRONG_FACING
                                : ArcBlockReason.ZERO_LENGTH_GAP;
                        return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps, cx, cy, cz, reason);
                    }
                    case PRISM -> {
                        if (bounces >= ArcConstants.MAX_PRISM_BOUNCES) {
                            return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                                    cx, cy, cz, ArcBlockReason.MAX_PRISM_BOUNCES);
                        }
                        ArcPrismKind pk = scratchProbe.prismKind;
                        ArcDirection outDir = pk != null ? pk.reflect(dir) : null;
                        if (outDir == null) {
                            return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                                    cx, cy, cz, scratchProbe.phasePrism
                                            ? ArcBlockReason.PHASE_PRISM_SIDE_BLOCKED
                                            : ArcBlockReason.PRISM_SIDE_BLOCKED);
                        }
                        steps.add(new ArcRayStep(cx, cy, cz, dir, outDir, dir.axis(),
                                scratchProbe.stepKind, pk, false, scratchProbe.resistance, scratchProbe.coldGap));
                        dir = outDir;
                        bounces++;
                    }
                    case PASS_THROUGH -> {
                        byte prevMask = scratchVisitedAxis.get(cellLong);
                        byte axisBit = (byte) dir.axis().bit();
                        if ((prevMask & axisBit) != 0) {
                            return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                                    cx, cy, cz, ArcBlockReason.COAXIAL_SELF_LOOP);
                        }
                        scratchVisitedAxis.put(cellLong, (byte) (prevMask | axisBit));
                        if (scratchProbe.stepKind == ArcRayStep.StepKind.DEFLECTOR_ON
                                || scratchProbe.stepKind == ArcRayStep.StepKind.DEFLECTOR_OFF) {
                            if (scratchProbe.prismKind != null && ++bounces > ArcConstants.MAX_PRISM_BOUNCES) {
                                return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                                        cx, cy, cz, ArcBlockReason.MAX_PRISM_BOUNCES);
                            }
                            ArcRayStep step = ArcRayStep.deflector(cx, cy, cz, dir, scratchProbe.prismKind, isIon);
                            if (step == null) {
                                return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                                        cx, cy, cz, ArcBlockReason.DEFLECTOR_SIDE_BLOCKED);
                            }
                            steps.add(step);
                            dir = step.dirOut();
                        } else {
                            steps.add(new ArcRayStep(cx, cy, cz, dir, dir, dir.axis(),
                                    scratchProbe.stepKind, null, isIon, scratchProbe.resistance, scratchProbe.coldGap));
                        }
                    }
                }
            }

            return ArcRayResult.blocked(circuitKey, sx, sy, sz, startDir, steps,
                    cx, cy, cz, ArcBlockReason.MAX_RAY_STEPS);
        }

        void endSequencerPulses(long gameTime) {
            if (pulsingSequencers.isEmpty() || pulseStartGameTime == gameTime) return;
            for (ArcSequencerBlockEntity sequencer : pulsingSequencers) {
                if (!sequencer.isRemoved()) sequencer.endPulse();
            }
            pulsingSequencers.clear();
        }

        private void invalidateBlockPaths(long key) {
            if (!challenge.isTransforming(key)) invalidatePaths(key);
        }

        private void invalidatePaths(long key) {
            if (pathWatches.isEmpty()) return;
            var paths = pathWatches.get(key);
            if (paths != null) broken.addAll(paths);
            long owner = nodeOwner.get(key);
            if (owner != OWNER_NONE && owner != OWNER_SHORT && owner != key) {
                var circuit = pathWatches.get(owner);
                if (circuit != null) broken.addAll(circuit);
            }
        }

        private void scriptError(ServerLevel level, Work work, RuntimeException error) {
            var id = work.recipe().id().toString();
            var pos = work.pos();
            if (level.getGameTime() - lastError.getOrDefault(id, -200L) >= 200) {
                com.mojang.logging.LogUtils.getLogger().error("Arc recipe {} in {} at {} failed", id, level.dimension().identifier(), pos, error);
                lastError.put(id, level.getGameTime());
            }
            savedWork.removeBlankState(pos.asLong());
            active.remove(pos.asLong());
        }

        private void tickActive(ServerLevel level, long time) {
            if (active.isEmpty() || lastUpdate == time) return;
            lastUpdate = time;
            for (var task : List.copyOf(active.values())) {
                var work = task.work();
                var pos = work.pos();
                long key = pos.asLong();
                if (active.get(key) != task) continue;
                if (task.generation() != ArcScripts.generation() || !level.isLoaded(pos)
                        || !level.getBlockState(pos).is(work.state().getBlock())) {
                    active.remove(key);
                    continue;
                }
                var live = work.hits().stream().filter(h -> !broken.contains(h.path()) && task.ledger().active(h)).toList();
                if (live.isEmpty()) {
                    active.remove(key);
                    continue;
                }
                var before = savedWork.getBlankState(key);
                try {
                    var data = new ArcCallbackScope(task.ledger(), live).call(work.recipe().program().onTick(),
                            before.scriptState(), null, task.last(), null, null);
                    if (active.get(key) == task) savedWork.setBlankState(key, before.withScript(before.version(),
                            data.toString(), before.lastBeat(), before.last(), before.pureScript()));
                } catch (RuntimeException ex) {
                    scriptError(level, work, ex);
                }
            }
        }

        private boolean valid(ServerLevel level, Work work) {
            BlockPos pos = work.pos();
            if (pending.get(pos.asLong()) != work || !level.isLoaded(pos) || level.getBlockState(pos) != work.state()
                    || !level.getWorldBorder().isWithinBounds(pos)) return false;
            for (var hit : work.hits()) {
                var source = BlockPos.of(hit.circuitKey());
                if (!level.isLoaded(source) || !(level.getBlockEntity(source) instanceof ArcDischargerBlockEntity be)) return false;
                var owner = be.getPlacedBy() == null ? null : level.getServer().getPlayerList().getPlayer(be.getPlacedBy());
                if (owner != null && !level.mayInteract(owner, pos)) return false;
            }
            return true;
        }

        private void settle(ServerLevel level, WorldArcSavedData saved, Work work, List<BlockPos> formed,
                            ArcMaterialLedger ledger, ArcRecipeIndex.Snapshot recipes) {
            var pos = work.pos();
            long key = pos.asLong();
            var recipe = work.recipe();
            var p = recipe.program();
            var hits = work.hits();
            var before = saved.getBlankState(key);
            if (!before.isCold() && !recipe.version().equals(before.version())) {
                com.mojang.logging.LogUtils.getLogger().info("Discarding changed arc definition {} at {}", recipe.id(), pos);
                saved.removeBlankState(key);
                before = ArcBlankState.COLD;
                if (hits.isEmpty()) return;
            }
            if (p.pureScript() && hits.isEmpty()) return;
            long beat = lastSettledArcTick;
            String last = before.lastBeat() == beat - 1 ? before.last() : null;
            String state = before.scriptState();
            boolean ticking = p.onTick() != null && !hits.isEmpty();
            if (ticking) {
                state = new ArcCallbackScope(ledger, hits).call(p.onTick(), state, null, last, null, null).toString();
                if (!valid(level, work)) return;
            }
            var initial = p.pureScript()
                    ? new ArcMatchPlan(null, hits, List.of(), 0, 0, ArcProgress.START, null, ArcMatchPlan.Reason.MATCH, Map.of())
                    : ArcMatcher.select(p, before.progress(), hits, ledger.initial);
            var checked = ArcMatcher.recheck(before.progress(), hits, initial, ledger.live);
            var plan = checked != null ? checked : ArcMatcher.conflict(p, before.progress(), initial);
            var allocation = plan.ready() ? plan.materials() : List.<ArcMatchPlan.Assignment>of();
            var target = plan.target();
            var hook = p.pureScript() ? p.scriptCommit() : plan.ready() ? plan.winner().onCommit() : null;
            Boolean matched = p.pureScript() || hits.isEmpty() ? null : Boolean.valueOf(initial.matched());
            var selected = checked == null ? initial.hits() : checked.hits();
            boolean consume = true, reject = false, reset = false, explicit = false;
            net.minecraft.resources.Identifier outputId = null;
            if (hook != null) {
                ledger.reserve(allocation);
                try {
                    var response = new ArcCallbackScope(ledger, selected).call(hook, state, matched, last, level, pos);
                    if (!valid(level, work)) {
                        saved.removeBlankState(key);
                        return;
                    }
                    var d = ArcCallbackScope.Decision.parse(p, state, target, response);
                    reject = d.reject();
                    reset = d.reset();
                    consume = d.consume();
                    state = d.state();
                    target = d.target();
                    explicit = d.explicitTarget();
                    outputId = d.output();
                } finally {
                    ledger.release();
                }
                if (reject || reset) allocation = List.of();
            }
            var progress = reset ? ArcProgress.START : reject ? ArcMatcher.reject(plan)
                    : ArcMatcher.advance(p, before.progress(), plan, target);
            var next = ArcBlankState.of(p, progress, recipe.version());
            var resultId = target == null ? outputId : p.results().get(target);
            boolean ended = reset || resultId != null || !reject && target == null && (p.pureScript() ? explicit : plan.ready());
            if (p.scripted() && !ended) {
                next = next.withScript(recipe.version(), state, beat, ArcCallbackScope.summary(selected, matched), p.pureScript());
            }
            var product = resultId == null ? null : BuiltInRegistries.BLOCK.getValue(resultId);
            var medium = product == null ? null : WorldArcMediumClassifier.behavior(product.defaultBlockState(), recipes);
            boolean scorched = product instanceof com.moakiee.ae2lt.arc.block.ArcScorchedBlock;
            var out = ArcRecipeEvaluator.describe(before, next, hits, plan, product != null, scorched,
                    medium == ArcProductBehavior.PHASE_PRISM);
            challenge.evaluate(key, before.isCold(), hits, out);
            int axes = ArcRecipeEvaluator.axes(hits, ArcConstants.LONG_ARC_MIN_LENGTH);
            if (!p.pureScript()) lastBlankDiagnostics.put(key, BlankDiag.describe(recipe, before.progress(), plan, ledger, hits, reject));
            if (product != null) {
                var result = product.defaultBlockState();
                if (out.phasePrismKind() != null) {
                    result = WorldArcMediumClassifier.orientPhasePrism(result, out.phasePrismKind());
                }
                var history = challenge.target(key);
                boolean candidate = history != null && axes == ArcAxis.ALL_3D_MASK && plan.matched() && plan.ready()
                        && before.heat() == 2 && work.state().is(ArcRegistration.CELESTIAL_BLANK.get())
                        && result.is(ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get());
                boolean catalyst = medium == ArcProductBehavior.IONIZING_CATALYST;
                var output = result;
                if (!ledger.commit(allocation, consume, () -> challenge.transform(level, pos, output, catalyst))) {
                    if (valid(level, work)) conflict(saved, key, recipe, before, plan, ledger, hits);
                    return;
                }
                saved.removeBlankState(key);
                if (candidate && level.getBlockState(pos).is(product)) history.award(level);
                if (catalyst) saved.addCatalyst(key);
                if (!scorched) formed.add(pos);
                var sound = scorched ? ModSounds.ARC_SCORCH : result.is(ArcRegistration.IONIZED_ALLOY_BLOCK.get())
                        ? ModSounds.ARC_ALLOY_WELD : ModSounds.ARC_CRYSTAL_FORM;
                level.playSound(null, pos, sound.get(), SoundSource.BLOCKS, scorched ? 0.85F : 0.7F, 1.0F);
            } else {
                if (!ledger.commit(allocation, consume, () -> true)) {
                    conflict(saved, key, recipe, before, plan, ledger, hits);
                    return;
                }
                saved.setBlankState(key, next);
                if (ticking && !ended) {
                    active.put(key, new Active(work, last, ledger, ArcScripts.generation()));
                    for (var h : hits) ledger.watch(h, pathWatches);
                }
                if (work.state().hasProperty(ArcBlankBlock.HEAT) && work.state().getValue(ArcBlankBlock.HEAT) != next.heat()) {
                    level.setBlock(pos, work.state().setValue(ArcBlankBlock.HEAT, next.heat()), Block.UPDATE_CLIENTS);
                    if (next.heat() > 0) level.playSound(null, pos, ModSounds.ARC_PREHEAT.get(), SoundSource.BLOCKS, 0.5F, 1.0F);
                }
            }
        }

        void stepArcTick(ServerLevel level, long arcTick) {
            if (arcTick == lastSettledArcTick) {
                return;
            }
            lastSettledArcTick = arcTick;
            lastUpdate = level.getGameTime();
            active.clear();
            pathWatches.clear();
            broken.clear();
            lastTraces.clear();
            lastBlankDiagnostics.clear();
            lastStandHits.clear();

            // Phase 0: Advance loaded Arc Sequencers (vanilla redstone emitters)
            if (!loadedSequencers.isEmpty()) {
                long[] seqCopy = loadedSequencers.toLongArray();
                for (long sLong : seqCopy) {
                    scratchPos.set(sLong);
                    if (level.isLoaded(scratchPos) && level.getBlockEntity(scratchPos) instanceof ArcSequencerBlockEntity seq) {
                        if (seq.advanceArcTick(arcTick)) {
                            pulseStartGameTime = level.getGameTime();
                            pulsingSequencers.add(seq);
                        }
                    }
                }
            }

            sensorReadings.clear();
            if (loadedDischargers.isEmpty() && WorldArcSavedData.get(level).waiting().isEmpty()) {
                arcIonized.clear();
                challenge.clear();
                publishSensorSignals(level);
                return;
            }

            ArcRecipeIndex.Snapshot recipes = ArcRecipeIndex.get(level);
            WorldArcSavedData saved = WorldArcSavedData.get(level);

            // Phase 0.5: Ensure conductive topology cache is up-to-date & synthesize effective ionization field
            ensureTopologyCurrent(level, recipes);
            LongOpenHashSet effectiveIonized = buildEffectiveIonized(level, recipes);

            // Phase 1: Pure read-only raycast across ALL loaded dischargers on the exact same frozen world snapshot
            long[] dischargerKeys = loadedDischargers.toLongArray();
            Arrays.sort(dischargerKeys);

            int nDischargers = dischargerKeys.length;
            ArcDischargerBlockEntity[] dischargerBes = new ArcDischargerBlockEntity[nDischargers];
            CircuitNetwork[] dischargerNets = new CircuitNetwork[nDischargers];
            Long2ObjectOpenHashMap<BlockState> pendingVisualUpdates = new Long2ObjectOpenHashMap<>();

            for (int idx = 0; idx < nDischargers; idx++) {
                long dLong = dischargerKeys[idx];
                BlockPos dPos = BlockPos.of(dLong);
                if (!level.isLoaded(dPos) || !(level.getBlockEntity(dPos) instanceof ArcDischargerBlockEntity be)) {
                    continue;
                }
                dischargerBes[idx] = be;
                CircuitNetwork net = networks.get(dLong);
                dischargerNets[idx] = net;
                boolean shorted = net != null && net.shorted;

                if (net != null && !shorted) {
                    net.rays = traceAllElectrodes(level, net, recipes, effectiveIonized);
                }
            }

            // Phase 2: Route & Pay for every circuit (no world block writes yet)
            Long2ObjectOpenHashMap<List<ArcHit>> cellHits = new Long2ObjectOpenHashMap<>();
            var ledger = new ArcMaterialLedger(level);
            long pathKey = 0;
            LongOpenHashSet nextArcIonized = new LongOpenHashSet();
            List<ArcVisualSyncPacket.ArcBeamData> firedBeams = new ArrayList<>();
            LongOpenHashSet activeBeamCells = new LongOpenHashSet();
            List<AABB> firingCircuitBoxes = new ArrayList<>();

            for (int idx = 0; idx < nDischargers; idx++) {
                ArcDischargerBlockEntity be = dischargerBes[idx];
                if (be == null) continue;
                long dLong = dischargerKeys[idx];
                BlockPos dPos = BlockPos.of(dLong);
                CircuitNetwork net = dischargerNets[idx];
                boolean shorted = net != null && net.shorted;
                boolean partialUnloaded = net != null && net.partialUnloaded;
                int matCount = net != null ? net.matrixCount : 0;

                boolean redstoneOn = be.consumeRedstoneEnableForArcTick(level.hasNeighborSignal(dPos));
                boolean wasActive = be.isArcActive();
                long prevIgnition = be.getIgnitionArcTick();
                // Guard against config arcTickInterval changes jumping arcTick backwards relative to saved ignitionArcTick
                if (wasActive && (prevIgnition < 0L || prevIgnition > arcTick)) {
                    wasActive = false;
                    prevIgnition = -1L;
                }

                // Clamp stored energy to current effective capacity before discharge (e.g. if an Instant Discharge Matrix was broken)
                int availableEnergy = Math.min(be.getEnergy(), be.getEffectiveMaxEnergy(matCount));

                ArcRouteSelector.SelectionResult sel = ArcRouteSelector.selectAndPay(
                        shorted,
                        redstoneOn,
                        net != null && !net.rays.isEmpty(),
                        net == null ? List.of() : net.rays,
                        wasActive,
                        prevIgnition,
                        arcTick,
                        availableEnergy,
                        be.getEffectiveMaxPower(matCount)
                );

                if (net != null) {
                    challenge.circuit(level, arcTick, be, redstoneOn, net.nodes, net.enhancement, net.rays, sel);
                }
                be.applyTickSettlement(sel, matCount, shorted, partialUnloaded);
                queueDischargerVisualState(level, dPos, sel.nextActive(), sel.surge(), shorted, pendingVisualUpdates);
                if (net != null) {
                    if (!net.shorted && !net.rays.isEmpty()) {
                        lastTraces.put(dLong, new CircuitTrace(net.rays, sel));
                    }
                    queueConductiveVisualStates(level, net, sel.status() == ArcRouteSelector.CircuitStatus.FIRING, pendingVisualUpdates);
                }

                if (shorted && !be.isRemoved()) {
                    level.playSound(null, dPos, ModSounds.ARC_SHORT_ALARM.get(), SoundSource.BLOCKS, 0.7F, 1.0F);
                }

                if (sel.status() == ArcRouteSelector.CircuitStatus.FIRING) {
                    if (sel.age() == 0) {
                        level.playSound(null, dPos, ModSounds.ARC_IGNITE.get(), SoundSource.BLOCKS, 0.65F, 1.0F);
                    } else if (sel.surge()) {
                        level.playSound(null, dPos, ModSounds.ARC_SURGE.get(), SoundSource.BLOCKS, 0.5F, 1.0F);
                    } else {
                        level.playSound(null, dPos, ModSounds.ARC_STEADY.get(), SoundSource.BLOCKS, 0.25F, 1.0F);
                    }

                    int colorIdx = Math.floorMod(Long.hashCode(dLong), 4);
                    int bMinX = Integer.MAX_VALUE, bMinY = Integer.MAX_VALUE, bMinZ = Integer.MAX_VALUE;
                    int bMaxX = Integer.MIN_VALUE, bMaxY = Integer.MIN_VALUE, bMaxZ = Integer.MIN_VALUE;
                    for (ArcRayResult p : sel.firedPaths()) {
                        ledger.capture(++pathKey, p);
                        firedBeams.add(new ArcVisualSyncPacket.ArcBeamData(
                                dLong, colorIdx, sel.surge(), sel.age(), p.length(), extractPolylinePoints(p)));
                        for (ArcRayStep s : p.steps()) {
                            int sx = s.x(), sy = s.y(), sz = s.z();
                            if (sx < bMinX) bMinX = sx;
                            if (sy < bMinY) bMinY = sy;
                            if (sz < bMinZ) bMinZ = sz;
                            if (sx > bMaxX) bMaxX = sx;
                            if (sy > bMaxY) bMaxY = sy;
                            if (sz > bMaxZ) bMaxZ = sz;
                            long stepLong = BlockPos.asLong(sx, sy, sz);
                            activeBeamCells.add(stepLong);
                            if (s.ionizesAndHits()) {
                                List<ArcHit> list = cellHits.get(stepLong);
                                if (list == null) {
                                    list = new ArrayList<>(2);
                                    cellHits.put(stepLong, list);
                                }
                                list.add(new ArcHit(dLong, s.axis(), p.length(), sel.age(), sel.surge(), arcTick, pathKey));
                                nextArcIonized.add(stepLong);
                            }
                        }
                    }
                    if (bMinX <= bMaxX) {
                        firingCircuitBoxes.add(new AABB(bMinX, bMinY, bMinZ, bMaxX + 1.0, bMaxY + 1.0, bMaxZ + 1.0));
                    }
                }
            }

            challenge.trackHits(cellHits);

            // Phase 3: Evaluate all hit cells + all currently active (preheating/excited) blanks
            LongOpenHashSet cellsToEvaluate = new LongOpenHashSet(cellHits.keySet());
            cellsToEvaluate.addAll(saved.waiting());

            pending.clear();
            savedWork = saved;
            LongIterator evalIt = cellsToEvaluate.iterator();
            while (evalIt.hasNext()) {
                long posLong = evalIt.nextLong();
                scratchPos.set(posLong);
                if (!level.isLoaded(scratchPos)) {
                    continue;
                }
                BlockState state = level.getBlockState(scratchPos);
                if (state.is(ArcRegistration.ARC_SENSOR.get())) {
                    int longest = 0;
                    for (ArcHit hit : cellHits.getOrDefault(posLong, Collections.emptyList())) {
                        longest = Math.max(longest, hit.length());
                    }
                    sensorReadings.put(posLong, (byte) Math.min(15, longest));
                }
                if (state.is(ArcRegistration.ARC_STAND.get()) && cellHits.containsKey(posLong)) {
                    lastStandHits.put(posLong, cellHits.get(posLong));
                }
                ArcProcessingRecipe recipe = recipes.byInputBlock().get(state.getBlock());
                if (recipe == null) {
                    // Blank was replaced/mined
                    saved.removeBlankState(posLong);
                    lastBlankDiagnostics.remove(posLong);
                    continue;
                }
                List<ArcHit> hits = cellHits.getOrDefault(posLong, List.of());
                if (state.is(ArcRegistration.ARC_STAND.get())) {
                    ledger.lockWorkpiece(posLong);
                    if (!(level.getBlockEntity(scratchPos) instanceof com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity stand)
                            || stand.getStackInSlot(0).isEmpty() || stand.finished()) {
                        saved.removeBlankState(posLong);
                        continue;
                    }
                }
                pending.put(posLong, new Work(scratchPos.immutable(), state, recipe, hits));
            }

            List<BlockPos> formedCells = new ArrayList<>();
            for (var work : List.copyOf(pending.values())) {
                if (!valid(level, work)) continue;
                try {
                    settle(level, saved, work, formedCells, ledger, recipes);
                } catch (RuntimeException ex) {
                    scriptError(level, work, ex);
                }
            }
            pending.clear();

            pendingVisualUpdates.long2ObjectEntrySet().fastForEach(e -> {
                BlockPos pos = BlockPos.of(e.getLongKey());
                if (level.isLoaded(pos) && level.getBlockState(pos).is(e.getValue().getBlock())) {
                    level.setBlock(pos, e.getValue(), Block.UPDATE_CLIENTS);
                }
            });

            arcIonized.clear();
            arcIonized.addAll(nextArcIonized);
            challenge.finish();

            // Living entity shock along active beams (ItemEntity is explicitly NEVER harmed)
            if (ArcProcessingConfig.enableArcEntityDamage() && !firingCircuitBoxes.isEmpty()) {
                applyBeamShockDamage(level, activeBeamCells, firingCircuitBoxes);
            }

            // Recharge all loaded dischargers
            for (long dLong : dischargerKeys) {
                BlockPos dPos = BlockPos.of(dLong);
                if (!level.isLoaded(dPos) || !(level.getBlockEntity(dPos) instanceof ArcDischargerBlockEntity be)) {
                    continue;
                }
                CircuitNetwork net = networks.get(dLong);
                int matCount = (net != null && !net.shorted) ? net.matrixCount : 0;
                be.rechargeOneArcTick(matCount);
                be.syncToClient();
            }

            publishSensorSignals(level);

            // Phase 5: On-demand client visual & analyzer sync
            broadcastVisualsToNearbyPlayers(level, arcTick, firedBeams, nextArcIonized, saved.catalystPositions(), formedCells);
            for (ServerPlayer player : level.players()) {
                if (isHoldingAnalyzer(player)) {
                    sendAnalyzerSnapshotToPlayer(level, player);
                }
            }
        }

        private void publishSensorSignals(ServerLevel level) {
            if (litSensors.isEmpty() && sensorReadings.isEmpty()) return;
            LongOpenHashSet changed = new LongOpenHashSet();
            litSensors.addAll(sensorReadings.keySet());
            LongIterator it = litSensors.iterator();
            while (it.hasNext()) {
                long key = it.nextLong();
                scratchPos.set(key);
                if (!level.isLoaded(scratchPos) || !(level.getBlockEntity(scratchPos) instanceof ArcSensorBlockEntity sensor)) {
                    it.remove();
                    continue;
                }
                int signal = sensorReadings.get(key);
                if (sensor.setSignal(signal)) changed.add(key);
                if (signal == 0) it.remove();
            }
            // Every neighbor sees the complete set of new readings.
            for (long key : changed) level.updateNeighborsAt(BlockPos.of(key), ArcRegistration.ARC_SENSOR.get());
        }

        private void queueDischargerVisualState(
                ServerLevel level, BlockPos pos, boolean active, boolean surge, boolean shorted,
                Long2ObjectOpenHashMap<BlockState> out
        ) {
            BlockState st = level.getBlockState(pos);
            if (st.getBlock() != ArcRegistration.ARC_DISCHARGER.get()) {
                return;
            }
            if (st.getValue(ArcDischargerBlock.ACTIVE) != active
                    || st.getValue(ArcDischargerBlock.SURGE) != surge
                    || st.getValue(ArcDischargerBlock.SHORTED) != shorted) {
                out.put(pos.asLong(), st.setValue(ArcDischargerBlock.ACTIVE, active)
                        .setValue(ArcDischargerBlock.SURGE, surge)
                        .setValue(ArcDischargerBlock.SHORTED, shorted));
            }
        }

        private void queueConductiveVisualStates(
                ServerLevel level, CircuitNetwork net, boolean powered,
                Long2ObjectOpenHashMap<BlockState> out
        ) {
            LongIterator it = net.nodes.iterator();
            while (it.hasNext()) {
                long nLong = it.nextLong();
                scratchPos.set(nLong);
                if (!level.isLoaded(scratchPos)) continue;
                BlockState st = level.getBlockState(scratchPos);
                if (st.getBlock() instanceof ArcConductorBlock && st.getValue(ArcConductorBlock.POWERED) != powered) {
                    out.put(nLong, st.setValue(ArcConductorBlock.POWERED, powered));
                } else if (st.getBlock() instanceof ArcElectrodeBlock && st.getValue(ArcElectrodeBlock.POWERED) != powered) {
                    out.put(nLong, st.setValue(ArcElectrodeBlock.POWERED, powered));
                }
            }
        }

        private void applyBeamShockDamage(ServerLevel level, LongOpenHashSet activeBeamCells, List<AABB> circuitBoxes) {
            float dmg = ArcProcessingConfig.arcEntityDamageAmount();
            if (dmg <= 0.0F) {
                return;
            }
            DamageSource src = null;
            Set<Integer> shockedEntityIds = null;
            for (int i = 0, n = circuitBoxes.size(); i < n; i++) {
                List<Entity> candidates = level.getEntities((Entity) null, circuitBoxes.get(i),
                        e -> e instanceof LivingEntity && !(e instanceof ItemEntity) && e.isAlive());
                if (candidates.isEmpty()) {
                    continue;
                }
                if (src == null) {
                    src = new DamageSource(ModDamageTypes.arcShockHolder(level));
                }
                for (Entity entity : candidates) {
                    LivingEntity living = (LivingEntity) entity;
                    if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
                        continue;
                    }
                    if (isShockInsulated(living)) {
                        continue;
                    }
                    BlockPos ePos = living.blockPosition();
                    if (activeBeamCells.contains(ePos.asLong()) || activeBeamCells.contains(ePos.above().asLong())) {
                        if (circuitBoxes.size() > 1) {
                            if (shockedEntityIds == null) shockedEntityIds = new HashSet<>();
                            if (!shockedEntityIds.add(living.getId())) {
                                continue;
                            }
                        }
                        living.hurtServer(level, src, dmg);
                    }
                }
            }
        }

        private static final TagKey<Item> INSULATED_ARMOR_TAG = TagKey.create(
                Registries.ITEM,
                net.minecraft.resources.Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "arc_insulated_armor"));

        private static boolean isShockInsulated(LivingEntity entity) {
            for (var slot : new net.minecraft.world.entity.EquipmentSlot[]{
                    net.minecraft.world.entity.EquipmentSlot.HEAD,
                    net.minecraft.world.entity.EquipmentSlot.CHEST,
                    net.minecraft.world.entity.EquipmentSlot.LEGS,
                    net.minecraft.world.entity.EquipmentSlot.FEET}) {
                ItemStack armor = entity.getItemBySlot(slot);
                if (armor.getItem() instanceof BaseCelestweaveArmorItem || armor.is(INSULATED_ARMOR_TAG)) {
                    return true;
                }
            }
            return false;
        }

        private void broadcastVisualsToNearbyPlayers(
                ServerLevel level,
                long arcTick,
                List<ArcVisualSyncPacket.ArcBeamData> firedBeams,
                LongOpenHashSet ionizedCells,
                LongOpenHashSet catalystCells,
                List<BlockPos> formedCells
        ) {
            List<ServerPlayer> players = level.players();
            if (players.isEmpty()) {
                return;
            }
            int range = ArcProcessingConfig.visualSyncRangeBlocks();
            double rangeSq = (double) range * range;
            int duration = ArcProcessingConfig.arcTickInterval() + 2;

            for (ServerPlayer player : players) {
                double px = player.getX(), py = player.getY(), pz = player.getZ();
                List<ArcVisualSyncPacket.ArcBeamData> localBeams = new ArrayList<>();
                for (ArcVisualSyncPacket.ArcBeamData b : firedBeams) {
                    if (!b.points().isEmpty() && b.points().get(0).distToCenterSqr(px, py, pz) <= rangeSq) {
                        localBeams.add(b);
                    }
                }
                List<BlockPos> localIon = new ArrayList<>();
                LongIterator ionIt = ionizedCells.iterator();
                while (ionIt.hasNext() && localIon.size() < 256) {
                    long l = ionIt.nextLong();
                    double dx = BlockPos.getX(l) + 0.5 - px;
                    double dy = BlockPos.getY(l) + 0.5 - py;
                    double dz = BlockPos.getZ(l) + 0.5 - pz;
                    if (dx * dx + dy * dy + dz * dz <= rangeSq) {
                        localIon.add(BlockPos.of(l));
                    }
                }
                List<BlockPos> localCat = new ArrayList<>();
                LongIterator catIt = catalystCells.iterator();
                while (catIt.hasNext() && localCat.size() < 128) {
                    long l = catIt.nextLong();
                    double dx = BlockPos.getX(l) + 0.5 - px;
                    double dy = BlockPos.getY(l) + 0.5 - py;
                    double dz = BlockPos.getZ(l) + 0.5 - pz;
                    if (dx * dx + dy * dy + dz * dz <= rangeSq) {
                        localCat.add(BlockPos.of(l));
                    }
                }
                List<BlockPos> localFormed = Collections.emptyList();
                if (!formedCells.isEmpty()) {
                    for (BlockPos pos : formedCells) {
                        if (pos.distToCenterSqr(px, py, pz) <= rangeSq) {
                            if (localFormed.isEmpty()) {
                                localFormed = new ArrayList<>(4);
                            }
                            localFormed.add(pos);
                            if (localFormed.size() >= 64) {
                                break;
                            }
                        }
                    }
                }
                if (!localBeams.isEmpty() || !localIon.isEmpty() || !localCat.isEmpty() || !localFormed.isEmpty()) {
                    PacketDistributor.sendToPlayer(player,
                            new ArcVisualSyncPacket(arcTick, duration, localBeams, localIon, localCat, localFormed));
                }
            }
        }
    }
}
