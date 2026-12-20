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
import com.moakiee.ae2lt.client.hub.DeviceHubScreen;
import com.moakiee.ae2lt.client.machine.OverloadDeviceWorkbenchScreen;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhaseProfile;
import com.moakiee.ae2lt.tiangong.PhaseStorage;
import com.moakiee.ae2lt.tiangong.PhaseSession;
import com.moakiee.ae2lt.tiangong.TiangongItem;

/**
 * Walks the workstation's phase screen, the assembly screen, the equipment's phase settings and the
 * device hub through their buttons, dialogs and pages, then the wheel.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class PhaseClientProbe {
    private static final String[] CONFIG = {"FORMS", "MINING", "ENCHANT", "GROUPS", "WHEEL", "SHARE", "PRESETS"};
    private static int ticks, stage, wait, page, sub;
    private static volatile BlockPos stationPos;
    private static volatile String failure;
    private static volatile boolean filled;

    private static boolean quickMove(Minecraft mc, OverloadDeviceWorkbenchScreen screen, net.minecraft.world.item.Item item) {
        var menu = screen.getMenu();
        for (var slot : menu.slots) {
            if (slot.getItem().is(item)) {
                mc.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, mc.player);
                return true;
            }
        }
        return false;
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    /** Clicks the middle of an area with the mouse, so the screen's own event routing is what gets tested. */
    private static boolean click(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.renderer.Rect2i area) {
        return area != null && screen.mouseClicked(area.getX() + area.getWidth() / 2.0,
                area.getY() + area.getHeight() / 2.0, 0);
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
                    player.serverLevel().removeBlock(pos, false);
                    player.getInventory().clearContent();
                    player.getInventory().selected = 0;
                    player.serverLevel().setBlockAndUpdate(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
                    player.setItemInHand(InteractionHand.OFF_HAND, ModItems.ELECTROMAGNETIC_RAILGUN.toStack());
                    var book = Items.ENCHANTED_BOOK.getDefaultInstance();
                    var spells = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(
                            net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                    spells.set(player.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                            .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 3);
                    book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, spells.toImmutable());
                    player.getInventory().setItem(11, book);
                    player.getInventory().setItem(12, ModItems.TIANGONG.toStack());
                    var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(pos);
                    station.getDeviceInventory().setItemDirect(0, ModItems.ENCHANTMENT_MODULE.toStack());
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
                if (assembly.phaseButtonArea() != null || !menu.standalone()) {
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
                    menu.requestWithdraw(0);
                } else {
                    if (!ModuleInventory.contents(menu.managedModule()).isEmpty() || !quickMove(mc, assembly, ModItems.ENCHANTMENT_MODULE.get())) {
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
                if (sub < 9) {
                    var menu = assembly.getMenu();
                    int left = assembly.getGuiLeft();
                    int top = assembly.getGuiTop();
                    boolean success = switch (sub) {
                        case 0 -> {
                            shot(mc, "ordinary");
                            yield quickMove(mc, assembly, ModItems.TIANGONG.get());
                        }
                        case 1 -> quickMove(mc, assembly, ModItems.ENCHANTMENT_MODULE.get());
                        case 2 -> menu.getInstalledModuleList().size() == 1 && assembly.mouseClicked(left + 90, top + 68, 0);
                        case 3 -> {
                            shot(mc, "ordinary_selected");
                            yield assembly.mouseClicked(left + 22, top + 106, 0);
                        }
                        case 4 -> !menu.managedModule().isEmpty() && quickMove(mc, assembly, Items.ENCHANTED_BOOK);
                        case 5 -> {
                            shot(mc, "ordinary_managed");
                            yield ModuleInventory.contents(menu.managedModule()).size() == 1
                                    && assembly.mouseClicked(left + 153, top + 68, 0);
                        }
                        case 6 -> ModuleInventory.contents(menu.managedModule()).isEmpty()
                                && assembly.mouseClicked(left + 22, top + 106, 0);
                        case 7 -> menu.managedModule().isEmpty() && assembly.mouseClicked(left + 153, top + 68, 0);
                        default -> menu.getInstalledModuleList().isEmpty() && quickMove(mc, assembly, ModItems.TIANGONG.get());
                    };
                    if (!success) {
                        finish(mc, "Ordinary installed module step failed: " + sub);
                        return;
                    }
                    wait = sub == 1 ? 32 : 12;
                    sub++;
                    return;
                }
                sub = 0;
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    player.closeContainer();
                    var inventory = player.getInventory();
                    if (inventory.countItem(Items.ENCHANTED_BOOK) != 1 || inventory.countItem(ModItems.ENCHANTMENT_MODULE.get()) != 1) {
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
                    inventory.setItem(24, ModItems.PHASE_MODULE.toStack());
                    inventory.setItem(25, ModItems.MACE_FORM_MODULE.toStack());
                    PhaseSession.open(player, station, false);
                });
                next(22);
            }
            case 3 -> {
                if (screen == null || !screen.station()) return;
                var actions = new String[]{"b:attach:", "confirm", "tab:STORAGE", "b:deposit:", "b:deposit:", "b:manage:", "b:store:"};
                var shots = new String[]{"equipment", "confirm", "bound", "storage", "deposit", "stored", "module"};
                if (sub < actions.length) {
                    shot(mc, "station_" + shots[sub]);
                    if (!screen.hit(actions[sub])) {
                        finish(mc, "Workstation action not found: " + actions[sub]);
                        return;
                    }
                    sub++;
                    wait = 14;
                    return;
                }
                shot(mc, "station_book");
                if (screen.hit("b:store:") || !screen.hit("b:back:")) {
                    finish(mc, "Book still in inventory or no way back to bank");
                    return;
                }
                next(12);
            }
            case 4 -> {
                if (screen == null) return;
                if (!screen.hit("tab:ORDERS")) finish(mc, "No order page");
                else next(8);
            }
            case 5 -> {
                if (screen == null) return;
                shot(mc, "station_orders");
                if (!screen.hit("back")) finish(mc, "No way back to assembly");
                else next(20);
            }
            case 6 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                shot(mc, "assembly");
                if (!click(assembly, assembly.phaseButtonArea())) finish(mc, "No phase button on the assembly screen");
                else next(20);
            }
            case 7 -> {
                if (screen == null || !screen.station()) return;
                shot(mc, "station_projected");
                screen.onClose();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var station = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(stationPos);
                    var tool = station.getInstalledDevice();
                    if (!tool.is(ModItems.TIANGONG) || !tool.has(ModDataComponents.PHASE_OWNER)
                            || player.getOffhandItem().has(ModDataComponents.PHASE_OWNER)
                            || player.getInventory().countItem(ModItems.PHASE_MODULE.get()) != 0
                            || player.getInventory().countItem(Items.ENCHANTED_BOOK) != 0
                            || !player.getMainHandItem().isEmpty()) {
                        failure = "Binding or storing affected the wrong item";
                        return;
                    }
                    station.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
                    player.setItemInHand(InteractionHand.MAIN_HAND, tool);
                });
                next(15);
            }
            case 8 -> {
                if (mc.screen != null || !mc.player.getMainHandItem().is(ModItems.TIANGONG)) return;
                KeyMapping.click(DeviceHubKeyMappings.OPEN_CONFIG.getKey());
                sub = 0;
                next(16);
            }
            case 9 -> {
                if (screen == null || screen.station()) {
                    if (mc.screen != null) finish(mc, "Equipment hotkey opened " + mc.screen.getClass().getSimpleName());
                    return;
                }
                if (page == 2 && sub < 3) {
                    var tool = TiangongItem.settings(mc.player.getMainHandItem());
                    if (sub == 0) {
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        for (char digit : "999".toCharArray()) screen.charTyped(digit, 0);
                        screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                    } else if (sub == 1) {
                        if (tool.a() != 100) {
                            finish(mc, "Hardness input was not clamped on enter");
                            return;
                        }
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                        for (char digit : "9000".toCharArray()) screen.charTyped(digit, 0);
                        screen.mouseClicked(1, 1, 0);
                    } else if (tool.b() != 1200) {
                        finish(mc, "Fixed time input was not clamped on focus loss");
                        return;
                    }
                    sub++;
                    wait = 12;
                    return;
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
                if (!screen.hit("back")) finish(mc, "No way to the device hub");
                else next(20);
            }
            case 14 -> {
                if (!(mc.screen instanceof DeviceHubScreen hub)) return;
                shot(mc, "hub");
                if (!click(hub, hub.phaseButtonArea())) finish(mc, "No phase button on the device hub");
                else next(20);
            }
            case 15 -> {
                if (screen == null || screen.station()) return;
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
                double radius = wheel.ringMiddle();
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
                wheel.mouseMoved(wheel.width / 2, wheel.height / 2 + wheel.ringMiddle());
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
                if (!screen.hit("tab:PRESETS")) finish(mc, "Full preset list unavailable");
                else next(8);
            }
            case 30 -> {
                if (screen == null) return;
                shot(mc, "config_full");
                if (screen.hit("newPreset")) finish(mc, "Full preset list still allowed creation");
                else {
                    screen.onClose();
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
            default -> finish(mc, Form.of(mc.player.getMainHandItem()) == Form.AUTO && mc.screen == null
                    ? "PASS" : "Short press did not reset to AUTO");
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
