package com.moakiee.ae2lt.logic.provider;

import java.util.WeakHashMap;
import java.util.function.LongSupplier;

import net.minecraft.server.MinecraftServer;

/** Shared server time for wireless batch passes and simultaneous cold starts. */
final class ProviderDispatchBudget {
    private static final WeakHashMap<MinecraftServer, ServerWindow> WINDOWS = new WeakHashMap<>();
    private ServerWindow window;
    private long tick = Long.MIN_VALUE;
    private long remaining;
    private long start;
    private int visits;

    void begin(MinecraftServer server) {
        int now = server.getTickCount();
        if (tick != now) {
            if (window == null) window = windowFor(server);
            if (window.tick != now) {
                // 1.20.1 exposes the last 100 tick durations in nanoseconds.
                long total = 0;
                for (long duration : server.tickTimes) total += duration;
                window.advance(now, total / server.tickTimes.length, MinecraftServer.MS_PER_TICK * 1_000_000L);
            }
        }
        begin(window, now);
    }

    private static synchronized ServerWindow windowFor(MinecraftServer server) {
        return WINDOWS.computeIfAbsent(server, ignored -> new ServerWindow());
    }

    void begin(ServerWindow shared, long now) {
        start = shared.clock.getAsLong();
        if (tick == now) return;
        window = shared;
        tick = now;
        visits = 0;
        remaining = shared.share;
        shared.providers++;
    }

    boolean limited() {
        return window != null && window.pressure;
    }

    boolean exhaustedBurst() {
        return window != null && window.burstCap && window.remaining <= 0;
    }

    boolean allowVisit() {
        if (window == null) return true;
        // Let each provider finish one visit except when a cold/warm-restart
        // first tick already exhausted its tighter startup burst cap.
        if (visits > 0 || (window.burstCap && window.remaining <= 0)) {
            long available = Math.min(remaining, window.remaining);
            if (available <= 0) return false;
            if ((window.split || window.burstCap || visits == 1 || (visits & 7) == 0)
                    && window.clock.getAsLong() - start >= available) return false;
        }
        visits++;
        return true;
    }

    void finish() {
        charge(window.clock.getAsLong() - start);
    }

    void charge(long elapsed) {
        remaining -= elapsed;
        window.remaining -= elapsed;
    }

    static final class ServerWindow {
        private final LongSupplier clock;
        private long tick = Long.MIN_VALUE;
        private int providers;
        private boolean pressure;
        private boolean split;
        private boolean burstCap;
        private long remaining;
        private long share;

        ServerWindow() {
            this(System::nanoTime);
        }

        ServerWindow(LongSupplier clock) {
            this.clock = clock;
        }

        void advance(long now, long average, long target) {
            if (tick == now) return;
            boolean idleBefore = tick == Long.MIN_VALUE || now - tick > 1L || providers == 0;
            tick = now;
            // The server averages the last 100 ticks. Leave headroom before
            // crossing the target and use hysteresis while recovering.
            pressure = average >= target * (pressure ? 8 : 9) / 10;
            // On an idle-to-active transition (first tick or after >=1 idle tick),
            // keep the first burst tight (10 ms when the server is quiet, 13 ms
            // at moderate background) so simultaneous cold/warm starts stay
            // within the 15 ms delta limit without starving steady-state banks.
            burstCap = !pressure && idleBefore;
            // A new machine bank can spike before the rolling average moves.
            // Leave half a healthy tick for the rest of the server. Under
            // pressure allow about 4 ms at 20 TPS, falling to 2 ms on missed ticks.
            long healthyCap = burstCap
                    ? (average < target / 4 ? target / 5 : target * 13 / 50)
                    : target / 2;
            remaining = pressure
                    ? target / (average >= target ? 25 : 12)
                    : Math.min(healthyCap, target - average);
            // When headroom is scarce, the first grid must not consume the
            // later grids' shares, even after leaving the pressure band.
            split = pressure || average > target / 2;
            share = split ? remaining / Math.max(1, providers) : remaining;
            providers = 0;
        }
    }
}
