package com.moakiee.ae2lt.crafting.report;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.GenericStack;
import appeng.menu.guisync.PacketWritable;
import com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** Shows the configured cap. Optional seed sets are borrowed only at submission. */
public record AutoLoopSummary(int limit, List<GenericStack> seeds, List<GenericStack> members)
        implements PacketWritable {
    public static final AutoLoopSummary NONE = new AutoLoopSummary(0, List.of(), List.of());
    public static final int MAX_ROWS = 6;

    public AutoLoopSummary(RegistryFriendlyByteBuf data) {
        this(data.readVarInt(), read(data), read(data));
    }

    public static AutoLoopSummary of(ICraftingPlan plan) {
        var seeds = new ArrayList<GenericStack>();
        var members = new ArrayList<GenericStack>();
        int limit = 0;
        for (var pattern : plan.patternTimes().keySet()) {
            if (pattern instanceof Ae2ClosedLoopPatternDetails loop && loop.automatic()) {
                limit = loop.closedLoopPayload().executionSeedMultiplier();
                seeds.addAll(loop.closedLoopPayload().seeds());
                members.addAll(loop.memberOutputs());
            }
        }
        return limit == 0 ? NONE : new AutoLoopSummary(limit, preview(seeds), preview(members));
    }

    private static List<GenericStack> preview(List<GenericStack> stacks) {
        return stacks.stream().limit(MAX_ROWS + 1).toList();
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf data) {
        data.writeVarInt(limit);
        write(data, seeds);
        write(data, members);
    }

    private static void write(RegistryFriendlyByteBuf data, List<GenericStack> stacks) {
        data.writeVarInt(stacks.size());
        for (var stack : stacks) GenericStack.writeBuffer(stack, data);
    }

    private static List<GenericStack> read(RegistryFriendlyByteBuf data) {
        int size = data.readVarInt();
        if (size < 0 || size > MAX_ROWS + 1) throw new IllegalArgumentException("Invalid loop preview size");
        var result = new ArrayList<GenericStack>(size);
        for (int i = 0; i < size; i++) {
            var stack = GenericStack.readBuffer(data);
            if (stack != null) result.add(stack);
        }
        return List.copyOf(result);
    }
}
