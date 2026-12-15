package com.moakiee.ae2lt.client.core;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

final class CoreEffectRenderTypes {
    private static final RenderType TIANSHU = create("tianshu", CoreEffectShaders.tianshu());
    private static final RenderType MATRIX_CORE = create("matrix_core", CoreEffectShaders.matrixCore());
    private static final RenderType MATRIX_GLOW = create("matrix_glow", CoreEffectShaders.matrixGlow());
    private static final RenderType TIANSHU_FALLBACK = create("tianshu_fallback", CoreEffectShaders.tianshuFallback());
    private static final RenderType MATRIX_CORE_FALLBACK = create("matrix_core_fallback", CoreEffectShaders.matrixCoreFallback());
    private static final RenderType MATRIX_GLOW_FALLBACK = create("matrix_glow_fallback", CoreEffectShaders.matrixGlowFallback());

    private CoreEffectRenderTypes() {
    }

    static RenderType tianshu(boolean shaderPackActive) {
        return shaderPackActive ? TIANSHU_FALLBACK : TIANSHU;
    }

    static RenderType matrixCore(boolean shaderPackActive) {
        return shaderPackActive ? MATRIX_CORE_FALLBACK : MATRIX_CORE;
    }

    static RenderType matrixGlow(boolean shaderPackActive) {
        return shaderPackActive ? MATRIX_GLOW_FALLBACK : MATRIX_GLOW;
    }

    private static RenderType create(String name, RenderPipeline pipeline) {
        var builder = RenderSetup.builder(pipeline);
        return RenderType.create("ae2lt_core_effect_" + name, builder.createRenderSetup());
    }
}
