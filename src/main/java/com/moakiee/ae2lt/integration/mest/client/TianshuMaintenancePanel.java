package com.moakiee.ae2lt.integration.mest.client;

import appeng.client.api.AEKeyRendering;
import appeng.api.stacks.AmountFormat;
import appeng.client.gui.style.PaletteColor;
import com.lhy.mest.api.client.MestModuleContext;
import com.lhy.mest.client.dock.ModulePanel;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.tianshu.TianshuGlobalReserveScreen;
import com.moakiee.ae2lt.menu.extension.TianshuMenuContainer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Live maintenance summary with access to the same validated rule and reserve editors. */
public final class TianshuMaintenancePanel extends ModulePanel {
    private final MestModuleContext context;
    private int firstRow;
    public TianshuMaintenancePanel(MestModuleContext context) { this.context = context; context.slots().forEach(this::registerSlot); }
    @Override public com.lhy.mest.client.dock.model.ModuleDefaults defaults() {
        return new com.lhy.mest.client.dock.model.ModuleDefaults(false, false, false, true);
    }
    @Override public String id() { return context.moduleId(); }
    @Override public Component title() { return Component.translatable("gui.ae2lt.mest.maintenance"); }
    @Override public int minWidth() { return 200; }
    @Override public int defaultWidth() { return 200; }
    @Override public int minHeight() { return 124; }
    @Override public int defaultHeight() { return 124; }
    @Override public void layoutSlots() { ownedSlots().forEach(ModulePanel::hideSlot); }
    private com.moakiee.ae2lt.menu.TianshuCraftingTermMenu menu() { return ((TianshuMenuContainer) context.menu()).tianshuCraftingMenu(); }
    @Override public void renderBackgroundContent(GuiGraphicsExtractor g, Font font, int mx, int my, float tick) {
        var source = MestTianshuClient.crafting(context.screen());
        if (source != null) source.source.prepareEmbeddedPanel();
        int x = contentLeft(), y = contentTop();
        int textColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
        g.text(font, Component.translatable("gui.ae2lt.mest.maintenance.open"), x, y + 2, textColor, false);
        var entries = menu().getMaintenanceSummary().values().stream().toList();
        if (entries.isEmpty()) {
            g.textWithWordWrap(font, Component.translatable("gui.ae2lt.mest.maintenance.hint"), x, y + 22, contentWidth(), textColor, false);
            return;
        }
        firstRow = Math.min(firstRow, Math.max(0, entries.size() - 4));
        for (int i = 0; i < 4 && firstRow + i < entries.size(); i++) {
            var entry = entries.get(firstRow + i);
            int rowY = y + 20 + i * 18;
            AEKeyRendering.drawInGui(net.minecraft.client.Minecraft.getInstance(), g, x, rowY, entry.key());
            g.text(font, font.plainSubstrByWidth(entry.key().getDisplayName().getString(), contentWidth() - 72), x + 20, rowY + 4, textColor, false);
            g.text(font, entry.key().formatAmount(entry.storedAmount(), AmountFormat.SLOT), x + contentWidth() - 46, rowY + 4, textColor, false);
        }
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent inputEvent, boolean nativeDoubleClick) {
        if (inputEvent.button() != 0 || inputEvent.y() < contentTop() || !contains(inputEvent.x(), inputEvent.y())) return false;
        var panel = MestTianshuClient.crafting(context.screen());
        if (panel == null) return false;
        if (inputEvent.y() < contentTop() + 18) {
            panel.source.switchToScreen(new TianshuGlobalReserveScreen<>(panel.source));
        } else {
            var entries = menu().getMaintenanceSummary().values().stream().toList();
            int index = firstRow + (int) (inputEvent.y() - contentTop() - 20) / 18;
            if (index >= 0 && index < entries.size()) panel.source.requestMaintenanceEditorFor(entries.get(index).key());
        }
        return true;
    }
    @Override public boolean mouseScrolled(double mx, double my, double amount) {
        firstRow = Math.max(0, firstRow - (int) Math.signum(amount)); return true;
    }
}
