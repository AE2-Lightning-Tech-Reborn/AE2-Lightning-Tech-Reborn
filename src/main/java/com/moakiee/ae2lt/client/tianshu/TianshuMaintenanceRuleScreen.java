package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.client.api.AEKeyRendering;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.AESubScreen;
import guideme.PageAnchor;
import appeng.util.Icon;
import appeng.client.gui.widgets.AE2Button;
import appeng.client.gui.widgets.AECheckbox;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.client.gui.widgets.TabButton;
import appeng.core.localization.ButtonToolTips;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceBadge;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceStatus;
import com.moakiee.ae2lt.logic.tianshu.maintenance.ReservedStockMatchMode;
import com.moakiee.ae2lt.logic.tianshu.terminal.MaintenanceEditorData;
import com.moakiee.ae2lt.menu.TianshuMaintenanceMenu;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.network.tianshu.SaveMaintenanceRulePacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import com.mojang.blaze3d.platform.InputConstants;

/** Shift-middle-click inventory-maintenance rule editor, backed by the menu-bound Tianshu. */
public final class TianshuMaintenanceRuleScreen<M extends MEStorageMenu & TianshuMaintenanceMenu>
        extends AESubScreen<M, AEBaseScreen<M>> {
    @Override
    protected PageAnchor getHelpTopic() {
        return TianshuMaintenanceTermScreen.terminalHelpTopic(menu, "inventory-maintenance");
    }

    private static final int LIST_LEFT = 9;
    private static final int LIST_RIGHT = 187;
    private static final int FIRST_ROW_Y = 134;
    private static final int ROW_HEIGHT = 17;
    private static final int VISIBLE_ROWS = 3;

    private final Draft draft;
    private final AETextField lower;
    private final AETextField upper;
    private final AETextField perJob;
    private final AECheckbox enabled;
    private final Scrollbar scrollbar;
    private final AE2Button saveButton;
    private final AE2Button deleteButton;
    private final AE2Button checkButton;
    private final AE2Button cancelJobButton;
    private boolean deleteArmed;

    public TianshuMaintenanceRuleScreen(
            AEBaseScreen<M> parent, MaintenanceEditorData data) {
        super(parent, "/screens/tianshu_maintenance_rule.json");
        draft = new Draft(data);

        lower = numberField("lower", data.lowerThreshold());
        upper = numberField("upper", data.upperThreshold());
        perJob = numberField("perJob", data.amountPerJob());
        enabled = widgets.addCheckbox("enabled",
                Component.translatable("ae2lt.tianshu.maintenance.enabled"), () -> { });
        enabled.setSelected(data.enabled());

        scrollbar = widgets.addScrollBar("scrollbar", Scrollbar.SMALL);
        scrollbar.setCaptureMouseWheel(false);
        checkButton = widgets.addButton("check",
                Component.translatable("ae2lt.tianshu.maintenance.check_now"), this::checkNow);
        cancelJobButton = widgets.addButton("cancelJob",
                Component.translatable("ae2lt.tianshu.maintenance.cancel_job"), this::cancelJob);
        deleteButton = widgets.addButton("delete",
                Component.translatable("ae2lt.tianshu.maintenance.delete"), this::delete);
        widgets.addButton("cancel", Component.translatable("gui.cancel"), this::returnToParent);
        saveButton = widgets.addButton("save", Component.translatable("gui.done"), this::save);
        widgets.add("back", new TabButton(
                Icon.BACK, Component.translatable("gui.back"), ignored -> returnToParent()));
    }

    @Override
    public void init() {
        // Preserve the parent terminal's slot positions before this sub-screen hides them.
        hideTerminalSlots();
        super.init();
    }

    private AETextField numberField(String id, long initialValue) {
        var field = widgets.addTextField(id);
        field.setMaxLength(19);
        com.moakiee.ae2lt.client.gui.DraftTextInput.bind(field, TianshuMaintenanceRuleScreen::isNonNegativeIntegerDraft, ignored -> {});
        field.setValue(Long.toString(initialValue));
        return field;
    }

    private static boolean isNonNegativeIntegerDraft(String value) {
        if (value.isEmpty()) return true;
        try {
            return Long.parseLong(value) >= 0L;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private void hideTerminalSlots() {
        for (var slot : menu.slots) {
            var semantic = menu.getSlotSemantic(slot);
            if (semantic != null) setSlotsHidden(semantic, true);
        }
    }

    @Override
    public void extractSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY) {
        // This screen renders its target and topology itself. The shared menu's
        // processing-pattern draft slots must never bleed through this sub-screen,
        // even if another screen or compatibility mod repositions them.
    }

    @Override
    protected boolean isHovering(Slot slot, double mouseX, double mouseY) {
        return false;
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        scrollbar.setRange(0, Math.max(0, draft.reserves.size() - VISIBLE_ROWS),
                Math.max(1, VISIBLE_ROWS - 1));
        saveButton.active = validationError() == null;
        deleteButton.visible = draft.data.ruleId() != null;
        deleteButton.active = draft.data.ruleId() != null;
        deleteButton.setMessage(Component.translatable(deleteArmed
                ? "ae2lt.tianshu.maintenance.confirm_delete"
                : "ae2lt.tianshu.maintenance.delete"));

        boolean existing = draft.data.ruleId() != null;
        checkButton.visible = existing;
        checkButton.active = existing && draft.data.status() != InventoryMaintenanceStatus.CRAFTING
                && draft.data.status() != InventoryMaintenanceStatus.CANCELLING;
        cancelJobButton.visible = existing;
        cancelJobButton.active = existing && (draft.data.status() == InventoryMaintenanceStatus.CRAFTING
                || draft.data.status() == InventoryMaintenanceStatus.CANCELLING);
    }

    @Override
    public void drawFG(GuiGraphicsExtractor graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        super.drawFG(graphics, offsetX, offsetY, mouseX, mouseY);
        graphics.text(font, Component.translatable(draft.data.ruleId() == null
                        ? "ae2lt.tianshu.maintenance.create_title"
                        : "ae2lt.tianshu.maintenance.edit_title"),
                10, 9, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        graphics.item(draft.data.target().wrapForDisplayOrFilter(), 16, 32);
        graphics.text(font,
                font.plainSubstrByWidth(draft.data.target().getDisplayName().getString(), 147),
                39, 29, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        var stockAndStatus = Component.translatable("ae2lt.tianshu.maintenance.stock_and_status",
                compactAmount(draft.data.target(), draft.data.currentStock()),
                Component.translatable(statusKey(draft.data.status())));
        graphics.text(font, font.plainSubstrByWidth(stockAndStatus.getString(), 147),
                39, 41, statusColor(draft.data.status()), false);

        graphics.text(font, Component.translatable("ae2lt.tianshu.maintenance.lower"),
                10, 57, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        graphics.text(font, Component.translatable("ae2lt.tianshu.maintenance.upper"),
                73, 57, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        graphics.text(font, Component.translatable("ae2lt.tianshu.maintenance.batch"),
                137, 57, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);

        Component validationError = validationError();
        if (validationError != null) {
            graphics.text(font,
                    font.plainSubstrByWidth(validationError.getString(), 181),
                    10, 116, style.getColor(PaletteColor.ERROR).toARGB(), false);
        } else if (draft.data.recoveryPage()) {
            graphics.text(font,
                    Component.translatable("ae2lt.tianshu.maintenance.recovery_page"),
                    10, 116, style.getColor(PaletteColor.ERROR).toARGB(), false);
        } else {
            graphics.text(font,
                    Component.translatable("ae2lt.tianshu.maintenance.topology"),
                    10, 116, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
            drawCentered(graphics,
                    Component.translatable("ae2lt.tianshu.maintenance.column.stock"),
                    117, 116, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
            drawCentered(graphics,
                    Component.translatable("ae2lt.tianshu.maintenance.column.global_short"),
                    151, 116, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
            drawCentered(graphics,
                    Component.translatable("ae2lt.tianshu.maintenance.column.rule_short"),
                    179, 116, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        }
        drawTopology(graphics, mouseX - leftPos, mouseY - topPos);
    }

    private void drawTopology(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int start = scrollbar.getCurrentScroll();
        int end = Math.min(draft.reserves.size(), start + VISIBLE_ROWS);
        int text = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        for (int index = start; index < end; index++) {
            int row = index - start;
            int y = FIRST_ROW_Y + row * ROW_HEIGHT;
            var entry = draft.reserves.get(index);
            boolean hovered = mouseY >= y && mouseY < y + ROW_HEIGHT - 1
                    && mouseX >= LIST_LEFT && mouseX < LIST_RIGHT;
            var background = hovered ? GuiSprite.TIANSHU_ROW_HOVER
                    : (row & 1) == 0 ? GuiSprite.TIANSHU_ROW_EVEN : GuiSprite.TIANSHU_ROW_ODD;
            background.overlay(graphics, LIST_LEFT, y, LIST_RIGHT - LIST_LEFT, ROW_HEIGHT - 1);
            int indent = Math.min(4, entry.depth) * 4;
            graphics.item(entry.key.wrapForDisplayOrFilter(), 11 + indent, y + 1);
            graphics.text(font,
                    font.plainSubstrByWidth(entry.key.getDisplayName().getString(), 69 - indent),
                    31 + indent, y + 4, entry.craftable ? text : style.getColor(PaletteColor.ERROR).toARGB(), false);
            drawRightAligned(graphics, Component.literal(compactAmount(entry.key, entry.storedAmount)),
                    125, y + 4, text);
            drawRightAligned(graphics, reserveText(entry.globalAmount, entry.globalMode),
                    158, y + 4, entry.globalAmount == 0L ? text : com.moakiee.ae2lt.client.gui.AE2GuiPalette.accent(style, 0xFF245E91));
            drawRightAligned(graphics, reserveText(entry.ruleAmount, entry.ruleMode),
                    185, y + 4, entry.ruleAmount == 0L ? text : com.moakiee.ae2lt.client.gui.AE2GuiPalette.accent(style, 0xFF794D91));
        }
    }

    private void drawRightAligned(
            GuiGraphicsExtractor graphics, Component text, int right, int y, int color) {
        graphics.text(font, text, right - font.width(text), y, color, false);
    }

    private void drawCentered(
            GuiGraphicsExtractor graphics, Component text, int center, int y, int color) {
        graphics.text(font, text, center - font.width(text) / 2, y, color, false);
    }

    private static Component reserveText(long amount, ReservedStockMatchMode mode) {
        String value = amount < 0L ? "∞" : Long.toString(amount);
        return Component.literal(value + (mode == ReservedStockMatchMode.IGNORE_SECONDARY ? "*" : ""));
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean handled) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE || button == InputConstants.MOUSE_BUTTON_LEFT) {
            int row = (int) ((mouseY - topPos - FIRST_ROW_Y) / ROW_HEIGHT);
            int index = scrollbar.getCurrentScroll() + row;
            if (mouseY >= topPos + FIRST_ROW_Y
                    && mouseY < topPos + FIRST_ROW_Y + VISIBLE_ROWS * ROW_HEIGHT
                    && row >= 0 && row < VISIBLE_ROWS && index < draft.reserves.size()
                    && mouseX >= leftPos + LIST_LEFT && mouseX < leftPos + LIST_RIGHT) {
                var reserve = draft.reserves.get(index);
                switchToScreen(new ReserveEditorScreen<>(this, reserve,
                        draft.data.target().equals(reserve.key) ? draft.data.variants() : List.of()));
                return true;
            }
        }
        return super.mouseClicked(event, handled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= leftPos + LIST_LEFT && mouseX < leftPos + LIST_RIGHT
                && mouseY >= topPos + FIRST_ROW_Y
                && mouseY < topPos + FIRST_ROW_Y + VISIBLE_ROWS * ROW_HEIGHT) {
            scrollbar.setCurrentScroll(scrollbar.getCurrentScroll() - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor graphics, int x, int y) {
        int row = (y - topPos - FIRST_ROW_Y) / ROW_HEIGHT;
        int index = scrollbar.getCurrentScroll() + row;
        if (y >= topPos + FIRST_ROW_Y && y < topPos + FIRST_ROW_Y + VISIBLE_ROWS * ROW_HEIGHT
                && row >= 0 && row < VISIBLE_ROWS && index >= 0 && index < draft.reserves.size()
                && x >= leftPos + LIST_LEFT && x < leftPos + LIST_RIGHT) {
            var reserve = draft.reserves.get(index);
            var lines = new ArrayList<Component>();
            lines.add(reserve.key.getDisplayName());
            lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.stock",
                    compactAmount(reserve.key, reserve.storedAmount)).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("ae2lt.tianshu.reserve.global_value",
                    formatReserve(reserve.globalAmount), modeLabel(reserve.globalMode))
                    .withStyle(ChatFormatting.BLUE));
            lines.add(Component.translatable("ae2lt.tianshu.reserve.rule_value",
                    formatReserve(reserve.ruleAmount), modeLabel(reserve.ruleMode))
                    .withStyle(ChatFormatting.DARK_PURPLE));
            lines.add(Component.translatable("ae2lt.tianshu.maintenance.click_edit_reserve")
                    .withStyle(ChatFormatting.DARK_GRAY));
            drawTooltip(graphics, x, y, lines);
            return;
        }
        super.extractTooltip(graphics, x, y);
    }

    private Component validationError() {
        Long parsedLower = parse(lower);
        Long parsedUpper = parse(upper);
        Long parsedPerJob = parse(perJob);
        if (parsedLower == null || parsedUpper == null || parsedPerJob == null) {
            return Component.translatable("ae2lt.tianshu.maintenance.error.number");
        }
        if (parsedUpper < parsedLower) {
            return Component.translatable("ae2lt.tianshu.maintenance.error.thresholds");
        }
        if (parsedPerJob <= 0L) {
            return Component.translatable("ae2lt.tianshu.maintenance.error.batch");
        }
        return null;
    }

    private void save() {
        if (validationError() != null) return;
        long parsedLower = parse(lower);
        long parsedUpper = parse(upper);
        long parsedPerJob = parse(perJob);
        var edits = draft.reserves.stream().map(entry -> new SaveMaintenanceRulePacket.ReserveEdit(
                entry.key, entry.globalAmount, entry.globalMode,
                entry.ruleAmount, entry.ruleMode)).toList();
        menu.sendMaintenanceSave(new SaveMaintenanceRulePacket(
                menu.containerId, menu.getTianshuSelectionRevision(), draft.data.target(),
                draft.data.ruleId(), false, parsedLower, parsedUpper, parsedPerJob,
                enabled.isSelected(), edits));
        returnToParent();
    }

    private void delete() {
        if (draft.data.ruleId() == null) return;
        if (!deleteArmed) {
            deleteArmed = true;
            return;
        }
        menu.sendMaintenanceSave(new SaveMaintenanceRulePacket(
                menu.containerId, menu.getTianshuSelectionRevision(), draft.data.target(),
                draft.data.ruleId(), true, 0L, 1L, 1L, false, List.of()));
        returnToParent();
    }

    private void checkNow() {
        if (draft.data.ruleId() == null) return;
        menu.runMaintenanceAction(draft.data.ruleId(), false);
        returnToParent();
    }

    private void cancelJob() {
        if (draft.data.ruleId() == null) return;
        menu.runMaintenanceAction(draft.data.ruleId(), true);
        returnToParent();
    }

    private static Long parse(AETextField field) {
        try {
            return Long.parseLong(field.getValue());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        int keyCode = event.key(), scanCode = event.keycode(), modifiers = event.modifiers();
        if (keyCode == InputConstants.KEY_ESCAPE) {
            returnToParent();
            return true;
        }
        return super.keyPressed(event);
    }

    private static String compactAmount(AEKey key, long amount) {
        return key.formatAmount(Math.max(0L, amount), AmountFormat.SLOT);
    }

    private static String formatReserve(long amount) {
        return amount < 0L ? "∞" : Long.toString(amount);
    }

    private static Component modeLabel(ReservedStockMatchMode mode) {
        return Component.translatable(mode == ReservedStockMatchMode.EXACT
                ? "ae2lt.tianshu.reserve.exact" : "ae2lt.tianshu.reserve.ignore_nbt");
    }

    private static String statusKey(InventoryMaintenanceStatus status) {
        return "ae2lt.tianshu.maintenance.status." + status.name().toLowerCase(Locale.ROOT);
    }

    private int statusColor(InventoryMaintenanceStatus status) {
        return switch (InventoryMaintenanceBadge.from(status)) {
            case GREEN -> com.moakiee.ae2lt.client.gui.AE2GuiPalette.accent(style, 0xFF2B8E43);
            case YELLOW -> com.moakiee.ae2lt.client.gui.AE2GuiPalette.accent(style, 0xFF9B6A16);
            case RED -> style.getColor(PaletteColor.ERROR).toARGB();
            case GRAY -> style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        };
    }

    private static final class Draft {
        final MaintenanceEditorData data;
        final List<ReserveDraft> reserves = new ArrayList<>();

        Draft(MaintenanceEditorData data) {
            this.data = data;
            for (var entry : data.topology()) reserves.add(new ReserveDraft(entry));
        }
    }

    private static final class ReserveDraft {
        final AEKey key;
        final int depth;
        final boolean craftable;
        final long storedAmount;
        long globalAmount;
        ReservedStockMatchMode globalMode;
        long ruleAmount;
        ReservedStockMatchMode ruleMode;

        ReserveDraft(MaintenanceEditorData.TopologyEntry entry) {
            key = entry.key();
            depth = entry.depth();
            craftable = entry.craftable();
            storedAmount = entry.storedAmount();
            globalAmount = entry.globalReserve();
            globalMode = entry.globalMode();
            ruleAmount = entry.ruleReserve();
            ruleMode = entry.ruleMode();
        }
    }

    /** Second-level editor. Values are committed to the parent draft only when Done is pressed. */
    private static final class ReserveEditorScreen<M extends MEStorageMenu & TianshuMaintenanceMenu>
            extends AESubScreen<M, TianshuMaintenanceRuleScreen<M>> {
        @Override
        protected PageAnchor getHelpTopic() {
            return TianshuMaintenanceTermScreen.terminalHelpTopic(menu,
                    global ? "global-reserves" : "inventory-maintenance");
        }

        private static final int VARIANT_FIRST_ROW = 134;
        private static final int VARIANT_ROW_HEIGHT = 17;
        private static final int VISIBLE_VARIANTS = 3;

        private final ReserveDraft reserve;
        private final List<MaintenanceEditorData.VariantEntry> variants;
        private final AETextField amount;
        private final AE2Button scopeButton;
        private final AE2Button modeButton;
        private final AE2Button deleteButton;
        private final AE2Button saveButton;
        private final Scrollbar scrollbar;
        private boolean global = true;
        private long globalAmount;
        private ReservedStockMatchMode globalMode;
        private long ruleAmount;
        private ReservedStockMatchMode ruleMode;

        ReserveEditorScreen(
                TianshuMaintenanceRuleScreen<M> parent,
                ReserveDraft reserve,
                List<MaintenanceEditorData.VariantEntry> variants) {
            this(parent, reserve, variants, new EditorState(
                    true, reserve.globalAmount, reserve.globalMode,
                    reserve.ruleAmount, reserve.ruleMode));
        }

        private ReserveEditorScreen(
                TianshuMaintenanceRuleScreen<M> parent,
                ReserveDraft reserve,
                List<MaintenanceEditorData.VariantEntry> variants,
                EditorState state) {
            super(parent, state.selectedMode() == ReservedStockMatchMode.IGNORE_SECONDARY
                    ? "/screens/tianshu_reserve_edit_expanded.json"
                    : "/screens/tianshu_reserve_edit.json");
            this.reserve = reserve;
            this.variants = List.copyOf(variants);
            global = state.global;
            globalAmount = state.globalAmount;
            globalMode = state.globalMode;
            ruleAmount = state.ruleAmount;
            ruleMode = state.ruleMode;

            scrollbar = widgets.addScrollBar("scrollbar", Scrollbar.SMALL);
            scrollbar.setCaptureMouseWheel(false);
            amount = widgets.addTextField("amount");
            amount.setMaxLength(19);
            com.moakiee.ae2lt.client.gui.DraftTextInput.bind(amount, ReserveEditorScreen::validDraft, ignored -> {});
            amount.setValue(formatReserve(globalAmount).replace("∞", "-1"));
            scopeButton = widgets.addButton("scope", scopeLabel(), this::toggleScope);
            modeButton = widgets.addButton("mode", modeLabel(), this::toggleMode);
            widgets.addButton("zero", Component.literal("0"), () -> amount.setValue("0"));
            widgets.addButton("stack", Component.literal("64"), () -> amount.setValue("64"));
            widgets.addButton("infinite", Component.literal("∞"), () -> amount.setValue("-1"));
            deleteButton = widgets.addButton("delete",
                    Component.translatable("ae2lt.tianshu.reserve.delete"), this::delete);
            widgets.addButton("cancel", Component.translatable("gui.cancel"), this::returnToParent);
            saveButton = widgets.addButton("save", Component.translatable("gui.done"), this::save);
            widgets.add("back", new TabButton(
                    Icon.BACK, Component.translatable("gui.back"), ignored -> returnToParent()));
        }

        @Override
        public void extractSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY) {
            // The reserve editor also uses only manually rendered item previews.
        }

        @Override
        protected boolean isHovering(Slot slot, double mouseX, double mouseY) {
            return false;
        }

        private static boolean validDraft(String value) {
            if (value.isEmpty() || value.equals("-1")) return true;
            try {
                return Long.parseLong(value) >= 0L;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }

        private long parsedAmount() {
            try {
                long value = Long.parseLong(amount.getValue());
                return value >= -1L ? value : Long.MIN_VALUE;
            } catch (NumberFormatException ignored) {
                return Long.MIN_VALUE;
            }
        }

        private void storeVisibleDraft() {
            long parsed = parsedAmount();
            if (parsed == Long.MIN_VALUE) return;
            if (global) globalAmount = parsed;
            else ruleAmount = parsed;
        }

        private void toggleScope() {
            if (parsedAmount() == Long.MIN_VALUE) return;
            storeVisibleDraft();
            global = !global;
            reopen();
        }

        private void toggleMode() {
            if (parsedAmount() == Long.MIN_VALUE) return;
            storeVisibleDraft();
            if (global) {
                globalMode = globalMode == ReservedStockMatchMode.EXACT
                        ? ReservedStockMatchMode.IGNORE_SECONDARY : ReservedStockMatchMode.EXACT;
            } else {
                ruleMode = ruleMode == ReservedStockMatchMode.EXACT
                        ? ReservedStockMatchMode.IGNORE_SECONDARY : ReservedStockMatchMode.EXACT;
            }
            reopen();
        }

        private void reopen() {
            switchToScreen(new ReserveEditorScreen<>(getParent(), reserve, variants,
                    new EditorState(global, globalAmount, globalMode, ruleAmount, ruleMode)));
        }

        private Component scopeLabel() {
            return Component.translatable(global
                    ? "ae2lt.tianshu.reserve.global" : "ae2lt.tianshu.reserve.rule");
        }

        private Component modeLabel() {
            var mode = global ? globalMode : ruleMode;
            return TianshuMaintenanceRuleScreen.modeLabel(mode);
        }

        private void save() {
            if (parsedAmount() == Long.MIN_VALUE) return;
            storeVisibleDraft();
            reserve.globalAmount = globalAmount;
            reserve.globalMode = globalMode;
            reserve.ruleAmount = ruleAmount;
            reserve.ruleMode = ruleMode;
            returnToParent();
        }

        private void delete() {
            if (global) globalAmount = 0L;
            else ruleAmount = 0L;
            reserve.globalAmount = globalAmount;
            reserve.globalMode = globalMode;
            reserve.ruleAmount = ruleAmount;
            reserve.ruleMode = ruleMode;
            returnToParent();
        }

        @Override
        protected void updateBeforeRender() {
            super.updateBeforeRender();
            deleteButton.active = (global ? globalAmount : ruleAmount) != 0L;
            saveButton.active = parsedAmount() != Long.MIN_VALUE;
            scopeButton.setMessage(scopeLabel());
            modeButton.setMessage(modeLabel());
            boolean showVariants = (global ? globalMode : ruleMode)
                    == ReservedStockMatchMode.IGNORE_SECONDARY && !variants.isEmpty();
            scrollbar.setVisible(showVariants);
            scrollbar.setRange(0, Math.max(0, variants.size() - VISIBLE_VARIANTS), 1);
        }

        @Override
        public void drawFG(GuiGraphicsExtractor graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
            super.drawFG(graphics, offsetX, offsetY, mouseX, mouseY);
            graphics.text(font, Component.translatable("ae2lt.tianshu.reserve.title"),
                    10, 9, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
            graphics.item(reserve.key.wrapForDisplayOrFilter(), 16, 32);
            graphics.text(font,
                    font.plainSubstrByWidth(reserve.key.getDisplayName().getString(), 147),
                    39, 35, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
            graphics.text(font, Component.translatable("ae2lt.tianshu.reserve.current_stock",
                    compactAmount(reserve.key, reserve.storedAmount)), 10, 83, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
            var amountLabel = Component.translatable("ae2lt.tianshu.reserve.amount");
            graphics.text(font, font.plainSubstrByWidth(amountLabel.getString(), 64),
                    10, 99, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);

            var selectedMode = global ? globalMode : ruleMode;
            if (selectedMode == ReservedStockMatchMode.IGNORE_SECONDARY) {
                if (!variants.isEmpty()) {
                    graphics.text(font,
                            Component.translatable("ae2lt.tianshu.reserve.variant_title"),
                            10, 116, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
                    int start = scrollbar.getCurrentScroll();
                    int end = Math.min(variants.size(), start + VISIBLE_VARIANTS);
                    for (int index = start; index < end; index++) {
                        int y = VARIANT_FIRST_ROW + (index - start) * VARIANT_ROW_HEIGHT;
                        var variant = variants.get(index);
                        graphics.item(variant.key().wrapForDisplayOrFilter(), 12, y);
                        graphics.text(font,
                                font.plainSubstrByWidth(
                                        variant.key().getDisplayName().getString(), 112),
                                33, y + 4, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
                        String stock = compactAmount(variant.key(), variant.storedAmount());
                        graphics.text(font, stock, 185 - font.width(stock), y + 4,
                                variant.craftable() ? com.moakiee.ae2lt.client.gui.AE2GuiPalette.accent(style, 0xFF2F6D3C)
                                        : style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
                    }
                } else {
                    var emptyText = Component.translatable(
                            "ae2lt.tianshu.reserve.variant_empty");
                    graphics.text(font, emptyText,
                            98 - font.width(emptyText) / 2, 156, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
                }
            }
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            var selectedMode = global ? globalMode : ruleMode;
            if (selectedMode == ReservedStockMatchMode.IGNORE_SECONDARY
                    && !variants.isEmpty()
                    && mouseY >= topPos + VARIANT_FIRST_ROW
                    && mouseY < topPos + VARIANT_FIRST_ROW + VISIBLE_VARIANTS * VARIANT_ROW_HEIGHT) {
                scrollbar.setCurrentScroll(scrollbar.getCurrentScroll() - (int) Math.signum(scrollY));
                return true;
            }
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }

        @Override
        protected void extractTooltip(GuiGraphicsExtractor graphics, int x, int y) {
            int row = (y - topPos - VARIANT_FIRST_ROW) / VARIANT_ROW_HEIGHT;
            int index = scrollbar.getCurrentScroll() + row;
            var selectedMode = global ? globalMode : ruleMode;
            if (selectedMode == ReservedStockMatchMode.IGNORE_SECONDARY
                    && y >= topPos + VARIANT_FIRST_ROW
                    && y < topPos + VARIANT_FIRST_ROW + VISIBLE_VARIANTS * VARIANT_ROW_HEIGHT
                    && row >= 0 && row < VISIBLE_VARIANTS
                    && index >= 0 && index < variants.size()
                    && x >= leftPos + 9 && x < leftPos + 187) {
                var variant = variants.get(index);
                var lines = new ArrayList<>(AEKeyRendering.getTooltip(variant.key()));
                lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.stock",
                        compactAmount(variant.key(), variant.storedAmount()))
                        .withStyle(ChatFormatting.GRAY));
                if (variant.craftable()) {
                    lines.add(ButtonToolTips.Craftable.text().withStyle(ChatFormatting.GREEN));
                }
                drawTooltip(graphics, x, y, lines);
                return;
            }
            super.extractTooltip(graphics, x, y);
        }

        @Override
        public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        int keyCode = event.key(), scanCode = event.keycode(), modifiers = event.modifiers();
            if (keyCode == InputConstants.KEY_ESCAPE) {
                returnToParent();
                return true;
            }
            return super.keyPressed(event);
        }

        private record EditorState(
                boolean global,
                long globalAmount,
                ReservedStockMatchMode globalMode,
                long ruleAmount,
                ReservedStockMatchMode ruleMode) {
            ReservedStockMatchMode selectedMode() {
                return global ? globalMode : ruleMode;
            }
        }
    }
}
