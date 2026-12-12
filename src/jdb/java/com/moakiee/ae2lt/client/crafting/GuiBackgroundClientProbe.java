package com.moakiee.ae2lt.client.crafting;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.style.StyleManager;
import appeng.menu.locator.MenuLocator;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.WirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.gui.NetworkManagementScreen;
import com.moakiee.ae2lt.client.hub.DeviceHubScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuGlobalReserveScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuMaintenanceRuleScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuSupercomputerControllerScreen;
import com.moakiee.ae2lt.client.widgets.ItemIconButton;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.logic.management.DeviceLocation;
import com.moakiee.ae2lt.logic.management.ManagementRow;
import com.moakiee.ae2lt.logic.management.ManagementSnapshot;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceStatus;
import com.moakiee.ae2lt.logic.tianshu.maintenance.ReservedStockMatchMode;
import com.moakiee.ae2lt.logic.tianshu.terminal.MaintenanceEditorData;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.NetworkManagementMenu;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.menu.TianshuSupercomputerControllerMenu;
import com.moakiee.ae2lt.menu.hub.DeviceHubMenu;
import com.moakiee.ae2lt.network.NetworkManagementSyncPacket;
import com.moakiee.ae2lt.network.tianshu.MaintenanceSummarySyncPacket;
import com.moakiee.ae2lt.part.TianshuPatternEncodingTerminalPart;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class GuiBackgroundClientProbe extends Screen {
    private static boolean loading;
    private static int ticks;
    private static int timeout;
    private static boolean done;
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
        if (!loading && mc.screen instanceof TitleScreen title && mc.getOverlay() == null) {
            loading = true;
            var worlds = mc.createWorldOpenFlows();
            if (mc.getLevelSource().levelExists("GuiQA")) {
                worlds.loadLevel(title, "GuiQA");
            } else {
                worlds.createFreshLevel("GuiQA", MinecraftServer.DEMO_SETTINGS,
                        WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions);
            }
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
        if (buttons.size() != 2) throw new AssertionError("Toolbar count: " + buttons.size());
        var first = buttons.get(0);
        var second = buttons.get(1);
        // The side bar joins the one-pixel outer border of the controller.
        if (first.getX() != second.getX() || first.getY() + first.getHeight() + 4 != second.getY()
                || first.getX() + first.getWidth() != controller.getGuiLeft() + 1 || first.getX() < 0
                || !first.isMouseOver(first.getX() + 8, first.getY() + 8)
                || !second.isMouseOver(second.getX() + 8, second.getY() + 8)) {
            throw new AssertionError("Toolbar bounds");
        }
        checks.append("Toolbar gap ").append(second.getY() - first.getY() - first.getHeight()).append('\n');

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
        checkTerminal(g);
    }

    private void checkTerminal(GuiGraphics g) throws Exception {
        var inv = minecraft.player.getInventory();
        var part = new TianshuPatternEncodingTerminalPart(ModItems.TIANSHU_PATTERN_ENCODING_TERMINAL.get());
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var seed = new GenericStack(iron, 1);
        var output = new GenericStack(gold, 1);
        var loop = new UnencodedLoopSync.Loop(List.of(seed), List.of(), List.of(output),
                List.of(new UnencodedLoopSync.Member(1, List.of(seed), List.of(seed, output))));
        var entry = new UnencodedLoopSync.Entry(gold, 1, List.of(loop));
        var confirmation = new CraftConfirmMenu(6, inv, part) {
            UnencodedLoopSync loops = UnencodedLoopSync.none();

            public UnencodedLoopSync ae2lt$getUnencodedLoops() { return loops; }
        };
        var nativeScreen = new CraftConfirmScreen(confirmation, inv, Component.empty(),
                StyleManager.loadStyleDoc("/screens/craft_confirm.json"));
        drawScreen(g, "native-empty", nativeScreen);
        var open = nativeScreen.children().stream().filter(ItemIconButton.class::isInstance)
                .map(ItemIconButton.class::cast).findFirst().orElseThrow();
        if (open.visible) throw new AssertionError("Unexpected loop shortcut");
        confirmation.loops = new UnencodedLoopSync(List.of(entry));
        clear(g);
        nativeScreen.render(g, -1, -1, 0);
        capture(g, "native-loop");
        if (!open.visible || !open.active) throw new AssertionError("Missing loop shortcut");
        open.onPress();
        if (!(minecraft.screen instanceof AE2LtCraftConfirmScreen parent)) {
            throw new AssertionError("Loop shortcut did not open the report");
        }
        checkLoopActions(g, parent, entry, false);
        checkLoopActions(g, parent, entry, true);

        var exact = ReservedStockMatchMode.EXACT;
        var idle = InventoryMaintenanceStatus.IDLE;
        var menu = new TianshuPatternEncodingTermMenu(7, inv, part) {
            @Override public boolean isMaintenanceAvailable() { return true; }

            @Override
            public Map<AEKey, MaintenanceSummarySyncPacket.Entry> getMaintenanceSummary() {
                return Map.of(iron, summary(iron), gold, summary(gold));
            }

            private MaintenanceSummarySyncPacket.Entry summary(AEKey key) {
                return new MaintenanceSummarySyncPacket.Entry(key, true, idle, 20, 4, 64, 4, 2, exact, true, true, false);
            }
        };
        var term = new TianshuPatternEncodingTermScreen<>(menu, inv, Component.empty(),
                StyleManager.loadStyleDoc("/screens/terminals/tianshu_terminal_entry.json"));
        term.init(minecraft, width, height);
        var overview = new TianshuGlobalReserveScreen<>(term);
        drawScreen(g, "inventory", overview);
        var data = new MaintenanceEditorData(iron, null, 4, 64, 4, true, idle, 20, true, false, List.of(
                new MaintenanceEditorData.TopologyEntry(iron, 0, true, 20, 2, exact, 0, exact),
                new MaintenanceEditorData.TopologyEntry(gold, 1, true, 20, 2, exact, 0, exact)), List.of());
        drawScreen(g, "rule", new TianshuMaintenanceRuleScreen<>(term, data));
    }

    private void checkLoopActions(GuiGraphics g, AE2LtCraftConfirmScreen parent,
            UnencodedLoopSync.Entry entry, boolean canUpload) throws Exception {
        var target = new UnencodedLoopSync.TianshuTarget(BlockPos.ZERO, "minecraft:overworld", true, true);
        var sync = new UnencodedLoopSync(List.of(entry), canUpload ? List.of(target) : List.of(), List.of());
        var screen = new UnencodedLoopScreen(parent, sync, entry);
        drawScreen(g, canUpload ? "loop-upload" : "loop", screen);
        for (var id : List.of("give", "encode", "refill")) {
            var label = Component.translatable("gui.ae2lt.unencoded_loop." + id);
            var button = screen.children().stream().filter(Button.class::isInstance)
                    .map(Button.class::cast).filter(b -> label.equals(b.getMessage())).findFirst().orElseThrow();
            if (button.getX() + button.getWidth() > screen.getGuiLeft() + 308 || font.width(label) > button.getWidth()) {
                throw new AssertionError("Loop action exceeds the footer: " + id);
            }
            if (!button.visible || button.active != (canUpload || id.equals("give"))) {
                throw new AssertionError("Incorrect loop action state: " + id);
            }
        }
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

    private record Sample(ResourceLocation key, BufferedImage source, int x, int y) {}

    private void verifyPage(GuiGraphics g, int page, List<Sample> samples) throws Exception {
        String name = "sprites-" + page;
        capture(g, name);
        var frame = ImageIO.read(report.resolveSibling(name + ".png").toFile());
        int scale = (int) minecraft.getWindow().getGuiScale();
        for (var sample : samples) {
            var source = sample.source();
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    int expected = source.getRGB(x, y);
                    int actual = frame.getRGB((sample.x() + x) * scale, (sample.y() + y) * scale);
                    int alpha = expected >>> 24;
                    for (int shift = 0; shift < 24; shift += 8) {
                        int channel = (expected >> shift) & 255;
                        int mixed = (channel * alpha + 32 * (255 - alpha) + 127) / 255;
                        if (Math.abs(mixed - ((actual >> shift) & 255)) > 1) {
                            throw new AssertionError(sample.key() + " pixel " + x + ", " + y
                                    + " source=" + Integer.toHexString(expected)
                                    + " rendered=" + Integer.toHexString(actual));
                        }
                    }
                }
            }
        }
        samples.clear();
    }

    private void checkSprites(GuiGraphics g) throws Exception {
        var samples = new ArrayList<Sample>();
        int x = 0, y = 0, next = 0, page = 1;
        clear(g);
        for (var sprite : GuiSprite.values()) {
            String path = sprite.name().toLowerCase(Locale.ROOT).replaceFirst("_", "/");
            var key = new ResourceLocation("ae2lt", "textures/gui/sprites/" + path + ".png");
            BufferedImage source;
            try (var stream = minecraft.getResourceManager().open(key)) {
                source = ImageIO.read(stream);
            }
            int w = source.getWidth(), h = source.getHeight();
            if (x + w > width) {
                x = 0;
                y = next;
            }
            if (y + h > height) {
                verifyPage(g, page++, samples);
                clear(g);
                x = y = next = 0;
            }
            samples.add(new Sample(key, source, x, y));
            sprite.draw(g, x, y, w, h);
            x += w + 2;
            next = Math.max(next, y + h + 2);
        }
        verifyPage(g, page, samples);
        checks.append(GuiSprite.values().length).append(" sprites\n");
    }
}
