package com.moakiee.ae2lt.debug;

import java.util.UUID;

import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.ArmorWearer;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.NightVisionSubmodule;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.menu.hub.DeviceHubHost;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_forge_alpha")
@PrefixGameTestTemplate(false)
public final class ForgeAlphaPortGameTests {
    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void simulationRoomRecipesLoad(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        var recipe = recipes.byKey(new ResourceLocation("ae2lt", "lightning_assembly/lightning_simulation_room"));
        helper.assertTrue(recipe.orElse(null) instanceof LightningAssemblyRecipe assembly
                        && assembly.getResultStack().is(ModBlocks.LIGHTNING_SIMULATION_CHAMBER.get().asItem()),
                "the assembly recipe produces the simulation room");
        helper.assertTrue(recipes.byKey(new ResourceLocation("ae2lt", "lightning_transform/lightning_simulation_room"))
                .isPresent(), "the transformation recipe still loads");
        helper.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void ownedArmorRunsAndTransferRevokesAccess(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ArmorOwner"));
        var wolf = new Wolf(EntityType.WOLF, level) {
            @Override
            public LivingEntity getOwner() {
                return owner.getUUID().equals(getOwnerUUID()) ? owner : null;
            }
        };
        var spawn = helper.absolutePos(BlockPos.ZERO).above();
        wolf.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
        wolf.setNoAi(true);
        wolf.setTame(true);
        wolf.setOwnerUUID(owner.getUUID());
        owner.setPos(wolf.getX(), wolf.getY(), wolf.getZ() + 1);
        var armor = new ItemStack(ModItems.CELESTWEAVE_OCULUS.get());
        var registries = level.registryAccess();
        CelestweaveArmorState.setSlot(armor, registries, CelestweaveArmorState.SLOT_CORE,
                new ItemStack(ModItems.ULTIMATE_OVERLOAD_CORE.get()));
        helper.assertTrue(CelestweaveArmorState.installOneModule(armor, registries,
                new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.get())), "night vision installs");
        CelestweaveArmorState.setSubmoduleEnabled(armor, NightVisionSubmodule.INSTANCE, true);
        ArmorEnergyBuffer.write(armor, 1_000_000);
        wolf.setItemSlot(EquipmentSlot.HEAD, armor);
        level.addFreshEntity(wolf);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(ArmorWearer.isOwnedBy(wolf, owner) && DeviceHubHost.canConfigure(owner, wolf),
                    "the owner may configure nearby equipment");
            helper.assertTrue(wolf.hasEffect(MobEffects.NIGHT_VISION) && !owner.hasEffect(MobEffects.NIGHT_VISION),
                    "the wearer receives the effect");
            helper.assertTrue(ArmorWearer.actionSource(wolf).player().orElseThrow().getUUID().equals(owner.getUUID()),
                    "the network action uses the owner's identity");
            wolf.setOwnerUUID(UUID.randomUUID());
            helper.assertTrue(!DeviceHubHost.canConfigure(owner, wolf), "ownership changes revoke configuration");
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(!wolf.hasEffect(MobEffects.NIGHT_VISION), "unowned armor deactivates");
                wolf.discard();
                helper.succeed();
            });
        });
    }
}
