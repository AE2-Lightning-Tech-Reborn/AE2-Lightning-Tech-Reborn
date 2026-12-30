/*
 * Layout derived from Applied Energistics 2's ProcessingEncodingPanel.
 * Copyright (c) Applied Energistics 2 contributors.
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */

package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;

import appeng.client.gui.style.PaletteColor;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.client.gui.Icon;
import appeng.core.localization.ButtonToolTips;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.logic.tianshu.terminal.SeedRefillSync;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Inline closed-loop editor shown in the terminal's encoding area, mirroring the processing panel. */
final class TianshuClosedLoopEncodingPanel {
    private static final SpriteTexture BG =
            TianshuEncodingModePanel.PATTERN_MODES_ATLAS.slice(0, 70, 124, 66);
    // Reuse a blank part of AE2's processing panel to remove its input-to-output arrow.
    private static final SpriteTexture ARROW_COVER =
            TianshuEncodingModePanel.PATTERN_MODES_ATLAS.slice(73, 77, 23, 16);
    private static final int ARROW_X = 73;
    private static final int ARROW_Y = 25;
    private static final int PANEL_WIDTH = 124;
    private static final int PANEL_HEIGHT = 66;
    // Offsets relative to the panel anchor (JSON "closedLoopPanel": left 9 / bottom 166).
    private static final int MEMBER_X = 15;
    private static final int SLOT_Y = 8;
    private static final int OUTPUT_X = 100;
    private static final int CONTROL_X = 70;
    private static final int CONTROL_WIDTH = 26;
    private static final int EXEC_LABEL_Y = 9;
    private static final int STORED_LABEL_Y = 34;
    private static final int STATUS_Y = 58;
    private static final int STATUS_HEIGHT = 7;
    private static final int LABEL_HEIGHT = 7;
    private static final float LABEL_SCALE = 0.6F;
    private static final int LABEL_WIDTH = (int) (CONTROL_WIDTH / LABEL_SCALE);
    private static final int VISIBLE_ROWS = 3;

    private final TianshuPatternEncodingTermScreen<?> screen;
    private final TianshuPatternEncodingTermMenu menu;
    private final LdlibIntegerRows scrollbar;
    private final Button detailButton;
    private final Button autoFillButton;
    private final UIElement clearButton;
    private final UIElement cycleOutputButton;
    private final UIElement refillButton;
    private final TianshuClosedLoopControls.Multipliers multipliers;
    private final TextField executionField;
    private final TextField storedField;
    private final UIElement root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
    private final UIElement artwork;
    private boolean visible;
    private int x;
    private int y;

