package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.GridHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.*;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.client.gui.me.crafting.*;
import appeng.core.definitions.AEBlocks;
import appeng.menu.MenuOpener;
import appeng.menu.locator.*;
import appeng.menu.me.crafting.*;

import com.moakiee.ae2lt.block.*;
import com.moakiee.ae2lt.blockentity.*;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.client.crafting.AE2LtCraftAmountScreen;
import com.moakiee.ae2lt.client.crafting.AE2LtCraftConfirmScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen;
import com.moakiee.ae2lt.crafting.big.*;
import com.moakiee.ae2lt.logic.craft.*;
import com.moakiee.ae2lt.logic.tianshu.*;
import com.moakiee.ae2lt.registry.*;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.thunderbolt.core.storage.big.*;

import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.math.BigInteger;
import java.util.*;

/** Opt-in real native UI + packet test. Run only in the isolated BigIntProbe world. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class BigIntegerNativeUiProbe {
    private static final BlockPos BASE = new BlockPos(0, 100, 0);
    private static final boolean LONG_REQUEST = Boolean.getBoolean("ae2lt.bigNativeProbe.long");
    private static final BigInteger N = LONG_REQUEST ? BigInteger.valueOf(750_000_000L)
            : BigInteger.TEN.pow(100).add(BigInteger.valueOf(12345));
    private static DriveBlockEntity drive;
    private static TianshuSupercomputerControllerBlockEntity cpu;
    private static MatrixControllerBlockEntity matrix;
    private static MatrixPatternStorageBlockEntity patterns;
    private static BigMatrixRecipe recipe;
    private static appeng.parts.AEBasePart terminal;
    private static appeng.blockentity.networking.WirelessAccessPointBlockEntity access;
    private static int phase, ticks, shiftWaits;
    private static boolean wireless, finished, checkedBack, worldRequested;
    private static volatile Throwable failure;

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void server(java.util.function.Consumer<ServerPlayer> action) {
        var mc = Minecraft.getInstance();
        var uuid = mc.player.getUUID();
        mc.getSingleplayerServer()
                .execute(
                        () -> {
                            try {
                                action.accept(
                                        mc.getSingleplayerServer().getPlayerList().getPlayer(uuid));
                            } catch (Throwable e) {
                                failure = e;
                            }
                        });
    }

    private static MenuHostLocator locator() {
        return wireless ? MenuLocators.forInventorySlot(0) : MenuLocators.forPart(terminal);
    }

    @SubscribeEvent
    public static void pause(ServerTickEvent.Pre event) {
        if (Boolean.getBoolean("ae2lt.bigNativeProbe")
                && cpu != null
                && cpu.bigCrafting().job() != null) cpu.bigCrafting().job().suspended = true;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.bigNativeProbe") || finished) return;
        var mc = Minecraft.getInstance();
        if (Boolean.getBoolean("ae2lt.bigNativeProbe.createWorld") && !worldRequested
                && mc.getOverlay() == null
                && (mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen
                        || mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen)) {
            worldRequested = true;
            mc.options.pauseOnLostFocus = false;
            var rules = new net.minecraft.world.level.GameRules();
            rules.getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("AmountProbe-" + System.currentTimeMillis(),
                    new net.minecraft.world.level.LevelSettings("Amount input probe",
                            net.minecraft.world.level.GameType.CREATIVE, false,
                            net.minecraft.world.Difficulty.PEACEFUL, true, rules,
                            net.minecraft.world.level.WorldDataConfiguration.DEFAULT),
                    new net.minecraft.world.level.levelgen.WorldOptions(0, false, false),
                    access -> access.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                            .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
                            .createWorldDimensions(), mc.screen);
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (++ticks % 30 != 0) return;
        try {
            if (failure != null) throw new AssertionError("Server probe failed", failure);
            System.out.println("NATIVE_UI_PHASE phase=" + phase + " wireless=" + wireless
                    + " back=" + checkedBack + " screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()));
            switch (phase) {
                case 0 ->
                        server(
                                p -> {
                                    build(p.serverLevel());
                                    p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                                    p.getAbilities().flying = true;
                                    p.onUpdateAbilities();
                                    p.teleportTo(p.serverLevel(), 15, 111, 5, Set.of(), 90, 0);
                                });
                case 1 ->
                        server(
                                p -> {
                                    cpu.scanNow();
                                    matrix.scanAndForm(p);
                                    require(
                                            cpu.isFormed() && matrix.isBigCraftingAvailable(),
                                            "fixture formation failed");
                                    var cp =
                                            (TianshuSupercomputerPortBlockEntity)
                                                    p.serverLevel()
                                                            .getBlockEntity(cpu.getPortPos());
                                    var mp =
                                            (MatrixPortBlockEntity)
                                                    p.serverLevel()
                                                            .getBlockEntity(
                                                                    MatrixMultiblockScanner
                                                                            .worldPos(
                                                                                    BASE.offset(
                                                                                            22, 12,
                                                                                            4),
                                                                                    new BlockPos(
                                                                                            6, 5,
                                                                                            3),
                                                                                    Direction
                                                                                            .EAST));
                                    var node = drive.getMainNode().getNode();
                                    GridHelper.createConnection(node, cp.getMainNode().getNode());
                                    GridHelper.createConnection(node, mp.getMainNode().getNode());
                                    terminal =
                                            PartHelper.setPart(
                                                    p.serverLevel(),
                                                    BASE.offset(14, 10, 6),
                                                    Direction.NORTH,
                                                    p,
                                                    ModItems.TIANSHU_PATTERN_ENCODING_TERMINAL
                                                            .get());
                                    place(
                                            p.serverLevel(),
                                            BASE.offset(14, 10, 7),
                                            AEBlocks.WIRELESS_ACCESS_POINT
                                                    .block()
                                                    .defaultBlockState());
                                    access =
                                            (appeng.blockentity.networking
                                                            .WirelessAccessPointBlockEntity)
                                                    p.serverLevel()
                                                            .getBlockEntity(BASE.offset(14, 10, 7));
                                });
                case 2 ->
                        server(
                                p -> {
                                    GridHelper.createConnection(
                                            drive.getMainNode().getNode(),
                                            terminal.getMainNode().getNode());
                                    GridHelper.createConnection(
                                            drive.getMainNode().getNode(),
                                            access.getMainNode().getNode());
                                    var item =
                                            ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL
                                                    .get();
                                    var stack = new ItemStack(item);
                                    appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER
                                            .link(
                                                    stack,
                                                    GlobalPos.of(
                                                            p.level().dimension(),
                                                            access.getBlockPos()));
                                    item.injectAEPower(
                                            stack, item.getAEMaxPower(stack), Actionable.MODULATE);
                                    p.getInventory().setItem(0, stack);
                                    BigStorageOps.insert(
                                            cpu.getGrid().getStorageService().getInventory(),
                                            AEItemKey.of(Items.OAK_LOG),
                                            N,
                                            Actionable.MODULATE,
                                            appeng.api.networking.security.IActionSource.empty());
                                });
                case 3 ->
                        server(
                                p -> {
                                    if (wireless) {
                                        var item =
                                                ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL
                                                        .get();
                                        var h =
                                                item.getMenuHost(
                                                        p, MenuLocators.forInventorySlot(0), null);
                                        System.out.println(
                                                "WIRELESS_DIAG host="
                                                        + h.getClass()
                                                        + " node="
                                                        + h.getActionableNode()
                                                        + " grid="
                                                        + cpu.getGrid()
                                                        + " accessActive="
                                                        + access.isActive()
                                                        + " player="
                                                        + p.position()
                                                        + " range="
                                                        + access.getRange()
                                                        + " link="
                                                        + item.getLinkedPosition(
                                                                p.getInventory().getItem(0)));
                                    }
                                    CraftAmountMenu.open(
                                            p, locator(), AEItemKey.of(Items.OAK_PLANKS), 1);
                                });
                case 4 -> {
                    require(
                            mc.screen instanceof AE2LtCraftAmountScreen,
                            "native amount screen missing: " + mc.screen);
                    var screen = (AE2LtCraftAmountScreen) mc.screen;
                    require(((BigAmountMenu) screen.getMenu()).ae2lt$bigAvailable(), "exact input not available");
                    var order = N.multiply(BigInteger.valueOf(4));
                    var editor = amountEditor();
                    if (checkedBack) require(editor.getValue().equals(order.toString()), "Back changed exact input");
                    editor.setText("not a quantity", true);
                    clickAmountControl("amountConfirm");
                    require(mc.screen == screen, "invalid quantity left the amount screen");
                    editor.setText(order.toString(), true);
                    clickAmountControl("amountPlus0");
                    require(editor.getValue().equals(order.add(BigInteger.ONE).toString()), "plus button rounded");
                    editor.setText(order.toString(), true);
                    // Desktop Shift state requests AE2 auto-start.
                    // This acceptance flow intentionally exercises the manual Start button.
                    if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
                        require(++shiftWaits <= 20, "Shift remained held during the manual-start probe");
                        System.out.println("NATIVE_UI_WAIT_SHIFT_RELEASE");
                        return;
                    }
                    shiftWaits = 0;
                    System.out.println("NATIVE_UI_CONFIRM amount=" + editor.getValue());
                    shot("amount");
                    clickAmountControl("amountConfirm");
                }
                case 5 -> server(p -> System.out.println("NATIVE_UI_SERVER menu=" + p.containerMenu.getClass().getSimpleName()
                        + " autoStart=" + (p.containerMenu instanceof CraftConfirmMenu m && m.autoStart)
                        + " bigBusy=" + cpu.bigCrafting().busy()));
                case 6 -> {
                    require(
                            mc.screen instanceof AE2LtCraftConfirmScreen,
                            "existing confirmation report missing: " + mc.screen);
                    var menu = ((AE2LtCraftConfirmScreen) mc.screen).getMenu();
                    require(((com.moakiee.thunderbolt.api.crafting.CraftingRequestMenu) menu).thunderbolt$isExactRequest()
                            != LONG_REQUEST, "request chose the wrong long/exact route");
                    require(
                            menu.getPlan() != null && !menu.getPlan().isSimulation(),
                            "exact plan not executable");
                    if (LONG_REQUEST) {
                        server(p -> {
                            try {
                                var result = CraftConfirmMenu.class.getDeclaredField("result");
                                result.setAccessible(true);
                                var plan = (appeng.api.networking.crafting.ICraftingPlan) result.get(p.containerMenu);
                                require(!(plan instanceof BigCraftingPlan), "3G request entered BigInteger backend");
                                require(plan.finalOutput().amount() == 3_000_000_000L,
                                        "3G request was truncated before submission");
                            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                        });
                    } else {
                        var report = ExactPlanReports.get(menu.getPlan());
                        require(
                                report.entries().get(AEItemKey.of(Items.OAK_LOG)).stored().equals(N),
                                "confirmation stock rounded");
                        require(
                                report.entries()
                                        .get(AEItemKey.of(Items.OAK_PLANKS))
                                        .crafting()
                                        .equals(N.multiply(BigInteger.valueOf(4))),
                                "confirmation output rounded");
                    }
                    shot("confirm");
                    if (!checkedBack) {
                        checkedBack = true;
                        menu.goBack();
                        phase = 3;
                    } else {
                        menu.cycleSelectedCPU(true);
                        menu.startJob();
                    }
                }
                case 7 ->
                        server(
                                p -> {
                                    if (LONG_REQUEST) {
                                        var stock = BigStorageOps.snapshot(cpu.getGrid().getStorageService().getInventory(),
                                                IActionSource.empty());
                                        require(!cpu.bigCrafting().busy(), "3G request started an exact job");
                                        require(N.multiply(BigInteger.valueOf(4)).equals(stock.get(AEItemKey.of(Items.OAK_PLANKS))),
                                                "3G output did not settle in storage: " + stock);
                                        require(stock.getOrDefault(AEItemKey.of(Items.OAK_LOG), BigInteger.ZERO).signum() == 0,
                                                "3G request consumed the wrong raw quantity");
                                        if (!wireless) {
                                            BigStorageOps.extract(cpu.getGrid().getStorageService().getInventory(),
                                                    AEItemKey.of(Items.OAK_PLANKS), N.multiply(BigInteger.valueOf(4)),
                                                    Actionable.MODULATE, IActionSource.empty());
                                            BigStorageOps.insert(cpu.getGrid().getStorageService().getInventory(),
                                                    AEItemKey.of(Items.OAK_LOG), N, Actionable.MODULATE, IActionSource.empty());
                                        }
                                        return;
                                    }
                                    require(
                                            cpu.bigCrafting().busy(),
                                            "native Start did not retain exact job; stock="
                                                    + BigStorageOps.snapshot(cpu.getGrid().getStorageService().getInventory(),
                                                            IActionSource.empty()));
                                    require(
                                            cpu.getGrid()
                                                    .getCraftingService()
                                                    .getCpus()
                                                    .contains(cpu.bigCrafting().cpu()),
                                            "exact job missing from native CPU list");
                                    MenuOpener.open(CraftingStatusMenu.TYPE, p, locator());
                                });
                case 8 -> {
                    if (LONG_REQUEST) {
                        if (!wireless) {
                            wireless = true;
                            checkedBack = false;
                            phase = 2;
                        } else {
                            finished = true;
                            System.out.println("LONG_NATIVE_UI_CONFIRMED wired+wireless 3G amount+confirm+back+start+settlement");
                            server(p -> p.closeContainer());
                            if (Boolean.getBoolean("ae2lt.bigNativeProbe.stop")) mc.stop();
                        }
                        break;
                    }
                    require(
                            mc.screen instanceof CraftingStatusScreen,
                            "native status screen missing");
                    var m = ((CraftingStatusScreen) mc.screen).getMenu();
                    var entry =
                            m.cpuList.cpus().stream()
                                    .filter(c -> c.currentJob() != null)
                                    .findFirst()
                                    .orElseThrow();
                    m.selectCpu(entry.serial());
                }
                case 9 -> {
                    var statusField = CraftingCPUScreen.class.getDeclaredField("status");
                    statusField.setAccessible(true);
                    var status = (CraftingStatus) statusField.get(mc.screen);
                    require(
                            status != null
                                    && status.getEntries().stream()
                                            .anyMatch(
                                                    e ->
                                                            ((BigStatusEntry) e).ae2lt$amounts()
                                                                    != null),
                            "native status lost exact counts");
                    shot("status");
                    ((CraftingStatusScreen) mc.screen).getMenu().cancelCrafting();
                }
                case 10 ->
                        server(
                                p -> {
                                    require(!cpu.bigCrafting().busy(), "native Cancel failed");
                                    require(
                                            BigStorageOps.snapshot(
                                                            cpu.getGrid()
                                                                    .getStorageService()
                                                                    .getInventory(),
                                                            appeng.api.networking.security
                                                                    .IActionSource.empty())
                                                    .get(AEItemKey.of(Items.OAK_LOG))
                                                    .equals(N),
                                            "native cancel did not refund exact raw");
                                    MenuOpener.open(
                                            wireless
                                                    ? com.moakiee.ae2lt.menu
                                                            .TianshuWirelessPatternEncodingTermMenu
                                                            .TYPE
                                                    : com.moakiee.ae2lt.menu
                                                            .TianshuPatternEncodingTermMenu.TYPE,
                                            p,
                                            locator());
                                });
                case 11 -> {
                    require(
                            mc.screen instanceof TianshuPatternEncodingTermScreen,
                            "original terminal missing");
                    var m = ((TianshuPatternEncodingTermScreen<?>) mc.screen).getMenu();
                    require(
                            N.equals(m.getBigStock(AEItemKey.of(Items.OAK_LOG))),
                            "terminal stock display lost precision");
                    shot("terminal");
                    verifyProcessingAmount((TianshuPatternEncodingTermScreen<?>) mc.screen);
                    if (!wireless) {
                        wireless = true;
                        checkedBack = false;
                        phase = 2;
                    } else {
                        finished = true;
                        System.out.println(
                                "BIGINT_NATIVE_UI_CONFIRMED wired+wireless"
                                        + " amount+confirm+start+status+cancel+stock");
                        server(p -> p.closeContainer());
                        if (Boolean.getBoolean("ae2lt.bigNativeProbe.stop")) mc.stop();
                    }
                }
            }
            phase++;
        } catch (Throwable e) {
            finished = true;
            e.printStackTrace();
            System.out.println((LONG_REQUEST ? "LONG" : "BIGINT") + "_NATIVE_UI_FAILED phase=" + phase + " wireless=" + wireless);
            if (Boolean.getBoolean("ae2lt.bigNativeProbe.stop")) mc.stop();
        }
    }

    private static void verifyProcessingAmount(TianshuPatternEncodingTermScreen<?> parent) throws Exception {
        var mc = Minecraft.getInstance();
        var key = appeng.api.stacks.AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER);
        var initial = new appeng.api.stacks.GenericStack(key, key.getAmountPerUnit());
        var result = new java.util.concurrent.atomic.AtomicReference<appeng.api.stacks.GenericStack>();
        var constructor = Class.forName("com.moakiee.ae2lt.client.tianshu.TianshuSetProcessingPatternAmountScreen")
                .getDeclaredConstructor(TianshuPatternEncodingTermScreen.class,
                        appeng.api.stacks.GenericStack.class, java.util.function.Consumer.class);
        constructor.setAccessible(true);
        var amountScreen = (net.minecraft.client.gui.screens.Screen) constructor.newInstance(
                parent, initial, (java.util.function.Consumer<appeng.api.stacks.GenericStack>) result::set);
        mc.setScreen(amountScreen);
        var editor = amountEditor();
        require(editor.isFocused(), "processing quantity editor should initially be focused");
        int enter = org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
        for (String invalid : List.of("not a quantity", "1000000")) {
            editor.setText(invalid, true);
            require(amountScreen.keyPressed(enter, 0, 0) && mc.screen == amountScreen && result.get() == null,
                    "processing quantity accepted " + invalid);
        }
        editor.setText("1+1", true);
        require(amountScreen.keyPressed(enter, 0, 0), "processing quantity did not handle Enter");
        require(mc.screen == parent && result.get() != null && result.get().amount() == initial.amount() * 2,
                "processing quantity did not convert the fluid unit and return to the terminal");
    }

    private static void shot(String name) {
        var mc = Minecraft.getInstance();
        Screenshot.grab(
                mc.gameDirectory,
                (LONG_REQUEST ? "native-long-" : "native-big-") + (wireless ? "wireless-" : "wired-") + name + ".png",
                mc.getMainRenderTarget(),
                t -> {});
    }

    private static void build(ServerLevel level) {
        for (int x = -8; x <= 38; x++)
            for (int y = 94; y <= 120; y++)
                for (int z = -8; z <= 16; z++)
                    if (!level.getBlockState(new BlockPos(x, y, z)).isAir())
                        level.setBlockAndUpdate(
                                new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
        var direction = Direction.EAST;
        var cpuPos = BASE.offset(4, 10, 4);
        var matrixPos = BASE.offset(22, 12, 4);
        for (int x = 0; x < 7; x++)
            for (int y = 0; y < 7; y++)
                for (int z = 0; z < 7; z++) {
                    var local = new BlockPos(x, y, z);
                    var state =
                            switch (TianshuMultiblockTemplate.roleAt(local)) {
                                case CASING ->
                                        ModBlocks.TIANSHU_SUPERCOMPUTER_CASING
                                                .get()
                                                .defaultBlockState();
                                case COOLING ->
                                        ModBlocks.PHASE_CHANGE_COOLING_UNIT
                                                .get()
                                                .defaultBlockState();
                                case GLASS ->
                                        ModBlocks.TIANSHU_SUPERCOMPUTER_GLASS
                                                .get()
                                                .defaultBlockState();
                                case CONTROLLER ->
                                        ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER
                                                .get()
                                                .defaultBlockState()
                                                .setValue(
                                                        TianshuSupercomputerControllerBlock.FACING,
                                                        direction);
                                case PORT_CANDIDATE ->
                                        (local.equals(TianshuMultiblockTemplate.LOWER_PORT)
                                                        ? ModBlocks.TIANSHU_SUPERCOMPUTER_PORT.get()
                                                        : ModBlocks.PHASE_CHANGE_COOLING_UNIT.get())
                                                .defaultBlockState();
                                case CORE_RESERVED ->
                                        (local.equals(new BlockPos(3, 3, 3))
                                                        ? ModBlocks
                                                                .MULTIDIMENSIONAL_SUPERCOMPUTING_UNIT
                                                                .get()
                                                        : ModBlocks.TIANSHU_BLANK_UNIT.get())
                                                .defaultBlockState();
                                case IGNORED -> Blocks.AIR.defaultBlockState();
                            };
                    place(
                            level,
                            TianshuMultiblockScanner.worldPos(cpuPos, local, direction),
                            state);
                }
        BlockPos patternPos = null;
        var portLocal = new BlockPos(6, 5, 3);
        for (var entry : MatrixMultiblockTemplate.entries()) {
            var local = entry.localPos();
            var world = MatrixMultiblockScanner.worldPos(matrixPos, local, direction);
            var state =
                    switch (entry.role()) {
                        case CASING ->
                                ModBlocks.MATTER_WARPING_MATRIX_CASING.get().defaultBlockState();
                        case CONSTRAINT_FRAME ->
                                ModBlocks.MATTER_WARPING_MATRIX_CONSTRAINT_FRAME
                                        .get()
                                        .defaultBlockState();
                        case GLASS ->
                                ModBlocks.MATTER_WARPING_MATRIX_GLASS.get().defaultBlockState();
                        case CONTROLLER ->
                                ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER
                                        .get()
                                        .defaultBlockState()
                                        .setValue(MatrixControllerBlock.FACING, direction);
                        case PORT_CANDIDATE ->
                                (local.equals(portLocal)
                                                ? ModBlocks.MATTER_WARPING_MATRIX_PORT.get()
                                                : ModBlocks.MATTER_WARPING_MATRIX_CONSTRAINT_FRAME
                                                        .get())
                                        .defaultBlockState();
                        case PATTERN_BAY -> {
                            if (patternPos == null) {
                                patternPos = world;
                                yield ModBlocks.MATTER_WARPING_MATRIX_PATTERN_STORAGE_T1
                                        .get()
                                        .defaultBlockState();
                            }
                            yield Blocks.AIR.defaultBlockState();
                        }
                        case CRAFTING_BAY ->
                                (local.equals(MatrixMultiblockTemplate.CRAFTING_CENTER_LOCAL)
                                                ? ModBlocks
                                                        .MATTER_WARPING_MATRIX_MULTIDIMENSIONAL_MAIN_CORE
                                                        .get()
                                                : ModBlocks.TIANSHU_BLANK_UNIT.get())
                                        .defaultBlockState();
                        case EMPTY -> Blocks.AIR.defaultBlockState();
                    };
            place(level, world, state);
        }
        var drivePos = BASE.offset(new BlockPos(14, 10, 4));
        var powerPos = drivePos.above();
        place(level, drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        place(level, powerPos, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory()
                .setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));
        cpu = (TianshuSupercomputerControllerBlockEntity) level.getBlockEntity(cpuPos);
        matrix = (MatrixControllerBlockEntity) level.getBlockEntity(matrixPos);
        patterns = (MatrixPatternStorageBlockEntity) level.getBlockEntity(patternPos);
        recipe = planks(level);
        patterns.getInventory().setStackInSlot(0, recipe.definition().toStack());
    }

    private static void place(ServerLevel level, BlockPos pos, BlockState state) {
        level.getChunkAt(pos);
        level.setBlock(pos, state, 3);
    }

    private static BigMatrixRecipe planks(ServerLevel level) {
        var holder =
                level.getRecipeManager()
                        .byKey(ResourceLocation.parse("minecraft:oak_planks"))
                        .orElseThrow();
        var recipe = new RecipeHolder<CraftingRecipe>(holder.id(), (CraftingRecipe) holder.value());
        var input = new ItemStack[9];
        Arrays.fill(input, ItemStack.EMPTY);
        input[0] = new ItemStack(Items.OAK_LOG);
        var encoded =
                PatternDetailsHelper.encodeCraftingPattern(
                        recipe, input, new ItemStack(Items.OAK_PLANKS, 4), false, false);
        var decoded = PatternDetailsHelper.decodePattern(encoded, level);
        return Objects.requireNonNull(
                BigMatrixRecipe.capture(
                        decoded, List.of(Map.of(AEItemKey.of(Items.OAK_LOG), 1L)), level));
    }
    static TextField amountEditor() {
        return (TextField) amountControl("amountInput");
    }

    static void clickAmountControl(String id) {
        var element = amountControl(id);
        var screen = Minecraft.getInstance().screen;
        double x = element.getPositionX() + element.getSizeWidth() / 2.0;
        double y = element.getPositionY() + element.getSizeHeight() / 2.0;
        screen.mouseClicked(x, y, 0);
        if (Minecraft.getInstance().screen == screen) screen.mouseReleased(x, y, 0);
    }

    private static UIElement amountControl(String id) {
        return ModularUI.of(Minecraft.getInstance().screen).ui.selectId(id).findFirst().orElseThrow();
    }

}
