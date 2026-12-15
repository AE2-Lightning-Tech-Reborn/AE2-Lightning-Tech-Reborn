package com.moakiee.ae2lt.machine.largeoverload;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryApi;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.api.lightning.LightningTier;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LargeFactoryApiTest {
    private final List<ResourceLocation> registeredProcesses = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (var id : registeredProcesses) {
            LargeFactoryApi.unregisterProcess(id);
        }
        registeredProcesses.clear();
    }

    private ResourceLocation trackProcess(String id) {
        var rl = ResourceLocation.parse(id);
        registeredProcesses.add(rl);
        return rl;
    }

    @Test
    void customProcessCoreAndBaseProcessFollowAccessRules() {
        int initialCoreCount = LargeFactoryApi.registeredProcessCoreCount();
        var customCoreProcess = trackProcess("test_addon:quantum_forging");
        var customBaseProcess = trackProcess("test_addon:free_washing");

        LargeFactoryApi.registerProcessCore(customCoreProcess, ResourceLocation.parse("test_addon:quantum_core"));
        LargeFactoryApi.registerBaseProcess(customBaseProcess);

        assertTrue(LargeFactoryApi.isRegisteredProcess(customCoreProcess));
        assertTrue(LargeFactoryApi.isRegisteredProcess(customBaseProcess));
        assertEquals(initialCoreCount + 1, LargeFactoryApi.registeredProcessCoreCount());

        var lockedAccess = LargeFactoryRecipeAccess.ofIds(LargeFactoryComponent.CORE_T1, Set.of());
        assertFalse(lockedAccess.allows(customCoreProcess));
        assertTrue(lockedAccess.allows(customBaseProcess));

        var unlockedAccess = LargeFactoryRecipeAccess.ofIds(LargeFactoryComponent.CORE_T1, Set.of(customCoreProcess));
        assertTrue(unlockedAccess.allows(customCoreProcess));
        assertTrue(unlockedAccess.allows(customBaseProcess));

        var firmamentAccess = LargeFactoryRecipeAccess.ofIds(
                LargeFactoryComponent.FIRMAMENT_CORE, Set.of(customCoreProcess, customBaseProcess));
        assertFalse(firmamentAccess.allows(customCoreProcess));
        assertFalse(firmamentAccess.allows(customBaseProcess));
        assertTrue(firmamentAccess.allows(LargeFactoryRecipeAccess.Process.FIRMAMENT));
    }

    @Test
    void builtInProcessesCannotBeOverriddenOrUnregistered() {
        assertThrows(IllegalArgumentException.class, () -> LargeFactoryApi.registerProcessCore(
                LargeFactoryRecipeAccess.Process.OVERLOAD.type(), ResourceLocation.parse("test_addon:fake_core")));
        assertThrows(IllegalArgumentException.class, () -> LargeFactoryApi.registerBaseProcess(
                LargeFactoryRecipeAccess.Process.SIMULATION.type()));
        assertThrows(IllegalArgumentException.class, () -> LargeFactoryApi.unregisterProcess(
                LargeFactoryRecipeAccess.Process.FIRMAMENT.type()));
    }

    @Test
    void registeringAdapterOrRecipeRequiresExistingProcess() {
        var missing = ResourceLocation.parse("test_addon:not_registered");
        assertThrows(IllegalArgumentException.class, () -> LargeFactoryApi.registerRecipeType(
                missing, ResourceLocation.parse("minecraft:smelting"), (h, m) -> null));
        assertThrows(IllegalArgumentException.class, () -> LargeFactoryApi.addRecipe(
                missing, ResourceLocation.parse("test_addon:r1"), b -> b
                        .itemInput("minecraft:stone", 1)
                        .itemOutput("minecraft:diamond", 1)));
    }

    @Test
    void customRecipeSupportsHighExtremeAndMixedLightningCosts() {
        var processId = trackProcess("test_addon:lightning_forge");
        LargeFactoryApi.registerProcessCore(processId, ResourceLocation.parse("test_addon:forge_core"));

        AEKey fakeIn = new DummyKey("in");
        AEKey fakeOut = new DummyKey("out");

        var defaultDef = LargeFactoryRecipeDefinition.builder("test_addon:default_lightning")
                .input(fakeIn::equals, 2)
                .output(fakeOut, 1)
                .energy(1_000)
                .build();
        var defaultRecipe = LargeFactoryRecipes.convertDefinition(processId, defaultDef);
        assertNotNull(defaultRecipe);
        assertEquals(processId, defaultRecipe.processId());
        assertNull(defaultRecipe.process());
        assertEquals(new LargeFactoryLightningCost(1, 0), defaultRecipe.lightning());
        assertEquals(1_000L, defaultRecipe.energy());

        var mixedDef = LargeFactoryRecipeDefinition.builder("test_addon:mixed_lightning")
                .input(fakeIn::equals, 4)
                .output(fakeOut, 2)
                .energy(25_000)
                .highVoltage(3)
                .extremeHighVoltage(2)
                .build();
        var mixedRecipe = LargeFactoryRecipes.convertDefinition(processId, mixedDef);
        assertNotNull(mixedRecipe);
        assertEquals(new LargeFactoryLightningCost(3, 2), mixedRecipe.lightning());

        var ehvTierDef = LargeFactoryRecipeDefinition.builder("test_addon:ehv_tier")
                .input(fakeIn::equals, 1)
                .output(fakeOut, 1)
                .lightning(LightningTier.EXTREME_HIGH_VOLTAGE, 5)
                .build();
        assertEquals(0L, ehvTierDef.highVoltage());
        assertEquals(5L, ehvTierDef.extremeHighVoltage());

        var stringTierDef = LargeFactoryRecipeDefinition.builder("test_addon:string_tier")
                .input(fakeIn::equals, 1)
                .output(fakeOut, 1)
                .lightning("extreme_high_voltage", 7)
                .build();
        assertEquals(7L, stringTierDef.extremeHighVoltage());
    }

    @Test
    void customRecipesAndAdaptersCanBeReplacedAndCleared() {
        var processId = trackProcess("test_addon:reloadable");
        LargeFactoryApi.registerProcessCore(processId, ResourceLocation.parse("test_addon:reload_core"));

        var recipeId = ResourceLocation.parse("test_addon:op");
        LargeFactoryApi.addRecipe(processId, recipeId, b -> b
                .itemInput("minecraft:stone", 2)
                .itemOutput("minecraft:diamond", 1)
                .energy(500)
                .highVoltage(2));
        assertEquals(1, LargeFactoryProcessRegistry.customRecipesSnapshot().stream()
                .filter(e -> e.getKey().equals(processId)).count());

        LargeFactoryApi.addRecipe(processId, recipeId, b -> b
                .itemInput("minecraft:stone", 4)
                .itemOutput("minecraft:diamond", 2)
                .energy(1_000)
                .extremeHighVoltage(1));
        var updated = LargeFactoryProcessRegistry.customRecipesSnapshot().stream()
                .filter(e -> e.getKey().equals(processId)).toList();
        assertEquals(1, updated.size());
        assertEquals(1L, updated.getFirst().getValue().extremeHighVoltage());

        LargeFactoryApi.registerRecipeType(processId, ResourceLocation.parse("minecraft:smelting"), (h, m) -> null);
        assertTrue(LargeFactoryApi.unregisterRecipeType(processId, ResourceLocation.parse("minecraft:smelting")));
        assertFalse(LargeFactoryApi.unregisterRecipeType(processId, ResourceLocation.parse("minecraft:smelting")));

        LargeFactoryApi.clearCustomRecipes(processId);
        assertEquals(0, LargeFactoryProcessRegistry.customRecipesSnapshot().stream()
                .filter(e -> e.getKey().equals(processId)).count());
    }

    private static final class DummyKey extends AEKey {
        private final String id;

        private DummyKey(String id) {
            this.id = id;
        }

        @Override
        public appeng.api.stacks.AEKeyType getType() {
            return null;
        }

        @Override
        public AEKey dropSecondary() {
            return this;
        }

        @Override
        public net.minecraft.nbt.CompoundTag toTag(net.minecraft.core.HolderLookup.Provider registries) {
            return new net.minecraft.nbt.CompoundTag();
        }

        @Override
        public Object getPrimaryKey() {
            return id;
        }

        @Override
        public ResourceLocation getId() {
            return ResourceLocation.parse("test_addon:" + id);
        }

        @Override
        public void writeToPacket(net.minecraft.network.RegistryFriendlyByteBuf data) {
        }

        @Override
        protected net.minecraft.network.chat.Component computeDisplayName() {
            return net.minecraft.network.chat.Component.literal(id);
        }

        @Override
        public void addDrops(long amount, List<net.minecraft.world.item.ItemStack> drops,
                net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        }

        @Override
        public boolean hasComponents() {
            return false;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof DummyKey other && id.equals(other.id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }
    }
}
