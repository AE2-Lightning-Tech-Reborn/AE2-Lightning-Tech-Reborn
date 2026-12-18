package com.moakiee.ae2lt.event;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.IdentityHashMap;

import com.moakiee.ae2lt.testing.MinecraftTestBootstrap;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.junit.jupiter.api.Test;

class NaturalLightningTransformationHandlerTest {
    @Test
    void recognizesVanillaRodAndVariantsButNotOtherCopperBlocks() throws Exception {
        MinecraftTestBootstrap.bootstrap();
        var registry = (MappedRegistry<?>) BuiltInRegistries.BLOCK;
        var frozen = MappedRegistry.class.getDeclaredField("frozen");
        var holders = MappedRegistry.class.getDeclaredField("unregisteredIntrusiveHolders");
        frozen.setAccessible(true);
        holders.setAccessible(true);
        var wasFrozen = frozen.getBoolean(registry);
        var previousHolders = holders.get(registry);
        LightningRodBlock rodVariant;
        try {
            registry.unfreeze();
            holders.set(registry, new IdentityHashMap<>());
            rodVariant = new LightningRodBlock(BlockBehaviour.Properties.copy(Blocks.LIGHTNING_ROD)) {};
        } finally {
            holders.set(registry, previousHolders);
            frozen.setBoolean(registry, wasFrozen);
        }

        assertTrue(NaturalLightningTransformationHandler.isLightningRod(Blocks.LIGHTNING_ROD.defaultBlockState()));
        assertTrue(NaturalLightningTransformationHandler.isLightningRod(rodVariant.defaultBlockState()));
        assertFalse(NaturalLightningTransformationHandler.isLightningRod(Blocks.COPPER_BLOCK.defaultBlockState()));
    }
}
