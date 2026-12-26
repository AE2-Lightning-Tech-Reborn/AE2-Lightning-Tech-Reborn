package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.*;
import com.moakiee.ae2lt.item.*;
import com.moakiee.ae2lt.menu.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class SmartFilterPanel extends TerminalPanel {
    public static final class Hand extends SmartFilterPanel implements net.minecraft.client.gui.screens.inventory.MenuAccess<SmartFilterMenu> {
        public Hand(SmartFilterMenu menu, net.minecraft.world.entity.player.Inventory inventory, Component title) { super(menu); }
        @Override public SmartFilterMenu getMenu() { return (SmartFilterMenu)owner; }
        @Override public void onClose() { if (minecraft.player != null && minecraft.player.containerMenu == owner) minecraft.player.closeContainer(); }
    }
    private static final String[] TYPES={"sampleKey","id","tag","component","nbt"};
    private static final String[] OPS={"exists","missing","same","number","gt","lt","range","string","enchanted"};
    private final SmartFilterEditor.View menu;
    private int offset, selected=-1, group, kind, op, slot=-1, choice, version=-1;
    private boolean fluid, reverse, confirm;
    private String lastTag="";
    private String query="", previous="", tagHint="";
    private int epoch=-1;
    private ItemStack seen=ItemStack.EMPTY;
    private EditBox field,value;
    private CompoundTag data = new CompoundTag();
    private ListTag rows = new ListTag();

    private String preview="";
    private AEKey networkSample;
    public SmartFilterPanel(SmartFilterEditor.View menu, AEKey sample) {
        this(menu);
        networkSample=sample;
        slot=-2;
    }
    public SmartFilterPanel(SmartFilterEditor.View menu) {
        super((net.minecraft.world.inventory.AbstractContainerMenu)menu,"smart");
        this.menu=menu;
    }
    private static final int PAGE = SmartFilterEditor.PAGE_SIZE;
    private int[] groups = {}, counts = {};
    private boolean collapsed, choosing;
    private String pendingAction = "";
    private int actionGroup = -1;
    private int first;
    private EditBox search;
    private net.minecraft.client.gui.components.Button prev, next, add, replace, remove, compare, newGroup;

    private void request() {
        confirm = false;
        selected = -1;
        version = menu.revision();
        epoch = SmartFilterItem.epoch();
        previous = "";
        menu.smart(new SmartFilterEditor.Edit(version,"page",offset,group,slot,"",reverse,query,"",""));
    }

    private void edit(String action) {
        if (!ready()) return;
        actionGroup=-1;
        pendingAction="";
        if ((action.equals("removeGroup") || action.equals("remove") && data.getInt("total")==1) && !confirm) {
            confirm=true;
            return;
        }
        confirm=false;
        if (action.equals("add") || action.equals("removeGroup")) {
            pendingAction=action;
            actionGroup=group;
        }
        menu.smart(new SmartFilterEditor.Edit(version,action,selected,group,slot,kind==0?"sample":TYPES[kind],
                fluid,kind==0?"":field.getValue(),kind<3?"":OPS[op],hasValue()?value.getValue():""));
    }

    private boolean ready() {
        return version==menu.revision() && data.contains("version") && version==data.getInt("version")
                && data.getInt("group")==group && data.getInt("offset")==offset && data.getInt("slot")==slot
                && data.getBoolean("reverse")==reverse && query.equals(data.getString("query"));
    }

    private boolean hasValue() { return kind >= 3 && op >= 3 && op <= 7; }

    private void find() {
        query=query.isEmpty()?search.getValue().strip():"";
        if (query.isEmpty()) search.setValue("");
        first=offset=0;
        collapsed=false;
        request();
    }

    private Component fuzzyLabel() {
        var mode=data.getString("fuzzy");
        if (mode.isEmpty()) return text("exact");
        if (mode.equals("IGNORE_ALL")) return text("allDamage");
        return Component.literal("≈ "+mode.replace("PERCENT_","")+"%");
    }

    @Override protected void init() {
        super.init();
        search=field(105,7,87,query,160);
        search.setHint(text("ruleSearch"));
        button(194,6,35,()->query.isEmpty()?text("searchGo"):Component.literal("×"),this::find);
        button(231,6,23,()->Component.literal(reverse?"↓":"↑"),()->{reverse=!reverse;offset=first=0;request();});
        button(8,27,57,()->text("inverse",text(data.getBoolean("inverse")?"on":"off")),()->edit("inverse"));
        button(67,27,80,this::fuzzyLabel,()->edit("fuzzy"));
        button(149,27,65,()->text("outer",text(data.getBoolean("all")?"and":"or")),()->edit("all"));
        newGroup=button(216,27,62,()->text("newGroup"),()->{
            group=data.getInt("free");
            query="";
            search.setValue("");
            offset=0;
            int insertion = Math.max(0,-Arrays.binarySearch(groups,group)-1);
            first=insertion/PAGE*PAGE;
            collapsed=false;
            request();
        });
        button(149,49,64,()->text("group",group+1),()->{collapsed=!collapsed;first=offset=0;request();});
        button(215,49,63,()->text("inner",text(data.getBoolean("and")?"and":"or")),()->edit("and"));
        button(149,69,53,()->text(fluid?"fluid":"itemType"),()->{fluid=!fluid;choice=0;});
        button(204,69,74,()->text(TYPES[kind]),()->{
            kind=Math.floorMod(kind+(hasShiftDown()?-1:1),TYPES.length);
            choice=0;
        });
        field=field(149,89,129,"",160);
        field.setHint(text("field"));
        compare=button(149,107,64,()->text(OPS[op]),()->op=Math.floorMod(op+(hasShiftDown()?-1:1),OPS.length));
        value=field(215,108,63,"",192);
        value.setHint(text("value"));
        button(149,127,68,()->slot==-2?Component.literal("ME"):slot==-1?text("pickSample"):text("choose",slot+1),
                ()->choosing=true);
        button(219,127,59,()->text("derive"),this::derive);
        add=button(149,147,48,()->text("addNode"),()->edit("add"));
        replace=button(199,147,35,()->text("replace"),()->edit("replace"));
        remove=button(236,147,42,()->text(confirm?"confirm":"removeRule"),()->edit(selected<0?"removeGroup":"remove"));
        prev=button(8,168,23,()->Component.literal("<"),()->move(-1));
        next=button(123,168,22,()->Component.literal(">"),()->move(1));
        button(149,168,129,()->text("newNode"),()->{
            selected=-1;
            confirm=false;
            field.setValue("");
            value.setValue("");
            collapsed=false;
        });
    }

    @Override public boolean charTyped(char ch,int mods) {
        return choosing || super.charTyped(ch,mods);
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (choosing) {
            if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) choosing=false;
            return true;
        }
        if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && search.isFocused()) { find(); return true; }
        return super.keyPressed(key,scan,mods);
    }

    private int branch() { return Arrays.binarySearch(groups,group); }
    private int childrenCount() { return collapsed || branch()<0 ? 0 : data.getInt("matches"); }
    private int treeSize() { return groups.length+childrenCount(); }

    private void move(int direction) {
        int start=Math.clamp(first+direction*PAGE,0,Math.max(0,(treeSize()-1)/PAGE*PAGE));
        int child=Math.max(0,start-branch()-1);
        first=start;
        if (child!=offset && childrenCount()>0 && child<childrenCount()) {
            offset=child;
            request();
        }
    }

    private boolean inTree(double mx,double my) {
        return mx>=x+8 && mx<x+145 && my>=y+49 && my<y+49+16*PAGE;
    }

    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        if (choosing) return true;
        if (!inTree(mx,my) || dy==0) return super.mouseScrolled(mx,my,dx,dy);
        move(dy>0?-1:1);
        return true;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (choosing) {
            choosing=false;
            int pick=hoveredSample(mx,my);
            if (pick!=-3) {
                slot=pick;
                choice=0;
                request();
            }
            return true;
        }
        if (mx>=x+9 && mx<x+27 && my>=y+187 && my<y+205) { choosing=true; return true; }
        if (!inTree(mx,my)) return super.mouseClicked(mx,my,button);
        if (!ready()) return true;
        int index=first+((int)my-y-49)/16;
        int child=index-branch()-1;
        if (child>=0 && child<childrenCount()) {
            if (child>=offset && child<offset+rows.size()) select(child-offset);
        } else {
            int header=index<=branch()?index:index-childrenCount();
            if (header<0 || header>=groups.length) return true;
            collapsed=group==groups[header] && !collapsed;
            group=groups[header];
            first=header/PAGE*PAGE;
            offset=0;
            request();
        }
        return true;
    }

    private int hoveredSample(double mx,double my) {
        if (mx>=x+62 && mx<x+224 && my>=y+79 && my<y+151)
            return ((int)(mx-x-62)/18 + 9*((int)(my-y-79)/18+1)) % 36;
        if (my>=y+58 && my<y+76) {
            if (mx>=x+62 && mx<x+140) return -1;
            if (networkSample!=null && mx>=x+145 && mx<x+224) return -2;
        }
        return -3;
    }

    private void drawSamples(GuiGraphics g,int mx,int my) {
        g.pose().pushPose();
        g.pose().translate(0,0,250);
        g.fill(x,y,x+286,y+212,0x77000000);
        g.fill(x+56,y+52,x+230,y+157,0xff37394c);
        g.fill(x+57,y+53,x+229,y+156,0xffcbccd4);
        line(g,83,63,text("cursor"));
        if (networkSample!=null) line(g,166,63,Component.literal("ME"));
        int selected=hoveredSample(mx,my);
        ItemStack hover=ItemStack.EMPTY;
        for (int i=networkSample==null?-1:-2; i<36; i++) {
            int left=x+(i==-2?145:62)+(i<0?0:i%9*18);
            int top=y+(i<0?58:79+(i/9+3)%4*18);
            var item=i==-2?GenericStack.wrapInItemStack(networkSample,1):i==-1?owner.getCarried():minecraft.player.getInventory().getItem(i);
            appeng.client.gui.Icon.SLOT_BACKGROUND.getBlitter().dest(left,top,18,18).blit(g);
            if (i==selected) {
                g.fill(left+1,top+1,left+17,top+17,0xffbbdaed);
                hover=item;
            }
            g.renderItem(item,left+1,top+1);
        }
        if (!hover.isEmpty()) g.renderTooltip(font,hover,mx,my);
        g.pose().popPose();
    }

    private void tree(GuiGraphics g,int mx,int my) {
        inset(g,x+8,y+48,137,118);
        if (groups.length==0) line(g,17,58,text("treeEmpty"));
        int branch=branch(), count=childrenCount();
        List<Component> hover=null;
        for (int n=0;n<PAGE && n+first<treeSize();n++) {
            int index=first+n,child=index-branch-1,top=y+49+n*16;
            boolean leaf=child>=0 && child<count;
            Component title;
            boolean active;
            int left=x+13;
            if (leaf) {
                if (child<offset || child>=offset+rows.size()) continue;
                var row=rows.getCompound(child-offset);
                active=selected==row.getInt("index");
                var type=row.getString("kind");
                String raw = type.equals("sample") ? row.getString("id") : row.getString("field");
                String path = raw.startsWith("minecraft:") ? raw.substring(10) : raw;
                title=text(type.equals("sample")?"sampleKey":type).copy().append("  ").append(path);
                if (!row.getString("op").isEmpty())
                    title=title.copy().append(" ").append(text(row.getString("op"))).append(" "+row.getString("value"));
                left+=15;
            } else {
                int header=index<=branch?index:index-count;
                active=header==branch;
                title=Component.literal(active && !collapsed?"▼  ":"▶  ").append(text("group",groups[header]+1))
                        .append("  ("+counts[header]+")");
                if (active) title=title.copy().append("  ").append(text(data.getBoolean("and")?"and":"or"));
            }
            boolean over=inTree(mx,my) && my>=top && my<top+16;
            if (active || over) g.fill(x+9,top+1,x+144,top+16,over?0xffaccfec:0xffc2c9df);
            if (leaf) {
                g.fill(x+17,top,x+18,top+(child+1==count?9:16),INK);
                g.fill(x+17,top+8,x+25,top+9,INK);
            }
            String label=title.getString();
            if (font.width(label)>x+141-left) label=font.plainSubstrByWidth(label,x+135-left)+"…";
            g.drawString(font,label,left,top+4,INK,false);
            if (over) {
                if (leaf) {
                    var row=rows.getCompound(child-offset);
                    String detail=row.contains("id") ? row.getString("id") : row.getString("field");
                    hover=!detail.isEmpty() && !title.getString().contains(detail)
                            ? List.of(title,Component.literal(detail))
                            : List.of(title);
                } else hover=List.of(text("treeTip"));
            }
        }
        if (!choosing && hover!=null) g.renderComponentTooltip(font,hover,mx,my);
    }

    private void select(int index) {
        var row=rows.getCompound(index);
        selected=row.getInt("index"); confirm=false;
        fluid=row.getBoolean("fluid");
        kind=Math.max(0,Arrays.asList(TYPES).indexOf(row.getString("kind")));
        op=Math.max(0,Arrays.asList(OPS).indexOf(row.getString("op")));
        field.setValue(row.getString("field")); value.setValue(row.getString("value"));
    }
    private ItemStack stack() { return slot==-2 ? GenericStack.wrapInItemStack(networkSample,1) : slot<0 ? owner.getCarried() : minecraft.player.getInventory().getItem(slot); }
    private AEKey sample() {
        var wrapped=GenericStack.unwrapItemStack(stack());
        return wrapped==null?AEItemKey.of(stack()):wrapped.what();
    }
    private void derive() {
        var key=sample();
        if(key==null) return;
        fluid=key instanceof AEFluidKey;
        List<String> choices=new ArrayList<>();
        if (kind==2) {
            var registry=fluid?BuiltInRegistries.FLUID:BuiltInRegistries.ITEM;
            registry.getTagNames().filter(key::isTagged).forEach(t->choices.add(t.location().toString()));
        } else if(kind==3) {
            for(var type:BuiltInRegistries.DATA_COMPONENT_TYPE)
                if(key.get(type)!=null) choices.add(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type).toString());
        } else if(kind==4) {
            var custom=key.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if(custom!=null) collect(custom.getUnsafe(),"",choices,0);
        } else choices.add(key.getId().toString());
        if(!choices.isEmpty()) field.setValue(choices.get(Math.floorMod(choice++,choices.size())));
    }
    private static void collect(Tag t,String path,List<String> out,int depth) {
        if(depth>12 || out.size()>=512) return;
        if(!path.isEmpty()) out.add(path);
        if(t instanceof CompoundTag tag) for(String k:tag.getAllKeys()){
            if(out.size()>=512)break;
            var segment=k.replace("\\","\\\\").replace(".","\\.").replace("[","\\[");
            collect(tag.get(k),path.isEmpty()?segment:path+"."+segment,out,depth+1);
        } else if(t instanceof ListTag list) for(int i=0;i<list.size()&&out.size()<512;i++)
            collect(list.get(i),path+"["+i+"]",out,depth+1);
    }

    @Override public void tick() {
        super.tick();
        if(minecraft.player==null || minecraft.player.containerMenu!=owner)return;
        if(owner instanceof TianshuCraftingTermMenu work && !(work.getCell().getItem() instanceof SmartFilterItem)){onClose();return;}
        if(version!=menu.revision() || epoch!=SmartFilterItem.epoch() || !ItemStack.isSameItemSameComponents(seen,stack())){
            if (version != menu.revision() && actionGroup==group) {
                if ("add".equals(pendingAction)) {
                    collapsed=false;
                    if (!query.isEmpty()) {
                        query="";
                        search.setValue("");
                        first=offset=0;
                    } else {
                        first=reverse ? 0 : (Math.max(0,branch())+1+data.getInt("matches"))/PAGE*PAGE;
                        offset=Math.max(0,first-branch()-1);
                    }
                } else if ("removeGroup".equals(pendingAction)) {
                    offset=first=0;
                    for (int id : groups) if (id!=group) { group=id; break; }
                    collapsed=false;
                }
                actionGroup=-1;
                pendingAction="";
            }
            seen=stack().copy();
            request();
        }
        if(!previous.equals(menu.page())) {
            previous=menu.page();
            try {
                var next=TagParser.parseTag(previous);
                if(next.getInt("version")==version && next.getInt("offset")==offset && next.getInt("group")==group
                        && next.getString("query").equals(query) && next.getBoolean("reverse")==reverse && next.getInt("slot")==slot) {
                    data=next;
                    rows=data.getList("rows",Tag.TAG_COMPOUND);
                    groups=data.getIntArray("groups");
                    counts=data.getIntArray("counts");
                    if (groups.length>0 && branch()<0) {
                        group=groups[0]; offset=first=0; request();
                    } else {
                        first=Math.min(first,Math.max(0,(treeSize()-1)/PAGE*PAGE));
                        int start=Math.max(0,first-branch()-1);
                        if (childrenCount()>0 && start<childrenCount() && offset!=start) { offset=start; request(); }
                    }
                }
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { return; }
        }
        compare.active=kind>=3;
        value.setEditable(hasValue());
        prev.active=first>0;
        next.active=first+PAGE<treeSize();
        newGroup.active=ready() && data.getInt("free")<4096 && (data.getInt("matches")>0 || !query.isEmpty());
        replace.active=ready() && selected>=0;
        add.active=ready();
        remove.active=ready() && (selected>=0 || query.isEmpty() && data.getInt("matches")>0);
        preview=menu.invalid() || data.getBoolean("invalid") ? "invalid"
                : !data.contains("allow")?"hint":data.getBoolean("allow")?"allow":"reject";
        String pattern=field.getValue();
        String tagKey=kind+"/"+fluid+"/"+pattern+"/"+epoch;
        if(!tagKey.equals(lastTag) && kind==2 && !pattern.isBlank()) {
            lastTag=tagKey;
            if(pattern.startsWith("#")) pattern=pattern.substring(1);
            if (!com.moakiee.thunderbolt.core.util.FastWildcardMatcher.isValidPattern(pattern)) {
                tagHint=text("invalid").getString();
                return;
            }
            var matcher=com.moakiee.thunderbolt.core.util.FastWildcardMatcher.compile(List.of(pattern));
            var registry=fluid?BuiltInRegistries.FLUID:BuiltInRegistries.ITEM;
            var tags=registry.getTagNames().map(t->t.location().toString()).filter(matcher::matches).toList();
            tagHint=text("tags",tags.size(),tags.isEmpty()?"":tags.getFirst()).getString();
        } else if(!lastTag.equals(tagKey)) { lastTag=tagKey; tagHint=""; }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float t) {
        super.render(g,mx,my,t);
        line(g,35,173,Component.literal((1+first/PAGE)+"/"+Math.max(1,(treeSize()+PAGE-1)/PAGE)+" · ").append(text("nodes",data.getInt("total"))));
        appeng.client.gui.Icon.SLOT_BACKGROUND.getBlitter().dest(x+9,y+187,18,18).blit(g);
        if (!stack().isEmpty()) g.renderItem(stack(),x+10,y+188);
        if(confirm) line(g,31,192,text(data.getInt("matches")==data.getInt("total") || selected>=0?"emptyRule":"groupWarn"));
        else if(!tagHint.isEmpty() && field.isFocused())line(g,31,192,Component.literal(tagHint));
        else if(kind==1 && field.isFocused())line(g,31,192,text("wild"));
        else if(!preview.isEmpty()) {
            var result=text(preview).copy();
            if(data.contains("hit") && !preview.equals("invalid")) result.append(" · ").append(text(data.getBoolean("hit")?"hit":"miss"));
            line(g,31,192,result);
        }
        tree(g,mx,my);
        if (choosing) drawSamples(g,mx,my);
        else if (remove.active && remove.isMouseOver(mx,my)) g.renderTooltip(font,text(selected<0?"delGroup":"removeRule"),mx,my);
    }
}
