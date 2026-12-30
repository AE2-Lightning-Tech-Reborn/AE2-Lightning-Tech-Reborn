package com.moakiee.ae2lt.client.tianshu;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.compat.JeiWirelessSupplyClient;
import appeng.client.gui.Icon;
import appeng.client.gui.me.common.TerminalSettingsScreen;
import appeng.menu.SlotSemantics;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.config.TianshuUploadTrigger;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Tianshu-specific settings linked from AE2's terminal settings screen. */
public final class TianshuTerminalSettingsScreen<M extends MEStorageMenu>
        extends LdlibAeSubScreen<M, TerminalSettingsScreen<M>> {
    private final boolean patternTerminal;
    private boolean uploadSaveFailed;

    public TianshuTerminalSettingsScreen(TerminalSettingsScreen<M> parent) {
        super(parent, parent.getMenu() instanceof TianshuPatternEncodingTermMenu
                ? "/screens/tianshu_terminal_settings.json" : "/screens/tianshu_crafting_settings.json");
        patternTerminal = parent.getMenu() instanceof TianshuPatternEncodingTermMenu;
        hideTerminalSlots();
    }

    private void hideTerminalSlots() {
        for (var semantic : List.of(SlotSemantics.CRAFTING_GRID, SlotSemantics.CRAFTING_RESULT,
                SlotSemantics.PROCESSING_INPUTS, SlotSemantics.PROCESSING_OUTPUTS,
                SlotSemantics.SMITHING_TABLE_TEMPLATE, SlotSemantics.SMITHING_TABLE_BASE,
                SlotSemantics.SMITHING_TABLE_ADDITION, SlotSemantics.SMITHING_TABLE_RESULT,
                SlotSemantics.STONECUTTING_INPUT, SlotSemantics.BLANK_PATTERN,
                SlotSemantics.ENCODED_PATTERN, SlotSemantics.PLAYER_INVENTORY,
                SlotSemantics.PLAYER_HOTBAR, Ae2ltSlotSemantics.TIANSHU_SMITHING,
                Ae2ltSlotSemantics.TIANSHU_ANVIL, Ae2ltSlotSemantics.TIANSHU_STONECUTTING,
                Ae2ltSlotSemantics.TIANSHU_CELL, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE,
                Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG, Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_MEMBER,
                Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_OUTPUT_MARK, Ae2ltSlotSemantics.TIANSHU_GLOBAL_RESERVE_MARK,
                Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_INPUTS, Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_OUTPUTS,
                Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_MOLDS)) {
            setSlotsHidden(semantic, true);
        }
    }

    @Override
    protected void init() {
        releaseMountedUi();
        super.init();
        var root = new UIElement().setAllowHitTest(false);
        var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
        LdlibScreens.at(root, style, bounds, "back", LdlibToolbarButton.sideTab(Icon.BACK, this::returnToParent,
                Component.translatable("gui.back")), 20, 20);
        if (patternTerminal) {
            button(root, bounds, "uploadAliases", () -> TianshuUploadAliasScreen.text("title"), () ->
                    switchToScreen(new TianshuUploadAliasManagementScreen<>(this, "", "")));
            var autoUpload = button(root, bounds, "autoUpload", this::autoUploadLabel, () ->
                    uploadSaveFailed = !AE2LTClientConfig.setUploadMatchMode(
                            AE2LTClientConfig.uploadMatchMode().next()));
            LdlibScreens.tooltip(autoUpload, () -> List.of(TianshuUploadAliasScreen.text(
                    uploadSaveFailed ? "save_failed" : "auto_mode_help")));
            var trigger = button(root, bounds, "uploadTrigger", this::triggerLabel, this::cycleTrigger);
            LdlibScreens.tooltip(trigger, () -> List.of(
                    Component.translatable("ae2lt.tianshu.settings.upload_trigger.hint")));
            var duplicate = button(root, bounds, "duplicateEncoding", this::duplicateEncodingLabel,
                    this::toggleDuplicateEncoding);
            LdlibScreens.tooltip(duplicate, () -> List.of(
                    Component.translatable("ae2lt.tianshu.settings.duplicate_encoding.hint")));
            label(root, "upload_trigger", 28);
            label(root, "auto_upload", 64);
            label(root, "duplicate_encoding", 132);
        }
        var wireless = button(root, bounds, "jeiWirelessSupply", this::wirelessSupplyLabel, () -> {
            AE2LTClientConfig.setJeiWirelessSupply(!AE2LTClientConfig.jeiWirelessSupply());
            if (net.neoforged.fml.ModList.get().isLoaded("jei")) JeiWirelessSupplyClient.clear();
        });
        LdlibScreens.tooltip(wireless, () -> List.of(
                Component.translatable("ae2lt.tianshu.settings.jei_supply.hint")));
        label(root, "jei_supply", patternTerminal ? 176 : 30);
        mountUi(root);
    }

    private Button button(UIElement root, Rect2i bounds, String id, Supplier<Component> label, Runnable action) {
        var button = new Button();
        LdlibForm.styleButton(button, label, action);
        return LdlibScreens.at(root, style, bounds, id, button, 0, 0);
    }

    private void label(UIElement root, String key, int y) {
        LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.settings." + key),
                style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), 10, y, imageWidth - 20);
    }

    private Component autoUploadLabel() {
        return TianshuUploadAliasScreen.text("auto_mode."
                + AE2LTClientConfig.uploadMatchMode().name().toLowerCase(java.util.Locale.ROOT));
    }

    private void cycleTrigger() {
        TianshuUploadTrigger next = AE2LTClientConfig.uploadTrigger().next();
        AE2LTClientConfig.setUploadTrigger(next);
    }

    private Component triggerLabel() {
        return Component.translatable("ae2lt.tianshu.settings.trigger."
                + AE2LTClientConfig.uploadTrigger().name().toLowerCase(java.util.Locale.ROOT));
    }

    private void toggleDuplicateEncoding() {
        AE2LTClientConfig.setInterceptDuplicatePatternEncoding(
                !AE2LTClientConfig.interceptDuplicatePatternEncoding());
    }

    private Component duplicateEncodingLabel() {
        return Component.translatable(AE2LTClientConfig.interceptDuplicatePatternEncoding()
                ? "ae2lt.tianshu.settings.duplicate_encoding.on"
                : "ae2lt.tianshu.settings.duplicate_encoding.off");
    }

    private Component wirelessSupplyLabel() {
        return Component.translatable(AE2LTClientConfig.jeiWirelessSupply()
                ? "ae2lt.tianshu.settings.jei_supply.on" : "ae2lt.tianshu.settings.jei_supply.off");
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            returnToParent();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
