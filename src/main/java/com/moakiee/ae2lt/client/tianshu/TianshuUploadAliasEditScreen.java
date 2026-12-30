package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AEBaseScreen;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.config.UploadAliasRecords;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class TianshuUploadAliasEditScreen<M extends MEStorageMenu> extends TianshuUploadTargetScreen<M> {
    private final TextField source, alias;
    private final Button save, cancel;
    private final Component heading;
    private final String original, initialSource, initialAlias;
    private final Consumer<String> onSaved;
    private Component status = Component.empty();

    TianshuUploadAliasEditScreen(AEBaseScreen<M> parent, UploadAliasRecords.Entry entry,
                                String sourceValue, String aliasValue, Consumer<String> onSaved) {
        super(parent, "/screens/tianshu_upload_alias_edit.json", true);
        heading = text(entry == null ? "add_title" : "edit_title");
        original = entry == null ? null : entry.source();
        initialSource = entry == null && sourceValue.isBlank()
                ? TianshuUploadSourceSelection.collect(patternMenu()).sourceKey() : sourceValue;
        initialAlias = aliasValue;
        this.onSaved = onSaved;
        source = sourceField;
        alias = aliasField;
        source.setText(initialSource);
        alias.setText(aliasValue);
        save = button("save", text("save"), this::save);
        cancel = button("cancel", text("cancel"), this::returnToParent);
        source.setTextResponder(v -> validate());
        alias.setTextResponder(v -> { refreshAliasQuery(); validate(); });
        LdlibScreens.tooltip(source, this::sourceHelp);
        LdlibScreens.tooltip(alias, this::aliasHelp);
        validate();
    }

    private TianshuPatternEncodingTermMenu patternMenu() { return (TianshuPatternEncodingTermMenu) menu; }

    /** Copies recipe identity into this draft without transferring ingredients or saving it. */
    public void setRecipeSource(Object recipe, String fallbackSourceKey) {
        source.setText(TianshuRecipeTransferContext.sourceKeyFor(recipe, fallbackSourceKey));
    }

    @Override
    protected void buildPage(UIElement root) {
        super.buildPage(root);
        int half = (imageWidth - 24) / 2;
        root.addChild(LdlibScreens.at(cancel, 8, imageHeight - 26, half, 20));
        root.addChild(LdlibScreens.at(save, 16 + half, imageHeight - 26, half, 20));
        var hint = new UIElement();
        LdlibScreens.tooltip(hint, () -> List.of(footerMessage(), text("editor_save_hint"), text("editor_hint")));
        root.addChild(LdlibScreens.at(hint, 8, imageHeight - 42, imageWidth - 16, 14));
    }

    @Override
    protected List<UIElement> focusOrder() {
        return save.isActive() ? List.of(source, alias, cancel, save) : List.of(source, alias, cancel);
    }

    private static Component text(String key, Object... args) {
        return TianshuUploadAliasScreen.text(key, args);
    }

    private String sourceError() {
        String value = UploadAliasRecords.normalize(source.getValue());
        if (value.isEmpty()) return "required";
        if (value.contains("=")) return "separator";
        if (value.length() > 256) return "too_long";
        return "";
    }

    private String aliasError() {
        String value = alias.getValue().strip();
        if (value.isEmpty()) return "required";
        if (value.length() > 256) return "too_long";
        if (value.length() + UploadAliasRecords.normalize(source.getValue()).length() + 1 > 512) return "serialized_long";
        return "";
    }

    private void validate() {
        save.setActive(UploadAliasRecords.valid(source.getValue(), alias.getValue()));
        status = Component.empty();
    }

    private List<Component> sourceHelp() {
        var lines = new java.util.ArrayList<Component>();
        lines.add(text("source"));
        if (!sourceError().isEmpty()) lines.add(text(sourceError()));
        lines.addAll(List.of(text("source_help"), text("editor_hint"), text("clear_field")));
        return lines;
    }

    private List<Component> aliasHelp() {
        var lines = new java.util.ArrayList<Component>();
        lines.add(text("alias"));
        if (!aliasError().isEmpty()) lines.add(text(aliasError()));
        lines.addAll(List.of(text("alias_help"), text("alias_match_help"), text("clear_field")));
        return lines;
    }

    private void save() {
        if (!save.isActive()) return;
        String key = UploadAliasRecords.normalize(source.getValue());
        String value = alias.getValue().strip();
        var existing = AE2LTClientConfig.uploadAliases().stream().filter(e -> e.source().equals(key)).findFirst();
        boolean collision = existing.isPresent() && !key.equals(original);
        if (collision && existing.get().alias().equals(value)) { status = text("exists"); return; }
        if (collision) {
            switchToScreen(new TianshuUploadAliasConfirmScreen<>(this,
                    text("replace_confirm", key, existing.get().alias(), value), "replace", () -> persist(key, value)));
        } else persist(key, value);
    }

    private void persist(String key, String value) {
        if (!AE2LTClientConfig.replaceUploadAlias(original, key, value)) { status = text("save_failed"); return; }
        returnToParent();
        onSaved.accept(key);
    }

    @Override
    public void onClose() {
        if (!source.getValue().equals(initialSource) || !alias.getValue().equals(initialAlias)) {
            switchToScreen(new TianshuUploadAliasConfirmScreen<>(this, text("discard_confirm"), "discard", this::returnToParent));
        } else returnToParent();
    }

    @Override
    protected void drawPage(GuiGraphics g, int mx, int my) {
        super.drawPage(g, mx, my);
        com.lowdragmc.lowdraglib2.gui.LDLibFonts.drawText(g, font, heading.getVisualOrderText(),
                7, 6, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        Component message = footerMessage();
        com.moakiee.ae2lt.client.ldlib.LdlibText.drawString(g, font,
                font.plainSubstrByWidth(message.getString(), imageWidth - 16),
                8, imageHeight - 39, save.isActive() ? style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB() : style.getColor(PaletteColor.ERROR).toARGB(), false);
    }

    private Component footerMessage() {
        if (!status.getString().isEmpty()) return status;
        if (!sourceError().isEmpty()) return text("field_error", text("source"), text(sourceError()));
        if (!aliasError().isEmpty()) return text("field_error", text("alias"), text(aliasError()));
        return text("select_provider_hint");
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_S && hasControlDown()) { save(); return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        return super.keyPressed(key, scan, modifiers);
    }
}
