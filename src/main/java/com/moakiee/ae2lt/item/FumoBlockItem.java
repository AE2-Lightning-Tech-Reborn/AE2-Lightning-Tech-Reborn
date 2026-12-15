package com.moakiee.ae2lt.item;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public class FumoBlockItem extends BlockItem {
    public FumoBlockItem(Block block, Item.Properties properties) {
        super(block, properties.useBlockDescriptionPrefix().equippable(EquipmentSlot.HEAD));
    }

}
