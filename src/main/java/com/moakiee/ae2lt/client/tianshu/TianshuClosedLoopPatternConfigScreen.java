package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;

import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import net.minecraft.client.renderer.Rect2i;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import appeng.client.gui.Icon;
import appeng.menu.SlotSemantics;
import appeng.menu.slot.AppEngSlot;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopDraftStatus;
import com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopResultPage;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Server-backed, paged editor for one closed-loop pattern draft. */
final class TianshuClosedLoopPatternConfigScreen<M extends TianshuPatternEncodingTermMenu>
        extends LdlibAeSubScreen<M, TianshuPatternEncodingTermScreen<M>> {
    private static final int SLOT_X = 13;
    private static final int ROW_SLOT_Y_OFFSET = 4;
    private static final int HIDDEN_SLOT = -10000;
    private static final int NAME_X = 34;
    private static final int MEMBER_NAME_WIDTH = 45;
    private static final int RESULT_NAME_WIDTH = 130;
    private static final int MEMBER_AMOUNT_X = 96;
    private static final int MEMBER_AMOUNT_WIDTH = 36;
    private static final int MEMBER_AMOUNT_Y_OFFSET = 6;
    private static final int NUMBER_FIELD_HEIGHT = 12;
    private static final int MEMBER_UP_X = 134;
    private static final int MEMBER_DOWN_X = 150;
    private static final int ROLE_X = 111;
    private static final int ROLE_WIDTH = 54;
    private static final int FOOTER_TEXT_WIDTH = 168;
    private static final int SETTINGS_FIELD_X = 96;
    private static final int SETTINGS_FIELD_WIDTH = 69;
    private static final int SETTINGS_EXECUTION_ROW_Y = TianshuPatternConfigLayout.HEADER_HEIGHT + 32;
    private static final int SETTINGS_STORED_ROW_Y =
            SETTINGS_EXECUTION_ROW_Y + TianshuPatternConfigLayout.ROW_HEIGHT;

    private final LdlibIntegerRows scrollbar;
    private UIElement root;
    private final TextField[] memberAmounts = new TextField[TianshuPatternConfigLayout.VISIBLE_ROWS];
    private final int[] memberRows = new int[TianshuPatternConfigLayout.VISIBLE_ROWS];
    private final UIElement[] memberUp = new UIElement[TianshuPatternConfigLayout.VISIBLE_ROWS];
    private final UIElement[] memberDown = new UIElement[TianshuPatternConfigLayout.VISIBLE_ROWS];
    private Page page = Page.MEMBERS;
    private TianshuClosedLoopControls.Multipliers multipliers;
    private TextField executionMultiplier;
    private TextField storedMultiplier;
    private UIElement previousCandidate;
    private UIElement nextCandidate;
    private boolean syncingMemberAmounts;
    @Nullable private ClosedLoopResultPage.Kind requestedResultKind;
    private int requestedResultRevision = Integer.MIN_VALUE;
    private int requestedResultOffset = -1;
    private final SlotRow[] slotRows = new SlotRow[TianshuPatternConfigLayout.VISIBLE_ROWS];
    private UIElement slotRowsRoot;
    private UIElement resultRowsRoot;
    private UIElement settingsRoot;
    private Label draftStatus;
    private Label pageCount;
    private Label candidate;
    @Nullable private ClosedLoopResultPage displayedResultPage;

    TianshuClosedLoopPatternConfigScreen(TianshuPatternEncodingTermScreen<M> parent) {
        super(parent, "/screens/tianshu_closed_loop_pattern_config.json");
        imageWidth = TianshuPatternConfigLayout.GUI_WIDTH;
        imageHeight = TianshuPatternConfigLayout.GUI_HEIGHT;

        scrollbar = new LdlibIntegerRows(TianshuPatternConfigLayout.SCROLLBAR_HEIGHT);
    }

    @Override
    protected void releaseMountedUi() {
        if (mountedUi() != null) scrollbar.removeSelf();
        super.releaseMountedUi();
    }

    @Override
    protected void init() {
        releaseMountedUi();
        super.init();
        root = new UIElement().setOverflowVisible(true);
        root.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (page != Page.SETTINGS) scrollbar.scrollRows(event, 1);
        });
        root.layout(l -> l.width(imageWidth).height(imageHeight));
        var atlas = new LdlibStyleSprite(TianshuPatternConfigLayout.TEXTURE, 256, 256);
        root.addChild(LdlibScreens.at(new UIElement().setAllowHitTest(false).style(s -> s.background(
                atlas.slice(0, 0, imageWidth, imageHeight))), 0, 0, imageWidth, imageHeight));
        for (int row = 0; row < TianshuPatternConfigLayout.VISIBLE_ROWS; row++) {
            root.addChild(LdlibScreens.at(new UIElement().setAllowHitTest(false).style(s -> s.background(
                    atlas.slice(9, 190, 158, 25))), 9, TianshuPatternConfigLayout.rowY(row), 158, 25));
        }
        initDetails();
        var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
        LdlibScreens.at(root, style, bounds, "button_back",
                LdlibToolbarButton.tab(0, 0, Icon.BACK, this::closeEditor, Component.translatable("gui.back")), 0, 0);
        String[] ids = {"page_members", "page_outputs", "page_inputs", "page_seeds", "page_settings"};
        for (var value : Page.values()) {
            TianshuClosedLoopControls.button(root, style, bounds, ids[value.ordinal()],
                    () -> pageLabel(value).copy().withStyle(value == page ? ChatFormatting.GREEN : ChatFormatting.WHITE),
                    () -> setPage(value));
        }
        root.addChild(LdlibScreens.at(scrollbar, 175, 30, scrollbar.thumbWidth(),
                TianshuPatternConfigLayout.SCROLLBAR_HEIGHT));
        for (int row = 0; row < TianshuPatternConfigLayout.VISIBLE_ROWS; row++) {
            final int visibleRow = row;
            int rowY = TianshuPatternConfigLayout.rowY(row);
            memberAmounts[row] = TianshuClosedLoopControls.number(root, "memberAmount" + row,
                    MEMBER_AMOUNT_X, rowY + MEMBER_AMOUNT_Y_OFFSET, MEMBER_AMOUNT_WIDTH, NUMBER_FIELD_HEIGHT,
                    19, TianshuClosedLoopPatternConfigScreen::isPositiveLongDraft,
                    value -> submitMemberAmount(visibleRow, value));
            memberRows[row] = -1;
            memberUp[row] = memberMove(visibleRow, -1, MEMBER_UP_X, rowY + 4, Icon.ARROW_UP, "move_up");
            memberDown[row] = memberMove(visibleRow, 1, MEMBER_DOWN_X, rowY + 4, Icon.ARROW_DOWN, "move_down");
        }
        multipliers = new TianshuClosedLoopControls.Multipliers(menu, root,
                "executionMultiplier", new Rect2i(SETTINGS_FIELD_X, SETTINGS_EXECUTION_ROW_Y,
                        SETTINGS_FIELD_WIDTH, NUMBER_FIELD_HEIGHT),
                "storedMultiplier", new Rect2i(SETTINGS_FIELD_X, SETTINGS_STORED_ROW_Y,
                        SETTINGS_FIELD_WIDTH, NUMBER_FIELD_HEIGHT));
        executionMultiplier = multipliers.execution;
        storedMultiplier = multipliers.stored;
        multipliers.sync();
        LdlibScreens.tooltip(executionMultiplier, () -> List.of(Component.translatable(
                "ae2lt.tianshu.terminal.closed_loop.execution_seed_multiplier.tooltip")));
        LdlibScreens.tooltip(storedMultiplier, () -> List.of(Component.translatable(
                "ae2lt.tianshu.terminal.closed_loop.stored_task_multiplier.tooltip")));
        previousCandidate = candidateButton(116, Icon.ARROW_LEFT, -1, "previous_candidate");
        nextCandidate = candidateButton(145, Icon.ARROW_RIGHT, 1, "next_candidate");
        mountWidgetUi(root).setDrawTooltips(false);
        hideParentSlots();
        configurePage();
        scrollbar.setOnScrollChanged(this::refreshVisiblePage);
        updateDetails();
    }

    private UIElement memberMove(int row, int direction, int x, int y, Icon icon, String key) {
        var button = LdlibToolbarButton.toolbar(x, y, () -> LdlibAe2Icons.texture(icon, !menu.getClosedLoopMemberSlots().get(memberRows[row]).getItem().isEmpty()
                        && (direction < 0 ? memberRows[row] > 0
                        : memberRows[row] + 1 < TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS)),
                () -> moveMember(row, direction), () -> List.of(Component.translatable("ae2lt.tianshu.closed_loop." + key)));
        button.setId(key + row);
        root.addChild(button);
        return button;
    }

    private UIElement candidateButton(int x, Icon icon, int direction, String key) {
        var button = LdlibToolbarButton.toolbar(x, TianshuPatternConfigLayout.HEADER_HEIGHT + 4,
                () -> LdlibAe2Icons.texture(icon, menu.closedLoopCandidateCount > 1),
                () -> menu.selectClosedLoopCandidate(direction),
                () -> List.of(Component.translatable("ae2lt.tianshu.closed_loop." + key)));
        button.setId(key);
        root.addChild(button);
        return button;
    }

    private void setPage(Page newPage) {
        if (page == newPage) return;
        page = newPage;
        scrollbar.setCurrentScroll(0);
        configurePage();
    }

    private void configurePage() {
        int rows = switch (page) {
            case MEMBERS -> TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS;
            case OUTPUTS -> TianshuPatternEncodingTermMenu.CLOSED_LOOP_OUTPUT_SLOTS;
            case EXTERNAL_INPUTS -> Math.min(menu.closedLoopExternalInputCount,
                    TianshuPatternEncodingTermMenu.CLOSED_LOOP_RESULT_SLOTS);
            case SEEDS -> Math.min(menu.closedLoopSeedInputCount,
                    TianshuPatternEncodingTermMenu.CLOSED_LOOP_RESULT_SLOTS);
            case SETTINGS -> 0;
        };
        scrollbar.setRange(0,
                Math.max(0, rows - TianshuPatternConfigLayout.VISIBLE_ROWS), 1);
        scrollbar.setVisible(page != Page.SETTINGS && rows > TianshuPatternConfigLayout.VISIBLE_ROWS);
        refreshVisiblePage();
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        refreshVisiblePage();
        updateDetails();
    }

    private void refreshVisiblePage() {
        updateVisibleSlots();
        updateControls();
        requestVisibleResultPage();
    }

    @Override
    public void containerTick() {
        super.containerTick();
        syncMemberAmounts();
        multipliers.sync();
    }

    private void updateVisibleSlots() {
        hideSlots(menu.getClosedLoopMemberSlots());
        hideSlots(menu.getClosedLoopOutputSlots());
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_MEMBER, page != Page.MEMBERS);
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_OUTPUT_MARK, page != Page.OUTPUTS);

        var slots = switch (page) {
            case MEMBERS -> menu.getClosedLoopMemberSlots();
            case OUTPUTS -> menu.getClosedLoopOutputSlots();
            case EXTERNAL_INPUTS, SEEDS, SETTINGS -> List.<AppEngSlot>of();
        };
        int scroll = scrollbar.getCurrentScroll();
        for (int visible = 0; visible < TianshuPatternConfigLayout.VISIBLE_ROWS; visible++) {
            int index = scroll + visible;
            if (index >= slots.size()) break;
            var slot = slots.get(index);
            slot.x = SLOT_X;
            slot.y = TianshuPatternConfigLayout.HEADER_HEIGHT
                    + visible * TianshuPatternConfigLayout.ROW_HEIGHT + ROW_SLOT_Y_OFFSET;
            slot.setActive(true);
        }
    }

    private void updateControls() {
        int scroll = scrollbar.getCurrentScroll();
        for (int visible = 0; visible < TianshuPatternConfigLayout.VISIBLE_ROWS; visible++) {
            int memberIndex = scroll + visible;
            boolean memberPage = page == Page.MEMBERS
                    && memberIndex < TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS;
            var amount = memberAmounts[visible];
            if (memberRows[visible] != memberIndex || !memberPage) amount.blur();
            memberRows[visible] = memberIndex;
            var memberSlot = memberPage ? menu.getClosedLoopMemberSlots().get(memberIndex) : null;
            boolean memberPresent = memberSlot != null && !memberSlot.getItem().isEmpty();
            if (!memberPresent) amount.blur();
            amount.setVisible(memberPage);
            amount.setActive(memberPresent);
            memberUp[visible].setVisible(memberPage);
            memberDown[visible].setVisible(memberPage);
            memberUp[visible].setActive(memberPresent && memberIndex > 0);
            memberDown[visible].setActive(memberPresent
                    && memberIndex + 1 < TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS);

        }
        boolean settings = page == Page.SETTINGS;
        multipliers.setVisible(settings);
        previousCandidate.setVisible(settings);
        nextCandidate.setVisible(settings);
        previousCandidate.setActive(menu.closedLoopCandidateCount > 1);
        nextCandidate.setActive(menu.closedLoopCandidateCount > 1);
        syncMemberAmounts();
        multipliers.sync();
    }

    private void syncMemberAmounts() {
        syncingMemberAmounts = true;
        try {
            if (page == Page.MEMBERS) {
                for (int visible = 0; visible < memberAmounts.length; visible++) {
                    var field = memberAmounts[visible];
                    int index = memberRows[visible];
                    if (field.isFocused() || index < 0
                            || index >= TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS) continue;
                    boolean present = !menu.getClosedLoopMemberSlots().get(index).getItem().isEmpty();
                    String value = present
                            ? Long.toString(Math.max(1L, menu.closedLoopDraftSync.copies(index))) : "";
                    if (!field.getValue().equals(value)) field.setText(value, false);
                }
            }
        } finally {
            syncingMemberAmounts = false;
        }
    }

    private void submitMemberAmount(int visibleRow, String value) {
        if (syncingMemberAmounts || page != Page.MEMBERS || value.isEmpty()) return;
        try {
            long parsed = Long.parseLong(value);
            if (parsed >= 1L) menu.setClosedLoopMemberCopies(memberRows[visibleRow], parsed);
        } catch (NumberFormatException ignored) {
        }
    }

    private void moveMember(int visibleRow, int direction) {
        if (page == Page.MEMBERS) menu.moveClosedLoopMember(memberRows[visibleRow], direction);
    }

    private void initDetails() {
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        slotRowsRoot = addRowsGroup();
        resultRowsRoot = addRowsGroup();
        settingsRoot = addDetailsGroup();
        for (int visible = 0; visible < slotRows.length; visible++) {
            var slotRow = new SlotRow(textColor);
            slotRows[visible] = slotRow;
            slotRowsRoot.addChild(slotRow);
        }
        draftStatus = addLabel(root, Component.empty(), 0xFF666666, 8, 161, FOOTER_TEXT_WIDTH);
        pageCount = addLabel(root, Component.empty(), textColor, 8, 173, FOOTER_TEXT_WIDTH);
        candidate = addLabel(settingsRoot, Component.empty(), textColor,
                12, TianshuPatternConfigLayout.HEADER_HEIGHT + 8, FOOTER_TEXT_WIDTH);
        addLabel(settingsRoot, Component.translatable("ae2lt.tianshu.closed_loop.execution_multiplier"),
                textColor, 12, SETTINGS_EXECUTION_ROW_Y + 2, FOOTER_TEXT_WIDTH);
        addLabel(settingsRoot, Component.translatable("ae2lt.tianshu.closed_loop.stored_multiplier"),
                textColor, 12, SETTINGS_STORED_ROW_Y + 2, FOOTER_TEXT_WIDTH);
        displayedResultPage = null;
    }

    private UIElement addDetailsGroup() {
        var group = new UIElement().setAllowHitTest(false);
        root.addChild(LdlibScreens.at(group, 0, 0, imageWidth, imageHeight));
        return group;
    }

    private UIElement addRowsGroup() {
        var group = new UIElement().setAllowHitTest(false).layout(l -> l.flexDirection(FlexDirection.COLUMN));
        root.addChild(LdlibScreens.at(group, 0, TianshuPatternConfigLayout.HEADER_HEIGHT, imageWidth,
                TianshuPatternConfigLayout.VISIBLE_ROWS * TianshuPatternConfigLayout.ROW_HEIGHT));
        return group;
    }

    private static void styleRow(UIElement row) {
        row.setAllowHitTest(false);
        row.layout(l -> l.widthPercent(100).height(TianshuPatternConfigLayout.ROW_HEIGHT).flexShrink(0));
    }

    private static Label addLabel(UIElement parent, Component text, int color, int x, int y, int width) {
        var label = LdlibScreens.label(text, color);
        label.setAllowHitTest(false);
        label.textStyle(style -> style.textWrap(TextWrap.NONE));
        parent.addChild(LdlibScreens.at(label, x, y, width, 9));
        return label;
    }

    private void updateDetails() {
        boolean settings = page == Page.SETTINGS;
        slotRowsRoot.setVisible(page == Page.MEMBERS || page == Page.OUTPUTS);
        resultRowsRoot.setVisible(page == Page.EXTERNAL_INPUTS || page == Page.SEEDS);
        settingsRoot.setVisible(settings);
        switch (page) {
            case MEMBERS -> updateSlotRows(menu.getClosedLoopMemberSlots(), true);
            case OUTPUTS -> updateSlotRows(menu.getClosedLoopOutputSlots(), false);
            case EXTERNAL_INPUTS -> drawResultRows(ClosedLoopResultPage.Kind.EXTERNAL_INPUTS);
            case SEEDS -> drawResultRows(ClosedLoopResultPage.Kind.SEEDS);
            case SETTINGS -> candidate.setText(Component.translatable("ae2lt.tianshu.closed_loop.candidate",
                    menu.closedLoopCandidateCount == 0 ? 0 : menu.closedLoopCandidateIndex + 1,
                    menu.closedLoopCandidateCount));
        }
        var status = Component.translatable("ae2lt.tianshu.closed_loop.status."
                + menu.closedLoopDraftStatus.name().toLowerCase(Locale.ROOT));
        draftStatus.setText(Component.literal(font.plainSubstrByWidth(status.getString(), FOOTER_TEXT_WIDTH)));
        draftStatus.getTextStyle().textColor(0xFF000000 | draftStatusColor(style, menu.closedLoopDraftStatus));
        pageCount.setVisible(!settings);
        if (!settings) {
            int rows = currentRowCount();
            pageCount.setText(Component.translatable("ae2lt.tianshu.closed_loop.page_count",
                    rows == 0 ? 0 : scrollbar.getCurrentScroll() + 1, rows));
        }
    }

    private void updateSlotRows(List<AppEngSlot> slots, boolean members) {
        int scroll = scrollbar.getCurrentScroll();
        for (int visible = 0; visible < slotRows.length; visible++) {
            int index = scroll + visible;
            var row = slotRows[visible];
            row.setVisible(index < slots.size());
            if (index < slots.size()) {
                var stack = slots.get(index).getItem();
                var role = members || stack.isEmpty() ? null : roleLabel(menu.closedLoopDraftSync.outputRole(index));
                row.update(font, index, stack, members, role);
            }
        }
    }

    private static final class SlotRow extends UIElement {
        private static final int OUTPUT_NAME_WIDTH = ROLE_X - NAME_X - 4;
        private final Label number;
        private final Label memberName;
        private final Label outputName;
        private Component roleMessage = Component.empty();
        private final Button role = new Button();

        private SlotRow(int textColor) {
            number = addLabel(this, Component.empty(), textColor, NAME_X, 8, 13);
            memberName = addLabel(this, Component.empty(), textColor, NAME_X + 13, 8, MEMBER_NAME_WIDTH);
            outputName = addLabel(this, Component.empty(), textColor, NAME_X, 8, OUTPUT_NAME_WIDTH);
            styleRow(this);
            com.moakiee.ae2lt.client.ldlib.LdlibForm.styleButton(role, () -> roleMessage, () -> {});
            role.setActive(false);
            role.setAllowHitTest(false);
            role.setFocusable(false);
            addChild(LdlibScreens.at(role, ROLE_X, 4, ROLE_WIDTH, 16));
        }

        private void update(Font font, int index, ItemStack stack, boolean members, @Nullable Component outputRole) {
            number.setVisible(members);
            memberName.setVisible(members && !stack.isEmpty());
            outputName.setVisible(!members && !stack.isEmpty());
            role.setVisible(outputRole != null);
            if (outputRole != null) {
                roleMessage = outputRole;
            }
            if (members) {
                number.setText(Component.literal(Integer.toString(index + 1)));
                if (!stack.isEmpty()) {
                    memberName.setText(Component.literal(
                            font.plainSubstrByWidth(stack.getHoverName().getString(), MEMBER_NAME_WIDTH)));
                }
            } else if (!stack.isEmpty()) {
                var generic = GenericStack.fromItemStack(stack);
                var name = generic != null && generic.what() != null
                        ? generic.what().getDisplayName() : stack.getHoverName();
                outputName.setText(Component.literal(font.plainSubstrByWidth(name.getString(), OUTPUT_NAME_WIDTH)));
            }
        }
    }

    private void drawResultRows(ClosedLoopResultPage.Kind kind) {
        var resultPage = menu.getClosedLoopResultPage(kind, scrollbar.getCurrentScroll());
        if (resultPage == displayedResultPage) return;
        displayedResultPage = resultPage;
        resultRowsRoot.clearAllChildren();
        if (resultPage != null) {
            for (var entry : resultPage.entries()) {
                resultRowsRoot.addChild(resultRow(font, entry));
            }
        }
    }

    private UIElement resultRow(Font font, GenericStack entry) {
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        var row = new UIElement();
        styleRow(row);
        var stack = GenericStack.wrapInItemStack(entry);
        String formatted = entry.what().formatAmount(entry.amount(), AmountFormat.SLOT);
        var icon = new UIElement().setAllowHitTest(false).style(s -> s.background(
                (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                    graphics.renderItem(stack, (int) x, (int) y);
                    var pose = graphics.pose();
                    pose.pushPose();
                    try {
                        pose.translate(0, 0, 100);
                        LargeStackCountRenderer.renderTerminalLabel(graphics, font, x, y, formatted, false);
                    } finally {
                        pose.popPose();
                    }
                }));
        row.addChild(LdlibScreens.at(icon, SLOT_X, ROW_SLOT_Y_OFFSET, 16, 16));

        var name = Component.literal(font.plainSubstrByWidth(entry.what().getDisplayName().getString(), RESULT_NAME_WIDTH));
        addLabel(row, name, textColor, NAME_X, 8, RESULT_NAME_WIDTH);
        return row;
    }

    private void requestVisibleResultPage() {
        ClosedLoopResultPage.Kind kind = switch (page) {
            case EXTERNAL_INPUTS -> ClosedLoopResultPage.Kind.EXTERNAL_INPUTS;
            case SEEDS -> ClosedLoopResultPage.Kind.SEEDS;
            default -> null;
        };
        if (kind == null) return;
        int offset = scrollbar.getCurrentScroll();
        if (menu.getClosedLoopResultPage(kind, offset) != null) return;
        if (requestedResultKind == kind
                && requestedResultRevision == menu.closedLoopResultRevision
                && requestedResultOffset == offset) return;
        requestedResultKind = kind;
        requestedResultRevision = menu.closedLoopResultRevision;
        requestedResultOffset = offset;
        menu.requestClosedLoopResultPage(kind, offset);
    }

    @Override
    public void drawBG(GuiGraphics graphics, int offsetX, int offsetY,
                       int mouseX, int mouseY, float partialTicks) {
        var ui = mountedUi();
        if (ui != null) ui.getWidget().render(graphics, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closeEditor();
            return true;
        }
        var ui = mountedUi();
        if (ui != null && keyCode != GLFW.GLFW_KEY_TAB && hasFocusedNumber()) {
            ui.getWidget().keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean hasFocusedNumber() {
        if (multipliers.hasFocusedNumber()) return true;
        for (var field : memberAmounts) if (field.isVisible() && field.isFocused()) return true;
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double deltaX, double deltaY) {
        var ui = mountedUi();
        if (ui != null) {
            ui.refreshHoveredElement((float) x, (float) y);
            if (ui.getWidget().mouseScrolled(x, y, deltaX, deltaY)) return true;
        }
        return super.mouseScrolled(x, y, deltaX, deltaY);
    }

    @Override
    public void onClose() {
        closeEditor();
    }

    private void closeEditor() {
        hideSlots(menu.getClosedLoopMemberSlots());
        hideSlots(menu.getClosedLoopOutputSlots());
        returnToParent();
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        var ui = mountedUi();
        if (menu.getCarried().isEmpty() && ui != null && ui.getTooltipTexts() != null
                && !ui.getTooltipTexts().isEmpty()) {
            drawTooltip(graphics, x, y, ui.getTooltipTexts());
            return;
        }
        ClosedLoopResultPage.Kind kind = switch (page) {
            case EXTERNAL_INPUTS -> ClosedLoopResultPage.Kind.EXTERNAL_INPUTS;
            case SEEDS -> ClosedLoopResultPage.Kind.SEEDS;
            default -> null;
        };
        int localX = x - leftPos;
        int relativeY = y - topPos - TianshuPatternConfigLayout.HEADER_HEIGHT - ROW_SLOT_Y_OFFSET;
        int row = relativeY / TianshuPatternConfigLayout.ROW_HEIGHT;
        if (kind != null && localX >= SLOT_X && localX < SLOT_X + 16 && relativeY >= 0
                && row < TianshuPatternConfigLayout.VISIBLE_ROWS
                && relativeY % TianshuPatternConfigLayout.ROW_HEIGHT < 16) {
            var resultPage = menu.getClosedLoopResultPage(kind, scrollbar.getCurrentScroll());
            if (resultPage != null && row < resultPage.entries().size()) {
                graphics.renderTooltip(font, GenericStack.wrapInItemStack(resultPage.entries().get(row)), x, y);
                return;
            }
        }
        super.renderTooltip(graphics, x, y);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        int index = hoveredSlot == null ? -1 : menu.getClosedLoopMemberSlots().indexOf(hoveredSlot);
        if (index < 0 || stack.isEmpty()) return lines;
        TianshuClosedLoopEncodingPanel.appendMemberTooltip(lines, menu, index, stack, minecraft.level);
        return lines;
    }

    private void hideParentSlots() {
        for (var semantic : List.of(
                SlotSemantics.CRAFTING_GRID,
                SlotSemantics.CRAFTING_RESULT,
                SlotSemantics.PROCESSING_INPUTS,
                SlotSemantics.PROCESSING_OUTPUTS,
                SlotSemantics.SMITHING_TABLE_TEMPLATE,
                SlotSemantics.SMITHING_TABLE_BASE,
                SlotSemantics.SMITHING_TABLE_ADDITION,
                SlotSemantics.SMITHING_TABLE_RESULT,
                SlotSemantics.STONECUTTING_INPUT,
                SlotSemantics.BLANK_PATTERN,
                SlotSemantics.ENCODED_PATTERN,
                SlotSemantics.PLAYER_INVENTORY,
                SlotSemantics.PLAYER_HOTBAR,
                SlotSemantics.TOOLBOX)) {
            setSlotsHidden(semantic, true);
        }
    }

    private static void hideSlots(List<? extends AppEngSlot> slots) {
        for (var slot : slots) {
            slot.setActive(false);
            slot.x = HIDDEN_SLOT;
            slot.y = HIDDEN_SLOT;
        }
    }

    private int currentRowCount() {
        return switch (page) {
            case MEMBERS -> TianshuPatternEncodingTermMenu.CLOSED_LOOP_MEMBER_SLOTS;
            case OUTPUTS -> TianshuPatternEncodingTermMenu.CLOSED_LOOP_OUTPUT_SLOTS;
            case EXTERNAL_INPUTS -> Math.min(menu.closedLoopExternalInputCount,
                    TianshuPatternEncodingTermMenu.CLOSED_LOOP_RESULT_SLOTS);
            case SEEDS -> Math.min(menu.closedLoopSeedInputCount,
                    TianshuPatternEncodingTermMenu.CLOSED_LOOP_RESULT_SLOTS);
            case SETTINGS -> 1;
        };
    }

    private static boolean isPositiveLongDraft(String value) {
        if (value.isEmpty()) return true;
        try {
            return Long.parseLong(value) >= 1L;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static Component pageLabel(Page page) {
        return Component.translatable("ae2lt.tianshu.closed_loop.page."
                + page.name().toLowerCase(Locale.ROOT));
    }

    private static Component roleLabel(int role) {
        return switch (role) {
            case 1 -> Component.translatable("ae2lt.tianshu.closed_loop.role.primary")
                    .withStyle(ChatFormatting.GREEN);
            case 2 -> Component.translatable("ae2lt.tianshu.closed_loop.role.secondary");
            default -> Component.translatable("ae2lt.tianshu.closed_loop.role.none")
                    .withStyle(ChatFormatting.GRAY);
        };
    }

    static int draftStatusColor(ScreenStyle style, ClosedLoopDraftStatus status) {
        return switch (status) {
            case VALID, ENCODED -> AE2GuiPalette.accent(style, 0x228822);
            case EMPTY, NO_CANDIDATE -> style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
            case MISSING_PRIMARY_OUTPUT -> AE2GuiPalette.accent(style, 0xAA7700);
            default -> style.getColor(PaletteColor.ERROR).toARGB();
        };
    }

    private enum Page {
        MEMBERS,
        OUTPUTS,
        EXTERNAL_INPUTS,
        SEEDS,
        SETTINGS
    }
}
