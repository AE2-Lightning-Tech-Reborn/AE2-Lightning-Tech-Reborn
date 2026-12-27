package com.moakiee.ae2lt.item;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class SmartFilterTreeTest {
    private static CompoundTag document(String... entries) {
        var doc = new CompoundTag();
        doc.putInt("version", 2);
        var rows = new ListTag();
        for (String entry : entries) {
            var row = new CompoundTag();
            row.putByte("depth", Byte.parseByte(entry.substring(0, 1)));
            row.putString("kind", entry.substring(1));
            rows.add(row);
        }
        doc.put("rules", rows);
        return doc;
    }

    @Test
    void preorderRoundTripRetainsParentageAndSiblings() {
        var doc = document("1or", "2and", "3tag", "3not", "4component", "2id",
                "2and", "3tag", "3or", "4id", "4id");
        var tree = SmartFilterTree.read(doc);
        assertEquals(6, tree.leaves);
        assertEquals(List.of(0, 1, 2, 2, 4, 1, 1, 7, 7, 9, 9),
                tree.nodes.stream().skip(1).map(n -> n.parent.index).toList());
        assertEquals(doc, tree.write());
        assertTrue(SmartFilterTree.read(document()).root.acceptsChild());
        assertFalse(tree.root.acceptsChild());
    }

    @Test
    void emptyBranchesRoundTripWithoutCountingAsConditions() {
        var doc = document("1or", "2id", "2and", "3not", "4or", "2not");
        var tree = SmartFilterTree.read(doc);
        assertEquals(List.of(1, 1, 1, 0, 0, 0, 0), tree.nodes.stream().map(node -> node.leafCount).toList());
        assertTrue(tree.nodes.get(tree.nodes.size() - 1).acceptsChild());
        assertFalse(tree.nodes.get(4).acceptsChild());
        assertEquals(doc, tree.write());
        tree.nodes.get(1).children.remove(0);
        assertEquals(document("1or", "2and", "3not", "4or", "2not"), tree.write());
        assertEquals(0, tree.leaves);
        assertEquals(0, tree.root.leafCount);
    }

    @Test
    void invalidEdgesCannotBeLoadedOrSaved() {
        for (var invalid : List.of(document("1root"), document("1id", "1tag"), document("1id", "2tag"),
                document("1not", "2and", "2or"), document("1not", "2id", "2tag"),
                document("1and", "3id"), document("0id"), document("1unknown"))) {
            assertThrows(IllegalArgumentException.class, () -> SmartFilterTree.read(invalid));
        }
        var tree = SmartFilterTree.read(document("1not", "2id"));
        tree.nodes.get(1).children.add(new SmartFilterTree.Node("and"));
        assertThrows(IllegalArgumentException.class, tree::write);
    }

    @Test
    void legacyOuterAndInnerOrAndEmptyInversion() {
        var doc = document();
        doc.putInt("version", 1);
        doc.putBoolean("all", true);
        doc.putBoolean("inverse", true);
        assertEquals(document(), SmartFilterTree.read(doc).write());
        for (int group : new int[]{8, 2, 8}) {
            var row = new CompoundTag();
            row.putInt("group", group);
            row.putString("kind", "id");
            ((ListTag)doc.get("rules")).add(row);
        }
        assertEquals(document("1not", "2and", "3or", "4id", "4id", "3id"), SmartFilterTree.read(doc).write());
        assertEquals(1, doc.getInt("version"));
    }
}
