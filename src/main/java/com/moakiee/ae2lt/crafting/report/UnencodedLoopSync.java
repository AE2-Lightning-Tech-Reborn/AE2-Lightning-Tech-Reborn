package com.moakiee.ae2lt.crafting.report;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.guisync.PacketWritable;

/**
 * Missing report entries whose only network recipes form a loop that Thunderbolt will not plan
 * until the player encodes it as a closed-loop pattern. Carries discovered loops plus a live
 * snapshot of each seed's stock in connected Tianshu seed storages and the ME network.
 */
public record UnencodedLoopSync(
        List<Entry> entries,
        List<TianshuTarget> tianshuTargets,
        List<SeedStock> seedStocks) implements PacketWritable {
    static final int MAX_ENTRIES = 8;
    public static final int MAX_LOOPS = 4;
    static final int MAX_MEMBERS = 27;
    static final int MAX_STACKS = 9;
    static final int MAX_TIANSHU = 16;
    static final int MAX_SEED_STOCKS = 64;
    static final int MAX_VARIANTS = 8;
    private static final UnencodedLoopSync NONE = new UnencodedLoopSync(List.of(), List.of(), List.of());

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

    /** Linked Tianshu supercomputer on the grid that can host or store closed-loop seeds. */
    public record TianshuTarget(BlockPos pos, String dimension, boolean supportsSeeds, boolean uploadTarget) {
    }

    /** Alternate key sharing a seed's base identity ({@link AEKey#dropSecondary()}) found in storage. */
    public record VariantStock(AEKey what, long networkAmount, List<Long> tianshuStored) {
        public VariantStock {
            tianshuStored = List.copyOf(tianshuStored);
        }
    }

    /** Live stock snapshot for one seed key across the ME network and every linked Tianshu. */
    public record SeedStock(
            AEKey what,
            long networkAmount,
            List<Long> tianshuStored,
            List<VariantStock> variants) {
        public SeedStock {
            tianshuStored = List.copyOf(tianshuStored);
            variants = List.copyOf(variants);
        }

        public long totalTianshuStored() {
            long total = 0L;
            for (long value : tianshuStored) {
                try {
                    total = Math.addExact(total, Math.max(0L, value));
                } catch (ArithmeticException overflow) {
                    return Long.MAX_VALUE;
                }
            }
            return total;
        }
    }

    public UnencodedLoopSync {
        entries = List.copyOf(entries);
        tianshuTargets = List.copyOf(tianshuTargets);
        seedStocks = List.copyOf(seedStocks);
    }

    public UnencodedLoopSync(List<Entry> entries) {
        this(entries, List.of(), List.of());
    }

    public UnencodedLoopSync(RegistryFriendlyByteBuf data) {
        this(readPayload(data));
    }

    private UnencodedLoopSync(DecodedPayload payload) {
        this(payload.entries(), payload.tianshuTargets(), payload.seedStocks());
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

    public @Nullable SeedStock stockOf(AEKey what) {
        for (var stock : seedStocks) {
            if (stock.what().equals(what)) return stock;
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
        data.writeVarInt(tianshuTargets.size());
        for (var target : tianshuTargets) {
            data.writeBlockPos(target.pos());
            data.writeUtf(target.dimension(), 128);
            data.writeBoolean(target.supportsSeeds());
            data.writeBoolean(target.uploadTarget());
        }
        data.writeVarInt(seedStocks.size());
        for (var stock : seedStocks) {
            AEKey.writeKey(data, stock.what());
            data.writeVarLong(stock.networkAmount());
            writeLongList(data, stock.tianshuStored());
            data.writeVarInt(stock.variants().size());
            for (var variant : stock.variants()) {
                AEKey.writeKey(data, variant.what());
                data.writeVarLong(variant.networkAmount());
                writeLongList(data, variant.tianshuStored());
            }
        }
    }

    private record DecodedPayload(
            List<Entry> entries,
            List<TianshuTarget> tianshuTargets,
            List<SeedStock> seedStocks) {
    }

    private static DecodedPayload readPayload(RegistryFriendlyByteBuf data) {
        var entries = readEntries(data);
        int targetCount = bounded(data.readVarInt(), MAX_TIANSHU);
        var targets = new ArrayList<TianshuTarget>(targetCount);
        for (int i = 0; i < targetCount; i++) {
            targets.add(new TianshuTarget(
                    data.readBlockPos(),
                    data.readUtf(128),
                    data.readBoolean(),
                    data.readBoolean()));
        }
        int stockCount = bounded(data.readVarInt(), MAX_SEED_STOCKS);
        var stocks = new ArrayList<SeedStock>(stockCount);
        for (int i = 0; i < stockCount; i++) {
            var what = AEKey.readKey(data);
            long networkAmount = Math.max(0L, data.readVarLong());
            var tianshuStored = readLongList(data, targetCount);
            int variantCount = bounded(data.readVarInt(), MAX_VARIANTS);
            var variants = new ArrayList<VariantStock>(variantCount);
            for (int v = 0; v < variantCount; v++) {
                var variantKey = AEKey.readKey(data);
                long variantNet = Math.max(0L, data.readVarLong());
                var variantStored = readLongList(data, targetCount);
                variants.add(new VariantStock(variantKey, variantNet, variantStored));
            }
            stocks.add(new SeedStock(what, networkAmount, tianshuStored, variants));
        }
        return new DecodedPayload(entries, targets, stocks);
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

    private static void writeLongList(RegistryFriendlyByteBuf data, List<Long> values) {
        data.writeVarInt(values.size());
        for (long value : values) data.writeVarLong(Math.max(0L, value));
    }

    private static List<Long> readLongList(RegistryFriendlyByteBuf data, int expectedSize) {
        int size = bounded(data.readVarInt(), MAX_TIANSHU);
        if (size != expectedSize) {
            throw new IllegalArgumentException("invalid tianshu stock length: " + size);
        }
        var result = new ArrayList<Long>(size);
        for (int i = 0; i < size; i++) {
            result.add(Math.max(0L, data.readVarLong()));
        }
        return result;
    }

    private static int bounded(int size, int max) {
        if (size < 0 || size > max) throw new IllegalArgumentException("invalid unencoded loop size: " + size);
        return size;
    }
}
