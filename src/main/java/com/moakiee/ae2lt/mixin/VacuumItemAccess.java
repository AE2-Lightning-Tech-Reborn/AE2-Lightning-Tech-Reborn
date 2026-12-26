package com.moakiee.ae2lt.mixin;

import java.util.UUID;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemEntity.class)
public interface VacuumItemAccess {
    @Accessor("target") UUID ae2lt$target();
}
