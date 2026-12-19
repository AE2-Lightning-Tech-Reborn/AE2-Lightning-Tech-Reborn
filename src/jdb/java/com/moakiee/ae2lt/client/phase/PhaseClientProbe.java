package com.moakiee.ae2lt.client.phase;

import java.nio.file.Files;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.client.hub.DeviceHubScreen;
import com.moakiee.ae2lt.client.machine.OverloadDeviceWorkbenchScreen;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.PhaseSession;

/**
 * Walks the workstation's phase screen, the assembly screen, the equipment's phase settings and the
 * device hub through their buttons, dialogs and pages, then the wheel.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class PhaseClientProbe {
    private static final String[] STATION = {"EQUIPMENT", "STORAGE", "ORDERS"};
    private static final String[] CONFIG = {"PRESETS", "MINING", "MODULES", "ENCHANT", "GROUPS", "WHEEL"};
    private static final String[] MOVED = {"MINING", "MODULES", "ENCHANT", "PRESETS", "GROUPS", "WHEEL"};
    private static int ticks, stage, wait, page, sub;
    private static volatile boolean equipped;

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    /** Clicks the middle of an area with the mouse, so the screen's own event routing is what gets tested. */
    private static boolean click(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.renderer.Rect2i area) {
        return area != null && screen.mouseClicked(area.getX() + area.getWidth() / 2.0,
                area.getY() + area.getHeight() / 2.0, 0);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("ae2lt.phaseProbe") || stage < 0) return;
        var mc = Minecraft.getInstance();
        if (++ticks > 3600) {
            finish(mc, "Timeout " + stage + " " + mc.screen);
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null || wait-- > 0) return;
        var server = mc.getSingleplayerServer();
        var screen = mc.screen instanceof PhaseScreen open ? open : null;
        switch (stage) {
            case 0 -> {
                if (mc.screen != null) return;
                var uuid = mc.player.getUUID();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var pos = player.blockPosition().east(2);
                    // The QA save is reused between runs; a new workstation starts with an empty bank.
                    player.serverLevel().removeBlock(pos, false);
                    player.getInventory().clearContent();
                    player.serverLevel().setBlockAndUpdate(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
                    player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.TIANGONG.toStack());
                    // The device hub opens for armor and the railgun, not for the tool alone.
                    player.setItemInHand(InteractionHand.OFF_HAND, ModItems.ELECTROMAGNETIC_RAILGUN.toStack());
                    player.getInventory().add(ModItems.PHASE_MODULE.toStack());
                    player.getInventory().add(ModItems.MACE_FORM_MODULE.toStack());
                    // An empty enchantment module and a book to store in it once it is installed.
                    player.getInventory().add(ModItems.ENCHANTMENT_MODULE.toStack());
                    var book = net.minecraft.world.item.Items.ENCHANTED_BOOK.getDefaultInstance();
                    var spells = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(
                            net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                    spells.set(player.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                            .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 3);
                    book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, spells.toImmutable());
                    player.getInventory().add(book);
                    var be = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(pos);
                    PhaseSession.open(player, be, false);
                    equipped = true;
                });
                next(25);
            }
            case 1 -> {
                if (!equipped || screen == null) return;
                shot(mc, "station_equipment");
                // A workstation handles items only; settings have moved to the equipment.
                for (var moved : MOVED) {
                    if (screen.hit("tab:" + moved)) {
                        finish(mc, "Workstation still shows " + moved);
                        return;
                    }
                }
                // The attach button asks first; nothing may change until the dialog is confirmed.
                // The railgun in the other hand has an attach button of its own.
                if (!screen.hit("b:attach:" + mc.player.getMainHandItem().getHoverName().getString()))
                    finish(mc, "No attach button");
                else next(16);
            }
            case 2 -> {
                if (screen == null) return;
                shot(mc, "station_confirm");
                if (mc.player.getMainHandItem().has(ModDataComponents.PHASE_OWNER)) finish(mc, "Attached without confirmation");
                else if (!screen.hit("confirm")) finish(mc, "No confirmation dialog");
                else next(16);
            }
            case 3 -> {
                if (screen == null) return;
                if (!mc.player.getMainHandItem().has(ModDataComponents.PHASE_OWNER)) {
                    finish(mc, "Phase module not installed");
                    return;
                }
                // Install the empty enchantment module, then store the book in it.
                // The module rows are at the end of the list, below what fits on the page.
                if (sub == 0) {
                    for (int i = 0; i < 8; i++) screen.mouseScrolled(0, 0, 0, -1);
                    sub = -1;
                    wait = 4;
                    return;
                }
                if (sub == -1) {
                    if (!screen.hit("b:install:")) finish(mc, "No enchantment module to install");
                    sub = 1;
                    wait = 12;
                    return;
                }
                if (sub == 1) {
                    // The book's row was added below the module's.
                    for (int i = 0; i < 8; i++) screen.mouseScrolled(0, 0, 0, -1);
                    sub = -2;
                    wait = 4;
                    return;
                }
                if (sub == -2) {
                    shot(mc, "station_module");
                    if (!screen.hit("b:store:")) finish(mc, "No book to store");
                    sub = 2;
                    wait = 12;
                    return;
                }
                if (sub == 2) {
                    var held = mc.player.getMainHandItem().get(ModDataComponents.LOCAL_ENCHANTMENTS);
                    if (held == null || held.isEmpty() || screen.hit("b:store:")) {
                        finish(mc, "Book was not stored in the module");
                        return;
                    }
                    shot(mc, "station_book");
                    sub = 3;
                }
                if (page > 0) shot(mc, "station_" + STATION[page - 1].toLowerCase(java.util.Locale.ROOT));
                if (page < STATION.length) {
                    if (!screen.hit("tab:" + STATION[page])) {
                        finish(mc, "Workstation lacks " + STATION[page]);
                        return;
                    }
                    page++;
                    wait = 8;
                    return;
                }
                page = 0;
                screen.hit("tab:STORAGE");
                next(8);
            }
            case 4 -> {
                if (screen == null) return;
                if (!screen.hit("b:deposit:")) finish(mc, "No deposit button");
                else next(16);
            }
            case 5 -> {
                if (screen == null) return;
                shot(mc, "station_stored");
                if (!screen.hit("back")) finish(mc, "No way back to assembly");
                else next(20);
            }
            case 6 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen assembly)) return;
                shot(mc, "assembly");
                // The toolbar button of the assembly screen leads back to the workstation's phase screen.
                if (!click(assembly, assembly.phaseButtonArea())) finish(mc, "No phase button on the assembly screen");
                else next(20);
            }
            case 7 -> {
                if (screen == null || !screen.station()) return;
                if (!screen.hit("config")) finish(mc, "No way to the phase settings");
                else next(20);
            }
            case 8 -> {
                if (screen == null || screen.station()) return;
                if (page > 0) shot(mc, "config_" + CONFIG[page - 1].toLowerCase(java.util.Locale.ROOT));
                if (page == 0) {
                    for (var kept : STATION) {
                        if (screen.hit("tab:" + kept)) {
                            finish(mc, "Phase settings show " + kept);
                            return;
                        }
                    }
                }
                if (page < CONFIG.length) {
                    if (!screen.hit("tab:" + CONFIG[page])) {
                        finish(mc, "Phase settings lack " + CONFIG[page]);
                        return;
                    }
                    page++;
                    wait = 8;
                    return;
                }
                screen.hit("tab:PRESETS");
                next(8);
            }
            case 9 -> {
                // Saving asks for a name in a dialog of its own.
                if (screen == null) return;
                if (!screen.hit("row:保存")) finish(mc, "No save row");
                else next(6);
            }
            case 10 -> {
                if (screen == null) return;
                for (char c : "QA".toCharArray()) screen.charTyped(c, 0);
                shot(mc, "config_ask");
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                next(16);
            }
            case 11 -> {
                if (screen == null) return;
                if (!screen.hit("menu:QA")) finish(mc, "Phase was not saved");
                else next(6);
            }
            case 12 -> {
                if (screen == null) return;
                shot(mc, "config_menu");
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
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
                wheel.mouseMoved(wheel.width / 2.0, wheel.height / 2.0 - 65);
                wheel.mouseScrolled(0, 0, 0, -1);
                next(12);
            }
            case 18 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                shot(mc, "page2");
                // The mace module was deposited above, so the first entry of this page works now.
                // The railgun form after it is still locked and must leave the tool alone.
                wheel.mouseClicked(0, 0, 1);
                wheel.mouseScrolled(0, 0, 0, -1);
                wheel.mouseScrolled(0, 0, 0, -1);
                wheel.mouseReleased(0, 0, 1);
                wheel.keyReleased(PhaseKeys.WHEEL.getKey().getValue(), 0, 0);
                PhaseKeys.WHEEL.setDown(false);
                next(12);
            }
            default -> finish(mc, Form.of(mc.player.getMainHandItem()) == Form.AUTO && mc.screen == null
                    ? "PASS" : "Unavailable form changed the tool or left the wheel open");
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
