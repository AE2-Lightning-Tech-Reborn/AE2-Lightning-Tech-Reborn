package com.moakiee.ae2lt.client.provider;

import java.util.List;
import java.util.function.BooleanSupplier;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.menu.SlotSemantics;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibMachineButtons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class OverloadedPatternProviderAdvancedScreen<M extends OverloadedPatternProviderMenu>
        extends LdlibAeSubScreen<M, OverloadedPatternProviderScreen<M>> {
    private static final int LABEL_X = 38;
    private UIElement wirelessStrategy;
    private UIElement wirelessSpeed;
    private UIElement filteredImport;
    private TextField machineParallelism;
    private Button applyParallelism;
    private int lastSyncedParallelism;
    private List<Label> wirelessLabels;
    private Label filterLabel;
    private Label wirelessHint;

    public OverloadedPatternProviderAdvancedScreen(OverloadedPatternProviderScreen<M> parent) {
        super(parent, "/screens/overloaded_pattern_provider_advanced.json");
        lastSyncedParallelism = menu.machineParallelism;
        style.getText().keySet().forEach(id -> setTextHidden(id, true));
    }

    @Override
    protected boolean shouldAddToolbar() {
        return false;
    }

    @Override
    protected void init() {
        releaseMountedUi();
        super.init();
        setSlotsHidden(SlotSemantics.TOOLBOX, true);
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
        for (var text : style.getText().values()) {
            var position = text.getPosition().resolve(bounds);
            LdlibScreens.addLabel(root, text.getText(), style.getColor(text.getColor()).toARGB(),
                    position.getX(), position.getY(), imageWidth - position.getX())
                    .textStyle(s -> s.textWrap(TextWrap.NONE));
        }
        LdlibScreens.at(root, style, bounds, "return", LdlibToolbarButton.sideTab(Icon.BACK, this::returnToParent,
                Component.translatable(menu.getTitleTranslationKey())), 20, 20);
        wirelessStrategy = LdlibScreens.at(root, style, bounds, "wirelessStrategy", wirelessToggle("single_target",
                "even_distribution", menu::isEvenDistributionMode, menu::clientToggleWirelessDispatchMode,
                "wireless_strategy.single", "wireless_strategy.even"), 16, 16);
        wirelessSpeed = LdlibScreens.at(root, style, bounds, "wirelessSpeed", wirelessToggle("speed_normal",
                "speed_fast", menu::isFastSpeedMode, menu::clientToggleWirelessSpeedMode,
                "wireless_speed.normal", "wireless_speed.fast"), 16, 16);
        filteredImport = LdlibScreens.at(root, style, bounds, "filteredImport", LdlibMachineButtons.toggle(
                LdlibToolbarButton.glyph("filtered_import_off"), LdlibToolbarButton.glyph("filtered_import_on"),
                menu::isFilteredImport, menu::clientToggleFilteredImport,
                tip("filtered_import.off"), tip("filtered_import.on")), 16, 16);

        var adaptation = new Button();
        LdlibForm.styleButton(adaptation, () -> Component.translatable(menu.isMachineAdaptationEnabled()
                ? "ae2lt.gui.machine_adaptation.on" : "ae2lt.gui.machine_adaptation.off"),
                menu::clientToggleMachineAdaptation);
        LdlibScreens.tooltip(adaptation, () -> tip("machine_adaptation.tooltip"));
        LdlibScreens.at(root, style, bounds, "machineAdaptation", adaptation, 20, 20);

        String draft = machineParallelism == null ? Integer.toString(lastSyncedParallelism) : machineParallelism.getValue();
        machineParallelism = new TextField() {
            @Override
            public boolean isEditable() {
                return wirelessTuningActive() && super.isEditable();
            }

            @Override
            protected void onKeyDown(UIEvent event) {
                if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    applyParallelism();
                    event.stopPropagation();
                } else {
                    super.onKeyDown(event);
                }
            }

            @Override
            public void insertText(String text) {
                int start = Math.min(getSelectionStart(), getSelectionEnd());
                int end = Math.max(getSelectionStart(), getSelectionEnd());
                String value = getRawText();
                if (isEditable() && isParallelismDraft(value.substring(0, start) + text + value.substring(end))) {
                    super.insertText(text);
                }
            }
        };
        machineParallelism.setTextValidator(OverloadedPatternProviderAdvancedScreen::isParallelismDraft);
        machineParallelism.setText(draft, false);
        LdlibForm.styleField(machineParallelism, style.getWidget("machineParallelism").getHeight(), this::wirelessTuningActive);
        LdlibScreens.tooltip(machineParallelism, () -> tip("provider_advanced.machine_parallelism_tooltip"));
        LdlibScreens.at(root, style, bounds, "machineParallelism", machineParallelism, 16, 16);
        applyParallelism = new Button();
        LdlibForm.styleButton(applyParallelism, () -> Component.translatable("gui.done"), this::applyParallelism);
        LdlibScreens.at(root, style, bounds, "applyParallelism", applyParallelism, 20, 20);

        wirelessLabels = List.of(addLabel(root, "distribution", LABEL_X, 33),
                addLabel(root, "probe", LABEL_X, 57), addLabel(root, "machine_parallelism", 14, 129),
                addLabel(root, "parallelism_hint", 14, 171));
        filterLabel = addLabel(root, "input_filter", LABEL_X, 81);
        wirelessHint = addLabel(root, "wireless_hint", 14, 185);
        mountUi(root);
    }

    private UIElement wirelessToggle(String off, String on, BooleanSupplier state,
            Runnable toggle, String offTip, String onTip) {
        var normal = List.of(LdlibToolbarButton.glyph(off), LdlibToolbarButton.glyph(on));
        var disabled = List.of(LdlibToolbarButton.dimmedGlyph(off), LdlibToolbarButton.dimmedGlyph(on));
        return LdlibToolbarButton.sideButton(
                () -> (wirelessTuningActive() ? normal : disabled).get(state.getAsBoolean() ? 1 : 0), () -> false,
                backwards -> toggle.run(), () -> tip(state.getAsBoolean() ? onTip : offTip));
    }

    private static List<Component> tip(String key) {
        return List.of(Component.translatable("ae2lt.gui." + key));
    }

    private Label addLabel(UIElement root, String key, int x, int y) {
        var label = LdlibScreens.addLabel(root, Component.translatable("ae2lt.gui.provider_advanced." + key),
                style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), x, y, imageWidth - x);
        label.textStyle(s -> s.textWrap(TextWrap.NONE));
        return label;
    }

    private static boolean isParallelismDraft(String text) {
        if (text.isEmpty()) return true;
        try {
            return text.length() <= 10 && text.chars().allMatch(c -> c >= '0' && c <= '9')
                    && Integer.parseInt(text) >= 0;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private int draftedParallelism() {
        String value = machineParallelism.getValue();
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }

    private boolean wirelessTuningActive() {
        return menu.isWirelessTuningVisible() && menu.isWirelessMode();
    }

    private void applyParallelism() {
        int value = draftedParallelism();
        if (wirelessTuningActive() && value > 0 && value != menu.machineParallelism) {
            menu.clientSetMachineParallelism(value);
        }
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        boolean visible = menu.isWirelessTuningVisible();
        boolean active = wirelessTuningActive();
        wirelessStrategy.setVisible(visible).setActive(active);
        wirelessSpeed.setVisible(visible).setActive(active);
        filteredImport.setVisible(menu.isFilteredImportVisible());
        if (lastSyncedParallelism != menu.machineParallelism) {
            if (!machineParallelism.isFocused() || draftedParallelism() == lastSyncedParallelism) {
                machineParallelism.setText(Integer.toString(menu.machineParallelism), false);
            }
            lastSyncedParallelism = menu.machineParallelism;
        }
        machineParallelism.textFieldStyle(s -> s.textColor(active ? 0xFFFFFFFF : 0xFF707070));
        machineParallelism.setVisible(visible);
        int draft = draftedParallelism();
        applyParallelism.setVisible(visible).setActive(active && draft > 0 && draft != menu.machineParallelism);
        for (var label : wirelessLabels) label.setVisible(visible);
        filterLabel.setVisible(menu.isFilteredImportVisible());
        wirelessHint.setVisible(visible && !active);
    }

    @Override
    public void onClose() {
        returnToParent();
    }
}
