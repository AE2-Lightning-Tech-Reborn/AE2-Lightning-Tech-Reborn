package com.moakiee.ae2lt.debug;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.logic.craft.migration.PatternMigrationGameTests;
import com.moakiee.ae2lt.logic.craft.migration.PatternMigrationSnapshot;
import com.moakiee.ae2lt.ui.NativeUi;
import com.moakiee.ae2lt.ui.machine.MatrixMigrationUi;
import com.moakiee.ae2lt.ui.machine.MatrixPortUi;
import java.nio.file.Files;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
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

/** Real menus, payloads and framebuffers in a disposable world. Never included in the release jar. */
@EventBusSubscriber(modid="ae2lt", value=Dist.CLIENT)
public final class PatternMigrationClientProbe {
    private static PatternMigrationGameTests.Fixture fixture;
    private static volatile Throwable failure;
    private static int ticks, phase;
    private static boolean done;
    private static boolean worldRequested;
    private static volatile boolean serverPending, resourcesPending;
    private static volatile boolean fixtureReady;
    private static appeng.me.cluster.implementations.CraftingCPUCluster cpu;

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.patternMigrationClientProbe") || done) return;
        var mc = Minecraft.getInstance(); mc.options.pauseOnLostFocus = false;
        if (Boolean.getBoolean("ae2lt.patternMigrationGenerateWorld") && !worldRequested
                && mc.getOverlay() == null
                && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
            worldRequested = true;
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("MatrixPortQA-" + System.currentTimeMillis(),
                    new LevelSettings("Matrix Port validation", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false),
                    access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.FLAT).createWorldDimensions(),
                    mc.screen);
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null || serverPending || resourcesPending || ++ticks % 40 != 0) return;
        try {
            if (failure != null) throw new AssertionError(failure);
            switch (phase) {
                case 0 -> {
                    mc.getWindow().setTitle("TIANSHU MIGRATION QA - disposable world");
                    mc.getWindow().setWindowed(1400, 1000); mc.options.guiScale().set(2); mc.resizeDisplay();
                    mc.options.languageCode = "zh_cn"; mc.getLanguageManager().setSelected("zh_cn");
                    resourcesPending=true;
                    mc.reloadResourcePacks().whenComplete((ignored,error)->{if(error!=null)failure=error;resourcesPending=false;});
                    server(() -> {
                        var srv = mc.getSingleplayerServer(); var level = srv.overworld();
                        fixture = PatternMigrationGameTests.build(level, new BlockPos(0, 100, 0));
                        for (var storage : fixture.port().getPatternStorages()) {
                            storage.beginPatternBatch();
                            try {
                                for (int slot = 0; slot < storage.capacity(); slot++)
                                    storage.getInventory().setStackInSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
                            } finally { storage.endPatternBatch(); }
                        }
                        PatternMigrationGameTests.unregister(fixture.player());
                        var player = srv.getPlayerList().getPlayer(mc.player.getUUID()); player.setGameMode(GameType.CREATIVE); player.getAbilities().flying=true; player.onUpdateAbilities();
                        player.teleportTo(level, .5, 106, 3.5, Set.of(), -90, 0);
                    });
                }
                case 1 -> {
                    if (fixtureReady) break;
                    require(ticks < 640, "matrix fixture did not form and join the powered network");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        if (!fixture.controller().isFormed()) fixture.controller().scanAndForm(player);
                        if (!fixture.port().isLinkConnected()) return;
                        var encoded = PatternMigrationGameTests.pattern(player.serverLevel(), false);
                        for (int i = 0; i < 9; i++) {
                            fixture.provider().getLogic().getPatternInv().setItemDirect(i, encoded.copy());
                        }
                        open(false);
                        fixtureReady = true;
                    });
                    return;
                }
                case 2 -> {
                    if (!(mc.screen instanceof ModularUIContainerScreen screen)) throw new AssertionError("controller screen missing: " + mc.screen + "; menu=" + mc.player.containerMenu);
                    capture("migration-controller-scale2-idle.png");
                    clickControllerMigration(screen);
                }
                case 3 -> {
                    var snapshot = migrationSnapshot(mc);
                    if (snapshot.stage() != PatternMigrationSnapshot.Stage.COMPLETE
                            || snapshot.moved() != 1 || snapshot.recovered() != 8)
                        throw new AssertionError("button payload or status sync failed: " + snapshot);
                    capture("migration-controller-scale2-complete.png"); server(() -> open(true));
                }
                case 4 -> {
                    if (!(mc.screen instanceof ModularUIContainerScreen)) throw new AssertionError("port screen missing");
                    if (migrationSnapshot(mc).recovered() != 8)
                        throw new AssertionError("shared port report missing");
                    capture("migration-port-scale2-complete.png"); mc.options.guiScale().set(3); mc.resizeDisplay();
                }
                case 5 -> { capture("migration-port-scale3-complete.png"); mc.options.guiScale().set(4); mc.resizeDisplay(); }
                case 6 -> { capture("migration-port-scale4-complete.png"); server(() -> open(false)); }
                case 7 -> {
                    capture("migration-controller-scale4-complete.png");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var first = PatternMigrationGameTests.pattern(player.serverLevel(), false);
                        var tag = new net.minecraft.nbt.CompoundTag(); tag.put("PatternMigrationRecovery", first.save(player.registryAccess()));
                        fixture.controller().getPatternMigration().readFrom(tag, player.registryAccess());
                    });
                }
                case 8 -> {
                    capture("migration-controller-scale4-recovery.png");
                    if (migrationSnapshot(mc).reason() != PatternMigrationSnapshot.Reason.RECOVERY)
                        throw new AssertionError("recovery state not synchronized");
                    server(() -> open(true));
                }
                case 9 -> {
                    if (migrationSnapshot(mc).stage() != PatternMigrationSnapshot.Stage.IDLE)
                        throw new AssertionError("reopening port does not refund recovery");
                    capture("migration-port-scale4-recovered.png");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var encoded = PatternMigrationGameTests.pattern(player.serverLevel(), false);
                        fixture.provider().getLogic().getPatternInv().setItemDirect(0, encoded.copy());
                        var grid=fixture.port().getGrid();
                        cpu=(appeng.me.cluster.implementations.CraftingCPUCluster)grid.getCraftingService().getCpus().iterator().next();
                        var details=appeng.api.crafting.PatternDetailsHelper.decodePattern(encoded,player.serverLevel());
                        fixture.controller().getPatternMigration().start(player);
                        var plan=new appeng.crafting.CraftingPlan(new appeng.api.stacks.GenericStack(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.OAK_PLANKS),4),
                                8,false,false,new appeng.api.stacks.KeyCounter(),new appeng.api.stacks.KeyCounter(),new appeng.api.stacks.KeyCounter(),java.util.Map.of(details,1L));
                        if(!cpu.submitJob(grid,plan,appeng.api.networking.security.IActionSource.ofPlayer(player),null).successful())throw new AssertionError("client pause fixture CPU submit failed");
                    });
                }
                case 10 -> {
                    if (migrationSnapshot(mc).stage()!=PatternMigrationSnapshot.Stage.WAITING)
                        throw new AssertionError("waiting state missing");
                    var screen=(ModularUIContainerScreen)mc.screen;
                    require(control(screen, "migration").getPositionX() == screen.getGuiLeft() - 18
                            && control(screen, "migration").getPositionY() == screen.getGuiTop(),
                            "port migration button coordinates");
                    capture("migration-port-scale4-waiting.png");
                    click(screen, control(screen, "migration"), 0);
                }
                case 11 -> {
                    if (migrationSnapshot(mc).stage()!=PatternMigrationSnapshot.Stage.STOPPED)
                        throw new AssertionError("stop payload missing");
                    capture("migration-port-scale4-stopped.png");server(() -> {cpu.cancelJob();open(false);});
                }
                case 12 -> {
                    var screen = (ModularUIContainerScreen) mc.screen;
                    clickControllerMigration(screen);
                    mc.player.closeContainer(); // Task survives closing its last menu.
                }
                case 13 -> server(() -> {
                    var s=fixture.controller().getPatternMigration().snapshot();
                    if(s.stage()!=PatternMigrationSnapshot.Stage.COMPLETE||s.recovered()!=1)throw new AssertionError("closed menu task does not continue: "+s);
                    open(true);
                });
                case 14 -> {
                    capture("migration-port-scale4-reopened.png");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var level = player.serverLevel();
                        var warehouse = fixture.port().getPatternStorages().getFirst().getBlockPos();
                        level.setBlockAndUpdate(warehouse, com.moakiee.ae2lt.registry.ModBlocks
                                .MATTER_WARPING_MATRIX_PATTERN_STORAGE_T2.get().defaultBlockState());
                        fixture.controller().scanAndForm(player);
                        var storages = fixture.port().getPatternStorages();
                        require(storages.size() == 2 && storages.getFirst().capacity() == 72, "scrollable warehouse fixture");
                        storages.getFirst().getInventory().setStackInSlot(63, PatternMigrationGameTests.pattern(level, false));
                        storages.getLast().getInventory().setStackInSlot(0, PatternMigrationGameTests.pattern(level, true));
                        open(true);
                    });
                }
                case 15 -> {
                    var screen = (ModularUIContainerScreen) mc.screen;
                    var menu = screen.getMenu();
                    var search = (TextField) control(screen, "search");
                    require(search.getPositionX() == screen.getGuiLeft() + 78
                            && search.getPositionY() == screen.getGuiTop() + 7, "search coordinates");
                    checkSlot(menu, 0, 13, 21);
                    require(!menu.getSlot(63).isActive(), "last row initially hidden");
                    require(screen.mouseScrolled(screen.getGuiLeft() + 25, screen.getGuiTop() + 30, 0, -1),
                            "warehouse wheel event");
                    checkSlot(menu, 9, 13, 21);
                    var track = control(screen, "scrollbar");
                    double x = track.getPositionX() + 4;
                    double y = track.getPositionY() + 8;
                    require(screen.mouseClicked(x, y, 0), "scrollbar press");
                    screen.mouseDragged(x, y + track.getSizeHeight(), 0, 0, track.getSizeHeight());
                    screen.mouseReleased(x, y + track.getSizeHeight(), 0);
                    checkSlot(menu, 18, 13, 21);
                    checkSlot(menu, 63, 13, 111);
                    require(!menu.modularUI.getDragHandler().isDragging(), "scrollbar releases capture");
                    require(menu.slots.size() == MatrixPortUi.WAREHOUSE_SLOTS + 36, "full slot list present");
                    click(screen, search, 0);
                    for (char c : new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS)
                            .getHoverName().getString().toCharArray()) {
                        require(screen.charTyped(c, 0), "native search character input");
                    }
                    checkSlot(menu, 63, 13, 21);
                    require(!menu.getSlot(0).isActive(), "search hides non-matching rows");
                    capture("migration-port-search.png");
                    click(screen, search, 1);
                    require(search.getValue().isEmpty(), "right click clears search");
                    checkSlot(menu, 0, 13, 21);
                    search.setText("unmatched");
                    click(screen, control(screen, "nextWarehouse"), 0);
                    require(MatrixPortUi.clientSelectedWarehouse(menu.modularUI) == 1 && search.getValue().isEmpty(),
                            "warehouse arrow clears the query");
                }
                case 16 -> {
                    var screen = (ModularUIContainerScreen) mc.screen;
                    var menu = screen.getMenu();
                    require(menu.getSlot(0).hasItem(), "second warehouse contents synchronized after button click");
                    click(screen, control(screen, "previousWarehouse"), 0);
                    require(MatrixPortUi.clientSelectedWarehouse(menu.modularUI) == 0, "previous warehouse arrow");
                }
                case 17 -> {
                    var screen = (ModularUIContainerScreen) mc.screen;
                    var menu = screen.getMenu();
                    var search = (TextField) control(screen, "search");
                    search.setText(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS)
                            .getHoverName().getString());
                    checkSlot(menu, 63, 13, 21);
                    clickAt(screen, screen.getGuiLeft() + 21, screen.getGuiTop() + 29, 0);
                }
                case 18 -> {
                    var screen = (ModularUIContainerScreen) mc.screen;
                    require(!screen.getMenu().getCarried().isEmpty(),
                            "visible slot click picked up the encoded pattern");
                    // Clearing the query restores the normal row mapping before placing in index 64.
                    var search = (TextField) control(screen, "search");
                    click(screen, search, 1);
                    require(search.getValue().isEmpty(), "right click clears search while carrying a pattern");
                    double x = screen.getGuiLeft() + 25;
                    double y = screen.getGuiTop() + 30;
                    require(screen.mouseScrolled(x, y, 0, -1) && screen.mouseScrolled(x, y, 0, -1),
                            "cleared search immediately restores wheel input");
                    checkSlot(screen.getMenu(), 64, 31, 111);
                    clickAt(screen, screen.getGuiLeft() + 39, screen.getGuiTop() + 119, 0);
                }
                case 19 -> server(() -> {
                    var inv = fixture.port().getPatternStorages().getFirst().getInventory();
                    require(inv.getStackInSlot(63).isEmpty() && !inv.getStackInSlot(64).isEmpty(),
                            "filtered and scrolled clicks preserve the server slot indices");
                });
                case 20 -> {
                    Files.writeString(mc.gameDirectory.toPath().resolve("migration-client-result.txt"),
                            "PASS: real controller/port screens and C2S; exact refunds and shared status; recovery; GUI scales 2/3/4; CPU waiting; stop button and cancellation; closed-menu completion; warehouse switching, search, scroll thumb and server slot click indices.\n");
                    done=true;mc.stop();
                }
            }
            phase++;
        } catch (Throwable e) {
            e.printStackTrace();
            try { Files.writeString(mc.gameDirectory.toPath().resolve("migration-client-result.txt"), "FAIL phase=" + phase + ": " + e); }
            catch (Exception ignored) {}
            done = true; mc.stop();
        }
    }

    private static PatternMigrationSnapshot migrationSnapshot(Minecraft mc) {
        require(mc.screen instanceof ModularUIContainerScreen, "expected native matrix screen: " + mc.screen);
        return MatrixMigrationUi.clientSnapshot(((ModularUIContainerScreen) mc.screen).getMenu().modularUI);
    }

    private static void clickControllerMigration(ModularUIContainerScreen screen) {
        click(screen, control(screen, "migration"), 0);
    }

    private static UIElement control(ModularUIContainerScreen screen, String id) {
        var element = screen.getMenu().modularUI.getElementById(id);
        require(element != null, "control missing: " + id);
        return element;
    }

    private static void click(ModularUIContainerScreen screen, UIElement element, int button) {
        clickAt(screen, element.getPositionX() + element.getSizeWidth() / 2.0,
                element.getPositionY() + element.getSizeHeight() / 2.0, button);
    }

    private static void clickAt(ModularUIContainerScreen screen, double x, double y, int button) {
        screen.getMenu().modularUI.refreshHoveredElement((float) x, (float) y);
        require(screen.mouseClicked(x, y, button), "click dispatched at " + x + "," + y);
        screen.mouseReleased(x, y, button);
    }

    private static void checkSlot(ModularUIContainerMenu menu, int index, int x, int y) {
        var slot = menu.getSlot(index);
        require(slot.index == index && slot.isActive() && slot.x == x && slot.y == y,
                "physical slot " + index + " expected at " + x + "," + y + " got " + slot.x + "," + slot.y);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void open(boolean port) {
        var mc = Minecraft.getInstance(); var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        var be = port ? fixture.port() : fixture.controller();
        player.teleportTo(player.serverLevel(), be.getBlockPos().getX() + (port ? 1.5 : -1.5), be.getBlockPos().getY(), be.getBlockPos().getZ() + .5, Set.of(), 0, 0);
        NativeUi.open(player, be);
    }
    private static void server(Runnable action) {
        serverPending=true;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable e) { failure = e; }
            finally { serverPending=false; }
        });
    }
    private static void capture(String name) {
        var mc = Minecraft.getInstance(); Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), text -> {});
    }
}
