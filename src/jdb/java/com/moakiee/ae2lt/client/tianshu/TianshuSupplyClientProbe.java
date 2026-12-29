package com.moakiee.ae2lt.client.tianshu;

import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import appeng.client.gui.Icon;
import appeng.menu.slot.RestrictedInputSlot;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import com.moakiee.ae2lt.menu.*;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.logic.VacuumCollector;
import com.moakiee.ae2lt.logic.VacuumArea;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.material.Fluids;
import appeng.menu.SlotSemantics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="ae2lt",value=Dist.CLIENT)
public final class TianshuSupplyClientProbe {
    private static int ticks, phase;
    private static final BlockPos POS = new BlockPos(0,100,0);

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        boolean filterOnly = Boolean.getBoolean("ae2lt.smartFilterProbe");
        if ((!filterOnly && !Boolean.getBoolean("ae2lt.supplyProbe")) || phase<0) return;
        var mc=Minecraft.getInstance();
        if (!mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("tianshu-supply-client")) return;
        if (++ticks>3000) { mc.stop(); return; }
        mc.getToasts().clear();
        if (ticks%25!=0 || mc.player==null || mc.getSingleplayerServer()==null) return;
        var server=mc.getSingleplayerServer();
        var id=mc.player.getUUID();
        try {
            System.out.println("SUPPLY_QA phase="+phase+" screen="+mc.screen);
            switch(phase++) {
                case 0 -> {
                    mc.getWindow().setWindowed(1100,800);
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    if (filterOnly) {
                        phase = 13;
                        return;
                    }
                    if (Boolean.getBoolean("ae2lt.vacuumOnly")) phase = 25;
                    server.execute(()->{
                        var player=server.getPlayerList().getPlayer(id);
                        player.getPersistentData().remove("ae2lt:supply");
                        player.getInventory().clearContent();
                        player.getInventory().setItem(9,new ItemStack(net.minecraft.world.item.Items.IRON_INGOT,4));
                        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                        player.getAbilities().flying=true;
                        player.onUpdateAbilities();
                        player.setExperienceLevels(29);
                        player.setExperiencePoints(50);
                        player.teleportTo(0.5,101,2.5);
                        var level=player.serverLevel();
                        level.setBlockAndUpdate(POS.above(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                        level.setBlockAndUpdate(POS.east(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                        level.setBlockAndUpdate(POS.west(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                        level.setBlockAndUpdate(POS.west(),com.moakiee.ae2lt.registry.ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState());
                        level.setBlockAndUpdate(POS.north(),AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
                        level.setBlockAndUpdate(POS.east(),AEBlocks.DRIVE.block().defaultBlockState());
                        var drive=(appeng.blockentity.storage.DriveBlockEntity)level.getBlockEntity(POS.east());
                        drive.getInternalInventory().setItemDirect(0,appeng.core.definitions.AEItems.FLUID_CELL_1K.stack());
                        PartHelper.setPart(level,POS,null,player,AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
                        PartHelper.setPart(level,POS,Direction.SOUTH,player,ModItems.TIANSHU_CRAFTING_TERMINAL.get());
                        level.setBlockAndUpdate(POS.below(),AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                    });
                }
                case 1 -> server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    var part=PartHelper.getPart(player.serverLevel(),POS,Direction.SOUTH);
                    MenuOpener.open(TianshuCraftingTermMenu.TYPE,player,MenuLocators.forPart((appeng.parts.AEBasePart)part));
                });
                case 2 -> {
                    var screen=(TianshuCraftingTermScreen<?>)mc.screen;
                    shot(mc,"terminal");
                    click(mc, "经验管理");
                }
                case 3 -> {
                    if (!(mc.screen instanceof TianshuCraftingTermScreen<?> screen) || screen.getMenu().workPage != com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkPage.EXPERIENCE || screen.getMenu().supplyState.isEmpty())
                        throw new AssertionError("XP availability");
                    checkLevelLabels(mc, false);
                    shot(mc,"experience");
                    click(mc, "存1级");
                }
                case 4 -> {
                    if (mc.player.experienceLevel!=28) throw new AssertionError("XP deposit");
                    click(mc, "取1级");
                }
                case 5 -> {
                    if (mc.player.experienceLevel!=29) throw new AssertionError("XP return");
                    transfer(mc, "in1", true, false);
                    phase=50;
                }
                case 50 -> {
                    if (mc.player.experienceLevel!=24) throw new AssertionError("shift store");
                    transfer(mc, "out1", true, false);
                }
                case 51 -> {
                    if (mc.player.experienceLevel!=29) throw new AssertionError("shift take");
                    transfer(mc, "in1", false, true);
                }
                case 52 -> {
                    if (mc.player.experienceLevel!=19) throw new AssertionError("ctrl store");
                    transfer(mc, "out1", false, true);
                }
                case 53 -> {
                    if (mc.player.experienceLevel!=29) throw new AssertionError("ctrl take");
                    transfer(mc, "in10", true, true);
                }
                case 54 -> {
                    if (mc.player.experienceLevel!=0) throw new AssertionError("combined store");
                    transfer(mc, "out10", true, true);
                }
                case 55 -> {
                    if (ExperienceBalance.points(mc.player.experienceLevel, mc.player.experienceProgress)!=1338)
                        throw new AssertionError("combined take limited by ME balance");
                    click(mc,"合成台");
                    phase=6;
                }
                case 6 -> {
                    var screen=(TianshuCraftingTermScreen<?>)mc.screen;
                    if (!screen.getMenu().supplyState.isEmpty()) throw new AssertionError("XP still subscribed");
                    mc.pushGuiLayer(new SupplyPanel(screen.getMenu(), AEFluidKey.of(Fluids.WATER)));
                    phase = 122;
                }
                case 122 -> {
                    var panel = (SupplyPanel) mc.screen;
                    var state = TagParser.parseTag(((TianshuCraftingTermMenu) mc.player.containerMenu).supplyState);
                    if (state.getInt("index") != PersonalSupply.NEW_RULE_PAGE || !AEFluidKey.of(Fluids.WATER).equals(panel.sample))
                        throw new AssertionError("explicit ME sample did not open a new rule " + state);
                    requireActive(mc, "确认创建", true);
                    panel.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    phase = 7;
                }
                case 7 -> {
                    checkSupplyLayout(mc);
                    requireActive(mc, "新增规则", true);
                    if (((SupplyPanel) mc.screen).sample != null) throw new AssertionError("Esc kept the ME sample");
                    shot(mc,"inventory");
                    click(mc,"经验");
                }
                case 8 -> {
                    checkSupplyLayout(mc);
                    if (((SupplyPanel) mc.screen).acceptsMark(new ItemStack(Items.STONE)))
                        throw new AssertionError("ghost target on XP page");
                    shot(mc,"settings");
                    click(mc,"补入");
                    click(mc,"保存");
                }
                case 9 -> {
                    var menu=(TianshuCraftingTermMenu)mc.player.containerMenu;
                    if (net.minecraft.nbt.TagParser.parseTag(menu.supplyState).getInt("flags")!=1)
                        throw new AssertionError("XP settings did not save "+menu.supplyState);
                    mc.screen.onClose();
                }
                case 10 -> {
                    click(mc,"自动补货");
                    click(mc,"经验");
                }
                case 11 -> {
                    click(mc,"补入");
                    click(mc,"保存");
                }
                case 12 -> {
                    var menu=(TianshuCraftingTermMenu)mc.player.containerMenu;
                    if (net.minecraft.nbt.TagParser.parseTag(menu.supplyState).getInt("flags")!=0)
                        throw new AssertionError("XP settings round trip");
                    click(mc,"物资");
                }
                case 13 -> {
                    if (!filterOnly) {
                        shot(mc,"inventory");
                        mc.screen.onClose();
                    }
                    server.execute(()->{
                        var player=server.getPlayerList().getPlayer(id);
                        player.closeContainer();
                        player.getInventory().selected=0;
                        if (filterOnly) player.getInventory().setItem(9,new ItemStack(net.minecraft.world.item.Items.IRON_INGOT,4));
                        player.getInventory().setItem(0,new ItemStack(ModItems.SMART_FILTER.get()));
                        player.inventoryMenu.broadcastChanges();
                        ModItems.SMART_FILTER.get().use(player.level(),player,net.minecraft.world.InteractionHand.MAIN_HAND);
                    });
                }
                case 14 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("root")) throw new AssertionError("missing root");
                    shot(mc,"smart-empty");
                    click(mc,"ID");
                    checkFilterControls(mc, "逻辑", "ID", "NBT", "选择样品", "添加子条件");
                    tree.mouseClicked(tree.x+158,tree.y+102,0);
                    for (char ch : "minecraft:iron_*".toCharArray()) tree.charTyped(ch,0);
                    click(mc,"添加子条件");
                }
                case 15 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("minecraft:iron_*")) throw new AssertionError("edited page "+tree.getMenu().page());
                    shot(mc,"smart");
                    checkFilterControls(mc, "逻辑", "ID", "NBT", "保存修改", "删除");
                    click(mc,"逻辑");
                    phase=64;
                }
                case 64 -> {
                    shot(mc,"smart-wrap");
                    checkFilterControls(mc, "与", "或", "非");
                    click(mc,"或");
                    phase=16;
                }
                case 16 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("total:2")) throw new AssertionError("wrap "+tree.getMenu().page());
                    checkFilterControls(mc, "与", "或", "非", "添加子条件", "移除外层");
                    shot(mc,"smart-or");
                    click(mc,"添加子条件");
                    click(mc,"逻辑");
                    checkFilterControls(mc, "与", "或", "非", "取消");
                    click(mc,"非");
                }
                case 17 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    String page=tree.getMenu().page();
                    if (!page.contains("empty:1b") || !page.contains("leaves:1") || !page.contains("selected:3"))
                        throw new AssertionError("empty NOT "+page);
                    shot(mc,"smart-empty-not");
                    checkFilterControls(mc, "添加子条件");
                    click(mc,"添加子条件");
                    click(mc,"NBT");
                }
                case 18 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    checkFilterControls(mc, "存在", "添加子条件", "取消");
                    tree.mouseClicked(tree.x+158,tree.y+82,0);
                    for (char ch : "components.minecraft:damage".toCharArray()) tree.charTyped(ch,0);
                    click(mc,"添加子条件");
                }
                case 19 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("components.minecraft:damage")) throw new AssertionError("child "+tree.getMenu().page());
                    checkFilterControls(mc, "存在", "保存修改");
                    click(mc,"存在");
                    click(mc,"缺失");
                    phase=65;
                }
                case 65 -> {
                    shot(mc,"smart-nbt");
                    checkFilterControls(mc, "数值 =", "保存修改");
                    click(mc,"选父节点");
                    phase=60;
                }
                case 60 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    String page=tree.getMenu().page();
                    if (!page.contains("total:4") || !page.contains("leaves:2") || page.contains("empty:1b"))
                        throw new AssertionError("active NOT "+page);
                    checkFilterControls(mc, "选中子节点", "移除外层");
                    shot(mc,"smart-not");
                    tree.mouseClicked(tree.x+45,tree.y+104,0);
                }
                case 61 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("matches:4")) throw new AssertionError("fold "+tree.getMenu().page());
                    shot(mc,"fold");
                    tree.mouseClicked(tree.x+45,tree.y+104,0);
                }
                case 62 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("matches:5")) throw new AssertionError("expand "+tree.getMenu().page());
                    click(mc,"选中子节点");
                    phase=66;
                }
                case 66 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("selected:4")) throw new AssertionError("child navigation "+tree.getMenu().page());
                    checkFilterControls(mc, "保存修改", "逻辑", "NBT");
                    click(mc,"选父节点");
                }
                case 67 -> {
                    checkFilterControls(mc, "选中子节点", "移除外层");
                    click(mc,"移除外层");
                    phase=63;
                }
                case 63 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("total:3")) throw new AssertionError("unwrap "+tree.getMenu().page());
                    click(mc,"删除");
                    click(mc,"确认");
                    phase=20;
                }
                case 20 -> {
                    var tree=(SmartFilterPanel.Hand)mc.screen;
                    if (!tree.getMenu().page().contains("total:2") || !tree.getMenu().page().contains("leaves:1"))
                        throw new AssertionError("delete "+tree.getMenu().page());
                    if (filterOnly) {
                        shot(mc, "smart-after-delete");
                        tree.mouseClicked(tree.x + 87, tree.y + 73, 0);
                        tree.mouseReleased(tree.x + 87, tree.y + 73, 0);
                        click(mc,"添加子条件");
                        click(mc,"选择样品");
                        phase = 70;
                        return;
                    }
                    mc.screen.onClose();
                    server.execute(()->{
                        var player=server.getPlayerList().getPlayer(id);
                        var wireless=new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
                        wireless.set(appeng.api.ids.AEComponents.STORED_ENERGY,1000000.0);
                        wireless.set(appeng.api.ids.AEComponents.WIRELESS_LINK_TARGET,net.minecraft.core.GlobalPos.of(player.level().dimension(),POS.north()));
                        player.getInventory().setItem(0,wireless);
                        player.inventoryMenu.broadcastChanges();
                    });
                }
                case 70 -> {
                    var marker = (SmartFilterMarkScreen) mc.screen;
                    checkPanelLayout(marker);
                    shot(mc, "smart-marker");
                    marker.mouseClicked(marker.x + 18, marker.y + 89, 0);
                    marker.mouseReleased(marker.x + 18, marker.y + 89, 0);
                    marker.mouseClicked(marker.x + 18, marker.y + 40, 1);
                    marker.mouseClicked(marker.x + 18, marker.y + 89, 0);
                    marker.mouseDragged(marker.x + 18, marker.y + 40, 0, 0, -49);
                    marker.mouseReleased(marker.x + 18, marker.y + 40, 0);
                }
                case 71 -> {
                    shot(mc, "smart-marked");
                    click(mc, "使用样品");
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    if (!tree.getMenu().page().contains("leaves:1")) throw new AssertionError("sample changed rules");
                    click(mc, "取 ID");
                    click(mc, "添加子条件");
                }
                case 72 -> {
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    String page = tree.getMenu().page();
                    if (!page.contains("minecraft:iron_ingot") || !page.contains("leaves:2")
                            || mc.player.getInventory().getItem(9).getCount() != 4) throw new AssertionError("mark " + page);
                    shot(mc, "smart-sample");
                    tree.mouseClicked(tree.x + 90, tree.y + 105, 0);
                    tree.mouseDragged(tree.x + 90, tree.y + 83, 0, 0, -22);
                    tree.mouseReleased(tree.x + 90, tree.y + 83, 0);
                }
                case 73 -> {
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    String page = tree.getMenu().page();
                    if (!page.contains("selected:2") || page.indexOf("minecraft:iron_ingot") > page.indexOf("minecraft:iron_*"))
                        throw new AssertionError("reorder " + page);
                    shot(mc, "smart-moved");
                    JeiSample.dropSword(tree);
                    if (!page.equals(tree.getMenu().page())) throw new AssertionError("JEI sample saved as rule");
                    click(mc, "选标签");
                }
                case 74 -> {
                    var picker = (SmartFilterValueScreen) mc.screen;
                    checkPanelLayout(picker);
                    var scroll = picker.children().stream().filter(com.moakiee.ae2lt.client.widgets.Ae2ScrollbarWidget.class::isInstance)
                            .map(com.moakiee.ae2lt.client.widgets.Ae2ScrollbarWidget.class::cast).findFirst().orElseThrow();
                    shot(mc, "smart-tags");
                    if (!scroll.visible) throw new AssertionError("expected scrollbar for sword tags");
                    picker.mouseScrolled(picker.x + 80, picker.y + 80, 0, -1);
                    if (scroll.getCurrentScroll() != 1)
                        throw new AssertionError("tag picker wheel scroll " + scroll.getCurrentScroll());
                    phase = 81;
                }
                case 81 -> {
                    shot(mc, "smart-tags-scroll");
                    pickField(mc, "minecraft:swords");
                    click(mc, "保存修改");
                    phase = 75;
                }
                case 75 -> {
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    if (!tree.getMenu().page().contains("#minecraft:swords")) throw new AssertionError("tag lookup " + tree.getMenu().page());
                    shot(mc, "smart-tag");
                    click(mc, "NBT");
                    click(mc, "从样品选择 NBT");
                }
                case 76 -> {
                    checkPanelLayout((TerminalPanel) mc.screen);
                    shot(mc, "smart-paths");
                    pickField(mc, "minecraft:damage");
                    click(mc, "保存修改");
                }
                case 77 -> {
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    var rows = net.minecraft.nbt.TagParser.parseTag(tree.getMenu().page()).getList("rows", 10);
                    var row = rows.getCompound(2);
                    if (!row.getString("field").equals("components.minecraft:damage") || !row.getString("op").equals("number")
                            || !row.getString("value").equals("12")) throw new AssertionError("NBT lookup " + row);
                    shot(mc, "smart-path");
                    server.execute(() -> {
                        var menu = (SmartFilterMenu) server.getPlayerList().getPlayer(id).containerMenu;
                        for (String item : java.util.List.of("paper", "stick", "clay", "quartz", "gold_ingot", "coal", "emerald", "diamond", "iron_sword")) {
                            menu.smart(SmartFilterEditor.Edit.condition(menu.revision(), "add", 1, "id",
                                    appeng.api.stacks.AEKeyType.items().getId().toString(), "minecraft:" + item, "", ""));
                        }
                    });
                }
                case 78 -> {
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    if (net.minecraft.nbt.TagParser.parseTag(tree.getMenu().page()).getInt("offset") != 6)
                        throw new AssertionError("scroll to inserted row " + tree.getMenu().page());
                    var draft = tree.children().stream().filter(appeng.client.gui.widgets.AETextField.class::isInstance)
                            .map(appeng.client.gui.widgets.AETextField.class::cast).filter(box -> box.visible && box.getY() > tree.y + 40)
                            .findFirst().orElseThrow();
                    draft.setValue("minecraft:*_sword");
                    tree.mouseScrolled(tree.x + 60, tree.y + 95, 0, 1);
                }
                case 79 -> {
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    checkPanelLayout(tree);
                    if (net.minecraft.nbt.TagParser.parseTag(tree.getMenu().page()).getInt("offset") != 5)
                        throw new AssertionError("wheel must scroll exactly one row " + tree.getMenu().page());
                    shot(mc, "smart-scroll");
                    tree.mouseClicked(tree.x + 140, tree.y + 137, 0);
                    tree.mouseDragged(tree.x + 140, tree.y + 50, 0, 0, -87);
                    tree.mouseReleased(tree.x + 140, tree.y + 50, 0);
                }
                case 80 -> {
                    var tree = (SmartFilterPanel.Hand) mc.screen;
                    var window = net.minecraft.nbt.TagParser.parseTag(tree.getMenu().page());
                    if (window.getInt("offset") != 0 || window.getInt("selected") != 12
                            || tree.children().stream().filter(appeng.client.gui.widgets.AETextField.class::isInstance)
                            .map(appeng.client.gui.widgets.AETextField.class::cast).noneMatch(box -> box.visible && box.getValue().equals("minecraft:*_sword")))
                        throw new AssertionError("scroll thumb and draft retention " + window);
                    shot(mc, "smart-scroll-top");
                    System.out.println("SMART_FILTER_CLIENT_PASS");
                    phase = -1;
                    if (!Boolean.getBoolean("ae2lt.keepFilterOpen")) {
                        tree.onClose();
                        mc.stop();
                    }
                }
                case 21 -> server.execute(()->ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get().open(
                        server.getPlayerList().getPlayer(id),MenuLocators.forInventorySlot(0),false));
                case 22 -> click(mc,"经验管理");
                case 23 -> {
                    var screen=(TianshuCraftingTermScreen<?>)mc.screen;
                    if (screen.getMenu().supplyState.isEmpty()) throw new AssertionError("wireless XP");
                    checkLevelLabels(mc, true);
                    shot(mc,"wireless");
                    click(mc,"自动补货");
                    click(mc,"经验");
                }
                case 24 -> {
                    shot(mc,"wirelessAuto");
                    mc.screen.onClose();
                    mc.screen.onClose();
                    phase = 90;
                }
                case 90 -> server.execute(() -> {
                    var p = server.getPlayerList().getPlayer(id);
                    p.getInventory().getItem(0).remove(appeng.api.ids.AEComponents.WIRELESS_LINK_TARGET);
                    p.getInventory().setItem(9, new ItemStack(net.minecraft.world.item.Items.ARROW, 6));
                    p.getInventory().setItem(10, new ItemStack(Items.WATER_BUCKET));
                    var filter = new ItemStack(ModItems.OVERLOADED_FILTER_COMPONENT.get());
                    ((OverloadedFilterComponentItem) filter.getItem()).getConfigInventory(filter)
                            .setStack(0, new GenericStack(AEItemKey.of(Items.ARROW), 1));
                    p.getInventory().setItem(11, filter);
                    var smart = new ItemStack(ModItems.SMART_FILTER.get());
                    smart.set(ModDataComponents.SMART_FILTER, CustomData.of(smartArrowFilter()));
                    p.getInventory().setItem(12, smart);
                    p.getInventory().setItem(13, new ItemStack(ModItems.OVERLOADED_FILTER_COMPONENT.get()));
                    p.inventoryMenu.broadcastChanges();
                    ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get().open(p, MenuLocators.forInventorySlot(0), false);
                });
                case 91 -> {
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    var original = menu.getCarried();
                    try {
                        menu.setCarried(new ItemStack(Items.STONE));
                        click(mc, "自动补货");
                        if (((SupplyPanel) mc.screen).sample != null) throw new AssertionError("automatic cursor sample");
                    } finally {
                        menu.setCarried(original);
                    }
                }
                case 92 -> {
                    var panel = (SupplyPanel) mc.screen;
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    if (net.minecraft.nbt.TagParser.parseTag(menu.supplyState).getBoolean("online"))
                        throw new AssertionError("offline terminal reported online");
                    for (var text : new String[]{"执行一次", "启用自动"}) {
                        var button = panel.children().stream().filter(PanelButton.class::isInstance)
                                .map(PanelButton.class::cast).filter(b -> b.getMessage().getString().equals(text)).findFirst().orElseThrow();
                        if (button.active) throw new AssertionError("offline button " + text);
                    }
                    checkSupplyLayout(mc);
                    if (panel.acceptsMark(new ItemStack(Items.STONE))) throw new AssertionError("ghost on empty list");
                    var original = menu.getCarried();
                    try {
                        menu.setCarried(new ItemStack(Items.STONE));
                        openNewRule(mc);
                    } finally {
                        menu.setCarried(original);
                    }
                    phase = 114;
                }
                case 114 -> {
                    var panel = checkNewRule(mc, 0);
                    shot(mc, "supplyNew");
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    var original = menu.getCarried();
                    try {
                        menu.setCarried(new ItemStack(Items.STONE));
                        clickMarker(panel, 0);
                        if (!AEItemKey.of(Items.STONE).equals(panel.sample)) throw new AssertionError("manual cursor sample");
                        clickMarker(panel, 1);
                        requireActive(mc, "确认创建", false);
                    } finally {
                        menu.setCarried(original);
                    }
                    dragMask(panel, 9, 9, 0);
                    if (panel.sample != null) throw new AssertionError("slot paint marked a sample");
                    clickMarker(panel, 0);
                    dragMask(panel, 9, 9, 0);
                    if (!AEItemKey.of(Items.ARROW).equals(panel.sample)) throw new AssertionError("sample picker");
                    click(mc, "清空");
                    requireActive(mc, "确认创建", false);
                    dragMask(panel, 9, 12, 0);
                    dragMask(panel, 12, 10, 1);
                    confirmNewRule(mc);
                    phase = 93;
                }
                case 93 -> {
                    var state = supplyRow(mc, 0, "minecraft:arrow");
                    if (state.getInt("count") != 6
                            || state.getCompound("rule").getLong("mask") != 1L << 9
                            || state.getList("rows", Tag.TAG_COMPOUND).size() != 1
                            || mc.player.getInventory().getItem(9).getCount() != 6)
                        throw new AssertionError("offline sample " + state);
                    shot(mc, "offlineItems");
                    var panel = (SupplyPanel) mc.screen;
                    markSlot(panel, 10);
                    click(mc, "清空");
                    thresholds(panel, "99", "1", "2");
                    requireActive(mc, "替换标记", false);
                    openNewRule(mc);
                    phase = 115;
                }
                case 115 -> {
                    var panel = checkNewRule(mc, 1);
                    markSlot(panel, 10);
                    click(mc, "流体");
                    click(mc, "副手");
                    click(mc, "合计");
                    thresholds(panel, "1", "2", "3");
                    requireActive(mc, "确认创建", true);
                    click(mc, "取消");
                }
                case 116 -> {
                    var state = supplyRow(mc, 0, "minecraft:arrow");
                    var rule = state.getCompound("rule");
                    if (state.getInt("size") != 1 || rule.getInt("low") != 32 || rule.getInt("target") != 64
                            || rule.getInt("high") != 64 || rule.getLong("mask") != 1L << 9 || rule.getInt("flags") != 17)
                        throw new AssertionError("cancel mutated the original rule " + state);
                    requireActive(mc, "保存规则", true);
                    openNewRule(mc);
                }
                case 117 -> {
                    var panel = checkNewRule(mc, 1);
                    markSlot(panel, 10);
                    click(mc, "流体");
                    click(mc, "副手");
                    dragMask(panel, 10, 10, 0);
                    click(mc, "合计");
                    requireActive(mc, "下单", false);
                    thresholds(panel, "1000", "1000", "1000000001");
                    requireActive(mc, "确认创建", false);
                    thresholds(panel, "1000", "1000", "1000000000");
                    int width = panel.width, height = panel.height;
                    panel.resize(mc, 320, 240);
                    checkSupplyLayout(mc);
                    panel.resize(mc, width, height);
                    checkSupplyLayout(mc);
                    confirmNewRule(mc);
                    phase = 100;
                }
                case 100 -> {
                    var state = supplyRow(mc, 1, "minecraft:water");
                    var rule = state.getCompound("rule");
                    if (!state.getBoolean("fluid") || state.getLong("count") != 1000 || rule.getInt("flags") != 81
                            || rule.getLong("mask") != ((1L << 40) | (1L << 10)) || rule.getInt("high") != 1_000_000_000
                            || !mc.player.getInventory().getItem(10).is(Items.WATER_BUCKET))
                        throw new AssertionError("container sample or per-slot mask " + state);
                    shot(mc, "supplyFluid");
                    openNewRule(mc);
                    phase = 118;
                }
                case 118 -> {
                    var panel = checkNewRule(mc, 2);
                    markSlot(panel, 13);
                    requireActive(mc, "确认创建", false);
                    markSlot(panel, 11);
                    requireActive(mc, "模糊", false);
                    requireActive(mc, "下单", false);
                    click(mc, "存回");
                    click(mc, "补入");
                    thresholds(panel, "0", "0", "0");
                    confirmNewRule(mc);
                    phase = 101;
                }
                case 101 -> {
                    var state = supplyRow(mc, 2, ModItems.OVERLOADED_FILTER_COMPONENT.getId().toString());
                    var stack = mc.player.getInventory().getItem(11);
                    if (!state.getBoolean("filter") || state.getCompound("rule").getInt("flags") != 18
                            || !stack.is(ModItems.OVERLOADED_FILTER_COMPONENT.get())
                            || !AEItemKey.of(Items.ARROW).equals(((OverloadedFilterComponentItem) stack.getItem()).getConfigInventory(stack).getKey(0)))
                        throw new AssertionError("ordinary filter snapshot " + state);
                    openNewRule(mc);
                    phase = 119;
                }
                case 119 -> {
                    var panel = checkNewRule(mc, 3);
                    clickMarker(panel, 0);
                    dragMask(panel, 12, 12, 0);
                    requireActive(mc, "模糊", false);
                    confirmNewRule(mc);
                    phase = 102;
                }
                case 102 -> {
                    var state = supplyRow(mc, 3, ModItems.SMART_FILTER.getId().toString());
                    var stack = mc.player.getInventory().getItem(12);
                    if (!state.getBoolean("filter") || state.getCompound("rule").getInt("flags") != 17
                            || state.getCompound("rule").getLong("mask") != SupplySlots.BAG || !stack.is(ModItems.SMART_FILTER.get())
                            || !com.moakiee.ae2lt.item.SmartFilterItem.document(stack).equals(smartArrowFilter()))
                        throw new AssertionError("smart filter snapshot " + state);
                    shot(mc, "supplyFilters");
                    openNewRule(mc);
                    phase = 120;
                }
                case 120 -> {
                    var panel = checkNewRule(mc, 4);
                    if (panel.acceptsMark(mc.player.getInventory().getItem(12))) throw new AssertionError("JEI cannot snapshot components");
                    var sword = new ItemStack(Items.IRON_SWORD);
                    sword.setDamageValue(12);
                    if (net.neoforged.fml.ModList.get().isLoaded("jei")) JeiSample.dropSupply(panel, sword);
                    else panel.mark(sword);
                    if (!AEItemKey.of(Items.IRON_SWORD).equals(panel.sample)) throw new AssertionError("JEI base ID");
                    click(mc, "全选");
                    click(mc, "模糊");
                    click(mc, "存回");
                    click(mc, "补入");
                    thresholds(panel, "0", "0", "65537");
                    requireActive(mc, "确认创建", false);
                    thresholds(panel, "0", "0", "65536");
                    confirmNewRule(mc);
                    phase = 103;
                }
                case 103 -> {
                    var rule = supplyRow(mc, 4, "minecraft:iron_sword").getCompound("rule");
                    if (rule.getInt("flags") != 50 || rule.getLong("mask") != (1L << 41) - 1 || rule.getInt("high") != 65536)
                        throw new AssertionError("JEI item, fuzzy or full mask " + rule);
                    openNewRule(mc);
                    phase = 121;
                }
                case 121 -> {
                    var panel = checkNewRule(mc, 5);
                    panel.mark(GenericStack.wrapInItemStack(AEFluidKey.of(Fluids.LAVA), 1));
                    click(mc, "快捷栏");
                    confirmNewRule(mc);
                    phase = 104;
                }
                case 104 -> {
                    var state = supplyRow(mc, 5, "minecraft:lava");
                    if (!state.getBoolean("fluid") || state.getCompound("rule").getLong("mask") != 511L
                            || state.getCompound("rule").getInt("flags") != 17 || state.getCompound("rule").getInt("target") != 1000)
                        throw new AssertionError("JEI fluid or hotbar " + state);
                    checkSupplyLayout(mc);
                    shot(mc, "supplyList");
                    click(mc, "↑");
                }
                case 105 -> {
                    supplyRow(mc, 4, "minecraft:lava");
                    click(mc, "↓");
                }
                case 106 -> {
                    supplyRow(mc, 5, "minecraft:lava");
                    var panel = (SupplyPanel) mc.screen;
                    markSlot(panel, 9);
                    click(mc, "副手");
                    requireActive(mc, "新增规则", true);
                    requireActive(mc, "替换标记", true);
                    click(mc, "替换标记");
                }
                case 107 -> {
                    var state = supplyRow(mc, 5, "minecraft:arrow");
                    if (state.getInt("size") != 6 || state.getBoolean("fluid") || state.getCompound("rule").getLong("mask") != 1L << 40)
                        throw new AssertionError("replace with duplicate " + state);
                    click(mc, "停用");
                }
                case 108 -> {
                    var state = supplyRow(mc, 5, "minecraft:arrow");
                    if ((state.getCompound("rule").getInt("flags") & 16) != 0) throw new AssertionError("rule toggle");
                    var panel = (SupplyPanel) mc.screen;
                    markSlot(panel, 10);
                    requireActive(mc, "替换标记", true);
                    if (!panel.mouseScrolled(panel.x + 36, panel.y + 58, 0, 1)) throw new AssertionError("list scroll");
                    panel.mouseClicked(panel.x + 36, panel.y + 58, 0);
                    panel.mouseReleased(panel.x + 36, panel.y + 58, 0);
                }
                case 109 -> {
                    var state = supplyRow(mc, 0, "minecraft:arrow");
                    if (state.getCompound("rule").getLong("mask") != 1L << 9 || state.getLong("count") != 6)
                        throw new AssertionError("independent rule masks " + state);
                    requireActive(mc, "保存规则", true);
                    click(mc, "常规补货 · 关");
                }
                case 110 -> {
                    var state = supplyRow(mc, 0, "minecraft:arrow");
                    if (!state.getBoolean("regular") || !state.getBoolean("configured")) throw new AssertionError("regular switch");
                    click(mc, "配置补货 · 开");
                }
                case 111 -> {
                    if (supplyRow(mc, 0, "minecraft:arrow").getBoolean("configured")) throw new AssertionError("rules switch");
                    click(mc, "经验");
                }
                case 112 -> click(mc, "经验管理 · 开");
                case 113 -> {
                    var state = TagParser.parseTag(((TianshuCraftingTermMenu) mc.player.containerMenu).supplyState);
                    if (state.getBoolean("experience") || !state.getBoolean("regular") || state.getBoolean("configured"))
                        throw new AssertionError("independent mode switches " + state);
                    click(mc, "经验管理 · 关");
                    phase = 94;
                }
                case 94 -> {
                    click(mc, "补入");
                    click(mc, "保存");
                }
                case 95 -> {
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    if (net.minecraft.nbt.TagParser.parseTag(menu.supplyState).getInt("flags") != 1)
                        throw new AssertionError("offline XP save " + menu.supplyState);
                    shot(mc, "offlineXp");
                    mc.screen.onClose();
                    mc.screen.onClose();
                }
                case 96 -> server.execute(() -> {
                    var p = server.getPlayerList().getPlayer(id);
                    var stack = p.getInventory().getItem(0);
                    stack.set(appeng.api.ids.AEComponents.WIRELESS_LINK_TARGET, net.minecraft.core.GlobalPos.of(p.level().dimension(), POS.north()));
                    p.getInventory().setItem(9, ItemStack.EMPTY);
                    p.inventoryMenu.broadcastChanges();
                    ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get().open(p, MenuLocators.forInventorySlot(0), false);
                });
                case 97 -> click(mc, "自动补货");
                case 98 -> {
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    var state = net.minecraft.nbt.TagParser.parseTag(menu.supplyState);
                    if (!state.getBoolean("online") || state.getBoolean("active") || state.getInt("flags") != 1
                            || !state.getString("name").equals("minecraft:arrow") || state.getInt("count") != 0)
                        throw new AssertionError("reconnected profile " + state);
                    if (!state.getBoolean("regular") || state.getBoolean("configured") || !state.getBoolean("experience")
                            || state.getCompound("rule").getLong("mask") != 1L << 9)
                        throw new AssertionError("offline switches and mask did not persist " + state);
                    dragMask((SupplyPanel) mc.screen, 39, 36, 0);
                    click(mc, "下单");
                    click(mc, "保存规则");
                }
                case 99 -> {
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    var state = supplyRow(mc, 0, "minecraft:arrow");
                    var rule = state.getCompound("rule");
                    if (state.getInt("size") != 6 || rule.getInt("flags") != 21 || rule.getLong("mask") != ((1L << 9) | (15L << 36)))
                        throw new AssertionError("existing rule update without sample " + menu.supplyState);
                    shot(mc, "reconnected");
                    mc.screen.onClose();
                    mc.screen.onClose();
                    phase = 25;
                }
                case 25 -> server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    // Replacing last run's block can drop a card into the test world.
                    player.getInventory().clearContent();
                    player.getInventory().setItem(10,new ItemStack(ModItems.VACUUM_CARD.get(),2));
                    var induction=com.moakiee.ae2lt.logic.energy.AppFluxBridge.getInductionCard();
                    if (induction!=null) player.getInventory().setItem(11,new ItemStack(induction));
                    player.inventoryMenu.broadcastChanges();
                    MenuOpener.open(OverloadedPatternProviderMenu.TYPE,player,
                            MenuLocators.forBlockEntity(player.level().getBlockEntity(POS.west())));
                });
                case 26 -> {
                    var menu=(OverloadedPatternProviderMenu)mc.player.containerMenu;
                    var slots=menu.getSlots(SlotSemantics.UPGRADE);
                    if (mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=2 || slots.stream().anyMatch(Slot::hasItem))
                        throw new AssertionError("unexpected initial card count");
                    if (slots.size()!=OverloadedPatternProviderBlockEntity.UPGRADE_SLOTS
                            || slots.stream().map(s -> s.y).distinct().count()!=slots.size())
                        throw new AssertionError("duplicate or missing upgrade slots");
                    for (var slot : slots) {
                        if (!(slot instanceof RestrictedInputSlot input) || input.getIcon()!=Icon.BACKGROUND_UPGRADE
                                || input.getCustomTooltip(ItemStack.EMPTY)!=null || slot.x<0 || slot.y<0
                                || slot.mayPlace(new ItemStack(Items.DIRT)) || slot.getMaxStackSize()!=1
                                || !slot.mayPlace(new ItemStack(ModItems.VACUUM_CARD.get())))
                            throw new AssertionError("standard upgrade slot "+slot.x+" "+slot.y);
                    }
                    checkVacuumButton(mc, false);
                    hoverSlot(mc, slots.getFirst());
                    phase = 260;
                }
                case 260 -> {
                    shot(mc,"vacuumEmpty");
                    var menu=(OverloadedPatternProviderMenu)mc.player.containerMenu;
                    var induction=com.moakiee.ae2lt.logic.energy.AppFluxBridge.getInductionCard();
                    if (induction!=null) {
                        quickMove(mc,menu,induction);
                    }
                    quickMove(mc,menu,ModItems.VACUUM_CARD.get());
                    phase = 27;
                }
                case 27 -> {
                    var menu=(OverloadedPatternProviderMenu)mc.player.containerMenu;
                    var slot=vacuumSlot(menu);
                    if (mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=1)
                        throw new AssertionError("vacuum shift-click "+menu.getItems());
                    var induction=com.moakiee.ae2lt.logic.energy.AppFluxBridge.getInductionCard();
                    if (induction!=null && menu.getSlots(SlotSemantics.UPGRADE).stream().noneMatch(
                            s->s.getItem().is(induction) && s.y!=slot.y))
                        throw new AssertionError("induction card conflict");
                    checkVacuumButton(mc, true);
                    phase = 270;
                }
                case 270 -> {
                    var menu=(OverloadedPatternProviderMenu)mc.player.containerMenu;
                    shot(mc, com.moakiee.ae2lt.logic.energy.AppFluxBridge.getInductionCard()!=null?"providerFlux":"provider");
                    quickMove(mc,menu,ModItems.VACUUM_CARD.get());
                    hoverSlot(mc, vacuumSlot(menu));
                }
                case 271 -> {
                    shot(mc, "vacuumCard");
                    click(mc,"真空卡设置");
                    phase = 28;
                }
                case 28 -> {
                    if ((((OverloadedPatternProviderMenu)mc.player.containerMenu).vacuumState&VacuumCollector.INSTALLED)==0
                            || mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=1)
                        throw new AssertionError("vacuum installation or overflow");
                    var panel=(VacuumPanel)mc.screen;
                    panel.mouseScrolled(panel.x+50,panel.y+67,0,-1);
                    panel.mouseScrolled(panel.x+50,panel.y+88,0,-1);
                    panel.mouseScrolled(panel.x+200,panel.y+109,0,1);
                    panel.mouseClicked(panel.x+252,panel.y+68,0);
                    click(mc,"显示范围");
                }
                case 29 -> {
                    long state=((OverloadedPatternProviderMenu)mc.player.containerMenu).vacuumState;
                    if (!VacuumCollector.showing(state) || !VacuumCollector.area(state).equals(new VacuumArea(8,6,9,1,0,1)))
                        throw new AssertionError("area synchronization "+VacuumCollector.area(state));
                    shot(mc,"vacuum");
                    mc.screen.onClose();
                    mc.screen.onClose();
                    server.execute(()->{
                        var player=server.getPlayerList().getPlayer(id);
                        player.teleportTo(player.serverLevel(),0.5,104,14.5,180,20);
                    });
                }
                case 30 -> {
                    shot(mc,"area");
                    server.execute(()->{
                        var player=server.getPlayerList().getPlayer(id);
                        player.teleportTo(0.5,101,2.5);
                    });
                }
                case 31 -> server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    MenuOpener.open(OverloadedPatternProviderMenu.TYPE,player,
                            MenuLocators.forBlockEntity(player.level().getBlockEntity(POS.west())));
                });
                case 32 -> {
                    ((OverloadedPatternProviderMenu)mc.player.containerMenu).clientToggleFilteredImport();
                    click(mc,"真空卡设置");
                }
                case 33 -> {
                    var menu=(OverloadedPatternProviderMenu)mc.player.containerMenu;
                    for (int i=0; i<VacuumArea.VALUES; i++) {
                        for (int n=0; n<(i<3 ? 4 : 10); n++) menu.vacuum(VacuumCollector.step(i,i==4 ? -5 : 5));
                    }
                }
                case 34 -> {
                    long state=((OverloadedPatternProviderMenu)mc.player.containerMenu).vacuumState;
                    if (!VacuumCollector.showing(state) || !VacuumCollector.area(state).equals(new VacuumArea(25,25,25,50,-50,50)))
                        throw new AssertionError("maximum area synchronization "+VacuumCollector.area(state));
                    shot(mc,"maximum");
                    click(mc,"隐藏范围");
                    click(mc,"重置范围");
                    mc.screen.onClose();
                    var menu=(OverloadedPatternProviderMenu)mc.player.containerMenu;
                    mc.gameMode.handleInventoryMouseClick(menu.containerId,vacuumSlot(menu).index,0,ClickType.QUICK_MOVE,mc.player);
                }
                case 35 -> {
                    checkVacuumButton(mc, false);
                    long state=((OverloadedPatternProviderMenu)mc.player.containerMenu).vacuumState;
                    if ((state & VacuumCollector.INSTALLED)!=0 || VacuumCollector.showing(state)
                            || !VacuumCollector.area(state).equals(VacuumArea.DEFAULT))
                        throw new AssertionError("vacuum removal and reset");
                    if (mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=2)
                        throw new AssertionError("card missing from inventory");
                    mc.screen.onClose();
                }
                case 36 -> server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    player.level().setBlockAndUpdate(POS.above(),com.moakiee.ae2lt.registry.ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState());
                });
                case 37 -> server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    MenuOpener.open(OverloadedInterfaceMenu.TYPE,player,
                            MenuLocators.forBlockEntity(player.level().getBlockEntity(POS.above())));
                });
                case 38 -> {
                    checkVacuumButton(mc, false);
                    quickMove(mc,(OverloadedInterfaceMenu)mc.player.containerMenu,ModItems.VACUUM_CARD.get());
                }
                case 39 -> {
                    var menu=(OverloadedInterfaceMenu)mc.player.containerMenu;
                    if ((menu.vacuumState&VacuumCollector.INSTALLED)==0)
                        throw new AssertionError("interface installation");
                    checkVacuumButton(mc,true);
                    quickMove(mc,menu,ModItems.VACUUM_CARD.get());
                    phase = 390;
                }
                case 390 -> {
                    var menu=(OverloadedInterfaceMenu)mc.player.containerMenu;
                    if (menu.getAllConfigSlots().stream().anyMatch(Slot::hasItem))
                        throw new AssertionError("vacuum quick move changed interface config");
                    shot(mc,"interface");
                    click(mc,"真空卡设置");
                    phase = 40;
                }
                case 40 -> {
                    if (!(mc.screen instanceof VacuumPanel) || mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=1)
                        throw new AssertionError("interface overflow");
                    mc.screen.onClose();
                    var menu=(OverloadedInterfaceMenu)mc.player.containerMenu;
                    var slot=vacuumSlot(menu);
                    mc.gameMode.handleInventoryMouseClick(menu.containerId,slot.index,0,ClickType.QUICK_MOVE,mc.player);
                }
                case 41 -> {
                    checkVacuumButton(mc, false);
                    if (mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=2)
                        throw new AssertionError("interface card removal");
                    mc.screen.onClose();
                }
                case 42 -> {
                    Files.writeString(Path.of("supply.txt"),"pass");
                    phase=-1;
                    mc.stop();
                }
            }
        } catch(Throwable failure) {
            failure.printStackTrace();
            phase = -1;
            if (!filterOnly || !Boolean.getBoolean("ae2lt.keepFilterOpen")) mc.stop();
        }
    }
    private static void transfer(Minecraft mc, String action, boolean shift, boolean ctrl) throws Exception {
        var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
        int revision = net.minecraft.nbt.TagParser.parseTag(menu.supplyState).getInt("revision");
        menu.supply(new PersonalSupply.Edit(action, -1, 0, 30, 0, ExperienceBalance.modifiers(shift, ctrl), -1, revision));
    }

    private static void checkLevelLabels(Minecraft mc, boolean compact) {
        int both = ExperienceBalance.modifiers(true, true);
        for (String op : new String[]{"in1","in10","out1","out10"}) {
            var normal = ExperienceWorkPage.label(op, 0, compact).getString();
            var maximum = ExperienceWorkPage.label(op, both, compact).getString();
            var button = mc.screen.children().stream().filter(PanelButton.class::isInstance)
                    .map(PanelButton.class::cast).filter(b -> b.visible && b.getMessage().getString().equals(normal))
                    .findFirst().orElseThrow();
            if (!maximum.contains(op.endsWith("10") ? "500" : "50") || mc.font.width(maximum) > button.getWidth()-4)
                throw new AssertionError("truncated XP button " + maximum + " width " + mc.font.width(maximum)
                        + " available " + (button.getWidth()-4));
            var tip = ((appeng.client.gui.widgets.ITooltip)button).getTooltipMessage();
            if (tip.size() < 2 || !tip.getFirst().getString().equals(ExperienceWorkPage.label(op, 0, false).getString()))
                throw new AssertionError("unexpected XP tooltip " + tip);
        }
    }

    private static Slot vacuumSlot(appeng.menu.AEBaseMenu menu) {
        return menu.getSlots(SlotSemantics.UPGRADE).stream()
                .filter(s -> s.getItem().is(ModItems.VACUUM_CARD.get())).findFirst().orElseThrow();
    }

    private static void checkVacuumButton(Minecraft mc, boolean installed) throws ReflectiveOperationException {
        var button = mc.screen.children().stream().filter(TextureToggleButton.class::isInstance)
                .map(TextureToggleButton.class::cast).filter(b -> b.getMessage().getString().equals("真空卡设置"))
                .findFirst().orElseThrow();
        if (button.visible != installed || button.active != installed || button.isTooltipAreaVisible()!=installed
                || button.getTooltip()!=null || !button.getTooltipMessage().equals(java.util.List.of(button.getMessage())))
            throw new AssertionError("vacuum toolbar state or duplicate tooltip");
        if (installed) hover(mc, button.getX()+8, button.getY()+8);
    }

    private static void hoverSlot(Minecraft mc, Slot slot) throws ReflectiveOperationException {
        var screen = (appeng.client.gui.AEBaseScreen<?>)mc.screen;
        hover(mc, screen.getGuiLeft()+slot.x+8, screen.getGuiTop()+slot.y+8);
    }

    private static void hover(Minecraft mc, int x, int y) throws ReflectiveOperationException {
        var window = mc.getWindow();
        var move = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
        move.setAccessible(true);
        move.invoke(mc.mouseHandler, window.getWindow(),
                x * (double) window.getScreenWidth() / window.getGuiScaledWidth(),
                y * (double) window.getScreenHeight() / window.getGuiScaledHeight());
    }

    private static void quickMove(Minecraft mc,appeng.menu.AEBaseMenu menu,net.minecraft.world.item.Item item) {
        var slot=menu.slots.stream().filter(s->menu.isPlayerSideSlot(s) && s.getItem().is(item)).findFirst().orElseThrow();
        mc.gameMode.handleInventoryMouseClick(menu.containerId,slot.index,0,ClickType.QUICK_MOVE,mc.player);
    }

    private static CompoundTag smartArrowFilter() {
        try {
            return TagParser.parseTag("{version:2,rules:[{kind:or,depth:1b},{kind:id,depth:2b,field:'minecraft:arrow'}]}");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException invalid) {
            throw new AssertionError(invalid);
        }
    }

    private static CompoundTag supplyRow(Minecraft mc, int index, String name) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var state = TagParser.parseTag(((TianshuCraftingTermMenu) mc.player.containerMenu).supplyState);
        var rows = state.getList("rows", Tag.TAG_COMPOUND);
        var row = rows.getCompound(index);
        if (((SupplyPanel) mc.screen).sample != null || state.getInt("index") != index
                || rows.size() != state.getInt("size") || !name.equals(state.getString("name"))
                || !name.equals(row.getString("name")) || row.getBoolean("fluid") != state.getBoolean("fluid")
                || row.getBoolean("filter") != state.getBoolean("filter")
                || row.getInt("flags") != state.getCompound("rule").getInt("flags"))
            throw new AssertionError("supply list selection " + index + " " + state);
        return state;
    }

    private static void openNewRule(Minecraft mc) {
        requireActive(mc, "新增规则", true);
        click(mc, "新增规则");
        var panel = (SupplyPanel) mc.screen;
        if (panel.sample != null || !panel.getTitle().getString().equals("新建补货规则"))
            throw new AssertionError("not a blank rule page");
        requireActive(mc, "确认创建", false);
        requireActive(mc, "取消", true);
    }

    private static SupplyPanel checkNewRule(Minecraft mc, int size) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var panel = (SupplyPanel) mc.screen;
        var state = TagParser.parseTag(((TianshuCraftingTermMenu) mc.player.containerMenu).supplyState);
        if (state.getInt("index") != PersonalSupply.NEW_RULE_PAGE || state.contains("rule") || state.getInt("size") != size
                || state.getList("rows", Tag.TAG_COMPOUND).size() != size || panel.sample != null)
            throw new AssertionError("wrong new rule page " + state);
        var values = thresholdFields(panel).stream().map(box -> box.getValue()).toList();
        if (!values.equals(java.util.List.of("32", "64", "64"))) throw new AssertionError("inherited thresholds " + values);
        for (var child : panel.children()) {
            if (child instanceof PanelButton button && button.visible && java.util.List.of("保存规则", "新增规则", "替换标记",
                    "停用", "启用", "删除", "↑", "↓", "经验", "执行一次", "流体").contains(button.getMessage().getString()))
                throw new AssertionError("existing rule control on creation page " + button.getMessage().getString());
        }
        checkSupplyLayout(mc);
        requireActive(mc, "合计", true);
        requireActive(mc, "确认创建", false);
        return panel;
    }

    private static void confirmNewRule(Minecraft mc) {
        requireActive(mc, "确认创建", true);
        click(mc, "确认创建");
        requireActive(mc, "确认创建", false);
    }

    private static void clickMarker(SupplyPanel panel, int button) {
        var target = panel.target();
        panel.mouseClicked(target.getX() + 9, target.getY() + 9, button);
        panel.mouseReleased(target.getX() + 9, target.getY() + 9, button);
    }

    private static void checkSupplyLayout(Minecraft mc) {
        var panel = (SupplyPanel) mc.screen;
        if (panel.x < 0 || panel.y < 0 || panel.x + panel.panelWidth > panel.width || panel.y + panel.panelHeight > panel.height
                || panel.panelWidth > 320 || panel.panelHeight > 240) throw new AssertionError("oversized supply panel");
        for (var child : panel.children()) {
            if (!(child instanceof AbstractWidget widget) || !widget.visible) continue;
            if (widget instanceof appeng.client.gui.widgets.AETextField box && mc.font.width(box.getValue()) > box.getInnerWidth())
                throw new AssertionError("truncated supply threshold: " + box.getValue() + " width=" + box.getInnerWidth());
            String name = widget.getMessage().getString();
            if (widget.getX() < panel.x || widget.getY() < panel.y || widget.getX() + widget.getWidth() > panel.x + panel.panelWidth
                    || widget.getY() + widget.getHeight() > panel.y + panel.panelHeight
                    || widget instanceof PanelButton && mc.font.width(name) > widget.getWidth() - 4
                    || name.contains("锁定") || name.contains("批量") || name.contains("恢复"))
                throw new AssertionError("supply control: " + name);
        }
    }

    private static void requireActive(Minecraft mc, String name, boolean active) {
        var widget = mc.screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(control -> control.visible && name.equals(control.getMessage().getString())).findFirst().orElseThrow();
        if (widget.active != active) throw new AssertionError("supply control " + name + " active=" + widget.active);
    }

    private static java.util.List<appeng.client.gui.widgets.AETextField> thresholdFields(SupplyPanel panel) {
        var boxes = panel.children().stream().filter(appeng.client.gui.widgets.AETextField.class::isInstance)
                .map(appeng.client.gui.widgets.AETextField.class::cast).toList();
        if (boxes.size() != 3) throw new AssertionError("supply thresholds");
        return boxes;
    }

    private static void thresholds(SupplyPanel panel, String low, String target, String high) {
        var boxes = thresholdFields(panel);
        boxes.get(0).setValue(low);
        boxes.get(1).setValue(target);
        boxes.get(2).setValue(high);
    }

    private static void markSlot(SupplyPanel panel, int slot) {
        int left = panel.x + SupplySlots.left(slot) + 9, top = panel.y + SupplySlots.top(slot) + 9;
        panel.mouseClicked(left, top, 2);
        panel.mouseReleased(left, top, 2);
    }

    private static void dragMask(SupplyPanel panel, int from, int to, int button) {
        int left = panel.x + SupplySlots.left(from) + 9, top = panel.y + SupplySlots.top(from) + 9;
        int endX = panel.x + SupplySlots.left(to) + 9, endY = panel.y + SupplySlots.top(to) + 9;
        panel.mouseClicked(left, top, button);
        if (from != to) panel.mouseDragged(endX, endY, button, endX - left, endY - top);
        panel.mouseReleased(endX, endY, button);
    }

    // The supply probe runs without JEI. Keep JEI types out of the event subscriber's synthetic methods.
    private static final class JeiSample {
        static void dropSupply(SupplyPanel panel, ItemStack stack) {
            var runtime = mezz.jei.common.Internal.getJeiRuntime();
            var ingredient = runtime.getIngredientManager().createTypedIngredient(stack, false).orElseThrow();
            var handler = runtime.getScreenHelper().getGhostIngredientHandlers(panel).stream()
                    .filter(entry -> !entry.getTargetsTyped(panel, ingredient, false).isEmpty()).findFirst().orElseThrow();
            var target = handler.getTargetsTyped(panel, ingredient, true).getFirst();
            if (!target.getArea().contains(panel.x + 17, panel.y + 40)) throw new AssertionError("supply ghost target");
            target.accept(stack);
            handler.onComplete();
        }

        static void dropSword(SmartFilterPanel.Hand tree) {
            var runtime = mezz.jei.common.Internal.getJeiRuntime();
            if (!runtime.getIngredientListOverlay().isListDisplayed()) throw new AssertionError("no JEI overlay on filter tree");
            var sword = new ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
            sword.setDamageValue(12);
            var ingredient = runtime.getIngredientManager().createTypedIngredient(sword, false).orElseThrow();
            var handler = runtime.getScreenHelper().getGhostIngredientHandlers(tree).stream()
                    .filter(entry -> !entry.getTargetsTyped(tree, ingredient, false).isEmpty()).findFirst().orElseThrow();
            var target = handler.getTargetsTyped(tree, ingredient, true).getFirst();
            if (!target.getArea().contains(tree.x + 12, tree.y + 215)) throw new AssertionError("wrong drop area");
            target.accept(sword);
            handler.onComplete();
        }
    }

    private static void pickField(Minecraft mc, String query) {
        var picker = (SmartFilterValueScreen) mc.screen;
        var search = picker.children().stream().filter(appeng.client.gui.widgets.AETextField.class::isInstance)
                .map(appeng.client.gui.widgets.AETextField.class::cast).findFirst().orElseThrow();
        search.setValue(query);
        picker.mouseClicked(picker.x + 64, picker.y + 40, 0);
    }

    private static void checkPanelLayout(TerminalPanel panel) {
        var widgets = panel.children().stream()
                .filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
                .map(net.minecraft.client.gui.components.AbstractWidget.class::cast)
                .filter(w -> w.visible)
                .toList();
        for (int i = 0; i < widgets.size(); i++) {
            var a = widgets.get(i);
            if (a.getX() < panel.x || a.getY() < panel.y
                    || a.getX() + a.getWidth() > panel.x + panel.panelWidth
                    || a.getY() + a.getHeight() > panel.y + panel.panelHeight) {
                throw new AssertionError("widget outside panel bounds: " + a.getClass().getSimpleName()
                        + " (" + (a.getX() - panel.x) + "," + (a.getY() - panel.y) + " " + a.getWidth() + "x" + a.getHeight() + ")");
            }
            for (int j = i + 1; j < widgets.size(); j++) {
                var b = widgets.get(j);
                boolean overlap = a.getX() < b.getX() + b.getWidth() && a.getX() + a.getWidth() > b.getX()
                        && a.getY() < b.getY() + b.getHeight() && a.getY() + a.getHeight() > b.getY();
                if (overlap) {
                    throw new AssertionError("overlapping widgets: " + a.getMessage().getString()
                            + " and " + b.getMessage().getString());
                }
            }
        }
    }

    private static void checkFilterControls(Minecraft mc, String... expected) {
        if (mc.screen instanceof TerminalPanel panel) checkPanelLayout(panel);
        var visible = mc.screen.children().stream().filter(PanelButton.class::isInstance)
                .map(PanelButton.class::cast).filter(b -> b.visible).toList();
        var names = visible.stream().map(b -> b.getMessage().getString()).toList();
        if (!names.containsAll(java.util.List.of(expected)) || names.contains("插入父节点") || names.contains("样品")
                || names.stream().filter("与"::equals).count() > 1)
            throw new AssertionError("wrong filter controls " + names);
        for (var b : visible)
            if (mc.font.width(b.getMessage()) > b.getWidth() - 4)
                throw new AssertionError("truncated filter control " + b.getMessage().getString());
    }

    private static void click(Minecraft mc,String label) {
        for (var child : mc.screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget button
                    && button.visible && button.getMessage().getString().equals(label)) {
                mc.screen.mouseClicked(button.getX()+4,button.getY()+4,0);
                mc.screen.mouseReleased(button.getX()+4,button.getY()+4,0);
                return;
            }
        }
        throw new AssertionError("missing button "+label);
    }
    private static void shot(Minecraft mc,String name) {
        net.minecraft.client.Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),ignored->{});
    }
}
