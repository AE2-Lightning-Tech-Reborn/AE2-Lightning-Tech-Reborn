package com.moakiee.ae2lt.mixin;

import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ExperienceOrb.class)
public interface VacuumOrbAccess {
    @Accessor("count") int ae2lt$count();
    @Accessor("count") void ae2lt$count(int count);
}