    TianshuClosedLoopEncodingPanel(
            TianshuPatternEncodingTermScreen<?> screen,
            Runnable openDetail) {
        this.screen = screen;
        this.menu = screen.getMenu();
        scrollbar = new LdlibIntegerRows(52);
        scrollbar.setRange(0, TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS / 3 - VISIBLE_ROWS, 3);
        artwork = buildPanel();
        root.addChild(artwork);
        var style = screen.getStyle();
        var initial = new Rect2i(0, 0, 0, 0);
        detailButton = TianshuClosedLoopControls.button(root, style, initial, "closedLoopDetail",
                () -> Component.translatable("ae2lt.tianshu.closed_loop.detail"), openDetail);
        LdlibScreens.tooltip(detailButton, () -> List.of(Component.translatable(
                "ae2lt.tianshu.closed_loop.detail.tooltip")));
        autoFillButton = TianshuClosedLoopControls.button(root, style, initial, "closedLoopAutoFill",
                () -> Component.translatable("ae2lt.tianshu.closed_loop.auto_fill"), menu::autoFillClosedLoop);
        LdlibScreens.tooltip(autoFillButton, () -> List.of(Component.translatable(
                "ae2lt.tianshu.closed_loop.auto_fill.tooltip",
                menu.closedLoopCandidateCount == 0 ? 0 : menu.closedLoopCandidateIndex + 1,
                menu.closedLoopCandidateCount)));
        clearButton = LdlibToolbarButton.smallButton(Icon.S_CLEAR, menu::clearClosedLoopDraft,
                ButtonToolTips.Clear.text().copy().append("\n").append(ButtonToolTips.ClearSettings.text()));
        cycleOutputButton = LdlibToolbarButton.smallButton(Icon.S_CYCLE, menu::cycleClosedLoopOutput,
                ButtonToolTips.CycleProcessingOutput.text().copy().append("\n").append(ButtonToolTips.CycleProcessingOutputTooltip.text()));
        refillButton = LdlibToolbarButton.smallButton(Icon.S_ARROW_DOWN, menu::refillClosedLoopSeeds,
                Component.translatable("ae2lt.tianshu.closed_loop.refill_seeds"));
        LdlibScreens.tooltip(refillButton, () -> List.of(Component.translatable(
                "ae2lt.tianshu.closed_loop.refill_seeds.tooltip").withStyle(ChatFormatting.GRAY)));
        root.addChildren(clearButton, cycleOutputButton, refillButton, scrollbar);
        multipliers = new TianshuClosedLoopControls.Multipliers(menu, root,
                "closedLoopExecMultiplier", new Rect2i(0, 0, 26, 12),
                "closedLoopStoredMultiplier", new Rect2i(0, 0, 26, 12));
        executionField = multipliers.execution;
        storedField = multipliers.stored;
        LdlibScreens.tooltip(executionField, () -> multiplierTooltip(executionField,
                "ae2lt.tianshu.closed_loop.execution_multiplier",
                "ae2lt.tianshu.terminal.closed_loop.execution_seed_multiplier.tooltip"));
        LdlibScreens.tooltip(storedField, () -> multiplierTooltip(storedField,
                "ae2lt.tianshu.closed_loop.stored_multiplier",
                "ae2lt.tianshu.terminal.closed_loop.stored_task_multiplier.tooltip"));
    }

    void mount(UIElement parent, Rect2i bounds) {
        var style = screen.getStyle();
        var position = style.getWidget("closedLoopPanel").resolve(bounds);
        x = position.getX();
        y = position.getY();
        LdlibScreens.at(artwork, x, y, PANEL_WIDTH, PANEL_HEIGHT);
        UIElement[] controls = {detailButton, autoFillButton, clearButton, cycleOutputButton,
                refillButton, executionField, storedField, scrollbar};
        String[] ids = {"closedLoopDetail", "closedLoopAutoFill", "closedLoopClear", "closedLoopCycleOutput",
                "closedLoopSeedRefill", "closedLoopExecMultiplier", "closedLoopStoredMultiplier", "closedLoopScrollbar"};
        for (int i = 0; i < controls.length; i++) {
            var widget = style.getWidget(ids[i]);
            var at = widget.resolve(bounds);
            controls[i].setId(ids[i]);
            LdlibScreens.at(controls[i], at.getX(), at.getY(),
                    i == controls.length - 1 ? scrollbar.thumbWidth() : widget.getWidth(), widget.getHeight());
        }
        parent.addChild(LdlibScreens.at(root, 0, 0, bounds.getWidth(), bounds.getHeight()));
        setVisible(menu.tianshuMode == com.moakiee.ae2lt.logic.tianshu.terminal.TianshuEncodingMode.CLOSED_LOOP);
        multipliers.sync();
    }

    void unmount() {
        multipliers.blur();
        root.removeSelf();
    }

    boolean hasFocusedNumber() {
        return visible && multipliers.hasFocusedNumber();
    }

