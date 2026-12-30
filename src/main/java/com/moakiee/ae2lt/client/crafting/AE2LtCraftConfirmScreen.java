package com.moakiee.ae2lt.client.crafting;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.api.config.Settings;
import appeng.client.gui.Icon;
import appeng.client.gui.StackWithBounds;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.localization.ButtonToolTips;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEventDispatcher;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarAnchor;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarHost;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import net.minecraft.client.renderer.Rect2i;
import appeng.core.localization.GuiText;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.menu.me.crafting.CraftingPlanSummary;
import appeng.util.ReadableNumberConverter;

import com.moakiee.thunderbolt.ae2.crafting.ExactAmountFormatter;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.ae2lt.crafting.report.AutoLoopSummary;
import com.moakiee.ae2lt.crafting.report.MissingMaterialBookmarks;
import com.moakiee.ae2lt.crafting.report.MissingSeedSync;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.crafting.report.CraftingReportStartState;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.integration.eaep.EaepForceCraftingAccess;
import com.moakiee.ae2lt.integration.jei.JeiBookmarkAccess;
import com.moakiee.ae2lt.mixin.client.CraftConfirmScreenAccessor;
import com.moakiee.ae2lt.mixin.client.WidgetContainerAccessor;

/** Keeps native confirmation-screen integrations, including AE2 Crafting Tree's toolbar. */
public final class AE2LtCraftConfirmScreen extends CraftConfirmScreen implements LdlibToolbarHost {
    private static final int ROW_HEIGHT = 23;
    private static final int HEADER_HEIGHT = 27;
    private static final int FOOTER_Y = 188;
    private static final int FOOTER_HEIGHT = 64;
    private static final int VERTICAL_PADDING = 28;

    private AE2LtCraftConfirmTableRenderer table;
    private UIElement reportBackground;
    private final Button start;
    private final Button selectCpu;
    private final LdlibToolbarAnchor terminalStyleAnchor;
    private com.lowdragmc.lowdraglib2.gui.ui.elements.Button bookmarkMissing;
    private ModularUI reportUi;
    private UIElement root;
    private LdlibIntegerRows scrollbar;
    private int visibleRows = 7;
    private AutoLoopSummary lastSummary;
    private Tooltip loopTooltip;

    public AE2LtCraftConfirmScreen(
            CraftConfirmMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        // Retain native submission/CPU/cancel controls and third-party confirmation integrations.
        var nativeScreen = (CraftConfirmScreenAccessor) (Object) this;
        ((WidgetContainerAccessor) widgets).ae2lt$getCompositeWidgets().remove("scrollbar");
        start = nativeScreen.ae2lt$getStart();
        selectCpu = nativeScreen.ae2lt$getSelectCpu();
        // AE2 still lays out the mixed left column and its exclusion zone; only LDLib draws this control.
        terminalStyleAnchor = new LdlibToolbarAnchor(this);
        addToLeftToolbar(terminalStyleAnchor);
    }

    private void releaseReportLayers() {
        table = null;
        terminalStyleAnchor.bind(null);
        if (reportUi != null && !reportUi.isRemoved()) {
            reportUi.onRemoved();
        }
        reportUi = null;
        reportBackground = null;
    }

    @Override
    public void removed() {
        try {
            releaseReportLayers();
        } finally {
            super.removed();
        }
    }

