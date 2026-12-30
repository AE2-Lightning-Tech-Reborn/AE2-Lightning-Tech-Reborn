package com.moakiee.ae2lt.client.crafting;

import java.text.NumberFormat;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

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
import com.moakiee.ae2lt.crafting.report.MissingMaterialBookmarks;
import com.moakiee.ae2lt.crafting.report.CraftingReportStartState;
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
        table = new AE2LtCraftConfirmTableRenderer(this, visibleRows);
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
        boolean canForce = CraftingReportStartState.forceCandidate(plan, bigMode)
                && EaepForceCraftingAccess.isAvailable(menu);
        boolean forceStart = canForce && hasShiftDown();
        start.active = !menu.hasNoCPU() && (startable || forceStart);
        start.setMessage(forceStart ? Component.translatable("gui.ae2lt.crafting_report.force_start")
                : GuiText.Start.text());
        start.setTooltip(canForce ? Tooltip.create(Component.translatable(forceStart
                ? "gui.ae2lt.crafting_report.force_start.tooltip"
                : "gui.ae2lt.crafting_report.force_start.hint")) : null);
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
            if (exact != null && !bigMode) {
                cpuDetails = Component.translatable("gui.ae2lt.crafting_report.exact_preview");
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


    private static Component formatBytes(long bytes) {
        return Component.translatable(
                "gui.ae2lt.crafting_report.bytes",
                NumberFormat.getIntegerInstance(Locale.US).format(bytes),
                ReadableNumberConverter.format(bytes, 4));
    }

    public void startJob() {
        var plan = menu.getPlan();
        boolean bigMode = menu instanceof com.moakiee.thunderbolt.api.crafting.CraftingRequestMenu big && big.thunderbolt$isExactRequest();
        boolean forceStart = hasShiftDown() && CraftingReportStartState.forceCandidate(plan, bigMode)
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
        return super.mouseClicked(x, y, button);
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
