package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import net.minecraft.client.gui.GuiGraphics;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.registry.LiquidExperience;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;

public final class SupplyPanel extends TerminalPanel {
    private final TianshuCraftingTermMenu menu;
    private int slot = -1, index, flags;
    private EditBox low, target, high;
    private String previous;
    private boolean xp;
    private Button save, resume, master;
    private record Draft(String low, String target, String high, int flags, boolean loaded) {}
    private Draft itemDraft, xpDraft;

    private int pageIndex() { return xp ? PersonalSupply.XP_PAGE : index; }

    private void switchRules() {
        var draft = new Draft(low.getValue(),target.getValue(),high.getValue(),flags,loaded);
        if (xp) xpDraft = draft;
        else itemDraft = draft;
        xp = !xp;
        data = new CompoundTag();
        menu.supplyPage(pageIndex());
        rebuildWidgets();
    }

    private boolean ready() {
        return data.contains("index") && data.getInt("index") == pageIndex() && !menu.supplyState.isEmpty();
    }

    private boolean validXp() {
        int min = number(low), goal = number(target), max = number(high);
        return min >= 0 && goal >= 0 && max >= 0 && Math.max(goal, Math.max(min,max)) <= ExperienceBalance.MAX_LEVEL
                && ((flags & 1) == 0 || min <= goal) && ((flags & 2) == 0 || goal < max);
    }

    private boolean dirtyXp() {
        return flags != data.getInt("flags") || number(low) != data.getInt("low")
                || number(target) != data.getInt("target") || number(high) != data.getInt("high");
    }

    private appeng.api.stacks.AEItemKey networkSample;
    public SupplyPanel(TianshuCraftingTermMenu menu, appeng.api.stacks.AEItemKey sample) {
        this(menu);
        networkSample=sample;
        slot=-2;
    }
    private boolean loaded;
    private CompoundTag data = new CompoundTag();
    public SupplyPanel(TianshuCraftingTermMenu menu) {
        super(menu,"supply");
        this.menu = menu;
        menu.supplyPage(0);
    }
    private int number(EditBox box) {
        try { return Integer.parseInt(box.getValue()); } catch (NumberFormatException ex) { return -1; }
    }
    private void edit(String op) {
        if (!ready() || op.equals("xp") && (!loaded || !validXp())) return;
        if (op.equals("drop")) loaded=false;
        menu.supply(new PersonalSupply.Edit(op,slot,number(low),number(target),number(high),flags,pageIndex(),data.getInt("revision")));
    }
    private void action(int x,int y,int w,String op) {
        button(x,y,w,()->text(op),()->edit(op));
    }
    private void toggle(int x,int y,int w,int mask,String label) {
        button(x,y,w,()->text(label,text((flags & mask)==0 ? "off":"on")),()->{ flags ^= mask; if (xp) updateXpControls(); });
    }
    @Override protected void init() {
        super.init();
        previous=null;
        var draft = xp ? xpDraft : itemDraft;
        if (draft == null) draft = xp ? new Draft("25","30","35",0,false) : new Draft("32","64","64",17,false);
        loaded=draft.loaded();
        flags=draft.flags();
        button(103,6,73,()->text("itemRules"),()->{ if (xp) switchRules(); }).active=xp;
        button(178,6,73,()->text("xpRules"),()->{ if (!xp) switchRules(); }).active=!xp;
        low=field(10,109,82,draft.low(),5);
        target=field(102,109,82,draft.target(),5);
        high=field(194,109,82,draft.high(),5);
        master=button(10,186,85,()->text(data.getBoolean("active")?"pause":"enable"),
                ()->edit(data.getBoolean("active")?"pause":"enable"));
        if (xp) {
            for (var box : java.util.List.of(low,target,high))
                box.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
            toggle(10,131,131,1,"pull");
            toggle(145,131,131,2,"put");
            save=button(185,186,91,()->text(dirtyXp() ? "saveXP" : "saved"),()->edit("xp"));
            resume=button(99,186,82,()->text("resume"),()->edit("resume"));
            master.active=save.active=resume.active=resume.visible=false;
            return;
        }
        toggle(10,128,65,1,"pull"); toggle(77,128,65,2,"put");
        toggle(144,128,65,4,"craft"); toggle(211,128,65,8,"bar");
        action(10,148,64,"item");
        button(77,148,64,()->text(data.getCompound("rule").getBoolean("hold")?"resume":"toggle"),()->edit("toggle"));
        action(144,148,64,"drop"); action(211,148,65,"once");
        button(181,28,26,()->Component.literal("<"),()->page(-1));
        button(250,28,26,()->Component.literal(">"),()->page(1));
        button(189,186,87,()->text(data.getBoolean("bulkHeld")?"bulkResume":"clearBulk"),
                ()->edit(data.getBoolean("bulkHeld")?"bulkResume":"clearBulk"));
        action(99,186,86,"lock");
    }

