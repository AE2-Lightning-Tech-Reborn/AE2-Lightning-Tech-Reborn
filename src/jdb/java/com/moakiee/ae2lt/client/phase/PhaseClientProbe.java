package com.moakiee.ae2lt.client.phase;

import java.nio.file.Files;
import java.util.Map;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.client.hub.DeviceHubKeyMappings;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.client.machine.OverloadDeviceWorkbenchScreen;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhaseProfile;
import com.moakiee.ae2lt.tiangong.PhaseStorage;
import com.moakiee.ae2lt.tiangong.TiangongItem;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class PhaseClientProbe {
    private static final String[] CONFIG = {"FORMS", "MINING", "ENCHANT", "GROUPS", "WHEEL", "SHARE", "PRESETS"};
    private static int ticks, stage, wait, page, sub;
    private static volatile BlockPos stationPos;
    private static volatile String failure;
    private static volatile boolean filled;
    private static int stationId;
    private static double pointerX, pointerY;

    private static boolean quickMove(Minecraft mc, OverloadDeviceWorkbenchScreen screen, net.minecraft.world.item.Item item) {
        var menu = screen.getMenu();
        for (var slot : menu.slots) {
            if (!slot.isActive() || !slot.getItem().is(item)) continue;
            if (menu.gridVisible() && slot.index >= 3 && slot.index < OverloadDeviceWorkbenchMenu.ARMOR_START) menu.transfer(slot.index, 0, true);
            else mc.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, mc.player);
            return true;
        }
        return false;
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static boolean click(OverloadDeviceWorkbenchScreen screen, int horizontal, int vertical, int button) {
        double mouseX = screen.getGuiLeft() + horizontal;
        double mouseY = screen.getGuiTop() + vertical;
        return screen.mouseClicked(mouseX, mouseY, button) && screen.mouseReleased(mouseX, mouseY, button);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) throws Exception {
        if (!Boolean.getBoolean("ae2lt.phaseProbe") || stage < 0) return;
        var mc = Minecraft.getInstance();
        if (failure != null) {
            finish(mc, failure);
            return;
        }
        if (++ticks > 3600) {
            finish(mc, "Timeout " + stage + ":" + sub + " " + mc.screen);
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null || wait-- > 0) return;
        var server = mc.getSingleplayerServer();
        var screen = mc.screen instanceof PhaseScreen open ? open : null;
        var uuid = mc.player.getUUID();
        switch (stage) {
            case 0 -> {
                if (mc.screen != null) return;
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var pos = player.blockPosition().east(2);
                    if (player.level().getBlockEntity(pos) instanceof OverloadDeviceWorkbenchBlockEntity previous)
                        previous.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
                    player.serverLevel().removeBlock(pos, false);
                    if (player.level().getBlockEntity(pos.south()) instanceof OverloadDeviceWorkbenchBlockEntity plain)
                        plain.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
                    player.serverLevel().removeBlock(pos.south(), false);
                    player.getInventory().clearContent();
                    player.getInventory().selected = 0;
                    player.serverLevel().setBlockAndUpdate(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
                    var gun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
                    com.moakiee.ae2lt.item.railgun.RailgunStructuralCore.setCore(gun, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
                    player.setItemInHand(InteractionHand.OFF_HAND, gun);
                    var book = Items.ENCHANTED_BOOK.getDefaultInstance();
                    var spells = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(
                            net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                    spells.set(player.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                            .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 3);
                    book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, spells.toImmutable());
                    player.getInventory().setItem(11, book);
                    player.getInventory().setItem(12, ModItems.TIANGONG.toStack());
                    player.getInventory().setItem(13, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
                    if (ModItems.MODULE_MYTHIC_ENHANCEMENT != null) player.getInventory().setItem(14, ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack());
                    var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(pos);
                    station.getDeviceInventory().setItemDirect(0, ModItems.MODULE_ENCHANTMENT.toStack());
                    stationPos = pos;
                });
                next(25);
            }
            case 1 -> {
                if (sub == 0) {
                    if (stationPos == null || !mc.level.getBlockState(stationPos).is(ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get())) return;
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayer(uuid);
                        var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(stationPos);
                        station.openMenu(player, appeng.menu.locator.MenuLocators.forBlockEntity(station));
                    });
                    sub = 1;
                    wait = 12;
                    return;
                }
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                var menu = assembly.getMenu();
                if (menu.isPhaseWorkbench() || !menu.standalone() || !menu.gridVisible()) {
                    shot(mc, "ordinary_failed");
                    finish(mc, "Ordinary workbench management failed: phase=" + menu.isPhaseWorkbench()
                            + ", item=" + menu.getSlot(0).getItem() + ", step=" + sub);
                    return;
                }
                if (sub == 1) {
                    shot(mc, "ordinary_standalone");
                    if (!quickMove(mc, assembly, Items.ENCHANTED_BOOK)) finish(mc, "No original book in player inventory");
                } else if (sub == 2) {
                    if (ModuleInventory.contents(menu.managedModule()).size() != 1) {
                        finish(mc, "Ordinary workbench did not store the book");
                        return;
                    }
                    shot(mc, "ordinary_stored");
                    menu.transfer(OverloadDeviceWorkbenchMenu.GRID_START, 0, true);
                } else {
                    if (!ModuleInventory.contents(menu.managedModule()).isEmpty() || !quickMove(mc, assembly, ModItems.MODULE_ENCHANTMENT.get())) {
                        finish(mc, "Ordinary workbench did not return the book and module");
                        return;
                    }
                    sub = 0;
                    next(15);
                    return;
                }
                sub++;
                wait = 16;
            }
            case 2 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                if (assembly.getMenu().standalone()) {
                    finish(mc, "Removing the independent module did not end management");
                    return;
                }
                if (sub == 9 && ModItems.MODULE_MYTHIC_ENHANCEMENT == null) sub = 17;
                if (sub < 18) {
                    var menu = assembly.getMenu();
                    boolean success = switch (sub) {
                        case 0 -> {
                            shot(mc, "ordinary");
                            yield quickMove(mc, assembly, ModItems.TIANGONG.get());
                        }
                        case 1 -> {
                            shot(mc, "ordinary_missing_core");
                            yield !menu.hasCoreInstalled() && menu.getSlot(1).isActive()
                                    && quickMove(mc, assembly, ModItems.ULTIMATE_OVERLOAD_CORE.get());
                        }
                        case 2 -> menu.hasCoreInstalled() && quickMove(mc, assembly, ModItems.MODULE_ENCHANTMENT.get());
                        case 3 -> menu.getInstalledModuleList().size() == 1 && click(assembly, 115, 65, 0);
                        case 4 -> {
                            shot(mc, "ordinary_selected");
                            yield click(assembly, 220, 44, 0);
                        }
                        case 5 -> menu.gridVisible() && menu.mythicAvailable == 0 && !menu.managedModule().isEmpty()
                                && quickMove(mc, assembly, Items.ENCHANTED_BOOK);
                        case 6 -> {
                            shot(mc, "ordinary_managed");
                            yield ModuleInventory.contents(menu.managedModule()).size() == 1
                                    && quickMove(mc, assembly, Items.ENCHANTED_BOOK);
                        }
                        case 7 -> ModuleInventory.contents(menu.managedModule()).isEmpty()
                                && click(assembly, 34, 48, 0);
                        case 8 -> menu.managedModule().isEmpty() && click(assembly, 225, 65, 0);
                        case 9 -> menu.getInstalledModuleList().isEmpty() && quickMove(mc, assembly, ModItems.MODULE_MYTHIC_ENHANCEMENT.get());
                        case 10 -> menu.getInstalledModuleList().size() == 1 && click(assembly, 115, 65, 0);
                        case 11 -> {
                            shot(mc, "mythic_selected");
                            yield click(assembly, 220, 44, 0);
                        }
                        case 12 -> {
                            shot(mc, "mythic_manage");
                            yield menu.forging == 1 && !menu.gridVisible() && click(assembly, 108, 44, 0);
                        }
                        case 13 -> {
                            shot(mc, "mythic_inventory");
                            yield menu.gridVisible() && menu.mythicAvailable == 1 && click(assembly, 240, 44, 0);
                        }
                        case 14 -> menu.page == 1 && click(assembly, 155, 44, 0);
                        case 15 -> menu.forging == 1 && click(assembly, 34, 44, 0);
                        case 16 -> menu.assemblyRoot() && click(assembly, 225, 65, 0);
                        default -> menu.getInstalledModuleList().isEmpty() && quickMove(mc, assembly, ModItems.TIANGONG.get());
                    };
                    if (!success) {
                        finish(mc, "Ordinary installed module step failed: " + sub);
                        return;
                    }
                    wait = sub == 2 || sub == 9 ? 32 : 12;
                    sub++;
                    return;
                }
                sub = 0;
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    player.closeContainer();
                    var inventory = player.getInventory();
                    if (inventory.countItem(ModItems.TIANGONG.get()) != 1 || inventory.countItem(Items.ENCHANTED_BOOK) != 1
                            || inventory.countItem(ModItems.MODULE_ENCHANTMENT.get()) != 1) {
                        failure = "Independent module round-trip lost or duplicated an original";
                        return;
                    }
                    player.serverLevel().setBlockAndUpdate(stationPos, ModBlocks.PHASE_DEVICE_WORKBENCH.get().defaultBlockState());
                    var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(stationPos);
                    int toolSlot = inventory.findSlotMatchingItem(ModItems.TIANGONG.toStack());
                    if (toolSlot < 0) {
                        for (int index = 0; index < inventory.items.size(); index++) {
                            if (inventory.getItem(index).is(ModItems.TIANGONG)) toolSlot = index;
                        }
                    }
                    if (toolSlot < 0) {
                        failure = "Independent tool did not return to inventory";
                        return;
                    }
                    station.getDeviceInventory().setItemDirect(0, inventory.removeItem(toolSlot, 1));
                    inventory.setItem(24, ModItems.MODULE_PHASE.toStack());
                    inventory.setItem(25, ModItems.MODULE_MACE_FORM.toStack());
                    player.inventoryMenu.broadcastChanges();
                });
                next(22);
            }
            case 3 -> {
                boolean success;
                if (sub == 0 && mc.screen == null) {
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayer(uuid);
                        var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(stationPos);
                        station.openMenu(player, appeng.menu.locator.MenuLocators.forBlockEntity(station));
                    });
                    wait = 18;
                    return;
                }
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly) || !assembly.getMenu().isPhaseWorkbench()) return;
                var menu = assembly.getMenu();
                if (sub == 0) {
                    stationId = menu.containerId;
                    shot(mc, "station_before_install");
                }
                int grid = OverloadDeviceWorkbenchMenu.GRID_START;
                var rows = menu.getInstalledModuleList();
                success = menu.containerId == stationId && switch (sub) {
                    case 0, 2 -> rows.isEmpty() && quickMove(mc, assembly, ModItems.MODULE_PHASE.get());
                    case 1 -> rows.size() == 1 && rows.getFirst().is(ModItems.MODULE_PHASE) && click(assembly, 225, 65, 0);
                    case 3 -> rows.size() == 1 && menu.linkedHere == 1 && click(assembly, 86, 25, 0);
                    case 4, 5 -> menu.tab == 1 && click(assembly, 240, 46, 0);
                    case 6 -> menu.page == 2 && menu.used == 0 && quickMove(mc, assembly, ModItems.MODULE_ENCHANTMENT.get());
                    case 7 -> menu.getSlot(grid).getItem().is(ModItems.MODULE_ENCHANTMENT) && quickMove(mc, assembly, ModItems.MODULE_MACE_FORM.get());
                    case 8 -> menu.used == 2 && click(assembly, 95, 69, 0);
                    case 9 -> menu.getCarried().is(ModItems.MODULE_ENCHANTMENT) && click(assembly, 239, 123, 0);
                    case 10 -> {
                        shot(mc, "station_stored");
                        pointerX = mc.mouseHandler.xpos();
                        pointerY = mc.mouseHandler.ypos();
                        yield menu.getSlot(grid + 35).getItem().is(ModItems.MODULE_ENCHANTMENT) && click(assembly, 239, 123, 1);
                    }
                    case 11 -> {
                        shot(mc, "station_module");
                        yield menu.parent == 107 && menu.page == 0 && menu.getCarried().isEmpty()
                                && Math.abs(mc.mouseHandler.xpos() - pointerX) <= mc.getWindow().getGuiScale()
                                && Math.abs(mc.mouseHandler.ypos() - pointerY) <= mc.getWindow().getGuiScale()
                                && quickMove(mc, assembly, Items.ENCHANTED_BOOK);
                    }
                    case 12 -> menu.used == 1 && menu.getSlot(grid).getItem().is(Items.ENCHANTED_BOOK) && click(assembly, 95, 69, 0);
                    case 13 -> menu.used == 0 && menu.getCarried().is(Items.ENCHANTED_BOOK) && click(assembly, 240, 46, 0);
                    case 14 -> menu.page == 1 && click(assembly, 131, 69, 0);
                    case 15 -> menu.getSlot(grid + 2).getItem().is(Items.ENCHANTED_BOOK) && quickMove(mc, assembly, Items.ENCHANTED_BOOK);
                    case 16 -> menu.used == 0 && quickMove(mc, assembly, Items.ENCHANTED_BOOK);
                    case 17 -> menu.used == 1 && click(assembly, 34, 48, 0);
                    case 18 -> menu.parent < 0 && menu.page == 2 && menu.used == 2
                            && ModuleInventory.contents(menu.getSlot(grid + 35).getItem()).size() == 1;
                    default -> false;
                };
                if (!success) {
                    shot(mc, "station_failure");
                    finish(mc, "Station slot step failed: " + sub + " " + mc.screen + " "
                            + mc.player.containerMenu.slots.stream().filter(slot -> slot.hasItem())
                                    .map(slot -> slot.index + ":" + slot.getItem()).toList() + " carried "
                            + mc.player.containerMenu.getCarried());
                    return;
                }
                wait = sub == 0 || sub == 2 ? 32 : 13;
                if (++sub > 18) next(18);
            }
            case 4 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                sub = 0;
                if (!click(assembly, 145, 25, 0)) finish(mc, "No order page");
                else next(12);
            }
            case 5 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                if (sub == 0) {
                    shot(mc, "station_orders");
                    if (assembly.getMenu().stationView.rows().stream().noneMatch(row -> row.counts() != null)) {
                        finish(mc, "Newly bound gear did not initialize the order scope");
                        return;
                    }
                    if (!click(assembly, 167, 112, 0)) {
                        finish(mc, "Cannot expand ready orders");
                        return;
                    }
                    sub = 1;
                    wait = 6;
                } else if (sub == 1) {
                    shot(mc, "station_orders_ready");
                    if (!click(assembly, 209, 130, 0)) {
                        finish(mc, "Cannot toggle only-selected filter");
                        return;
                    }
                    sub = 2;
                    wait = 6;
                } else {
                    shot(mc, "station_orders_filter");
                    if (assembly.getMenu().tab != 2 || !click(assembly, 30, 25, 0)) finish(mc, "Cannot return to assembly");
                    else {
                        sub = 0;
                        next(12);
                    }
                }
            }
            case 6 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                if (!assembly.getMenu().assemblyRoot() || assembly.getMenu().containerId != stationId) finish(mc, "Station container replaced");
                else next(10);
            }
            case 7 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                shot(mc, "station_projected");
                assembly.onClose();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(stationPos);
                    var tool = station.getInstalledDevice();
                    if (!tool.is(ModItems.TIANGONG) || !tool.has(ModDataComponents.PHASE_OWNER)
                            || player.getOffhandItem().has(ModDataComponents.PHASE_OWNER)
                            || player.getInventory().countItem(ModItems.MODULE_PHASE.get()) != 0
                            || player.getInventory().countItem(Items.ENCHANTED_BOOK) != 0
                            || !player.getMainHandItem().isEmpty()) {
                        failure = "Binding or storing affected the wrong item: tool=" + tool + " main="
                                + player.getMainHandItem() + " phase=" + player.getInventory().countItem(ModItems.MODULE_PHASE.get())
                                + " books=" + player.getInventory().countItem(Items.ENCHANTED_BOOK);
                        return;
                    }
                    station.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
                    player.setItemInHand(InteractionHand.MAIN_HAND, tool);
                    var gunBooks = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(
                            net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                    gunBooks.set(player.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                            .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING), 1);
                    player.getOffhandItem().set(ModDataComponents.LOCAL_ENCHANTMENTS, gunBooks.toImmutable());
                });
                next(15);
            }
            case 8 -> {
                if (mc.screen != null || !mc.player.getMainHandItem().is(ModItems.TIANGONG)) return;
                AE2LTClientConfig.rememberEquipmentPage(Gear.TOOL, Page.FORMS);
                AE2LTClientConfig.rememberEquipmentPage(Gear.GUN, Page.ENCHANT);
                KeyMapping.click(DeviceHubKeyMappings.OPEN_CONFIG.getKey());
                sub = 0;
                next(16);
            }
            case 9 -> {
                if (screen == null) {
                    if (mc.screen != null) finish(mc, "Equipment hotkey opened " + mc.screen.getClass().getSimpleName());
                    return;
                }
                if (page == 0 && sub < 3) {
                    if (sub == 0 && (!screen.hit("forms:form") || !screen.hit("gear:1"))
                            || sub == 1 && (!screen.hit("filter:all") || !screen.hit("sort:default") || !screen.hit("gear:0"))
                            || sub == 2 && (!screen.hit("filter:on") || !screen.hit("sort:name") || !screen.hit("tab:FORMS"))) {
                        finish(mc, "Equipment switch did not fall back to or keep the enchantment page: " + sub);
                        return;
                    }
                    sub++;
                    wait = 12;
                    return;
                }
                if (page == 0) sub = 0;
                if (page == 0 && !screen.hit("forms:form")) {
                    finish(mc, "Tiangong did not open its forms page");
                    return;
                }
                if (page == 2) {
                    var tool = TiangongItem.settings(mc.player.getMainHandItem());
                    if (sub == 0) {
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        for (char digit : "999".toCharArray()) screen.charTyped(digit, 0);
                        screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                    } else if (sub == 1) {
                        if (tool.a() != 1) {
                            finish(mc, "Hardness input was not clamped on enter");
                            return;
                        }
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        for (char digit : "0.125".toCharArray()) screen.charTyped(digit, 0);
                        screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                    } else if (sub == 2) {
                        if (tool.a() != .125) {
                            finish(mc, "Mining coefficient lost thousandths on round trip: " + tool.a());
                            return;
                        }
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        for (char digit : "9000".toCharArray()) screen.charTyped(digit, 0);
                        screen.mouseClicked(1, 1, 0);
                    } else if (sub == 3) {
                        if (tool.a() != .125 || tool.b() != 200) {
                            finish(mc, "Fixed time input was not clamped on focus loss");
                            return;
                        }
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        for (char digit : "0.01".toCharArray()) screen.charTyped(digit, 0);
                        screen.mouseClicked(1, 1, 0);
                    } else if (tool.a() != 0.1 || tool.b() != 200) {
                        finish(mc, "Stored but inactive Efficiency changed the mining lower bound");
                        return;
                    }
                    if (sub < 4) {
                        sub++;
                        wait = 12;
                        return;
                    }
                    sub = 3;
                }
                if (page == 3 && sub == 3) {
                    if (!screen.hit("check:")) {
                        finish(mc, "No selectable enchantment");
                        return;
                    }
                    sub++;
                    wait = 12;
                    return;
                }
                if (page == 3 && !TiangongItem.settings(mc.player.getMainHandItem()).enabled().contains("minecraft:efficiency")) {
                    finish(mc, "Stored effect did not activate on the bound tool");
                    return;
                }
                if (page > 0) shot(mc, "config_" + CONFIG[page - 1].toLowerCase(java.util.Locale.ROOT));
                if (page < CONFIG.length) {
                    if (!screen.hit("tab:" + CONFIG[page])) {
                        finish(mc, "Missing equipment settings page: " + CONFIG[page]);
                        return;
                    }
                    page++;
                    wait = 8;
                    return;
                }
                if (!screen.hit("newPreset")) finish(mc, "No save button");
                else next(6);
            }
            case 10 -> {
                if (screen == null) return;
                if (sub == 4) {
                    for (char letter : "QA".toCharArray()) screen.charTyped(letter, 0);
                    if (!screen.hit("scope:1")) {
                        finish(mc, "Ordinary and bound gear were not both available in save scope");
                        return;
                    }
                    sub++;
                    wait = 5;
                    return;
                }
                shot(mc, "config_ask");
                screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                next(16);
            }
            case 11 -> {
                if (screen == null) return;
                if (sub == 5) {
                    shot(mc, "config_saved");
                    if (!screen.hit("row:QA") || !screen.hit("row:QA")) {
                        finish(mc, "Double-click on the saved phase failed");
                        return;
                    }
                    sub++;
                    wait = 14;
                    return;
                }
                if (!mc.player.getMainHandItem().has(ModDataComponents.PHASE_SUMMARY)
                        || !mc.player.getMainHandItem().get(ModDataComponents.PHASE_SUMMARY).copyTag().getString("preset").equals("QA")) {
                    finish(mc, "Double-click did not apply the saved phase");
                    return;
                }
                if (!screen.hit("menu:QA")) finish(mc, "Phase was not saved");
                else next(6);
            }
            case 12 -> {
                if (screen == null) return;
                shot(mc, "config_menu");
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                next(6);
            }
            case 13 -> {
                if (screen == null) return;
                if (sub == 6) {
                    if (!screen.hit("b:pin:QA")) {
                        finish(mc, "Missing preset shortcut button");
                        return;
                    }
                } else if (sub == 7) {
                    screen.keyPressed(PhaseKeys.WHEEL.getKey().getValue(), 0, 0);
                } else if (sub == 8) {
                    if (screen.hit("confirm")) {
                        finish(mc, "Conflicting wheel key was accepted");
                        return;
                    }
                    if (!screen.hit("shortcut:1")) {
                        finish(mc, "Missing second shortcut slot");
                        return;
                    }
                    screen.keyPressed(GLFW.GLFW_KEY_F19, 0, 0);
                } else if (sub == 9) {
                    shot(mc, "config_shortcut");
                    if (!screen.hit("confirm")) {
                        finish(mc, "Could not bind the preset");
                        return;
                    }
                } else if (!PhaseKeys.shortcut(1).matches(GLFW.GLFW_KEY_F19, 0)) {
                    finish(mc, "Shortcut key not saved");
                    return;
                }
                if (sub++ < 10) {
                    wait = 12;
                    return;
                }
                if (screen.hit("back")) finish(mc, "Player configuration still redirects to the old hub");
                else next(10);
            }
            case 14 -> {
                if (screen == null) return;
                shot(mc, "player_settings");
                next(12);
            }
            case 15 -> {
                if (screen == null) return;
                screen.onClose();
                next(12);
            }
            case 16 -> {
                PhaseKeys.WHEEL.setDown(true);
                next(25);
            }
            case 17 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                shot(mc, "wheel");
                double radius = wheel.width / 2.0 - 2;
                double angle = Math.PI / (2 * (Form.values().length - 1));
                wheel.mouseMoved(wheel.width / 2 + radius * Math.cos(angle),
                        wheel.height / 2 - radius * Math.sin(angle));
                next(12);
            }
            case 18 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                shot(mc, "wheel_pick_selected");
                wheel.keyReleased(PhaseKeys.WHEEL.getKey().getValue(), 0, 0);
                PhaseKeys.WHEEL.setDown(false);
                next(12);
            }
            case 19 -> {
                if (Form.of(mc.player.getMainHandItem()) != Form.PICK || mc.screen != null) {
                    finish(mc, "Upper wheel did not select PICK or stayed open");
                    return;
                }
                PhaseKeys.WHEEL.setDown(true);
                next(25);
            }
            case 20 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                wheel.mouseMoved(wheel.width / 2, wheel.height - 2);
                next(12);
            }
            case 21 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                shot(mc, "wheel_phase_selected");
                wheel.keyReleased(PhaseKeys.WHEEL.getKey().getValue(), 0, 0);
                PhaseKeys.WHEEL.setDown(false);
                next(12);
            }
            case 22 -> {
                if (Form.of(mc.player.getMainHandItem()) != Form.AUTO || mc.screen != null) {
                    finish(mc, "Named phase did not restore AUTO or the wheel stayed open");
                    return;
                }
                PhaseKeys.WHEEL.setDown(true);
                next(20);
            }
            case 23 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                wheel.mouseMoved(wheel.width / 2, wheel.height / 2 + 20);
                wheel.keyReleased(PhaseKeys.WHEEL.getKey().getValue(), 0, 0);
                PhaseKeys.WHEEL.setDown(false);
                next(14);
            }
            case 24 -> {
                if (Form.of(mc.player.getMainHandItem()) != Form.PICK) {
                    finish(mc, "Center did not restore the independent custom state");
                    return;
                }
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var owner = player.getMainHandItem().get(ModDataComponents.PHASE_OWNER);
                    var store = PhaseStorage.get(player);
                    var profile = store.access(player, owner).profile(player);
                    if (!profile.wheel.get(1).equals("p:QA")) {
                        failure = "Preset shortcut was not saved in the selected position";
                        return;
                    }
                    for (int index = 2; index <= PhaseProfile.LIMIT; index++) {
                        var tool = profile.get(Gear.TOOL).tool();
                        var target = profile.get(Gear.TOOL).tool(tool.withForm(index == 9 ? Form.SWORD : Form.AXE));
                        if (!profile.save(new PhaseProfile.Preset("P" + index, Gear.TOOL, Map.of(Gear.TOOL, target)), -1, false)) {
                            failure = "Could not prepare page " + index;
                            return;
                        }
                    }
                    store.setDirty();
                    filled = true;
                });
                next(8);
            }
            case 25 -> {
                if (!filled) return;
                PhaseKeys.WHEEL.setDown(true);
                next(20);
            }
            case 26 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                shot(mc, "wheel_full");
                double angle = Math.PI / 16;
                wheel.mouseScrolled(wheel.width / 2 + wheel.ringMiddle() * Math.cos(angle),
                        wheel.height / 2 + wheel.ringMiddle() * Math.sin(angle), 0, -1);
                next(10);
            }
            case 27 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                shot(mc, "wheel_page2");
                wheel.keyReleased(PhaseKeys.WHEEL.getKey().getValue(), 0, 0);
                PhaseKeys.WHEEL.setDown(false);
                next(14);
            }
            case 28 -> {
                if (Form.of(mc.player.getMainHandItem()) != Form.SWORD) {
                    finish(mc, "Lower wheel did not select P9");
                    return;
                }
                KeyMapping.click(DeviceHubKeyMappings.OPEN_CONFIG.getKey());
                next(14);
            }
            case 29 -> {
                if (screen == null) return;
                if (!screen.hit("row:P9")) finish(mc, "Reopening did not restore the presets page");
                else next(8);
            }
            case 30 -> {
                if (screen == null) return;
                shot(mc, "config_full");
                if (screen.hit("newPreset")) finish(mc, "Full preset list still allowed creation");
                else {
                    screen.onClose();
                    sub = 0;
                    next(8);
                }
            }
            case 31 -> {
                PhaseKeys.WHEEL.setDown(true);
                next(1);
            }
            case 32 -> {
                PhaseKeys.WHEEL.setDown(false);
                next(12);
            }
            case 33 -> {
                if (Form.of(mc.player.getMainHandItem()) != Form.AUTO || mc.screen != null) {
                    finish(mc, "Short press did not reset to AUTO");
                    return;
                }
                if (sub++ == 0) {
                    KeyMapping.click(PhaseKeys.shortcut(1).getKey());
                    wait = 12;
                    return;
                }
                var summary = mc.player.getMainHandItem().get(ModDataComponents.PHASE_SUMMARY);
                if (summary == null || !summary.copyTag().getString("preset").equals("QA")) {
                    finish(mc, "Bound key did not activate the preset");
                    return;
                }
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(stationPos);
                    station.openMenu(player, appeng.menu.locator.MenuLocators.forBlockEntity(station));
                });
                next(12);
            }
            case 34 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                sub = 0;
                if (!click(assembly, 86, 25, 0)) finish(mc, "Cannot reopen phase storage");
                else next(16);
            }
            case 35 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen storage)) return;
                if (sub++ < 2) {
                    click(storage, 240, 46, 0);
                    wait = 12;
                } else if (!quickMove(mc, storage, ModItems.MODULE_ENCHANTMENT.get())) finish(mc, "Missing original");
                else next(16);
            }
            case 36 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen storage)) return;
                shot(mc, "station_affected");
                if (storage.getMenu().confirming() || storage.getMenu().used != 1
                        || !quickMove(mc, storage, ModItems.MODULE_ENCHANTMENT.get())) {
                    finish(mc, "Affected original not directly retrievable");
                    return;
                }
                next(12);
            }
            case 37 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen storage)) return;
                if (storage.getMenu().used != 2 || storage.getMenu().confirming()) {
                    finish(mc, "Direct deposit failed");
                    return;
                }
                storage.onClose();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var pos = stationPos.south();
                    player.serverLevel().setBlockAndUpdate(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
                    var plain = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(pos);
                    plain.getDeviceInventory().setItemDirect(0, player.getInventory().removeItem(player.getInventory().selected, 1));
                    player.inventoryMenu.broadcastChanges();
                });
                next(14);
            }
            case 38 -> {
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(stationPos.south());
                    station.openMenu(player, appeng.menu.locator.MenuLocators.forBlockEntity(station));
                });
                next(16);
            }
            case 39 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                shot(mc, "ordinary_phase_module");
                var menu = assembly.getMenu();
                if (menu.isPhaseWorkbench() || menu.getInstalledModuleList().size() != 1
                        || !menu.getInstalledModuleList().getFirst().is(ModItems.MODULE_PHASE)
                        || !click(assembly, 225, 65, 0))
                    finish(mc, "Ordinary phase removal button missing");
                else next(14);
            }
            case 40 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                shot(mc, "ordinary_phase_removed");
                var menu = assembly.getMenu();
                if (!(menu.getInstalledModuleList().isEmpty() && !menu.getSlot(0).getItem().has(ModDataComponents.PHASE_OWNER)
                        && menu.hasCoreInstalled() && menu.getSlot(1).getItem().is(ModItems.ULTIMATE_OVERLOAD_CORE)
                        && mc.player.getInventory().countItem(ModItems.MODULE_PHASE.get()) == 1
                        && mc.player.getInventory().countItem(ModItems.MODULE_ENCHANTMENT.get()) == 0)) {
                    finish(mc, "Ordinary workbench removal did not return exactly the phase module");
                    return;
                }
                assembly.onClose();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    var legs = Gear.LEGS.item().getDefaultInstance();
                    com.moakiee.ae2lt.celestweave.state.ArmorPersistentData.setStructuralCore(legs, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
                    if (!com.moakiee.ae2lt.celestweave.CelestweaveArmorState.installOneModule(legs, player.registryAccess(),
                            ModItems.CELESTWEAVE_SUBMODULE_PHASE_FLIGHT.toStack())) failure = "Cannot install phase flight";
                    player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, legs);
                });
                next(15);
            }
            case 41 -> {
                AE2LTClientConfig.rememberEquipmentPage(Gear.LEGS, Page.MODULES);
                KeyMapping.click(DeviceHubKeyMappings.OPEN_CONFIG.getKey());
                next(15);
            }
            case 42 -> {
                if (screen == null) return;
                if (screen.hit("check:LEGS:@flight/flight_inertia") || !screen.hit("module:LEGS:@flight"))
                    finish(mc, "Flight group must start folded");
                else next(6);
            }
            case 43 -> {
                if (screen == null) return;
                shot(mc, "armor_expanded");
                if (!screen.hit("module:LEGS:@flight")) finish(mc, "Missing flight group");
                else next(6);
            }
            case 44 -> {
                if (screen == null) return;
                shot(mc, "armor_folded");
                if (screen.hit("check:LEGS:@flight/flight_inertia") || !screen.hit("tab:PRESETS"))
                    finish(mc, "Folded group still exposes a clickable child");
                else next(6);
            }
            case 45 -> {
                if (screen == null) return;
                if (!screen.hit("newPreset")) finish(mc, "Cannot create an armor preset");
                else next(6);
            }
            default -> {
                if (screen == null) return;
                shot(mc, "armor_save_scope");
                finish(mc, screen.hit("switchForm") || screen.hit("keepForm") ? "Armor-only save exposes form options" : "PASS");
            }
        }
    }

    private static void next(int delay) {
        stage++;
        wait = delay;
    }

    private static void finish(Minecraft mc, String result) throws Exception {
        Files.writeString(mc.gameDirectory.toPath().resolve("phase-result.txt"), result);
        System.out.println("PHASE_QA " + result);
        stage = -1;
        mc.stop();
    }
}
