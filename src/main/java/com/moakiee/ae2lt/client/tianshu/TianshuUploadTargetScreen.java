package com.moakiee.ae2lt.client.tianshu;

import appeng.api.config.Settings;
import appeng.api.config.TerminalStyle;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.AESubScreen;
import appeng.util.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.IconButton;
import appeng.client.gui.widgets.Scrollbar;
import appeng.client.gui.widgets.SettingToggleButton;
import appeng.client.gui.widgets.TabButton;
import appeng.core.AEConfig;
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
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import com.mojang.blaze3d.platform.InputConstants;

/** AE2-native provider picker, also used for selecting an alias without uploading a pattern. */
public class TianshuUploadTargetScreen<M extends MEStorageMenu>
        extends AESubScreen<M, AEBaseScreen<M>> {
    private static final String STYLE = "/screens/tianshu_upload_targets.json";
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/tianshu_upload_targets.png");
    private static final int TEXTURE_SIZE = 256;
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
    private static final int HIDDEN_SLOT_POS = -10_000;

    protected final AETextField sourceField;
    protected final AETextField aliasField;
    private final TianshuPatternEncodingTermMenu uploadMenu;
    private final boolean aliasEditor;
    private final Scrollbar scrollbar;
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

        addToLeftToolbar(new SettingToggleButton<>(Settings.TERMINAL_STYLE,
                AEConfig.instance().getTerminalStyle(), this::toggleTerminalStyle));
        widgets.add("button_back", new TabButton(Icon.BACK,
                Component.translatable("gui.back"), ignored -> onClose()));
        if (!aliasEditor) {
            addToLeftToolbar(new AliasActionButton(Icon.ENTER,
                    Component.translatable("ae2lt.tianshu.upload.alias.add"), this::addMapping));
            addToLeftToolbar(new AliasActionButton(Icon.COG,
                    TianshuUploadAliasScreen.text("title"), this::openAliasManagement));
        }

        scrollbar = widgets.addScrollBar("scrollbar", Scrollbar.SMALL);
        sourceField = widgets.addTextField("field_search");
        sourceField.setMaxLength(256);
        sourceField.setPlaceholder(Component.translatable("ae2lt.tianshu.upload.keyword"));
        aliasField = widgets.addTextField("field_alias");
        aliasField.setMaxLength(256);
        aliasField.setPlaceholder(Component.translatable("ae2lt.tianshu.upload.alias"));

        var selection = TianshuUploadSourceSelection.collect(uploadMenu);
        String sourceKey = selection.sourceKey();
        defaultAliases.addAll(selection.defaultAliases());
        machineIds = selection.machineIds();
        sourceField.setValue(aliasEditor ? "" : sourceKey);
        String storedAlias = selection.savedAlias();
        if (!aliasEditor && storedAlias != null && !storedAlias.isBlank()) {
            setConfiguredAlias(storedAlias);
            defaultAliasIndex = indexOfDefaultAlias(storedAlias);
            aliasField.setValue(storedAlias);
        } else if (!aliasEditor && !selection.initialQuery().isBlank()) {
            defaultAliasIndex = 0;
            aliasField.setValue(selection.initialQuery());
        }
        initialAlias = aliasField.getValue();
        initialAliasSelectionPending = !aliasEditor && storedAlias.isBlank()
                && !initialAlias.isBlank()
                && !defaultAliases.isEmpty();
        aliasField.setResponder(value -> {
            if (!updatingAliasField) {
                defaultAliasIndex = indexOfDefaultAlias(value);
                initialAliasSelectionPending = false;
            }
            queryRefresh = true;
        });
        rebuildDefaultAliasTooltip();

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
            aliasField.setTooltipMessage(List.of());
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
        aliasField.setTooltipMessage(lines);
    }

    @Override
    protected void init() {
        int availableRows = Math.max(1,
                (height - GUI_HEADER_HEIGHT - footerHeight() - GUI_VERTICAL_PADDING) / ROW_HEIGHT);
        visibleRows = aliasEditor
                ? Math.min(availableRows, Math.max(6, config.getTerminalStyle().getRows(availableRows)))
                : Math.max(6, config.getTerminalStyle().getRows(availableRows));
        imageHeight = GUI_HEADER_HEIGHT + footerHeight() + visibleRows * ROW_HEIGHT;
        scrollbar.setHeight(visibleRows * ROW_HEIGHT - 1);
        super.init();
        hideAllMenuSlots();
        queryRefresh = true;
    }

    private int footerHeight() { return aliasEditor ? 44 : GUI_FOOTER_HEIGHT; }

    protected final void refreshAliasQuery() { queryRefresh = true; }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        hideAllMenuSlots();
    }

    private void hideAllMenuSlots() {
        for (var slot : menu.slots) {
            slot.x = HIDDEN_SLOT_POS;
            slot.y = HIDDEN_SLOT_POS;
        }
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
                com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(minecraft.player,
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
        aliasField.setValue(selectedAlias);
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
    public void drawFG(GuiGraphicsExtractor graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        int start = scrollbar.getCurrentScroll();
        for (int row = 0; row < visibleRows; row++) {
            int index = start + row;
            if (index >= filtered.size()) break;
            var target = filtered.get(index).target();
            int y = GUI_HEADER_HEIGHT + row * ROW_HEIGHT;
            if (target.group().icon() != null) {
                graphics.item(target.group().icon().getReadOnlyStack(), ROW_LEFT + 2, y);
            }
            String suffix = aliasEditor ? "" : " [\u2248" + target.availableSlots() + "]";
            var label = target.group().name().copy().append(suffix);
            graphics.text(font, Language.getInstance().getVisualOrder(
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
            graphics.text(font, text, (GUI_WIDTH - font.width(text)) / 2,
                    GUI_HEADER_HEIGHT + visibleRows * ROW_HEIGHT - 14, statusColor, false);
        }
    }

    @Override
    public void drawBG(GuiGraphicsExtractor graphics, int offsetX, int offsetY,
                       int mouseX, int mouseY, float partialTicks) {
        drawFrame(graphics, offsetX, offsetY, visibleRows, footerHeight());

        int start = scrollbar.getCurrentScroll();
        for (int row = 0; row < visibleRows; row++) {
            int index = start + row;
            int top = offsetY + GUI_HEADER_HEIGHT + row * ROW_HEIGHT;
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TEXTURE, offsetX + ROW_TEXTURE_X, top,
                    ROW_TEXTURE_X,
                    index == focusedIndex ? ROW_SELECTED_TEXTURE_Y : ROW_NORMAL_TEXTURE_Y,
                    ROW_TEXTURE_WIDTH, ROW_HEIGHT,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        }
    }

    static void drawFrame(GuiGraphicsExtractor graphics, int offsetX, int offsetY, int rows) {
        drawFrame(graphics, offsetX, offsetY, rows, GUI_FOOTER_HEIGHT);
    }

    private static void drawFrame(GuiGraphicsExtractor graphics, int offsetX, int offsetY, int rows, int footer) {
        int rowAreaHeight = rows * ROW_HEIGHT;
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TEXTURE, offsetX, offsetY,
                0, 0, GUI_WIDTH, BACKGROUND_TOP_HEIGHT, TEXTURE_SIZE, TEXTURE_SIZE);

        int stretchHeight = Math.max(0, rowAreaHeight - 3);
        if (stretchHeight > 0) {
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TEXTURE, offsetX, offsetY + BACKGROUND_TOP_HEIGHT,
                    0, BACKGROUND_STRETCH_TEXTURE_Y,
                    GUI_WIDTH, stretchHeight, GUI_WIDTH, 1,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        }

        int bottomBorderY = offsetY + BACKGROUND_TOP_HEIGHT + stretchHeight;
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TEXTURE, offsetX, bottomBorderY,
                0, BACKGROUND_BOTTOM_BORDER_TEXTURE_Y, GUI_WIDTH, 1,
                TEXTURE_SIZE, TEXTURE_SIZE);
        if (footer > GUI_FOOTER_HEIGHT) {
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TEXTURE, offsetX, bottomBorderY + 1,
                    GUI_WIDTH, footer - GUI_FOOTER_HEIGHT,
                    0, BACKGROUND_FOOTER_TEXTURE_Y, GUI_WIDTH, 1,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        }
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TEXTURE, offsetX, bottomBorderY + 1 + footer - GUI_FOOTER_HEIGHT,
                0, BACKGROUND_FOOTER_TEXTURE_Y, GUI_WIDTH, GUI_FOOTER_HEIGHT,
                TEXTURE_SIZE, TEXTURE_SIZE);

    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
        int index = hoveredIndex(mouseX, mouseY);
        if (index < 0) return;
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
        drawTooltip(graphics, mouseX, mouseY, lines);
    }

    private int hoveredIndex(double mouseX, double mouseY) {
        double x = mouseX - leftPos;
        double y = mouseY - topPos - GUI_HEADER_HEIGHT;
        if (x < ROW_LEFT || x >= ROW_RIGHT || y < 0 || y >= visibleRows * ROW_HEIGHT) return -1;
        int index = scrollbar.getCurrentScroll() + (int) (y / ROW_HEIGHT);
        return index >= 0 && index < filtered.size() ? index : -1;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean handled) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            int index = hoveredIndex(mouseX, mouseY);
            if (net.minecraft.client.Minecraft.getInstance().hasShiftDown() && index >= 0 && !awaitingUpload) {
                focusedIndex = index;
                bindAliasFromTarget(filtered.get(index));
                playDownSound(Minecraft.getInstance().getSoundManager());
                return true;
            }
            if (sourceField.isMouseOver(mouseX, mouseY)) {
                sourceField.setValue("");
                return true;
            }
            if (aliasField.isMouseOver(mouseX, mouseY)) {
                aliasField.setValue("");
                return true;
            }
        } else if (button == InputConstants.MOUSE_BUTTON_LEFT && !awaitingUpload) {
            int index = hoveredIndex(mouseX, mouseY);
            if (index >= 0) {
                focusedIndex = index;
                playDownSound(Minecraft.getInstance().getSoundManager());
                return true;
            }
        }
        return super.mouseClicked(event, handled);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == InputConstants.MOUSE_BUTTON_LEFT && focusedIndex >= 0 && !awaitingUpload) {
            int index = hoveredIndex(mouseX, mouseY);
            if (index == focusedIndex) {
                select(filtered.get(index));
                return true;
            }
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (defaultAliases.size() > 1 && aliasField.isMouseOver(mouseX, mouseY)) {
            initialAliasSelectionPending = false;
            if (defaultAliasIndex < 0) {
                defaultAliasIndex = deltaY > 0 ? defaultAliases.size() - 1 : 0;
            } else {
                defaultAliasIndex = Math.floorMod(
                        defaultAliasIndex + (deltaY > 0 ? -1 : 1), defaultAliases.size());
            }
            updatingAliasField = true;
            aliasField.setValue(defaultAliases.get(defaultAliasIndex));
            updatingAliasField = false;
            queryRefresh = true;
            if (minecraft.player != null) {
                minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.1F, 1.0F);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int keyCode = event.key(), scanCode = event.scancode(), modifiers = event.modifiers();
        if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)
                && focusedIndex >= 0 && focusedIndex < filtered.size() && !awaitingUpload) {
            select(filtered.get(focusedIndex));
            return true;
        }
        if (filtered.isEmpty()) return super.keyPressed(event);
        int direction = switch (keyCode) {
            case InputConstants.KEY_UP -> -1;
            case InputConstants.KEY_DOWN -> 1;
            default -> 0;
        };
        if (direction == 0) return super.keyPressed(event);
        focusedIndex = Math.max(0, Math.min(filtered.size() - 1,
                focusedIndex < 0 ? 0 : focusedIndex + direction));
        if (focusedIndex < scrollbar.getCurrentScroll()) {
            scrollbar.setCurrentScroll(focusedIndex);
        } else if (focusedIndex >= scrollbar.getCurrentScroll() + visibleRows) {
            scrollbar.setCurrentScroll(focusedIndex - visibleRows + 1);
        }
        return true;
    }

    @Override
    public void changeFocus(ComponentPath path) {
        super.changeFocus(path);
        focusedIndex = -1;
    }

    @Override
    public void onClose() {
        returnToParent();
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
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(minecraft.player,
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
        aliasField.setValue(aliasFromTarget(selected.target()));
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
            aliasField.setValue(saved);
        } else {
            aliasField.setValue(defaultAliases.isEmpty() ? "" : defaultAliases.getFirst());
        }
        defaultAliasIndex = indexOfDefaultAlias(aliasField.getValue());
        queryRefresh = true;
    }

    private void showMessage(Component message) {
        if (minecraft.player != null) com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(minecraft.player, message, false);
    }

    private void toggleTerminalStyle(SettingToggleButton<TerminalStyle> button, boolean backwards) {
        var next = button.getNextValue(backwards);
        AEConfig.instance().setTerminalStyle(next);
        button.set(next);
        children().removeIf(child -> renderables.contains(child));
        renderables.clear();
        init();
    }

    private static void playDownSound(SoundManager soundManager) {
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private record IndexedTarget(int sourceIndex, TianshuUploadTargetData target) { }

    private static final class AliasActionButton extends IconButton {
        private final Icon icon;

        private AliasActionButton(Icon icon, Component message, Runnable action) {
            super(ignored -> action.run());
            this.icon = icon;
            setMessage(message);
        }

        @Override
        protected Icon getIcon() {
            return icon;
        }
    }
}
