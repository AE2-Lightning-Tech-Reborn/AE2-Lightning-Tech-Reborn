package com.moakiee.ae2lt.debug;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.lowdragmc.lowdraglib2.gui.factory.HeldItemUIMenuType;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.item.OverloadPatternItem;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.ui.NativeUi;
import com.moakiee.ae2lt.ui.machine.OverloadDeviceWorkbenchUi;
import com.moakiee.ae2lt.ui.machine.OverloadPatternEncoderUi;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

/** Real client Screen entry points + server inventory/action assertions; never calls production handlers directly. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class OverloadEditorsClientProbe {
    private static final BlockPos POS = new BlockPos(0, -60, 0);
    private static final List<String> LOG = new CopyOnWriteArrayList<>();
    private static final List<Step> STEPS = new ArrayList<>();
    private static final boolean BEFORE = "before".equals(System.getProperty("ae2lt.overloadEditorsPhase"));
    private static boolean started, prepared, done;
    private static int ticks, step, previousOffset, previousModules;
    private static volatile Throwable serverFailure;
    private static com.moakiee.ae2lt.overload.runtime.model.MatchMode previousMode;
    private static ModularUI previousUI;
    private static String pendingScreenshot;
    private static int screenshotTicks;
    private record Step(String name, Runnable action) {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.overloadEditorsProbe") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started) {
                if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                        || mc.getOverlay() != null) return;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(4);
                mc.options.guiScale().set(2);
                mc.getWindow().setWindowed(1001, 801);
                mc.resizeDisplay();
                started = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("OverloadEditors-" + System.currentTimeMillis(),
                        new LevelSettings("Overload editor acceptance", GameType.SURVIVAL, false, Difficulty.PEACEFUL,
                                true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 9000) throw new AssertionError("Timed out");
            if (serverFailure != null) throw new AssertionError("Server assertion", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || mc.getOverlay() != null) return;
            if (!prepared) { prepare(mc); prepared = true; ticks = 0; }
            if (pendingScreenshot != null) {
                move(mc, -30, -30);
                if (++screenshotTicks >= 4) {
                    Screenshot.grab(mc.gameDirectory, pendingScreenshot + ".png", mc.getMainRenderTarget(), ignored -> {});
                    pendingScreenshot = null;
                }
            }
            if (ticks % 16 != 0) return;
            if (step == STEPS.size()) { report(mc, "PASS"); return; }
            var current = STEPS.get(step++);
            LOG.add("STEP " + step + " " + current.name());
            System.out.println("OVERLOAD_EDITORS " + LOG.getLast());
            current.action().run();
        } catch (Throwable failure) {
            failure.printStackTrace();
            LOG.add(failure.toString());
            if (failure.getCause() != null) LOG.add("CAUSE " + failure.getCause());
            report(mc, "FAIL step=" + step);
        }
    }

    private static void prepare(Minecraft mc) {
        add("encoder fixture", () -> server(mc, () -> {
            var p = player(mc);
            p.teleportTo(.5, -60, 2.5);
            p.getInventory().clearContent();
            p.getInventory().selected = 0;
            p.getInventory().setItem(0, new ItemStack(ModItems.OVERLOAD_PATTERN_ENCODER.get()));
            var inputs = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIAMOND, Items.EMERALD)
                    .stream().map(item -> new GenericStack(AEItemKey.of(item), 1)).toList();
            p.getInventory().setItem(9, PatternDetailsHelper.encodeProcessingPattern(inputs,
                    List.of(new GenericStack(AEItemKey.of(Items.NETHERITE_INGOT), 1))));
            p.getInventory().setItem(10, new ItemStack(Items.STONE, 8));
        }));
        add("open encoder", () -> server(mc, () -> HeldItemUIMenuType.openUI(player(mc), InteractionHand.MAIN_HAND)));
        add("encoder invalid source/output", () -> {
            require(mc.screen instanceof ModularUIContainerScreen, "Wrong encoder screen " + mc.screen);
            require(mc.player.containerMenu.slots.size() == 38, "Encoder slot count");
            slot(mc, 3); slot(mc, 0); slot(mc, 1);
        });
        add("encoder rejection server check", () -> server(mc, () -> {
            var m = player(mc).containerMenu;
            require(m.getSlot(0).getItem().isEmpty() && m.getSlot(1).getItem().isEmpty()
                    && m.getCarried().is(Items.STONE) && m.getCarried().getCount() == 8, "Invalid encoder item accepted");
        }));
        add("encoder place pattern", () -> { slot(mc, 3); slot(mc, 2); slot(mc, 0); });
        add("encoder source synchronized", () -> {
            var m = mc.player.containerMenu;
            var entries = OverloadPatternEncoderUi.clientEntries(ui(mc));
            require(entries.stream().filter(OverloadPatternEncoderUi.Entry::input).count() == 5
                    && entries.stream().filter(e -> !e.input()).count() == 1,
                    "Expected six encoder entries");
            require(!m.getSlot(0).getItem().isEmpty() && !m.getSlot(1).getItem().isEmpty(), "Pattern not encoded");
            shot(mc, "encoder-filled-scale2");
            previousMode = entries.getFirst().mode();
            click(mc, 149, 32);
        });
        add("encoder input action synchronized", () -> {
            var entries = OverloadPatternEncoderUi.clientEntries(ui(mc));
            require(entries.getFirst().mode() != previousMode, "Input mode packet failed");
        });
        add("encoder wheel down", () -> { previousOffset = offset(mc); wheel(mc, 100, 40, -1); });
        add("encoder wheel check", () -> {
            require(offset(mc) == previousOffset + 1, "Encoder wheel did not advance exactly one row");
            wheel(mc, 100, 40, 1);
        });
        add("encoder drag to bottom", () -> drag(mc, 47, 28, 47, 89));
        add("encoder drag check/output action", () -> {
            require(offset(mc) == 3, "Encoder drag did not reach last row: " + offset(mc));
            shot(mc, "encoder-scrolled-scale2");
            previousMode = OverloadPatternEncoderUi.clientEntries(ui(mc)).stream()
                    .filter(e -> !e.input()).findFirst().orElseThrow().mode();
            click(mc, 149, 76);
        });
        add("encoder output action server check", () -> {
            var outputMode = OverloadPatternEncoderUi.clientEntries(ui(mc)).stream()
                    .filter(e -> !e.input()).findFirst().orElseThrow().mode();
            require(outputMode != previousMode, "Output mode packet failed");
        });
        add("encoder release outside", () -> {
            int value = offset(mc);
            move(mc, 100, 95);
            mc.screen.mouseDragged(left(mc) + 100, top(mc) + 95, 0, 0, 10);
            require(offset(mc) == value, "Encoder kept dragging after release");
            slot(mc, 0);
        });
        add("encoder source take server check", () -> server(mc, () -> {
            var m = player(mc).containerMenu;
            require(m.getSlot(0).getItem().isEmpty() && PatternDetailsHelper.isEncodedPattern(m.getCarried()), "Source take failed");
        }));
        add("encoder return source and quick move out", () -> { slot(mc, 0); quick(mc, 0); });
        add("encoder quick move out server check", () -> server(mc, () -> {
            var m = player(mc).containerMenu;
            require(m.getSlot(0).getItem().isEmpty() && m.getCarried().isEmpty(), "Encoder quick move out failed");
        }));
        add("encoder quick move in", () -> {
            int index = mc.player.containerMenu.slots.stream().filter(s -> s.index >= 2 && PatternDetailsHelper.isEncodedPattern(s.getItem()))
                    .findFirst().orElseThrow().index;
            quick(mc, index);
        });
        add("encoder quick move in server check", () -> server(mc, () -> {
            var m = player(mc).containerMenu;
            require(!m.getSlot(0).getItem().isEmpty(), "Encoder quick move in failed");
        }));
        scales(mc, "encoder");
        add("encoder result pickup", () -> slot(mc, 1));
        add("encoder result pickup server check", () -> server(mc, () -> {
            var m = player(mc).containerMenu;
            require(m.getSlot(0).getItem().isEmpty() && m.getCarried().getItem() instanceof OverloadPatternItem, "Result/source consumption failed");
        }));
        add("close encoder", () -> { previousUI = ui(mc); mc.player.closeContainer(); });
        add("encoder lifecycle", () -> require(previousUI.isRemoved(), "Encoder UI not removed"));
        add("workbench fixture", () -> server(mc, () -> {
            var p = player(mc);
            var level = mc.getSingleplayerServer().overworld();
            level.setDayTime(6000);
            level.setBlockAndUpdate(POS, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
            p.getInventory().clearContent();
            var armor = new ItemStack(ModItems.CELESTWEAVE_CORE.get());
            CelestweaveArmorState.setSlot(armor, p.registryAccess(), CelestweaveArmorState.SLOT_CORE,
                    new ItemStack(ModItems.ULTIMATE_OVERLOAD_CORE.get()));
            int installed = 0;
            for (var item : BuiltInRegistries.ITEM) {
                var id = BuiltInRegistries.ITEM.getKey(item);
                if (!id.getNamespace().equals("ae2lt") || !id.getPath().startsWith("module_")) continue;
                if (CelestweaveArmorState.installOneModule(armor, p.registryAccess(), new ItemStack(item))) installed++;
            }
            require(installed >= 6, "Too few legal fixture modules: " + installed);
            LOG.add("fixture module types=" + installed);
            p.getInventory().setItem(9, armor);
            p.getInventory().setItem(10, new ItemStack(Items.STONE, 8));
        }));
        add("open workbench", () -> server(mc, () -> NativeUi.open(player(mc), bench(mc))));
        add("workbench invalid three slots", () -> {
            require(mc.screen instanceof ModularUIContainerScreen && mc.player.containerMenu.slots.size() == 39,
                    "Wrong workbench screen/slot count");
            slot(mc, 4); slot(mc, 0); slot(mc, 1); slot(mc, 2);
        });
        add("workbench rejection server check", () -> server(mc, () -> {
            var m = player(mc).containerMenu;
            require(m.getSlot(0).getItem().isEmpty() && m.getSlot(1).getItem().isEmpty() && m.getSlot(2).getItem().isEmpty()
                    && m.getCarried().is(Items.STONE) && m.getCarried().getCount() == 8, "Workbench accepted stone");
        }));
        add("workbench place device", () -> { slot(mc, 4); slot(mc, 3); slot(mc, 0); });
        add("workbench device server check", () -> server(mc, () -> require(bench(mc).hasInstalledDevice(), "Device place failed")));
        add("workbench filled", () -> {
            require(OverloadDeviceWorkbenchUi.clientModules(ui(mc)).size() >= 6, "Module sync failed");
            shot(mc, "workbench-filled-scale2");
            previousOffset = offset(mc); wheel(mc, 100, 80, -1);
        });
        add("workbench wheel check", () -> {
            require(offset(mc) == previousOffset + 1, "Workbench wheel did not advance one row");
            wheel(mc, 100, 80, 1);
        });
        add("workbench drag to bottom", () -> drag(mc, 167, 68, 167, 142));
        add("workbench drag observation", () -> {
            int max = OverloadDeviceWorkbenchUi.clientModules(ui(mc)).size() - 5;
            LOG.add("workbench drag offset=" + offset(mc) + " max=" + max);
            if (!BEFORE) require(offset(mc) == max, "Mounted workbench thumb did not drag");
            shot(mc, "workbench-scrolled-scale2");
        });
        add("workbench release and scroll back to first row", () -> {
            int releasedOffset = offset(mc);
            move(mc, 167, 62);
            mc.screen.mouseDragged(left(mc) + 167, top(mc) + 62, 0, 0, -80);
            require(offset(mc) == releasedOffset, "Workbench kept dragging after release");
            while (offset(mc) > 0) wheel(mc, 100, 80, 1);
        });
        add("workbench uninstall from common first row", () -> {
            previousModules = OverloadDeviceWorkbenchUi.clientModules(ui(mc))
                    .stream().mapToInt(ItemStack::getCount).sum();
            click(mc, 153, 68);
            LOG.add("workbench remove hit=" + ui(mc).getLastHoveredElement());
        });
        add("workbench uninstall server check", () -> server(mc, () -> require(bench(mc).getModuleList(player(mc).registryAccess())
                .stream().mapToInt(ItemStack::getCount).sum() == previousModules - 1, "Uninstall packet failed")));
        add("workbench slot take", () -> slot(mc, 0));
        add("workbench slot take check", () -> server(mc, () -> require(!bench(mc).hasInstalledDevice()
                && player(mc).containerMenu.getCarried().is(ModItems.CELESTWEAVE_CORE.get()), "Device take failed")));
        add("workbench put back and quick move out", () -> { slot(mc, 0); quick(mc, 0); });
        add("workbench quick move out check", () -> server(mc, () -> require(!bench(mc).hasInstalledDevice(), "Device quick move out failed")));
        add("workbench quick move in", () -> {
            int index = mc.player.containerMenu.slots.stream().filter(s -> s.index >= 3 && s.getItem().is(ModItems.CELESTWEAVE_CORE.get()))
                    .findFirst().orElseThrow().index;
            quick(mc, index);
        });
        add("workbench quick move in check", () -> server(mc, () -> require(bench(mc).hasInstalledDevice(), "Device quick move in failed")));
        scales(mc, "workbench");
        add("close workbench", () -> { previousUI = ui(mc); mc.player.closeContainer(); });
        add("workbench lifecycle", () -> require(previousUI.isRemoved(), "Workbench UI not removed"));
    }

    private static void scales(Minecraft mc, String name) {
        for (int scale : new int[] {1, 3, 2}) {
            add(name + " resize scale " + scale, () -> {
                previousUI = ui(mc);
                mc.options.guiScale().set(scale);
                mc.resizeDisplay();
            });
            add(name + " scale " + scale + " hitboxes", () -> {
                LOG.add(name + " resize oldUIremoved=" + previousUI.isRemoved());
                shot(mc, name + "-scale" + scale);
                int before = offset(mc);
                wheel(mc, 100, name.equals("encoder") ? 40 : 80, before == 0 ? -1 : 1);
                require(offset(mc) == before + (before == 0 ? 1 : -1), "Wheel failed after resize");
            });
        }
    }

    private static ModularUI ui(Minecraft mc) {
        return ((ModularUIContainerScreen) mc.screen).getMenu().modularUI;
    }

    private static int offset(Minecraft mc) {
        return mc.player.containerMenu.slots.size() == 38
                ? OverloadPatternEncoderUi.clientScrollOffset(ui(mc))
                : OverloadDeviceWorkbenchUi.clientScrollOffset(ui(mc));
    }
    private static int left(Minecraft mc) { return ((AbstractContainerScreen<?>) mc.screen).getGuiLeft(); }
    private static int top(Minecraft mc) { return ((AbstractContainerScreen<?>) mc.screen).getGuiTop(); }
    private static void move(Minecraft mc, int x, int y) {
        double px = left(mc) + x, py = top(mc) + y;
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), px * mc.getWindow().getGuiScale(), py * mc.getWindow().getGuiScale());
        mc.screen.mouseMoved(px, py);
        ui(mc).refreshHoveredElementAtScreen((float) px, (float) py);
    }
    private static void click(Minecraft mc, int x, int y) {
        move(mc, x, y);
        mc.screen.mouseClicked(left(mc) + x, top(mc) + y, 0);
        mc.screen.mouseReleased(left(mc) + x, top(mc) + y, 0);
    }
    private static void slot(Minecraft mc, int index) {
        var s = mc.player.containerMenu.getSlot(index); click(mc, s.x + 8, s.y + 8);
    }
    private static void quick(Minecraft mc, int index) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, index, 0, ClickType.QUICK_MOVE, mc.player);
    }
    private static void wheel(Minecraft mc, int x, int y, int delta) {
        move(mc, x, y); mc.screen.mouseScrolled(left(mc) + x, top(mc) + y, 0, delta);
    }
    private static void drag(Minecraft mc, int x1, int y1, int x2, int y2) {
        move(mc, x1, y1); mc.screen.mouseClicked(left(mc) + x1, top(mc) + y1, 0);
        move(mc, x2, y2); mc.screen.mouseDragged(left(mc) + x2, top(mc) + y2, 0, x2 - x1, y2 - y1);
        mc.screen.mouseReleased(left(mc) + x2 + 30, top(mc) + y2 + 20, 0);
    }
    private static void shot(Minecraft mc, String name) {
        pendingScreenshot = name;
        screenshotTicks = 0;
    }
    private static void add(String name, Runnable action) { STEPS.add(new Step(name, action)); }
    private static net.minecraft.server.level.ServerPlayer player(Minecraft mc) {
        return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
    }
    private static OverloadDeviceWorkbenchBlockEntity bench(Minecraft mc) {
        return (OverloadDeviceWorkbenchBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(POS);
    }
    private static void server(Minecraft mc, Runnable action) {
        mc.getSingleplayerServer().execute(() -> { try { action.run(); } catch (Throwable t) { serverFailure = t; } });
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static void report(Minecraft mc, String status) {
        done = true;
        String result = status + " phase=" + (BEFORE ? "before" : "after") + "\n" + String.join("\n", LOG);
        System.out.println("OVERLOAD_EDITORS " + result);
        try { Files.writeString(mc.gameDirectory.toPath().resolve("probe-result.txt"), result); }
        catch (Exception e) { throw new RuntimeException(e); }
        mc.stop();
    }
}
