package com.moakiee.ae2lt.client.machine;

import java.util.HashSet;
import java.util.List;
import java.util.ArrayList;
import appeng.client.gui.AEBaseScreen;
import appeng.util.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.IconButton;
import appeng.client.gui.widgets.ToggleButton;
import appeng.client.gui.widgets.ValidationIcon;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.multiblock.MultiblockIssueHighlighter;
import com.moakiee.ae2lt.client.multiblock.MultiblockPreviewScreen;
import com.moakiee.ae2lt.client.widgets.PageButton;
import com.moakiee.ae2lt.client.widgets.PageInput;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryControllerBlock;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryMenu;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryOperationBudget;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryProcessRegistry;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactorySnapshot;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryStructure;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** AE2 panels, native status icons and slots, with dedicated space for live factory state. */
public final class LargeFactoryScreen extends AEBaseScreen<LargeFactoryMenu> {
    private static final int ENTRY_PANEL_X = 7;
    private static final int ENTRY_PANEL_Y = 31;
    private static final int ENTRY_PANEL_W = 162;
    private static final int ENTRY_PANEL_H = 72;
    private static final int ENTRY_ROW_H = 12;

    private final PageButton pageButton;
    private final ToggleButton modeButton;
    private final ToggleButton powerButton;
    private final ToggleButton entriesButton;
    private LargeFactorySnapshot lastSnapshot;
    private boolean pendingScanHighlight;

