package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.moakiee.ae2lt.item.railgun.RailgunEnergyRules;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@GameTestHolder("ae2lt_tiangong")
@PrefixGameTestTemplate(false)
public final class TiangongCombatGameTests {
    private static FakePlayer wield(GameTestHelper helper, ItemStack tool) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "MeleeQA")) {
            @Override
            public float getAttackStrengthScale(float partialTick) {
                return 1;
            }
        };
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.parse("apothic_attributes:crit_chance"))
                .map(player::getAttribute).ifPresent(attribute -> attribute.setBaseValue(0));
        tool.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            var instance = player.getAttribute(attribute);
            if (instance != null) instance.addOrUpdateTransientModifier(modifier);
        });
        return player;
    }

    @GameTest(template = "empty")
    public static void meleeControlsAndAttributes(GameTestHelper helper) {
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        for (var module : List.of(ModItems.RAILGUN_MODULE_COMPUTE, ModItems.RAILGUN_MODULE_ACCELERATION)) {
            for (int index = 0; index < 2; index++) {
                helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, module.toStack()), "install combat module");
            }
        }
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.SWORD));
        var player = wield(helper, tool);
        helper.assertTrue(player.getAttributeValue(Attributes.ATTACK_DAMAGE) == 40
                && Math.abs(player.getAttributeValue(Attributes.ATTACK_SPEED) - 11.6) < 0.001, "sword 40 / 11.6");
        helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack()), "execution");
        helper.assertTrue(wield(helper, tool).getAttributeValue(Attributes.ATTACK_DAMAGE) == 332, "replace base before adding compute");
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.RAILGUN));
        helper.assertTrue(wield(helper, tool).getAttributeValue(Attributes.ATTACK_DAMAGE) == 1, "no carry into gun form");
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT);
        var session = new PhaseSession(player, null, false);
        session.context = new PhaseActions(player, player.getUUID(), PhaseStorage.get(player).own(player));
        var rows = new PhaseRows(session).build();
        var speed = rows.stream().filter(row -> row.moduleId().equals("TOOL:@acceleration")
                && row.optionKey().equals("speed")).findFirst().orElseThrow();
        helper.assertTrue(session.actions.get(speed.action()).test(new PhasePackets.Request(PhasePackets.START, 0, false, "3.7", 0)),
                "set precise speed in default form without railgun form");
        PhaseRuntime.refresh(player);
        helper.assertTrue(Math.abs(wield(helper, tool).getAttributeValue(Attributes.ATTACK_SPEED) - 4.9) < 0.001,
                "automatic form uses pick base speed plus selected bonus");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void executionStaysOnPrimaryAndCollectsLoot(GameTestHelper helper) {
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        for (var module : List.of(ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION, ModItems.MAGNET_MODULE)) {
            helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, module.toStack()), "execution and magnet");
        }
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.SWORD));
        var player = wield(helper, tool);
        var origin = new BlockPos(2, 2, 2);
        var primary = helper.spawn(EntityType.COW, origin);
        var nearby = helper.spawn(EntityType.COW, origin.east());
        player.setPos(helper.absolutePos(origin.south()).getCenter());
        player.setOnGround(true);
        player.attack(primary);
        helper.assertTrue(!primary.isAlive() && player.getInventory().countItem(Items.BEEF) > 0,
                "execution attributes loot to the wielded magnet");
        helper.assertTrue(nearby.isAlive() && nearby.getHealth() < nearby.getMaxHealth(), "sweep hurts without executing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void directMeleeExecution(GameTestHelper helper) {
        for (boolean multi : List.of(false, true)) {
            var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
            var module = multi ? ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION : ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION;
            helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, module.toStack()), "install execution");
            helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, ModItems.ENERGY_MODULE_T1.toStack())
                    && !TiangongModuleStorage.INSTANCE.canInstallOne(tool, ModItems.ENERGY_MODULE_T2.toStack()),
                    "one energy module without railgun form");
            var player = wield(helper, tool);
            for (var mode : RailgunExecutionMode.values()) {
                tool.set(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT.withExecutionMode(mode));
                long cost = RailgunEnergyRules.overloadExecutionCostFe();
                RailgunEnergyBuffer.write(tool, cost);
                var target = helper.spawn(EntityType.COW, new BlockPos(2, 2, 2));
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
                target.setHealth(1000);
                player.attack(target);
                if (multi) {
                    helper.assertTrue(!target.isAlive(), "multi " + mode + " kills on direct hit");
                    helper.assertTrue(target.isRemoved() == (mode == RailgunExecutionMode.FORCED), "only forced removes");
                } else {
                    float expected = mode == RailgunExecutionMode.PERCENTAGE ? 500 : 700;
                    helper.assertTrue(Math.abs(target.getHealth() - expected) < 0.01, "single application " + mode + " got " + target.getHealth());
                }
                helper.assertTrue(RailgunEnergyBuffer.read(tool) == (multi || mode == RailgunExecutionMode.OFF ? cost : 0), "surcharge " + mode);
                if (!multi && mode.entersExecutionFlow()) {
                    target.setHealth(1000);
                    target.invulnerableTime = 0;
                    RailgunEnergyBuffer.write(tool, cost);
                    player.attack(target);
                    helper.assertTrue(target.getHealth() == 400, "remember health across healing");
                }
                target.discard();
            }
        }
        helper.succeed();
    }
}
