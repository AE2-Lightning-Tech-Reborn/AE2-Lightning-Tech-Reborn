package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.config.Actionable;
import appeng.api.storage.StorageHelper;
import com.moakiee.ae2lt.registry.LiquidExperience;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;

/** Integer balances. The vanilla totalExperience field can be stale after enchanting. */
public final class ExperienceBalance {
    private ExperienceBalance() {}
    public static final int MAX_LEVEL = 21863;
    public static long start(int level) {
        long l = Math.clamp(level, 0, MAX_LEVEL + 1);
        return l <= 16 ? l * (l + 6) : l <= 31 ? (5*l*l - 81*l + 720)/2 : (9*l*l - 325*l + 4440)/2;
    }
    public static int capacity(int level) { return (int) (start(level + 1) - start(level)); }
    public static int level(long points) {
        int low = 0, high = MAX_LEVEL + 1;
        while (low + 1 < high) {
            int mid = (low + high) >>> 1;
            if (start(mid) <= points) low = mid; else high = mid;
        }
        return low;
    }
    public static long points(int level, float progress) {
        if (level < 0) return 0;
        if (level > MAX_LEVEL) return Integer.MAX_VALUE;
        return start(level) + Math.clamp(Math.round(progress * capacity(level)), 0, capacity(level)-1);
    }

    // Manual XP edits carry two key bits. Only the server computes the requested point balance.
    private static final int SHIFT = 1, CTRL = 2;

    public static int modifiers(boolean shift, boolean ctrl) {
        return (shift ? SHIFT : 0) | (ctrl ? CTRL : 0);
    }

    /** Signed change to the player's level. Zero for non-step actions or unknown key bits. */
    public static int levelDelta(String action, int modifiers) {
        if ((modifiers & ~(SHIFT | CTRL)) != 0) return 0;
        int base = switch (action) {
            case "in1" -> -1;
            case "in10" -> -10;
            case "out1" -> 1;
            case "out10" -> 10;
            default -> 0;
        };
        return base * ((modifiers & SHIFT) != 0 ? 5 : 1) * ((modifiers & CTRL) != 0 ? 10 : 1);
    }

    public static long target(int current, float progress, String action, int requested) {
        return target(current, progress, action, requested, 0);
    }

    public static long target(int current, float progress, String action, int requested, int modifiers) {
        long balance = points(current, progress);
        int delta = levelDelta(action, modifiers);
        if (delta != 0) {
            int dest = Math.clamp((long) current + delta, 0, MAX_LEVEL);
            long remainder = Math.clamp(balance - start(current), 0, Math.max(0, capacity(dest) - 1));
            return Math.min(Integer.MAX_VALUE, start(dest) + remainder);
        }
        int next = Math.clamp(requested, 0, MAX_LEVEL);
        return switch (action) {
            case "allIn" -> 0;
            case "allOut" -> Integer.MAX_VALUE;
            case "to" -> current == next ? balance : start(next);
            case "top" -> Math.max(balance, start(next));
            default -> balance;
        };
    }
    private static long read(ServerPlayer player) { return points(player.experienceLevel, player.experienceProgress); }
    private static void set(ServerPlayer player, long total) {
        long clamped = Math.clamp(total, 0, start(MAX_LEVEL + 1) - 1);
        int l = level(clamped);
        player.setExperienceLevels(l);
        player.setExperiencePoints((int) (clamped - start(l)));
        player.totalExperience = (int) Math.min(clamped, Integer.MAX_VALUE);
    }

    public static long transfer(PersonalSupply.Access access, CompoundTag profile, long desired) {
        var p = access.player();
        var key = LiquidExperience.key();
        if (!access.visible().test(key) || p.experienceLevel < 0 || p.experienceLevel > MAX_LEVEL) return 0;
        long before = read(p);
        long goal = desired >= before ? Math.min(desired, Integer.MAX_VALUE) : Math.max(0, desired);
        long change = desired >= before ? Math.max(0, goal - before) : goal - before;
        long buffer = profile.getLongOr("mb", 0L);
        if (buffer > 0) {
            long returned = StorageHelper.poweredInsert(access.energy(), access.storage(), key, buffer, access.source());
            profile.putLong("mb", buffer - returned);
            if (returned < buffer) return 0;
        }
        if (change == 0) return 0;
        long amount = Math.min(Math.abs(change), Integer.MAX_VALUE) * LiquidExperience.MB;
        long possible = Math.min(amount, change > 0
                ? StorageHelper.poweredExtraction(access.energy(), access.storage(), key, amount, access.source(), Actionable.SIMULATE)
                : StorageHelper.poweredInsert(access.energy(), access.storage(), key, amount, access.source(), Actionable.SIMULATE));
        int delta = (int) (Long.signum(change) * (possible / LiquidExperience.MB));
        if (delta == 0) return 0;
        var xp = NeoForge.EVENT_BUS.post(new PlayerXpEvent.XpChange(p, delta));
        if (xp.isCanceled() || read(p) != before) return 0;
        delta = Math.clamp(xp.getAmount(), Math.min(0, delta), Math.max(0, delta));
        if (delta == 0) return 0;
        int levels = level(before + delta) - p.experienceLevel;
        if (levels != 0) {
            var event = NeoForge.EVENT_BUS.post(new PlayerXpEvent.LevelChange(p, levels));
            if (event.isCanceled() || event.getLevels() != levels || read(p) != before) return 0;
        }
        // Debit first. A short deposit refunds whole points immediately. Only the fraction stays in escrow.
        long request = Math.abs((long) delta) * LiquidExperience.MB;
        if (delta < 0) set(p, before + delta);
        long moved = Math.min(request, delta > 0
                ? StorageHelper.poweredExtraction(access.energy(), access.storage(), key, request, access.source())
                : StorageHelper.poweredInsert(access.energy(), access.storage(), key, request, access.source()));
        long credit = delta > 0 ? moved : request - moved;
        long now = read(p);
        long cap = Math.max(Integer.MAX_VALUE, before);
        long granted = Math.max(0, Math.min(cap - now, credit / LiquidExperience.MB));
        if (granted > 0) set(p, now + granted);
        profile.putLong("mb", credit - (read(p) - now) * LiquidExperience.MB);
        return read(p) - before;
    }
}
