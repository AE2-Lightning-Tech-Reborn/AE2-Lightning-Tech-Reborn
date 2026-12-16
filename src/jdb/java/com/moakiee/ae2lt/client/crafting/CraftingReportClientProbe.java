package com.moakiee.ae2lt.client.crafting;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.*;
import appeng.api.storage.ISubMenuHost;
import appeng.api.storage.MEStorage;
import appeng.client.gui.me.crafting.CraftErrorScreen;
import appeng.client.gui.style.StyleManager;
import appeng.crafting.CraftingPlan;
import appeng.crafting.execution.CraftingSubmitResult;
import appeng.crafting.inv.NetworkCraftingSimulationState;
import appeng.menu.ISubMenu;
import appeng.menu.me.crafting.CraftConfirmMenu;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Opt-in native UI/Mixin acceptance in a disposable world. Excluded from release jars. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class CraftingReportClientProbe {
    private static int phase, ticks;
    private static boolean done;
    private static volatile boolean serverPassed;
    private static volatile Throwable serverFailure;
    private static AE2LtCraftConfirmScreen report;
    private static UiMenu menu;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (done || !Boolean.getBoolean("ae2lt.loopReportProbe")) return;
        var mc = Minecraft.getInstance();
        try {
            if (phase == 0) {
                if (mc.gui.overlay() != null || !(mc.gui.screen() instanceof TitleScreen
                        || mc.gui.screen() instanceof AccessibilityOnboardingScreen)) return;
                phase++;
                mc.createWorldOpenFlows().createFreshLevel("Loop-" + System.currentTimeMillis(),
                        new LevelSettings("Loop", GameType.CREATIVE,
                                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                                true, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.gui.screen());
                return;
            }
            if (++ticks > 3600) throw new AssertionError("Timed out loading loop test");
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 20 != 0) return;
            if (serverFailure != null) throw new AssertionError("server checks", serverFailure);
            switch (phase) {
                case 1 -> {
                    mc.getSingleplayerServer().execute(() -> {
                        try {
                            serverChecks(mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()));
                            serverPassed = true;
                        } catch (Throwable failure) { serverFailure = failure; }
                    });
                }
                case 2 -> {
                    if (!serverPassed) return;
                    menu = new UiMenu(mc.player.getInventory());
                    mc.player.containerMenu = menu;
                    report = new AE2LtCraftConfirmScreen(menu, mc.player.getInventory(), Component.empty(),
                            StyleManager.loadStyleDoc("/screens/ae2lt_craft_confirm.json"));
                    mc.gui.setScreen(report);
                    menu.submitError = new CraftConfirmMenu.SyncableSubmitResult(CraftingSubmitResult.CPU_OFFLINE);
                    var error = new CraftErrorScreen(report, CraftingSubmitErrorCode.CPU_OFFLINE, null);
                    mc.gui.setScreen(error);
                    require(errorText(error).equals(appeng.core.localization.GuiText.CraftErrorCpuOffline.text()),
                            "native offline text changed before diagnostics arrived");
                    set(menu, "ae2lt$submitErrorText", Component.translatable(
                            "gui.ae2lt.crafting_error.unsupported_cpu"));
                }
                case 3 -> {
                    require(mc.gui.screen().children().stream().filter(Button.class::isInstance)
                            .map(Button.class::cast).filter(b -> b.visible).count() == 3,
                            "error popup must have exactly three actions");
                    require(mc.gui.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .anyMatch(b -> b.getMessage().getString().equals(Component.translatable(
                                    "gui.ae2lt.crafting_report.replan").getString())), "explicit replan label");
                    var error = (CraftErrorScreen) mc.gui.screen();
                    var expected = Component.translatable("gui.ae2lt.crafting_error.unsupported_cpu");
                    require(errorText(error).equals(expected), "late submission diagnostics did not update the popup");
                    for (String reason : List.of("unsupported_cpu", "wrong_tianshu", "auto_loop_disabled",
                            "settings_changed", "members_unavailable", "cpu_disconnected", "no_matching_cpu",
                            "selection_excluded", "matching_cpu_too_small")) {
                        var text = Component.translatable("gui.ae2lt.crafting_error." + reason);
                        require(mc.font.split(text, 200).size() * mc.font.lineHeight <= 30,
                                "submission diagnostic overlaps the error controls: " + reason);
                    }
                    menu.clearError();
                    var update = CraftErrorScreen.class.getDeclaredMethod("updateBeforeRender");
                    update.setAccessible(true);
                    update.invoke(error);
                    require(errorText(error).equals(appeng.core.localization.GuiText.CraftErrorCpuOffline.text()),
                            "cleared submission diagnostics stayed on screen");
                    require(((CraftingReportMenuState) (Object) menu).ae2lt$getSubmitErrorText().getString().isEmpty(),
                            "clearError retained the previous submission diagnostic");
                    java.nio.file.Files.writeString(mc.gameDirectory.toPath().resolve("loop-report-result.txt"), "PASS");
                    done = true;
                    mc.stop();
                }
            }
            phase++;
        } catch (Throwable failure) {
            done = true;
            failure.printStackTrace();
            System.out.println("LOOP_REPORT_FAIL " + failure);
            mc.stop();
        }
    }

    private static void serverChecks(ServerPlayer player) throws Exception {
        var iron = AEItemKey.of(Items.IRON_INGOT);
        long[] live = {100}, observed = {0}, missing = {20}, extractable = {100};
        int[] reads = {0};
        MEStorage storage = new MEStorage() {
            public Component getDescription() { return Component.literal("probe"); }
            public void getAvailableStacks(KeyCounter out) { reads[0]++; out.set(iron, live[0]); }
            public long extract(AEKey key, long amount, Actionable mode, appeng.api.networking.security.IActionSource source) {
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
        var grid = proxy(IGrid.class, (name, args) -> name.equals("getCraftingService") ? service
                : name.equals("getStorageService") ? storageService : null);
        var node = proxy(IGridNode.class, (name, args) -> name.equals("getGrid") ? grid : null);
        var host = new Host(node);
        host.setLevel(player.level());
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
                                member, player.level().registryAccess()), 1)),
                List.of(new GenericStack(seed, 1)), List.of(new GenericStack(iron, 1)),
                List.of(new GenericStack(output, 1)), 1, 1, true);
        var item = (com.moakiee.ae2lt.item.ClosedLoopPatternItem)
                com.moakiee.ae2lt.registry.ModItems.CLOSED_LOOP_PATTERN.get();
        var macro = new com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails(
                AEItemKey.of(item.createStack(payload, player.level().registryAccess())),
                payload, player.level(), java.util.UUID.randomUUID());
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
        Host(IGridNode node) { super(BlockEntityTypes.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState()); this.node = node; }
        public IGridNode getActionableNode() { return node; }
        public void returnToMainMenu(Player player, ISubMenu menu) { }
        public ItemStack getMainMenuIcon() { return new ItemStack(Items.CRAFTING_TABLE); }
    }

    private static final class UiMenu extends CraftConfirmMenu {
        UiMenu(Inventory inventory) { super(18, inventory, new Host(null)); }
        @Override public void removed(Player player) { }
    }
}
