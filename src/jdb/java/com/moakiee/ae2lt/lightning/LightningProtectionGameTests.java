package com.moakiee.ae2lt.lightning;

import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_collector")
@PrefixGameTestTemplate(false)
public final class LightningProtectionGameTests {
    @GameTest(template = "empty")
    public static void protectsRecipeInputsAndOutputs(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipes = level.getRecipeManager().getAllRecipesFor(ModRecipeTypes.LIGHTNING_TRANSFORM_TYPE.get());
        helper.assertTrue(!recipes.isEmpty(), "Expected lightning transform recipes");
        for (var holder : recipes) {
            var recipe = holder.value();
            for (var input : recipe.inputs()) {
                for (var example : input.ingredient().getItems()) {
                    checkProtection(helper, example.copyWithCount(1));
                }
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

    @GameTest(template = "empty")
    public static void protectionOutlastsTransformLock(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        var center = Vec3.atCenterOf(pos);
        var input = new ItemEntity(level, center.x, center.y, center.z,
                new ItemStack(ModBlocks.DAMAGED_BUDDING_OVERLOAD_CRYSTAL.get()));
        level.addFreshEntity(input);
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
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
