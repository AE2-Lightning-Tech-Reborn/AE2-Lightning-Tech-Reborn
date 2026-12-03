package com.moakiee.ae2lt.crafting.report;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.guisync.PacketWritable;

/**
 * Missing report entries whose only network recipes form a loop that Thunderbolt will not plan
 * until the player encodes it as a closed-loop pattern. Carries one discovered loop per entry so
 * the client can explain which patterns close the cycle.
 */
public record UnencodedLoopSync(List<Entry> entries) implements PacketWritable {
    static final int MAX_ENTRIES = 8;
    public static final int MAX_LOOPS = 4;
    static final int MAX_MEMBERS = 27;
    static final int MAX_STACKS = 9;
    private static final UnencodedLoopSync NONE = new UnencodedLoopSync(List.of());

    /** {@code candidateCount} counts every discovered loop; only the first few are synced. */
    public record Entry(AEKey what, int candidateCount, List<Loop> loops) {
        public Entry {
            loops = List.copyOf(loops);
            if (loops.isEmpty()) throw new IllegalArgumentException("unencoded loop entry requires a loop");
        }

        public Loop first() {
            return loops.getFirst();
        }
    }

    /** One candidate in the same order the terminal's auto-fill cycles through. */
    public record Loop(List<GenericStack> seeds, List<GenericStack> externalInputs,
            List<GenericStack> netOutputs, List<Member> members) {
        public Loop {
            seeds = List.copyOf(seeds);
            externalInputs = List.copyOf(externalInputs);
            netOutputs = List.copyOf(netOutputs);
            members = List.copyOf(members);
        }
    }

    /** One member pattern as decoded on the server, scaled to a single pattern firing. */
    public record Member(long copiesPerCycle, List<GenericStack> inputs, List<GenericStack> outputs) {
        public Member {
            inputs = List.copyOf(inputs);
            outputs = List.copyOf(outputs);
        }
    }

    public UnencodedLoopSync {
        entries = List.copyOf(entries);
    }

    public UnencodedLoopSync(RegistryFriendlyByteBuf data) {
        this(readEntries(data));
    }

    public static UnencodedLoopSync none() {
        return NONE;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public @Nullable Entry find(AEKey what) {
        for (var entry : entries) {
            if (entry.what().equals(what)) return entry;
        }
        return null;
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf data) {
        data.writeVarInt(entries.size());
        for (var entry : entries) {
            AEKey.writeKey(data, entry.what());
            data.writeVarInt(entry.candidateCount());
            data.writeVarInt(entry.loops().size());
            for (var loop : entry.loops()) {
                writeStacks(data, loop.seeds());
                writeStacks(data, loop.externalInputs());
                writeStacks(data, loop.netOutputs());
                data.writeVarInt(loop.members().size());
                for (var member : loop.members()) {
                    data.writeVarLong(member.copiesPerCycle());
                    writeStacks(data, member.inputs());
                    writeStacks(data, member.outputs());
                }
            }
        }
    }

    private static List<Entry> readEntries(RegistryFriendlyByteBuf data) {
        int size = bounded(data.readVarInt(), MAX_ENTRIES);
        var entries = new ArrayList<Entry>(size);
        for (int i = 0; i < size; i++) {
            AEKey what = AEKey.readKey(data);
            int candidateCount = data.readVarInt();
            int loopCount = bounded(data.readVarInt(), MAX_LOOPS);
            var loops = new ArrayList<Loop>(loopCount);
            for (int l = 0; l < loopCount; l++) {
                var seeds = readStacks(data);
                var externalInputs = readStacks(data);
                var netOutputs = readStacks(data);
                int memberCount = bounded(data.readVarInt(), MAX_MEMBERS);
                var members = new ArrayList<Member>(memberCount);
                for (int m = 0; m < memberCount; m++) {
                    members.add(new Member(data.readVarLong(), readStacks(data), readStacks(data)));
                }
                loops.add(new Loop(seeds, externalInputs, netOutputs, members));
            }
            entries.add(new Entry(what, candidateCount, loops));
        }
        return entries;
    }

    private static void writeStacks(RegistryFriendlyByteBuf data, List<GenericStack> stacks) {
        data.writeVarInt(stacks.size());
        for (var stack : stacks) GenericStack.writeBuffer(stack, data);
    }

    private static List<GenericStack> readStacks(RegistryFriendlyByteBuf data) {
        int size = bounded(data.readVarInt(), MAX_STACKS);
        var stacks = new ArrayList<GenericStack>(size);
        for (int i = 0; i < size; i++) {
            var stack = GenericStack.readBuffer(data);
            if (stack != null) stacks.add(stack);
        }
        return stacks;
    }

    private static int bounded(int size, int max) {
        if (size < 0 || size > max) throw new IllegalArgumentException("invalid unencoded loop size: " + size);
        return size;
    }
}
