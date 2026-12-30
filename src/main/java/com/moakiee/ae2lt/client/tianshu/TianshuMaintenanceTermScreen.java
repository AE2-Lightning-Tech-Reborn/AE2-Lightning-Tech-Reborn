package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibTerminalScrollbar;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarHost;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;

import appeng.client.gui.Icon;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.Repo;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.SettingToggleButton;
import appeng.api.config.Settings;
import appeng.api.config.ViewItems;
import appeng.api.client.AEKeyRendering;
import appeng.core.localization.ButtonToolTips;
import appeng.core.localization.Tooltips;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.IClientRepo;
import appeng.api.stacks.AEItemKey;
import appeng.util.prioritylist.IPartitionList;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import appeng.client.gui.me.common.RepoSlot;
import org.lwjgl.glfw.GLFW;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceBadge;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import com.moakiee.ae2lt.menu.TianshuMaintenanceMenu;
import appeng.menu.me.common.MEStorageMenu;
import guideme.PageAnchor;
import net.minecraft.resources.ResourceLocation;

/** ME inventory maintenance UI shared by crafting and pattern terminal screens. */
public abstract class TianshuMaintenanceTermScreen<M extends MEStorageMenu & TianshuMaintenanceMenu>
        extends MEStorageScreen<M> implements LdlibToolbarHost {

    /** Content-only drawing used by composite terminal hosts. It never opens another container. */
    public final void prepareEmbeddedPanel() {
        updateBeforeRender();
        widgets.updateBeforeRender();
        for (String key : getStyle().getText().keySet()) if (!key.equals("crafting_grid_title")) setTextHidden(key, true);
    }

    public final net.minecraft.client.renderer.Rect2i embeddedPanelBounds() {
        boolean pattern = menu instanceof TianshuPatternEncodingTermMenu;
        return new net.minecraft.client.renderer.Rect2i(leftPos + 7, topPos + imageHeight - 180,
                pattern ? 190 : 186, pattern ? (com.moakiee.ae2lt.integration.useless.UselessModCompat.isLoaded() ? 136 : 114) : 94);
    }

    public final void drawEmbeddedBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBG(graphics, leftPos, topPos, mouseX, mouseY, partialTick);
        // The native terminal bottom also contains player inventory decoration. Only its work area is embedded.
        GuiSprite.TIANSHU_MAINTENANCE_FOOTER.draw(graphics, leftPos + 7, topPos + imageHeight - 96, 165, 96);
        widgets.drawBackgroundLayer(graphics,
                new net.minecraft.client.renderer.Rect2i(leftPos, topPos, imageWidth, imageHeight),
                new appeng.client.Point(mouseX - leftPos, mouseY - topPos));
        for (var renderable : renderables) renderable.render(graphics, mouseX, mouseY, partialTick);
    }

    public final void drawEmbeddedForeground(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos, topPos, 0);
        renderLabels(graphics, mouseX, mouseY);
        graphics.pose().popPose();
    }

    public final void drawEmbeddedSlot(GuiGraphics graphics, Slot slot) {
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos, topPos, 0);
        renderSlot(graphics, slot);
        graphics.pose().popPose();
    }

    public final void updateEmbeddedHover(double mouseX, double mouseY) {
        hoveredSlot = null;
        for (var slot : menu.slots) {
            if (slot.isActive() && isHovering(slot, mouseX, mouseY)) { hoveredSlot = slot; break; }
        }
    }

    public final void drawEmbeddedTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        ((AEBaseScreenAccessor) this).ae2lt$renderTooltips(graphics, mouseX, mouseY);
    }

    public final boolean embeddedTextFocused() {
        return getFocused() instanceof net.minecraft.client.gui.components.EditBox field && field.isFocused()
                || terminalUi != null && terminalUi.getFocusedElement() instanceof com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
    }

    public final int embeddedLeft() { return leftPos; }
    public final int embeddedTop() { return topPos; }
    static PageAnchor terminalHelpTopic(MEStorageMenu menu, String fragment) {
        String page = menu instanceof TianshuPatternEncodingTermMenu
                ? "pattern-encoding-terminal" : "crafting-terminal";
        return new PageAnchor(ResourceLocation.fromNamespaceAndPath(
                "ae2lt", "terminals/" + page + ".md"), fragment);
    }

    protected final TianshuTerminalToolbar terminalToolbar;
    protected com.lowdragmc.lowdraglib2.gui.ui.ModularUI terminalUi;

    private boolean awaitingMaintenanceEditor;
    private int requestedMaintenanceRevision;
    private int observedTianshuSelectionRevision = Integer.MIN_VALUE;
    private boolean observedMaintainableView;
    private long observedMaintenanceFilterRevision = Long.MIN_VALUE;
    private final Map<appeng.api.stacks.AEKey, Long> syntheticMaintenanceEntries = new HashMap<>();
    private long nextSyntheticMaintenanceSerial = -10_000_000L;
    private boolean syntheticMaintenanceDirty = true;
    private long syntheticMaintenanceRevision = Long.MIN_VALUE;

    protected TianshuMaintenanceTermScreen(M menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        // Only network inventory updates invalidate the synthetic-entry reconciliation.
        // Keep AE2's own Repo (and its scrollbar listener) as the screen's repository.
        menu.setClientRepo(new IClientRepo() {
            @Override
            public void handleUpdate(boolean fullUpdate, List<GridInventoryEntry> entries) {
                syntheticMaintenanceDirty = true;
                repo.handleUpdate(fullUpdate, entries);
            }

            @Override
            public Set<GridInventoryEntry> getAllEntries() {
                return repo.getAllEntries();
            }

            @Override
            public java.util.Collection<GridInventoryEntry> getByIngredient(
                    net.minecraft.world.item.crafting.Ingredient ingredient) {
                return repo.getByIngredient(ingredient);
            }
        });
        terminalToolbar = new TianshuTerminalToolbar(this);
        replaceViewModeButton();
        terminalToolbar.add(() -> LdlibToolbarButton.sideButton(
                () -> LdlibToolbarButton.glyph("inventory_maintenance"), () -> false,
                backwards -> switchToScreen(new TianshuGlobalReserveScreen<>(this)),
                () -> List.of(Component.translatable("ae2lt.tianshu.maintenance.overview_button")))
                .setId("maintenance-overview"));
    }

    @Override
    public void init() {
        releaseTerminalUi();
        super.init();
        var root = new com.lowdragmc.lowdraglib2.gui.ui.UIElement()
                .setAllowHitTest(false).setOverflowVisible(true);
        root.layout(layout -> layout.width(imageWidth).height(imageHeight));
        var bounds = new net.minecraft.client.renderer.Rect2i(0, 0, imageWidth, imageHeight);
        terminalToolbar.mount(root);
        buildTerminalControls(root, bounds);
        LdlibTerminalScrollbar.get(this).mount(root);
        terminalUi = LdlibScreens.embed(this, root, this::addWidget);
        terminalUi.setDrawTooltips(false);
    }

    protected void buildTerminalControls(com.lowdragmc.lowdraglib2.gui.ui.UIElement root,
            net.minecraft.client.renderer.Rect2i bounds) {}

    protected void releaseTerminalControls() {}

    private void releaseTerminalUi() {
        if (terminalUi != null) {
            releaseTerminalControls();
            terminalToolbar.release();
            LdlibTerminalScrollbar.get(this).removeSelf();
            if (!terminalUi.isRemoved()) terminalUi.onRemoved();
            terminalUi = null;
        }
    }

    @Override
    public void removed() {
        releaseTerminalUi();
        super.removed();
    }

    @Override
    public void drawBG(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, float ticks) {
        super.drawBG(graphics, x, y, mouseX, mouseY, ticks);
        if (terminalUi != null) terminalUi.getWidget().render(graphics, mouseX, mouseY, ticks);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        // Container slot dragging bypasses child widgets; bridge the single tree once.
        return terminalUi != null && terminalUi.getWidget().mouseDragged(x, y, button, dx, dy)
                || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        if (observedTianshuSelectionRevision != menu.getTianshuSelectionRevision()) {
            observedTianshuSelectionRevision = menu.getTianshuSelectionRevision();
            awaitingMaintenanceEditor = false;
            removeSyntheticMaintenanceEntries();
            menu.resetClientTianshuScopedState();
        }
        syncSyntheticMaintenanceEntries();
        refreshMaintenancePartitionIfNeeded();
        if (awaitingMaintenanceEditor
                && menu.getMaintenanceEditorRevision() != requestedMaintenanceRevision
                && menu.getMaintenanceEditorData() != null) {
            awaitingMaintenanceEditor = false;
            switchToScreen(new TianshuMaintenanceRuleScreen<>(this, menu.getMaintenanceEditorData()));
            return;
        }
    }

    protected final boolean handleMaintenanceClick(int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && hasShiftDown()
                && getSlotUnderMouse() instanceof RepoSlot repoSlot) {
            if (!menu.isMaintenanceAvailable()) {
                if (minecraft.player != null) minecraft.player.displayClientMessage(
                        Component.translatable("ae2lt.tianshu.maintenance.unavailable"), true);
                return true;
            }
            var entry = repoSlot.getEntry();
            if (entry != null && entry.getWhat() != null) {
                var summary = menu.getMaintenanceSummaryEntry(entry.getWhat());
                if ((summary == null || !summary.ruleConfigured()) && !entry.isCraftable()) {
                    if (minecraft.player != null) minecraft.player.displayClientMessage(
                            Component.translatable("ae2lt.tianshu.maintenance.unsupported"), true);
                    return true;
                }
                requestMaintenanceEditorFor(entry.getWhat());
                return true;
            }
        }

        if (getSlotUnderMouse() instanceof RepoSlot repoSlot
                && isSyntheticMaintenanceEntry(repoSlot.getEntry())) {
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        // AEBaseScreen translates right clicks on children into left clicks.
        if (terminalUi != null && button == org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            terminalUi.refreshHoveredElementAtScreen((float) x, (float) y);
            if (terminalUi.getWidget().mouseClicked(x, y, button)) return true;
        }
        return handleMaintenanceClick(button) || super.mouseClicked(x, y, button);
    }

    @Override
    public void renderSlot(GuiGraphics graphics, Slot slot) {
        super.renderSlot(graphics, slot);
        var repoEntry = slot instanceof RepoSlot repoSlot ? repoSlot.getEntry() : null;
        if (repoEntry == null) return;
        var summary = menu.getMaintenanceSummaryEntry(repoEntry.getWhat());
        if (summary == null || !summary.ruleConfigured()) return;
        var badge = switch (InventoryMaintenanceBadge.from(summary.status())) {
            case GREEN -> GuiSprite.COMMON_ACCENT_GREEN;
            case YELLOW -> GuiSprite.COMMON_ACCENT_AMBER;
            case RED -> GuiSprite.COMMON_ACCENT_RED;
            case GRAY -> GuiSprite.COMMON_ACCENT_GRAY;
        };
        badge.draw(graphics, slot.x + 12, slot.y, 4, 4);
    }

    private void replaceViewModeButton() {
        for (var button : terminalToolbar.buttons) {
            if (button instanceof SettingToggleButton<?> settingButton
                    && settingButton.getSetting() == Settings.VIEW_MODE) {
                terminalToolbar.replace(button, () -> LdlibToolbarButton.sideButton(
                        () -> LdlibAe2Icons.texture(viewModeIcon()), () -> false,
                        backwards -> cycleViewMode(backwards || hasShiftDown()), this::viewModeTooltip)
                        .setId("maintenance-view-mode"));
                return;
            }
        }
        throw new IllegalStateException("AE2 view-mode button is missing");
    }

    private void cycleViewMode(boolean reverse) {
        menu.setTerminalViewMode(menu.getTerminalViewMode().next(reverse));
        syncSyntheticMaintenanceEntries();
        refreshMaintenancePartitionIfNeeded();
        // Shift also freezes AE2's repository. Explicit filter changes must replace that
        // frozen view immediately, then keep normal inventory updates frozen as before.
        boolean paused = repo.isPaused();
        if (paused) repo.setPaused(false);
        else repo.updateView();
        repo.setPaused(paused);
    }

    @Override
    public ViewItems getSortDisplay() {
        return menu.getTerminalViewMode().viewItems();
    }

    @Override
    protected void renderGridInventoryEntryTooltip(
            GuiGraphics graphics, GridInventoryEntry entry, int x, int y) {
        var summary = entry != null ? menu.getMaintenanceSummaryEntry(entry.getWhat()) : null;
        if (summary == null || !summary.ruleConfigured()) {
            super.renderGridInventoryEntryTooltip(graphics, entry, x, y);
            return;
        }

        var lines = AEKeyRendering.getTooltip(entry.getWhat());
        if (Tooltips.shouldShowAmountTooltip(entry.getWhat(), summary.storedAmount())) {
            var precise = menu.getBigStock(entry.getWhat());
            lines.add(precise == null ? Tooltips.getAmountTooltip(
                    ButtonToolTips.StoredAmount, entry.getWhat(), summary.storedAmount()) :
                    ButtonToolTips.StoredAmount.text(com.moakiee.thunderbolt.ae2.crafting.ExactAmountFormatter.full(precise, entry.getWhat().getAmountPerUnit())));
        }
        lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.thresholds",
                summary.lowerThreshold(), summary.upperThreshold())
                .withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.batch",
                summary.amountPerJob()).withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("ae2lt.tianshu.maintenance.status."
                + summary.status().name().toLowerCase(java.util.Locale.ROOT))
                .withStyle(statusFormatting(summary.status())));
        if (summary.globalReserve() != 0L) {
            lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.reserve",
                    formatReserve(summary.globalReserve()),
                    Component.translatable(summary.globalMode()
                            == com.moakiee.ae2lt.logic.tianshu.maintenance.ReservedStockMatchMode.EXACT
                                    ? "ae2lt.tianshu.reserve.exact"
                                    : "ae2lt.tianshu.reserve.ignore_nbt"))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.edit")
                .withStyle(ChatFormatting.GRAY));

        if (entry.getWhat() instanceof AEItemKey itemKey) {
            var stack = itemKey.getReadOnlyStack();
            graphics.renderTooltip(font, lines, stack.getTooltipImage(), stack, x, y);
        } else {
            graphics.renderComponentTooltip(font, lines, x, y);
        }
    }

    public void requestMaintenanceEditorFor(appeng.api.stacks.AEKey key) {
        if (key == null) return;
        requestedMaintenanceRevision = menu.getMaintenanceEditorRevision();
        awaitingMaintenanceEditor = true;
        menu.requestMaintenanceEditor(key);
    }

    List<GridInventoryEntry> getNetworkEntriesForMaintenance() {
        return repo.getAllEntries().stream()
                .filter(entry -> entry.getWhat() != null && !isSyntheticMaintenanceEntry(entry))
                .toList();
    }

    private void syncSyntheticMaintenanceEntries() {
        if (!menu.isMaintainableView()) {
            removeSyntheticMaintenanceEntries();
            syntheticMaintenanceDirty = true;
            return;
        }

        long revision = menu.getMaintenanceSummaryRevision();
        if (!syntheticMaintenanceDirty && syntheticMaintenanceRevision == revision) return;
        syntheticMaintenanceDirty = false;
        syntheticMaintenanceRevision = revision;

        var repoEntries = List.copyOf(repo.getAllEntries());
        var presentEntries = new HashMap<Long, GridInventoryEntry>();
        var updates = new ArrayList<GridInventoryEntry>();
        var realKeys = new HashSet<appeng.api.stacks.AEKey>();
        var knownSyntheticSerials = new HashSet<>(syntheticMaintenanceEntries.values());
        for (var entry : repoEntries) {
            presentEntries.put(entry.getSerial(), entry);
            if (!knownSyntheticSerials.contains(entry.getSerial()) && entry.getWhat() != null) {
                realKeys.add(entry.getWhat());
            }
        }

        var summaries = menu.getMaintenanceSummary();
        for (var iterator = syntheticMaintenanceEntries.entrySet().iterator(); iterator.hasNext();) {
            var synthetic = iterator.next();
            var summary = summaries.get(synthetic.getKey());
            if (summary == null || !summary.ruleConfigured() || realKeys.contains(synthetic.getKey())) {
                if (presentEntries.containsKey(synthetic.getValue())) {
                    updates.add(new GridInventoryEntry(synthetic.getValue(), null, 0L, 0L, false));
                }
                iterator.remove();
            }
        }

        for (var summary : summaries.values()) {
            if (!summary.ruleConfigured() || realKeys.contains(summary.key())) continue;
            long serial = syntheticMaintenanceEntries.computeIfAbsent(
                    summary.key(), ignored -> nextSyntheticMaintenanceSerial--);
            var previous = presentEntries.get(serial);
            long requestable = summary.craftable() ? 0L : 1L;
            if (previous == null || previous.getStoredAmount() != summary.storedAmount()
                    || previous.getRequestableAmount() != requestable
                    || previous.isCraftable() != summary.craftable()) {
                // requestable=1 keeps an unavailable zero-stock entry meaningful to AE2's Repo.
                updates.add(new GridInventoryEntry(
                        serial, summary.key(), summary.storedAmount(),
                        requestable, summary.craftable()));
            }
        }
        if (!updates.isEmpty()) repo.handleUpdate(false, updates);
    }

    private void refreshMaintenancePartitionIfNeeded() {
        long summaryRevision = menu.getMaintenanceSummaryRevision();
        if (observedMaintainableView == menu.isMaintainableView()
                && (!menu.isMaintainableView()
                        || observedMaintenanceFilterRevision == summaryRevision)) {
            return;
        }
        observedMaintainableView = menu.isMaintainableView();
        observedMaintenanceFilterRevision = summaryRevision;
        repo.setPartitionList(createPartitionList(menu.getViewCells()));
    }

    @Nullable
    @Override
    protected IPartitionList createPartitionList(List<ItemStack> viewCells) {
        // Filters the visible view without deleting entries from the shared item repository.
        var viewCellFilter = super.createPartitionList(viewCells);
        if (!menu.isMaintainableView()) return viewCellFilter;

        Set<appeng.api.stacks.AEKey> maintainedKeys = menu.getMaintenanceSummary().values().stream()
                .filter(entry -> entry.ruleConfigured())
                .map(entry -> entry.key())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        return new IPartitionList() {
            @Override
            public boolean isListed(appeng.api.stacks.AEKey key) {
                return maintainedKeys.contains(key)
                        && (viewCellFilter == null || viewCellFilter.isListed(key));
            }

            @Override
            public boolean isEmpty() {
                return maintainedKeys.isEmpty();
            }

            @Override
            public Iterable<appeng.api.stacks.AEKey> getItems() {
                return maintainedKeys;
            }
        };
    }

    private void removeSyntheticMaintenanceEntries() {
        if (syntheticMaintenanceEntries.isEmpty()) return;
        var removals = syntheticMaintenanceEntries.values().stream()
                .map(serial -> new GridInventoryEntry(serial, null, 0L, 0L, false))
                .toList();
        syntheticMaintenanceEntries.clear();
        repo.handleUpdate(false, removals);
    }

    private boolean isSyntheticMaintenanceEntry(GridInventoryEntry entry) {
        return entry != null && syntheticMaintenanceEntries.containsValue(entry.getSerial());
    }

    private static String formatReserve(long amount) {
        return amount < 0L ? "∞" : Long.toString(amount);
    }

    private static ChatFormatting statusFormatting(
            com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceStatus status) {
        return switch (InventoryMaintenanceBadge.from(status)) {
            case GREEN -> ChatFormatting.GREEN;
            case YELLOW -> ChatFormatting.GOLD;
            case RED -> ChatFormatting.RED;
            case GRAY -> ChatFormatting.GRAY;
        };
    }

    private Icon viewModeIcon() {
        if (menu.isMaintainableView()) return Icon.VIEW_MODE_CRAFTING;
        return switch (getSortDisplay()) {
            case ALL -> Icon.VIEW_MODE_ALL;
            case STORED -> Icon.VIEW_MODE_STORED;
            case CRAFTABLE -> Icon.VIEW_MODE_CRAFTING;
        };
    }

    private List<Component> viewModeTooltip() {
        var value = menu.isMaintainableView()
                ? Component.translatable("ae2lt.tianshu.maintenance.view")
                : switch (getSortDisplay()) {
                    case ALL -> Component.translatable(ButtonToolTips.StoredCraftable.getTranslationKey());
                    case STORED -> Component.translatable(ButtonToolTips.StoredItems.getTranslationKey());
                    case CRAFTABLE -> Component.translatable(ButtonToolTips.Craftable.getTranslationKey());
                };
        return List.of(
                Component.translatable(ButtonToolTips.View.getTranslationKey()), value,
                Component.translatable("ae2lt.tianshu.maintenance.view.modes")
                        .withStyle(ChatFormatting.GRAY));
    }

    @Override
    protected void slotClicked(Slot slot, int slotIndex, int mouseButton, ClickType clickType) {
        if (slot instanceof RepoSlot repoSlot && isSyntheticMaintenanceEntry(repoSlot.getEntry())) {
            return;
        }
        super.slotClicked(slot, slotIndex, mouseButton, clickType);
    }
}
