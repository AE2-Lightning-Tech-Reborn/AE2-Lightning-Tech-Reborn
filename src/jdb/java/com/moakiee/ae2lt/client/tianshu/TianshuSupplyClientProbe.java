package com.moakiee.ae2lt.client.tianshu;

import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import com.moakiee.ae2lt.menu.*;
import com.moakiee.ae2lt.logic.VacuumCollector;
import com.moakiee.ae2lt.logic.VacuumArea;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.registry.ModItems;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.ClickType;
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
        if (++ticks>2400) { mc.stop(); return; }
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
                    click(mc,"自动补货");
                }
                case 7 -> {
                    shot(mc,"inventory");
                    click(mc,"经验");
                }
                case 8 -> {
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
                    click(mc,"物品");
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
                    p.inventoryMenu.broadcastChanges();
                    ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get().open(p, MenuLocators.forInventorySlot(0), false);
                });
                case 91 -> click(mc, "自动补货");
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
                    panel.mouseClicked(panel.x + 16, panel.y + 39, 0);
                    click(mc, "保存样品");
                }
                case 93 -> {
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    var state = net.minecraft.nbt.TagParser.parseTag(menu.supplyState);
                    if (!state.getString("name").equals("minecraft:arrow") || state.getInt("count") != 6)
                        throw new AssertionError("offline sample " + state);
                    shot(mc, "offlineItems");
                    click(mc, "经验");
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
                    click(mc, "合成");
                    click(mc, "保存规则");
                }
                case 99 -> {
                    var menu = (TianshuCraftingTermMenu) mc.player.containerMenu;
                    if (net.minecraft.nbt.TagParser.parseTag(menu.supplyState).getCompound("rule").getInt("flags") != 21)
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
                    var slot=menu.getVacuumSlot();
                    if (mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=2 || slot.hasItem())
                        throw new AssertionError("unexpected initial card count");
                    if (slot.x<0 || slot.y<0 || slot.mayPlace(new ItemStack(net.minecraft.world.item.Items.DIRT))
                            || slot.getMaxStackSize()!=1) throw new AssertionError("vacuum slot "+slot.x+" "+slot.y);
                    var induction=com.moakiee.ae2lt.logic.energy.AppFluxBridge.getInductionCard();
                    if (induction!=null) {
                        var source=menu.slots.stream().filter(s->menu.isPlayerSideSlot(s) && s.getItem().is(induction)).findFirst().orElseThrow();
                        var target=menu.getSlots(SlotSemantics.UPGRADE).stream().filter(s->s.mayPlace(source.getItem())).findFirst().orElseThrow();
                        mc.gameMode.handleInventoryMouseClick(menu.containerId,source.index,0,ClickType.PICKUP,mc.player);
                        mc.gameMode.handleInventoryMouseClick(menu.containerId,target.index,0,ClickType.PICKUP,mc.player);
                    }
                    quickMove(mc,menu,ModItems.VACUUM_CARD.get());
                }
                case 27 -> {
                    var menu=(OverloadedPatternProviderMenu)mc.player.containerMenu;
                    if (!menu.getVacuumSlot().getItem().is(ModItems.VACUUM_CARD.get())
                            || mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=1)
                        throw new AssertionError("vacuum shift-click "+menu.getVacuumSlot().getItem()+" "+menu.getItems());
                    var induction=com.moakiee.ae2lt.logic.energy.AppFluxBridge.getInductionCard();
                    if (induction!=null && menu.getSlots(SlotSemantics.UPGRADE).stream().noneMatch(
                            s->s.getItem().is(induction) && s.y!=menu.getVacuumSlot().y))
                        throw new AssertionError("induction card conflict");
                    shot(mc,induction!=null?"providerFlux":"provider");
                    quickMove(mc,menu,ModItems.VACUUM_CARD.get());
                    click(mc,"真空卡");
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
                case 32 -> click(mc,"真空卡");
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
                    mc.gameMode.handleInventoryMouseClick(menu.containerId,menu.getVacuumSlot().index,0,ClickType.QUICK_MOVE,mc.player);
                }
                case 35 -> {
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
                case 38 -> quickMove(mc,(OverloadedInterfaceMenu)mc.player.containerMenu,ModItems.VACUUM_CARD.get());
                case 39 -> {
                    var menu=(OverloadedInterfaceMenu)mc.player.containerMenu;
                    if ((menu.vacuumState&VacuumCollector.INSTALLED)==0)
                        throw new AssertionError("interface installation");
                    shot(mc,"interface");
                    quickMove(mc,menu,ModItems.VACUUM_CARD.get());
                    click(mc,"真空卡");
                }
                case 40 -> {
                    if (!(mc.screen instanceof VacuumPanel) || mc.player.getInventory().countItem(ModItems.VACUUM_CARD.get())!=1)
                        throw new AssertionError("interface overflow");
                    mc.screen.onClose();
                    var menu=(OverloadedInterfaceMenu)mc.player.containerMenu;
                    var slot=menu.getSlots(SlotSemantics.UPGRADE).stream().filter(s->s.getItem().is(ModItems.VACUUM_CARD.get())).findFirst().orElseThrow();
                    mc.gameMode.handleInventoryMouseClick(menu.containerId,slot.index,0,ClickType.QUICK_MOVE,mc.player);
                }
                case 41 -> {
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

    private static void quickMove(Minecraft mc,appeng.menu.AEBaseMenu menu,net.minecraft.world.item.Item item) {
        var slot=menu.slots.stream().filter(s->menu.isPlayerSideSlot(s) && s.getItem().is(item)).findFirst().orElseThrow();
        mc.gameMode.handleInventoryMouseClick(menu.containerId,slot.index,0,ClickType.QUICK_MOVE,mc.player);
    }

    // The supply probe runs without JEI. Keep JEI types out of the event subscriber's synthetic methods.
    private static final class JeiSample {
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
