package com.moakiee.ae2lt.mixin;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.item.ItemEntity;

@Mixin(ItemEntity.class)
public interface ItemEntityTargetAccessor {
    @Accessor("target")
    @Nullable UUID ae2lt$getTarget();
}
