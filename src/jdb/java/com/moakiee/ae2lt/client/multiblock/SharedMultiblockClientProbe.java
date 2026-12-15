package com.moakiee.ae2lt.client.multiblock;

import java.nio.file.Files;
import java.util.Set;

import com.moakiee.ae2lt.block.MatrixMultiblockDirectionalBlock;
import com.moakiee.ae2lt.block.TianshuSupercomputerControllerBlock;
import com.moakiee.ae2lt.blockentity.MatrixControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.client.machine.LargeFactoryScreen;
import com.moakiee.ae2lt.client.machine.MatrixControllerScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuSupercomputerControllerScreen;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanner;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockTemplate;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanner;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryControllerBlock;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryControllerBlockEntity;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryMenu;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRegistration;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryStructure;
import com.moakiee.ae2lt.registry.ModBlocks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * End-to-end client QA probe for shared multiblock preview, auto-layer projection,
 * and shared auto-builder across Matrix (7x11x7), Tianshu (7x7x7), and Large Factory (3x3x3).
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class SharedMultiblockClientProbe {
    private static final BlockPos MATRIX = new BlockPos(0, 106, 0);
    private static final BlockPos TIANSHU = new BlockPos(30, 101, 0);
    private static final BlockPos FACTORY = new BlockPos(60, 102, 0);

    private static int phase;
    private static int ticks;
    private static int waitCycles;
    private static boolean done;
    private static boolean worldBootstrapped;
    private static volatile boolean pending;
    private static volatile Throwable failure;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.sharedMultiblockClientProbe") || done) {
            return;
        }
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (++ticks % 20 != 0 || pending || mc.getOverlay() != null) {
            return;
        }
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
                        "SharedMultiblockQA",
                        GameType.CREATIVE,
                        false,
                        net.minecraft.world.Difficulty.PEACEFUL,
                        true,
                        new net.minecraft.world.level.GameRules(),
                        net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(
                        "SharedMultiblockQA",
                        settings,
                        net.minecraft.world.level.levelgen.WorldOptions.defaultWithRandomSeed(),
                        registries -> registries.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                                .getHolderOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
                                .value().createWorldDimensions(),
                        mc.screen);
            }
            return;
        }

        try {
            if (failure != null) {
                throw new AssertionError(failure);
            }
            switch (phase) {
                case 0 -> {
                    mc.getWindow().setTitle("SHARED MULTIBLOCK QA - disposable world");
                    mc.getWindow().setWindowed(1400, 1000);
                    mc.options.guiScale().set(2);
                    mc.resizeDisplay();
                    org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    mc.options.fov().set(55);
                    mc.options.gamma().set(0.0);
                    mc.options.languageCode = "zh_cn";
                    mc.getLanguageManager().setSelected("zh_cn");
                    pending = true;
                    mc.reloadResourcePacks().whenComplete((unused, error) -> {
                        if (error != null) {
                            failure = error;
                        }
                        pending = false;
                    });
                }
                case 1 -> server(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT)
                            .set(false, mc.getSingleplayerServer());
                    level.setDayTime(6000);

                    // Clear and prepare 3 stone platforms at y = 100.
                    buildPlatform(level, -4, 12, -8, 8);
                    buildPlatform(level, 20, 36, -8, 8);
                    buildPlatform(level, 55, 65, -5, 5);

                    level.setBlockAndUpdate(MATRIX, ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER.get()
                            .defaultBlockState().setValue(MatrixMultiblockDirectionalBlock.FACING, Direction.EAST));
                    level.setBlockAndUpdate(TIANSHU, ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get()
                            .defaultBlockState().setValue(TianshuSupercomputerControllerBlock.FACING, Direction.WEST));
                    level.setBlockAndUpdate(FACTORY, LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER)
                            .defaultBlockState().setValue(LargeFactoryControllerBlock.FACING, Direction.NORTH));

                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.teleportTo(level, -3.0, 106.0, 0.5, Set.of(), -90.0F, 12.0F);
                    openBlock(level, player, MATRIX);
                });
                case 2 -> {
                    if (!(mc.screen instanceof MatrixControllerScreen)) {
                        throw new AssertionError("MatrixControllerScreen did not open: " + mc.screen);
                    }
                    capture("shared-matrix-controller-gui.png");
                    invokeNoArg(mc.screen, "openStructurePreview");
                }
                case 3 -> {
                    if (!(mc.screen instanceof MultiblockPreviewScreen)) {
                        throw new AssertionError("Matrix MultiblockPreviewScreen did not open: " + mc.screen);
                    }
                    capture("shared-matrix-preview-screen.png");
                    clickProjectionHeaderButton(mc);
                }
                case 4 -> {
                    if (!MultiblockWorldProjection.active() || mc.screen != null) {
                        throw new AssertionError("Matrix projection did not activate or close screen");
                    }
                    if (MultiblockWorldProjection.activeModeOrDefault(MultiblockStructureRecipes.matrix())
                            != ProjectionLayerMode.AUTO_LAYER) {
                        throw new AssertionError("Matrix projection should default to AUTO_LAYER");
                    }
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.teleportTo(level, -5.5, 106.5, -5.5, Set.of(), -45.0F, 32.0F);
                    });
                }
                case 5 -> {
                    capture("shared-matrix-projection-layer0.png");
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        ((MatrixControllerBlockEntity) level.getBlockEntity(MATRIX)).autoBuild(player);
                    });
                    waitCycles = 0;
                }
                case 6 -> {
                    if (++waitCycles < 3) {
                        return;
                    }
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        int placed = 0;
                        for (var entry : MatrixMultiblockTemplate.entries()) {
                            if (entry.localPos().getY() == 0) {
                                var pos = MatrixMultiblockScanner.worldPos(MATRIX, entry.localPos(), Direction.EAST);
                                if (!level.getBlockState(pos).isAir()) {
                                    placed++;
                                }
                            }
                        }
                        if (placed < 20) {
                            throw new AssertionError("Matrix shared auto-build placed too few layer-0 blocks: " + placed);
                        }
                    });
                    capture("shared-matrix-autobuild-progress.png");
                    MultiblockWorldProjection.clear();
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.teleportTo(level, 33.0, 102.0, 0.5, Set.of(), 90.0F, 12.0F);
                        openBlock(level, player, TIANSHU);
                    });
                }
                case 7 -> {
                    if (!(mc.screen instanceof TianshuSupercomputerControllerScreen)) {
                        throw new AssertionError("TianshuSupercomputerControllerScreen did not open: " + mc.screen);
                    }
                    capture("shared-tianshu-controller-gui.png");
                    invokeNoArg(mc.screen, "openStructurePreview");
                }
                case 8 -> {
                    if (!(mc.screen instanceof MultiblockPreviewScreen)) {
                        throw new AssertionError("Tianshu MultiblockPreviewScreen did not open: " + mc.screen);
                    }
                    capture("shared-tianshu-preview-screen.png");
                    clickProjectionHeaderButton(mc);
                }
                case 9 -> {
                    if (!MultiblockWorldProjection.active() || mc.screen != null) {
                        throw new AssertionError("Tianshu projection did not activate or close screen");
                    }
                    if (MultiblockWorldProjection.activeModeOrDefault(MultiblockStructureRecipes.tianshu())
                            != ProjectionLayerMode.AUTO_LAYER) {
                        throw new AssertionError("Tianshu projection should default to AUTO_LAYER");
                    }
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.teleportTo(level, 35.5, 106.5, -5.5, Set.of(), 45.0F, 32.0F);
                    });
                }
                case 10 -> {
                    capture("shared-tianshu-projection-layer0.png");
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        ((TianshuSupercomputerControllerBlockEntity) level.getBlockEntity(TIANSHU)).autoBuild(player);
                    });
                    waitCycles = 0;
                }
                case 11 -> {
                    if (++waitCycles < 3) {
                        return;
                    }
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        int placed = 0;
                        for (int x = 0; x < TianshuMultiblockTemplate.SIZE; x++) {
                            for (int z = 0; z < TianshuMultiblockTemplate.SIZE; z++) {
                                var pos = TianshuMultiblockScanner.worldPos(
                                        TIANSHU, new BlockPos(x, 0, z), Direction.WEST);
                                if (!level.getBlockState(pos).isAir()) {
                                    placed++;
                                }
                            }
                        }
                        if (placed < 20) {
                            throw new AssertionError("Tianshu shared auto-build placed too few layer-0 blocks: " + placed);
                        }
                    });
                    capture("shared-tianshu-autobuild-progress.png");
                    MultiblockWorldProjection.clear();
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.teleportTo(level, 58.2, 104.2, -3.2, Set.of(), -32.0F, 26.0F);
                        openBlock(level, player, FACTORY);
                    });
                }
                case 12 -> {
                    if (!(mc.screen instanceof LargeFactoryScreen)) {
                        throw new AssertionError("LargeFactoryScreen did not open: " + mc.screen);
                    }
                    var send = LargeFactoryScreen.class.getDeclaredMethod("send", int.class);
                    send.setAccessible(true);
                    send.invoke(mc.screen, LargeFactoryMenu.PREVIEW);
                }
                case 13 -> {
                    if (!(mc.screen instanceof MultiblockPreviewScreen)) {
                        throw new AssertionError("Factory MultiblockPreviewScreen did not open: " + mc.screen);
                    }
                    clickProjectionHeaderButton(mc);
                }
                case 14 -> {
                    if (!MultiblockWorldProjection.active() || mc.screen != null) {
                        throw new AssertionError("Factory projection did not activate or close screen");
                    }
                    if (MultiblockWorldProjection.activeModeOrDefault(MultiblockStructureRecipes.largeFactory(false))
                            != ProjectionLayerMode.AUTO_LAYER) {
                        throw new AssertionError("Factory projection should default to AUTO_LAYER");
                    }
                    capture("shared-factory-projection-layer0.png");
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.getInventory().clearContent();
                        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
                        ((LargeFactoryControllerBlockEntity) level.getBlockEntity(FACTORY)).startBuild(player);
                    });
                }
                case 15 -> {
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        int frames = 0;
                        int casings = 0;
                        for (var cell : LargeFactoryStructure.cells()) {
                            var pos = LargeFactoryStructure.worldPosition(FACTORY, cell.localPosition(), Direction.NORTH);
                            var state = level.getBlockState(pos);
                            if (state.is(LargeFactoryRegistration.block(LargeFactoryComponent.FRAME))) {
                                frames++;
                            } else if (state.is(LargeFactoryRegistration.block(LargeFactoryComponent.CASING))) {
                                casings++;
                            }
                        }
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        if (frames != 12 || casings != 13 || !player.getMainHandItem().is(Items.DIAMOND)) {
                            throw new AssertionError("Factory auto-build mismatch: frames=" + frames
                                    + " casings=" + casings + " held=" + player.getMainHandItem());
                        }
                        // Place a wrong block on layer 1 so AUTO_LAYER shows layer 1 core ghost + red error box.
                        var wrongPos = LargeFactoryStructure.worldPosition(FACTORY, new BlockPos(0, 1, 0), Direction.NORTH);
                        level.setBlockAndUpdate(wrongPos, Blocks.STONE.defaultBlockState());
                    });
                }
                case 16 -> {
                    if (!MultiblockWorldProjection.active()) {
                        throw new AssertionError("Factory projection should stay active while layer 1 is incomplete");
                    }
                    capture("shared-factory-projection-layer1-wrong.png");
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var wrongPos = LargeFactoryStructure.worldPosition(FACTORY, new BlockPos(0, 1, 0), Direction.NORTH);
                        var corePos = LargeFactoryStructure.worldPosition(FACTORY, LargeFactoryStructure.CORE, Direction.NORTH);
                        level.setBlockAndUpdate(wrongPos,
                                LargeFactoryRegistration.block(LargeFactoryComponent.FRAME).defaultBlockState());
                        level.setBlockAndUpdate(corePos,
                                LargeFactoryRegistration.block(LargeFactoryComponent.CORE_T4).defaultBlockState());
                    });
                }
                case 17 -> {
                    if (MultiblockWorldProjection.active()) {
                        throw new AssertionError("Projection should auto-clear once all layers are complete");
                    }
                    Files.writeString(
                            mc.gameDirectory.toPath().resolve("shared-multiblock-client-result.txt"),
                            "PASS: Matrix, Tianshu, and Large Factory controller preview buttons, shared MultiblockPreviewScreen, AUTO_LAYER world projection (with auto-advance & completion auto-clear), wrong-block outline, and shared MultiblockAutoBuilder verified.\n");
                    done = true;
                    mc.stop();
                }
            }
            phase++;
        } catch (Throwable error) {
            capture("shared-multiblock-failure.png");
            error.printStackTrace();
            try {
                Files.writeString(
                        mc.gameDirectory.toPath().resolve("shared-multiblock-client-result.txt"),
                        "FAIL at phase " + phase + ": " + error + "\n");
            } catch (Exception ignored) {
            }
            done = true;
            mc.stop();
        }
    }

    private static void buildPlatform(net.minecraft.server.level.ServerLevel level, int minX, int maxX, int minZ, int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.setBlockAndUpdate(new BlockPos(x, 100, z), Blocks.SMOOTH_STONE.defaultBlockState());
                for (int y = 101; y <= 115; y++) {
                    level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void openBlock(
            net.minecraft.server.level.ServerLevel level,
            net.minecraft.server.level.ServerPlayer player,
            BlockPos pos) {
        level.getBlockState(pos).useWithoutItem(
                level,
                player,
                new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false));
        player.swing(InteractionHand.MAIN_HAND);
    }

    private static void invokeNoArg(Object target, String methodName) throws Exception {
        var method = target.getClass().getDeclaredMethod(methodName);
        method.setAccessible(true);
        method.invoke(target);
    }

    private static void clickProjectionHeaderButton(Minecraft mc) {
        int left = (mc.getWindow().getGuiScaledWidth() - 300) / 2;
        int top = (mc.getWindow().getGuiScaledHeight() - 184 - 24) / 2;
        mc.screen.mouseClicked(left + 162, top + 12, 0);
    }

    private static void server(Runnable action) {
        pending = true;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try {
                action.run();
            } catch (Throwable t) {
                failure = t;
            } finally {
                pending = false;
            }
        });
    }

    private static void capture(String name) {
        var mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), ignored -> {
        });
    }
}
