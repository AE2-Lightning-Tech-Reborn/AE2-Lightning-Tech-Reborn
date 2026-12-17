package com.moakiee.ae2lt.tiangong;

import java.util.Locale;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import com.moakiee.ae2lt.registry.ModItems;

public enum Form implements StringRepresentable {
    AUTO(() -> Items.NETHERITE_PICKAXE),
    PICK(() -> Items.NETHERITE_PICKAXE),
    AXE(() -> Items.NETHERITE_AXE),
    SHOVEL(() -> Items.NETHERITE_SHOVEL),
    HOE(() -> Items.NETHERITE_HOE),
    SHEARS(() -> Items.SHEARS),
    SWORD(() -> Items.NETHERITE_SWORD),
    TRIDENT(() -> Items.TRIDENT),
    MACE(() -> Items.MACE),
    RAILGUN(() -> ModItems.ELECTROMAGNETIC_RAILGUN.get()),
    WRENCH(() -> appeng.core.definitions.AEItems.CERTUS_QUARTZ_WRENCH.asItem());

    private final Supplier<Item> item;

    Form(Supplier<Item> item) {
        this.item = item;
    }

    public Item item() {
        return item.get();
    }

    public Component title() {
        return Component.translatable("ae2lt.tiangong.form." + getSerializedName());
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    boolean effective(BlockState state) {
        var tool = item().components().get(net.minecraft.core.component.DataComponents.TOOL);
        return tool != null && tool.getMiningSpeed(state) > 1
                && (!state.requiresCorrectToolForDrops() || tool.isCorrectForDrops(state));
    }

    public static Form of(ItemStack stack) {
        return TiangongItem.settings(stack).form();
    }
}
