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
import com.moakiee.ae2lt.client.machine.OverloadDeviceWorkbenchScreen;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.PhaseSession;

/** Walks the phase screen through its buttons, dialogs and pages, then the wheel. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class PhaseClientProbe {
    private static final String[] PAGES = {"STORAGE", "MINING", "MODULES", "ENCHANT", "PRESETS", "GROUPS", "WHEEL", "ORDERS"};
    private static int ticks, stage, wait, page;
    private static volatile boolean equipped;

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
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
                    player.getInventory().add(ModItems.PHASE_MODULE.toStack());
                    player.getInventory().add(ModItems.MACE_FORM_MODULE.toStack());
                    var be = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(pos);
                    PhaseSession.open(player, be, false);
                    equipped = true;
                });
                next(25);
            }
            case 1 -> {
                if (!equipped || screen == null) return;
                shot(mc, "gear");
                // The attach button asks first; nothing may change until the dialog is confirmed.
                if (!screen.hit("b:attach:")) finish(mc, "No attach button");
                else next(16);
            }
            case 2 -> {
                if (screen == null) return;
                shot(mc, "confirm");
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
                if (page < PAGES.length) {
                    if (page > 0) shot(mc, PAGES[page - 1].toLowerCase(java.util.Locale.ROOT));
                    screen.hit("tab:" + PAGES[page++]);
                    wait = 8;
                    return;
                }
                shot(mc, "orders");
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
                shot(mc, "stored");
                screen.hit("tab:PRESETS");
                next(8);
            }
            case 6 -> {
                // Saving asks for a name in a dialog of its own.
                if (screen == null) return;
                if (!screen.hit("row:保存")) finish(mc, "No save row");
                else next(6);
            }
            case 7 -> {
                if (screen == null) return;
                for (char c : "QA".toCharArray()) screen.charTyped(c, 0);
                shot(mc, "ask");
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                next(16);
            }
            case 8 -> {
                if (screen == null) return;
                if (!screen.hit("menu:QA")) finish(mc, "Phase was not saved");
                else next(6);
            }
            case 9 -> {
                if (screen == null) return;
                shot(mc, "menu");
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                next(6);
            }
            case 10 -> {
                if (screen == null) return;
                if (!screen.hit("back")) finish(mc, "No way back to assembly");
                else next(20);
            }
            case 11 -> {
                if (!(mc.screen instanceof OverloadDeviceWorkbenchScreen)) return;
                shot(mc, "assembly");
                next(6);
            }
            case 12 -> {
                mc.player.closeContainer();
                next(12);
            }
            case 13 -> {
                PhaseKeys.WHEEL.setDown(true);
                next(25);
            }
            case 14 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                shot(mc, "wheel");
                wheel.mouseMoved(wheel.width / 2.0, wheel.height / 2.0 - 65);
                wheel.mouseScrolled(0, 0, 0, -1);
                next(12);
            }
            case 15 -> {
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
