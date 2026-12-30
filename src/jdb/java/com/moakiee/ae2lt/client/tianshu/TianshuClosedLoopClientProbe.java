package com.moakiee.ae2lt.client.tianshu;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.slot.AppEngSlot;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.utils.KeyState;
import com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopResultPage;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuEncodingMode;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.registry.ModItems;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Opt-in, disposable integrated-client acceptance probe. Select only this JDB source with
 * scripts/tianshu-closed-loop-client-test.init.gradle. No production classes are patched.
 * Reflection is observation only: UI roots, field identity, pages, row window, and tab bounds.
 * All edits enter Screen.mouseClicked/mouseReleased, keyPressed (Ctrl+A), and charTyped;
 * scrolling enters Screen.mouseScrolled. Never invokes widget callbacks or menu edit methods.
 * Server mutation is limited to the fixture world, opening its real part menu, and cursor fixtures.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class TianshuClosedLoopClientProbe {
    private static final String ENABLED = "ae2lt.closedLoopClientProbe";
    private static final String PREFIX = "TIANSHU_CLOSED_LOOP_QA";
    private static final String REPORT_NAME = "tianshu-closed-loop-probe.txt";
    private static final BlockPos CABLE = new BlockPos(0, 100, 0);
    private static final List<Step> STEPS = new ArrayList<>();
    private static final StringBuilder REPORT = new StringBuilder();
    private static final Item[] INPUTS = {Items.IRON_ORE, Items.GOLD_ORE, Items.COPPER_ORE,
            Items.COBBLESTONE, Items.SAND, Items.CLAY_BALL, Items.OAK_LOG, Items.RAW_IRON};
    private static final Item[] OUTPUTS = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT,
            Items.STONE, Items.GLASS, Items.BRICK, Items.CHARCOAL, Items.IRON_NUGGET};
    private static final long[] COPIES = {7, 23, 13, 17, 19, 29, 31, 1};
    private static boolean done, worldRequested, initialized;
    private static int startupTicks, totalTicks, stepIndex, stepTicks, renderedFrames, screenshots;
    private static int containerId = -1;
    private static long renderSerial;
    private static UUID playerId;
    private static Screen lastRenderedScreen;
    private static String runTag;
    private static volatile boolean serverPending;
    private static volatile Throwable serverFailure;
    private static volatile Capture capture;
    private static TianshuPatternEncodingTermScreen<?> terminal;
    private static List<SlotPosition> originalMemberPositions, originalOutputPositions;
    private static Bounds originalExecutionBounds, originalStoredBounds;

    private TianshuClosedLoopClientProbe() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean(ENABLED) || done) return;
        var mc = Minecraft.getInstance();
        try {
            require(mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("build/tianshu-closed-loop-client"),
                    "refuse to touch a non-isolated game directory: " + mc.gameDirectory);
            mc.options.pauseOnLostFocus = false;
            if (++totalTicks > 12000) throw new AssertionError("global timeout at " + currentStep());
            if (serverFailure != null) throw new AssertionError("integrated server assertion failed", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null) {
                requestWorld(mc);
                if (++startupTicks > 2400) throw new AssertionError("timeout creating disposable flat world");
                return;
            }
            if (!initialized) {
                initialized = true;
                playerId = mc.player.getUUID();
                runTag = "closed-loop-" + System.currentTimeMillis();
                Files.writeString(reportPath(), PREFIX + " RUNNING\n");
                record("RUN " + runTag + " gameDirectory=" + mc.gameDirectory);
                record("INPUT screen mouseClicked/released; Ctrl+A via KeyState.scoped; screen charTyped; screen mouseScrolled");
                record("FIXTURE server creates cable/terminal and prepares cursor; no fake slot, draft, mode, multiplier or member setter calls");
                mc.getWindow().setWindowed(1200, 900);
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
                buildSteps();
                stepTicks = 0;
                return;
            }
            if (++stepTicks > 600) throw new AssertionError("stage timeout: " + currentStep());
            if (serverPending) return;
            if (capture != null) {
                var shot = capture;
                if (!shot.completed) return;
                require(Files.isRegularFile(shot.path) && Files.size(shot.path) > 100,
                        "native screenshot missing/empty: " + shot.path + " callback=" + shot.feedback);
                record("SCREENSHOT " + shot.label + " file=" + shot.path.getFileName()
                        + " bytes=" + Files.size(shot.path) + " renderedFrames=" + shot.frames
                        + " renderSerial=" + shot.renderSerial + " callback=" + shot.feedback);
                screenshots++;
                capture = null;
                stepTicks = 0;
                renderedFrames = 0;
                return;
            }
            // Leave real network/server ticks and actual rendering between every input and assertion.
            if (stepTicks < 10) return;
            if ((mc.screen instanceof TianshuPatternEncodingTermScreen<?>
                    || mc.screen instanceof TianshuClosedLoopPatternConfigScreen<?>)
                    && (lastRenderedScreen != mc.screen || renderedFrames < 2)) return;
            if (stepIndex >= STEPS.size()) {
                require(screenshots == 18, "all eighteen required rendered checkpoints saved");
                finish(null);
                return;
            }
            var step = STEPS.get(stepIndex);
            record("STEP " + (stepIndex + 1) + "/" + STEPS.size() + " " + step.name);
            step.action.run();
            stepIndex++;
            stepTicks = 0;
            renderedFrames = 0;
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    /** Captures the actual framebuffer after this exact screen has rendered twice, never in init/tick. */
    @SubscribeEvent
    public static void rendered(ScreenEvent.Render.Post event) {
        if (!Boolean.getBoolean(ENABLED) || done) return;
        lastRenderedScreen = event.getScreen();
        renderedFrames++;
        renderSerial++;
        var shot = capture;
        if (shot == null || shot.requested || event.getScreen() != shot.screen) return;
        if (++shot.frames < 2) return;
        try {
            require(Minecraft.getInstance().screen == shot.screen, "screenshot screen still current");
            if (shot.page != null) require(page().equals(shot.page), "screenshot page still " + shot.page);
            shot.requested = true;
            shot.renderSerial = renderSerial;
            var mc = Minecraft.getInstance();
            event.getGuiGraphics().flush();
            Screenshot.grab(mc.gameDirectory, shot.path.getFileName().toString(), mc.getMainRenderTarget(), message -> {
                shot.feedback = message.getString();
                shot.completed = true;
            });
        } catch (Throwable failure) {
            serverFailure = failure;
        }
    }

    private static void requestWorld(Minecraft mc) {
        if (worldRequested || mc.getOverlay() != null
                || !(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) return;
        require(Boolean.getBoolean("ae2lt.closedLoopGenerateWorld"), "isolated auto-generation must be enabled");
        worldRequested = true;
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel("ClosedLoop-" + System.currentTimeMillis(),
                new LevelSettings("Closed-loop native UI validation", GameType.CREATIVE, false,
                        Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(0, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .createWorldDimensions(), mc.screen);
    }

    private static void buildSteps() {
        step("create real terminal fixture with PartHelper", () -> onServer(player -> {
            var level = player.serverLevel();
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(.5, 101, 2.5);
            player.getInventory().clearContent();
            PartHelper.setPart(level, CABLE, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            PartHelper.setPart(level, CABLE, Direction.SOUTH, player, ModItems.TIANSHU_PATTERN_ENCODING_TERMINAL.get());
            level.setBlockAndUpdate(CABLE.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
            require(PartHelper.getPart(level, CABLE, Direction.SOUTH) != null, "real terminal part placed");
            record("PASS fixture real flat world, cable, creative energy and wired terminal");
        }));
        step("open the real part menu", () -> onServer(player -> {
            player.closeContainer();
            var part = PartHelper.getPart(player.serverLevel(), CABLE, Direction.SOUTH);
            require(part instanceof appeng.parts.AEBasePart, "terminal is a real AE part");
            MenuOpener.open(TianshuPatternEncodingTermMenu.TYPE, player,
                    MenuLocators.forPart((appeng.parts.AEBasePart) part));
            require(player.containerMenu instanceof TianshuPatternEncodingTermMenu, "server terminal menu opened");
        }));
        step("click closed-loop mode tab", () -> {
            terminal = terminal();
            containerId = menu().containerId;
            clickMode(TianshuEncodingMode.CLOSED_LOOP);
        });
        serverCheck("closed-loop mode action reached server", m -> require(m.tianshuMode == TianshuEncodingMode.CLOSED_LOOP,
                "server mode CLOSED_LOOP"));
        step("inspect native inline tree", () -> {
            require(menu().tianshuMode == TianshuEncodingMode.CLOSED_LOOP, "client mode CLOSED_LOOP");
            require(control("closedLoopExecMultiplier") instanceof TextField
                    && control("closedLoopStoredMultiplier") instanceof TextField, "inline native TextFields");
            control("closedLoopDetail");
            savePanelGeometry();
            capture("01-panel-empty");
        });
        step("type inline execution multiplier using Ctrl+A and charTyped", () -> replace("closedLoopExecMultiplier", "3"));
        serverCheck("inline execution multiplier is authoritative", m -> multipliers(m, 3, 1));
        step("type inline stored multiplier using Ctrl+A and charTyped", () -> replace("closedLoopStoredMultiplier", "5"));
        serverCheck("inline stored multiplier is authoritative", m -> multipliers(m, 3, 5));
        step("capture synchronized inline multiplier fields", () -> {
            values("closedLoopExecMultiplier", "3", "closedLoopStoredMultiplier", "5");
            capture("02-panel-multipliers");
        });

        // Every member enters through the real panel slot and its normal InventoryActionPacket.
        for (int i = 0; i < INPUTS.length; i++) {
            final int member = i;
            cursor("member " + i + " encoded pattern", () -> pattern(member));
            step("click inline member fake slot " + i, () -> {
                require(ItemStack.isSameItemSameComponents(menu().getCarried(), pattern(member)), "member cursor synchronized");
                clickSlot(menu().getClosedLoopMemberSlots().get(member));
            });
            serverCheck("member " + i + " placed via fake-slot packet without consuming cursor", m -> {
                member(m, member, member, 1);
                require(ItemStack.isSameItemSameComponents(m.getCarried(), pattern(member)), "fake slot did not consume cursor");
            });
        }
        cursor("primary output diamond marker", () -> new ItemStack(Items.DIAMOND));
        step("click inline primary output fake slot", () -> clickSlot(menu().getClosedLoopOutputSlots().getFirst()));
        serverCheck("primary output marker placed through original packet", m -> output(m, true));
        cursor("empty cursor for fake-slot clearing", () -> ItemStack.EMPTY);
        step("clear inline primary output by empty-hand left click", () -> {
            require(menu().getCarried().isEmpty(), "empty cursor synchronized");
            clickSlot(menu().getClosedLoopOutputSlots().getFirst());
        });
        serverCheck("empty-hand click cleared primary output", m -> output(m, false));
        cursor("restore primary output fixture cursor", () -> new ItemStack(Items.DIAMOND));
        step("restore output marker with actual slot click", () -> clickSlot(menu().getClosedLoopOutputSlots().getFirst()));
        serverCheck("restored output marker is authoritative", m -> output(m, true));
        cursor("empty cursor before opening detail", () -> ItemStack.EMPTY);
        step("capture populated inline panel", () -> capture("03-panel-populated"));
        step("open details through closedLoopDetail", () -> clickControl("closedLoopDetail"));
        step("inspect members page and single native UI root", () -> {
            require(page().equals("MEMBERS"), "detail defaults to MEMBERS");
            var ui = ui();
            var fields = (TextField[]) field(details(), "memberAmounts");
            require(fields.length == 5, "five native visible member fields");
            require(ui.getAllElements().stream().filter(e -> e instanceof TextField).count() == 7,
                    "single detail tree owns five member fields and two multipliers");
            for (int row = 0; row < 5; row++) {
                require(control("memberAmount" + row) == fields[row], "member field identity " + row);
                control("move_up" + row);
                control("move_down" + row);
            }
            assertDetailSlots(0);
            capture("04-detail-members");
        });
        long[] firstPageCopies = {7, 11, 13, 17, 19};
        for (int i = 0; i < firstPageCopies.length; i++) {
            final int index = i;
            final long copies = firstPageCopies[i];
            step("edit visible member amount " + i, () -> replace("memberAmount" + index, Long.toString(copies)));
            serverCheck("member amount " + i + " reached server", m -> member(m, index, index, copies));
        }
        step("capture typed member amounts", () -> capture("05-detail-member-amounts"));
        step("focus row zero then scroll without retargeting the focused edit", () -> {
            clickControl("memberAmount0");
            var oldField = number("memberAmount0");
            require(oldField.isFocused(), "member row zero focused before scroll");
            scrollTo(1);
            require(!oldField.isFocused(), "scroll must blur a rebound visible member row");
            // A real character after scrolling must neither finish the old edit nor edit the new row.
            Minecraft.getInstance().screen.charTyped('9', 0);
            require(!oldField.isFocused(), "stale character does not reacquire focus");
        });
        serverCheck("focused-before-scroll character writes neither old nor new member", m -> {
            member(m, 0, 0, 7);
            member(m, 1, 1, 11);
            member(m, 5, 5, 1);
        });
        step("verify rebound text and scroll-relative slots", () -> {
            require(number("memberAmount0").getValue().equals("11"), "row zero shows member one after scroll");
            assertDetailSlots(1);
            capture("06-detail-focused-scroll");
        });
        step("edit rebound first visible row", () -> replace("memberAmount0", "23"));
        serverCheck("first visible row edits dynamic member index one", m -> {
            member(m, 0, 0, 7);
            member(m, 1, 1, 23);
        });
        step("edit rebound fifth visible row", () -> replace("memberAmount4", "29"));
        serverCheck("fifth visible row edits dynamic member index five", m -> member(m, 5, 5, 29));
        step("scroll to member six", () -> scrollTo(6));
        step("edit member six through reused row zero", () -> {
            assertDetailSlots(6);
            replace("memberAmount0", "31");
        });
        serverCheck("scroll six maps row zero to member six", m -> {
            member(m, 1, 1, 23);
            member(m, 6, 6, 31);
        });
        step("move dynamic member down through move_down0", () -> clickControl("move_down0"));
        serverCheck("move down swaps server patterns and copy counts at indices six/seven", m -> {
            member(m, 6, 7, 1);
            member(m, 7, 6, 31);
        });
        step("move member back through move_up1", () -> clickControl("move_up1"));
        serverCheck("move up restores server patterns and counts", m -> {
            member(m, 6, 6, 31);
            member(m, 7, 7, 1);
        });
        step("capture scrolled members after reorder", () -> capture("07-detail-scrolled-reorder"));
        step("clear visible member seven by empty-hand slot click", () -> {
            require(menu().getCarried().isEmpty(), "member clear cursor empty");
            clickSlot(menu().getClosedLoopMemberSlots().get(7));
        });
        serverCheck("member seven cleared by original fake slot protocol", m -> {
            require(m.getClosedLoopMemberSlots().get(7).getItem().isEmpty(), "member seven filter empty");
            require(m.getClosedLoopMemberCopies(7) == 0, "cleared member copies zero");
            member(m, 6, 6, 31);
        });
        cursor("restore cleared member seven", () -> pattern(7));
        step("place into scrolled detail member slot seven", () -> clickSlot(menu().getClosedLoopMemberSlots().get(7)));
        serverCheck("detail placement uses actual dynamic slot index", m -> member(m, 7, 7, 1));
        cursor("empty cursor before page navigation", () -> ItemStack.EMPTY);

        pageStep("page_outputs", "OUTPUTS", "08-detail-outputs");
        step("output page has only its five visible output slots", () -> {
            require(menu().getClosedLoopMemberSlots().stream().noneMatch(AppEngSlot::isActive), "member slots hidden on outputs");
            var first = menu().getClosedLoopOutputSlots().getFirst();
            require(first.isActive() && first.x == 13 && first.y == TianshuPatternConfigLayout.HEADER_HEIGHT + 4,
                    "output marker relocated into detail row zero");
        });
        step("clear primary marker from detail output slot", () -> clickSlot(menu().getClosedLoopOutputSlots().getFirst()));
        serverCheck("detail output empty-hand clear reached server", m -> output(m, false));
        cursor("detail output marker cursor", () -> new ItemStack(Items.DIAMOND));
        step("place primary marker from detail output slot", () -> clickSlot(menu().getClosedLoopOutputSlots().getFirst()));
        serverCheck("detail output placement reached server", m -> output(m, true));
        cursor("empty cursor before result pages", () -> ItemStack.EMPTY);
        pageStep("page_inputs", "EXTERNAL_INPUTS", "09-detail-inputs");
        step("external-input page reply has current revision", () -> resultPage(ClosedLoopResultPage.Kind.EXTERNAL_INPUTS));
        pageStep("page_seeds", "SEEDS", "10-detail-seeds");
        step("seed page reply has current revision", () -> resultPage(ClosedLoopResultPage.Kind.SEEDS));
        pageStep("page_settings", "SETTINGS", "11-detail-settings-before");
        step("detail multiplier field identity and initial values", () -> {
            require(control("executionMultiplier") == field(details(), "executionMultiplier"), "detail execution native field");
            require(control("storedMultiplier") == field(details(), "storedMultiplier"), "detail stored native field");
            values("executionMultiplier", "3", "storedMultiplier", "5");
            require(menu().getClosedLoopMemberSlots().stream().noneMatch(AppEngSlot::isActive)
                    && menu().getClosedLoopOutputSlots().stream().noneMatch(AppEngSlot::isActive), "settings hides fake slots");
        });
        step("edit detail execution multiplier", () -> replace("executionMultiplier", "7"));
        serverCheck("detail execution action reached server", m -> multipliers(m, 7, 5));
        step("edit detail stored multiplier", () -> replace("storedMultiplier", "11"));
        serverCheck("detail stored action reached server", m -> multipliers(m, 7, 11));
        step("capture synchronized detail settings", () -> {
            values("executionMultiplier", "7", "storedMultiplier", "11");
            capture("12-detail-settings-after");
        });
        pageStep("page_members", "MEMBERS", "13-detail-members-return");
        step("members tab resets scroll and restores fake slot positions", () -> {
            require(scrollbar().getCurrentScroll() == 0, "page re-entry resets row window");
            assertDetailSlots(0);
        });
        step("return through button_back", () -> clickControl("button_back"));
        step("verify returned inline fields and all slot coordinates", () -> {
            require(Minecraft.getInstance().screen == terminal, "back returns original terminal instance");
            assertPanelRestored();
            capture("14-panel-returned");
        });
        serverCheck("detail return preserves complete server draft", TianshuClosedLoopClientProbe::finalDraft);
        step("switch to processing through actual mode tab", () -> clickMode(TianshuEncodingMode.PROCESSING));
        serverCheck("processing action changes mode and retains closed-loop draft", m -> {
            require(m.tianshuMode == TianshuEncodingMode.PROCESSING, "server processing mode");
            finalDraft(m);
        });
        step("processing hides inline tree and member/output hit targets", () -> {
            require(menu().tianshuMode == TianshuEncodingMode.PROCESSING, "client processing mode");
            require(!visibleInTree(control("closedLoopExecMultiplier"))
                    && !visibleInTree(control("closedLoopStoredMultiplier")), "processing hides closed-loop fields");
            require(!number("closedLoopExecMultiplier").isFocused() && !number("closedLoopStoredMultiplier").isFocused(),
                    "processing releases closed-loop numeric focus");
            require(menu().getClosedLoopMemberSlots().stream().allMatch(TianshuClosedLoopClientProbe::slotHidden)
                    && menu().getClosedLoopOutputSlots().stream().allMatch(TianshuClosedLoopClientProbe::slotHidden),
                    "processing removes closed-loop fake-slot hit targets");
            capture("15-processing");
        });
        step("switch back through actual closed-loop mode tab", () -> clickMode(TianshuEncodingMode.CLOSED_LOOP));
        serverCheck("mode round trip preserves complete server draft", m -> {
            require(m.tianshuMode == TianshuEncodingMode.CLOSED_LOOP, "server mode restored");
            finalDraft(m);
        });
        step("verify restored panel after mode round trip", () -> {
            assertPanelRestored();
            for (int i = 0; i < COPIES.length; i++) {
                require(menu().closedLoopDraftSync.copies(i) == COPIES[i], "client draft copies " + i);
                require(ItemStack.isSameItemSameComponents(menu().getClosedLoopMemberSlots().get(i).getItem(), pattern(i)),
                        "client member retained " + i);
            }
            capture("16-panel-mode-roundtrip");
        });
        step("reopen details to verify retained native form", () -> clickControl("closedLoopDetail"));
        step("reopened detail binds authoritative first five copies", () -> {
            require(page().equals("MEMBERS"), "reopened detail starts on members");
            assertDetailSlots(0);
            for (int i = 0; i < 5; i++) require(number("memberAmount" + i).getValue().equals(Long.toString(COPIES[i])),
                    "reopened native member amount " + i);
        });
        pageStep("page_settings", "SETTINGS", "17-detail-reopened-settings");
        step("reopened detail multipliers survive mode round trip", () -> values("executionMultiplier", "7", "storedMultiplier", "11"));
        step("return again through actual back control", () -> clickControl("button_back"));
        step("final real-render panel geometry checkpoint", () -> {
            assertPanelRestored();
            capture("18-panel-final");
        });
        serverCheck("final authoritative mode, cursor, members, marker and multipliers", m -> {
            require(m.tianshuMode == TianshuEncodingMode.CLOSED_LOOP, "final server mode");
            require(m.getCarried().isEmpty(), "final cursor empty");
            finalDraft(m);
        });
    }

    private static void pageStep(String id, String expected, String screenshot) {
        step("click tab " + id, () -> clickControl(id));
        step("assert and render tab " + expected, () -> {
            require(page().equals(expected), "selected page " + expected);
            require(scrollbar().getCurrentScroll() == 0, "tab resets row window: " + expected);
            capture(screenshot);
        });
    }

    private static void step(String name, CheckedRunnable action) { STEPS.add(new Step(name, action)); }

    private static void serverCheck(String name, Consumer<TianshuPatternEncodingTermMenu> assertion) {
        step("server assertion: " + name, () -> onServer(player -> {
            var m = serverMenu(player);
            assertion.accept(m);
            record("PASS SERVER " + name);
        }));
    }

    private static void cursor(String label, StackFactory stack) {
        step("fixture cursor: " + label, () -> onServer(player -> {
            var m = serverMenu(player);
            m.setCarried(stack.create().copy());
            m.broadcastChanges();
        }));
        step("wait for synchronized fixture cursor: " + label, () ->
                require(ItemStack.matches(menu().getCarried(), stack.create()), "fixture cursor synchronized: " + label));
    }

    private static void onServer(Consumer<ServerPlayer> action) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        require(server != null && !serverPending, "one pending server operation");
        serverPending = true;
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(playerId);
                require(player != null, "real integrated server player");
                action.accept(player);
            } catch (Throwable failure) {
                serverFailure = failure;
            } finally {
                serverPending = false;
            }
        });
    }

    private static TianshuPatternEncodingTermMenu serverMenu(ServerPlayer player) {
        require(player.containerMenu instanceof TianshuPatternEncodingTermMenu, "same real server terminal remains open");
        var result = (TianshuPatternEncodingTermMenu) player.containerMenu;
        require(result.containerId == containerId, "server/client container IDs match");
        return result;
    }

    private static TianshuPatternEncodingTermScreen<?> terminal() {
        require(Minecraft.getInstance().screen instanceof TianshuPatternEncodingTermScreen<?>, "real terminal screen is current");
        return (TianshuPatternEncodingTermScreen<?>) Minecraft.getInstance().screen;
    }

    private static TianshuClosedLoopPatternConfigScreen<?> details() {
        require(Minecraft.getInstance().screen instanceof TianshuClosedLoopPatternConfigScreen<?>, "real detail screen is current");
        return (TianshuClosedLoopPatternConfigScreen<?>) Minecraft.getInstance().screen;
    }

    private static TianshuPatternEncodingTermMenu menu() {
        var screen = Minecraft.getInstance().screen;
        if (screen instanceof TianshuPatternEncodingTermScreen<?> s) return s.getMenu();
        return details().getMenu();
    }

    private static ModularUI ui() {
        var screen = Minecraft.getInstance().screen;
        var ui = (ModularUI) field(screen, screen instanceof TianshuPatternEncodingTermScreen<?> ? "closedLoopUi" : "ui");
        require(ui != null, "mounted native UI root");
        return ui;
    }

    private static UIElement control(String id) {
        var matches = ui().ui.selectId(id).toList();
        require(matches.size() == 1, "exactly one native UI control: " + id);
        return matches.getFirst();
    }

    private static TextField number(String id) {
        require(control(id) instanceof TextField, "native TextField " + id);
        return (TextField) control(id);
    }

    private static String page() { return field(details(), "page").toString(); }

    private static com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows scrollbar() {
        return (com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows) field(details(), "scrollbar");
    }

    private static void clickControl(String id) {
        var control = control(id);
        require(control.isActiveInHierarchy() && visibleInTree(control), "accessible native control " + id);
        var b = bounds(control);
        require(b.width > 0 && b.height > 0, "laid out native control " + id);
        click(b.x + b.width / 2.0, b.y + b.height / 2.0, 0);
    }

    private static void clickMode(TianshuEncodingMode mode) {
        var screen = terminal();
        var tabs = (Map<?, ?>) field(screen, "modeTabs");
        require(tabs.get(mode) instanceof AbstractWidget, "native mode tab " + mode);
        var tab = (AbstractWidget) tabs.get(mode);
        require(tab.active && tab.visible, "mode tab accessible " + mode);
        click(tab.getX() + tab.getWidth() / 2.0, tab.getY() + tab.getHeight() / 2.0, 0);
    }

    private static void clickSlot(AppEngSlot slot) {
        require(slot.isActive() && slot.x >= 0 && slot.y >= 0, "visible native fake slot " + slot.index);
        var screen = Minecraft.getInstance().screen;
        int left = screen instanceof TianshuPatternEncodingTermScreen<?> s ? s.getGuiLeft() : details().getGuiLeft();
        int top = screen instanceof TianshuPatternEncodingTermScreen<?> s ? s.getGuiTop() : details().getGuiTop();
        click(left + slot.x + 8, top + slot.y + 8, 0);
    }

    private static void click(double x, double y, int button) {
        var screen = Minecraft.getInstance().screen;
        require(screen != null && x >= 0 && y >= 0 && x < screen.width && y < screen.height,
                "click inside current screen at " + x + "," + y);
        screen.mouseMoved(x, y);
        // Production screen.mouseClicked refreshes the correct private root's hover state.
        boolean handled = screen.mouseClicked(x, y, button);
        screen.mouseReleased(x, y, button);
        require(handled, "screen handled mouse click at " + x + "," + y);
    }

    private static void replace(String id, String value) {
        clickControl(id);
        var field = number(id);
        require(field.isFocused(), "mouse click focused native number " + id);
        var screen = Minecraft.getInstance().screen;
        KeyState.Source ctrl = code -> code == GLFW.GLFW_KEY_LEFT_CONTROL || code == GLFW.GLFW_KEY_RIGHT_CONTROL;
        try (var ignored = KeyState.scoped(ctrl)) {
            require(screen.keyPressed(GLFW.GLFW_KEY_A, 0, GLFW.GLFW_MOD_CONTROL), "screen accepts Ctrl+A " + id);
            require(field.getHighlighted().equals(field.getValue()), "Ctrl+A selects entire native value " + id);
            screen.keyReleased(GLFW.GLFW_KEY_A, 0, GLFW.GLFW_MOD_CONTROL);
        }
        for (char c : value.toCharArray()) require(screen.charTyped(c, 0), "screen accepts digit " + c + " in " + id);
        require(field.getValue().equals(value) && !field.isError(), "native number accepted replacement " + id + "=" + value);
    }

    private static void scrollTo(int target) {
        var screen = details();
        int old = scrollbar().getCurrentScroll();
        for (int i = 0; old != target && i < TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS; i++) {
            require(screen.mouseScrolled(screen.getGuiLeft() + 80, screen.getGuiTop() + 55, 0, target > old ? -1 : 1),
                    "screen handles member wheel");
            int next = scrollbar().getCurrentScroll();
            require(next == old + (target > old ? 1 : -1), "wheel advances exactly one member row");
            old = next;
        }
        require(old == target, "member scroll reached " + target);
    }

    private static void assertDetailSlots(int scroll) {
        require(scrollbar().getCurrentScroll() == scroll, "native row window " + scroll);
        var slots = menu().getClosedLoopMemberSlots();
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            boolean visible = i >= scroll && i < scroll + 5;
            require(slot.isActive() == visible, "detail member slot active index " + i);
            if (visible) require(slot.x == 13 && slot.y == TianshuPatternConfigLayout.HEADER_HEIGHT
                    + (i - scroll) * TianshuPatternConfigLayout.ROW_HEIGHT + 4, "detail slot coordinate index " + i);
            else require(slot.x < 0 && slot.y < 0, "off-page detail slot hidden " + i);
        }
    }

    private static void resultPage(ClosedLoopResultPage.Kind kind) {
        var m = menu();
        var result = m.getClosedLoopResultPage(kind, 0);
        require(result != null && result.revision() == m.closedLoopResultRevision && result.kind() == kind,
                "server result page response current: " + kind);
        require(m.getClosedLoopMemberSlots().stream().noneMatch(AppEngSlot::isActive)
                && m.getClosedLoopOutputSlots().stream().noneMatch(AppEngSlot::isActive), "result page hides edit slots");
        record("PASS RESULT " + kind + " revision=" + result.revision() + " entries=" + result.entries().size());
    }

    private static void values(String first, String firstValue, String second, String secondValue) {
        require(number(first).getValue().equals(firstValue), first + " displays " + firstValue);
        require(number(second).getValue().equals(secondValue), second + " displays " + secondValue);
    }

    private static ItemStack pattern(int index) {
        return PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(INPUTS[index]), 1)),
                List.of(new GenericStack(AEItemKey.of(OUTPUTS[index]), 1)));
    }

    private static void member(TianshuPatternEncodingTermMenu m, int slot, int fixture, long copies) {
        require(ItemStack.isSameItemSameComponents(m.getClosedLoopMemberSlots().get(slot).getItem(), pattern(fixture)),
                "server member pattern at " + slot + " is fixture " + fixture);
        require(m.getClosedLoopMemberSlots().get(slot).getItem().getCount() == 1, "member ghost count remains one");
        require(m.getClosedLoopMemberCopies(slot) == copies && m.closedLoopDraftSync.copies(slot) == copies,
                "server member copies " + slot + " expected " + copies + " actual " + m.getClosedLoopMemberCopies(slot));
    }

    private static void output(TianshuPatternEncodingTermMenu m, boolean present) {
        var stack = m.getClosedLoopOutputSlots().getFirst().getItem();
        require(stack.isEmpty() != present, "server primary output presence " + present);
        if (present) {
            var generic = GenericStack.fromItemStack(stack);
            require(generic != null && generic.what().equals(AEItemKey.of(Items.DIAMOND)) && generic.amount() == 1,
                    "server primary output is diamond mark of one");
        }
        require(m.closedLoopDraftSync.outputRole(0) == (present ? 1 : 0), "synchronized primary output role");
    }

    private static void multipliers(TianshuPatternEncodingTermMenu m, int execution, int stored) {
        require(m.closedLoopExecutionSeedMultiplier == execution && m.closedLoopStoredTaskMultiplier == stored
                && m.closedLoopSeedMultiplier == execution, "server multipliers expected " + execution + "/" + stored
                + " actual " + m.closedLoopExecutionSeedMultiplier + "/" + m.closedLoopStoredTaskMultiplier);
    }

    private static void finalDraft(TianshuPatternEncodingTermMenu m) {
        multipliers(m, 7, 11);
        for (int i = 0; i < COPIES.length; i++) member(m, i, i, COPIES[i]);
        for (int i = COPIES.length; i < m.getClosedLoopMemberSlots().size(); i++)
            require(m.getClosedLoopMemberSlots().get(i).getItem().isEmpty(), "unused server member remains empty " + i);
        output(m, true);
    }

    private static void savePanelGeometry() {
        originalMemberPositions = positions(menu().getClosedLoopMemberSlots());
        originalOutputPositions = positions(menu().getClosedLoopOutputSlots());
        originalExecutionBounds = bounds(control("closedLoopExecMultiplier"));
        originalStoredBounds = bounds(control("closedLoopStoredMultiplier"));
        record("GEOMETRY inline origin=" + terminal().getGuiLeft() + "," + terminal().getGuiTop()
                + " execution=" + originalExecutionBounds + " stored=" + originalStoredBounds
                + " members=" + originalMemberPositions + " outputs=" + originalOutputPositions);
    }

    private static void assertPanelRestored() {
        terminal();
        require(menu().tianshuMode == TianshuEncodingMode.CLOSED_LOOP, "restored panel closed-loop mode");
        values("closedLoopExecMultiplier", "7", "closedLoopStoredMultiplier", "11");
        require(visibleInTree(control("closedLoopExecMultiplier")) && visibleInTree(control("closedLoopStoredMultiplier")),
                "inline multiplier fields visible after return");
        require(bounds(control("closedLoopExecMultiplier")).equals(originalExecutionBounds)
                && bounds(control("closedLoopStoredMultiplier")).equals(originalStoredBounds), "inline multiplier bounds restored");
        require(positions(menu().getClosedLoopMemberSlots()).equals(originalMemberPositions), "every inline member coordinate/active flag restored");
        require(positions(menu().getClosedLoopOutputSlots()).equals(originalOutputPositions), "every inline output coordinate/active flag restored");
        output(menu(), true);
        record("PASS GEOMETRY restored inline native fields and all member/output coordinates");
    }

    private static boolean slotHidden(AppEngSlot slot) {
        return !slot.isActive() || slot.x < 0 || slot.y < 0;
    }

    private static List<SlotPosition> positions(List<AppEngSlot> slots) {
        return slots.stream().map(s -> new SlotPosition(s.x, s.y, s.isActive())).toList();
    }

    private static boolean visibleInTree(UIElement element) {
        for (var current = element; current != null; current = current.getParent()) {
            if (!current.isVisible() || !current.isDisplayed()) return false;
        }
        return true;
    }

    private static Bounds bounds(UIElement element) {
        return new Bounds(Math.round(element.getPositionX()), Math.round(element.getPositionY()),
                Math.round(element.getSizeWidth()), Math.round(element.getSizeHeight()));
    }

    private static Object field(Object target, String name) {
        require(target != null, "reflection observation target " + name);
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field f = type.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
                // A production field may move to a base screen during migration.
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("cannot observe field " + name, e);
            }
        }
        throw new AssertionError("missing observation field " + target.getClass().getName() + "." + name);
    }

    private static void capture(String label) {
        require(capture == null, "one pending screenshot");
        var screen = Minecraft.getInstance().screen;
        require(screen != null, "screenshot has current screen");
        String page = screen instanceof TianshuClosedLoopPatternConfigScreen<?> ? page() : null;
        capture = new Capture(screen, page, label,
                Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots").resolve(runTag + "-" + label + ".png"));
    }

    private static String currentStep() {
        return stepIndex < STEPS.size() ? (stepIndex + 1) + ":" + STEPS.get(stepIndex).name : "completion";
    }

    private static Path reportPath() { return Minecraft.getInstance().gameDirectory.toPath().resolve(REPORT_NAME); }

    private static synchronized void record(String message) {
        REPORT.append(message).append('\n');
        System.out.println(PREFIX + " " + message);
    }

    private static synchronized void finish(Throwable failure) {
        if (done) return;
        done = true;
        String status = PREFIX + (failure == null ? " PASS: closed-loop native client regression complete"
                : " FAIL: " + currentStep() + " " + failure);
        record((failure == null ? "COVERED " : "PLANNED_COVERAGE (stopped early; inspect STEP/PASS SERVER records) ")
                + "inline/detail digit input + server authority; all five tabs; dynamic rows; focus-scroll guard;"
                + " real member/output place+clear; dynamic move up/down; processing round trip; back field/slot geometry; rendered screenshots=" + screenshots);
        record("LIMITS wired integrated-server UI/draft validation only; processing patterns are interaction fixtures,"
                + " not an authoring-valid closed loop; empty computed result pages are checked for current-revision replies."
                + " No encode/upload/discovery/seed-refill execution, wireless, multiplayer latency, resize sweep or production build was tested by this probe.");
        if (failure != null) {
            var trace = new StringWriter();
            failure.printStackTrace(new PrintWriter(trace));
            record(trace.toString());
        }
        String result = status + "\n" + REPORT;
        System.out.println(result);
        try { Files.writeString(reportPath(), result); }
        catch (Exception writeFailure) { writeFailure.printStackTrace(); }
        Minecraft.getInstance().stop();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @FunctionalInterface private interface CheckedRunnable { void run() throws Exception; }
    @FunctionalInterface private interface StackFactory { ItemStack create(); }
    private record Step(String name, CheckedRunnable action) {}
    private record SlotPosition(int x, int y, boolean active) {}
    private record Bounds(int x, int y, int width, int height) {}
    private static final class Capture {
        final Screen screen;
        final String page, label;
        final Path path;
        int frames;
        long renderSerial;
        boolean requested;
        volatile boolean completed;
        volatile String feedback;
        Capture(Screen screen, String page, String label, Path path) {
            this.screen = screen;
            this.page = page;
            this.label = label;
            this.path = path;
        }
    }
}
