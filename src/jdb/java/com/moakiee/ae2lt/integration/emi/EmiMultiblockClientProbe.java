package com.moakiee.ae2lt.integration.emi;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.screen.RecipeScreen;
import dev.emi.emi.screen.WidgetGroup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/** Exercises the real EMI recipe page and the registered Forge input bridge. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class EmiMultiblockClientProbe {
    private static int ticks;
    private static int renderedFrames;
    private static boolean opened;
    private static boolean checked;
    private static boolean done;
    private static Throwable failure;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done
                || !Boolean.getBoolean("ae2lt.emiMultiblockProbe")) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        try {
            require(++ticks < 1200, "EMI client probe timed out");
            if (failure != null) throw new AssertionError("EMI render/input probe", failure);
            if (mc.player == null || ticks < 100) return;
            if (!opened) {
                var recipes = EmiApi.getRecipeManager().getRecipes(AE2LTEmiPlugin.MULTIBLOCK_STRUCTURE);
                if (recipes.isEmpty()) return;
                EmiApi.displayRecipe(recipes.get(0));
                require(mc.screen instanceof RecipeScreen, "EMI must open its recipe screen");
                opened = true;
            }
            if (checked && renderedFrames >= 2) {
                Path screenshotPath = Path.of("screenshots/emi-multiblock-verified.png");
                Files.createDirectories(screenshotPath.getParent());
                try (var screenshot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    screenshot.writeToFile(screenshotPath);
                }
                finish("PASS: actual EMI recipe page; selected block; drag and release preserve selection; registered Forge rotation, zoom, pan and layer input; shell and picking visibility.");
            }
        } catch (Throwable problem) {
            problem.printStackTrace();
            finish("FAIL: " + problem + " cause=" + problem.getCause());
        }
    }

    @SubscribeEvent
    public static void render(ScreenEvent.Render.Post event) {
        if (!Boolean.getBoolean("ae2lt.emiMultiblockProbe") || done || !opened
                || !(event.getScreen() instanceof RecipeScreen screen)) return;
        if (checked) {
            renderedFrames++;
            return;
        }
        try {
            var groups = (List<?>) field(screen, "currentPage");
            require(!groups.isEmpty(), "EMI must render a recipe group");
            var group = (WidgetGroup) groups.get(0);
            var widget = (EmiInteractiveMultiblockWidget) group.widgets.stream()
                    .filter(EmiInteractiveMultiblockWidget.class::isInstance).findFirst().orElseThrow();
            var preview = (InteractiveMultiblockPreview) field(widget, "preview");
            var recipe = (MultiblockStructureRecipe) field(widget, "recipe");
            var view = field(preview, "view");
            double originX = (float) field(widget, "screenOriginX");
            double originY = (float) field(widget, "screenOriginY");
            var layout = field(preview, "layout");

            click(screen, originX, originY, field(layout, "modeSingle"));
            int layer = (int) field(preview, "layer");
            var cell = recipe.cells().stream()
                    .filter(c -> c.localPos().getY() == layer && !c.state().isAir()).findFirst().orElseThrow();
            int tile = (int) field(preview, "tile");
            double cellX = (int) field(preview, "gridX") + cell.localPos().getX() * tile + tile / 2.0;
            double cellY = (int) field(preview, "gridY") + cell.localPos().getZ() * tile + tile / 2.0;
            click(screen, originX + cellX, originY + cellY);
            require(cell.equals(field(preview, "selected")), "EMI click/release must select the grid cell");
            click(screen, originX, originY, field(layout, "modeFull"));
            require(cell.equals(field(preview, "selected")), "Full view must retain its visible selection");

            var camera = field(preview, "camera");
            var adapter = field(camera, "scene");
            var scene = (SceneWidget) field(adapter, "scene");
            double x = originX + (int) field(view, "x") + (int) field(view, "w") / 2.0;
            double y = originY + (int) field(view, "y") + (int) field(view, "h") / 2.0;
            float yaw = scene.getRotationPitch();
            float pitch = scene.getRotationYaw();
            require(screen.mouseClicked(x, y, 0), "EMI viewport press");
            require(cell.equals(field(preview, "selected")), "Press must defer cell selection");
            var drag = new ScreenEvent.MouseDragged.Pre(screen, x + 12, y + 7, 0, 12, 7);
            require(MinecraftForge.EVENT_BUS.post(drag), "Registered EMI bridge must consume rotation");
            release(screen, x + 12, y + 7);
            require(Math.abs(scene.getRotationPitch() - yaw - 12 * 0.8F) < 0.001F, "EMI yaw mapping");
            require(Math.abs(scene.getRotationYaw() - pitch - 7 * 0.8F) < 0.001F, "EMI pitch mapping");
            require(cell.equals(field(preview, "selected")), "Drag release must preserve the selected block");
            require(!(boolean) field(widget, "pendingSelection"), "Release must complete pending selection");

            float zoom = scene.getZoom();
            require(MinecraftForge.EVENT_BUS.post(new ScreenEvent.MouseScrolled.Pre(screen, x, y, 1)),
                    "Registered EMI bridge must consume zoom");
            require(scene.getZoom() < zoom, "EMI scroll must zoom in");
            var center = new org.joml.Vector3f(scene.getCenter());
            require(MinecraftForge.EVENT_BUS.post(new ScreenEvent.MouseDragged.Pre(screen, x, y, 2, 10, 5)),
                    "Registered EMI bridge must consume pan");
            require(center.distanceSquared(scene.getCenter()) > 0, "EMI pan must move the camera");

            click(screen, originX, originY, field(preview, "shell"));
            require((boolean) field(preview, "hideShell"), "EMI shell control must toggle");
            draw(event, widget, originX, originY);
            for (var candidate : recipe.cells()) {
                if (candidate.state().isAir()) continue;
                require(scene.getDummyWorld().getBlockState(candidate.localPos()).isAir() == candidate.shell(),
                        "Hidden shells must be absent from the EMI picking world");
            }
            click(screen, originX, originY, field(preview, "shell"));
            click(screen, originX, originY, field(layout, "modeUpTo"));
            var rail = field(preview, "rail");
            double railX = originX + (int) field(rail, "x") + 2;
            double railY = originY + (int) field(rail, "y") + 2;
            require(MinecraftForge.EVENT_BUS.post(new ScreenEvent.MouseScrolled.Pre(screen, railX, railY, -1)),
                    "Registered EMI bridge must consume layer scroll");
            require((int) field(preview, "layer") == layer - 1, "EMI scroll must select the previous layer");
            draw(event, widget, originX, originY);
            for (var candidate : recipe.cells()) {
                if (candidate.state().isAir()) continue;
                require(scene.getDummyWorld().getBlockState(candidate.localPos()).isAir()
                                == (candidate.localPos().getY() > layer - 1),
                        "EMI layer filtering must update the picking world");
            }
        } catch (Throwable problem) {
            failure = problem;
        } finally {
            checked = true;
        }
    }

    private static void draw(ScreenEvent.Render.Post event, EmiInteractiveMultiblockWidget widget,
            double x, double y) {
        var graphics = event.getGuiGraphics();
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(x, y, 0);
            widget.render(graphics, -1, -1, 0);
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void click(RecipeScreen screen, double originX, double originY, Object rect) throws Exception {
        click(screen, originX + (int) field(rect, "x") + (int) field(rect, "w") / 2.0,
                originY + (int) field(rect, "y") + (int) field(rect, "h") / 2.0);
    }

    private static void click(RecipeScreen screen, double x, double y) {
        require(screen.mouseClicked(x, y, 0), "EMI recipe click must be handled");
        release(screen, x, y);
    }

    private static void release(RecipeScreen screen, double x, double y) {
        MinecraftForge.EVENT_BUS.post(new ScreenEvent.MouseButtonReleased.Pre(screen, x, y, 0));
        screen.mouseReleased(x, y, 0);
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void finish(String result) {
        try {
            Files.writeString(Path.of("emi-multiblock-result.txt"), result + "\n");
        } catch (java.io.IOException problem) {
            problem.printStackTrace();
        }
        done = true;
        Minecraft.getInstance().stop();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
