package com.moakiee.ae2lt.debug;

import java.util.List;
import java.util.UUID;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.moakiee.ae2lt.blockentity.TianshuPatternStorageBlockEntity;
import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.ArmorWearer;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.VisualEnhancementSubmodule;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.menu.TianshuPatternStorageMenu;
import com.moakiee.ae2lt.menu.hub.DeviceHubHost;
import com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.ClickType;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_forge_alpha")
@PrefixGameTestTemplate(false)
public final class ForgeAlphaPortGameTests {
    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void closedLoopWarehousePreservesPatterns(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.CLOSED_LOOP_PATTERN_STORAGE.get());
        var warehouse = (TianshuPatternStorageBlockEntity) helper.getBlockEntity(pos);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PatternStorageQA"));
        player.setPos(warehouse.getBlockPos().getCenter());
        var menu = new TianshuPatternStorageMenu(1, player.getInventory(), warehouse);
        player.containerMenu = menu;

        var seed = new GenericStack(AEItemKey.of(Items.DIAMOND), 1);
        var input = new GenericStack(AEItemKey.of(Items.REDSTONE), 1);
        var output = new GenericStack(AEItemKey.of(Items.PAPER), 1);
        var member = PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{seed, input}, new GenericStack[]{seed, output});
        var payload = new ClosedLoopPatternPayload(List.of(new ClosedLoopMemberPattern(
                SourcePatternSnapshot.fromItemStack(member), 1)),
                List.of(seed), List.of(input), List.of(output), 1, 1, true);
        var pattern = ((ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get())
                .createStack(payload, level.registryAccess());
        int hotbar = menu.slots.stream().filter(slot -> slot.container == player.getInventory()
                && slot.getContainerSlot() == 0).findFirst().orElseThrow().index;
        player.getInventory().setItem(0, pattern.copy());
        menu.quickMoveStack(player, hotbar);
        helper.assertTrue(warehouse.patterns().size() == 1 && player.getInventory().getItem(0).isEmpty(),
                "shift insertion transfers exactly one pattern");
        menu.quickMoveStack(player, 0);
        helper.assertTrue(warehouse.patterns().isEmpty() && player.getInventory().countItem(pattern.getItem()) == 1,
                "shift extraction transfers exactly one pattern");

        var source = warehouse.getTerminalPatternInventory();
        source.insertItem(5, pattern.copy(), false);
        menu.clicked(5, 0, ClickType.PICKUP, player);
        menu.clicked(7, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().isEmpty() && source.getStackInSlot(5).isEmpty()
                && ItemStack.matches(pattern, source.getStackInSlot(7)), "moving slots preserves the stored pattern");
        var restored = new TianshuPatternStorageBlockEntity(warehouse.getBlockPos(), warehouse.getBlockState());
        restored.setLevel(level);
        restored.load(warehouse.saveWithoutMetadata());
        helper.assertTrue(restored.patterns().size() == 1
                && ItemStack.matches(pattern, restored.getTerminalPatternInventory().getStackInSlot(0)),
                "the edited warehouse persists its payload");
        player.containerMenu = player.inventoryMenu;
        helper.succeed();
    }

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
                new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_VISUAL_ENHANCEMENT.get())), "night vision installs");
        CelestweaveArmorState.setSubmoduleEnabled(armor, VisualEnhancementSubmodule.INSTANCE, true);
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
