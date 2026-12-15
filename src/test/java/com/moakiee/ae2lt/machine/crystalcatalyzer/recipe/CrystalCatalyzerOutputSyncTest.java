package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moakiee.ae2lt.test.MinecraftComponentsTestBase;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class CrystalCatalyzerOutputSyncTest extends MinecraftComponentsTestBase {
    @Test
    void anUnresolvedHarvestCanSynchronizeAsAnEmptyOutput() {
        var output = new CrystalHarvestOutput(Identifier.parse("test:missing_cluster"), 8);
        var decoded = roundTrip(output);
        assertTrue(decoded.resolve().isEmpty());
        assertEquals(0, decoded.count());
        assertTrue(roundTrip(decoded).resolve().isEmpty());
    }

    @Test
    void itemTemplatesPreserveComponentsAndCountsAcrossSynchronization() {
        var stack = new ItemStack(Items.STONE, 3);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("catalyzer output"));
        var output = roundTrip(CrystalCatalyzerOutput.ofItem(stack));
        assertEquals(3, output.count());
        assertTrue(ItemStack.matches(stack, output.resolve()));
    }

    private static CrystalCatalyzerOutput roundTrip(CrystalCatalyzerOutput output) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        try {
            CrystalCatalyzerOutput.STREAM_CODEC.encode(buffer, output);
            return CrystalCatalyzerOutput.STREAM_CODEC.decode(buffer);
        } finally {
            buffer.release();
        }
    }
}
