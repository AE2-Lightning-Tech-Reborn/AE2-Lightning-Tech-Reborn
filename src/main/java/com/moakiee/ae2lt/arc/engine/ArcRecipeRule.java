package com.moakiee.ae2lt.arc.engine;

import net.minecraft.resources.Identifier;

/** Simulator fixture pairing a compiled data pack entry with the board's physical block properties. */
public record ArcRecipeRule(Identifier id, ArcProgram program, ArcProductBehavior productBehavior,
                            boolean coldGapExempt) {}
