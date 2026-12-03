// Kept separate from production packages so the standalone probe has no JPMS split package.
package ltinteractionqa.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import appeng.client.gui.widgets.AECheckbox;
import ltinteractionqa.server.TianshuWirelessInteractionGameTests;
import com.moakiee.ae2lt.client.tianshu.TianshuWirelessPatternEncodingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuWirelessSettingsScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuMagnetConfigScreen;
import com.moakiee.ae2lt.menu.TianshuMagnetConfigMenu;
import de.mari_023.ae2wtlib.AE2wtlib;
import de.mari_023.ae2wtlib.terminal.IUniversalWirelessTerminalItem;
import de.mari_023.ae2wtlib.terminal.ItemWT;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Standalone, opt-in fixture jar. This class and its helper never enter the LT release jar. */
@Mod(TianshuWirelessInteractionClientProbe.MOD_ID)
public final class TianshuWirelessInteractionClientProbe {
    public static final String MOD_ID = "ae2lt_terminal_interaction";

    @Mod.EventBusSubscriber(modid = MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private static int ticks, phase, waited;
        private static boolean done;
        private static volatile boolean pending;
        private static volatile Throwable failure;
        private static volatile TianshuWirelessInteractionGameTests.Fixture fixture;
        private static volatile long preparedTick;
        private static ItemStack realTerminal;
        private static double oldX, oldY, oldZ;
        private static boolean oldFlying;
        private static boolean expectedPickBlock;
        private static TianshuWirelessPatternEncodingTermScreen parent;
        private static final StringBuilder report = new StringBuilder();
        private static Path readOnlyOutput;
        private static int readOnlyTicks;
        private static volatile boolean readOnlyPending;
        private static String lastClientState, lastServerState;
        private static TianshuWirelessInteractionGameTests.MagnetTickRun magnetTickRun;
        private static volatile boolean magnetTickComplete;

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END || done) return;
            if (Boolean.getBoolean("ae2lt.magnetTickProbe")) {
                magnetTickRegression();
                return;
            }
            if (Boolean.getBoolean("ae2lt.interactionReadOnly")) {
                observeReadOnly();
                return;
            }
            if (!Boolean.getBoolean("ae2lt.interactionProbe")) return;
            var mc = Minecraft.getInstance();
            try {
                if (++ticks > 4000) throw new AssertionError("probe timeout at phase " + phase);
                if (failure != null) throw new AssertionError("server probe", failure);
                if (pending || mc.player == null || mc.getSingleplayerServer() == null) return;
                if (++waited % 10 != 0) return;
                if (waited % 100 == 0) {
                    System.out.println("LT_QA_PHASE phase=" + phase + " screen="
                            + (mc.screen == null ? "null" : mc.screen.getClass().getName())
                            + " menu=" + mc.player.containerMenu.getClass().getName());
                    server(() -> {
                        var p = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        System.out.println("LT_QA_SERVER_MENU " + p.containerMenu.getClass().getName()
                                + " valid=" + p.containerMenu.stillValid(p));
                    });
                    return;
                }
                switch (phase) {
                    case 0 -> {
                        var allowed = System.getProperty("ae2lt.interactionProbeDirectory");
                        require(allowed != null && mc.gameDirectory.toPath().toAbsolutePath().normalize()
                                .equals(Path.of(allowed).toAbsolutePath().normalize()), "isolated run directory");
                        Files.writeString(output(), "RUNNING; API/client-widget tests, not physical inputs\n",
                                StandardOpenOption.CREATE_NEW);
                        server(() -> {
                            var p = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                            fixture = TianshuWirelessInteractionGameTests.prepare(p.serverLevel(), new BlockPos(32, 100, 32));
                            preparedTick = p.serverLevel().getGameTime();
                        });
                        phase++;
                    }
                    case 1 -> {
                        if (mc.level.getGameTime() - preparedTick < 60) return;
                        server(() -> {
                            TianshuWirelessInteractionGameTests.verify(fixture);
                            var p = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                            require(p.getInventory().getItem(8).isEmpty(), "empty UI fixture slot");
                            oldX = p.getX(); oldY = p.getY(); oldZ = p.getZ(); oldFlying = p.getAbilities().flying;
                            require(p.isCreative(), "prepared disposable world is creative; not survival acceptance");
                            p.getAbilities().flying = true;
                            p.onUpdateAbilities();
                            p.teleportTo(32.5, 101, 32.5);
                            realTerminal = TianshuWirelessInteractionGameTests.terminal(
                                    new TianshuWirelessInteractionGameTests.Fixture(p, fixture.base()), true, false);
                            var upgrades = ((appeng.api.upgrades.IUpgradeableItem) realTerminal.getItem()).getUpgrades(realTerminal);
                            require(upgrades.addItems(new ItemStack(AE2wtlib.MAGNET_CARD)).isEmpty(), "UI magnet installed");
                            MagnetHandler.saveMagnetMode(realTerminal, MagnetMode.PICKUP_INVENTORY);
                            p.getInventory().setItem(8, realTerminal);
                            // This fixture creates the item immediately before opening; unlike a
                            // real inventory use, the client has not received its slot update yet.
                            p.inventoryMenu.broadcastChanges();
                            require(((IUniversalWirelessTerminalItem) realTerminal.getItem()).tryOpen(p,
                                    appeng.menu.locator.MenuLocators.forInventorySlot(8), realTerminal, false),
                                    "API_OPEN_PREPARATION: Tianshu WUT");
                        });
                        phase++;
                    }
                    case 2 -> {
                        if (!(mc.screen instanceof TianshuWirelessPatternEncodingTermScreen screen)) return;
                        report.append("PASS server native handler/extraction/magnet/config/identity regression\n");
                        parent = screen;
                        require(!parent.handleTianshuReservedClick(-40, -40, 2), "blank Pre does not consume");
                        parent.getMenu().setMode(appeng.parts.encoding.EncodingMode.PROCESSING);
                        phase = 20;
                    }
                    case 20 -> {
                        if (parent.getMenu().getMode() != appeng.parts.encoding.EncodingMode.PROCESSING) return;
                        reservedAmountClick(mc);
                        var settings = new TianshuWirelessSettingsScreen(parent);
                        parent.switchToScreen(settings);
                        var f = TianshuWirelessSettingsScreen.class.getDeclaredField("pickBlock");
                        f.setAccessible(true);
                        var checkbox = (AECheckbox) f.get(settings);
                        expectedPickBlock = !checkbox.isSelected();
                        checkbox.onPress();
                        require(checkbox.isSelected() == expectedPickBlock, "native checkbox actually toggled");
                        report.append("PASS native wireless settings layout and actual checkbox action\n");
                        phase = 3;
                    }
                    case 3 -> {
                        server(() -> require(ItemWT.getBoolean(realTerminal, "pick_block") == expectedPickBlock,
                                "checkbox reached server menu action for fixed target"));
                        var back = appeng.client.gui.AESubScreen.class.getDeclaredMethod("returnToParent");
                        back.setAccessible(true);
                        back.invoke(mc.screen);
                        parent.getMenu().openMagnetConfig();
                        phase++;
                    }
                    case 4 -> {
                        if (!(mc.screen instanceof TianshuMagnetConfigScreen screen)) return;
                        require(screen.getMenu().getSlots(de.mari_023.ae2wtlib.AE2wtlibSlotSemantics.PICKUP_CONFIG).size() == 27,
                                "native pickup config layout");
                        require(screen.getMenu().getSlots(de.mari_023.ae2wtlib.AE2wtlibSlotSemantics.INSERT_CONFIG).size() == 27,
                                "native insert config layout");
                        screen.getMenu().togglePickupMode();
                        report.append("PASS separate magnet screen; 54 native ghost slots and menu action\n");
                        phase++;
                    }
                    case 5 -> {
                        server(() -> {
                            var p = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                            require(p.containerMenu instanceof TianshuMagnetConfigMenu && p.containerMenu.stillValid(p),
                                    "server config remains valid after synchronized actions");
                            p.closeContainer();
                            require(p.getInventory().getItem(8) == realTerminal, "same real UI target");
                            p.getInventory().setItem(8, ItemStack.EMPTY);
                            p.teleportTo(oldX, oldY, oldZ);
                            p.getAbilities().flying = oldFlying;
                            p.onUpdateAbilities();
                        });
                        phase++;
                    }
                    case 6 -> finish(true, "API/native-handler checks only; physical T1/T2/T3, JEI and full G1-G8 NOT_EXECUTED");
                    default -> throw new AssertionError("unknown phase");
                }
            } catch (Throwable error) {
                error.printStackTrace();
                finish(false, error.toString());
            }
        }

        private static void magnetTickRegression() {
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.getSingleplayerServer() == null || pending) return;
            if (failure != null || magnetTickComplete) {
                done = true;
                try {
                    Files.writeString(output(), failure == null ? "PASS_REAL_TICK_REGRESSION\n"
                            : "FAIL_REAL_TICK_REGRESSION\n" + failure + "\n", StandardOpenOption.CREATE_NEW);
                } catch (Exception error) { error.printStackTrace(); }
                mc.stop();
                return;
            }
            server(() -> {
                try {
                    if (magnetTickRun == null) {
                        require(!Boolean.getBoolean("ae2lt.interactionProbe") && !Boolean.getBoolean("ae2lt.interactionReadOnly"),
                                "separate real-tick fixture mode");
                        var directory = mc.gameDirectory.toPath().toRealPath();
                        require(directory.equals(Path.of(System.getProperty("ae2lt.magnetTickProbeDirectory")).toRealPath())
                                && directory.getParent().equals(Path.of("D:/CodexTaskData/ae2lt-terminal-interaction-20261112").toRealPath())
                                && directory.getFileName().toString().startsWith("lt-magnet-tick-"), "real tick copied instance guard");
                        var loaded = net.minecraftforge.fml.ModList.get().getModFileById("ae2lt").getFile().getFilePath().toRealPath();
                        require(loaded.startsWith(directory.resolve("mods")), "isolated product path");
                        require(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                                .digest(Files.readAllBytes(loaded))).equals(System.getProperty("ae2lt.magnetTickProductSha256")),
                                "explicit tested candidate identity");
                        magnetTickRun = new TianshuWirelessInteractionGameTests.MagnetTickRun(
                                mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()), directory);
                    }
                    magnetTickComplete = magnetTickRun.advance();
                } catch (Exception | AssertionError error) {
                    if (magnetTickRun != null) magnetTickRun.restore();
                    throw new AssertionError("actual inventory/Curios tick regression", error);
                }
            });
        }

        /** Explicit observation mode: no game actions, handler calls, validity checks or NBT writes. */
        private static void observeReadOnly() {
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.getSingleplayerServer() == null || ++readOnlyTicks % 20 != 0) return;
            try {
                require(!Boolean.getBoolean("ae2lt.interactionProbe"), "read-only and automatic regression modes are exclusive");
                if (readOnlyOutput == null) {
                    var directory = mc.gameDirectory.toPath().toRealPath();
                    var allowed = Path.of(System.getProperty("ae2lt.interactionReadOnlyDirectory")).toRealPath();
                    require(directory.equals(allowed) && directory.getParent().equals(Path.of(
                            "D:/CodexTaskData/ae2lt-terminal-interaction-20261112").toRealPath())
                            && directory.getFileName().toString().startsWith("lt-r3-readonly-"), "read-only copy guard");
                    var loaded = net.minecraftforge.fml.ModList.get().getModFileById("ae2lt")
                            .getFile().getFilePath().toRealPath();
                    require(loaded.startsWith(directory.resolve("mods")), "candidate loaded from isolated mods");
                    var digest = java.security.MessageDigest.getInstance("SHA-256");
                    require(java.util.HexFormat.of().formatHex(digest.digest(Files.readAllBytes(loaded)))
                            .equals("63674cde234c2c49502b29a84708b98ee98d54156f871e29438b77952c713654"), "r3 candidate identity");
                    readOnlyOutput = directory.resolve("lt-readonly-states.jsonl");
                    Files.writeString(readOnlyOutput, "", StandardOpenOption.CREATE_NEW);
                }
                var client = new java.util.LinkedHashMap<String, Object>();
                client.put("screen", mc.screen == null ? "null" : mc.screen.getClass().getName());
                client.put("state", readOnlyMenu(mc.player));
                if (mc.screen instanceof appeng.client.gui.AEBaseScreen<?> ae) {
                    var hovered = ae.getSlotUnderMouse();
                    client.put("hovered_slot", hovered == null ? -1 : hovered.index);
                }
                var widgets = new java.util.ArrayList<Object>();
                if (mc.screen != null) for (var child : mc.screen.children()) {
                    if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
                        widgets.add(java.util.Map.of("type", child.getClass().getName(), "x", widget.getX(),
                                "y", widget.getY(), "width", widget.getWidth(), "height", widget.getHeight(),
                                "active", widget.active, "visible", widget.visible));
                    }
                }
                client.put("widgets", widgets);
                String text = new com.google.gson.Gson().toJson(client);
                if (!text.equals(lastClientState)) { readOnlyLine("client", client); lastClientState = text; }
                if (!readOnlyPending) {
                    readOnlyPending = true;
                    var id = mc.player.getUUID();
                    mc.getSingleplayerServer().execute(() -> {
                        try {
                            var player = mc.getSingleplayerServer().getPlayerList().getPlayer(id);
                            if (player == null) return;
                            var state = readOnlyMenu(player);
                            var position = new BlockPos(8, -63, -7);
                            if (player.serverLevel().hasChunkAt(position)
                                    && player.serverLevel().getBlockEntity(position) instanceof net.minecraft.world.Container chest) {
                                var items = new java.util.ArrayList<Object>();
                                for (int i = 0; i < chest.getContainerSize(); i++) if (!chest.getItem(i).isEmpty())
                                    items.add(java.util.Map.of("slot", i, "nbt", savedStack(chest.getItem(i))));
                                state.put("stash", items);
                            }
                            String serverText = new com.google.gson.Gson().toJson(state);
                            if (!serverText.equals(lastServerState)) {
                                readOnlyLine("server", state); lastServerState = serverText;
                            }
                        } catch (Throwable failure) {
                            done = true;
                            failure.printStackTrace();
                            try { readOnlyLine("error", failure.toString()); } catch (Exception io) { io.printStackTrace(); }
                        } finally { readOnlyPending = false; }
                    });
                }
            } catch (Throwable error) {
                done = true;
                error.printStackTrace();
                try { if (readOnlyOutput != null) readOnlyLine("error", error.toString()); }
                catch (Exception io) { io.printStackTrace(); }
            }
        }

        private static String savedStack(ItemStack stack) {
            return stack.save(new net.minecraft.nbt.CompoundTag()).toString();
        }

        private static java.util.Map<String, Object> readOnlyMenu(net.minecraft.world.entity.player.Player player) {
            var result = new java.util.LinkedHashMap<String, Object>();
            var menu = player.containerMenu;
            result.put("menu", menu.getClass().getName()); result.put("menu_id", menu.containerId);
            result.put("carried", savedStack(menu.getCarried()));
            if (menu instanceof com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu tianshu) {
                result.put("tianshu_mode", tianshu.tianshuMode.name());
                result.put("native_mode", String.valueOf(tianshu.getMode()));
                result.put("maintenance_available", tianshu.isMaintenanceAvailable());
            }
            var inventory = new java.util.ArrayList<Object>();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (!player.getInventory().getItem(i).isEmpty())
                inventory.add(java.util.Map.of("slot", i, "nbt", savedStack(player.getInventory().getItem(i))));
            result.put("inventory", inventory);
            var slots = new java.util.ArrayList<Object>();
            for (var slot : menu.slots) {
                var data = new java.util.LinkedHashMap<String, Object>();
                data.put("id", slot.index); data.put("x", slot.x); data.put("y", slot.y);
                data.put("type", slot.getClass().getName()); data.put("active", slot.isActive());
                data.put("nbt", savedStack(slot.getItem()));
                if (menu instanceof appeng.menu.me.items.PatternEncodingTermMenu pattern)
                    data.put("modifiable", pattern.canModifyAmountForSlot(slot));
                slots.add(data);
            }
            result.put("slots", slots);
            return result;
        }

        private static synchronized void readOnlyLine(String side, Object value) throws java.io.IOException {
            Files.writeString(readOnlyOutput, new com.google.gson.Gson().toJson(java.util.Map.of(
                    "utc", java.time.Instant.now().toString(), "side", side, "value", value)) + "\n",
                    StandardOpenOption.APPEND);
        }

        private static void server(Runnable action) {
            pending = true;
            Minecraft.getInstance().getSingleplayerServer().execute(() -> {
                try { action.run(); }
                catch (Throwable error) { failure = error; }
                finally { pending = false; }
            });
        }

        /** Synthetic Pre/widget regression, deliberately separate from physical JEI/EMI input. */
        private static void reservedAmountClick(Minecraft mc) throws ReflectiveOperationException {
            require(!net.minecraft.client.gui.screens.Screen.hasShiftDown(), "unmodified amount-editor probe");
            var menu = parent.getMenu();
            var previousMode = menu.getMode();
            menu.setMode(appeng.parts.encoding.EncodingMode.PROCESSING);
            var slot = menu.getSlots(appeng.menu.SlotSemantics.PROCESSING_INPUTS).get(0);
            var previous = slot.getItem().copy();
            slot.set(appeng.api.stacks.GenericStack.wrapInItemStack(new appeng.api.stacks.GenericStack(
                    appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.DIRT), 7)));
            parent.setSlotsHidden(appeng.menu.SlotSemantics.PROCESSING_INPUTS, false);
            parent.repositionSlots(appeng.menu.SlotSemantics.PROCESSING_INPUTS);
            net.minecraftforge.fml.util.ObfuscationReflectionHelper.setPrivateValue(
                    net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class, parent, slot, "f_97734_");
            require(parent.getSlotUnderMouse() == slot && menu.canModifyAmountForSlot(slot), "real editable processing slot");
            require(!parent.handleTianshuReservedClick(-40, -40, 2) && mc.screen == parent,
                    "stale hover with different coordinates cannot open editor");
            var oldKey = mc.options.keyPickItem.getKey();
            int x = parent.getGuiLeft() + slot.x + 8, y = parent.getGuiTop() + slot.y + 8;
            try {
                mc.options.keyPickItem.setKey(com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(4));
                require(!parent.handleTianshuReservedClick(x, y, 2), "rebound pick key does not consume middle button");
                mc.options.keyPickItem.setKey(com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(2));
                var event = new net.minecraftforge.client.event.ScreenEvent.MouseButtonPressed.Pre(parent, x, y, 2);
                com.moakiee.ae2lt.client.tianshu.TianshuInventoryTweaksCompat.onMousePressed(event);
                require(event.isCanceled() && mc.screen != null && mc.screen.getClass().getSimpleName()
                        .equals("TianshuSetProcessingPatternAmountScreen"), "explicit Pre opens one amount editor");
                var back = appeng.client.gui.AESubScreen.class.getDeclaredMethod("returnToParent");
                back.setAccessible(true);
                back.invoke(mc.screen);
                require(mc.screen == parent, "amount editor preserves parent menu lifecycle");
            } finally {
                mc.options.keyPickItem.setKey(oldKey);
                slot.set(previous);
                menu.setMode(previousMode);
            }
            report.append("PASS synthetic Pre amount editor, stale-hover rejection and rebound key\n");
        }

        private static void require(boolean value, String message) {
            TianshuWirelessInteractionGameTests.require(value, message);
        }

        private static Path output() {
            return Minecraft.getInstance().gameDirectory.toPath().resolve("lt-wireless-interactions.txt");
        }

        private static void finish(boolean ok, String detail) {
            done = true;
            try {
                Files.writeString(output(), (ok ? "PASS_API_REGRESSION\n" : "FAIL\n") + report + detail + "\n");
            } catch (Exception error) { error.printStackTrace(); }
            Minecraft.getInstance().stop();
        }
    }
}
