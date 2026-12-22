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
import appeng.menu.locator.ItemMenuHostLocator;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.blockentity.MatrixPortBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadProcessingFactoryBlockEntity;
import com.moakiee.ae2lt.blockentity.TeslaCoilBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.WirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.gui.NetworkManagementScreen;
import com.moakiee.ae2lt.client.hub.DeviceHubScreen;
import com.moakiee.ae2lt.client.machine.CrystalCatalyzerScreen;
import com.moakiee.ae2lt.client.machine.MatrixPortScreen;
import com.moakiee.ae2lt.client.machine.OverloadDeviceWorkbenchScreen;
import com.moakiee.ae2lt.client.machine.OverloadProcessingFactoryScreen;
import com.moakiee.ae2lt.client.machine.TeslaCoilScreen;
import com.moakiee.ae2lt.client.multiblock.MultiblockPreviewScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuCraftingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuGlobalReserveScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuMaintenanceRuleScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuSupercomputerControllerScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuUploadAliasManagementScreen;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.item.ManualConnectionMode;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardData;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.logic.management.DeviceLocation;
import com.moakiee.ae2lt.logic.management.ManagementRow;
import com.moakiee.ae2lt.logic.management.ManagementSnapshot;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceStatus;
import com.moakiee.ae2lt.logic.tianshu.maintenance.ReservedStockMatchMode;
import com.moakiee.ae2lt.logic.tianshu.terminal.MaintenanceEditorData;
import com.moakiee.ae2lt.menu.CrystalCatalyzerMenu;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.MatrixPortMenu;
import com.moakiee.ae2lt.menu.NetworkManagementMenu;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.menu.OverloadProcessingFactoryMenu;
import com.moakiee.ae2lt.menu.TeslaCoilMenu;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.menu.TianshuSupercomputerControllerMenu;
import com.moakiee.ae2lt.menu.hub.DeviceHubMenu;
import com.moakiee.ae2lt.network.NetworkManagementSyncPacket;
import com.moakiee.ae2lt.network.tianshu.MaintenanceSummarySyncPacket;
import com.moakiee.ae2lt.part.TianshuCraftingTerminalPart;
import com.moakiee.ae2lt.part.TianshuPatternEncodingTerminalPart;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class GuiBackgroundClientProbe extends Screen {
    private static int ticks;
    private static int timeout;
    private static boolean done;
    private final Path report = Path.of(System.getProperty("ae2lt.guiBackgroundReport"));
    private final StringBuilder checks = new StringBuilder();

    private GuiBackgroundClientProbe() {
        super(Component.empty());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.guiBackgroundProbe") || done) return;
        var mc = Minecraft.getInstance();
        if (++timeout > 3600) {
            done = true;
            mc.stop();
            return;
        }
        if (mc.player != null && mc.level != null && mc.getOverlay() == null && ++ticks == 60) {
            mc.setScreen(new GuiBackgroundClientProbe());
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        if (done) return;
        done = true;
        try {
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
        if (buttons.size() != 4) throw new AssertionError("Toolbar count: " + buttons.size());
        // The side bar joins the one-pixel outer border of the controller.
        for (int i = 0; i < buttons.size(); i++) {
            var b = buttons.get(i);
            if (b.getRight() != controller.getGuiLeft() + 1 || b.getX() < 0
                    || !b.isMouseOver(b.getX() + 8, b.getY() + 8)) {
                throw new AssertionError("Toolbar bounds at " + i);
            }
            if (i > 0) {
                var prev = buttons.get(i - 1);
                if (prev.getX() != b.getX() || prev.getBottom() + 6 != b.getY()) {
                    throw new AssertionError("Toolbar spacing at " + i);
                }
            }
        }
        checks.append("Toolbar count ").append(buttons.size()).append('\n');

        var wireless = new WirelessOverloadedControllerBlockEntity(BlockPos.ZERO,
                ModBlocks.WIRELESS_OVERLOADED_CONTROLLER.get().defaultBlockState());
        wireless.setLevel(minecraft.level);
        drawScreen(g, "frequency", new FrequencyScreen(new FrequencyMenu(2, inv, wireless), inv,
                wireless.getBlockState().getBlock().getName()));
        var cardScreen = new FrequencyScreen(new FrequencyMenu(3, inv, (ItemMenuHostLocator) null),
                inv, Component.literal("Frequency card"));
        drawScreen(g, "card", cardScreen);
        long cardCheckboxes = cardScreen.children().stream()
                .filter(appeng.client.gui.widgets.AECheckbox.class::isInstance).count();
        if (cardCheckboxes != 2) throw new AssertionError("Frequency card AECheckbox count: " + cardCheckboxes);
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
        var recipe = MultiblockStructureRecipes.all().getFirst();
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
        var previewScreen = new MultiblockPreviewScreen(this, recipe, BlockPos.ZERO, Direction.NORTH, () -> {});
        drawScreen(g, "multiblock_screen", previewScreen);
        var ae2Buttons = previewScreen.children().stream()
                .filter(appeng.client.gui.widgets.AE2Button.class::isInstance).count();
        if (ae2Buttons != 3) throw new AssertionError("MultiblockPreviewScreen AE2Button count: " + ae2Buttons);
        checkRefactoredMachines(g);
        checkTerminal(g);
    }

    private void checkRefactoredMachines(GuiGraphics g) throws Exception {
        var inv = minecraft.player.getInventory();

        var opfBe = new OverloadProcessingFactoryBlockEntity(BlockPos.ZERO,
                ModBlocks.OVERLOAD_PROCESSING_FACTORY.get().defaultBlockState());
        opfBe.setLevel(minecraft.level);
        var opfScreen = new OverloadProcessingFactoryScreen(
                new OverloadProcessingFactoryMenu(20, inv, opfBe),
                inv, opfBe.getBlockState().getBlock().getName(),
                StyleManager.loadStyleDoc("/screens/overload_processing_factory.json"));
        drawScreen(g, "overload_factory", opfScreen);
        drawScreen(g, "output_config", opfScreen.createOutputConfigScreen());

        var ccBe = new CrystalCatalyzerBlockEntity(BlockPos.ZERO,
                ModBlocks.CRYSTAL_CATALYZER.get().defaultBlockState());
        ccBe.setLevel(minecraft.level);
        drawScreen(g, "crystal_catalyzer", new CrystalCatalyzerScreen(
                new CrystalCatalyzerMenu(21, inv, ccBe),
                inv, ccBe.getBlockState().getBlock().getName(),
                StyleManager.loadStyleDoc("/screens/crystal_catalyzer.json")));

        var tcBe = new TeslaCoilBlockEntity(BlockPos.ZERO,
                ModBlocks.TESLA_COIL.get().defaultBlockState());
        tcBe.setLevel(minecraft.level);
        drawScreen(g, "tesla_coil", new TeslaCoilScreen(
                new TeslaCoilMenu(22, inv, tcBe),
                inv, tcBe.getBlockState().getBlock().getName(),
                StyleManager.loadStyleDoc("/screens/tesla_coil.json")));

        var mpBe = new MatrixPortBlockEntity(BlockPos.ZERO,
                ModBlocks.MATTER_WARPING_MATRIX_PORT.get().defaultBlockState());
        mpBe.setLevel(minecraft.level);
        var matrixPort = new MatrixPortScreen(
                new MatrixPortMenu(23, inv, mpBe),
                inv, mpBe.getBlockState().getBlock().getName());
        drawScreen(g, "matrix_port", matrixPort);
        boolean hasAeText = matrixPort.children().stream()
                .anyMatch(appeng.client.gui.widgets.AETextField.class::isInstance);
        boolean hasAeScroll = matrixPort.children().stream()
                .anyMatch(com.moakiee.ae2lt.client.widgets.Ae2ScrollbarWidget.class::isInstance);
        long warehouseButtons = matrixPort.children().stream()
                .filter(com.moakiee.ae2lt.client.widgets.IconActionButton.class::isInstance).count();
        if (!hasAeText || !hasAeScroll || warehouseButtons != 2) {
            throw new AssertionError("MatrixPortScreen widgets mismatch: aeText=" + hasAeText
                    + " aeScroll=" + hasAeScroll + " warehouseButtons=" + warehouseButtons);
        }

        var wbBe = new OverloadDeviceWorkbenchBlockEntity(BlockPos.ZERO,
                ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
        wbBe.setLevel(minecraft.level);
        drawScreen(g, "workbench", new OverloadDeviceWorkbenchScreen(
                new OverloadDeviceWorkbenchMenu(24, inv, wbBe),
                inv, wbBe.getBlockState().getBlock().getName()));

        clear(g);
        var cardStack = ModItems.OVERLOADED_FREQUENCY_CARD.toStack();
        OverloadedFrequencyCardItem.setData(cardStack, new OverloadedFrequencyCardData(
                1, true, true, ManualConnectionMode.BOTH,
                java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty()));
        g.renderTooltip(font, cardStack, 40, 40);
        capture(g, "frequency_tooltip");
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

        var patternPart = new TianshuPatternEncodingTerminalPart(ModItems.TIANSHU_PATTERN_ENCODING_TERMINAL.get());
        var patternMenu = new TianshuPatternEncodingTermMenu(8, inv, patternPart);
        var patternScreen = new TianshuPatternEncodingTermScreen<>(patternMenu, inv, Component.empty(),
                StyleManager.loadStyleDoc("/screens/terminals/tianshu_pattern_encoding_terminal.json"));
        patternScreen.init(minecraft, width, height);
        drawScreen(g, "upload_aliases",
                new TianshuUploadAliasManagementScreen<>(patternScreen, "minecraft:furnace", "Smelter"));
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
        Path file = report.resolveSibling(name + ".png");
        try (var image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            image.writeToFile(file);
        }
        var rendered = ImageIO.read(file.toFile());
        int nonBg = 0;
        int missingMagenta = 0;
        int total = rendered.getWidth() * rendered.getHeight();
        for (int py = 0; py < rendered.getHeight(); py++) {
            for (int px = 0; px < rendered.getWidth(); px++) {
                int rgb = rendered.getRGB(px, py) & 0xFFFFFF;
                if (rgb != 0x202020) nonBg++;
                if (rgb == 0xF800F8 || rgb == 0xFF00FF) missingMagenta++;
            }
        }
        if (!name.startsWith("sprites-") && nonBg < 1000) {
            throw new AssertionError("Screen " + name + " appears blank (nonBg=" + nonBg + ")");
        }
        if (missingMagenta > 32) {
            throw new AssertionError("Screen " + name + " contains missing-texture magenta pixels (" + missingMagenta + ")");
        }
        checks.append(name)
                .append(" [")
                .append(rendered.getWidth()).append('x').append(rendered.getHeight())
                .append(", nonBg=").append(nonBg * 100 / Math.max(1, total)).append('%')
                .append(", magenta=").append(missingMagenta)
                .append("]\n");
    }

    private record Sample(ResourceLocation key, int x, int y) {}

    private void verifyPage(GuiGraphics g, int page, List<Sample> samples) throws Exception {
        String name = "sprites-" + page;
        capture(g, name);
        var frame = ImageIO.read(report.resolveSibling(name + ".png").toFile());
        int scale = (int) minecraft.getWindow().getGuiScale();
        for (var sample : samples) {
            var png = sample.key().withPath(path -> "textures/gui/sprites/" + path + ".png");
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

    private void checkSprites(GuiGraphics g) throws Exception {
        var id = GuiSprite.class.getDeclaredField("id");
        id.setAccessible(true);
        var samples = new ArrayList<Sample>();
        int x = 0, y = 0, next = 0, page = 1;
        clear(g);
        for (var sprite : GuiSprite.values()) {
            var key = (ResourceLocation) id.get(sprite);
            var atlas = minecraft.getGuiSprites().getSprite(key);
            if (!atlas.contents().name().equals(key)) throw new AssertionError("Missing " + key);
            int w = atlas.contents().width(), h = atlas.contents().height();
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
