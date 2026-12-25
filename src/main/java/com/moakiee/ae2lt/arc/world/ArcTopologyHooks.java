package com.moakiee.ae2lt.arc.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Lightweight hook bridge so blocks and block entities notify the dimension-level
 * WorldArcTickManager on placement/removal/load/unload without circular initialization issues.
 */
public final class ArcTopologyHooks {
    public interface Listener {
        void onBlockTopologyChanged(ServerLevel level, BlockPos pos);
        void onDischargerLoaded(ServerLevel level, BlockPos pos);
        void onDischargerUnloaded(ServerLevel level, BlockPos pos);
        void onSequencerLoaded(ServerLevel level, BlockPos pos);
        void onSequencerUnloaded(ServerLevel level, BlockPos pos);
        void onDeflectorPresenceChanged(ServerLevel level, BlockPos pos, boolean loaded);
        void onCatalystAdded(ServerLevel level, BlockPos pos);
        void onCatalystRemoved(ServerLevel level, BlockPos pos);
        void onBlankRemoved(ServerLevel level, BlockPos pos);
        @Nullable BlockPos resolveOwningDischarger(ServerLevel level, BlockPos pos);
    }

    private static volatile @Nullable Listener listener;

    private ArcTopologyHooks() {
    }

    public static void setListener(@Nullable Listener newListener) {
        listener = newListener;
    }

    public static void notifyBlockChanged(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onBlockTopologyChanged(serverLevel, pos);
            }
        }
    }

    public static void notifyDischargerLoaded(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onDischargerLoaded(serverLevel, pos);
            }
        }
    }

    public static void notifyDischargerUnloaded(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onDischargerUnloaded(serverLevel, pos);
            }
        }
    }

    public static void notifySequencerLoaded(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onSequencerLoaded(serverLevel, pos);
            }
        }
    }

    public static void notifySequencerUnloaded(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onSequencerUnloaded(serverLevel, pos);
            }
        }
    }

    public static void notifyDeflectorPresence(Level level, BlockPos pos, boolean loaded) {
        Listener l = listener;
        if (level instanceof ServerLevel serverLevel && l != null) {
            l.onDeflectorPresenceChanged(serverLevel, pos, loaded);
        }
    }

    public static void notifyCatalystAdded(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onCatalystAdded(serverLevel, pos);
            }
        }
    }

    public static void notifyCatalystRemoved(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onCatalystRemoved(serverLevel, pos);
            }
        }
    }

    public static void notifyBlankRemoved(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            Listener l = listener;
            if (l != null) {
                l.onBlankRemoved(serverLevel, pos);
            }
        }
    }

    public static @Nullable BlockPos resolveOwningDischarger(ServerLevel level, BlockPos pos) {
        Listener l = listener;
        return l == null ? null : l.resolveOwningDischarger(level, pos);
    }
}
