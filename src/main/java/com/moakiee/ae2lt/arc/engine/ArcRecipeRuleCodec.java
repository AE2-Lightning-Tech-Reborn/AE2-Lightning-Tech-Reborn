package com.moakiee.ae2lt.arc.engine;

import com.mojang.serialization.MapCodec;

public final class ArcRecipeRuleCodec {
    public static final MapCodec<ArcProgram> MAP_CODEC = ArcProgramCodec.INSTANCE;

    private ArcRecipeRuleCodec() {}
}
