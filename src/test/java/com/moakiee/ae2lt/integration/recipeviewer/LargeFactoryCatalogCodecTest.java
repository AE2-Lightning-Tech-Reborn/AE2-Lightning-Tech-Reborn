package com.moakiee.ae2lt.integration.recipeviewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypes;
import appeng.api.stacks.AEKeyTypesInternal;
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
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.registries.RegistryBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LargeFactoryCatalogCodecTest extends MinecraftComponentsTestBase {
    @BeforeAll
    static void registerNativeKeyTypes() {
        try {
            AEKeyTypesInternal.getRegistry();
        } catch (IllegalStateException uninitialized) {
            var registry = new RegistryBuilder<>(AEKeyType.REGISTRY_KEY).sync(true).maxId(127).create();
            AEKeyTypesInternal.setRegistry(registry);
            AEKeyTypes.register(AEKeyType.items());
            AEKeyTypes.register(AEKeyType.fluids());
            registry.freeze();
        }
    }

    @Test
    void preservesComponentsLongAmountsAndDisplayMetadata() {
        var item = named(Items.IRON_INGOT, "component-bearing input");
        var core = named(Items.NETHER_STAR, "process core");
        var catalyst = named(Items.DIAMOND, "catalyst");
        var recipe = new LargeFactoryDisplayRecipe("test/catalog", Identifier.parse("test:source"),
                Identifier.parse("test:process"),
                List.of(new LargeFactoryDisplayRecipe.DisplayInput(List.of(AEItemKey.of(item)), 5_000_000_000L),
                        new LargeFactoryDisplayRecipe.DisplayInput(List.of(AEFluidKey.of(Fluids.WATER)), 6_000_000_000L)),
                List.of(new LargeFactoryDisplayRecipe.DisplayOutput(AEItemKey.of(catalyst), 7_000_000_000L)),
                Long.MAX_VALUE / 2, 8_000_000_000L, 9_000_000_000L, core, List.of(catalyst));
        var buffer = buffer();
        try {
            LargeFactoryCatalogCodec.write(buffer, List.of(recipe));
            var decoded = LargeFactoryCatalogCodec.read(buffer).getFirst();
            assertEquals(recipe.idPath(), decoded.idPath());
            assertEquals(recipe.sourceId(), decoded.sourceId());
            assertEquals(recipe.processId(), decoded.processId());
            assertEquals(recipe.inputs(), decoded.inputs());
            assertEquals(recipe.outputs(), decoded.outputs());
            assertEquals(recipe.energy(), decoded.energy());
            assertEquals(recipe.highVoltage(), decoded.highVoltage());
            assertEquals(recipe.extremeHighVoltage(), decoded.extremeHighVoltage());
            assertTrue(ItemStack.matches(core, decoded.requiredCore()));
            assertTrue(ItemStack.matches(catalyst, decoded.catalysts().getFirst()));
        } finally {
            buffer.release();
        }
    }

    @Test
    void anEmptyCatalogRemovesThePreviousRecipes() {
        var buffer = buffer();
        try {
            LargeFactoryCatalogCodec.write(buffer, List.of());
            assertEquals(List.of(), LargeFactoryCatalogCodec.read(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    void rejectsTrailingDataAndInvalidCollectionSizes() {
        var buffer = buffer();
        try {
            LargeFactoryCatalogCodec.write(buffer, List.of());
            buffer.writeByte(1);
            assertThrows(IllegalArgumentException.class, () -> LargeFactoryCatalogCodec.read(buffer));
            buffer.clear();
            buffer.writeVarInt(-1);
            assertThrows(IllegalArgumentException.class, () -> LargeFactoryCatalogCodec.read(buffer));
        } finally {
            buffer.release();
        }
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(),
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
    }

    private static ItemStack named(net.minecraft.world.item.Item item, String name) {
        var stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }
}
