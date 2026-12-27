package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.util.FakePlayerFactory;

/** A mother rock's mature-cluster harvest, resolved once per datapack load on the server. */
public final class CrystalHarvestOutput implements CrystalCatalyzerOutput {
    private static final GameProfile HARVESTER = new GameProfile(
            UUID.fromString("73dfaf2c-fdc5-43a9-a9f9-89409907fc86"), "[AE2LT Harvest]");
    private final ResourceLocation block;
    private final Optional<Integer> fixedCount;
    private final Optional<Integer> harvestMultiplier;
    private LootDataManager lootRegistries;
    private ItemStack resolved = ItemStack.EMPTY;

    public CrystalHarvestOutput(ResourceLocation block, int count) {
        this(block, Optional.of(count), Optional.empty());
    }

    static CrystalHarvestOutput scaled(ResourceLocation block, int multiplier) {
        return new CrystalHarvestOutput(block, Optional.empty(), Optional.of(multiplier));
    }

    private CrystalHarvestOutput(ResourceLocation block, Optional<Integer> fixedCount, Optional<Integer> harvestMultiplier) {
        if (fixedCount.orElse(1) <= 0 || harvestMultiplier.orElse(1) <= 0) {
            throw new IllegalArgumentException("harvest count and multiplier must be positive");
        }
        this.block = java.util.Objects.requireNonNull(block, "block");
        this.fixedCount = fixedCount;
        this.harvestMultiplier = harvestMultiplier;
    }

    public ResourceLocation block() {
        return block;
    }

    @Override
    public int count() {
        return harvestMultiplier.isPresent() ? resolved.getCount() : fixedCount.orElse(1);
    }

    @Override
    public ItemStack resolve() {
        return resolved.copy();
    }

    public void resolveHarvest(ServerLevel level) {
        var registries = level.getServer().getLootData();
        if (lootRegistries == registries) return;
        lootRegistries = registries;
        resolved = ItemStack.EMPTY;
        var cluster = BuiltInRegistries.BLOCK.getOptional(block);
        if (cluster.isEmpty()) return;

        // Use the normal block-drop path, including block overrides and global loot
        // modifiers. Reading getRandomItemsRaw bypasses those and can return a different item.
        // AE2 clusters deliberately return nothing for entity-less destruction (e.g.
        // explosions). A harvesting entity is needed to model ordinary collection.
        var drops = Block.getDrops(cluster.get().defaultBlockState(), level, BlockPos.ZERO,
                null, FakePlayerFactory.get(level, HARVESTER), new ItemStack(Items.DIAMOND_PICKAXE));
        resolved = singleProduct(drops);
        if (resolved.isEmpty()) {
            LogUtils.getLogger().warn("Crystal catalyzer harvest {} has no valid single product; recipe disabled", block);
        }
    }

    /** Sum split stacks of one product. Legacy fixed-count recipes only use the drop identity. */
    ItemStack singleProduct(List<ItemStack> drops) {
        ItemStack product = ItemStack.EMPTY;
        long harvested = 0;
        for (var drop : drops) {
            if (drop.isEmpty()) continue;
            if (!product.isEmpty() && !ItemStack.isSameItemSameTags(product, drop)) {
                return ItemStack.EMPTY;
            }
            product = drop;
            harvested += drop.getCount();
        }
        if (product.isEmpty()) return ItemStack.EMPTY;
        if (harvestMultiplier.isEmpty()) return product.copyWithCount(fixedCount.orElse(1));
        int multiplier = harvestMultiplier.get();
        if (harvested > Integer.MAX_VALUE / multiplier) return ItemStack.EMPTY;
        return product.copyWithCount((int) harvested * multiplier);
    }
}
