package com.moakiee.ae2lt.debug;

import java.util.Set;

import appeng.api.config.RedstoneMode;
import appeng.api.config.Settings;
import appeng.client.gui.widgets.SettingToggleButton;
import appeng.core.definitions.AEItems;
import com.moakiee.ae2lt.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Real screen, slot click and client/server setting packets, in an opt-in disposable world. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class ResourceMachineRedstoneClientProbe {
    private static final BlockPos POS = new BlockPos(0, 100, 0);
    private static int ticks, phase, startupTicks;
    private static boolean done, prepared;
    private static volatile Throwable failure;
    private static volatile RedstoneMode mode = RedstoneMode.IGNORE;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.redstoneClientProbe") || done) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (mc.player == null || mc.getSingleplayerServer() == null) {
            if (++startupTicks % 200 == 0) {
                System.out.println("RESOURCE_REDSTONE_CLIENT waiting: " + mc.screen);
                Screenshot.grab(mc.gameDirectory, "redstone-startup.png", mc.getMainRenderTarget(), message -> {});
            }
            if (startupTicks > 2400) {
                System.out.println("RESOURCE_REDSTONE_CLIENT FAIL: test world did not load");
                done = true;
                mc.stop();
            }
            return;
        }
        if (++ticks % 30 == 15 && phase >= 2 && phase <= 6) {
            server(() -> {
                var host = (com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity)
                        mc.getSingleplayerServer().overworld().getBlockEntity(POS);
                mode = host.getRedstoneControl().getMode();
            });
        }
        if (ticks % 30 != 0) return;
        try {
            if (failure != null) throw new AssertionError(failure);
            int step = phase;
            if (phase == 7) {
                System.out.println("RESOURCE_REDSTONE_CLIENT PASS: catalyzer upgrade slot, shift-click install/remove, setting packets, three modes, screenshots");
                done = true;
                mc.stop();
                return;
            }
            if (step == 0) {
                if (prepared) {
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        com.moakiee.ae2lt.ui.NativeUi.open(player, level.getBlockEntity(POS));
                    });
                    prepared = false;
                    phase++;
                    return;
                }
                server(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.closeContainer();
                    level.setBlockAndUpdate(POS, ModBlocks.CRYSTAL_CATALYZER.get().defaultBlockState());
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.teleportTo(level, 0.5, 101, 2.5, Set.of(), 180, 25);
                    player.getInventory().clearContent();
                    player.getInventory().setItem(0, AEItems.REDSTONE_CARD.stack());
                });
                // Allow teleport, chunk tracking and block updates to arrive before opening the menu.
                prepared = true;
                return;
            } else {
                require(mc.screen instanceof com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen,
                        "wrong screen: " + mc.screen);
                var menu = mc.player.containerMenu;
                var upgrade = menu.getSlot(3);
                switch (step) {
                    case 1 -> {
                        require(!upgrade.hasItem(), "button shown before installation");
                        var source = menu.getSlot(31);
                        mc.gameMode.handleInventoryMouseClick(menu.containerId, source.index, 0, ClickType.QUICK_MOVE, mc.player);
                    }
                    case 2 -> {
                        require(upgrade.hasItem() && mode == RedstoneMode.IGNORE,
                                "card installation/mode sync failed");
                        click(mc);
                    }
                    case 3 -> {
                        require(mode == RedstoneMode.HIGH_SIGNAL,
                                "high-signal button packet failed");
                        Screenshot.grab(mc.gameDirectory, "catalyzer-redstone.png",
                                mc.getMainRenderTarget(), message -> {});
                        click(mc);
                    }
                    case 4 -> {
                        require(mode == RedstoneMode.LOW_SIGNAL,
                                "low-signal mode failed");
                        click(mc);
                    }
                    case 5 -> {
                        require(mode == RedstoneMode.IGNORE, "mode cycle included unsupported pulse");
                        mc.gameMode.handleInventoryMouseClick(menu.containerId, upgrade.index,
                                0, ClickType.QUICK_MOVE, mc.player);
                    }
                    case 6 -> require(!upgrade.hasItem()
                            && mc.player.getInventory().countItem(AEItems.REDSTONE_CARD.asItem()) == 1,
                            "removing card lost item or left controls active");
                }
            }
            phase++;
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("RESOURCE_REDSTONE_CLIENT FAIL phase=" + phase + ": " + t);
            done = true;
            mc.stop();
        }
    }

    private static void server(Runnable action) {
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable t) { failure = t; }
        });
    }

    /** A real left click at the centre of an LDLib element, with the hovered element refreshed as the mouse would. */
    private static void click(Minecraft mc) {
        double x = (mc.getWindow().getGuiScaledWidth() - 176) / 2 - 8;
        double y = (mc.getWindow().getGuiScaledHeight() - 190) / 2 + 32;
        mc.screen.mouseMoved(x, y);
        com.lowdragmc.lowdraglib2.gui.ui.ModularUI.of(mc.screen).refreshHoveredElement((float) x, (float) y);
        require(mc.screen.mouseClicked(x, y, 0), "The click on the LDLib element was not handled");
        mc.screen.mouseReleased(x, y, 0);
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
