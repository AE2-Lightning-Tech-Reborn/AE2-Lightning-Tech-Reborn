package com.moakiee.ae2lt.crafting.report;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.guisync.PacketWritable;
import com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/** Shows the configured cap and each automatic loop used by the plan. */
public record AutoLoopSummary(int limit, boolean smart, List<Entry> loops) implements PacketWritable {
    public static final AutoLoopSummary NONE = new AutoLoopSummary(0, false, List.of());
    public static final int MAX_LOOPS = 16;
    public static final int MAX_ROWS = 6;
    private static final int PREVIEW_LIMIT = MAX_ROWS + 1;

    public record Entry(
            List<GenericStack> outputs,
            long cycles,
            List<GenericStack> seeds,
            List<GenericStack> members) {
        public @Nullable AEKey primaryOutput() {
            return outputs.isEmpty() ? null : outputs.getFirst().what();
        }

        public boolean produces(AEKey what) {
            for (var stack : outputs) {
                if (stack.what().equals(what)) return true;
            }
            return false;
        }
    }

    public AutoLoopSummary(RegistryFriendlyByteBuf data) {
        this(data.readVarInt(), data.readBoolean(), readLoops(data));
    }

    public static AutoLoopSummary of(ICraftingPlan plan) {
        var loops = new ArrayList<Entry>();
        int limit = 0;
        boolean smart = false;
        if (!plan.patternTimes().isEmpty()) {
            for (var entry : plan.patternTimes().entrySet()) {
                if (entry.getKey() instanceof Ae2ClosedLoopPatternDetails loop && loop.automatic()) {
                    smart = loop.smartSeeds();
                    limit = loop.closedLoopPayload().executionSeedMultiplier();
                    if (loops.size() < MAX_LOOPS) {
                        loops.add(toEntry(loop, Math.max(0L, entry.getValue())));
                    }
                }
            }
        } else {
            var exactFirings = ExactPlanReports.firings(plan);
            for (var entry : exactFirings.entrySet()) {
                if (entry.getKey() instanceof Ae2ClosedLoopPatternDetails loop && loop.automatic()) {
                    smart = loop.smartSeeds();
                    limit = loop.closedLoopPayload().executionSeedMultiplier();
                    if (loops.size() < MAX_LOOPS) {
                        long cycles = entry.getValue().max(BigInteger.ZERO)
                                .min(BigInteger.valueOf(Long.MAX_VALUE)).longValue();
                        loops.add(toEntry(loop, cycles));
                    }
                }
            }
        }
        return limit == 0 || loops.isEmpty() ? NONE : new AutoLoopSummary(limit, smart, List.copyOf(loops));
    }

    private static Entry toEntry(Ae2ClosedLoopPatternDetails loop, long cycles) {
        // The report matches each cell against the complete list of net outputs.
        return new Entry(
                loop.getOutputs(),
                cycles,
                preview(loop.closedLoopPayload().seeds()),
                preview(loop.memberOutputs()));
    }

    public boolean isEmpty() {
        return limit == 0 || loops.isEmpty();
    }

    public @Nullable Entry find(AEKey what) {
        if (what == null || loops.isEmpty()) return null;
        for (var entry : loops) {
            if (entry.produces(what)) return entry;
        }
        return null;
    }

    public long cycles() {
        return loops.size() == 1 ? loops.getFirst().cycles() : 0L;
    }

    public List<GenericStack> seeds() {
        return loops.size() == 1 ? loops.getFirst().seeds()
                : preview(loops.stream().flatMap(entry -> entry.seeds().stream()).toList());
    }

    public List<GenericStack> members() {
        return loops.size() == 1 ? loops.getFirst().members()
                : preview(loops.stream().flatMap(entry -> entry.members().stream()).toList());
    }

    private static List<GenericStack> preview(List<GenericStack> stacks) {
        return stacks.stream().limit(PREVIEW_LIMIT).toList();
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf data) {
        data.writeVarInt(limit);
        data.writeBoolean(smart);
        data.writeVarInt(loops.size());
        for (var entry : loops) {
            write(data, entry.outputs());
            data.writeVarLong(entry.cycles());
            write(data, entry.seeds());
            write(data, entry.members());
        }
    }

    private static List<Entry> readLoops(RegistryFriendlyByteBuf data) {
        int size = data.readVarInt();
        if (size < 0 || size > MAX_LOOPS) throw new IllegalArgumentException("Invalid auto loop count");
        var result = new ArrayList<Entry>(size);
        for (int i = 0; i < size; i++) {
            result.add(new Entry(read(data, ClosedLoopPatternPayload.MAX_NET_OUTPUTS), data.readVarLong(),
                    read(data, PREVIEW_LIMIT), read(data, PREVIEW_LIMIT)));
        }
        return List.copyOf(result);
    }

    private static void write(RegistryFriendlyByteBuf data, List<GenericStack> stacks) {
        data.writeVarInt(stacks.size());
        for (var stack : stacks) GenericStack.writeBuffer(stack, data);
    }

    private static List<GenericStack> read(RegistryFriendlyByteBuf data, int maxSize) {
        int size = data.readVarInt();
        if (size < 0 || size > maxSize) throw new IllegalArgumentException("Invalid loop stack count");
        var result = new ArrayList<GenericStack>(size);
        for (int i = 0; i < size; i++) {
            var stack = GenericStack.readBuffer(data);
            if (stack != null) result.add(stack);
        }
        return List.copyOf(result);
    }
}
