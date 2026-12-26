package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.logic.VacuumArea;
import com.moakiee.ae2lt.logic.VacuumCollector;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;

public final class VacuumPanel extends TerminalPanel {
    private final LongSupplier state;
    private final IntConsumer send;
    private final boolean provider;
    private final Button[] minus = new Button[6], plus = new Button[6];
    private long lastState = -1;
    private VacuumArea area = VacuumArea.DEFAULT;

    public VacuumPanel(AbstractContainerMenu owner, LongSupplier state, IntConsumer send, boolean provider) {
        super(owner,"vacuum");
        this.state = state;
        this.send = send;
        this.provider = provider;
    }

    private boolean flag(int mask) { return (state.getAsLong() & mask) != 0; }
    private static int column(int i) { return i < 3 ? 30 : 157; }
    private static int row(int i) { return 65 + 21 * (i % 3); }

    private void adjust(int i, int sign) {
        send.accept(VacuumCollector.step(i,sign * (hasShiftDown() ? 5 : 1)));
    }

    @Override protected void init() {
        super.init();
        button(89,6,90,()->text(VacuumCollector.showing(state.getAsLong()) ? "hideArea" : "showArea"),
                ()->send.accept(VacuumCollector.SHOW));
        button(181,6,73,()->text("resetArea"),()->send.accept(VacuumCollector.RESET));
        button(10,28,82,()->text("items",text(flag(VacuumCollector.ITEMS) ? "on" : "off")),
                ()->send.accept(VacuumCollector.ITEMS));
        button(94,28,82,()->text("xp",text(flag(VacuumCollector.EXPERIENCE) ? "on" : "off")),
                ()->send.accept(VacuumCollector.EXPERIENCE));
        button(178,28,98,()->text("redstone"+VacuumCollector.redstone(state.getAsLong())),
                ()->send.accept(VacuumCollector.REDSTONE));
        for (int i=0; i<6; i++) {
            int n=i;
            minus[i]=button(column(i),row(i),25,()->Component.literal("−"),()->adjust(n,-1));
            plus[i]=button(column(i)+91,row(i),25,()->Component.literal("+"),()->adjust(n,1));
            var tip=text("axisHelp","XYZ".substring(i%3,i%3+1),VacuumArea.min(i),VacuumArea.max(i));
            minus[i].setTooltip(Tooltip.create(tip));
            plus[i].setTooltip(Tooltip.create(tip));
        }
    }

    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        if (dy != 0) {
            for (int i=0; i<6; i++) {
                if (mx >= x+column(i) && mx < x+column(i)+116 && my >= y+row(i) && my < y+row(i)+18) {
                    adjust(i,dy>0 ? 1 : -1);
                    return true;
                }
            }
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float t) {
        long current=state.getAsLong();
        if (current>=0 && lastState!=current) {
            area=VacuumCollector.area(current);
            lastState=current;
        }
        for (int i=0; i<6; i++) {
            minus[i].active=area.value(i)>VacuumArea.min(i);
            plus[i].active=area.value(i)<VacuumArea.max(i);
        }
        super.render(g,mx,my,t);
        line(g,30,52,text("sizeAxis"));
        line(g,157,52,text("offsetAxis"));
        for (int i=0; i<6; i++) {
            int left=x+column(i), top=y+row(i);
            if (i<3) g.drawString(font,"XYZ".substring(i,i+1),x+14,top+5,INK,false);
            inset(g,left+26,top,64,18);
            int amount=area.value(i);
            String label=(i>=3 && amount>0 ? "+" : "")+amount;
            g.drawString(font,label,left+58-font.width(label)/2,top+5,0xffffffff,true);
        }
        line(g,10,135,text("extent",area.sizeX(),area.sizeY(),area.sizeZ()));
        line(g,10,150,text("areaHelp"));
        line(g,10,174,text(provider ? "provider" : "interface"));
        line(g,10,189,text(flag(VacuumCollector.INSTALLED) ? "installed" : "absent").copy()
                .append(" · ").append(text(flag(VacuumCollector.ALLOWED) ? "pass" : "deny")));
    }
}
