package com.moakiee.ae2lt.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * Custom RenderType definitions for ae2lt overlays.
 * Extends RenderType to access protected RenderStateShard fields.
 */
public class Ae2ltRenderTypes extends RenderType {

    private static RenderType FACE_SEE_THROUGH;
    private static RenderType MULTIBLOCK_GHOST;
    private static final RenderType GUI_FLUID_ICON = create("ae2lt_gui_fluid_icon",
            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, false))
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    private Ae2ltRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode,
            int bufferSize, boolean affectsCrumbling, boolean sortOnUpload,
            Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }

    public static RenderType guiFluidIcon() {
        return GUI_FLUID_ICON;
    }

    /**
     * A face render type that uses GREATER depth test,
     * so geometry behind opaque blocks becomes visible (see-through effect).
     */
    public static RenderType getFaceSeeThrough() {
        if (FACE_SEE_THROUGH == null) {
            FACE_SEE_THROUGH = create("ae2lt_face_see_through",
                    DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES, 65536, false, false,
                    CompositeState.builder()
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setTextureState(NO_TEXTURE)
                            .setLightmapState(NO_LIGHTMAP)
                            .setDepthTestState(GREATER_DEPTH_TEST)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .setShaderState(POSITION_COLOR_SHADER)
                            .createCompositeState(false));
        }
        return FACE_SEE_THROUGH;
    }

    /**
     * Translucent block ghost render type that tests against world depth without writing to the
     * depth buffer, preventing inter-block depth fighting on large multiblock projections.
     */
    public static RenderType multiblockGhost() {
        if (MULTIBLOCK_GHOST == null) {
            MULTIBLOCK_GHOST = create("ae2lt_multiblock_ghost",
                    DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 262144, false, true,
                    CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                            .setTextureState(new TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            .createCompositeState(false));
        }
        return MULTIBLOCK_GHOST;
    }
}
