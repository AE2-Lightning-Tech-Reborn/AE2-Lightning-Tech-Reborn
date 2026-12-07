package com.moakiee.ae2lt.gametest;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.api.cell.MysteriousCellRewards;
import com.moakiee.ae2lt.blockentity.FumoBlockEntity;
import com.moakiee.ae2lt.blockentity.MiningFactoryBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedIOPortBlockEntity;
import com.moakiee.ae2lt.machine.miningfactory.MiningFactoryInventory;
import com.moakiee.ae2lt.item.FixedInfiniteCellItem;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModFumos;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.fml.ModList;

@GameTestHolder(AE2LightningTech.MODID)
@PrefixGameTestTemplate(false)
public final class UpstreamPortGameTests {
    private UpstreamPortGameTests() {}

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void extractedContentLeavesAuthorDollsAndProgression(GameTestHelper helper) {
        var moakieePos = new BlockPos(1, 2, 1);
        var cystrysuPos = new BlockPos(3, 2, 1);
        helper.setBlock(moakieePos, ModFumos.MOAKIEE_FUMO.get());
        helper.setBlock(cystrysuPos, ModFumos.CYSTRYSU_FUMO.get());
        for (var pos : new BlockPos[] {moakieePos, cystrysuPos}) {
            helper.assertTrue(helper.getBlockEntity(pos) instanceof FumoBlockEntity doll
                    && doll.saveWithId().getString("id").equals("ae2lt:fumo"), "Author doll lost its block entity");
        }
        var advancements = helper.getLevel().getServer().getAdvancements();
        var parent = advancements.getAdvancement(new ResourceLocation("ae2lt", "main/lightning_collapse_matrix"));
        for (var name : new String[] {"multidimensional_expansion", "thunderstorm_generator", "observable_black_hole"}) {
            var advancement = advancements.getAdvancement(new ResourceLocation("ae2lt", "main/" + name));
            helper.assertTrue(parent != null && advancement != null && advancement.getParent() == parent,
                    "Incorrect parent for " + name);
        }
        if (!ModList.get().isLoaded("pigmeecraft")) {
            helper.assertTrue(MysteriousCellRewards.rareWeight() == 0, "Unexpected standalone rare reward");
            helper.assertTrue(FixedInfiniteCellItem.CellOutcome.fromTypeId((byte) 4)
                    == FixedInfiniteCellItem.CellOutcome.LIGHTNING_ROD, "Legacy reward needs a standalone fallback");
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void machineRegistrationsAndAutomationLoad(GameTestHelper helper) {
        var miningPos = new BlockPos(2, 2, 2);
        helper.setBlock(miningPos, ModBlocks.MINING_FACTORY.get());
        helper.setBlock(new BlockPos(4, 2, 2), ModBlocks.OVERLOADED_IO_PORT.get());
        helper.assertTrue(helper.getBlockEntity(miningPos) instanceof MiningFactoryBlockEntity,
                "Mining factory block entity must be registered");
        helper.assertTrue(helper.getBlockEntity(new BlockPos(4, 2, 2)) instanceof OverloadedIOPortBlockEntity,
                "IO port block entity must be registered");
        var mining = (MiningFactoryBlockEntity) helper.getBlockEntity(miningPos);
        var automation = mining.getAutomationInventory();
        helper.assertTrue(automation.insertItem(MiningFactoryInventory.INPUT,
                new ItemStack(Items.STONE, 1000), false).isEmpty(), "Automation must accept large input stacks");
        helper.assertTrue(automation.extractItem(MiningFactoryInventory.INPUT, 1000, false).isEmpty(),
                "Automation must not extract inputs");
        mining.getInventory().insertOutput(new ItemStack(Items.DIAMOND, 1000));
        helper.assertTrue(automation.extractItem(MiningFactoryInventory.OUTPUT, 1000, false).getCount() == 1000,
                "Automation must extract generated outputs");
        helper.succeed();
    }
}
