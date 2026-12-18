package com.moakiee.ae2lt.debug;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.moakiee.ae2lt.integration.jei.category.MultiblockStructureCategory;
import com.moakiee.ae2lt.integration.jei.multiblock.InteractiveMultiblockWidget;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import mezz.jei.common.Internal;
import mezz.jei.gui.recipes.RecipeGuiLogic;
import mezz.jei.gui.recipes.RecipeLayoutWithButtons;
import mezz.jei.gui.recipes.RecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/** Verifies the transformed JEI layout, cache, widget and side-button geometry. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class JeiMultiblockLayoutClientProbe {
    private static int ticks;
    private static boolean done;
    private static InteractiveMultiblockWidget sceneWidget;
    private static boolean sceneChecked;
    private static Throwable sceneFailure;
    private static int cleanFrames;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done
                || !Boolean.getBoolean("ae2lt.multiblockLayoutProbe")) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (mc.player == null) return;
        if (++ticks < 100) return;
        try {
            if (ticks > 100) {
                if (!sceneChecked) return;
                if (sceneFailure != null) {
                    sceneFailure.printStackTrace();
                    throw new AssertionError("LDLib scene probe", sceneFailure);
                }
                if (cleanFrames < 2) return;
                var screenshotPath = Path.of("screenshots/multiblock-layout-verified.png");
                Files.createDirectories(screenshotPath.getParent());
                try (var screenshot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    screenshot.writeToFile(screenshotPath);
                }
                Files.writeString(Path.of("multiblock-layout-result.txt"),
                        "PASS: real JEI mixin; growth/shrink/minimum; cache reuse/invalidation; widget, transfer and bookmark geometry; LDLib nonzero projection, visible framebuffer pixels, rotation, zoom, pan, shell/layer world visibility.\n");
                done = true;
                mc.setScreen(null);
                mc.stop();
                return;
            }
            var gui = (RecipesGui) Internal.getJeiRuntime().getRecipesGui();
            gui.showTypes(List.of(MultiblockStructureCategory.TYPE));
            var logic = (RecipeGuiLogic) field(gui, "logic");
            var category = (MultiblockStructureCategory) logic.getSelectedRecipeCategory();
            var small = verify(logic, category, 210);
            require(logic.getVisibleRecipeLayoutsWithButtons(210, 10, null).get(0).recipeLayout()
                    == small.recipeLayout(), "unchanged dimensions must retain the cache");
            var tall = verify(logic, category, 410);
            require(tall.recipeLayout() != small.recipeLayout(), "height increase must replace the cache");
            require(small.recipeLayout().getRect().getHeight() == 184,
                    "existing layout bounds must remain frozen after category growth");
            var shrunk = verify(logic, category, 250);
            require(shrunk.recipeLayout() != tall.recipeLayout(), "height decrease must replace the cache");
            verify(logic, category, 100);
            // Let JEI rebuild from the actual screen's available area before rendering.
            gui.resize(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 10, 10);
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.writeString(Path.of("multiblock-layout-result.txt"), "FAIL: " + failure
                    + (sceneFailure == null ? "" : "\nScene cause: " + sceneFailure)); }
            catch (Exception ignored) { }
            done = true;
            mc.setScreen(null);
            mc.stop();
        }
    }

    @SubscribeEvent
    public static void render(net.minecraftforge.client.event.ScreenEvent.Render.Post event) {
        if (!Boolean.getBoolean("ae2lt.multiblockLayoutProbe") || done
                || ticks < 100 || sceneWidget == null || !(event.getScreen() instanceof RecipesGui)) return;
        if (sceneChecked) {
            cleanFrames++;
            return;
        }
        var graphics = event.getGuiGraphics();
        graphics.pose().pushPose();
        try {
            var layouts = field(event.getScreen(), "layouts");
            var rendered = (List<?>) field(layouts, "recipeLayoutsWithButtons");
            require(!rendered.isEmpty(), "JEI must render a structure layout");
            var recipeLayout = ((RecipeLayoutWithButtons<?>) rendered.get(0)).recipeLayout();
            var widgets = (List<?>) field(recipeLayout, "allWidgets");
            sceneWidget = (InteractiveMultiblockWidget) widgets.stream()
                    .filter(InteractiveMultiblockWidget.class::isInstance).findFirst().orElseThrow();
            graphics.pose().translate(recipeLayout.getRect().getX(), recipeLayout.getRect().getY(), 0);
            var preview = (InteractiveMultiblockPreview) field(sceneWidget, "preview");
            var camera = field(preview, "camera");
            var adapter = field(camera, "scene");
            var scene = (SceneWidget) field(adapter, "scene");
            var recipe = (MultiblockStructureRecipe) field(preview, "recipe");
            require(scene.getRenderer() != null, "LDLib renderer must initialize on the client");
            require(Float.isFinite(scene.getRange()) && scene.getRange() > 0,
                    "orthographic projection must have a positive range");
            double diameter = Math.sqrt(recipe.sizeX() * recipe.sizeX()
                    + recipe.sizeY() * recipe.sizeY() + recipe.sizeZ() * recipe.sizeZ());
            var view = field(preview, "view");
            double aspect = ((int) field(view, "w") - 2.0)
                    / ((int) field(view, "h") - 2.0);
            double horizontalRange = 2 * scene.getRange() * scene.getZoom();
            require(horizontalRange >= diameter && horizontalRange / aspect >= diameter,
                    "default camera must fit the complete structure in both viewport dimensions");
            double mouseX = (int) field(view, "x") + (int) field(view, "w") / 2.0;
            double mouseY = (int) field(view, "y") + (int) field(view, "h") / 2.0;
            preview.drawWidget(graphics, mouseX, mouseY);
            graphics.flush();
            requireVisibleStructure(graphics, view, recipeLayout.getRect().getX(), recipeLayout.getRect().getY());
            float yaw = scene.getRotationPitch();
            float pitch = scene.getRotationYaw();
            require(preview.handleMouseDragged(mouseX, mouseY, 0, 12, 7), "viewport rotation event");
            require(Math.abs(scene.getRotationPitch() - yaw - 12 * 0.8F) < 0.001F, "LDLib azimuth mapping");
            require(Math.abs(scene.getRotationYaw() - pitch - 7 * 0.8F) < 0.001F, "LDLib elevation mapping");
            float zoom = scene.getZoom();
            require(preview.handleMouseScrolled(mouseX, mouseY, 0, 1), "viewport zoom event");
            require(scene.getZoom() < zoom, "scroll must zoom in");
            var center = new org.joml.Vector3f(scene.getCenter());
            require(preview.handleMouseDragged(mouseX, mouseY, 2, 10, 5), "viewport pan event");
            require(center.distanceSquared(scene.getCenter()) > 0, "pan must move the camera center");
            click(preview, field(preview, "shell"));
            require((boolean) field(preview, "hideShell"), "hide-shell control must toggle");
            preview.drawWidget(graphics, mouseX, mouseY);
            int shells = 0;
            for (var cell : recipe.cells()) {
                if (cell.state().isAir()) continue;
                require(scene.getDummyWorld().getBlockState(cell.localPos()).isAir() == cell.shell(),
                        "hidden shells must be absent from the picking world");
                if (cell.shell()) shells++;
            }
            require(shells > 0, "probe recipe must exercise shell hiding");
            click(preview, field(preview, "shell"));
            click(preview, field(field(preview, "layout"), "modeUpTo"));
            preview.drawWidget(graphics, mouseX, mouseY);
            int layer = (int) field(preview, "layer");
            for (var cell : recipe.cells()) {
                if (cell.state().isAir()) continue;
                require(scene.getDummyWorld().getBlockState(cell.localPos()).isAir()
                                == (cell.localPos().getY() > layer),
                        "layer filtering must also update the picking world");
            }
            var rail = field(preview, "rail");
            require(preview.handleMouseScrolled((int) field(rail, "x") + 2,
                    (int) field(rail, "y") + 2, 0, -1), "layer scroll event");
            require((int) field(preview, "layer") == layer - 1, "scroll must select the previous layer");
            preview.drawWidget(graphics, mouseX, mouseY);
        } catch (Throwable failure) {
            sceneFailure = failure;
            failure.printStackTrace();
            try {
                Files.writeString(Path.of("multiblock-layout-result.txt"),
                        "FAIL: " + failure + "\n" + java.util.Arrays.toString(failure.getStackTrace()) + "\n");
            } catch (Exception reportFailure) {
                failure.addSuppressed(reportFailure);
            }
        } finally {
            graphics.pose().popPose();
            sceneChecked = true;
        }
    }

    private static void click(InteractiveMultiblockPreview preview, Object rect) throws Exception {
        double x = (int) field(rect, "x") + (int) field(rect, "w") / 2.0;
        double y = (int) field(rect, "y") + (int) field(rect, "h") / 2.0;
        require(preview.handleMouseClick(x, y, 0, true), "JEI simulated press must capture the control");
        require(preview.handleMouseClick(x, y, 0, false), "JEI committed click must activate the control");
    }

    private static void requireVisibleStructure(net.minecraft.client.gui.GuiGraphics graphics,
            Object view, int originX, int originY) throws Exception {
        var mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        int colored = 0;
        int x = (int) field(view, "x");
        int y = (int) field(view, "y");
        int width = (int) field(view, "w");
        int height = (int) field(view, "h");
        try (var screenshot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            GuiSprite.MULTIBLOCK_VIEW.draw(graphics, x, y, width, height);
            graphics.flush();
            try (var empty = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                // Inspect only the viewport interior, excluding its border, toolbar and material list.
                for (int py = (int) ((originY + y + 3) * scale); py < (originY + y + height - 3) * scale; py++) {
                    for (int px = (int) ((originX + x + 3) * scale); px < (originX + x + width - 3) * scale; px++) {
                        if (screenshot.getPixelRGBA(px, py) != empty.getPixelRGBA(px, py)) colored++;
                    }
                }
            }
        }
        require(colored > 100, "viewport must contain visible structure pixels, found " + colored);
    }

    private static RecipeLayoutWithButtons<?> verify(RecipeGuiLogic logic,
            MultiblockStructureCategory category, int availableHeight) throws Exception {
        int expected = Math.max(MultiblockStructureCategory.HEIGHT, availableHeight - 28);
        var layouts = logic.getVisibleRecipeLayoutsWithButtons(availableHeight, 10, null);
        require(!layouts.isEmpty(), "structure recipes must be registered");
        require(category.getHeight() == expected, "category height: " + category.getHeight());
        for (var buttons : layouts) {
            var layout = buttons.recipeLayout();
            require(layout.getRect().getHeight() == expected, "recipe rectangle height");
            var widgets = (List<?>) field(layout, "allWidgets");
            var widget = (InteractiveMultiblockWidget) widgets.stream()
                    .filter(InteractiveMultiblockWidget.class::isInstance).findFirst().orElseThrow();
            if (sceneWidget == null) sceneWidget = widget;
            require(widget.getArea().height() == expected, "widget drawing/hit-test height");
            require(layout.getRecipeTransferButtonArea().getY() == expected - 14,
                    "transfer button must follow the lower corner");
            require(layout.getRecipeBookmarkButtonArea().getY() < layout.getRecipeTransferButtonArea().getY(),
                    "bookmark button must remain above transfer");
        }
        return layouts.get(0);
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
