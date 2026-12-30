package com.moakiee.ae2lt.client.crafting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;

import com.moakiee.ae2lt.client.crafting.UnencodedLoopGraph.Role;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;

class UnencodedLoopGraphTest {
    private static final AEKey TEMPLATE = new TestKey("template");
    private static final AEKey DIAMOND = new TestKey("diamond");
    private static final AEKey NETHERRACK = new TestKey("netherrack");
    private static final AEKey A = new TestKey("a");
    private static final AEKey B = new TestKey("b");

    @Test
    void templateDuplicationSplitsSeedFromItsReturn() {
        var loop = new UnencodedLoopSync.Loop(
                List.of(stack(TEMPLATE, 1)),
                List.of(stack(DIAMOND, 7), stack(NETHERRACK, 1)),
                List.of(stack(TEMPLATE, 1)),
                List.of(new UnencodedLoopSync.Member(1,
                        List.of(stack(DIAMOND, 7), stack(TEMPLATE, 1), stack(NETHERRACK, 1)),
                        List.of(stack(TEMPLATE, 2)))));

        var graph = UnencodedLoopGraph.build(TEMPLATE, loop);

        var seed = only(graph, Role.SEED);
        var output = only(graph, Role.PRIMARY);
        assertEquals(TEMPLATE, seed.key);
        assertEquals(TEMPLATE, output.key);
        assertEquals(2, output.amount);
        assertEquals(1, output.net);
        assertTrue(output.feedsSeed);
        var back = graph.edges.stream().filter(UnencodedLoopGraph.Edge::back).toList();
        assertEquals(1, back.size());
        assertEquals(output.id, back.getFirst().from());
        assertEquals(seed.id, back.getFirst().to());

        var pattern = only(graph, Role.PATTERN);
        assertEquals(0, seed.layer);
        assertEquals(1, pattern.layer);
        assertEquals(2, output.layer);
        for (var node : graph.nodes) {
            if (node.role == Role.EXTERNAL) assertEquals(0, node.layer);
        }
        assertEquals(2, graph.edges.stream().filter(UnencodedLoopGraph.Edge::external).count());
    }

    @Test
    void intermediateProducedBeforeConsumedSharesOneNode() {
        // #1: A -> 2B, #2: B -> A. Listing order puts B's producer first.
        var loop = new UnencodedLoopSync.Loop(
                List.of(stack(A, 1)), List.of(), List.of(stack(B, 1)),
                List.of(new UnencodedLoopSync.Member(1, List.of(stack(A, 1)), List.of(stack(B, 2))),
                        new UnencodedLoopSync.Member(1, List.of(stack(B, 1)), List.of(stack(A, 1)))));

        var graph = UnencodedLoopGraph.build(B, loop);

        assertEquals(1, graph.nodes.stream().filter(node -> B.equals(node.key)).count());
        var b = graph.nodes.stream().filter(node -> B.equals(node.key)).findFirst().orElseThrow();
        assertEquals(Role.PRIMARY, b.role);
        var returned = only(graph, Role.RETURN);
        assertEquals(A, returned.key);
        assertTrue(returned.layer > b.layer);
        assertEquals(1, graph.edges.stream().filter(UnencodedLoopGraph.Edge::back).count());
    }

    private static UnencodedLoopGraph.Node only(UnencodedLoopGraph graph, Role role) {
        var matches = graph.nodes.stream().filter(node -> node.role == role).toList();
        assertEquals(1, matches.size(), "nodes with role " + role);
        return matches.getFirst();
    }

    private static GenericStack stack(AEKey key, long amount) {
        return new GenericStack(key, amount);
    }

    private static final class TestKey extends AEKey {
        private static final TestKeyType TYPE = new TestKeyType();
        private final String id;

        private TestKey(String id) {
            this.id = id;
        }

        @Override public AEKeyType getType() { return TYPE; }
        @Override public AEKey dropSecondary() { return this; }
        @Override public CompoundTag toTag(net.minecraft.core.HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.putString("id", id);
            return tag;
        }
        @Override public Object getPrimaryKey() { return id; }
        @Override public ResourceLocation getId() { return ResourceLocation.fromNamespaceAndPath("ae2lt_test", id); }
        @Override public void writeToPacket(RegistryFriendlyByteBuf data) { }
        @Override protected Component computeDisplayName() { return Component.literal(id); }
        @Override public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) { }
        @Override public boolean hasComponents() { return false; }
        @Override public boolean equals(Object obj) { return obj instanceof TestKey other && id.equals(other.id); }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private static final class TestKeyType extends AEKeyType {
        private TestKeyType() {
            super(ResourceLocation.fromNamespaceAndPath("ae2lt_test", "key"), TestKey.class, Component.literal("test key"));
        }

        @Override public MapCodec<? extends AEKey> codec() { return null; }
        @Override public AEKey readFromPacket(RegistryFriendlyByteBuf input) { return null; }
    }
}