    void setVisible(boolean visible) {
        this.visible = visible;
        root.setVisible(visible);
        if (!visible) {
            multipliers.blur();
        }
        cycleOutputButton.setVisible(visible && menu.canCycleClosedLoopOutputs());
        screen.setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_MEMBER, !visible);
        screen.setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_OUTPUT_MARK, !visible);
    }

    public void updateBeforeRender() {
        if (!visible) return;

        int scroll = scrollbar.getCurrentScroll();
        var memberSlots = menu.getClosedLoopMemberSlots();
        for (int i = 0; i < memberSlots.size(); i++) {
            var slot = memberSlots.get(i);
            int effectiveRow = i / 3 - scroll;
            boolean active = effectiveRow >= 0 && effectiveRow < VISIBLE_ROWS;
            slot.setActive(active);
            slot.x = x + MEMBER_X + i % 3 * 18;
            slot.y = y + SLOT_Y + effectiveRow * 18;
        }
        var outputSlots = menu.getClosedLoopOutputSlots();
        for (int i = 0; i < outputSlots.size(); i++) {
            var slot = outputSlots.get(i);
            int effectiveRow = i - scroll;
            boolean active = effectiveRow >= 0 && effectiveRow < VISIBLE_ROWS;
            slot.setActive(active);
            slot.x = x + OUTPUT_X;
            slot.y = y + SLOT_Y + effectiveRow * 18;
        }

        autoFillButton.setActive(menu.closedLoopCandidateCount > 0
                || menu.hasClosedLoopPrimaryOutputMark());
        cycleOutputButton.setVisible(menu.canCycleClosedLoopOutputs());
        refillButton.setActive(menu.seedRefillAvailable);
        multipliers.sync();
    }

    private UIElement buildPanel() {
        var panel = new UIElement().setOverflowVisible(true);
        panel.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (visible) scrollbar.scrollRows(event, 3);
        });
        panel.addChildren(
                LdlibScreens.at(new UIElement().setAllowHitTest(false).style(s -> s.background(BG)),
                        -1, 1, PANEL_WIDTH, PANEL_HEIGHT),
                LdlibScreens.at(new UIElement().setAllowHitTest(false).style(s -> s.background(ARROW_COVER)),
                        ARROW_X - 1, ARROW_Y + 1, 23, 16));
        var labels = new UIElement().setAllowHitTest(false).style(s -> s.background(
                (graphics, mouseX, mouseY, left, top, width, height, ticks) -> {
                    int color = screen.getStyle().getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
                    drawScaledText(graphics, left, top, Component.translatable(
                            "ae2lt.tianshu.closed_loop.execution_multiplier.short"), EXEC_LABEL_Y, color, false);
                    drawScaledText(graphics, left, top, Component.translatable(
                            "ae2lt.tianshu.closed_loop.stored_multiplier.short"), STORED_LABEL_Y, color, false);
                    drawScaledText(graphics, left, top, statusText(), STATUS_Y, 0xFF000000 | statusColor(), true);
                }));
        panel.addChild(LdlibScreens.at(labels, 0, 0, PANEL_WIDTH, PANEL_HEIGHT));
        return panel;
    }

    private void drawScaledText(GuiGraphics graphics, float left, float originY, Component text, int top, int color, boolean centered) {
        var font = Minecraft.getInstance().font;
        String clipped = font.plainSubstrByWidth(text.getString(), LABEL_WIDTH);
        float inset = centered ? (CONTROL_WIDTH - font.width(clipped) * LABEL_SCALE) / 2.0F : 0;
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(left + CONTROL_X + inset, originY + top, 0);
            pose.scale(LABEL_SCALE, LABEL_SCALE, 1.0F);
            LDLibFonts.drawText(graphics, font, Component.literal(clipped), 0, 0, color, false);
        } finally {
            pose.popPose();
        }
    }

    List<Component> tooltipAt(int mouseX, int mouseY) {
        int localX = mouseX - x;
        int localY = mouseY - y;
        if (!visible || localX < CONTROL_X || localX >= CONTROL_X + CONTROL_WIDTH) {
            return List.of();
        }
        if (localY >= EXEC_LABEL_Y && localY < EXEC_LABEL_Y + LABEL_HEIGHT) {
            return multiplierTooltip(executionField, "ae2lt.tianshu.closed_loop.execution_multiplier",
                    "ae2lt.tianshu.terminal.closed_loop.execution_seed_multiplier.tooltip");
        }
        if (localY >= STORED_LABEL_Y && localY < STORED_LABEL_Y + LABEL_HEIGHT) {
            return multiplierTooltip(storedField, "ae2lt.tianshu.closed_loop.stored_multiplier",
                    "ae2lt.tianshu.terminal.closed_loop.stored_task_multiplier.tooltip");
        }
        return localY >= STATUS_Y && localY < STATUS_Y + STATUS_HEIGHT ? buildStatusTooltip() : List.of();
    }

    private List<Component> buildStatusTooltip() {
        var lines = new ArrayList<Component>();
        lines.add(statusText());
        if (menu.uploadState == 0 && isRefillProblem(menu.seedRefillSync.state())) {
            for (var entry : menu.seedRefillSync.problems()) {
                if (entry.networkMissing() > 0) {
                    lines.add(Component.translatable(
                            "ae2lt.tianshu.closed_loop.refill.network_missing_entry",
                            entry.what().getDisplayName(), entry.networkMissing())
                            .withStyle(ChatFormatting.GOLD));
                }
                if (entry.storageBlocked() > 0) {
                    lines.add(Component.translatable(
                            "ae2lt.tianshu.closed_loop.refill.storage_blocked_entry",
                            entry.what().getDisplayName(), entry.storageBlocked())
                            .withStyle(ChatFormatting.RED));
                }
                if (entry.returnBlocked() > 0) {
                    lines.add(Component.translatable(
                            "ae2lt.tianshu.closed_loop.refill.return_blocked_entry",
                            entry.what().getDisplayName(), entry.returnBlocked())
                            .withStyle(ChatFormatting.RED));
                }
            }
            if (menu.seedRefillSync.problems().stream().anyMatch(entry -> entry.networkMissing() > 0)) {
                lines.add(Component.translatable(
                        "ae2lt.tianshu.closed_loop.refill.network_missing_hint")
                        .withStyle(ChatFormatting.GRAY));
            }
            if (menu.seedRefillSync.problems().stream().anyMatch(entry -> entry.storageBlocked() > 0)) {
                lines.add(Component.translatable(
                        "ae2lt.tianshu.closed_loop.refill.storage_blocked_hint")
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (menu.uploadState == 0
                && menu.seedRefillSync.problems().stream().anyMatch(entry -> entry.returnBlocked() > 0)) {
            lines.add(Component.translatable("ae2lt.tianshu.closed_loop.refill.return_blocked_hint")
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("ae2lt.tianshu.terminal.closed_loop.candidate",
                menu.closedLoopCandidateCount == 0 ? 0 : menu.closedLoopCandidateIndex + 1,
                menu.closedLoopCandidateCount).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private Component statusText() {
        if (menu.uploadState != 0) {
            return Component.translatable(menu.uploadState == 1
                    ? "ae2lt.tianshu.terminal.upload.success"
                    : "ae2lt.tianshu.terminal.upload.failed");
        }
        return switch (menu.seedRefillSync.state()) {
            case SeedRefillSync.STATE_COMPLETE ->
                Component.translatable("ae2lt.tianshu.closed_loop.refill.status.complete");
            case SeedRefillSync.STATE_NETWORK_MISSING ->
                Component.translatable("ae2lt.tianshu.closed_loop.refill.status.network_missing");
            case SeedRefillSync.STATE_STORAGE_BLOCKED ->
                Component.translatable("ae2lt.tianshu.closed_loop.refill.status.storage_blocked");
            case SeedRefillSync.STATE_MIXED ->
                Component.translatable("ae2lt.tianshu.closed_loop.refill.status.mixed");
            case SeedRefillSync.STATE_RETURN_BLOCKED ->
                Component.translatable("ae2lt.tianshu.closed_loop.refill.status.return_blocked");
            case SeedRefillSync.STATE_UNAVAILABLE ->
                Component.translatable("ae2lt.tianshu.closed_loop.refill.status.unavailable");
            default -> Component.translatable("ae2lt.tianshu.closed_loop.status."
                    + menu.closedLoopDraftStatus.name().toLowerCase(Locale.ROOT));
        };
    }

    private int statusColor() {
        if (menu.uploadState != 0) return menu.uploadState == 1 ? 0x228822 : 0xAA2222;
        return switch (menu.seedRefillSync.state()) {
            case SeedRefillSync.STATE_COMPLETE -> 0x228822;
            case SeedRefillSync.STATE_NETWORK_MISSING -> 0xAA7700;
            case SeedRefillSync.STATE_STORAGE_BLOCKED, SeedRefillSync.STATE_RETURN_BLOCKED,
                    SeedRefillSync.STATE_MIXED -> 0xAA2222;
            case SeedRefillSync.STATE_UNAVAILABLE -> 0xAA2222;
            default -> switch (menu.closedLoopDraftStatus) {
                case VALID, ENCODED -> 0x228822;
                case EMPTY, NO_CANDIDATE -> screen.getStyle().getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
                case MISSING_PRIMARY_OUTPUT -> 0xAA7700;
                default -> 0xAA2222;
            };
        };
    }

    private static boolean isRefillProblem(int state) {
        return state == SeedRefillSync.STATE_NETWORK_MISSING
                || state == SeedRefillSync.STATE_STORAGE_BLOCKED
                || state == SeedRefillSync.STATE_MIXED
                || state == SeedRefillSync.STATE_RETURN_BLOCKED;
    }

    private static List<Component> multiplierTooltip(
            TextField field, String titleKey, String descriptionKey) {
        return List.of(
                Component.translatable(titleKey),
                Component.translatable(
                        "ae2lt.tianshu.terminal.closed_loop.multiplier.current_value",
                        field.getValue()).withStyle(ChatFormatting.AQUA),
                Component.translatable(descriptionKey).withStyle(ChatFormatting.GRAY));
    }

    /** Shared member tooltip lines used by the terminal and the detail sub-screen. */
    static void appendMemberTooltip(List<Component> lines, TianshuPatternEncodingTermMenu menu,
                                    int index, ItemStack stack, Level level) {
        lines.add(Component.translatable("ae2lt.tianshu.closed_loop.tooltip.member",
                index + 1).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("ae2lt.tianshu.closed_loop.tooltip.copies",
                menu.closedLoopDraftSync.copies(index)).withStyle(ChatFormatting.GRAY));
        boolean macro = stack.getItem() instanceof ClosedLoopPatternItem item
                && item.hasPayload(stack) && item.readExecutionMember(stack) < 0;
        lines.add(Component.translatable("ae2lt.tianshu.closed_loop.tooltip.macro",
                Component.translatable(macro ? "gui.yes" : "gui.no"))
                .withStyle(ChatFormatting.GRAY));
        if (level == null) return;
        var details = PatternDetailsHelper.decodePattern(stack, level);
        if (details == null) return;
        lines.add(Component.translatable("ae2lt.tianshu.closed_loop.tooltip.inputs")
                .withStyle(ChatFormatting.DARK_GRAY));
        for (var input : details.getInputs()) {
            var possible = input.getPossibleInputs();
            if (possible.length == 0 || possible[0] == null || possible[0].what() == null) continue;
            long amount;
            try {
                amount = Math.multiplyExact(possible[0].amount(), input.getMultiplier());
            } catch (ArithmeticException ignored) {
                amount = Long.MAX_VALUE;
            }
            lines.add(Component.translatable("ae2lt.tianshu.closed_loop.tooltip.stack",
                    possible[0].what().getDisplayName(), amount).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("ae2lt.tianshu.closed_loop.tooltip.outputs")
                .withStyle(ChatFormatting.DARK_GRAY));
        for (var output : details.getOutputs()) {
            if (output == null || output.what() == null) continue;
            lines.add(Component.translatable("ae2lt.tianshu.closed_loop.tooltip.stack",
                    output.what().getDisplayName(), output.amount()).withStyle(ChatFormatting.GRAY));
        }
    }
}
