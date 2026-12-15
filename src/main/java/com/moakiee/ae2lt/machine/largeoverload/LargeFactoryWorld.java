package com.moakiee.ae2lt.machine.largeoverload;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Loaded factories only. Never loads a chunk and never scans candidate cubes on unrelated changes. */
@EventBusSubscriber(modid = "ae2lt")
public final class LargeFactoryWorld {
    private static final Map<Level, LargeFactoryWorld> WORLDS = new WeakHashMap<>();
    private static Level lastLevel;
    private static LargeFactoryWorld lastWorld;
    public final LargeFactoryStructureOwnership ownership = new LargeFactoryStructureOwnership();
    private final Map<BlockPos, LargeFactoryControllerBlockEntity> controllers = new HashMap<>();
    private final Long2ObjectOpenHashMap<Set<LargeFactoryControllerBlockEntity>> candidates = new Long2ObjectOpenHashMap<>();
    private final Set<LargeFactoryControllerBlockEntity> pendingEndTick = new HashSet<>();
    private final ArrayList<LargeFactoryControllerBlockEntity> endTickScratch = new ArrayList<>();

    public static LargeFactoryWorld get(Level level) {
        if (level == lastLevel && lastWorld != null) return lastWorld;
        var world = WORLDS.computeIfAbsent(level, ignored -> new LargeFactoryWorld());
        lastLevel = level;
        lastWorld = world;
        return world;
    }

    private static LargeFactoryWorld getIfPresent(Level level) {
        if (level == lastLevel) return lastWorld;
        var world = WORLDS.get(level);
        if (world != null) { lastLevel = level; lastWorld = world; }
        return world;
    }

