package com.moakiee.ae2lt.machine.largeoverload;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Counts work before entering recipe or external-network calls, across dimensions and hatches. */
public final class LargeFactoryWorkBudget {
    public enum Work { DISPATCH, MATCH, NETWORK, SCAN, BUILD, PATTERN }
    private static final int WORK_COUNT = Work.values().length;
    static final int[] SERVER_LIMIT = {512, 512, 4096, 16, 1024, 128};
    static final int[] FACTORY_LIMIT = {64, 64, 256, 1, 16, 4};
    private static final Map<MinecraftServer, Meter> METERS = new WeakHashMap<>();
    private static MinecraftServer lastServer;
    private static Meter lastMeter;

    static final class FactorySlot {
        final int[] used = new int[WORK_COUNT];
        long tick = Long.MIN_VALUE;
        int seenMask;
        int orderIndex = -1;

        void resetIfNeeded(long currentTick) {
            if (tick != currentTick) {
                tick = currentTick;
                seenMask = 0;
                Arrays.fill(used, 0);
            }
        }
    }

    static final class Meter {
        final Map<UUID, Integer> loaded = new LinkedHashMap<>();
        final Map<UUID, FactorySlot> slots = new HashMap<>();
        final Map<UUID, FactorySlot> transientSlots = new HashMap<>();
        final int[] used = new int[WORK_COUNT];
        final int[] activeThisTick = new int[WORK_COUNT];
        final int[] activeLastTick = new int[WORK_COUNT];
        boolean orderDirty;
        long tick = Long.MIN_VALUE;
        long denied;

        void register(UUID id) {
            loaded.merge(id, 1, Integer::sum);
            slots.computeIfAbsent(id, ignored -> new FactorySlot());
            transientSlots.remove(id);
            orderDirty = true;
        }

        void unregister(UUID id) {
            Integer remaining = loaded.computeIfPresent(id, (key, count) -> count <= 1 ? null : count - 1);
            if (remaining == null) {
                slots.remove(id);
                transientSlots.remove(id);
            }
            orderDirty = true;
        }

        boolean take(long currentTick, UUID id, Work work) {
            if (tick != currentTick) {
                if (currentTick == tick + 1) {
                    System.arraycopy(activeThisTick, 0, activeLastTick, 0, WORK_COUNT);
                } else {
                    Arrays.fill(activeLastTick, 0);
                }
                tick = currentTick;
                Arrays.fill(used, 0);
                Arrays.fill(activeThisTick, 0);
                transientSlots.clear();
            }
            if (orderDirty) {
                int index = 0;
                for (var machine : loaded.keySet()) {
                    var slot = slots.computeIfAbsent(machine, ignored -> new FactorySlot());
                    slot.orderIndex = index++;
                }
                orderDirty = false;
            }
            int kind = work.ordinal();
            var slot = slots.get(id);
            if (slot == null) {
                slot = transientSlots.computeIfAbsent(id, ignored -> new FactorySlot());
            }
            slot.resetIfNeeded(currentTick);
            int bit = 1 << kind;
            if ((slot.seenMask & bit) == 0) {
                slot.seenMask |= bit;
                activeThisTick[kind]++;
            }
            if (used[kind] >= SERVER_LIMIT[kind]) {
                denied++;
                return false;
            }
            int contenders = Math.max(activeLastTick[kind], activeThisTick[kind]);
            // Rotate eligibility only when active contenders exceed the global per-tick limit,
            // so idle loaded factories never throttle a smaller set of active factories.
            if (activeLastTick[kind] > SERVER_LIMIT[kind]) {
                int count = loaded.size();
                if (count > SERVER_LIMIT[kind]) {
                    int order = slot.orderIndex >= 0 ? slot.orderIndex : Math.floorMod(id.hashCode(), count);
                    int start = (int) (Math.floorMod(currentTick, count) * (long) SERVER_LIMIT[kind] % count);
                    if (Math.floorMod(order - start, count) >= SERVER_LIMIT[kind]) {
                        denied++;
                        return false;
                    }
                }
            }
            int share = contenders <= 1
                    ? FACTORY_LIMIT[kind]
                    : Math.min(FACTORY_LIMIT[kind], Math.max(1, SERVER_LIMIT[kind] / contenders));
            if (slot.used[kind] >= share) {
                denied++;
                return false;
            }
            slot.used[kind]++;
            used[kind]++;
            return true;
        }
    }

    private LargeFactoryWorkBudget() { }

    public static void register(ServerLevel level, UUID id) {
        meter(level).register(id);
    }

    public static void unregister(ServerLevel level, UUID id) {
        var meter = meterIfPresent(level);
        if (meter != null) meter.unregister(id);
    }

    private static Meter meterIfPresent(ServerLevel level) {
        var server = level.getServer();
        if (server == lastServer && lastMeter != null) {
            return lastMeter;
        }
        return METERS.get(server);
    }

    private static Meter meter(ServerLevel level) {
        var server = level.getServer();
        if (server == lastServer && lastMeter != null) {
            return lastMeter;
        }
        var meter = METERS.computeIfAbsent(server, ignored -> new Meter());
        lastServer = server;
        lastMeter = meter;
        return meter;
    }

    public static boolean take(LargeFactoryHatchBlockEntity hatch, Work work) {
        if (!(hatch.getLevel() instanceof ServerLevel level)) return false;
        var controller = hatch.controller();
        UUID id = controller == null ? hatch.accountId() : controller.machineId();
        boolean accepted = meter(level).take(level.getServer().getTickCount(), id, work);
        if (!accepted) { hatch.status("work_budget"); if (controller != null) controller.wakeNextTick(); }
        return accepted;
    }

    public static boolean take(LargeFactoryControllerBlockEntity controller, Work work) {
        return controller.getLevel() instanceof ServerLevel level
                && meter(level).take(level.getServer().getTickCount(), controller.machineId(), work);
    }

    public static void clearCache() {
        METERS.clear();
        lastServer = null;
        lastMeter = null;
    }

    public static int[] snapshot(ServerLevel level) { return meter(level).used.clone(); }
    public static long denied(ServerLevel level) { return meter(level).denied; }
}
