package com.moakiee.ae2lt.lightning;

import com.moakiee.ae2lt.event.NaturalLightningTransformationHandler;
import com.moakiee.ae2lt.registry.ModAttachmentTypes;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class LightningProtectionGameTests {
    public static void protectsRecipeInputsAndOutputs(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipes = level.recipeAccess().recipeMap().byType(ModRecipeTypes.LIGHTNING_TRANSFORM_TYPE.get());
        helper.assertTrue(!recipes.isEmpty(), "Expected lightning transform recipes");
        for (var holder : recipes) {
            var recipe = holder.value();
            for (var input : recipe.inputs()) {
                input.ingredient().items().forEach(item -> checkProtection(helper, new ItemStack(item.value())));
            }
            checkProtection(helper, recipe.getResultItem(level.registryAccess()).copyWithCount(1));
        }

        var ordinary = new ItemEntity(level, 0, 0, 0, new ItemStack(Items.STICK));
        ordinary.hurt(level.damageSources().inFire(), 10);
        helper.assertTrue(!ordinary.isAlive(), "Unrelated items must still burn");
        helper.succeed();
    }

    private static void checkProtection(GameTestHelper helper, ItemStack stack) {
        var level = helper.getLevel();
        var item = new ItemEntity(level, 0, 0, 0, stack);
        var damage = level.damageSources();
        for (var source : List.of(damage.lightningBolt(), damage.inFire(), damage.onFire(), damage.lava())) {
            item.setRemainingFireTicks(40);
            item.hurt(source, 10);
            helper.assertTrue(item.isAlive() && item.getRemainingFireTicks() <= 0,
                    "Missing protection for " + stack + " against " + source);
        }
        item.hurt(damage.generic(), 10);
        helper.assertTrue(!item.isAlive(), "Lightning protection blocked unrelated damage for " + stack);
    }

    public static void weatherLightningTriggersNaturalRecipe(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipe = level.recipeAccess().recipeMap().byType(ModRecipeTypes.LIGHTNING_STRIKE_TYPE.get()).stream()
                .map(holder -> holder.value())
                .filter(r -> r.requiresNaturalLightning()
                        && r.centerOutput() == ModBlocks.FLAWLESS_BUDDING_OVERLOAD_CRYSTAL.get())
                .findFirst().orElseThrow();
        var center = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(center, recipe.centerInput().defaultBlockState());
        for (var req : recipe.requirements()) {
            level.setBlockAndUpdate(center.offset(req.offset()), req.block().defaultBlockState());
        }
        var rod = center.above();
        level.setBlockAndUpdate(rod, Blocks.LIGHTNING_ROD.defaultBlockState());

        var area = new AABB(rod).inflate(150);
        var existing = level.getEntitiesOfClass(LightningBolt.class, area);
        var chunk = level.getChunkAt(rod);
        float rain = level.getRainLevel(1);
        float thunder = level.getThunderLevel(1);
        try {
            level.setRainLevel(1);
            level.setThunderLevel(1);
            // Force the vanilla 1/100000 weather roll, without setting LT's origin tag.
            level.getRandom().setSeed(49501L);
            level.tickThunder(chunk);
        } finally {
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
        }
        var bolts = level.getEntitiesOfClass(LightningBolt.class, area, bolt -> !existing.contains(bolt));
        helper.assertTrue(bolts.size() == 1, "Expected one vanilla weather strike");
        var bolt = bolts.getFirst();
        helper.assertTrue(bolt.getPersistentData().getBooleanOr(
                NaturalLightningTransformationHandler.NATURAL_WEATHER_LIGHTNING_TAG, false)
                && bolt.getData(ModAttachmentTypes.NATURAL_LIGHTNING), "Weather origin missing at entity join");
        // Keep the test independent of other rods in the same GameTest world.
        bolt.setPos(Vec3.atBottomCenterOf(rod.above()));
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(level.getBlockState(center).is(recipe.centerOutput()),
                    "Natural strike did not convert the flawless crystal");
            helper.succeed();
        });
    }

    public static void protectionOutlastsTransformLock(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        var center = Vec3.atCenterOf(pos);
        var input = new ItemEntity(level, center.x, center.y, center.z,
                new ItemStack(ModBlocks.DAMAGED_BUDDING_OVERLOAD_CRYSTAL.get()));
        level.addFreshEntity(input);
        var bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
        bolt.setPos(center);
        LightningTransformService.handleLightning(level, bolt);
        var area = new AABB(pos).inflate(1);
        var outputs = level.getEntitiesOfClass(ItemEntity.class, area,
                e -> e.getItem().is(ModBlocks.CRACKED_BUDDING_OVERLOAD_CRYSTAL.get().asItem()));
        helper.assertTrue(outputs.size() == 1 && !input.isAlive(), "Expected the first lightning transform");
        var output = outputs.get(0);
        output.setNoGravity(true);
        helper.assertTrue(!ProtectedItemEntityHelper.canParticipateInTransform(output, level.getGameTime()),
                "Fresh output must not immediately transform again");
        helper.runAfterDelay(LightningTransformRules.OUTPUT_PROTECTION_TICKS + 1, () -> {
            helper.assertTrue(!ProtectedItemEntityHelper.isProtectedItem(output), "Timed protection did not expire");
            output.hurt(level.damageSources().lightningBolt(), 10);
            output.hurt(level.damageSources().onFire(), 10);
            helper.assertTrue(output.isAlive(), "Output lost damage protection after the cooldown");

            // Let the real bolt tick run both the recipe dispatcher and vanilla damage.
            var control = new ItemEntity(level, center.x, center.y, center.z, new ItemStack(Items.STICK));
            var droppedResult = new ItemEntity(level, center.x, center.y, center.z,
                    new ItemStack(ModBlocks.LIGHTNING_COLLECTOR.get()));
            level.addFreshEntity(droppedResult);
            level.addFreshEntity(control);
            level.addFreshEntity(bolt);
            helper.assertTrue(!bolt.getPersistentData().getBooleanOr(
                    NaturalLightningTransformationHandler.NATURAL_WEATHER_LIGHTNING_TAG, false)
                    && !bolt.getData(ModAttachmentTypes.NATURAL_LIGHTNING), "Artificial bolt marked as weather");
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(droppedResult.isAlive() && !droppedResult.isOnFire(),
                        "A re-dropped recipe result must survive a bolt without a timed lock");
                helper.assertTrue(!control.isAlive(), "Unrelated drop should be struck by lightning");
                helper.assertTrue(!output.isAlive() && !level.getEntitiesOfClass(ItemEntity.class, area,
                        e -> e.getItem().is(ModBlocks.FLAWED_BUDDING_OVERLOAD_CRYSTAL.get().asItem())).isEmpty(),
                        "Protected intermediate must remain usable by the next lightning recipe");
                helper.succeed();
            });
        });
    }
}
