package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.ScreenStyle;
import java.util.ArrayList;
import java.util.List;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.math.Size;
import com.moakiee.ae2lt.mixin.client.BlitterAccessor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** An atlas region with LDLib textures and native immediate draws at fixed reference dimensions. */
public record LdlibStyleSprite(ResourceLocation texture, Size atlasSize, int x, int y, int width, int height) {
    private static final int PANEL_BORDER = 4;
    private static final int PANEL_ATLAS_SIZE = 256;
    private static final int PANEL_TILE = PANEL_ATLAS_SIZE - 2 * PANEL_BORDER;
    private static final LdlibStyleSprite PANEL_ATLAS = new LdlibStyleSprite(
            ResourceLocation.fromNamespaceAndPath("ae2", "textures/guis/background.png"),
            PANEL_ATLAS_SIZE, PANEL_ATLAS_SIZE);

    /** Style artwork only; the owning screen's root owns its render lifecycle. */
    public static IGuiTexture background(ScreenStyle style) {
        var parts = new ArrayList<IGuiTexture>();
        var panel = style.getGeneratedBackground();
        if (panel != null && panel.getWidth() >= 2 * PANEL_BORDER && panel.getHeight() >= 2 * PANEL_BORDER) {
            addPanel(parts, panel.getWidth(), panel.getHeight());
        }
        var image = style.getBackground();
        if (image != null) {
            var sprite = from(image);
            parts.add(sprite.fixedSlice(0, 0, sprite.width(), sprite.height()));
        }
        return (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            for (var part : parts) part.draw(graphics, mouseX, mouseY, x, y, width, height, ticks);
        };
    }

    private static void addPanel(List<IGuiTexture> parts, int width, int height) {
        int edge = PANEL_BORDER;
        int atlasEnd = PANEL_ATLAS_SIZE - edge;
        int right = width - edge;
        int bottom = height - edge;
        int innerWidth = right - edge;
        int innerHeight = bottom - edge;
        panelPart(parts, 0, 0, edge, edge, 0, 0);
        panelPart(parts, atlasEnd, 0, edge, edge, right, 0);
        panelPart(parts, 0, atlasEnd, edge, edge, 0, bottom);
        panelPart(parts, atlasEnd, atlasEnd, edge, edge, right, bottom);
        // Preserve cropped 248px tiles, including partial right and bottom tiles.
        for (int offsetX = 0; offsetX < innerWidth; offsetX += PANEL_TILE) {
            int tileWidth = Math.min(PANEL_TILE, innerWidth - offsetX);
            int x = edge + offsetX;
            panelPart(parts, edge, 0, tileWidth, edge, x, 0);
            panelPart(parts, edge, atlasEnd, tileWidth, edge, x, bottom);
            for (int offsetY = 0; offsetY < innerHeight; offsetY += PANEL_TILE) {
                int tileHeight = Math.min(PANEL_TILE, innerHeight - offsetY);
                panelPart(parts, edge, edge, tileWidth, tileHeight, x, edge + offsetY);
            }
        }
        for (int offsetY = 0; offsetY < innerHeight; offsetY += PANEL_TILE) {
            int tileHeight = Math.min(PANEL_TILE, innerHeight - offsetY);
            int y = edge + offsetY;
            panelPart(parts, 0, edge, edge, tileHeight, 0, y);
            panelPart(parts, atlasEnd, edge, edge, tileHeight, right, y);
        }
    }

    private static void panelPart(List<IGuiTexture> parts, int u, int v, int width, int height, int x, int y) {
        var texture = PANEL_ATLAS.slice(u, v, width, height);
        parts.add((graphics, mouseX, mouseY, left, top, boxWidth, boxHeight, ticks) ->
                texture.draw(graphics, mouseX, mouseY, left + x, top + y, width, height, ticks));
    }

    public LdlibStyleSprite(ResourceLocation texture, int width, int height) {
        this(texture, Size.of(width, height), 0, 0, width, height);
    }

    public static LdlibStyleSprite from(Blitter image) {
        var atlas = (BlitterAccessor) (Object) image;
        return new LdlibStyleSprite(atlas.ae2lt$getTexture(),
                Size.of(atlas.ae2lt$getReferenceWidth(), atlas.ae2lt$getReferenceHeight()),
                image.getSrcX(), image.getSrcY(), image.getSrcWidth(), image.getSrcHeight());
    }

    public SpriteTexture full() {
        return slice(0, 0, width, height);
    }

    public SpriteTexture slice(int offsetX, int offsetY, int width, int height) {
        // The reference size keeps UVs stable when a resource pack scales an atlas.
        return new AtlasSpriteTexture(atlasSize).setImageLocation(texture)
                .setSprite(x + offsetX, y + offsetY, width, height);
    }

    public void draw(GuiGraphics graphics, int x, int y,
            int u, int v, int width, int height) {
        draw(graphics, x, y, width, height, u, v, width, height);
    }

    public void draw(GuiGraphics graphics, int x, int y, int width, int height,
            int u, int v, int sourceWidth, int sourceHeight) {
        graphics.blit(texture, x, y, width, height,
                this.x + u, this.y + v, sourceWidth, sourceHeight, atlasSize.getWidth(), atlasSize.getHeight());
    }

    /** Draws an atlas slice at its original pixel size inside a differently sized hit box. */
    public IGuiTexture fixedSlice(int offsetX, int offsetY, int width, int height) {
        var sprite = slice(offsetX, offsetY, width, height);
        return (graphics, mouseX, mouseY, x, y, boxWidth, boxHeight, ticks) ->
                sprite.draw(graphics, mouseX, mouseY, x, y, width, height, ticks);
    }

    public SpriteTexture[] verticalSlices(boolean fromBottom) {
        var frames = new SpriteTexture[height + 1];
        for (int rows = 1; rows <= height; rows++) {
            frames[rows] = slice(0, fromBottom ? height - rows : 0, width, rows);
        }
        return frames;
    }

    public IGuiTexture[] horizontalSlices(int offsetX, int offsetY, int width, int height) {
        var slices = new IGuiTexture[width + 1];
        slices[0] = IGuiTexture.EMPTY;
        for (int pixels = 1; pixels <= width; pixels++) {
            slices[pixels] = slice(offsetX, offsetY, pixels, height);
        }
        return slices;
    }

    private static final class AtlasSpriteTexture extends SpriteTexture {
        private final Size atlasSize;

        private AtlasSpriteTexture(Size atlasSize) {
            this.atlasSize = atlasSize;
        }

        @Override
        public Size getImageSize() {
            return atlasSize;
        }

        @Override
        public SpriteTexture copy() {
            var copy = new AtlasSpriteTexture(atlasSize);
            copy.setImageLocation(getImageLocation())
                    .setSpritePosition(spritePosition)
                    .setSpriteSize(spriteSize)
                    .setBorderLT(borderLT)
                    .setBorderRB(borderRB)
                    .setColor(color)
                    .setWrapMode(wrapMode);
            copy.copyTransform(this);
            return copy;
        }
    }
}
