package com.moakiee.ae2lt.client.crafting;

import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;

import appeng.api.config.Actionable;
import appeng.api.config.TerminalStyle;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.*;
import appeng.api.storage.ISubMenuHost;
import appeng.api.storage.MEStorage;
import appeng.client.gui.me.crafting.CraftErrorScreen;
import appeng.client.gui.style.StyleManager;
import appeng.core.AEConfig;
import appeng.crafting.CraftingPlan;
import appeng.crafting.execution.CraftingSubmitResult;
import appeng.crafting.inv.NetworkCraftingSimulationState;
import appeng.menu.ISubMenu;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.menu.me.crafting.CraftingPlanSummary;
import appeng.menu.me.crafting.CraftingPlanSummaryEntry;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReport;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.thunderbolt.ae2.crafting.ThunderboltCraftingPlanSummary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Opt-in native UI/Mixin acceptance in a disposable world. Excluded from release jars. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class CraftingReportClientProbe {
    private static int phase, ticks;
    private static boolean started, done;
    private static appeng.client.gui.me.crafting.CraftConfirmScreen nativeScreen;
    private static volatile boolean serverPassed;
    private static volatile Throwable serverFailure;
    private static AE2LtCraftConfirmScreen report;
    private static UiMenu menu;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        boolean loopProbe = Boolean.getBoolean("ae2lt.loopReportProbe");
        if (done || !(loopProbe || Boolean.getBoolean("ae2lt.craftReportProbe"))) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        try {
            if (!started) {
                if (!(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen
                        || mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen)
                        || mc.getOverlay() != null) return;
                started = true;
                mc.options.renderDistance().set(4);
                mc.createWorldOpenFlows().createFreshLevel("CraftConfirm-" + System.currentTimeMillis(),
                        new net.minecraft.world.level.LevelSettings("Craft confirmation validation",
                                net.minecraft.world.level.GameType.CREATIVE, false, net.minecraft.world.Difficulty.PEACEFUL,
                                true, new net.minecraft.world.level.GameRules(),
                                net.minecraft.world.level.WorldDataConfiguration.DEFAULT),
                        new net.minecraft.world.level.levelgen.WorldOptions(0, false, false),
                        access -> access.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                                .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
                                .createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 6000) throw new AssertionError("client probe timeout");
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 30 != 0) return;
            if (loopProbe) {
                loopReport(mc);
                phase++;
                return;
            }
            if (serverFailure != null) throw new AssertionError("server checks", serverFailure);
            switch (phase) {
                case 0 -> {
                    mc.options.guiScale().set(2);
                    mc.getWindow().setWindowed(960, 720);
                    mc.resizeDisplay();
                    mc.getSingleplayerServer().execute(() -> {
                        try {
                            serverChecks(mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()));
                            serverPassed = true;
                        } catch (Throwable failure) { serverFailure = failure; }
                    });
                }
                case 1 -> {
                    if (!serverPassed) return;
                    AEConfig.instance().setTerminalStyle(TerminalStyle.MEDIUM);
                    menu = new UiMenu(mc.player.getInventory());
                    var used = new KeyCounter();
                    BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).limit(36)
                            .forEach(item -> used.set(AEItemKey.of(item), 35));
                    used.set(AEItemKey.of(Items.IRON_ORE), 35);
                    var missing = new KeyCounter();
                    missing.set(AEItemKey.of(Items.GOLD_INGOT), 20);
                    menu.setPlan(ThunderboltCraftingPlanSummary.fromPlan(new CraftingPlan(
                            new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1), 435, false, false,
                            used, missing, new KeyCounter(), Map.of(treePattern(), 1L))));
                    mc.player.containerMenu = menu;
                    nativeScreen = nativeScreen(mc);
                    mc.setScreen(nativeScreen);
                }
                case 2 -> {
                    require(mc.screen == nativeScreen, "native planner confirmation unexpectedly routed");
                    capture("native-confirm.png");
                    set(menu, "ae2lt$showReport", true);
                }
                case 3 -> {
                    require(mc.screen instanceof AE2LtCraftConfirmScreen, "native entry did not route to report");
                    report = (AE2LtCraftConfirmScreen) mc.screen;
                    require(report.getMenu() == menu, "routing changed menu");
                    require(intField(report, "imageHeight") == 206 && intField(report, "visibleRows") == 5,
                            "medium layout differs from native height");
                    var rootWidget = ui().getWidget();
                    require(report.children().stream().filter(child -> child == rootWidget).count() == 1,
                            "report must register exactly one LDLib root");
                    require(!((com.moakiee.ae2lt.mixin.client.WidgetContainerAccessor)
                            field(report, "widgets").get(report)).ae2lt$getCompositeWidgets().containsKey("scrollbar"),
                            "old composite scrollbar still receives input");
                    menu.noCPU = false;
                    report.updateBeforeRender();
                    clickNative(((com.moakiee.ae2lt.mixin.client.CraftConfirmScreenAccessor) (Object) report).ae2lt$getStart(), 0);
                    require(menu.retries == 1, "native start button did not submit exactly once");
                    menu.noCPU = true;
                    report.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                    require(menu.retries == 1, "Enter bypassed report CPU guard");
                    menu.noCPU = false;
                    report.updateBeforeRender();
                    var cpu = ((com.moakiee.ae2lt.mixin.client.CraftConfirmScreenAccessor) (Object) report).ae2lt$getSelectCpu();
                    clickNative(cpu, 0);
                    require(menu.cpuForward == 1, "CPU forward selection lost");
                    clickNative(cpu, 1);
                    require(menu.cpuBackward == 1, "CPU reverse selection lost");
                    var startablePlan = menu.getPlan();
                    var shortageEntries = new ArrayList<>(startablePlan.getEntries());
                    shortageEntries.add(new CraftingPlanSummaryEntry(AEItemKey.of(Items.GOLD_INGOT), 20, 0, 0));
                    menu.setPlan(new CraftingPlanSummary(startablePlan.getUsedBytes(), true, shortageEntries));
                    report.updateBeforeRender();
                    require(com.moakiee.ae2lt.integration.jei.JeiBookmarkAccess.isAvailable(), "JEI bookmark runtime unavailable");
                    var bookmark = (com.lowdragmc.lowdraglib2.gui.ui.elements.Button) field(report, "bookmarkMissing").get(report);
                    require(bookmark.isActive(), "missing materials did not enable root bookmark button");
                    clickAt(report.getGuiLeft() + 100, report.getGuiTop() + intField(report, "imageHeight") - 18, 0);
                    require(mc.screen == report && menu.retries == 1 && menu.backs == 0, "bookmark changed screen or submitted");
                    var overlay = Class.forName("mezz.jei.api.runtime.IJeiRuntime").getMethod("getBookmarkOverlay")
                            .invoke(jeiRuntime());
                    var bookmarks = overlay.getClass().getMethod("getBookmarkList").invoke(overlay);
                    require(!(boolean) bookmarks.getClass().getMethod("isEmpty").invoke(bookmarks),
                            "missing gold was not bookmarked");
                    menu.setPlan(startablePlan);
                    menu.retries = 0;
                    capture("report-medium.png");
                    clickStyle(0);
                }
                case 4 -> {
                    require(mc.screen == report && intField(report, "visibleRows") == 7, "tall report layout/identity");
                    capture("report-tall.png");
                    clickStyle(0);
                }
                case 5 -> {
                    require(intField(report, "imageHeight") <= report.height - 28, "full report clipped");
                    capture("report-full.png");
                    clickStyle(0);
                }
                case 6 -> {
                    require(intField(report, "visibleRows") == 3, "small report rows");
                    int x = report.getGuiLeft() + 220, y = report.getGuiTop() + 30;
                    report.mouseScrolled(x, y, 0, -1);
                    require(intField(report, "scrollRow") == 1, "wheel over thumb must advance one row, not twice");
                    report.mouseScrolled(0, 0, 0, -1);
                    require(intField(report, "scrollRow") == 2, "screen-wide wheel behavior lost");
                    int thumbY = report.getGuiTop() + 26 + 2 * (69 - appeng.client.gui.widgets.Scrollbar.BIG.handleHeight())
                            / intField(report, "maxScroll");
                    report.mouseClicked(x, thumbY + 3, 0);
                    report.mouseDragged(x, report.getGuiTop() + 94, 0, 0, 70);
                    report.mouseReleased(x, report.getGuiTop() + 94, 0);
                    require(intField(report, "scrollRow") == intField(report, "maxScroll"), "LDLib thumb did not drag to last row");
                    capture("report-small-last-row.png");
                    clickStyle(1);
                }
                case 7 -> {
                    require(AEConfig.instance().getTerminalStyle() == TerminalStyle.FULL, "right-click did not reverse style");
                    clickStyle(1);
                }
                case 8 -> {
                    require(AEConfig.instance().getTerminalStyle() == TerminalStyle.TALL, "reverse tall style");
                    clickStyle(1);
                }
                case 9 -> {
                    require(AEConfig.instance().getTerminalStyle() == TerminalStyle.MEDIUM, "reverse medium style");
                    require(mc.screen == report, "report recursively routed to another instance");
                    menu.submitError = new CraftConfirmMenu.SyncableSubmitResult(
                            CraftingSubmitResult.missingIngredient(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 20)));
                }
                case 10 -> {
                    require(mc.screen instanceof CraftErrorScreen, "report missing did not open native popup");
                    require(mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .anyMatch(b -> b.getMessage().getString().equals(Component.translatable(
                                    "gui.ae2lt.crafting_report.replan").getString())), "explicit report replan label");
                    capture("report-missing.png");
                    retry();
                    require(mc.screen == report && menu.retries == 1, "retry did not return to same report/menu and submit once");
                }
                case 11 -> {
                    require(mc.screen == report && !ui().isRemoved(), "return did not rebuild live report root");
                    capture("report-return.png");
                    var cancel = report.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(b -> b.getMessage().equals(appeng.core.localization.GuiText.Cancel.text()))
                            .findFirst().orElseThrow();
                    clickNative(cancel, 0);
                    require(menu.backs == 1, "report cancel did not use original menu goBack");
                    set(menu, "ae2lt$showReport", false);
                    menu.clearError();
                    nativeScreen = nativeScreen(mc);
                    mc.setScreen(nativeScreen);
                }
                case 12 -> {
                    require(mc.screen == nativeScreen, "ordinary native entry did not remain native");
                    menu.submitError = new CraftConfirmMenu.SyncableSubmitResult(
                            CraftingSubmitResult.missingIngredient(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 20)));
                }
                case 13 -> {
                    require(mc.screen instanceof CraftErrorScreen, "native missing popup did not open");
                    capture("native-missing.png");
                    retry();
                    require(mc.screen == nativeScreen && menu.retries == 2, "native retry/return changed identity or submitted twice");
                }
                case 14 -> {
                    require(mc.screen == nativeScreen, "native return unexpectedly routed");
                    capture("native-return.png");
                    Files.writeString(mc.gameDirectory.toPath().resolve("report-result.txt"),
                            "PASS: native entry preserved; native->AE2LT automatic routing keeps menu; one LDLib root; "
                            + "four sizes and reverse cycling; single wheel step and thumb drag to last row; JEI missing gold bookmarked; "
                            + "start/Enter CPU guard, CPU forward/backward, cancel; report and native missing popup open/retry/return; "
                            + "server frozen-stock/replan checks.");
                    done = true;
                    mc.stop();
                }
                default -> throw new AssertionError("phase " + phase);
            }
            phase++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.writeString(mc.gameDirectory.toPath().resolve("report-result.txt"), "FAIL phase=" + phase + ": " + failure); }
            catch (Exception ignored) { }
            done = true;
            mc.stop();
        }
    }

    private static void loopReport(Minecraft mc) throws Exception {
        if (phase == 0) {
            mc.options.guiScale().set(2);
            mc.getWindow().setWindowed(960, 720);
            mc.resizeDisplay();
            return;
        }
        if (phase == 1) {
            AEConfig.instance().setTerminalStyle(TerminalStyle.MEDIUM);
            menu = new UiMenu(mc.player.getInventory());
            mc.player.containerMenu = menu;
            report = new AE2LtCraftConfirmScreen(menu, mc.player.getInventory(), Component.empty(),
                    StyleManager.loadStyleDoc("/screens/ae2lt_craft_confirm.json"));
            mc.setScreen(report);
        } else {
            require(mc.screen == report, "report closed before capture");
            capture(switch (phase) {
                case 2 -> "loop-limit.png";
                case 3 -> "ordinary-missing.png";
                case 4 -> "loop-limit-preview.png";
                default -> throw new AssertionError(phase);
            });
            if (phase == 4) {
                done = true;
                mc.stop();
                return;
            }
        }
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var ore = AEItemKey.of(Items.IRON_ORE);
        var used = new KeyCounter();
        used.add(ore, 48);
        var missing = new KeyCounter();
        missing.add(ore, 16);
        var plan = new CraftingPlan(new GenericStack(iron, 64), 435, true, false,
                used, new KeyCounter(), missing, Map.of(treePattern(), 64L));
        if (phase == 3) {
            var amount = BigInteger.valueOf(5_000_000_000_000_000_000L);
            var available = BigInteger.valueOf(48);
            ExactPlanReports.attach(plan, new ExactPlanReport(amount.multiply(BigInteger.TWO), Map.of(
                    iron, new ExactPlanReport.Amounts(BigInteger.ZERO, BigInteger.ZERO, amount),
                    ore, new ExactPlanReport.Amounts(available, amount.subtract(available), BigInteger.ZERO)), true));
        }
        set(menu, "ae2lt$loopSearchLimit", phase != 2);
        menu.setPlan(ThunderboltCraftingPlanSummary.fromPlan(plan));
    }

    private static void serverChecks(ServerPlayer player) throws Exception {
        var iron = AEItemKey.of(Items.IRON_INGOT);
        long[] live = {100}, observed = {0}, missing = {20}, extractable = {100};
        int[] reads = {0};
        MEStorage storage = new MEStorage() {
            public Component getDescription() { return Component.literal("probe"); }
            public void getAvailableStacks(KeyCounter out) { reads[0]++; out.set(iron, live[0]); }
            public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
                require(mode == Actionable.SIMULATE, "snapshot must not extract materials");
                return Math.min(amount, extractable[0]);
            }
        };
        var storageService = proxy(IStorageService.class, (name, args) -> switch (name) {
            case "getInventory" -> storage;
            case "getCachedInventory" -> storage.getAvailableStacks();
            default -> null;
        });
        var plan = new CraftingPlan(new GenericStack(iron, 1), 435, false, false,
                new KeyCounter(), new KeyCounter(), new KeyCounter(), Map.of());
        boolean[] offline = {false};
        var service = proxy(ICraftingService.class, (name, args) -> switch (name) {
            case "beginCraftingCalculation" -> {
                var requester = (ICraftingSimulationRequester) args[1];
                var snapshot = new NetworkCraftingSimulationState(storageService, requester.getActionSource());
                observed[0] = snapshot.extract(iron, Long.MAX_VALUE, Actionable.SIMULATE);
                yield CompletableFuture.completedFuture(plan);
            }
            case "submitJob" -> offline[0] ? CraftingSubmitResult.CPU_OFFLINE
                    : CraftingSubmitResult.missingIngredient(new GenericStack(iron, missing[0]));
            default -> null;
        });
        var grid = proxy(IGrid.class, (name, args) -> switch (name) {
            case "getCraftingService" -> service;
            case "getStorageService" -> storageService;
            default -> null;
        });
        var node = proxy(IGridNode.class, (name, args) -> name.equals("getGrid") ? grid : null);
        var host = new Host(node);
        host.setLevel(player.serverLevel());
        var serverMenu = new CraftConfirmMenu(17, player.getInventory(), host);
        serverMenu.planJob(iron, 1, CalculationStrategy.REPORT_MISSING_ITEMS);
        require(reads[0] == 1 && observed[0] == 100, "initial stock capture");
        set(serverMenu, "ae2lt$showReport", true);
        set(serverMenu, "result", plan);
        extractable[0] = 80;
        serverMenu.startJob();
        serverMenu.startJob();
        live[0] = 500;
        serverMenu.replan();
        require(reads[0] == 1 && observed[0] == 80, "frozen replan read live stock or deducted retry twice");
        set(serverMenu, "ae2lt$showReport", true);
        set(serverMenu, "result", plan);
        missing[0] = 5;
        extractable[0] = 75;
        serverMenu.startJob();
        serverMenu.replan();
        require(reads[0] == 1 && observed[0] == 75, "second replan did not keep reduced snapshot");
        extractable[0] = 500;
        serverMenu.planJob(iron, 1, CalculationStrategy.REPORT_MISSING_ITEMS);
        require(reads[0] == 2 && observed[0] == 500, "new request did not get fresh stock");
        var seed = AEItemKey.of(Items.DIAMOND);
        var output = AEItemKey.of(Items.PAPER);
        var member = appeng.api.crafting.PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(seed, 1), new GenericStack(iron, 1)),
                List.of(new GenericStack(seed, 1), new GenericStack(output, 1)));
        var payload = new com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload(
                List.of(new com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern(
                        com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot.fromItemStack(
                                member, player.serverLevel().registryAccess()), 1)),
                List.of(new GenericStack(seed, 1)), List.of(new GenericStack(iron, 1)),
                List.of(new GenericStack(output, 1)), 1, 1, true);
        var item = (com.moakiee.ae2lt.item.ClosedLoopPatternItem)
                com.moakiee.ae2lt.registry.ModItems.CLOSED_LOOP_PATTERN.get();
        var macro = new com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails(
                AEItemKey.of(item.createStack(payload, player.serverLevel().registryAccess())),
                payload, player.serverLevel(), java.util.UUID.randomUUID());
        var loop = com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan.wrapIfNeeded(
                new CraftingPlan(new GenericStack(output, 1), 8, false, false,
                        new KeyCounter(), new KeyCounter(), new KeyCounter(), Map.of(macro, 1L)));
        set(serverMenu, "result", loop);
        set(serverMenu, "selectedCpu", proxy(ICraftingCPU.class, (name, args) -> null));
        offline[0] = true;
        serverMenu.startJob();
        require(((CraftingReportMenuState) serverMenu).ae2lt$getSubmitErrorText().equals(
                Component.translatable("gui.ae2lt.crafting_error.unsupported_cpu")),
                "server submission did not capture the unsupported loop CPU reason");
        offline[0] = false;
        set(serverMenu, "result", plan);
        serverMenu.startJob();
        require(((CraftingReportMenuState) serverMenu).ae2lt$getSubmitErrorText().getString().isEmpty(),
                "retry retained a previous loop CPU error for an ordinary ingredient failure");
    }

    private static Component errorText(CraftErrorScreen screen) throws Exception {
        var overrides = (Map<?, ?>) field(screen, "textOverrides").get(screen);
        return ((appeng.client.gui.TextOverride) overrides.get("errorText")).getContent();
    }

    private static IPatternDetails treePattern() {
        return new IPatternDetails() {
            public AEItemKey getDefinition() { return AEItemKey.of(Items.PAPER); }
            public List<GenericStack> getOutputs() { return List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1)); }
            public IInput[] getInputs() { return new IInput[] {new IInput() {
                public GenericStack[] getPossibleInputs() { return new GenericStack[]{new GenericStack(AEItemKey.of(Items.IRON_ORE), 1)}; }
                public long getMultiplier() { return 1; }
                public boolean isValid(AEKey key, Level level) { return AEItemKey.of(Items.IRON_ORE).equals(key); }
                public AEKey getRemainingKey(AEKey key) { return null; }
            }}; }
        };
    }

    private static appeng.client.gui.me.crafting.CraftConfirmScreen nativeScreen(Minecraft mc) {
        return new appeng.client.gui.me.crafting.CraftConfirmScreen(menu, mc.player.getInventory(), Component.empty(),
                StyleManager.loadStyleDoc("/screens/craft_confirm.json"));
    }

    private static com.lowdragmc.lowdraglib2.gui.ui.ModularUI ui() throws Exception {
        return (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(report, "reportUi").get(report);
    }

    private static Object jeiRuntime() throws Exception {
        var type = Class.forName("com.moakiee.ae2lt.integration.jei.JeiBookmarkAccessImpl");
        var runtime = type.getDeclaredField("runtime");
        runtime.setAccessible(true);
        return runtime.get(null);
    }

    private static void clickStyle(int button) throws Exception {
        var anchor = (Button) field(report, "terminalStyleAnchor").get(report);
        require(!report.children().contains(anchor), "toolbar anchor still draws or receives input");
        clickAt(anchor.getX() + 8, anchor.getY() + 8, button);
    }

    private static void clickNative(Button button, int mouseButton) {
        clickAt(button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2, mouseButton);
    }

    private static void clickAt(int x, int y, int button) {
        var screen = Minecraft.getInstance().screen;
        screen.mouseClicked(x, y, button);
        screen.mouseReleased(x, y, button);
    }

    private static void retry() {
        var button = Minecraft.getInstance().screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(appeng.core.localization.GuiText.CraftErrorRetry.text().getString()))
                .findFirst().orElseThrow();
        clickNative(button, 0);
    }

    private static void capture(String name) throws Exception {
        var mc = Minecraft.getInstance();
        try (var pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            pixels.writeToFile(mc.gameDirectory.toPath().resolve(name));
        }
    }

    private static int intField(Object target, String name) throws Exception { return (int) field(target, name).get(target); }
    private static void set(Object target, String name, Object value) throws Exception { field(target, name).set(target, value); }
    private static java.lang.reflect.Field field(Object target, String name) throws Exception {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try { var f = c.getDeclaredField(name); f.setAccessible(true); return f; }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, BiFunction<String, Object[], Object> handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, args) -> {
            if (m.getName().equals("hashCode")) return System.identityHashCode(p);
            if (m.getName().equals("equals")) return p == args[0];
            if (m.getName().equals("toString")) return "ReportProbe:" + type.getSimpleName();
            return handler.apply(m.getName(), args);
        });
    }

    private static final class Host extends BlockEntity implements ISubMenuHost, IActionHost {
        private final IGridNode node;
        Host(IGridNode node) { super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState()); this.node = node; }
        public IGridNode getActionableNode() { return node; }
        public void returnToMainMenu(Player player, ISubMenu menu) { }
        public ItemStack getMainMenuIcon() { return new ItemStack(Items.CRAFTING_TABLE); }
    }

    private static final class UiMenu extends CraftConfirmMenu {
        int retries, cpuForward, cpuBackward, backs;
        UiMenu(Inventory inventory) { super(18, inventory, new Host(null)); }
        @Override public void startJob() { clearError(); retries++; }
        @Override public void cycleSelectedCPU(boolean forward) { if (forward) cpuForward++; else cpuBackward++; }
        @Override public void goBack() { backs++; }
        @Override public void removed(Player player) { }
    }
}
