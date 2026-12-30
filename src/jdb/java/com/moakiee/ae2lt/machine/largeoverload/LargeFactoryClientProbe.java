package com.moakiee.ae2lt.machine.largeoverload;

import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.core.definitions.AEBlocks;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEventDispatcher;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Disposable client QA: real menus, slot paging, server-validated buttons and resource rendering. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class LargeFactoryClientProbe {
    private static final BlockPos CONTROLLER = new BlockPos(4, 103, 0);
    private static final BlockPos HATCH = CONTROLLER.south(2);
    private static final BlockPos PROCESS_HATCH = HATCH.east();
    private static final BlockPos STANDALONE = CONTROLLER.east(6).below();
    private static int phase, ticks;
    private static boolean done, worldBootstrapped;
    private static volatile boolean pending;
    private static volatile Throwable failure;
    private static volatile boolean retryPhase;
    private static int formationWaits;
    private static int patternWaits;
    private static int displayWaits;
    private static boolean displayMatched;
    private enum Display { OFF, STANDBY, ON }
    private static final net.minecraft.resources.ResourceLocation OVERFLOW_PROCESS =
            net.minecraft.resources.ResourceLocation.parse("ae2lt_qa:overflow_probe");
    private static final net.minecraft.resources.ResourceLocation OVERFLOW_RECIPE =
            net.minecraft.resources.ResourceLocation.parse("ae2lt_qa:overflow_demo");
    private static boolean overflowRegistered;
    private static void ensureOverflowProbeRecipe() {
        if (overflowRegistered || !Boolean.getBoolean("ae2lt.largeFactoryClientProbe")) return;
        overflowRegistered = true;
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.registerProcessCore(
                OVERFLOW_PROCESS, net.minecraft.resources.ResourceLocation.parse("minecraft:nether_star"));
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.addRecipe(OVERFLOW_PROCESS, OVERFLOW_RECIPE, b -> b
                .itemInput("minecraft:iron_ingot", 2)
                .itemInput("minecraft:gold_ingot", 2)
                .itemInput("minecraft:copper_ingot", 2)
                .itemInput("minecraft:diamond", 1)
                .itemInput("minecraft:emerald", 1)
                .itemInput("minecraft:redstone", 8)
                .itemInput("minecraft:lapis_lazuli", 8)
                .itemInput("minecraft:quartz", 4)
                .itemInput("minecraft:amethyst_shard", 4)
                .itemInput("minecraft:glowstone_dust", 6)
                .itemInput("minecraft:coal", 16)
                .itemInput("minecraft:obsidian", 2)
                .itemOutput("minecraft:iron_block", 1)
                .itemOutput("minecraft:gold_block", 1)
                .itemOutput("minecraft:copper_block", 1)
                .itemOutput("minecraft:diamond_block", 1)
                .itemOutput("minecraft:emerald_block", 1)
                .itemOutput("minecraft:redstone_block", 1)
                .energy(50_000)
                .highVoltage(3)
                .extremeHighVoltage(2));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.largeFactoryClientProbe") || done) return;
        ensureOverflowProbeRecipe();
        var mc = Minecraft.getInstance(); mc.options.pauseOnLostFocus = false;
        if (++ticks % 20 != 0 || pending) return;
        if (mc.player == null || mc.getSingleplayerServer() == null) {
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.options.save();
                mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
                return;
            }
            if (!worldBootstrapped && mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
                worldBootstrapped = true;
                var settings = new net.minecraft.world.level.LevelSettings(
                        "FactoryQA",
                        GameType.CREATIVE,
                        false,
                        net.minecraft.world.Difficulty.PEACEFUL,
                        true,
                        new net.minecraft.world.level.GameRules(),
                        net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(
                        "FactoryQA",
                        settings,
                        net.minecraft.world.level.levelgen.WorldOptions.defaultWithRandomSeed(),
                        registries -> registries.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                                .getHolderOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
                                .value().createWorldDimensions(),
                        mc.screen);
                return;
            }
            if (ticks == 200) {
                capture("factory-client-loading.png");
                com.mojang.logging.LogUtils.getLogger().info("Large factory client waiting at {}", mc.screen);
            }
            return;
        }
        try {
            if (failure != null) throw new AssertionError(failure);
            if (retryPhase) { phase--; retryPhase = false; }
            if (phase == 3 && Boolean.getBoolean("ae2lt.largeFactoryPreviewOnly")) phase = 26;
            switch (phase) {
                case 0 -> {
                    mc.getWindow().setTitle("LARGE FACTORY QA - disposable world");
                    mc.getWindow().setWindowed(1400, 1000); mc.options.guiScale().set(2); mc.resizeDisplay();
                    // Keep the automated capture window separate from interactive clients.
                    org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    mc.options.fov().set(50); mc.options.gamma().set(0.0);
                    mc.options.languageCode = "zh_cn"; mc.getLanguageManager().setSelected("zh_cn");
                    pending = true;
                    mc.reloadResourcePacks().whenComplete((unused, error) -> { if (error != null) failure = error; pending = false; });
                }
                case 1 -> server(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, mc.getSingleplayerServer());
                    level.setDayTime(6000);
                    // Rebuild the disposable fixture through physical block changes:
                    // resetting only visual properties would keep a saved formation's ownership.
                    for (var cell : LargeFactoryStructure.cells())
                        level.setBlockAndUpdate(LargeFactoryStructure.worldPosition(CONTROLLER, cell.localPosition(), Direction.NORTH),
                                Blocks.AIR.defaultBlockState());
                    for (int x = 1; x <= 8; x++) for (int z = -2; z <= 5; z++)
                        level.setBlockAndUpdate(new BlockPos(x, 101, z), Blocks.SMOOTH_STONE.defaultBlockState());
                    for (int x = 9; x <= 11; x++) for (int z = -1; z <= 1; z++)
                        level.setBlockAndUpdate(new BlockPos(x, 101, z), Blocks.SMOOTH_STONE.defaultBlockState());
                    level.setBlockAndUpdate(STANDALONE, Blocks.AIR.defaultBlockState());
                    for (var cell : LargeFactoryStructure.cells()) {
                        var part = switch (cell.role()) {
                            case CONTROLLER -> LargeFactoryComponent.CONTROLLER;
                            case FRAME -> LargeFactoryComponent.FRAME;
                            case CORE -> LargeFactoryComponent.CORE_T4;
                            case CASING, HATCH -> LargeFactoryComponent.CASING;
                            case AIR -> LargeFactoryComponent.AIR;
                        };
                        var pos = LargeFactoryStructure.worldPosition(CONTROLLER, cell.localPosition(), Direction.NORTH);
                        if (pos.equals(HATCH)) part = LargeFactoryComponent.EXPANDED_PATTERN_HATCH;
                        if (pos.equals(PROCESS_HATCH)) part = LargeFactoryComponent.PROCESS_CORE_HATCH;
                        level.setBlockAndUpdate(pos, part == LargeFactoryComponent.AIR ? Blocks.AIR.defaultBlockState() : LargeFactoryRegistration.block(part).defaultBlockState());
                    }
                    level.setBlockAndUpdate(HATCH.south(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                    level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(CONTROLLER).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.setGameMode(GameType.CREATIVE); player.getAbilities().flying = true; player.onUpdateAbilities();
                    player.getInventory().clearContent();
                    player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER)));
                    player.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.CASING)));
                    player.teleportTo(level, 4.5, 103, -2.5, Set.of(), 0, 0);
                });
                case 2 -> server(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var hatch = (LargeFactoryHatchBlockEntity) level.getBlockEntity(HATCH);
                    if (!hatch.ready()) {
                        if (++formationWaits > 15) throw new AssertionError("QA factory not ready after bounded scan wait");
                        retryPhase = true; return;
                    }
                    if (hatch.passive()) hatch.togglePassive();
                    for (int i = 0; i < 144; i++) hatch.inventory().setItemDirect(i, PatternDetailsHelper.encodeProcessingPattern(
                            List.of(new GenericStack(AEItemKey.of(Items.STONE), i + 1)), List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), (i + 1) * 2))));
                    var processHatch = (LargeFactoryAuxBlockEntity) level.getBlockEntity(PROCESS_HATCH);
                    var assemblyCore = new net.minecraft.world.item.ItemStack(
                            LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.ASSEMBLY).get());
                    var simulationCore = new net.minecraft.world.item.ItemStack(
                            LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.SIMULATION).get());
                    if (!processHatch.inventory().insertItem(0, assemblyCore.copy(), false).isEmpty())
                        throw new AssertionError("process core hatch rejected first assembly core");
                    if (processHatch.inventory().insertItem(1, assemblyCore.copy(), false).isEmpty()
                            || !processHatch.inventory().getStackInSlot(1).isEmpty())
                        throw new AssertionError("process core hatch allowed duplicate assembly core");
                    if (!processHatch.inventory().insertItem(1, simulationCore.copy(), false).isEmpty())
                        throw new AssertionError("process core hatch rejected distinct simulation core");
                    var controller = (LargeFactoryControllerBlockEntity) level.getBlockEntity(CONTROLLER);
                    controller.receiveEnergy(50_000_000, false);
                    open(CONTROLLER);
                    // The drawn console lies in the lower front frame cell. Its
                    // real block interaction must resolve the owning controller.
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.closeContainer();
                    var console = CONTROLLER.below();
                    level.getBlockState(console).useWithoutItem(level, player,
                            new net.minecraft.world.phys.BlockHitResult(console.getCenter(), Direction.NORTH, console, false));
                });
                case 3 -> {
                    assertScreen();
                    var session = currentSession();
                    var snapshot = session.snapshot;
                    if (snapshot.operationsPerTick() != LargeFactoryOperationBudget.UNLIMITED)
                        throw new AssertionError("unlimited T4 status missing");
                    if (!snapshot.formed() || snapshot.unlockedProcesses() != 2)
                        throw new AssertionError("expected formed controller with 2 unlocked process cores: " + snapshot);
                    String hint = session.structureHint().getString();
                    String expectedSummary = "2 / " + LargeFactoryProcessRegistry.processCoreCount();
                    if (hint.contains("3×3×3") || !hint.contains(expectedSummary))
                        throw new AssertionError("unexpected formed controller hint: " + hint + " expected " + expectedSummary);
                    capture("factory-controller-scale2.png"); server(() -> open(HATCH));
                }
                case 4 -> {
                    assertScreen();
                    var session = currentSession();
                    // Native pattern indexing is intentionally sliced across server ticks.
                    if (session.snapshot.entryCount() != 144) {
                        if (++patternWaits > 20) throw new AssertionError("pattern indexing did not finish: " + session.snapshot);
                        return;
                    }
                    assertPatternDisplay(0);
                    capture("factory-expanded-page1-scale2.png");
                    clickElement("mode");
                    clickElement("page");
                }
                case 5 -> {
                    var session = currentSession();
                    if (!session.snapshot.passive() || session.page() != 1 || session.snapshot.entryCount() != 144) throw new AssertionError("mode/page/status sync failed: " + session.page() + " / " + session.snapshot);
                    assertPatternDisplay(36);
                    capture("factory-expanded-page2-passive-scale2.png");
                    clickElement("entries");
                }
                case 6 -> {
                    capture("factory-expanded-entries-view-scale2.png");
                    clickElement("entries");
                    mc.options.guiScale().set(3); mc.resizeDisplay();
                }
                case 7 -> {
                    capture("factory-expanded-scale3.png");
                    mc.getWindow().setWindowed(1280, 720); mc.resizeDisplay();
                }
                case 8 -> {
                    capture("factory-expanded-720p-scale3.png");
                    mc.player.closeContainer(); mc.options.hideGui = true;
                    server(() -> {
                        // The external test power cell would obscure the factory's rear artwork.
                        mc.getSingleplayerServer().overworld().setBlockAndUpdate(HATCH.south(), Blocks.AIR.defaultBlockState());
                        showWorld(false, false, false);
                    });
                }
                case 9 -> {
                    verifyBakedModels();
                    if (!displayReady(Display.OFF)) return;
                    capture("factory-front-idle-day.png");
                    server(() -> showWorld(false, false, true));
                }
                case 10 -> {
                    assertDisplay(Display.OFF); capture("factory-front-idle-night.png");
                    server(() -> showWorld(true, false, true));
                }
                case 11 -> {
                    assertDisplay(Display.OFF); capture("factory-rear-idle-night.png");
                    server(() -> showWorld(true, false, false));
                }
                case 12 -> {
                    assertDisplay(Display.OFF); capture("factory-rear-idle-day.png");
                    server(() -> {
                        mc.getSingleplayerServer().overworld().setBlockAndUpdate(HATCH.south(),
                                AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                        showWorld(false, false, false);
                    });
                }
                case 13 -> {
                    if (!displayReady(Display.STANDBY)) return;
                    capture("factory-front-standby-day.png");
                    server(() -> showWorld(false, false, true));
                }
                case 14 -> {
                    assertDisplay(Display.STANDBY); capture("factory-front-standby-night.png");
                    server(() -> showWorld(false, true, false));
                }
                case 15 -> {
                    assertDisplay(Display.ON); capture("factory-front-active-day.png");
                    server(() -> showWorld(false, true, false));
                }
                case 16 -> {
                    assertDisplay(Display.ON); capture("factory-front-active-next.png");
                    server(() -> showWorld(false, true, true));
                }
                case 17 -> {
                    assertDisplay(Display.ON); capture("factory-front-active-night.png");
                    server(() -> showWorld(true, true, true));
                }
                case 18 -> {
                    assertDisplay(Display.ON); capture("factory-rear-active-night.png");
                    server(() -> showWorld(true, true, false));
                }
                case 19 -> {
                    assertDisplay(Display.ON); capture("factory-rear-active-day.png");
                    server(() -> {
                        keepWorking();
                        camera(-1.0, 102.5, 1.5, CONTROLLER.south().getCenter());
                    });
                }
                case 20 -> {
                    assertDisplay(Display.ON); capture("factory-side-active-day.png");
                    server(() -> {
                        keepWorking();
                        camera(4.5, 107.5, 0.5, CONTROLLER.south().getCenter());
                    });
                }
                case 21 -> {
                    assertDisplay(Display.ON); capture("factory-top-active-day.png");
                    server(() -> {
                        keepWorking();
                        camera(3.6, 102.6, -0.85, CONTROLLER.getCenter().add(0, 0.25, 0.5));
                    });
                }
                case 22 -> {
                    assertDisplay(Display.ON); capture("factory-core-active-day.png");
                    server(() -> showWorld(false, false, false));
                }
                case 23 -> {
                    if (!displayReady(Display.STANDBY)) return;
                    capture("factory-front-standby-return.png");
                }
                case 24 -> {
                    assertDisplay(Display.STANDBY); capture("factory-front-standby-next.png");
                    server(() -> mc.getSingleplayerServer().overworld().setBlockAndUpdate(HATCH.south(),
                            Blocks.AIR.defaultBlockState()));
                }
                case 25 -> {
                    if (!displayReady(Display.OFF)) return;
                    capture("factory-front-disconnected.png");
                    mc.options.hideGui = false;
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        level.setBlockAndUpdate(CONTROLLER.offset(-1, -1, 0), Blocks.AIR.defaultBlockState());
                        open(CONTROLLER);
                    });
                }
                case 26 -> {
                    if (currentSession().snapshot.formed()) throw new AssertionError("unformed UI stale");
                    capture("factory-controller-missing-frame-scale3.png");
                    mc.player.closeContainer(); mc.options.hideGui = true;
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        level.setDayTime(6000);
                        // Place all 12 unformed blocks in a clean showcase row behind STANDALONE for visual inspection.
                        LargeFactoryComponent[] showcase = {
                                LargeFactoryComponent.CONTROLLER, LargeFactoryComponent.FRAME, LargeFactoryComponent.CASING,
                                LargeFactoryComponent.CORE_T1, LargeFactoryComponent.CORE_T2, LargeFactoryComponent.CORE_T3, LargeFactoryComponent.CORE_T4,
                                LargeFactoryComponent.PATTERN_HATCH, LargeFactoryComponent.EXPANDED_PATTERN_HATCH,
                                LargeFactoryComponent.CRYSTAL_HATCH, LargeFactoryComponent.PROCESS_CORE_HATCH, LargeFactoryComponent.ENERGY_HATCH
                        };
                        for (int i = 0; i < showcase.length; i++) {
                            int x = 14 + (i % 6);
                            int y = 102 + (i / 6);
                            level.setBlockAndUpdate(new BlockPos(x, 101, 0), Blocks.SMOOTH_STONE.defaultBlockState());
                            level.setBlockAndUpdate(new BlockPos(x, y, 0), LargeFactoryRegistration.block(showcase[i]).defaultBlockState());
                        }
                        camera(17.0, 103.5, -5.2, new net.minecraft.world.phys.Vec3(17.0, 103.0, 0.5));
                    });
                }
                case 27 -> {
                    capture("factory-parts-showcase.png");
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        level.setDayTime(6000);
                        level.setBlockAndUpdate(STANDALONE, LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER).defaultBlockState());
                        camera(8.2, 103.2, -2.8, STANDALONE.getCenter());
                    });
                }
                case 28 -> {
                    capture("factory-controller-block.png");
                    mc.options.hideGui = false;
                    mc.options.guiScale().set(2); mc.resizeDisplay();
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        for (var cell : LargeFactoryStructure.cells()) {
                            if (cell.role() != LargeFactoryStructure.Role.CONTROLLER)
                                level.setBlockAndUpdate(LargeFactoryStructure.worldPosition(STANDALONE,
                                        cell.localPosition(), Direction.NORTH), Blocks.AIR.defaultBlockState());
                        }
                        open(STANDALONE);
                    });
                }
                case 29 -> {
                    assertScreen();
                    clickElement("structurePreview");
                }
                case 30 -> {
                    if (!(mc.screen instanceof com.moakiee.ae2lt.client.multiblock.MultiblockPreviewScreen))
                        throw new AssertionError("controller preview did not open the shared 3D preview");
                    capture("factory-interactive-preview.png");
                    int left = (mc.getWindow().getGuiScaledWidth() - 300) / 2;
                    int top = (mc.getWindow().getGuiScaledHeight() - 184 - 24) / 2;
                    // Click the header world-projection icon button (x in [156..168), y in [6..18)).
                    mc.screen.mouseClicked(left + 162, top + 12, 0);
                }
                case 31 -> {
                    if (!com.moakiee.ae2lt.client.multiblock.MultiblockWorldProjection.active() || mc.screen != null)
                        throw new AssertionError("projection button did not enable world rendering and close the preview");
                    capture("factory-world-projection.png");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.getInventory().clearContent(); player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(Items.DIAMOND));
                        ((LargeFactoryControllerBlockEntity) player.serverLevel().getBlockEntity(STANDALONE)).startBuild(player);
                    });
                }
                case 32 -> server(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    int frames = 0, casings = 0;
                    for (var cell : LargeFactoryStructure.cells()) {
                        var state = level.getBlockState(LargeFactoryStructure.worldPosition(STANDALONE, cell.localPosition(), Direction.NORTH));
                        if (state.is(LargeFactoryRegistration.block(LargeFactoryComponent.FRAME))) frames++;
                        if (state.is(LargeFactoryRegistration.block(LargeFactoryComponent.CASING))) casings++;
                    }
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    if (frames != 12 || casings != 13 || !player.getMainHandItem().is(Items.DIAMOND)
                            || player.getMainHandItem().getCount() != 1)
                        throw new AssertionError("creative shell build changed held item or failed: " + frames + "/" + casings);
                    var wrong = LargeFactoryStructure.worldPosition(STANDALONE, new BlockPos(0, 1, 0), Direction.NORTH);
                    level.setBlockAndUpdate(wrong, Blocks.STONE.defaultBlockState());
                });
                case 33 -> {
                    capture("factory-projection-wrong-block.png");
                    if (net.neoforged.fml.ModList.get().isLoaded("emi")) {
                        EmiPreview.open();
                    } else {
                        var type = com.moakiee.ae2lt.integration.jei.category.MultiblockStructureCategory.TYPE;
                        var field = Class.forName("com.moakiee.ae2lt.integration.jei.JeiBookmarkAccessImpl").getDeclaredField("runtime");
                        field.setAccessible(true);
                        var runtime = (mezz.jei.api.runtime.IJeiRuntime) field.get(null);
                        var recipes = runtime.getRecipeManager().createRecipeLookup(type).get()
                                .filter(r -> r.id().getPath().startsWith("large_overload_factory")).toList();
                        if (recipes.size() != 2) throw new AssertionError("JEI did not register both factory previews: " + recipes.size());
                        runtime.getRecipesGui().showRecipes(runtime.getRecipeManager().getRecipeCategory(type), recipes, List.of());
                    }
                }
                case 34 -> {
                    String viewer = net.neoforged.fml.ModList.get().isLoaded("emi") ? "emi" : "jei";
                    capture("factory-" + viewer + "-structure-page.png");
                    if (net.neoforged.fml.ModList.get().isLoaded("emi")) {
                        EmiPreview.verifyAndOpenFactoryRecipes();
                    } else {
                        verifyAndOpenJeiFactoryRecipes();
                    }
                }
                case 35 -> {
                    String viewer = net.neoforged.fml.ModList.get().isLoaded("emi") ? "emi" : "jei";
                    capture("factory-" + viewer + "-recipes-page.png");
                    if (net.neoforged.fml.ModList.get().isLoaded("emi")) {
                        EmiPreview.verifyAndOpenMultiOutputRecipe();
                    } else {
                        verifyAndOpenJeiMultiOutputRecipe();
                    }
                }
                case 36 -> {
                    String viewer = net.neoforged.fml.ModList.get().isLoaded("emi") ? "emi" : "jei";
                    capture("factory-" + viewer + "-multi-output-page.png");
                    if (net.neoforged.fml.ModList.get().isLoaded("emi")) {
                        EmiPreview.verifyAndOpenOverflowRecipe();
                    } else {
                        verifyAndOpenJeiOverflowRecipe();
                    }
                }
                case 37 -> {
                    String viewer = net.neoforged.fml.ModList.get().isLoaded("emi") ? "emi" : "jei";
                    capture("factory-" + viewer + "-overflow-page.png");
                    Files.writeString(mc.gameDirectory.toPath().resolve("factory-client-result.txt"),
                            "PASS: display disconnect, standby, animation and idle timeout, process core dedup and controller summary, controller shared interactive preview, entries view toggle, all 12 block + 9 item independent textures verified, world projection toggle and missing/wrong-block captures, creative shell build with no materials and preserved held item, two registered " + viewer + " factory previews and unified large factory single/multi/overflow recipe pages verified.\n");
                    done = true; mc.stop();
                }
            }
            phase++;
        } catch (Throwable error) {
            capture("factory-client-failure.png");
            error.printStackTrace();
            try { Files.writeString(mc.gameDirectory.toPath().resolve("factory-client-result.txt"), "FAIL at phase " + phase + ": " + error); } catch (Exception ignored) { }
            done = true; mc.stop();
        }
    }
    private static void assertScreen() {
        var mc = Minecraft.getInstance();
        if (!(mc.screen instanceof ModularUIContainerScreen) || LargeFactoryUi.session(com.lowdragmc.lowdraglib2.gui.ui.ModularUI.of(mc.screen)) == null)
            throw new AssertionError("factory screen missing: " + mc.screen + " at " + mc.player.position());
    }
    private static LargeFactoryUi.Session currentSession() {
        return LargeFactoryUi.session(com.lowdragmc.lowdraglib2.gui.ui.ModularUI.of(Minecraft.getInstance().screen));
    }
    private static void clickElement(String id) {
        var ui = com.lowdragmc.lowdraglib2.gui.ui.ModularUI.of(Minecraft.getInstance().screen);
        var el = ui.getElementById(id);
        if (el == null) throw new AssertionError("missing factory UI element: " + id);
        var click = UIEvent.create(UIEvents.MOUSE_DOWN);
        click.target = el;
        click.button = 0;
        UIEventDispatcher.dispatchEvent(click);
    }
    private static void verifyAndOpenJeiFactoryRecipes() throws ReflectiveOperationException {
        var field = Class.forName("com.moakiee.ae2lt.integration.jei.JeiBookmarkAccessImpl").getDeclaredField("runtime");
        field.setAccessible(true);
        var runtime = (mezz.jei.api.runtime.IJeiRuntime) field.get(null);
        var manager = runtime.getRecipeManager();
        var type = com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory.TYPE;
        var recipes = manager.createRecipeLookup(type).get().toList();
        if (recipes.isEmpty()) throw new AssertionError("JEI large_overload_factory has no recipes");
        var controllerItem = LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER).asItem();
        boolean hasCatalyst = manager.createRecipeCatalystLookup(type).get()
                .anyMatch(ing -> ing.getItemStack().map(s -> s.is(controllerItem)).orElse(false));
        if (!hasCatalyst) throw new AssertionError("JEI large_overload_factory missing controller catalyst");
        var assemblyCore = new net.minecraft.world.item.ItemStack(
                LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.ASSEMBLY).get());
        var focus = runtime.getJeiHelpers().getFocusFactory().createFocus(
                mezz.jei.api.recipe.RecipeIngredientRole.CATALYST,
                mezz.jei.api.constants.VanillaTypes.ITEM_STACK,
                assemblyCore);
        var focused = manager.createRecipeLookup(type).limitFocus(List.of(focus)).get().toList();
        if (focused.isEmpty()) throw new AssertionError("JEI assembly process core catalyst focus returned no factory recipes");
        runtime.getRecipesGui().show(focus);
    }
    private static void verifyAndOpenJeiMultiOutputRecipe() throws ReflectiveOperationException {
        var field = Class.forName("com.moakiee.ae2lt.integration.jei.JeiBookmarkAccessImpl").getDeclaredField("runtime");
        field.setAccessible(true);
        var runtime = (mezz.jei.api.runtime.IJeiRuntime) field.get(null);
        var manager = runtime.getRecipeManager();
        var type = com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory.TYPE;
        var multi = manager.createRecipeLookup(type).get().filter(r -> r.outputs().size() > 1).toList();
        if (multi.isEmpty()) throw new AssertionError("JEI large_overload_factory missing multi-output recipe");
        runtime.getRecipesGui().showRecipes(manager.getRecipeCategory(type), multi, List.of());
    }
    private static void verifyAndOpenJeiOverflowRecipe() throws ReflectiveOperationException {
        var field = Class.forName("com.moakiee.ae2lt.integration.jei.JeiBookmarkAccessImpl").getDeclaredField("runtime");
        field.setAccessible(true);
        var runtime = (mezz.jei.api.runtime.IJeiRuntime) field.get(null);
        var manager = runtime.getRecipeManager();
        var type = com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory.TYPE;
        var overflow = manager.createRecipeLookup(type).get()
                .filter(r -> r.sourceId().equals(OVERFLOW_RECIPE)).toList();
        if (overflow.size() != 1 || overflow.getFirst().inputs().size() != 12 || overflow.getFirst().outputs().size() != 6)
            throw new AssertionError("JEI overflow recipe mismatch: " + overflow);
        runtime.getRecipesGui().showRecipes(manager.getRecipeCategory(type), overflow, List.of());
    }
    /** Keep optional EMI method signatures out of the event subscriber's reflected methods. */
    private static final class EmiPreview {
        static void open() {
            var recipes = dev.emi.emi.api.EmiApi.getRecipeManager().getRecipes(
                    com.moakiee.ae2lt.integration.emi.AE2LTEmiPlugin.MULTIBLOCK_STRUCTURE);
            long previews = recipes.stream().filter(r -> r.getId() != null
                    && r.getId().getNamespace().equals("ae2lt") && r.getId().getPath().startsWith("/large_overload_factory")).count();
            if (previews != 2) throw new AssertionError("EMI did not register both factory previews: " + previews);
            dev.emi.emi.api.EmiApi.displayRecipe(recipes.stream().filter(r -> r.getId() != null
                    && r.getId().toString().equals("ae2lt:/large_overload_factory")).findFirst().orElseThrow());
        }
        static void verifyAndOpenFactoryRecipes() {
            var manager = dev.emi.emi.api.EmiApi.getRecipeManager();
            var cat = manager.getCategories().stream()
                    .filter(c -> c.getId().toString().equals("ae2lt:large_overload_factory"))
                    .findFirst().orElseThrow(() -> new AssertionError("EMI large_overload_factory category missing"));
            var recipes = manager.getRecipes(cat);
            if (recipes.isEmpty()) throw new AssertionError("EMI large_overload_factory has no recipes");
            var assemblyCore = dev.emi.emi.api.stack.EmiStack.of(
                    LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.ASSEMBLY).get());
            var byCore = manager.getRecipesByInput(assemblyCore).stream()
                    .filter(r -> r.getCategory().equals(cat)).toList();
            if (byCore.isEmpty()) throw new AssertionError("EMI assembly process core use-lookup returned no factory recipes");
            dev.emi.emi.api.EmiApi.displayUses(assemblyCore);
        }
        static void verifyAndOpenMultiOutputRecipe() {
            var manager = dev.emi.emi.api.EmiApi.getRecipeManager();
            var cat = manager.getCategories().stream()
                    .filter(c -> c.getId().toString().equals("ae2lt:large_overload_factory"))
                    .findFirst().orElseThrow(() -> new AssertionError("EMI large_overload_factory category missing"));
            var multi = manager.getRecipes(cat).stream().filter(r -> r.getOutputs().size() > 1).findFirst()
                    .orElseThrow(() -> new AssertionError("EMI large_overload_factory missing multi-output recipe"));
            dev.emi.emi.api.EmiApi.displayRecipe(multi);
        }
        static void verifyAndOpenOverflowRecipe() {
            var manager = dev.emi.emi.api.EmiApi.getRecipeManager();
            var cat = manager.getCategories().stream()
                    .filter(c -> c.getId().toString().equals("ae2lt:large_overload_factory"))
                    .findFirst().orElseThrow(() -> new AssertionError("EMI large_overload_factory category missing"));
            var overflow = manager.getRecipes(cat).stream()
                    .filter(r -> r.getId() != null && r.getId().getPath().contains("overflow_demo"))
                    .findFirst().orElseThrow(() -> new AssertionError("EMI large_overload_factory missing overflow probe recipe"));
            if (overflow.getDisplayHeight() <= com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory.HEIGHT)
                throw new AssertionError("EMI overflow recipe height did not expand: " + overflow.getDisplayHeight());
            dev.emi.emi.api.EmiApi.displayRecipe(overflow);
        }
    }
    private static void assertPatternDisplay(int index) {
        var slot = Minecraft.getInstance().player.containerMenu.slots.get(index);
        var details = PatternDetailsHelper.decodePattern(slot.getItem(), Minecraft.getInstance().level);
        if (!slot.isActive() || details == null || !details.getPrimaryOutput().what().wrapForDisplayOrFilter().is(Items.DIAMOND))
            throw new AssertionError("pattern slot must keep its encoded stack and display its output: " + index);
    }
    private static Display display() {
        var state = Minecraft.getInstance().level.getBlockState(CONTROLLER);
        if (!state.getValue(LargeFactoryPartBlock.FORMED))
            throw new AssertionError("display transition broke formation: " + state);
        boolean online = state.getValue(LargeFactoryControllerBlock.ONLINE);
        if (state.getValue(LargeFactoryControllerBlock.WORKING)) {
            if (!online) throw new AssertionError("offline factory is animating");
            return Display.ON;
        }
        return online ? Display.STANDBY : Display.OFF;
    }
    private static void assertDisplay(Display expected) {
        var actual = display();
        if (actual != expected) throw new AssertionError("expected " + expected + " display, got " + actual);
    }
    private static boolean displayReady(Display expected) {
        // Allow the client to rebuild the chunk after receiving a new block state.
        var actual = display();
        boolean ready = displayMatched && actual == expected;
        displayMatched = !ready && actual == expected;
        if (ready) displayWaits = 0;
        else if (++displayWaits > 10) throw new AssertionError("waiting for " + expected + ", got " + actual);
        return ready;
    }
    private static void showWorld(boolean rear, boolean working, boolean night) {
        var mc = Minecraft.getInstance();
        var level = mc.getSingleplayerServer().overworld();
        level.setDayTime(night ? 18000 : 6000);
        if (working) keepWorking();
        camera(2.1, 103.25, rear ? 6.75 : -3.75, CONTROLLER.south().getCenter());
    }
    private static void keepWorking() {
        var level = Minecraft.getInstance().getSingleplayerServer().overworld();
        ((LargeFactoryControllerBlockEntity) level.getBlockEntity(CONTROLLER)).completed();
    }
    private static void camera(double x, double y, double z, net.minecraft.world.phys.Vec3 target) {
        var mc = Minecraft.getInstance();
        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        double dx = target.x - x, dz = target.z - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(target.y - y - player.getEyeHeight(), Math.hypot(dx, dz)));
        player.teleportTo(player.serverLevel(), x, y, z, Set.of(), yaw, pitch);
    }
    private static void verifyBakedModels() throws java.io.IOException {
        var mc = Minecraft.getInstance();
        var results = new java.util.LinkedHashMap<String, Object>();
        for (var facing : Direction.Plane.HORIZONTAL) {
            var state = LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER).defaultBlockState()
                    .setValue(LargeFactoryControllerBlock.FACING, facing);
            var model = mc.getBlockRenderer().getBlockModelShaper().getBlockModel(state);
            results.put("controller_" + facing.getName(), verifyControllerFaces(model, state));
        }
        var stack = new net.minecraft.world.item.ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER));
        results.put("controller_item", verifyControllerFaces(mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0), null));
        for (var facing : Direction.Plane.HORIZONTAL) for (var display : Display.values()) {
            boolean working = display == Display.ON;
            var state = LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER).defaultBlockState()
                    .setValue(LargeFactoryControllerBlock.FACING, facing)
                    .setValue(LargeFactoryPartBlock.FORMED, true)
                    .setValue(LargeFactoryControllerBlock.ONLINE, display != Display.OFF)
                    .setValue(LargeFactoryControllerBlock.WORKING, working);
            var model = mc.getBlockRenderer().getBlockModelShaper().getBlockModel(state);
            var quads = model.getQuads(state, null, net.minecraft.util.RandomSource.create(1),
                    net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
            String prefix = "ae2lt:block/large_overload_factory/";
            String flux = prefix + (working ? "flux_active" : "flux_idle");
            var counts = new java.util.TreeMap<String, Integer>();
            var frames = new java.util.TreeMap<String, Long>();
            int brightFaces = 0;
            double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
            double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
            for (var quad : quads) {
                var sprite = quad.getSprite().contents();
                String name = sprite.name().toString();
                counts.merge(name, 1, Integer::sum);
                frames.computeIfAbsent(name, ignored -> sprite.getUniqueFrames().count());
                boolean luminous = !quad.isShade();
                if (luminous) {
                    brightFaces++;
                    if (!name.equals(flux) || display == Display.STANDBY && quad.getDirection() != facing)
                        throw new AssertionError("unexpected luminous surface: " + name + " " + quad.getDirection());
                }
                if (quad.hasAmbientOcclusion() == luminous)
                    throw new AssertionError("factory shading mismatch: " + name);
                var vertices = quad.getVertices();
                for (int vertex = 0; vertex < 4; vertex++) {
                    int offset = vertex * (vertices.length / 4);
                    if (vertices[offset + 6] != (luminous ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : 0))
                        throw new AssertionError("factory lightmap mismatch: " + name + " " + vertices[offset + 6]);
                    for (int axis = 0; axis < 3; axis++) {
                        double v = Float.intBitsToFloat(vertices[offset + axis]);
                        min[axis] = Math.min(min[axis], v); max[axis] = Math.max(max[axis], v);
                    }
                }
            }
            int expectedBright = switch (display) {
                case OFF -> 0;
                case STANDBY -> 1;
                case ON -> 221;
            };
            if (brightFaces != expectedBright) throw new AssertionError(display + " lit faces: " + brightFaces);
            if (!counts.equals(java.util.Map.of(prefix + "chassis", 488, flux, 221, prefix + "glass", 3))
                    || !frames.equals(java.util.Map.of(prefix + "chassis", 1L, flux, working ? 16L : 1L, prefix + "glass", 1L)))
                throw new AssertionError("factory layer or animation mismatch: " + counts + " " + frames);
            var a = LargeFactoryStructure.worldPosition(BlockPos.ZERO, BlockPos.ZERO, facing);
            var b = LargeFactoryStructure.worldPosition(BlockPos.ZERO, LargeFactoryStructure.MAX_CORNER, facing);
            for (int axis = 0; axis < 3; axis++) {
                var direction = Direction.Axis.values()[axis];
                if (Math.abs(min[axis] - Math.min(a.get(direction), b.get(direction))) > 0.0001
                        || Math.abs(max[axis] - Math.max(a.get(direction), b.get(direction)) - 1) > 0.0001)
                    throw new AssertionError("factory model origin/rotation mismatch: " + facing + " " + axis);
            }
            results.put(facing.getName() + "_" + display.name().toLowerCase(java.util.Locale.ROOT),
                    java.util.Map.of("quads", counts, "frames", frames, "bright", brightFaces, "min", min, "max", max));
        }
        // Verify all 12 unformed factory blocks and 9 items (8 process cores + recovery capsule) resolve independent sprites.
        for (var component : LargeFactoryComponent.values()) {
            if (component == LargeFactoryComponent.AIR || component == LargeFactoryComponent.OTHER
                    || component == LargeFactoryComponent.FIRMAMENT_CORE) continue;
            var block = LargeFactoryRegistration.block(component);
            var state = block.defaultBlockState();
            var model = mc.getBlockRenderer().getBlockModelShaper().getBlockModel(state);
            var quads = collectQuads(model, state);
            if (quads.size() != 6) throw new AssertionError("block " + component + " must have 6 faces: " + quads.size());
            var sprites = quads.stream().map(q -> q.getSprite().contents().name().toString()).toList();
            if (sprites.stream().anyMatch(s -> s.contains("missingno") || !s.startsWith("ae2lt:block/large_overload_factory/")))
                throw new AssertionError("block " + component + " sprite invalid: " + sprites);
            results.put("block_" + component.name().toLowerCase(java.util.Locale.ROOT), sprites);
        }
        for (var entry : LargeFactoryRegistration.PROCESS_CORES.entrySet()) {
            var item = entry.getValue().get();
            var itemStack = new net.minecraft.world.item.ItemStack(item);
            var model = mc.getItemRenderer().getModel(itemStack, mc.level, mc.player, 0);
            var quads = collectQuads(model, null);
            if (quads.isEmpty() || quads.stream().anyMatch(q -> !q.getSprite().contents().name().toString().startsWith("ae2lt:item/large_overload_factory/")))
                throw new AssertionError("process core item sprite invalid: " + entry.getKey());
            results.put("item_" + entry.getKey().name().toLowerCase(java.util.Locale.ROOT),
                    quads.getFirst().getSprite().contents().name().toString());
        }
        var recoveryModel = mc.getItemRenderer().getModel(new net.minecraft.world.item.ItemStack(LargeFactoryRegistration.RECOVERY.get()), mc.level, mc.player, 0);
        var recoveryQuads = collectQuads(recoveryModel, null);
        if (recoveryQuads.isEmpty() || !recoveryQuads.getFirst().getSprite().contents().name().toString().equals("ae2lt:item/large_overload_factory/recovery_capsule"))
            throw new AssertionError("recovery capsule sprite invalid");
        results.put("item_recovery_capsule", recoveryQuads.getFirst().getSprite().contents().name().toString());
        Files.writeString(mc.gameDirectory.toPath().resolve("factory-model-validation.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(results));
    }
    private static List<net.minecraft.client.renderer.block.model.BakedQuad> collectQuads(
            net.minecraft.client.resources.model.BakedModel model,
            net.minecraft.world.level.block.state.BlockState state) {
        var quads = new java.util.ArrayList<>(model.getQuads(state, null, net.minecraft.util.RandomSource.create(1),
                net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null));
        for (var side : Direction.values()) quads.addAll(model.getQuads(state, side, net.minecraft.util.RandomSource.create(1),
                net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null));
        return quads;
    }
    private static List<String> verifyControllerFaces(net.minecraft.client.resources.model.BakedModel model,
            net.minecraft.world.level.block.state.BlockState state) {
        var quads = collectQuads(model, state);
        if (quads.size() != 6) throw new AssertionError("controller must have six complete cube faces: " + quads.size());
        var sprites = quads.stream().map(q -> q.getSprite().contents().name().toString()).toList();
        if (sprites.stream().anyMatch(s -> s.contains("missingno") || s.contains("overload_processing_factory"))
                || !sprites.contains("ae2lt:block/large_overload_factory/controller_front"))
            throw new AssertionError("controller texture did not resolve: " + sprites);
        return sprites;
    }
    private static void open(BlockPos pos) {
        var mc = Minecraft.getInstance();
        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        player.teleportTo(player.serverLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + (pos.equals(HATCH) ? 2.5 : -2.5), Set.of(), 0, 0);
        LargeFactoryUi.open(player.serverLevel(), pos, player);
    }
    private static void server(Runnable action) {
        pending = true;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable error) { failure = error; } finally { pending = false; }
        });
    }
    private static void capture(String name) {
        var mc = Minecraft.getInstance(); Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), ignored -> { });
    }
}