    private void page(int by) {
        index=Math.clamp(index+by,0,Math.max(0,data.getInt("size")-1));
        slot=-1;
        loaded=false; previous=null; menu.supplyPage(index);
    }
    @Override public void onClose() { menu.supplyPage(-1); super.onClose(); }
    private void updateXpControls() {
        boolean current=ready() && loaded;
        save.active=current && dirtyXp() && validXp();
        master.active=current && (!dirtyXp() || data.getBoolean("active"));
        resume.visible=current && data.getBoolean("hold");
        resume.active=resume.visible && !dirtyXp();
    }

    @Override public void tick() {
        super.tick();
        if (menu.supplyState.equals(previous)) {
            if (xp) updateXpControls();
            return;
        }
        previous=menu.supplyState;
        try { data=TagParser.parseTag(previous); }
        catch (Exception ignored) { data=new CompoundTag(); if (xp) updateXpControls(); return; }
        if (!ready()) return;
        if(!xp && index>0 && index>=data.getInt("size")) {page(-1);return;}
        var settings=xp ? data : data.getCompound("rule");
        if (!loaded && (xp || settings.contains("flags"))) {
            flags=settings.getInt("flags");
            low.setValue(""+settings.getInt("low")); target.setValue(""+settings.getInt("target")); high.setValue(""+settings.getInt("high"));
            loaded=true;
        }
        if (xp) updateXpControls();
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (!xp && mx>=x+10 && mx<x+10+9*18 && my>=y+26 && my<y+26+4*18) {
            slot=((int)(mx-x-10)/18+9*((int)(my-y-26)/18+1))%36;
            if (button==1) edit("lock");
            else { flags|=16; }
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float t) {
        super.render(g,mx,my,t);
        var player=minecraft.player;
        if (xp) {
            int level=player.experienceLevel;
            long points=ExperienceBalance.points(level,player.experienceProgress);
            var summary = level < 0 || level > ExperienceBalance.MAX_LEVEL
                    ? Component.literal(level + " Lv · " + points + " XP")
                    : text("points",level,points-ExperienceBalance.start(level),ExperienceBalance.capacity(level),points);
            line(g,10,34,summary);
            line(g,10,48,text("liquid",data.getLong("network")));
            long min=-Math.max(0,data.getLong("deposit"))/LiquidExperience.MB;
            long max=Math.max(0,data.getLong("network"))/LiquidExperience.MB;
            long delta=Math.clamp(data.getLong("autoXp"),min,max);
            if (!ready()) line(g,10,62,text("offline"));
            else if (data.getBoolean("hold")) line(g,10,62,text("held"));
            else if (dirtyXp()) line(g,10,62,text(validXp() ? "unsavedXP" : "thresholds"));
            else line(g,10,62,text("quote",delta,delta*LiquidExperience.MB));
            line(g,10,99,text("xpLow"));
            line(g,102,99,text("xpGoal"));
            line(g,194,99,text("xpHigh"));
            line(g,10,157,text("xpPull",low.getValue(),target.getValue()));
            line(g,10,170,text("xpPut",high.getValue(),target.getValue()));
            return;
        }
        line(g,10,99,text("low")); line(g,102,99,text("target")); line(g,194,99,text("high"));
        for (int i=0;i<36;i++) {
            int left=x+10+(i%9)*18,top=y+26+(i/9+3)%4*18;
            appeng.client.gui.Icon.SLOT_BACKGROUND.getBlitter().dest(left,top,18,18).blit(g);
            if ((data.getLong("locks") & 1L << i) != 0) g.fill(left+1,top+1,left+17,top+17,0x88d54b43);
            if (i == slot) g.fill(left+1,top+1,left+17,top+17,0x9978d8ff);
            var stack = player.getInventory().getItem(i);
            g.renderItem(stack,left+1,top+1);
            g.renderItemDecorations(font,stack,left+1,top+1);
        }
        line(g,210,33,Component.literal((data.getInt("size")==0?0:index+1)+"/"+data.getInt("size")));
        var rule=data.getCompound("rule");
        line(g,180,52,menu.supplyState.isEmpty() ? text("offline") : Component.literal(data.getString("name").replace("minecraft:","")));
        line(g,180,65,text("count",data.getInt("count"),rule.getInt("last")));
        line(g,180,78,text((rule.getInt("flags")&16)==0?"off":rule.contains("status")?rule.getString("status"):"on"));
        if (slot==-2) line(g,10,172,Component.literal("ME · "+networkSample.getId()));
        else if (data.getInt("pendingCount")>0) line(g,10,172,text("pending",data.getInt("pendingCount")));
        else if (data.getInt("size")>0 && slot<0)
            line(g,10,172,text("plan",data.getLong("take"),data.getLong("give"),data.getLong("order")));
        else line(g,10,172,text(data.getBoolean("bulk")?"bulk":"sample"));
    }
}
