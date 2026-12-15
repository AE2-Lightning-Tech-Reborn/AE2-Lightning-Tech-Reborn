package com.moakiee.ae2lt.client.crafting;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.text.NumberFormat;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.api.config.Settings;
import appeng.api.config.TerminalStyle;
import appeng.client.gui.StackWithBounds;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.Scrollbar;
import appeng.client.gui.widgets.SettingToggleButton;
import appeng.core.localization.GuiText;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.menu.me.crafting.CraftingPlanSummary;
import appeng.util.ReadableNumberConverter;

import com.moakiee.thunderbolt.ae2.crafting.ExactAmountFormatter;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.crafting.report.AutoLoopSummary;
import com.moakiee.ae2lt.crafting.report.MissingMaterialBookmarks;
import com.moakiee.ae2lt.network.tianshu.OpenPatternEncodingTerminalPacket;
import com.moakiee.ae2lt.crafting.report.MissingSeedSync;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.crafting.report.CraftingReportStartState;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.integration.eaep.EaepForceCraftingAccess;
import com.moakiee.ae2lt.integration.jei.JeiBookmarkAccess;
import com.moakiee.ae2lt.mixin.client.CraftConfirmScreenAccessor;

/** Keeps native confirmation-screen integrations, including AE2 Crafting Tree's toolbar. */
public final class AE2LtCraftConfirmScreen extends CraftConfirmScreen {
    private static final int ROW_HEIGHT = 23;
    private static final int HEADER_HEIGHT = 27;
    private static final int FOOTER_Y = 188;
    private static final int FOOTER_HEIGHT = 64;
    private static final int VERTICAL_PADDING = 28;

    private AE2LtCraftConfirmTableRenderer table;
    private final Button start;
    private final Button selectCpu;
    private final Button bookmarkMissing;
    private final Scrollbar scrollbar;
    private int visibleRows = 7;
    private AutoLoopSummary lastSummary;
    private Tooltip loopTooltip;

    public AE2LtCraftConfirmScreen(
            CraftConfirmMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        // Reuse the native widgets so integrations and this report control the same buttons.
        var nativeScreen = (CraftConfirmScreenAccessor) (Object) this;
        scrollbar = nativeScreen.ae2lt$getScrollbar();
        start = nativeScreen.ae2lt$getStart();
        selectCpu = nativeScreen.ae2lt$getSelectCpu();
        bookmarkMissing = widgets.addButton("bookmarkMissing",
                Component.translatable("gui.ae2lt.crafting_report.bookmark_missing"), this::bookmarkMissing);
        bookmarkMissing.active = false;
        bookmarkMissing.setTooltip(Tooltip.create(
                Component.translatable("gui.ae2lt.crafting_report.bookmark_missing.tooltip")));
        addToLeftToolbar(new SettingToggleButton<>(Settings.TERMINAL_STYLE,
                config.getTerminalStyle(), this::toggleTerminalStyle));
        var openPatternTerminal = new TextureToggleButton(
                TextureToggleButton.ButtonType.OPEN_PATTERN_TERMINAL,
                ignored -> ClientPacketDistributor.sendToServer(
                        new OpenPatternEncodingTerminalPacket(menu.containerId)));
        openPatternTerminal.setTooltipAt(0, List.of(
                Component.translatable("gui.ae2lt.crafting_report.open_pattern_terminal"),
                Component.translatable("gui.ae2lt.crafting_report.open_pattern_terminal.tooltip")));
        addToLeftToolbar(openPatternTerminal);
    }

    @Override
    protected void init() {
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
        table = new AE2LtCraftConfirmTableRenderer(
                this, visibleRows, this::unencodedLoops, this::missingSeeds, this::autoLoopSummary);
        scrollbar.setHeight(visibleRows * ROW_HEIGHT);
        super.init();
    }

    private void toggleTerminalStyle(SettingToggleButton<TerminalStyle> button, boolean backwards) {
        var next = button.getNextValue(backwards);
        config.setTerminalStyle(next);
        button.set(next);
        rebuildWidgets();
    }

    @Override
    protected void updateBeforeRender() {
        int scroll = scrollbar.getCurrentScroll();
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
        boolean forceStart = canForce && minecraft.hasShiftDown();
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
        bookmarkMissing.active = JeiBookmarkAccess.isAvailable() && MissingMaterialBookmarks.hasMissing(plan);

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
        // The native screen briefly applies its fixed five-row range. Preserve the smaller
        // report's last rows instead of letting that range clamp its scroll on every frame.
        scrollbar.setCurrentScroll(scroll);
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
        boolean forceStart = autoLoopSummary().limit() == 0 && minecraft.hasShiftDown()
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
        if (bookmarkMissing.active) {
            JeiBookmarkAccess.addMissingToBookmarks(MissingMaterialBookmarks.keys(menu.getPlan()));
        }
    }

    @Override
    public void drawBG(GuiGraphicsExtractor graphics, int offsetX, int offsetY,
            int mouseX, int mouseY, float partialTicks) {
        var background = style.getBackground().copy();
        background.src(0, 0, imageWidth, HEADER_HEIGHT).dest(offsetX, offsetY).blit(graphics);
        for (int row = 0; row < visibleRows; row++) {
            // Only the first row includes the two-pixel top bevel. Repeat an interior row.
            background.src(0, row == 0 ? HEADER_HEIGHT : HEADER_HEIGHT + ROW_HEIGHT, imageWidth, ROW_HEIGHT)
                    .dest(offsetX, offsetY + HEADER_HEIGHT + row * ROW_HEIGHT).blit(graphics);
        }
        background.src(0, FOOTER_Y - 1, imageWidth, 1)
                .dest(offsetX, offsetY + HEADER_HEIGHT + visibleRows * ROW_HEIGHT - 1).blit(graphics);
        background.src(0, FOOTER_Y, imageWidth, FOOTER_HEIGHT - 8)
                .dest(offsetX, offsetY + HEADER_HEIGHT + visibleRows * ROW_HEIGHT).blit(graphics);
        background.src(0, 252, imageWidth, 8)
                .dest(offsetX, offsetY + imageHeight - 8).blit(graphics);
    }

    @Override
    public void drawFG(GuiGraphicsExtractor graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        CraftingPlanSummary plan = menu.getPlan();
        if (plan != null) {
            table.render(graphics, mouseX, mouseY, plan.getEntries(), scrollbar.getCurrentScroll());
        }
    }

    @Override
    public @Nullable StackWithBounds getStackUnderMouse(double mouseX, double mouseY) {
        StackWithBounds hovered = table.getHoveredStack();
        return hovered != null ? hovered : super.getStackUnderMouse(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT || button == org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            StackWithBounds hovered = table.getHoveredStack();
            var loops = unencodedLoops();
            var loop = hovered == null ? null : loops.find(hovered.stack().what());
            if (loop != null) {
                switchToScreen(new UnencodedLoopScreen(this, loops, loop));
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            startJob();
            return true;
        }
        return super.keyPressed(event);
    }
}
