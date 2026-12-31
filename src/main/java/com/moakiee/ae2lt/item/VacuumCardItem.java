package com.moakiee.ae2lt.item;

import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;

import appeng.items.materials.UpgradeCardItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class VacuumCardItem extends UpgradeCardItem {
    public VacuumCardItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(Component.translatable("tooltip.ae2lt.vacuum_card").withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, context, display, lines, flag);
    }
}
