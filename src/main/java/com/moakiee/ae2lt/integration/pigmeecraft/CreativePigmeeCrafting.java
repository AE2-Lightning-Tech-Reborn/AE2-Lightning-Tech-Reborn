package com.moakiee.ae2lt.integration.pigmeecraft;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuHost;
import com.moakiee.ae2lt.logic.tianshu.CpuInternalCoreCalculator;
import com.moakiee.ae2lt.logic.tianshu.CpuInternalCoreProfile;
import com.moakiee.ae2lt.logic.tianshu.CpuMainCoreTier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Pigmee Craft is optional. Match its actual blocks without linking any addon classes. */
@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class CreativePigmeeCrafting {
    private static final ResourceLocation DOLL = ResourceLocation.parse("pigmeecraft:creative_pigmee_fumo");
    private static final ResourceLocation BIG_UNIT = ResourceLocation.parse("pigmeecraft:big_pigmee_mentalmath_unit");
    private static final ResourceLocation UNIT = ResourceLocation.parse("pigmeecraft:pigmee_mentalmath_unit");
    /** What the doll lends to an ordinary unit: unlimited storage and multidimensional parallelism. */
    public static final CpuInternalCoreProfile BOOST =
            CpuInternalCoreCalculator.calculate(CpuMainCoreTier.MULTIDIMENSIONAL, 0, 0);

    private CreativePigmeeCrafting() {}

    /** Doll on a multidimensional unit: orders finish at once without dispatching. */
    public static boolean active(TimeWheelCraftingCpuHost host) {
        return dollOn(host, BIG_UNIT);
    }

    /** Doll on an ordinary unit: crafting stays normal, only the limits grow. */
    public static boolean boosted(TimeWheelCraftingCpuHost host) {
        return dollOn(host, UNIT);
    }

    private static boolean dollOn(TimeWheelCraftingCpuHost host, ResourceLocation unit) {
        return host instanceof BlockEntity be && !be.isRemoved()
                && unit.equals(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()))
                && be.getLevel() instanceof ServerLevel level
                && DOLL.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(be.getBlockPos().above()).getBlock()));
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        if (event.getItemStack().getItem() instanceof BlockItem item
                && DOLL.equals(BuiltInRegistries.BLOCK.getKey(item.getBlock()))) {
            event.getToolTip().add(Component.translatable("tooltip.ae2lt.creative_pigmee.perch")
                    .withStyle(ChatFormatting.GRAY));
            event.getToolTip().add(Component.translatable("tooltip.ae2lt.creative_pigmee.dream")
                    .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
        }
    }
}