    public void add(LargeFactoryControllerBlockEntity controller) {
        controllers.put(controller.getBlockPos(), controller);
        var a = LargeFactoryStructure.worldPosition(controller.getBlockPos(), BlockPos.ZERO, controller.facing());
        var b = LargeFactoryStructure.worldPosition(controller.getBlockPos(), LargeFactoryStructure.MAX_CORNER, controller.facing());
        int minX = Math.min(a.getX(), b.getX()) >> 4, maxX = Math.max(a.getX(), b.getX()) >> 4;
        int minZ = Math.min(a.getZ(), b.getZ()) >> 4, maxZ = Math.max(a.getZ(), b.getZ()) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                long key = ChunkPos.asLong(x, z);
                var set = candidates.get(key);
                if (set == null) {
                    set = new HashSet<>();
                    candidates.put(key, set);
                }
                set.add(controller);
            }
        }
    }

    public void remove(LargeFactoryControllerBlockEntity controller) {
        controllers.remove(controller.getBlockPos(), controller);
        pendingEndTick.remove(controller);
        var it = candidates.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            var set = it.next().getValue();
            if (set.remove(controller) && set.isEmpty()) it.remove();
        }
        controller.suspend();
    }

    void scheduleEndTick(LargeFactoryControllerBlockEntity controller) {
        pendingEndTick.add(controller);
    }

    public static void notifyBlockStateChanged(Level level, BlockPos position,
            net.minecraft.world.level.block.state.BlockState before,
            net.minecraft.world.level.block.state.BlockState after) {
        if (level == null || level.isClientSide || onlyVisualStateChanged(before, after)) return;
        changed(level, position);
    }

    public static void notifyUnformedNeighbor(Level level, BlockPos position) {
        if (level == null || level.isClientSide) return;
        var runtime = getIfPresent(level);
        if (runtime == null) return;
        var set = runtime.candidates.get(ChunkPos.asLong(position.getX() >> 4, position.getZ() >> 4));
        if (set == null) return;
        for (var controller : set) {
            if (!controller.formed() && controller.contains(position)) controller.requestScan();
        }
    }

    public static void changed(Level level, BlockPos position) {
        if (level == null || level.isClientSide) return;
        var runtime = getIfPresent(level);
        if (runtime == null) return;
        for (var binding : runtime.ownership.invalidateAt(position)) {
            var controller = runtime.controllers.get(binding.formation().controller());
            if (controller != null) controller.suspend();
        }
        var set = runtime.candidates.get(ChunkPos.asLong(position.getX() >> 4, position.getZ() >> 4));
        if (set != null) {
            for (var controller : set) {
                if (controller.contains(position)) controller.requestScan();
            }
        }
    }

    public static boolean onlyVisualStateChanged(net.minecraft.world.level.block.state.BlockState before,
            net.minecraft.world.level.block.state.BlockState after) {
        if (before == after) return true;
        if (before.getBlock() != after.getBlock()
                || !(before.getBlock() instanceof LargeFactoryRegistration.Part
                    || before.getBlock() instanceof com.moakiee.ae2lt.block.FirmamentConversionCoreBlock)) return false;
        var normalized = before;
        if (before.hasProperty(LargeFactoryPartBlock.FORMED))
            normalized = normalized.setValue(LargeFactoryPartBlock.FORMED, after.getValue(LargeFactoryPartBlock.FORMED));
        if (before.getBlock() instanceof LargeFactoryControllerBlock)
            normalized = normalized.setValue(LargeFactoryControllerBlock.ONLINE, after.getValue(LargeFactoryControllerBlock.ONLINE))
                    .setValue(LargeFactoryControllerBlock.WORKING, after.getValue(LargeFactoryControllerBlock.WORKING));
        // Facing and every non-visual property still close the execution gate.
        return normalized == after;
    }

    public static boolean firmamentOwned(Level level, BlockPos position) {
        var runtime = getIfPresent(level);
        var binding = runtime == null ? null : runtime.ownership.at(position);
        return binding != null && binding.formation().firmament();
    }

    @SubscribeEvent public static void blockBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            notifyUnformedNeighbor(level, event.getPos());
        }
    }

    @SubscribeEvent public static void unloadChunk(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var runtime = getIfPresent(level);
        if (runtime == null) return;
        var chunkPos = event.getChunk().getPos();
        var set = runtime.candidates.get(chunkPos.toLong());
        if (set != null) {
            for (var controller : set) controller.requestScan();
        }
        for (var binding : runtime.ownership.invalidateChunk(chunkPos)) {
            var controller = runtime.controllers.get(binding.formation().controller());
            if (controller != null) { controller.suspend(); controller.requestScan(); }
        }
    }

    @SubscribeEvent public static void loadChunk(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var runtime = getIfPresent(level);
        if (runtime == null) return;
        // Loading does not inspect block entities before the chunk is ready; controllers scan on their tick.
        var set = runtime.candidates.get(event.getChunk().getPos().toLong());
        if (set != null) {
            for (var controller : set) controller.requestScan();
        }
    }

    @SubscribeEvent public static void endTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        var level = event.getLevel();
        if (level.isClientSide) return;
        var runtime = getIfPresent(level);
        if (runtime == null || runtime.pendingEndTick.isEmpty()) return;
        var scratch = runtime.endTickScratch;
        scratch.clear();
        scratch.addAll(runtime.pendingEndTick);
        runtime.pendingEndTick.clear();
        for (int i = 0, size = scratch.size(); i < size; i++) {
            scratch.get(i).endTick();
        }
        scratch.clear();
    }

    @SubscribeEvent public static void unloadWorld(LevelEvent.Unload event) {
        var level = event.getLevel();
        var runtime = WORLDS.remove(level);
        if (level == lastLevel) { lastLevel = null; lastWorld = null; }
        if (runtime != null) runtime.ownership.invalidateAll();
    }

    @SubscribeEvent public static void serverStopped(ServerStoppedEvent event) {
        LargeFactoryWorkBudget.clearCache();
        LargeFactoryRecipes.invalidate();
    }
}
