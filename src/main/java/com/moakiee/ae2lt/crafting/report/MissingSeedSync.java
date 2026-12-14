package com.moakiee.ae2lt.crafting.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.AEKey;
import appeng.menu.guisync.PacketWritable;

import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.thunderbolt.core.crafting.loop.ReusableSeedPattern;

/**
 * Missing report entries that are seeds of a closed-loop pattern in the plan. They are refilled
 * into the seed storage rather than crafted or stocked, so the report marks them apart from
 * ordinary missing materials.
 */
public record MissingSeedSync(List<AEKey> keys) implements PacketWritable {
    static final int MAX_KEYS = 64;
    private static final MissingSeedSync NONE = new MissingSeedSync(List.of());

    public MissingSeedSync {
        keys = List.copyOf(keys);
    }

    public MissingSeedSync(RegistryFriendlyByteBuf data) {
        this(readKeys(data));
    }

    public static MissingSeedSync none() {
        return NONE;
    }

    public boolean contains(AEKey what) {
        return keys.contains(what);
    }

    /** Runs on the server thread after planning. */
    public static MissingSeedSync diagnose(@Nullable ICraftingPlan plan) {
        if (plan == null || plan.missingItems().isEmpty()) return NONE;
        var loops = new ArrayList<ReusableSeedPattern>();
        for (var pattern : ExactPlanReports.patterns(plan)) {
            if (pattern instanceof ReusableSeedPattern loop) loops.add(loop);
        }
        if (loops.isEmpty()) return NONE;
        var keys = new ArrayList<AEKey>();
        for (var missing : plan.missingItems()) {
            if (keys.size() >= MAX_KEYS) break;
            if (missing.getLongValue() > 0 && isSeed(loops, missing.getKey())) keys.add(missing.getKey());
        }
        return keys.isEmpty() ? NONE : new MissingSeedSync(keys);
    }

    private static boolean isSeed(List<ReusableSeedPattern> loops, AEKey what) {
        for (var loop : loops) {
            for (Map.Entry<AEKey, Long> seed : loop.totalReusableSeedRequirements().entrySet()) {
                if (seed.getValue() > 0 && loop.acceptsReusableSeedVariant(seed.getKey(), what)) return true;
            }
        }
        return false;
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf data) {
        data.writeVarInt(keys.size());
        for (var key : keys) AEKey.writeKey(data, key);
    }

    private static List<AEKey> readKeys(RegistryFriendlyByteBuf data) {
        int size = data.readVarInt();
        if (size < 0 || size > MAX_KEYS) throw new IllegalArgumentException("invalid missing seed count: " + size);
        var keys = new ArrayList<AEKey>(size);
        for (int i = 0; i < size; i++) keys.add(AEKey.readKey(data));
        return keys;
    }
}
