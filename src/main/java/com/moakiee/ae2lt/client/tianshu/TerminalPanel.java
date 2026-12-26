package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.style.Blitter;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** A modal layer keeps the existing menu, search and native slots alive. */
public abstract class TerminalPanel extends Screen {
    protected final AbstractContainerMenu owner;
    protected int x, y;
    protected static final int INK = 0xff41425a;
    protected TerminalPanel(AbstractContainerMenu owner, String title) {
        super(text(title));
        this.owner = owner;
    }
    public static Component text(String id, Object... args) { return Component.translatable("ae2lt.panel." + id, args); }
    @Override protected void init() {
        x = (width - 286) / 2;
        y = (height - 212) / 2;
        button(257, 6, 21, () -> Component.literal("×"), this::onClose);
    }
    protected Button button(int left, int top, int w, Supplier<Component> label, Runnable action) {
        return addRenderableWidget(new PanelButton(x+left, y+top, w, 18, label, action));
    }
    protected EditBox field(int left, int top, int w, String value, int max) {
        var box = new EditBox(font, x+left+3, y+top+4, w-6, 10, Component.empty()) {
            @Override public void renderWidget(GuiGraphics g, int mx, int my, float t) {
                inset(g,getX()-3,getY()-4,getWidth()+6,16);
                super.renderWidget(g,mx,my,t);
            }
        };
        box.setBordered(false);
        box.setTextColor(0xffffffff);
        box.setMaxLength(max);
        box.setValue(value);
        return addRenderableWidget(box);
    }
    protected void line(GuiGraphics graphics, int left, int top, Component label) {
        graphics.drawString(font, font.plainSubstrByWidth(label.getString(), 277-left), x+left, y+top, INK, false);
    }
    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != owner) onClose();
    }
    @Override public void onClose() { minecraft.popGuiLayer(); }
    @Override public boolean isPauseScreen() { return false; }

    static void inset(GuiGraphics g, int x, int y, int w, int h) {
        var tile = Blitter.texture("guis/crafting.png");
        tile.src(9,88,1,1).dest(x,y,w,h).blit(g);
        tile.src(7,85,162,3).dest(x,y,w,3).blit(g);
        tile.src(7,152,162,1).dest(x,y+h-1,w,1).blit(g);
        tile.src(7,86,1,66).dest(x,y+1,1,h-2).blit(g);
        tile.src(168,86,1,66).dest(x+w-1,y+1,1,h-2).blit(g);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        g.fill(0,0,width,height,0x88000000);
        var tile = Blitter.texture("guis/crafting.png");
        tile.src(0,0,6,6).dest(x,y).blit(g);
        tile.src(6,0,1,6).dest(x+6,y,274,6).blit(g);
        tile.src(189,0,6,6).dest(x+280,y).blit(g);
        tile.src(0,6,6,1).dest(x,y+6,6,200).blit(g);
        tile.src(6,6,1,1).dest(x+6,y+6,274,200).blit(g);
        tile.src(189,6,6,1).dest(x+280,y+6,6,200).blit(g);
        tile.src(0,245,6,6).dest(x,y+206).blit(g);
        tile.src(6,245,1,6).dest(x+6,y+206,274,6).blit(g);
        tile.src(170,245,6,6).dest(x+280,y+206).blit(g);
        line(g,10,11,title);
    }
}
