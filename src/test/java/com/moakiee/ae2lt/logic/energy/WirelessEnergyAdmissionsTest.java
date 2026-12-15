package com.moakiee.ae2lt.logic.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WirelessEnergyAdmissionsTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "WAITING", "NO_INCREMENT", "NO_STORED_ENERGY"})
    void legacyAndPendingRecordsRemainTerminalAcrossSaveAndReload(String state) {
        var row = new CompoundTag();
        var generation = UUID.randomUUID();
        var actor = UUID.randomUUID();
        com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(row, "generation", generation);
        com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(row, "actor", actor);
        row.putInt("frequency", 3);
        row.putString("dimension", "minecraft:overworld");
        row.putLong("pos", new BlockPos(1, 64, 2).asLong());
        row.putString("face", "north");
        row.putString("state", state);
        row.putLong("offered", 100);
        row.putLong("accepted", 30);
        var attempts = new ListTag();
        attempts.add(row);
        var root = new CompoundTag();
        root.put("attempts", attempts);

        String expected = state.equals("QUEUED") || state.equals("WAITING") ? "UNVERIFIED" : "NO_STORED_ENERGY";
        for (int reload = 0; reload < 2; reload++) {
            root = WirelessEnergyAdmissions.load(root, null).save(new CompoundTag(), null);
            var saved = root.getListOrEmpty("attempts");
            assertEquals(1, saved.size());
            var retained = saved.getCompoundOrEmpty(0);
            assertEquals(expected, retained.getStringOr("state", ""));
            assertEquals(generation, com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.get(retained, "generation"));
            assertEquals(actor, com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.get(retained, "actor"));
            assertEquals(100, retained.getLongOr("offered", 0));
            assertEquals(30, retained.getLongOr("accepted", 0));
        }
    }
}