    @Override
    protected void init() {
        releaseReportLayers();
        int maxRows = Math.max(1,
                (height - HEADER_HEIGHT - FOOTER_HEIGHT - VERTICAL_PADDING) / ROW_HEIGHT);
        int preferredRows = switch (config.getTerminalStyle()) {
            case SMALL -> 3;
            case MEDIUM -> 5;
            case TALL -> 7;
            case FULL -> maxRows;
        };
        visibleRows = Math.min(maxRows, preferredRows);
        imageHeight = HEADER_HEIGHT + visibleRows * ROW_HEIGHT + FOOTER_HEIGHT;
        var background = buildReportBackground(LdlibStyleSprite.from(style.getBackground()), imageWidth, visibleRows);
        super.init();
        removeWidget(terminalStyleAnchor);
        root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        reportBackground = LdlibScreens.background(root, background, imageWidth, imageHeight);
        root.layout(layout -> layout.width(imageWidth).height(imageHeight));
        table = new AE2LtCraftConfirmTableRenderer(
                this, visibleRows, this::unencodedLoops, this::missingSeeds, this::autoLoopSummary);
        root.addChild(table.element());

        var terminalStyle = LdlibToolbarButton.sideButton(() -> LdlibAe2Icons.texture(switch (config.getTerminalStyle()) {
            case SMALL -> Icon.TERMINAL_STYLE_SMALL;
            case MEDIUM -> Icon.TERMINAL_STYLE_MEDIUM;
            case TALL -> Icon.TERMINAL_STYLE_TALL;
            case FULL -> Icon.TERMINAL_STYLE_FULL;
        }), () -> false, backwards -> {
            var values = java.util.List.copyOf(Settings.TERMINAL_STYLE.getValues());
            int step = backwards || isHandlingRightClick() ? -1 : 1;
            config.setTerminalStyle(values.get(Math.floorMod(values.indexOf(config.getTerminalStyle()) + step, values.size())));
            rebuildWidgets();
        }, () -> java.util.List.of(Component.translatable(ButtonToolTips.TerminalStyle.getTranslationKey()),
                Component.translatable(switch (config.getTerminalStyle()) {
                    case SMALL -> ButtonToolTips.TerminalStyle_Small.getTranslationKey();
                    case MEDIUM -> ButtonToolTips.TerminalStyle_Medium.getTranslationKey();
                    case TALL -> ButtonToolTips.TerminalStyle_Tall.getTranslationKey();
                    case FULL -> ButtonToolTips.TerminalStyle_Full.getTranslationKey();
                })));
        terminalStyle.setId("terminalStyle");
        terminalStyleAnchor.bind(terminalStyle);
        root.addChild(terminalStyle);
        ((AEBaseScreenAccessor) (Object) this).ae2lt$getVerticalToolbar().updateBeforeRender();

        var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
        bookmarkMissing = new com.lowdragmc.lowdraglib2.gui.ui.elements.Button();
        bookmarkMissing.setId("bookmarkMissing");
        LdlibForm.styleButton(bookmarkMissing,
                () -> Component.translatable("gui.ae2lt.crafting_report.bookmark_missing"), this::bookmarkMissing);
        bookmarkMissing.setActive(false);
        LdlibScreens.tooltip(bookmarkMissing, () -> java.util.List.of(
                Component.translatable("gui.ae2lt.crafting_report.bookmark_missing.tooltip")));
        var bookmarkStyle = style.getWidget("bookmarkMissing");
        var bookmarkPos = bookmarkStyle.resolve(bounds);
        root.addChild(LdlibScreens.at(bookmarkMissing, bookmarkPos.getX(), bookmarkPos.getY(),
                bookmarkStyle.getWidth(), bookmarkStyle.getHeight()));

        int trackHeight = visibleRows * ROW_HEIGHT;
        var previousScrollbar = scrollbar;
        scrollbar = new LdlibIntegerRows(Scrollbar.BIG, trackHeight, 1);
        if (previousScrollbar != null) {
            scrollbar.setRange(0, previousScrollbar.getMaximum(), 1);
            scrollbar.setCurrentScroll(previousScrollbar.getCurrentScroll());
        }
        scrollbar.setId("reportScrollbar");
        var scrollPos = style.getWidget("scrollbar").resolve(bounds);
        root.addChild(LdlibScreens.at(scrollbar, scrollPos.getX(), scrollPos.getY(),
                scrollbar.thumbWidth(), trackHeight));
        root.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (scrollbar.canScroll()) scrollbar.onScrollWheel(event);
        }, true);
        reportUi = LdlibScreens.embed(this, root, this::addWidget);
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();

        // The native implementation opens CraftErrorScreen, which already offers cancel,
        // replan and retry and returns to this same report instance.
        if (minecraft.screen != this) {
            return;
        }

        var errorResult = menu.submitError.result();
        CraftingPlanSummary plan = menu.getPlan();
        var exact = ExactPlanReports.get(plan);
        boolean bigMode = menu instanceof com.moakiee.thunderbolt.api.crafting.CraftingRequestMenu big && big.thunderbolt$isExactRequest();
        Component bigFailure = bigMode ? ((com.moakiee.thunderbolt.api.crafting.CraftingRequestMenu)menu).thunderbolt$getRequestError() : Component.empty();
        boolean startable = CraftingReportStartState.normallyStartable(plan, bigMode);
        var summary = autoLoopSummary();
        boolean canForce = summary.limit() == 0 && CraftingReportStartState.forceCandidate(plan, bigMode)
                && EaepForceCraftingAccess.isAvailable(menu);
        boolean forceStart = canForce && hasShiftDown();
        start.active = !menu.hasNoCPU() && (startable || forceStart);
        start.setMessage(forceStart ? Component.translatable("gui.ae2lt.crafting_report.force_start")
                : GuiText.Start.text());
        start.setTooltip(canForce ? Tooltip.create(Component.translatable(forceStart
                ? "gui.ae2lt.crafting_report.force_start.tooltip"
                : "gui.ae2lt.crafting_report.force_start.hint")) : null);
        if (plan != null && !summary.isEmpty()) {
            start.setMessage(Component.translatable("gui.ae2lt.auto_loop.start"));
            if (!summary.equals(lastSummary)) {
                lastSummary = summary;
                loopTooltip = createLoopTooltip(summary);
            }
            start.setTooltip(loopTooltip);
        }
        selectCpu.active = startable || forceStart;
        selectCpu.setMessage(getNextCpuButtonLabel());
        bookmarkMissing.setActive(JeiBookmarkAccess.isAvailable() && MissingMaterialBookmarks.hasMissing(plan));

        Component cpuDetails = Component.empty();
        if (!bigFailure.getString().isEmpty()) {
            cpuDetails = bigFailure;
        } else if (errorResult != null && errorResult.errorCode() != null) {
            cpuDetails = Component.translatable(
                    "gui.ae2lt.crafting_report.submit_error", errorResult.errorCode().name());
        } else if (plan != null) {
            if (plan.isSimulation() && !bigMode && menu instanceof CraftingReportMenuState state
                    && state.ae2lt$reachedLoopSearchLimit()) {
                cpuDetails = Component.translatable(exact == null
                        ? "gui.ae2lt.auto_loop.search_limit" : "gui.ae2lt.auto_loop.search_limit_preview");
            } else if (exact != null && !bigMode) {
                cpuDetails = Component.translatable("gui.ae2lt.crafting_report.exact_preview");
            } else if (plan.isSimulation() && summary.limit() > 0) {
                cpuDetails = Component.translatable("gui.ae2lt.auto_loop.missing");
            } else if (plan.isSimulation() && !unencodedLoops().isEmpty()) {
                cpuDetails = Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.status");
            } else if (plan.isSimulation()) {
                cpuDetails = GuiText.PartialPlan.text();
            } else if (menu.getCpuAvailableBytes() > 0) {
                cpuDetails = GuiText.ConfirmCraftCpuStatus.text(
                        menu.getCpuAvailableBytes(), menu.getCpuCoProcessors());
            } else {
                cpuDetails = GuiText.ConfirmCraftNoCpu.text();
            }
        }
        setTextContent(TEXT_ID_DIALOG_TITLE, Component.empty());
        setTextContent("cpu_status", cpuDetails);
        setTextContent("bytes_used", plan == null
                ? Component.literal("-")
                : exact == null ? formatBytes(plan.getUsedBytes())
                        : Component.translatable("gui.ae2lt.crafting_report.exact_bytes",
                                ExactAmountFormatter.compact(exact.bytes(), 1)));

        int size = plan == null ? 0 : plan.getEntries().size();
        scrollbar.setRange(0, table.getScrollableRows(size), 1);
    }

    private AutoLoopSummary autoLoopSummary() {
        return menu instanceof CraftingReportMenuState state ? state.ae2lt$getAutoLoop() : AutoLoopSummary.NONE;
    }

    private static Tooltip createLoopTooltip(AutoLoopSummary summary) {
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable("gui.ae2lt.auto_loop.toggle").withStyle(ChatFormatting.AQUA));
        if (summary.loops().size() == 1) {
            var entry = summary.loops().getFirst();
            lines.add(loopModeLine(summary, entry.cycles()));
            appendLoopRows(lines, "gui.ae2lt.auto_loop.seeds", entry.seeds(), true);
            appendLoopRows(lines, "gui.ae2lt.auto_loop.members", entry.members(), false);
        } else {
            var mode = loopModeBase(summary);
            mode.append("  ·  ").append(Component.translatable("gui.ae2lt.auto_loop.count",
                    summary.loops().size()).withStyle(ChatFormatting.WHITE));
            lines.add(mode);
            lines.add(Component.translatable("gui.ae2lt.auto_loop.list").withStyle(ChatFormatting.YELLOW));
            for (int i = 0; i < Math.min(summary.loops().size(), AutoLoopSummary.MAX_ROWS); i++) {
                var entry = summary.loops().get(i);
                var row = Component.literal("  ")
                        .append(Component.translatable("gui.ae2lt.auto_loop.cycle_count",
                                ReadableNumberConverter.format(entry.cycles(), 4)).withStyle(ChatFormatting.GREEN));
                var primary = entry.primaryOutput();
                if (primary != null) {
                    row.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                            .append(primary.getDisplayName().copy().withStyle(ChatFormatting.WHITE));
                }
                lines.add(row);
            }
            if (summary.loops().size() > AutoLoopSummary.MAX_ROWS) {
                lines.add(Component.literal("  …").withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("gui.ae2lt.auto_loop.hover_cells").withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("gui.ae2lt.auto_loop.reminder").withStyle(ChatFormatting.GOLD));
        var rule = AE2LtCraftConfirmTableRenderer.rule(lines, 160);
        lines.add(lines.size() - 1, rule);
        lines.add(2, rule);
        var hint = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) hint.append("\n");
            hint.append(lines.get(i));
        }
        return Tooltip.create(hint);
    }

    static Component loopModeLine(AutoLoopSummary summary, long cycles) {
        var mode = loopModeBase(summary);
        if (cycles > 0) {
            mode.append("  ·  ").append(Component.translatable("gui.ae2lt.auto_loop.cycles",
                    ReadableNumberConverter.format(cycles, 4)).withStyle(ChatFormatting.WHITE));
        }
        return mode;
    }

    private static net.minecraft.network.chat.MutableComponent loopModeBase(AutoLoopSummary summary) {
        return (summary.smart() ? Component.translatable("gui.ae2lt.auto_loop.smart_title")
                : Component.translatable("gui.ae2lt.auto_loop.title", summary.limit()))
                .withStyle(ChatFormatting.GRAY);
    }

    static void appendLoopRows(List<Component> lines, String label, List<GenericStack> stacks, boolean seeds) {
        if (stacks.isEmpty()) return;
        lines.add(Component.translatable(label).withStyle(ChatFormatting.YELLOW));
        for (int i = 0; i < Math.min(stacks.size(), AutoLoopSummary.MAX_ROWS); i++) {
            var stack = stacks.get(i);
            var count = seeds ? stack.what().formatAmount(stack.amount(), AmountFormat.FULL)
                    : Long.toString(stack.amount());
            lines.add(Component.literal("  " + count).withStyle(ChatFormatting.GREEN)
                    .append(Component.literal(" × ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(stack.what().getDisplayName().copy().withStyle(ChatFormatting.WHITE)));
        }
        if (stacks.size() > AutoLoopSummary.MAX_ROWS) lines.add(Component.literal("  …"));
    }

    private UnencodedLoopSync unencodedLoops() {
        return menu instanceof CraftingReportMenuState state
                ? state.ae2lt$getUnencodedLoops() : UnencodedLoopSync.none();
    }

    private MissingSeedSync missingSeeds() {
        return menu instanceof CraftingReportMenuState state
                ? state.ae2lt$getMissingSeeds() : MissingSeedSync.none();
    }

    private static Component formatBytes(long bytes) {
        return Component.translatable(
                "gui.ae2lt.crafting_report.bytes",
                NumberFormat.getIntegerInstance(Locale.US).format(bytes),
                ReadableNumberConverter.format(bytes, 4));
    }

    public void startJob() {
        var plan = menu.getPlan();
        boolean bigMode = menu instanceof com.moakiee.thunderbolt.api.crafting.CraftingRequestMenu big && big.thunderbolt$isExactRequest();
        boolean forceStart = autoLoopSummary().limit() == 0 && hasShiftDown()
                && CraftingReportStartState.forceCandidate(plan, bigMode)
                && EaepForceCraftingAccess.isAvailable(menu);
        if (menu.hasNoCPU() || (!CraftingReportStartState.normallyStartable(plan, bigMode) && !forceStart)) {
            return;
        }
        if (EaepForceCraftingAccess.synchronize(menu, forceStart)) {
            menu.startJob();
        }
    }

    private Component getNextCpuButtonLabel() {
        if (menu.hasNoCPU()) {
            return GuiText.NoCraftingCPUs.text();
        }
        Component cpuName = menu.cpuName == null ? GuiText.Automatic.text() : menu.cpuName;
        return GuiText.SelectedCraftingCPU.text(cpuName);
    }

    private void bookmarkMissing() {
        if (bookmarkMissing.isActive()) {
            JeiBookmarkAccess.addMissingToBookmarks(MissingMaterialBookmarks.keys(menu.getPlan()));
        }
    }

    @Override
    public void drawBG(GuiGraphics graphics, int offsetX, int offsetY,
            int mouseX, int mouseY, float partialTicks) {
        LdlibScreens.renderBackground(reportBackground, graphics, offsetX, offsetY,
                imageWidth, imageHeight, mouseX, mouseY, partialTicks);
    }

    private static IGuiTexture buildReportBackground(LdlibStyleSprite atlas, int width, int rows) {
        int footerTop = HEADER_HEIGHT + rows * ROW_HEIGHT;
        var header = atlas.slice(0, 0, width, HEADER_HEIGHT);
        var firstRow = atlas.slice(0, HEADER_HEIGHT, width, ROW_HEIGHT);
        var body = atlas.slice(0, HEADER_HEIGHT + ROW_HEIGHT, width, ROW_HEIGHT);
        var footerBevel = atlas.slice(0, FOOTER_Y - 1, width, 1);
        var footer = atlas.slice(0, FOOTER_Y, width, FOOTER_HEIGHT - 8);
        var bottom = atlas.slice(0, FOOTER_Y + FOOTER_HEIGHT, width, 8);
        return (graphics, mouseX, mouseY, x, y, boxWidth, boxHeight, ticks) -> {
            header.draw(graphics, mouseX, mouseY, x, y, width, HEADER_HEIGHT, ticks);
            // Only the first row includes the top bevel.
            firstRow.draw(graphics, mouseX, mouseY, x, y + HEADER_HEIGHT, width, ROW_HEIGHT, ticks);
            for (int row = 1; row < rows; row++) {
                body.draw(graphics, mouseX, mouseY, x, y + HEADER_HEIGHT + row * ROW_HEIGHT,
                        width, ROW_HEIGHT, ticks);
            }
            footerBevel.draw(graphics, mouseX, mouseY, x, y + footerTop - 1, width, 1, ticks);
            footer.draw(graphics, mouseX, mouseY, x, y + footerTop, width, FOOTER_HEIGHT - 8, ticks);
            bottom.draw(graphics, mouseX, mouseY, x, y + footerTop + FOOTER_HEIGHT - 8, width, 8, ticks);
        };
    }

    @Override
    public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        CraftingPlanSummary plan = menu.getPlan();
        var entries = plan == null ? java.util.List.<appeng.menu.me.crafting.CraftingPlanSummaryEntry>of() : plan.getEntries();
        table.update(entries, scrollbar.getCurrentScroll());
        LdlibScreens.renderForeground(reportUi, graphics, offsetX, offsetY, mouseX, mouseY);
    }

    @Override
    public @Nullable StackWithBounds getStackUnderMouse(double mouseX, double mouseY) {
        return table == null ? null : table.getStackAt(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        reportUi.refreshHoveredElement((float) x, (float) y);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            StackWithBounds hovered = getStackUnderMouse(x, y);
            var loops = unencodedLoops();
            var loop = hovered == null ? null : loops.find(hovered.stack().what());
            if (loop != null) {
                switchToScreen(new UnencodedLoopScreen(this, loops, loop));
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            startJob();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return reportUi.getWidget().mouseDragged(x, y, button, dx, dy)
                || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        // AE2 does not dispatch wheel input to child widgets. Preserve its screen-wide row scrolling once.
        var event = UIEvent.create(UIEvents.MOUSE_WHEEL);
        event.target = root;
        event.deltaY = (float) scrollY;
        UIEventDispatcher.dispatchEvent(event);
        return event.propagationStopped || super.mouseScrolled(x, y, scrollX, scrollY);
    }

}
