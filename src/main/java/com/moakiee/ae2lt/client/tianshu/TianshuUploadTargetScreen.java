package com.moakiee.ae2lt.client.tianshu;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import appeng.api.config.Settings;
import appeng.core.localization.ButtonToolTips;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.menu.me.common.MEStorageMenu;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetData;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/** AE2-native provider picker, also used for selecting an alias without uploading a pattern. */
public class TianshuUploadTargetScreen<M extends MEStorageMenu>
        extends TianshuUploadPage<M> {
    private static final String STYLE = "/screens/tianshu_upload_targets.json";
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/tianshu_upload_targets.png");
    private static final LdlibStyleSprite ATLAS = new LdlibStyleSprite(TEXTURE, 256, 256);
    private static final int GUI_WIDTH = 190;
    private static final int GUI_HEADER_HEIGHT = 33;
    private static final int GUI_FOOTER_HEIGHT = 18;
    private static final int GUI_VERTICAL_PADDING = 54;
    private static final int ROW_HEIGHT = 17;
    private static final int ROW_LEFT = 7;
    private static final int ROW_RIGHT = 169;
    private static final int ROW_TEXTURE_X = 9;
    private static final int ROW_TEXTURE_WIDTH = 158;
    private static final int ROW_NORMAL_TEXTURE_Y = 222;
    private static final int ROW_SELECTED_TEXTURE_Y = 239;
    private static final int ROW_LABEL_WIDTH = 136;
    private static final int BACKGROUND_TOP_HEIGHT = 35;
    private static final int BACKGROUND_STRETCH_TEXTURE_Y = 35;
    private static final int BACKGROUND_BOTTOM_BORDER_TEXTURE_Y = 202;
    private static final int BACKGROUND_FOOTER_TEXTURE_Y = 203;

    protected final TextField sourceField;
    protected final TextField aliasField;
    private final TianshuPatternEncodingTermMenu uploadMenu;
    private final boolean aliasEditor;
    private final LdlibIntegerRows scrollbar;
    private List<Component> aliasTooltip = List.of();
    private final List<String> defaultAliases = new ArrayList<>();
    private List<String> machineIds = List.of();
    private final List<IndexedTarget> filtered = new ArrayList<>();

    private int visibleRows;
    private int defaultAliasIndex = -1;
    private int focusedIndex = -1;
    private int requestedRevision;
    private boolean queryRefresh = true;
    private boolean awaitingTargets = true;
    private boolean awaitingUpload;
    private boolean uploadFailed;
    private boolean updatingAliasField;
    private boolean configuredAliasInserted;
    private boolean initialAliasSelectionPending;
    private String aliasBeforeManagement;
    private String configuredAlias = "";
    private String initialAlias = "";
    private Component uploadTargetName = Component.empty();

    public TianshuUploadTargetScreen(AEBaseScreen<M> parent) {
        this(parent, false);
    }

    public TianshuUploadTargetScreen(
            AEBaseScreen<M> parent, boolean directUploadRequested) {
        this(parent, STYLE, false);
    }

    protected TianshuUploadTargetScreen(AEBaseScreen<M> parent, String style, boolean aliasEditor) {
        super(parent, style);
        this.aliasEditor = aliasEditor;
        uploadMenu = (TianshuPatternEncodingTermMenu) menu;
        imageWidth = GUI_WIDTH;

        scrollbar = new LdlibIntegerRows(16);
        int maxLength = aliasEditor ? 1024 : 256;
        sourceField = field(this.style.getWidget("field_search").getHeight(), maxLength,
                aliasEditor ? TianshuUploadAliasScreen.text("source") : Component.translatable("ae2lt.tianshu.upload.keyword"));
        aliasField = field(this.style.getWidget("field_alias").getHeight(), maxLength,
                aliasEditor ? TianshuUploadAliasScreen.text("alias") : Component.translatable("ae2lt.tianshu.upload.alias"));
        clearOnRightClick(sourceField);
        clearOnRightClick(aliasField);

        var selection = TianshuUploadSourceSelection.collect(uploadMenu);
        String sourceKey = selection.sourceKey();
        defaultAliases.addAll(selection.defaultAliases());
        machineIds = selection.machineIds();
        sourceField.setText(aliasEditor ? "" : sourceKey);
        String storedAlias = selection.savedAlias();
        if (!aliasEditor && storedAlias != null && !storedAlias.isBlank()) {
            setConfiguredAlias(storedAlias);
            defaultAliasIndex = indexOfDefaultAlias(storedAlias);
            aliasField.setText(storedAlias);
        } else if (!aliasEditor && !selection.initialQuery().isBlank()) {
            defaultAliasIndex = 0;
            aliasField.setText(selection.initialQuery());
        }
        initialAlias = aliasField.getValue();
        initialAliasSelectionPending = !aliasEditor && storedAlias.isBlank()
                && !initialAlias.isBlank()
                && !defaultAliases.isEmpty();
        aliasField.setTextResponder(value -> {
            if (!updatingAliasField) {
                defaultAliasIndex = indexOfDefaultAlias(value);
                initialAliasSelectionPending = false;
            }
            queryRefresh = true;
        });
        rebuildDefaultAliasTooltip();
        if (!aliasEditor) LdlibScreens.tooltip(aliasField, () -> aliasTooltip);
        aliasField.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (event.deltaY != 0 && defaultAliases.size() > 1) {
                cycleAlias(event.deltaY);
                event.stopPropagation();
            }
        });

        if (aliasEditor) {
            uploadMenu.cancelPendingClientUpload();
            defaultAliases.clear();
        }

        requestedRevision = uploadMenu.getUploadTargetsRevision();
        uploadMenu.requestUploadTargets();
    }

    private void setConfiguredAlias(String alias) {
        clearConfiguredAliasCandidate();
        configuredAlias = alias == null ? "" : alias;
        if (configuredAlias.isBlank() || indexOfDefaultAlias(configuredAlias) >= 0) return;
        defaultAliases.add(Math.min(1, defaultAliases.size()), configuredAlias);
        configuredAliasInserted = true;
    }

    private void clearConfiguredAliasCandidate() {
        if (configuredAliasInserted) {
            int index = indexOfDefaultAlias(configuredAlias);
            if (index >= 0) defaultAliases.remove(index);
        }
        configuredAlias = "";
        configuredAliasInserted = false;
    }

    private int indexOfDefaultAlias(String alias) {
        if (alias == null) return -1;
        for (int i = 0; i < defaultAliases.size(); i++) {
            if (defaultAliases.get(i).equalsIgnoreCase(alias)) return i;
        }
        return -1;
    }

    private void rebuildDefaultAliasTooltip() {
        if (aliasEditor) return; // The editor owns validation and help for its draft fields.
        if (defaultAliases.size() <= 1) {
            aliasTooltip = List.of();
            return;
        }
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable("ae2lt.tianshu.upload.alias.defaults")
                .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        for (int i = 0; i < defaultAliases.size(); i++) {
            lines.add(Component.literal(i == defaultAliasIndex ? "\u2192 " : "  ")
                    .withStyle(i == defaultAliasIndex
                            ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .append(defaultAliases.get(i)));
        }
        aliasTooltip = lines;
    }

    @Override
    protected void sizePage() {
        int availableRows = Math.max(1,
                (height - GUI_HEADER_HEIGHT - footerHeight() - GUI_VERTICAL_PADDING) / ROW_HEIGHT);
        visibleRows = aliasEditor
                ? Math.min(availableRows, Math.max(6, config.getTerminalStyle().getRows(availableRows)))
                : Math.max(6, config.getTerminalStyle().getRows(availableRows));
        imageHeight = GUI_HEADER_HEIGHT + footerHeight() + visibleRows * ROW_HEIGHT;
        queryRefresh = true;
    }

    private int footerHeight() { return aliasEditor ? 44 : GUI_FOOTER_HEIGHT; }

    protected final void refreshAliasQuery() { queryRefresh = true; }

    private static void clearOnRightClick(TextField field) {
        field.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                field.setText("");
                event.stopPropagation();
            }
        });
    }

    @Override
    protected void buildPage(UIElement root) {
        var toolbar = leftToolbar();
        toolbar.add(LdlibToolbarButton.sideButton(() -> LdlibAe2Icons.texture(switch (config.getTerminalStyle()) {
            case SMALL -> Icon.TERMINAL_STYLE_SMALL;
            case MEDIUM -> Icon.TERMINAL_STYLE_MEDIUM;
            case TALL -> Icon.TERMINAL_STYLE_TALL;
            case FULL -> Icon.TERMINAL_STYLE_FULL;
        }), () -> false, this::cycleTerminalSize, this::terminalSizeTooltip), () -> true);
        if (!aliasEditor) {
            toolbar.add(LdlibToolbarButton.sideButton(() -> LdlibAe2Icons.texture(Icon.ENTER), () -> false,
                    backwards -> addMapping(), () -> List.of(Component.translatable("ae2lt.tianshu.upload.alias.add")))
                    .setId("addMapping"), () -> true);
            toolbar.add(LdlibToolbarButton.sideButton(() -> LdlibAe2Icons.texture(Icon.COG), () -> false,
                    backwards -> openAliasManagement(), () -> List.of(TianshuUploadAliasScreen.text("title")))
                    .setId("aliasManagement"), () -> true);
            setTextContent("dialog_title", Component.empty());
        }
        toolbar.installInto(root);
        toolbar.update();
        place(root, LdlibToolbarButton.sideTab(Icon.BACK, this::onClose, Component.translatable("gui.back")),
                "button_back");
        place(root, sourceField, "field_search");
        place(root, aliasField, "field_alias");
        root.addEventListener(UIEvents.MOUSE_DOWN, event -> focusedIndex = -1);
        for (int row = 0; row < visibleRows; row++) {
            int rowOffset = row;
            var element = new UIElement();
            element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                int index = scrollbar.getCurrentScroll() + rowOffset;
                if (index >= filtered.size() || awaitingUpload) return;
                if (event.button == 0 || event.button == 1 && event.isShiftDown()) {
                    focusedIndex = index;
                    if (event.button == 1) bindAliasFromTarget(filtered.get(index));
                    playDownSound(Minecraft.getInstance().getSoundManager());
                    event.stopPropagation();
                }
            });
            element.addEventListener(UIEvents.MOUSE_UP, event -> {
                int index = scrollbar.getCurrentScroll() + rowOffset;
                if (event.button == 0 && index == focusedIndex && index < filtered.size() && !awaitingUpload
                        && element.isMouseOver(event.x, event.y)) {
                    select(filtered.get(index));
                }
            });
            LdlibScreens.tooltip(element, () -> targetTooltip(scrollbar.getCurrentScroll() + rowOffset));
            root.addChild(LdlibScreens.at(element, ROW_LEFT, GUI_HEADER_HEIGHT + row * ROW_HEIGHT,
                    ROW_RIGHT - ROW_LEFT, ROW_HEIGHT));
        }
        var scroll = style.getWidget("scrollbar").resolve(new Rect2i(0, 0, imageWidth, imageHeight));
        addScrollBar(root, scrollbar, scroll.getX(), scroll.getY(), visibleRows * ROW_HEIGHT - 1);
    }

    @Override
    protected List<? extends UIElement> focusOrder() {
        return List.of(sourceField, aliasField);
    }

    private void cycleTerminalSize(boolean backwards) {
        var sizes = List.copyOf(Settings.TERMINAL_STYLE.getValues());
        int current = sizes.indexOf(config.getTerminalStyle());
        config.setTerminalStyle(sizes.get(Math.floorMod(current + (backwards ? -1 : 1), sizes.size())));
        init(minecraft, width, height);
    }

    private List<Component> terminalSizeTooltip() {
        var value = switch (config.getTerminalStyle()) {
            case SMALL -> ButtonToolTips.TerminalStyle_Small;
            case MEDIUM -> ButtonToolTips.TerminalStyle_Medium;
            case TALL -> ButtonToolTips.TerminalStyle_Tall;
            case FULL -> ButtonToolTips.TerminalStyle_Full;
        };
        return List.of(Component.translatable(ButtonToolTips.TerminalStyle.getTranslationKey()),
                Component.translatable(value.getTranslationKey()));
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (uploadMenu.getUploadTargetsRevision() != requestedRevision) {
            requestedRevision = uploadMenu.getUploadTargetsRevision();
            awaitingTargets = false;
            queryRefresh = true;
        }
        if (awaitingUpload && uploadMenu.uploadState == 1) {
            awaitingUpload = false;
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        Component.translatable(
                                "ae2lt.tianshu.upload.success_target", uploadTargetName),
                        false);
            }
            returnToParent();
            return;
        }
        if (awaitingUpload && uploadMenu.uploadState == 3) {
            awaitingUpload = false;
            showUploadFailure();
            requestedRevision = uploadMenu.getUploadTargetsRevision();
            queryRefresh = true;
        }
        if (queryRefresh) {
            selectInitialPopulatedAlias();
            queryRefresh = false;
            rebuildDefaultAliasTooltip();
            rebuildFilteredTargets();
        }
    }

    private void selectInitialPopulatedAlias() {
        if (!initialAliasSelectionPending || awaitingTargets) return;
        initialAliasSelectionPending = false;
        String selectedAlias = machineIds.isEmpty()
                ? TianshuUploadTargetMatcher.findClosestUniqueAlias(uploadMenu.getUploadTargets(), initialAlias, defaultAliases)
                : TianshuUploadTargetMatcher.initialMachineAlias(uploadMenu.getUploadTargets(), machineIds);
        if (selectedAlias.equals(aliasField.getValue())) return;
        defaultAliasIndex = indexOfDefaultAlias(selectedAlias);
        updatingAliasField = true;
        aliasField.setText(selectedAlias);
        updatingAliasField = false;
    }

    private void rebuildFilteredTargets() {
        String query = aliasField.getValue().strip().toLowerCase(Locale.ROOT);
        filtered.clear();
        var targets = uploadMenu.getUploadTargets();
        for (int i = 0; i < targets.size(); i++) {
            var target = targets.get(i);
            if (query.isEmpty() || matches(target, query)) filtered.add(new IndexedTarget(i, target));
        }
        focusedIndex = -1;
        scrollbar.setRange(0, Math.max(0, filtered.size() - visibleRows), 2);
    }

    private static boolean matches(TianshuUploadTargetData target, String query) {
        return TianshuUploadTargetMatcher.matches(target, query);
    }

    @Override
    protected void drawPage(GuiGraphics graphics, int mouseX, int mouseY) {
        drawPanel(graphics);
        if (!aliasEditor) {
            com.lowdragmc.lowdraglib2.gui.LDLibFonts.drawText(graphics, font,
                    Component.translatable("ae2lt.tianshu.upload.title").getVisualOrderText(), 7, 6,
                    style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        }
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        int start = scrollbar.getCurrentScroll();
        for (int row = 0; row < visibleRows; row++) {
            int index = start + row;
            if (index >= filtered.size()) break;
            var target = filtered.get(index).target();
            int y = GUI_HEADER_HEIGHT + row * ROW_HEIGHT;
            if (target.group().icon() != null) {
                graphics.renderItem(target.group().icon().getReadOnlyStack(), ROW_LEFT + 2, y);
            }
            String suffix = aliasEditor ? "" : " [\u2248" + target.availableSlots() + "]";
            var label = target.group().name().copy().append(suffix);
            com.lowdragmc.lowdraglib2.gui.LDLibFonts.drawText(graphics, font, Language.getInstance().getVisualOrder(
                            font.substrByWidth(label, ROW_LABEL_WIDTH)), ROW_LEFT + 22,
                    y + 4, aliasEditor || target.availableSlots() > 0 ? textColor : style.getColor(PaletteColor.ERROR).toARGB(), false);
        }

        Component status = null;
        int statusColor = textColor;
        if (awaitingUpload) {
            status = Component.translatable("ae2lt.tianshu.upload.pending");
            statusColor = AE2GuiPalette.accent(style, 0xFFAA7700);
        } else if (uploadFailed) {
            status = Component.translatable("ae2lt.tianshu.upload.failed");
            statusColor = style.getColor(PaletteColor.ERROR).toARGB();
        } else if (awaitingTargets) {
            status = Component.translatable("ae2lt.tianshu.upload.loading");
        } else if (filtered.isEmpty()) {
            status = aliasEditor
                    ? TianshuUploadAliasScreen.text(aliasField.getValue().isBlank()
                            ? "no_providers" : "no_matching_providers")
                    : Component.translatable("ae2lt.tianshu.upload.empty");
        }
        if (status != null) {
            String text = font.plainSubstrByWidth(status.getString(), 158);
            com.moakiee.ae2lt.client.ldlib.LdlibText.drawString(graphics, font, text, (GUI_WIDTH - font.width(text)) / 2,
                    GUI_HEADER_HEIGHT + visibleRows * ROW_HEIGHT - 14, statusColor, false);
        }
    }

    private void drawPanel(GuiGraphics graphics) {
        int rowAreaHeight = visibleRows * ROW_HEIGHT;
        ATLAS.draw(graphics, 0, 0,
                0, 0, GUI_WIDTH, BACKGROUND_TOP_HEIGHT);

        int stretchHeight = Math.max(0, rowAreaHeight - 3);
        if (stretchHeight > 0) {
            ATLAS.draw(graphics, 0, BACKGROUND_TOP_HEIGHT,
                    GUI_WIDTH, stretchHeight,
                    0, BACKGROUND_STRETCH_TEXTURE_Y, GUI_WIDTH, 1);
        }

        int bottomBorderY = BACKGROUND_TOP_HEIGHT + stretchHeight;
        ATLAS.draw(graphics, 0, bottomBorderY,
                0, BACKGROUND_BOTTOM_BORDER_TEXTURE_Y, GUI_WIDTH, 1);
        if (footerHeight() > GUI_FOOTER_HEIGHT) {
            ATLAS.draw(graphics, 0, bottomBorderY + 1,
                    GUI_WIDTH, footerHeight() - GUI_FOOTER_HEIGHT,
                    0, BACKGROUND_FOOTER_TEXTURE_Y, GUI_WIDTH, 1);
        }
        ATLAS.draw(graphics, 0, bottomBorderY + 1 + footerHeight() - GUI_FOOTER_HEIGHT,
                0, BACKGROUND_FOOTER_TEXTURE_Y, GUI_WIDTH, GUI_FOOTER_HEIGHT);

        int start = scrollbar.getCurrentScroll();
        for (int row = 0; row < visibleRows; row++) {
            int index = start + row;
            int top = GUI_HEADER_HEIGHT + row * ROW_HEIGHT;
            ATLAS.draw(graphics, ROW_TEXTURE_X, top,
                    ROW_TEXTURE_X,
                    index == focusedIndex ? ROW_SELECTED_TEXTURE_Y : ROW_NORMAL_TEXTURE_Y,
                    ROW_TEXTURE_WIDTH, ROW_HEIGHT);
        }
    }

    private List<Component> targetTooltip(int index) {
        if (index >= filtered.size()) return List.of();
        var target = filtered.get(index).target();
        var lines = new ArrayList<Component>();
        lines.add(target.group().name());
        lines.addAll(target.group().tooltip());
        lines.add(Component.translatable("ae2lt.tianshu.upload.providers", target.providerCount())
                .withStyle(ChatFormatting.GRAY));
        if (aliasEditor) {
            lines.add(TianshuUploadAliasScreen.text("provider_alias", aliasFromTarget(target)).copy()
                    .withStyle(ChatFormatting.AQUA));
        } else {
            lines.add(Component.translatable("ae2lt.tianshu.upload.slots", target.availableSlots())
                    .withStyle(target.availableSlots() > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        lines.add(Component.translatable(aliasEditor
                ? "ae2lt.tianshu.aliases.select_provider" : "ae2lt.tianshu.upload.alias.quick_bind")
                .withStyle(ChatFormatting.DARK_GRAY));
        if (aliasEditor) lines.add(TianshuUploadAliasScreen.text("editor_save_hint").copy()
                .withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private void cycleAlias(double deltaY) {
        initialAliasSelectionPending = false;
        if (defaultAliasIndex < 0) {
            defaultAliasIndex = deltaY > 0 ? defaultAliases.size() - 1 : 0;
        } else {
            defaultAliasIndex = Math.floorMod(
                    defaultAliasIndex + (deltaY > 0 ? -1 : 1), defaultAliases.size());
        }
        updatingAliasField = true;
        aliasField.setText(defaultAliases.get(defaultAliasIndex));
        updatingAliasField = false;
        queryRefresh = true;
        if (minecraft.player != null) minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.1F, 1.0F);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && focusedIndex >= 0 && focusedIndex < filtered.size() && !awaitingUpload) {
            select(filtered.get(focusedIndex));
            return true;
        }
        if (filtered.isEmpty()) return super.keyPressed(keyCode, scanCode, modifiers);
        int direction = switch (keyCode) {
            case GLFW.GLFW_KEY_UP -> -1;
            case GLFW.GLFW_KEY_DOWN -> 1;
            default -> 0;
        };
        if (direction == 0) return super.keyPressed(keyCode, scanCode, modifiers);
        focusedIndex = Math.max(0, Math.min(filtered.size() - 1,
                focusedIndex < 0 ? 0 : focusedIndex + direction));
        if (focusedIndex < scrollbar.getCurrentScroll()) {
            scrollbar.setCurrentScroll(focusedIndex);
        } else if (focusedIndex >= scrollbar.getCurrentScroll() + visibleRows) {
            scrollbar.setCurrentScroll(focusedIndex - visibleRows + 1);
        }
        return true;
    }

    private void select(IndexedTarget selected) {
        if (aliasEditor) {
            bindAliasFromTarget(selected);
            return;
        }
        if (selected.target().availableSlots() <= 0) {
            showUploadFailure();
            return;
        }
        awaitingUpload = true;
        uploadFailed = false;
        uploadTargetName = selected.target().group().name().copy();
        uploadMenu.uploadTianshuPatternToTarget(selected.target().group());
    }

    private void showUploadFailure() {
        uploadFailed = true;
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.translatable("ae2lt.tianshu.upload.failed"), false);
        }
    }

    private void addMapping() {
        if (awaitingUpload) return;
        uploadMenu.cancelPendingClientUpload();
        initialAliasSelectionPending = false;
        String source = sourceField.getValue().strip();
        String alias = aliasField.getValue().strip();
        String previous = AE2LTClientConfig.findUploadAlias(source);
        if (previous != null && !previous.equals(alias)) {
            switchToScreen(new TianshuUploadAliasConfirmScreen<>(this,
                    TianshuUploadAliasScreen.text("replace_confirm", source, previous, alias),
                    "replace", () -> saveMapping(source, alias)));
        } else saveMapping(source, alias);
    }

    private void saveMapping(String source, String alias) {
        if (!AE2LTClientConfig.setUploadAlias(source, alias)) {
            showMessage(TianshuUploadAliasScreen.text("save_failed_or_invalid"));
            return;
        }
        setConfiguredAlias(alias);
        defaultAliasIndex = indexOfDefaultAlias(alias);
        queryRefresh = true;
        showMessage(Component.translatable("ae2lt.tianshu.upload.alias.added", source, alias));
    }

    private void bindAliasFromTarget(IndexedTarget selected) {
        aliasField.setText(aliasFromTarget(selected.target()));
        if (!aliasEditor) addMapping();
    }

    private static String aliasFromTarget(TianshuUploadTargetData target) {
        var group = target.group();
        String currentName = group.name().getString();
        String machineId = group.icon() == null ? "" : group.icon().getId().toString();
        String defaultName = group.icon() == null
                ? "" : group.icon().getDisplayName().getString();
        return TianshuUploadTargetMatcher.preferredAlias(
                machineId, defaultName, currentName);
    }

    private void openAliasManagement() {
        if (awaitingUpload) return;
        initialAliasSelectionPending = false;
        aliasBeforeManagement = AE2LTClientConfig.findUploadAlias(sourceField.getValue());
        switchToScreen(new TianshuUploadAliasManagementScreen<>(this, sourceField.getValue(), aliasField.getValue()));
    }

    @Override
    protected <P extends AEBaseScreen<M>> void onReturnFromSubScreen(AESubScreen<M, P> screen) {
        super.onReturnFromSubScreen(screen);
        if (!(screen instanceof TianshuUploadAliasManagementScreen<?>)) return;
        String saved = AE2LTClientConfig.findUploadAlias(sourceField.getValue());
        if (java.util.Objects.equals(saved, aliasBeforeManagement)) return;
        clearConfiguredAliasCandidate();
        if (saved != null) {
            setConfiguredAlias(saved);
            aliasField.setText(saved);
        } else {
            aliasField.setText(defaultAliases.isEmpty() ? "" : defaultAliases.getFirst());
        }
        defaultAliasIndex = indexOfDefaultAlias(aliasField.getValue());
        queryRefresh = true;
    }

    private void showMessage(Component message) {
        if (minecraft.player != null) minecraft.player.displayClientMessage(message, false);
    }

    private static void playDownSound(SoundManager soundManager) {
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private record IndexedTarget(int sourceIndex, TianshuUploadTargetData target) { }
}
