package com.moakiee.ae2lt.client.crafting;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.style.StyleManager;
import appeng.menu.locator.MenuLocator;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.WirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.gui.NetworkManagementScreen;
import com.moakiee.ae2lt.client.hub.DeviceHubScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuCraftingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuGlobalReserveScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuMaintenanceRuleScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuSupercomputerControllerScreen;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.logic.management.DeviceLocation;
import com.moakiee.ae2lt.logic.management.ManagementRow;
import com.moakiee.ae2lt.logic.management.ManagementSnapshot;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceStatus;
import com.moakiee.ae2lt.logic.tianshu.maintenance.ReservedStockMatchMode;
import com.moakiee.ae2lt.logic.tianshu.terminal.MaintenanceEditorData;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.NetworkManagementMenu;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.menu.TianshuSupercomputerControllerMenu;
import com.moakiee.ae2lt.menu.hub.DeviceHubMenu;
import com.moakiee.ae2lt.network.NetworkManagementSyncPacket;
import com.moakiee.ae2lt.network.tianshu.MaintenanceSummarySyncPacket;
import com.moakiee.ae2lt.part.TianshuCraftingTerminalPart;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class GuiBackgroundClientProbe extends Screen {
    private static int ticks;
    private static int timeout;
    private static boolean done;
    private static boolean reloadStarted;
    private static volatile boolean reloadComplete;
    private static volatile Throwable reloadFailure;
    private final Path report = Path.of(System.getProperty("ae2lt.guiBackgroundReport"));
    private final StringBuilder checks = new StringBuilder();

    private GuiBackgroundClientProbe() {
        super(Component.empty());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("ae2lt.guiBackgroundProbe") || done) return;
        var mc = Minecraft.getInstance();
        if (++timeout > 3600) {
            done = true;
            mc.stop();
            return;
        }
        if (mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (!reloadStarted) {
            if (++ticks < 60) return;
            reloadStarted = true;
            mc.reloadResourcePacks().whenComplete((ignored, failure) -> {
                reloadFailure = failure;
                reloadComplete = true;
            });
            return;
        }
        if (reloadComplete) mc.setScreen(new GuiBackgroundClientProbe());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        if (done) return;
        done = true;
        try {
            if (reloadFailure != null) throw new AssertionError("Resource-pack reload failed", reloadFailure);
            checkSprites(g);
            checkScreens(g);
            Files.writeString(report, "PASS: GUI backgrounds\n" + checks);
        } catch (Throwable t) {
            t.printStackTrace();
            try {
                Files.writeString(report, "FAIL: " + t + "\n" + checks);
            } catch (Exception e) {
                e.printStackTrace();
            }
        } finally {
            minecraft.stop();
        }
    }

    private void checkScreens(GuiGraphics g) throws Exception {
        var inv = minecraft.player.getInventory();
        var cpu = new TianshuSupercomputerControllerBlockEntity(BlockPos.ZERO,
                ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get().defaultBlockState());
        cpu.setLevel(minecraft.level);
        var controller = new TianshuSupercomputerControllerScreen(new TianshuSupercomputerControllerMenu(1, inv, cpu),
                inv, cpu.getBlockState().getBlock().getName());
        drawScreen(g, "toolbar", controller);
        var buttons = controller.children().stream().filter(TextureToggleButton.class::isInstance)
                .map(TextureToggleButton.class::cast).toList();
        if (buttons.size() != 2) throw new AssertionError("Toolbar count: " + buttons.size());
        var first = buttons.get(0);
        var second = buttons.get(buttons.size() - 1);
        if (first.getX() != second.getX() || first.getY() + 16 + 6 != second.getY()
                || first.getX() + 18 != controller.getGuiLeft() || first.getX() < 0
                || !first.isMouseOver(first.getX() + 8, first.getY() + 8)
                || !second.isMouseOver(second.getX() + 8, second.getY() + 8)) {
            throw new AssertionError("Toolbar bounds");
        }
        checks.append("Toolbar gap ").append(second.getY() - (first.getY() + 16)).append('\n');

        var wireless = new WirelessOverloadedControllerBlockEntity(BlockPos.ZERO,
                ModBlocks.WIRELESS_OVERLOADED_CONTROLLER.get().defaultBlockState());
        wireless.setLevel(minecraft.level);
        drawScreen(g, "frequency", new FrequencyScreen(new FrequencyMenu(2, inv, wireless), inv,
                wireless.getBlockState().getBlock().getName()));
        drawScreen(g, "card", new FrequencyScreen(new FrequencyMenu(3, inv, (MenuLocator) null),
                inv, Component.literal("Frequency card")));
        var hub = new DeviceHubMenu(4, inv, 0) {
            @Override public int getTabAvailability() { return 1; }
        };
        hub.receiveSync("Probe", true, true, false, false, false, false, hub.getExecutionMode(), false, false,
                List.of("Module A", "Module B"), List.of(1, 2), List.of(true, false), 0,
                List.of("", ""), List.of("Mode", "Limit"), List.of("Auto", "64"), List.of(true, false));
        drawScreen(g, "hub", new DeviceHubScreen(hub, inv, Component.empty()));

        var network = new NetworkManagementScreen(new NetworkManagementMenu(5, inv, wireless, false),
                inv, Component.empty(), StyleManager.loadStyleDoc("/screens/network_management.json"));
        var device = new DeviceLocation("minecraft:overworld", BlockPos.ZERO, -1, "ae2:drive", "ME Drive");
        var rows = List.of(new ManagementRow(UUID.randomUUID(), device, null, "device", 1, "expanded", true, false, new double[5]),
                new ManagementRow(UUID.randomUUID(), device, null, "device", 1, "loaded", false, false, new double[5]));
        network.receive(new NetworkManagementSyncPacket(5, 0, "", new ManagementSnapshot(2, 1, 0, new double[5], false, rows)));
        drawScreen(g, "network", network);
        var recipe = MultiblockStructureRecipes.all().get(0);
        var preview = new InteractiveMultiblockPreview(recipe, 300, 184, new InteractiveMultiblockPreview.SlotDelegate() {
            public int materialSlotCount() { return recipe.materials().size(); }
            public int alternativeSlotCount() { return 0; }
            public void drawMaterialSlot(GuiGraphics graphics, int i, int x, int y) {
                graphics.renderItem(new ItemStack(recipe.materials().get(i).block()), x, y);
            }
            public void drawSelectedBlockSlot(GuiGraphics graphics, Block block, int x, int y) {}
            public void drawAlternativeSlot(GuiGraphics graphics, int i, Block block, int x, int y) {}
        });
        clear(g);
        preview.drawWidget(g, -1, -1);
        capture(g, "multiblock");
        checkTerminal(g);
    }

    private void checkTerminal(GuiGraphics g) throws Exception {
        var inv = minecraft.player.getInventory();
        var part = new TianshuCraftingTerminalPart(ModItems.TIANSHU_CRAFTING_TERMINAL.get());
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var seed = new GenericStack(iron, 1);
        var output = new GenericStack(gold, 1);
        var loop = new UnencodedLoopSync.Loop(List.of(seed), List.of(), List.of(output),
                List.of(new UnencodedLoopSync.Member(1, List.of(seed), List.of(seed, output))));
        var entry = new UnencodedLoopSync.Entry(gold, 1, List.of(loop));
        var parent = new AE2LtCraftConfirmScreen(new CraftConfirmMenu(6, inv, part), inv,
                Component.empty(), StyleManager.loadStyleDoc("/screens/ae2lt_craft_confirm.json"));
        parent.init(minecraft, width, height);
        drawScreen(g, "loop", new UnencodedLoopScreen(parent,
                new UnencodedLoopSync(List.of(entry), List.of(), List.of()), entry));

        var exact = ReservedStockMatchMode.EXACT;
        var idle = InventoryMaintenanceStatus.IDLE;
        var menu = new TianshuCraftingTermMenu(7, inv, part) {
            @Override public boolean isMaintenanceAvailable() { return true; }

            @Override
            public Map<AEKey, MaintenanceSummarySyncPacket.Entry> getMaintenanceSummary() {
                return Map.of(iron, summary(iron), gold, summary(gold));
            }

            private MaintenanceSummarySyncPacket.Entry summary(AEKey key) {
                return new MaintenanceSummarySyncPacket.Entry(key, true, idle, 20, 4, 64, 4, 2, exact, true, true, false);
            }
        };
        var term = new TianshuCraftingTermScreen<>(menu, inv, Component.empty(),
                StyleManager.loadStyleDoc("/screens/terminals/tianshu_crafting_terminal.json"));
        term.init(minecraft, width, height);
        var overview = new TianshuGlobalReserveScreen<>(term);
        drawScreen(g, "inventory", overview);
        var data = new MaintenanceEditorData(iron, null, 4, 64, 4, true, idle, 20, true, false, List.of(
                new MaintenanceEditorData.TopologyEntry(iron, 0, true, 20, 2, exact, 0, exact),
                new MaintenanceEditorData.TopologyEntry(gold, 1, true, 20, 2, exact, 0, exact)), List.of());
        drawScreen(g, "rule", new TianshuMaintenanceRuleScreen<>(term, data));
    }

    private void clear(GuiGraphics g) {
        g.flush();
        RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        g.fill(0, 0, width, height, 0xff202020);
        g.flush();
    }

    private void drawScreen(GuiGraphics g, String name, Screen screen) throws Exception {
        clear(g);
        screen.init(minecraft, width, height);
        screen.render(g, -1, -1, 0);
        capture(g, name);
    }

    private void capture(GuiGraphics g, String name) throws Exception {
        g.flush();
        try (var image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            image.writeToFile(report.resolveSibling(name + ".png"));
        }
        checks.append(name).append('\n');
    }

    private record Sample(ResourceLocation key, int x, int y) {}

    private void verifyPage(GuiGraphics g, int page, List<Sample> samples) throws Exception {
        String name = "sprites-" + page;
        capture(g, name);
        var frame = ImageIO.read(report.resolveSibling(name + ".png").toFile());
        int scale = (int) minecraft.getWindow().getGuiScale();
        for (var sample : samples) {
            var png = sample.key();
            try (var stream = minecraft.getResourceManager().open(png)) {
                var source = ImageIO.read(stream);
                for (int y = 0; y < source.getHeight(); y++) {
                    for (int x = 0; x < source.getWidth(); x++) {
                        int expected = source.getRGB(x, y);
                        int actual = frame.getRGB((sample.x() + x) * scale, (sample.y() + y) * scale);
                        int alpha = expected >>> 24;
                        for (int shift = 0; shift < 24; shift += 8) {
                            int channel = (expected >> shift) & 255;
                            int mixed = (channel * alpha + 32 * (255 - alpha) + 127) / 255;
                            if (Math.abs(mixed - ((actual >> shift) & 255)) > 1) {
                                throw new AssertionError(png + " pixel " + x + ", " + y
                                        + " source=" + Integer.toHexString(expected)
                                        + " rendered=" + Integer.toHexString(actual));
                            }
                        }
                    }
                }
            }
        }
        samples.clear();
    }

    private void checkResourcePackOverride() throws Exception {
        if (!Boolean.getBoolean("ae2lt.guiBackgroundOverrideProbe")) return;
        var selected = minecraft.getResourcePackRepository().getSelectedIds();
        if (!selected.contains("file/gui-background-probe")) {
            throw new AssertionError("GUI override resource pack is not selected: " + selected);
        }
        var id = GuiSprite.class.getDeclaredField("id");
        id.setAccessible(true);
        var texture = (ResourceLocation) id.get(GuiSprite.FREQUENCY_CARD);
        try (var stream = minecraft.getResourceManager().open(texture)) {
            var image = ImageIO.read(stream);
            int expected = Long.decode(System.getProperty("ae2lt.guiBackgroundOverrideColor")).intValue();
            if (image == null || image.getRGB(0, 0) != expected) {
                throw new AssertionError("GUI resource-pack override was not loaded for " + texture);
            }
        }
        checks.append("resource-pack override and reload\n");
    }

    private void checkSprites(GuiGraphics g) throws Exception {
        checkResourcePackOverride();
        var id = GuiSprite.class.getDeclaredField("id");
        id.setAccessible(true);
        var samples = new ArrayList<Sample>();
        int x = 0, y = 0, next = 0, page = 1;
        clear(g);
        for (var sprite : GuiSprite.values()) {
            var key = (ResourceLocation) id.get(sprite);
            int w;
            int h;
            try (var stream = minecraft.getResourceManager().open(key)) {
                var source = ImageIO.read(stream);
                if (source == null) throw new AssertionError("Invalid PNG " + key);
                w = source.getWidth();
                h = source.getHeight();
            }
            if (x + w > width) {
                x = 0;
                y = next;
            }
            if (y + h > height) {
                verifyPage(g, page++, samples);
                clear(g);
                x = y = next = 0;
            }
            samples.add(new Sample(key, x, y));
            sprite.overlay(g, x, y, w, h);
            x += w + 2;
            next = Math.max(next, y + h + 2);
        }
        verifyPage(g, page, samples);
        checks.append(GuiSprite.values().length).append(" sprites\n");
    }
}
