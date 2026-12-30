package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.client.ArcClientState;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket;
import com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import com.moakiee.ae2lt.integration.jei.category.ArcProcessingCategory;
import com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines;
import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipes;
import com.moakiee.ae2lt.client.machine.LargeFactoryScreen;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryAuxBlockEntity;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRegistration;
import com.mojang.logging.LogUtils;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Opt-in runClient probe, isolated by the Gradle run directory. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class ArcViewerClientProbe {
    private static int phase, ticks;
    private static boolean opened, done;
    private static volatile BlockPos target;
    private static volatile boolean coreRemoved;
    private static String original;
    private static Path script;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.arcClientProbe") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (++ticks > 1600) throw new AssertionError("Timeout phase " + phase + " screen " + mc.screen);
            if (mc.getOverlay() != null) return;
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.options.save();
                mc.setScreen(new TitleScreen());
                return;
            }
            if (!opened && mc.screen instanceof TitleScreen) {
                opened = true;
                mc.getWindow().setWindowed(1280, 800);
                mc.options.guiScale().set(2);
                mc.options.pauseOnLostFocus = false;
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                mc.resizeDisplay();
                var settings = new net.minecraft.world.level.LevelSettings("ArcQA", GameType.CREATIVE, false,
                        net.minecraft.world.Difficulty.PEACEFUL, true, new net.minecraft.world.level.GameRules(),
                        net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel("ArcQA-" + System.currentTimeMillis(), settings,
                        net.minecraft.world.level.levelgen.WorldOptions.defaultWithRandomSeed(),
                        regs -> regs.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                                .getHolderOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
                                .value().createWorldDimensions(), mc.screen);
                return;
            }
            if (mc.player == null || mc.level == null || ticks % 20 != 0) return;
            var manager = mc.level.getRecipeManager();
            boolean emi = ModList.get().isLoaded("emi");
            switch (phase) {
                case 0 -> {
                    if (mc.screen != null) return;
                    var server = mc.getSingleplayerServer();
                    var id = mc.player.getUUID();
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayer(id);
                        var pos = player.blockPosition().above().south(3);
                        player.serverLevel().setBlockAndUpdate(pos, ArcRegistration.CELESTIAL_BLANK.get().defaultBlockState());
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                                new ItemStack(ArcRegistration.ARC_ANALYZER.get()));
                        target = pos;
                    });
                }
                case 1 -> {
                    if (target == null) return;
                    mc.player.setYRot(0);
                    mc.player.setXRot(2);
                    PacketDistributor.sendToServer(new ArcAnalyzerQueryPacket(target));
                }
                case 2 -> {
                    var snapshot = ArcClientState.getAnalyzerSnapshot(mc.level.getGameTime());
                    if (snapshot == null || snapshot.targetHint() == null) {
                        PacketDistributor.sendToServer(new ArcAnalyzerQueryPacket(target));
                        return;
                    }
                    var hint = snapshot.targetHint();
                    if (!hint.state().equals("cold") || !hint.ranges().equals("4–8")) throw new AssertionError(hint);
                    capture(mc, "arc-hud");
                }
                case 3 -> {
                    var server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        var level = server.overworld();
                        level.setBlockAndUpdate(target, ArcRegistration.ARC_STAND.get().defaultBlockState());
                        var stand = (com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity) level.getBlockEntity(target);
                        stand.replace(new ItemStack(Items.GOLD_INGOT), true);
                        stand.sync();
                    });
                    mc.player.setXRot(7);
                }
                case 4 -> {
                    var snapshot = ArcClientState.getAnalyzerSnapshot(mc.level.getGameTime());
                    if (snapshot == null || snapshot.standHint() == null) {
                        PacketDistributor.sendToServer(new ArcAnalyzerQueryPacket(target));
                        return;
                    }
                    var hint = snapshot.standHint();
                    if (!hint.finished() || !hint.itemKey().equals(Items.GOLD_INGOT.getDescriptionId()))
                        throw new AssertionError(hint);
                    capture(mc, "arc-stand");
                }
                case 5, 8 -> {
                    var expected = expectedOrders(phase == 5);
                    var catalog = ArcRecipeIndex.display(manager);
                    var published = catalog.orders().stream().map(order -> order.id()).sorted().toList();
                    var views = LargeFactoryDisplayRecipes.collect(manager).stream()
                            .filter(v -> v.processId().equals(ArcFactoryOrders.PROCESS)).toList();
                    var displayed = views.stream().map(view -> view.sourceId()).sorted().toList();
                    if (!published.equals(expected) || !displayed.equals(expected)
                            || !(emi ? Emi.verify(expected) : verifyJei(expected))) {
                        if (ticks % 100 == 0) LogUtils.getLogger().info("Arc QA waiting for {} orders, catalog {}, views {}",
                                expected, published, displayed);
                        return;
                    }
                    for (var recipe : catalog.all()) {
                        if (recipe.program().noFactory() && !recipe.factory().warning().isEmpty())
                            throw new AssertionError("Disabled factory warned: " + recipe.id());
                        if (recipe.id().getPath().startsWith("arc_test/") && !recipe.program().scripted()
                                && (!recipe.program().factory().isEmpty() || recipe.factory().orders().size() != 1
                                || !recipe.factory().warning().isEmpty()))
                            throw new AssertionError("Invalid automatic factory publication: " + recipe.id());
                    }
                    if (views.stream().anyMatch(v -> !v.requiredCore().is(ArcRegistration.ARC_PROCESS_CORE.get())))
                        throw new AssertionError("Missing process core");
                    LogUtils.getLogger().info("Arc QA {} verified {} orders and {} world pages", emi ? "EMI" : "JEI",
                            expected.size(), ArcProcessingDisplayLines.pages(manager).size());
                }
                case 6 -> capture(mc, "arc-recipe");
                case 7 -> {
                    mc.setScreen(null);
                    script = mc.gameDirectory.toPath().resolve("kubejs/server_scripts/arc-processing.js");
                    original = Files.readString(script);
                    int from = original.indexOf(".factory(");
                    int to = original.indexOf(".onCommit(", from);
                    Files.writeString(script, original.substring(0, from) + ".no_factory()\n        " + original.substring(to));
                    mc.player.connection.sendCommand("reload");
                }
                case 9 -> {
                    mc.setScreen(null);
                    var server = mc.getSingleplayerServer();
                    var id = mc.player.getUUID();
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayer(id);
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        var level = player.serverLevel();
                        var hatch = LargeFactoryRegistration.block(LargeFactoryComponent.PROCESS_CORE_HATCH);
                        level.setBlockAndUpdate(target, hatch.defaultBlockState());
                        var be = (LargeFactoryAuxBlockEntity) level.getBlockEntity(target);
                        be.inventory().insertItem(0, new ItemStack(ArcRegistration.ARC_PROCESS_CORE.get()), false);
                    });
                }
                case 10 -> {
                    if (!(mc.level.getBlockEntity(target) instanceof LargeFactoryAuxBlockEntity)
                            || !mc.player.getMainHandItem().isEmpty()) return;
                    var hit = new net.minecraft.world.phys.BlockHitResult(target.getCenter().add(0, 0, -0.5),
                            net.minecraft.core.Direction.NORTH, target, false);
                    mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                }
                case 11 -> {
                    if (!(mc.screen instanceof LargeFactoryScreen screen)) return;
                    var slot = screen.getMenu().getSlot(0);
                    if (!slot.getItem().is(ArcRegistration.ARC_PROCESS_CORE.get())) return;
                    capture(mc, "arc-core");
                    int x = screen.getGuiLeft() + slot.x + 8, y = screen.getGuiTop() + slot.y + 8;
                    screen.mouseClicked(x, y, 0);
                    screen.mouseReleased(x, y, 0);
                }
                case 12 -> {
                    var menu = mc.player.containerMenu;
                    if (!menu.getCarried().is(ArcRegistration.ARC_PROCESS_CORE.get()) || menu.getSlot(0).hasItem()) return;
                    var server = mc.getSingleplayerServer();
                    var id = mc.player.getUUID();
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayer(id);
                        var be = (LargeFactoryAuxBlockEntity) player.serverLevel().getBlockEntity(target);
                        coreRemoved = be.inventory().getStackInSlot(0).isEmpty()
                                && player.containerMenu.getCarried().is(ArcRegistration.ARC_PROCESS_CORE.get());
                    });
                }
                case 13 -> {
                    if (!coreRemoved) throw new AssertionError("Server rejected core removal");
                    mc.player.closeContainer();
                    LogUtils.getLogger().info("Arc QA PASS");
                    stop(mc);
                }
            }
            LogUtils.getLogger().info("Arc QA phase {} finished", phase++);
            ticks = 0;
        } catch (Throwable t) {
            LogUtils.getLogger().error("Arc QA FAILED at phase " + phase, t);
            stop(mc);
        }
    }

    private static void stop(Minecraft mc) {
        done = true;
        try {
            if (original != null) Files.writeString(script, original);
        } catch (Exception e) {
            LogUtils.getLogger().error("Cannot restore QA script", e);
        }
        mc.stop();
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static List<ItemStack> products() {
        return List.of(new ItemStack(ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get()),
                new ItemStack(ArcRegistration.SCORCHED_CELESTIAL_BLANK.get()), new ItemStack(Items.GOLD_INGOT),
                new ItemStack(Items.IRON_BLOCK));
    }

    private static List<ResourceLocation> expectedOrders(boolean withScript) {
        var paths = new ArrayList<>(List.of("arc_processing/ionized_alloy/0", "arc_processing/phase_crystal/0",
                "arc_processing/phase_core/0", "arc_processing/firmament_arc_core/0", "arc_processing/celestial_singularity_core/0",
                "arc_test/stand/0", "arc_test/chunk/0", "arc_test/second/0"));
        if (withScript) {
            paths.add("script/arc/minecraft/polished_diorite/0");
            paths.add("script/arc/minecraft/polished_diorite/1");
        }
        return paths.stream().map(path -> ResourceLocation.parse("ae2lt:arc_order/ae2lt/" + path)).sorted().toList();
    }

    private static boolean verifyJei(List<ResourceLocation> expected) {
        var runtime = mezz.jei.common.Internal.getJeiRuntime();
        if (runtime == null) return false;
        var manager = runtime.getRecipeManager();
        var orders = manager.createRecipeLookup(LargeOverloadFactoryCategory.TYPE).get()
                .filter(view -> view.processId().equals(ArcFactoryOrders.PROCESS))
                .map(view -> view.sourceId()).sorted().toList();
        if (!orders.equals(expected)) return false;
        for (var output : products()) {
            var focus = runtime.getJeiHelpers().getFocusFactory().createFocus(
                    RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, output);
            var pages = manager.createRecipeLookup(ArcProcessingCategory.TYPE).limitFocus(List.of(focus)).get().toList();
            if (pages.isEmpty()) throw new AssertionError("Missing JEI result " + output);
            if (pages.stream().anyMatch(page -> page.input().is(net.minecraft.world.level.block.Blocks.POLISHED_DIORITE.asItem())))
                throw new AssertionError("Script published a world recipe");
            if (output.is(Items.GOLD_INGOT)) runtime.getRecipesGui().showRecipes(
                    manager.getRecipeCategory(ArcProcessingCategory.TYPE), pages, List.of(focus));
        }
        return true;
    }

    private static final class Emi {
        static boolean verify(List<ResourceLocation> expected) {
            var manager = dev.emi.emi.api.EmiApi.getRecipeManager();
            String prefix = "/large_factory_recipe/ae2lt/arc_processing/";
            var orders = manager.getRecipes().stream().map(recipe -> recipe.getId())
                    .filter(id -> id != null && id.getPath().startsWith(prefix)).sorted().toList();
            var expectedIds = expected.stream().map(id -> id.withPrefix(prefix + id.getNamespace() + "/")).toList();
            if (!orders.equals(expectedIds)) return false;
            for (var output : products()) {
                var recipes = manager.getRecipesByOutput(dev.emi.emi.api.stack.EmiStack.of(output)).stream()
                        .filter(r -> r.getId() != null && r.getId().getPath().startsWith("/arc/")).toList();
                if (recipes.isEmpty()) throw new AssertionError("Missing EMI result " + output);
                if (output.is(Items.GOLD_INGOT)) dev.emi.emi.api.EmiApi.displayRecipe(recipes.getFirst());
            }
            return true;
        }
    }
}