    public LargeFactoryScreen(LargeFactoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, StyleManager.loadStyleDoc(menu.machineSlots() > 0
                ? "/screens/large_factory_pattern.json" : "/screens/large_factory.json"));
        var statusIcon = new ValidationIcon() {
            @Override protected Icon getIcon() { return menu.snapshot.formed() ? Icon.HELP : Icon.INVALID; }
            @Override public List<Component> getTooltipMessage() { return statusLines(); }
        };
        statusIcon.setHalfSize(false);
        widgets.add("factoryStatus", statusIcon);
        if (menu.machineSlots() == 0) {
            widgets.add("energyBar", new OverloadProcessingFactoryEnergyBar(
                    () -> menu.snapshot.storedEnergy(), () -> menu.snapshot.energyCapacity(), style.getImage("energyBar")));
        }
        pageButton = new PageButton(this::isHandlingRightClick,
                () -> send(LargeFactoryMenu.PAGE_PREVIOUS), () -> send(LargeFactoryMenu.PAGE_NEXT));
        if (menu.pages() > 1) addToLeftToolbar(pageButton);
        modeButton = new ToggleButton(Icon.VIEW_MODE_STORED, Icon.VIEW_MODE_CRAFTING, ignored -> send(LargeFactoryMenu.MODE));
        modeButton.setMessage(text("mode"));
        modeButton.setTooltipOn(List.of(text("passive"), text("passive_hint")));
        modeButton.setTooltipOff(List.of(text("active"), text("active_hint")));
        if (processingHatch()) addToLeftToolbar(modeButton);
        entriesButton = new ToggleButton(Icon.BACK, Icon.VIEW_MODE_ALL, ignored -> send(LargeFactoryMenu.ENTRIES_VIEW));
        entriesButton.setMessage(text("entries"));
        entriesButton.setTooltipOn(List.of(Component.translatable("gui.back")));
        entriesButton.setTooltipOff(List.of(text("entries")));
        if (processingHatch()) addToLeftToolbar(entriesButton);
        powerButton = new ToggleButton(Icon.POWER_UNIT_AE, Icon.POWER_UNIT_RF, ignored -> send(LargeFactoryMenu.POWER));
        powerButton.setTooltipOn(List.of(text("network_energy")));
        powerButton.setTooltipOff(List.of(text("external_only")));
        addToLeftToolbar(powerButton);
        if (processingHatch()) toolbar(Icon.ENTER, "recover", LargeFactoryMenu.RECOVER);
        if (menu.component == LargeFactoryComponent.CONTROLLER) {
            var build = new TextureToggleButton(TextureToggleButton.ButtonType.QUICK_BUILD,
                    ignored -> send(LargeFactoryMenu.BUILD));
            build.setTooltipOff(List.of(
                    Component.translatable("ae2lt.multiblock.gui.auto_build"),
                    Component.translatable("ae2lt.multiblock.gui.auto_build_hint").withStyle(ChatFormatting.GRAY)));
            addToLeftToolbar(build);

            var preview = new TextureToggleButton(TextureToggleButton.ButtonType.STRUCTURE_PREVIEW,
                    ignored -> send(LargeFactoryMenu.PREVIEW));
            preview.setTooltipOff(List.of(Component.translatable("ae2lt.multiblock.gui.preview")));
            addToLeftToolbar(preview);

            var scan = new TextureToggleButton(TextureToggleButton.ButtonType.STRUCTURE_SCAN,
                    ignored -> send(LargeFactoryMenu.SCAN));
            scan.setTooltipOff(List.of(
                    Component.translatable("ae2lt.multiblock.gui.scan"),
                    Component.translatable("ae2lt.multiblock.gui.scan_hint").withStyle(ChatFormatting.GRAY)));
            addToLeftToolbar(scan);
        }
    }
    private void toolbar(Icon icon, String label, int action) {
        var button = new IconButton(ignored -> send(action)) {
            @Override protected Icon getIcon() { return icon; }
            @Override public List<Component> getTooltipMessage() { return List.of(text(label)); }
        };
        button.setMessage(text(label));
        addToLeftToolbar(button);
    }
    boolean processingHatch() { return menu.component.isPatternHatch() || menu.component == LargeFactoryComponent.CRYSTAL_HATCH; }
    void send(int action) {
        if (minecraft == null || minecraft.gameMode == null) return;
        if (action == LargeFactoryMenu.PREVIEW && minecraft.level != null) {
            var state = minecraft.level.getBlockState(menu.position());
            if (!(state.getBlock() instanceof LargeFactoryControllerBlock)) return;
            var facing = state.getValue(LargeFactoryControllerBlock.FACING);
            var center = LargeFactoryStructure.worldPosition(menu.position(), LargeFactoryStructure.CORE, facing);
            boolean firmament = minecraft.level.getBlockState(center).is(ModBlocks.FIRMAMENT_CONVERSION_CORE.get());
            minecraft.gui.setScreen(new MultiblockPreviewScreen(this,
                    MultiblockStructureRecipes.largeFactory(firmament),
                    menu.position(), facing,
                    () -> send(LargeFactoryMenu.BUILD)));
            return;
        }
        if (action == LargeFactoryMenu.PAGE_NEXT) menu.setPage(menu.page() + 1);
        if (action == LargeFactoryMenu.PAGE_PREVIOUS) menu.setPage(menu.page() - 1);
        if (action == LargeFactoryMenu.ENTRIES_VIEW) menu.setEntriesView(!menu.entriesView());
        if (action == LargeFactoryMenu.SCAN) pendingScanHighlight = true;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }
    @Override protected void init() {
        super.init();
        // All four pages share the first page's coordinates; inactive slots cannot be clicked or shift-moved.
        for (int i = 36; i < menu.machineSlots(); i++) {
            menu.slots.get(i).x = menu.slots.get(i % 36).x;
            menu.slots.get(i).y = menu.slots.get(i % 36).y;
        }
    }
    @Override protected void updateBeforeRender() {
        super.updateBeforeRender();
        setTextContent("dialog_title", fit(title, imageWidth - 36));
        if (menu.machineSlots() > 0) {
            setTextContent("interface_config", menu.entriesView()
                    ? fit(text("entries"), 108)
                    : menu.component.isPatternHatch()
                            ? Component.translatable("gui.ae2.Patterns")
                            : text(menu.component == LargeFactoryComponent.CRYSTAL_HATCH ? "catalysts" : "process_cores"));
        }
        pageButton.setPage(menu.page(), menu.pages());
        pageButton.active = !menu.entriesView();
        modeButton.setState(menu.snapshot.passive());
        entriesButton.setState(menu.entriesView());
        powerButton.setState(menu.snapshot.networkEnergy());
        powerButton.active = menu.component == LargeFactoryComponent.CONTROLLER || menu.snapshot.formed();
        if (menu.snapshot != lastSnapshot) {
            lastSnapshot = menu.snapshot;
            handleScanHighlight(menu.snapshot);
        }
    }

    private void handleScanHighlight(LargeFactorySnapshot snapshot) {
        if (snapshot.formed()) {
            MultiblockIssueHighlighter.clear();
            pendingScanHighlight = false;
            return;
        }
        if (!pendingScanHighlight) {
            return;
        }
        pendingScanHighlight = false;
        if (minecraft == null || minecraft.level == null || snapshot.issues().isEmpty()) {
            MultiblockIssueHighlighter.clear();
            return;
        }
        var boxes = new ArrayList<MultiblockIssueHighlighter.IssueBox>();
        for (var issue : snapshot.issues()) {
            if (issue.problem().startsWith("missing_frames") || issue.problem().startsWith("missing_casings")) {
                continue;
            }
            var pos = issue.position().immutable();
            boolean missing = "wrong_block".equals(issue.problem())
                    && minecraft.level.isLoaded(pos)
                    && minecraft.level.getBlockState(pos).isAir();
            boxes.add(new MultiblockIssueHighlighter.IssueBox(pos, missing));
        }
        MultiblockIssueHighlighter.highlight(boxes);
    }
    @Override public void drawBG(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY, float partialTick) {
        super.drawBG(graphics, x, y, mouseX, mouseY, partialTick);
        if (menu.entriesView()) {
            drawInsetPanel(graphics, x + ENTRY_PANEL_X, y + ENTRY_PANEL_Y, ENTRY_PANEL_W, ENTRY_PANEL_H);
            drawEntryRowsBg(graphics, x, y, mouseX, mouseY);
        }
    }
    private void drawEntryRowsBg(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY) {
        var rows = menu.snapshot.rows();
        int relX = mouseX - x;
        int relY = mouseY - y;
        for (int i = 0; i < rows.size() && i < 6; i++) {
            var row = rows.get(i);
            int rowY = y + ENTRY_PANEL_Y + 1 + i * ENTRY_ROW_H;
            boolean hovered = relX >= ENTRY_PANEL_X + 1 && relX < ENTRY_PANEL_X + ENTRY_PANEL_W - 1
                    && relY >= ENTRY_PANEL_Y + 1 + i * ENTRY_ROW_H
                    && relY < ENTRY_PANEL_Y + 1 + (i + 1) * ENTRY_ROW_H;
            int bg = hovered ? 0x30FFFFFF : (i % 2 == 0 ? 0x10000000 : 0x00000000);
            if (!row.enabled()) bg = hovered ? 0x38552222 : 0x26000000;
            if (bg != 0) {
                graphics.fill(x + ENTRY_PANEL_X + 1, rowY, x + ENTRY_PANEL_X + ENTRY_PANEL_W - 1, rowY + ENTRY_ROW_H, bg);
            }
            int dotColor = row.enabled()
                    ? (row.status().equals("bound") ? 0xFF2E9E52 : 0xFFC48A1E)
                    : 0xFFC44545;
            graphics.fill(x + ENTRY_PANEL_X + 4, rowY + 3, x + ENTRY_PANEL_X + 8, rowY + 9, dotColor);
        }
    }
    @Override public void drawFG(GuiGraphicsExtractor graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        super.drawFG(graphics, offsetX, offsetY, mouseX, mouseY);
        int color = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        var s = menu.snapshot;
        if (menu.entriesView()) {
            int totalPages = entryTotalPages();
            String label = "< " + (s.entryPage() + 1) + "/" + totalPages + " >";
            graphics.text(font, label, 168 - font.width(label), 21, color, false);
            var rows = s.rows();
            for (int i = 0; i < rows.size() && i < 6; i++) {
                var row = rows.get(i);
                int rowY = ENTRY_PANEL_Y + 3 + i * ENTRY_ROW_H;
                int rowColor = row.enabled() ? color : style.getColor(PaletteColor.MUTED_TEXT_COLOR).toARGB();
                Component statusText = fit(text("status." + row.status()), 54);
                int statusW = font.width(statusText);
                Component nameText = fit(row.output().what().getDisplayName(), Math.max(36, 146 - statusW - 4));
                graphics.text(font, nameText, ENTRY_PANEL_X + 11, rowY, rowColor, false);
                graphics.text(font, statusText, ENTRY_PANEL_X + ENTRY_PANEL_W - 4 - statusW, rowY, rowColor, false);
            }
        } else if (menu.pages() > 1) {
            String page = (menu.page() + 1) + " / " + menu.pages();
            graphics.text(font, page, 168 - font.width(page), 21, color, false);
        }
        if (menu.machineSlots() > 0) {
            appeng.client.gui.style.Blitter.icon(Icon.S_MACHINE).dest(10, 108).blit(graphics);
            Component summary = menu.component == LargeFactoryComponent.PROCESS_CORE_HATCH
                    ? Component.literal(installedProcessCores() + " / " + LargeFactoryProcessRegistry.processCoreCount())
                    : fit(text("entry_summary_compact", s.entryCount(), s.pendingTypes()), 82);
            int summaryW = font.width(summary);
            int statusMaxW = Math.max(40, 165 - 24 - summaryW - 6);
            graphics.text(font, fit(text("status." + s.status()), statusMaxW), 24, 110, color, false);
            graphics.text(font, summary, 165 - summaryW, 110, color, false);
        } else {
            appeng.client.gui.style.Blitter.icon(Icon.S_MACHINE).dest(12, 24).blit(graphics);
            graphics.text(font, fit(text("status." + s.status()), 116), 28, 26, color, false);
            appeng.client.gui.style.Blitter.icon(Icon.S_PROCESSOR).dest(12, 40).blit(graphics);
            graphics.text(font, fit(text("core." + s.core()), 116), 28, 42, color, false);
            appeng.client.gui.style.Blitter.icon(Icon.SCHEDULING_DEFAULT).dest(10, 54).blit(graphics);
            String limit = s.operationsPerTick() == LargeFactoryOperationBudget.UNLIMITED
                    ? text("unlimited").getString() : compact(s.operationsPerTick());
            int limitW = font.width(limit);
            graphics.text(font, fit(text("operations"), Math.max(40, 144 - 28 - limitW - 6)), 28, 58, color, false);
            graphics.text(font, limit, 144 - limitW, 58, color, false);
            appeng.client.gui.style.Blitter.icon(Icon.POWER_UNIT_RF).dest(10, 70).blit(graphics);
            graphics.text(font, fit(Component.literal(compact(s.storedEnergy()) + " / " + compact(s.energyCapacity())), 116),
                    28, 74, color, false);
            appeng.client.gui.style.Blitter.icon(s.networkEnergy() ? Icon.POWER_UNIT_AE : Icon.POWER_UNIT_RF).dest(10, 86).blit(graphics);
            graphics.text(font, fit(text(s.networkEnergy() ? "network_energy" : "external_only"), 116), 28, 90, color, false);
            var hint = structureHint();
            if (hint != null) {
                appeng.client.gui.style.Blitter.icon(Icon.OVERLAY_ON).dest(10, 102).blit(graphics);
                graphics.text(font, fit(hint, 116), 28, 106, color, false);
            }
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (menu.entriesView()) {
            var hovered = entryRowAt(mouseX, mouseY);
            if (hovered != null) {
                graphics.setComponentTooltipForNextFrame(font, entryTooltip(hovered), mouseX, mouseY);
            }
        }
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent inputEvent, boolean nativeDoubleClick) {
        if (inputEvent.button() == 0 && menu.entriesView()) {
            int relX = (int) inputEvent.x() - leftPos;
            int relY = (int) inputEvent.y() - topPos;
            if (relY >= 19 && relY <= 30 && relX >= 118 && relX <= 170) {
                int mid = 144;
                send(relX < mid ? LargeFactoryMenu.ENTRIES_PREVIOUS : LargeFactoryMenu.ENTRIES_NEXT);
                return true;
            }
            var hovered = entryRowAt(inputEvent.x(), inputEvent.y());
            if (hovered != null) {
                send(LargeFactoryMenu.TOGGLE_ENTRY + hovered.index());
                return true;
            }
        }
        return super.mouseClicked(inputEvent, nativeDoubleClick);
    }
    private LargeFactorySnapshot.Row entryRowAt(double mouseX, double mouseY) {
        int relX = (int) mouseX - leftPos;
        int relY = (int) mouseY - topPos;
        if (relX < ENTRY_PANEL_X + 1 || relX >= ENTRY_PANEL_X + ENTRY_PANEL_W - 1
                || relY < ENTRY_PANEL_Y + 1 || relY >= ENTRY_PANEL_Y + ENTRY_PANEL_H) {
            return null;
        }
        int row = (relY - (ENTRY_PANEL_Y + 1)) / ENTRY_ROW_H;
        var rows = menu.snapshot.rows();
        return row >= 0 && row < rows.size() ? rows.get(row) : null;
    }
    private List<Component> entryTooltip(LargeFactorySnapshot.Row row) {
        var lines = new ArrayList<Component>();
        lines.add(row.output().what().getDisplayName().copy().append(" ×" + compact(row.output().amount())));
        lines.add(Component.translatable("ae2lt.gui.status.label", text("status." + row.status()))
                .withStyle(row.enabled() ? ChatFormatting.GRAY : ChatFormatting.RED));
        if (!row.recipe().isEmpty()) {
            lines.add(Component.literal(row.recipe()).withStyle(ChatFormatting.DARK_GRAY));
            lines.add(text("source_operations", row.operations()).copy().withStyle(ChatFormatting.GRAY));
            lines.add(text("source_cost", compact(row.energy()), row.high(), row.extreme()).copy().withStyle(ChatFormatting.AQUA));
            if (row.extreme() > 0) {
                lines.add(text("compensation").copy().withStyle(ChatFormatting.DARK_AQUA));
            }
        }
        lines.add(text(row.enabled() ? "click_disable" : "click_enable").copy().withStyle(ChatFormatting.YELLOW));
        return lines;
    }
    private int entryTotalPages() {
        return Math.max(1, (menu.snapshot.entryCount() + 5) / 6);
    }
    private int installedProcessCores() {
        var unlocked = new HashSet<net.minecraft.resources.Identifier>();
        for (int i = 0; i < menu.machineSlots() && i < menu.slots.size(); i++) {
            var processId = LargeFactoryProcessRegistry.matchProcess(menu.slots.get(i).getItem());
            if (processId != null) unlocked.add(processId);
        }
        return unlocked.size();
    }
    private Component fit(Component value, int width) {
        String text = value.getString();
        return font.width(text) <= width ? value : Component.literal(font.plainSubstrByWidth(text, width - font.width("…")) + "…");
    }
    private Component structureHint() {
        var s = menu.snapshot;
        if (s.formed()) {
            return "firmament_core".equals(s.core())
                    ? text("firmament_mode")
                    : text("process_cores_summary", s.unlockedProcesses(), LargeFactoryProcessRegistry.processCoreCount());
        }
        if (s.issues().isEmpty()) {
            return null;
        }
        var issue = s.issues().stream().filter(i -> i.problem().startsWith("missing_"))
                .findFirst().orElse(s.issues().getFirst());
        return text("issue." + issue.problem()).copy().append(" "
                + (issue.problem().startsWith("missing_") ? issue.expected() : issue.position().toShortString()));
    }
    private static void drawInsetPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0xFFF2F2F2);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF9A9FB4);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 2, 0xFF686C80);
    }
    private List<Component> statusLines() {
        var s = menu.snapshot;
        var lines = new ArrayList<Component>();
        lines.add(title);
        lines.add(LightningStatusLines.title());
        lines.add(Component.translatable("ae2lt.gui.status.label", text("status." + s.status())));
        if (processingHatch()) lines.add(text("entry_summary", s.entryCount(), s.pendingTypes()));
        lines.add(text("core." + s.core()));
        if (processingHatch()) lines.add(text(s.passive() ? "passive" : "active"));
        lines.add(text(s.networkEnergy() ? "network_energy" : "external_only"));
        lines.add(LightningStatusLines.energy(s.storedEnergy(), s.energyCapacity()));
        String operations = s.operationsPerTick() == LargeFactoryOperationBudget.UNLIMITED ? text("unlimited").getString()
                : compact(s.remainingOperations()) + " / " + compact(s.operationsPerTick());
        lines.add(text("operations").copy().append(": " + operations));
        for (var issue : s.issues()) {
            lines.add(text("issue." + issue.problem()).copy().append(" "
                    + (issue.problem().startsWith("missing_") ? issue.expected() : issue.position().toShortString())));
        }
        return lines;
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (menu.entriesView() && PageInput.handleScroll(scrollY,
                () -> send(LargeFactoryMenu.ENTRIES_PREVIOUS), () -> send(LargeFactoryMenu.ENTRIES_NEXT))) return true;
        if (!menu.entriesView() && menu.pages() > 1 && PageInput.handleScroll(scrollY,
                () -> send(LargeFactoryMenu.PAGE_PREVIOUS), () -> send(LargeFactoryMenu.PAGE_NEXT))) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
    static Component text(String key, Object... arguments) { return Component.translatable("ae2lt.large_factory." + key, arguments); }
    static String compact(long value) {
        if (value < 10_000) return Long.toString(value);
        if (value < 1_000_000) return String.format(java.util.Locale.ROOT, "%.1fk", value / 1_000d);
        if (value < 1_000_000_000) return String.format(java.util.Locale.ROOT, "%.1fM", value / 1_000_000d);
        return String.format(java.util.Locale.ROOT, "%.1fG", value / 1_000_000_000d);
    }
}
