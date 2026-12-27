package com.moakiee.ae2lt.arc.engine;

import net.minecraft.resources.ResourceLocation;

/** Simulator fixture pairing a compiled data pack entry with the board's physical block properties. */
public record ArcRecipeRule(ResourceLocation id, ArcProgram program, ArcProductBehavior productBehavior,
                            boolean coldGapExempt) {}
