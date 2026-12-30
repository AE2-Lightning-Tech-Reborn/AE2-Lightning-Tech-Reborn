package com.moakiee.ae2lt.client.gui;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.Scrollbar;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.client.frequency.ManagementViewCache;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibAeScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.render.NetworkDeviceHighlight;
import com.moakiee.ae2lt.logic.management.DeviceLocation;
import com.moakiee.ae2lt.logic.management.ManagementMode;
import com.moakiee.ae2lt.logic.management.ManagementQuery;
import com.moakiee.ae2lt.logic.management.ManagementRow;
import com.moakiee.ae2lt.logic.management.ManagementSnapshot;
import com.moakiee.ae2lt.logic.management.PowerTelemetry;
import com.moakiee.ae2lt.menu.FrequencyPage;
import com.moakiee.ae2lt.menu.NetworkManagementMenu;
import com.moakiee.ae2lt.network.NetworkManagementRequestPacket;
import com.moakiee.ae2lt.network.NetworkManagementSyncPacket;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Native LDLib management controls over the existing AE2 menu and network actions. */
public final class NetworkManagementScreen extends LdlibAeScreen<NetworkManagementMenu> {
    private static final int COL_MUTED = 0xFF4A5068;
    private static final int COL_RATE = 0xFF144673;
    private static final int COL_LOADED = 0xFF1C6B34;
    private static final int COL_UNLOADED = 0xFF8F2B23;

    private static final IGuiTexture MODE_BUTTON = VanillaSpriteTexture.of("ae2:button");
    private static final IGuiTexture MODE_BUTTON_SELECTED = VanillaSpriteTexture.of("ae2:button_highlighted");

    private static final String[] WINDOWS = {"1t", "1s", "5s", "30s", "1min"};
    private static final String[] SORTS = {"name", "dimension", "type", "distance", "power"};
    private static final DecimalFormat RATE = new DecimalFormat("#,##0.##");
    private TextField search;
    private Scroller.Vertical scrollbar;
    private Button groupButton, windowButton, disconnectButton, configureButton;
    private final RowView[] rowButtons = new RowView[ManagementQuery.PAGE_SIZE];
    private Label notice, selectionLabel, summaryLabel;
    private UIElement selectionMarker;
    private ManagementRow selectedRow;
    private String searchText = "";
    private int scrollOffset, maxScroll;
    private final List<ItemName> itemNames = new ArrayList<>();
    private record ItemName(String id, String name) {}
    private ManagementMode mode;
    private boolean grouped = true, descending;
    private int sort, window = 1, serial, refresh, debounce;
    private int requestedOffset;
    private String error = "";
    private final TreeSet<String> expandedTypes = new TreeSet<>();
    private UUID selected;
    private boolean searchTooBroad, awaitingResponse;
    private String parsedSearch;
    private List<ManagementQuery.Token> parsedTokens = List.of();
    private ManagementSnapshot snapshot;
    private ViewKey displayedView;
    private record ViewKey(ManagementMode mode, boolean grouped, List<String> expandedTypes, String search,
            int sort, boolean descending, int window, int offset) {}
    private final LinkedHashMap<ViewKey, ManagementSnapshot> pages = new LinkedHashMap<>(32, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<ViewKey, ManagementSnapshot> entry) { return size() > 32; }
    };

    public NetworkManagementScreen(NetworkManagementMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        mode = menu.initialMode(); sort = energy() ? 4 : 2; descending = energy();
        for (var item : BuiltInRegistries.ITEM) itemNames.add(new ItemName(BuiltInRegistries.ITEM.getKey(item).toString(),
                item.getName(new ItemStack(item)).getString().toLowerCase(Locale.ROOT)));
        setTextContent("dialog_title", Component.empty());
        if (menu.initialQuery() != null) {
            var view = menu.initialQuery();
            searchText = view.search();
            mode = view.mode(); grouped = view.grouped(); expandedTypes.addAll(view.expandedTypes()); sort = view.sort();
            descending = view.descending(); window = view.window(); requestedOffset = view.offset();
            serial = view.serial(); selected = menu.initialSelection() != null ? menu.initialSelection()
                    : ManagementViewCache.get(menu.viewCachePos(), menu.frequency(), mode).selection();
        }
        if (menu.initialSnapshot() != null) {
            showSnapshot(menu.initialSnapshot(), viewKey());
            pages.put(viewKey(), snapshot);
            awaitingResponse = false; debounce = 0; refresh = 20;
        }
    }
    @Override protected void init() {
        boolean focused = search != null && search.isFocused();
        int cursor = focused ? search.getCursorPos() : 0;
        int start = focused ? search.getSelectionStart() : 0;
        int end = focused ? search.getSelectionEnd() : 0;
        releaseMountedUi();
        super.init();
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.style(s -> s.background(LdlibStyleSprite.from(style.getBackground()).full()));
        LdlibScreens.addLabel(root, tr("network"), textColor(), 8, 6, imageWidth - 16);
        notice = LdlibScreens.addLabel(root, Component.empty(), textColor(), 8, 66 + (105 - 8) / 2, 206);
        notice.textStyle(s -> s.textAlignHorizontal(Horizontal.CENTER).textWrap(TextWrap.NONE));
        buildNavigation(root);
        search = new TextField().setAnyString();
        search.setTextValidator(value -> value.length() <= 128);
        search.setText(searchText, false);
        search.setTextResponder(value -> { searchText = value; changed(5); });
        LdlibForm.styleField(search, style.getWidget("search").getHeight(), () -> true);
        search.textFieldStyle(s -> s.placeholder(tr("search").withColor(
                style.getColor(PaletteColor.TEXTFIELD_PLACEHOLDER).toARGB() & 0xFFFFFF)));
        search.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                search.setText("");
                search.focus();
                event.stopPropagation();
            }
        });
        place(root, LdlibScreens.tooltip(search, () -> List.of(tr("search_help"))), "search");
        for (var view : ManagementMode.values()) {
            var button = button(root, "mode_" + view.name().toLowerCase(Locale.ROOT), () -> {
                var label = tr("view." + view.name().toLowerCase(Locale.ROOT));
                return view == mode ? label.withStyle(net.minecraft.ChatFormatting.BOLD) : label;
            }, () -> switchMode(view));
            IGuiTexture face = (g, mx, my, x, y, w, h, ticks) -> {
                boolean hover = button.isHover() || view == mode;
                (hover ? MODE_BUTTON_SELECTED : MODE_BUTTON)
                        .draw(g, mx, my, x, y, w, h, ticks);
                var label = tr("view." + view.name().toLowerCase(Locale.ROOT));
                if (view == mode) label.withStyle(net.minecraft.ChatFormatting.BOLD);
                LDLibFonts.drawText(g, font, label.getVisualOrderText(),
                        (int) x + ((int) w - font.width(label)) / 2,
                        (int) y + ((int) h - 9) / 2 + (hover ? 1 : 0), hover ? 0xFF517497 : 0xFFF2F2F2, false);
            };
            button.buttonStyle(s -> s.baseTexture(face).hoverTexture(face).pressedTexture(face));
            LdlibScreens.tooltip(button, () -> List.of(tr("view_help." + view.name().toLowerCase(Locale.ROOT))));
        }
        button(root, "sort", () -> tr("sort." + SORTS[sort]), () -> { sort = (sort + 1) % (energy() ? 5 : 4); changed(0); });
        var direction = button(root, "direction", Component::empty, () -> { descending = !descending; changed(0); });
        var arrowUp = LdlibAe2Icons.texture(Icon.S_ARROW_UP);
        var arrowDown = LdlibAe2Icons.texture(Icon.S_ARROW_DOWN);
        var arrow = new UIElement().setAllowHitTest(false).style(s -> s.background((g, mx, my, x, y, w, h, ticks) -> {
            var icon = descending ? Icon.S_ARROW_DOWN : Icon.S_ARROW_UP;
            (descending ? arrowDown : arrowUp).draw(g, mx, my,
                    (int) x + ((int) w - icon.width) / 2, (int) y + ((int) h - icon.height) / 2,
                    icon.width, icon.height, ticks);
        }));
        var directionStyle = style.getWidget("direction");
        direction.addChild(LdlibScreens.at(arrow, 0, 0, directionStyle.getWidth(), directionStyle.getHeight()));
        LdlibScreens.tooltip(direction, () -> List.of(tr(descending ? "descending" : "ascending")));
        groupButton = button(root, "group", () -> tr(grouped ? "grouped" : "individual"), () -> { grouped = !grouped; changed(0); });
        windowButton = button(root, "window", () -> Component.literal(WINDOWS[window] + " · FE/t"), () -> { window = (window + 1) % 5; changed(0); });
        LdlibScreens.tooltip(windowButton, () -> List.of(tr("window_help")));
        disconnectButton = button(root, "disconnect", () -> tr("disconnect"), () -> {
            var row = selectedRow;
            if (!awaitingResponse && row != null && row.canDisconnect()) {
                menu.clientDisconnect(row.id()); selected = null; pages.clear(); changed(3, false);
            }
        });
        LdlibScreens.tooltip(disconnectButton, () -> List.of(tr("disconnect_help")));
        configureButton = button(root, "configure", () -> tr("configure"), () -> {
            var row = selectedRow;
            if (!awaitingResponse && !energy() && row != null && row.canConfigure()) menu.clientConfigure(row.id());
        });
        LdlibScreens.tooltip(configureButton, () -> List.of(tr("configure_help")));
        var list = new UIElement();
        root.addChild(LdlibScreens.at(list, 8, 66, 224, 105));
        root.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (maxScroll > 0 && event.deltaY != 0) {
                setScrollOffset(scrollOffset - (int) Math.signum(event.deltaY));
                event.stopPropagation();
            }
        }, true);
        buildScrollbar(root);
        for (int i = 0; i < rowButtons.length; i++) rowButtons[i] = new RowView(root, i);
        int footerTop = style.getWidget("configure").resolve(screenBounds()).getY();
        selectionMarker = rect(root, 9, footerTop + 5, 5, 5, () -> 0xFF1864AB);
        selectionLabel = LdlibScreens.label(Component.empty(), textColor());
        root.addChild(LdlibScreens.at(selectionLabel.setId("selection").setAllowHitTest(true), 9, footerTop + 4, 134, 9));
        summaryLabel = LdlibScreens.label(Component.empty(), textColor());
        root.addChild(LdlibScreens.at(summaryLabel.setId("summary").setAllowHitTest(true), 9, footerTop - 10, imageWidth - 18, 9));
        refreshRows();
        setInitialFocus(mountWidgetUi(root).getWidget());
        if (focused) {
            search.focus();
            search.setCursor(cursor);
            search.setSelection(start, end);
        }
    }
    private net.minecraft.client.renderer.Rect2i screenBounds() {
        return new net.minecraft.client.renderer.Rect2i(0, 0, imageWidth, imageHeight);
    }
    private void place(UIElement root, UIElement element, String id) {
        var widget = style.getWidget(id);
        var position = widget.resolve(screenBounds());
        root.addChild(LdlibScreens.at(element.setId(id), position.getX(), position.getY(), widget.getWidth(), widget.getHeight()));
    }
    private Button button(UIElement root, String id, java.util.function.Supplier<Component> label, Runnable action) {
        var button = new Button();
        LdlibForm.styleButton(button, label, action);
        button.setFocusable(true);
        button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (button.isActive() && event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                UISoundUtils.playButtonClickSound();
                action.run();
                event.stopPropagation();
            }
        });
        bindKeys(button, action);
        place(root, button, id);
        return button;
    }
    private void bindAction(UIElement element, Runnable action) {
        element.setFocusable(true);
        element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (element.isActive() && (event.button == GLFW.GLFW_MOUSE_BUTTON_LEFT || event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT)) {
                UISoundUtils.playButtonClickSound();
                action.run();
                event.stopPropagation();
            }
        });
        bindKeys(element, action);
    }
    private void bindKeys(UIElement element, Runnable action) {
        element.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (element.isActive() && (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER
                    || event.keyCode == GLFW.GLFW_KEY_SPACE)) {
                UISoundUtils.playButtonClickSound();
                action.run();
                event.stopPropagation();
            }
        });
    }
    private void buildNavigation(UIElement root) {
        var tabNormal = LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND);
        var tabFocus = LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND_FOCUS);
        var cogIcon = LdlibAe2Icons.texture(Icon.COG);
        var backIcon = LdlibAe2Icons.texture(Icon.BACK);
        for (var page : FrequencyPage.NAVIGATION) {
            var tab = new UIElement();
            if (page == FrequencyPage.TAB_DEVICES) tab.addClass("frequency-navigation-selected");
            String texture = switch (page) {
                case TAB_HOME -> "menu";
                case TAB_SELECTION -> "frequency_select";
                case TAB_MEMBER -> "frequency_member";
                default -> null;
            };
            var customIcon = texture == null ? null
                    : com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton.glyph(texture);
            var itemIcon = page == FrequencyPage.TAB_DEVICES
                    ? new ItemStackTexture(new ItemStack(appeng.core.definitions.AEBlocks.DRIVE.block())) : null;
            tab.style(s -> s.background((g, mx, my, x, y, w, h, ticks) -> {
                (tab.hasClass("frequency-navigation-selected") || tab.isHover() || tab.isFocused()
                        ? tabFocus : tabNormal).draw(g, mx, my, (int) x, (int) y, 20, 20, ticks);
                if (customIcon != null) customIcon.draw(g, mx, my, (int) x + 2, (int) y + 2, 16, 16, ticks);
                else if (page == FrequencyPage.TAB_SETTING) cogIcon.draw(g, mx, my, (int) x + 2, (int) y + 2, 16, 16, ticks);
                else if (itemIcon != null) itemIcon.draw(g, mx, my, (int) x + 2, (int) y + 2, 16, 16, ticks);
            }));
            bindAction(tab, () -> { if (!page.isManagement()) { rememberView(); menu.clientFrequencyPage(page); } });
            LdlibScreens.tooltip(tab, () -> List.of(Component.translatable(page.navigationTranslationKey())));
            place(root, tab, page.widgetId());
        }
        if (menu.hasParentMenu()) {
            var back = new UIElement();
            back.style(s -> s.background((g, mx, my, x, y, w, h, ticks) -> {
                (back.isHover() || back.isFocused() ? tabFocus : tabNormal)
                        .draw(g, mx, my, (int) x, (int) y, 20, 20, ticks);
                backIcon.draw(g, mx, my, (int) x + 2, (int) y + 2, 16, 16, ticks);
            }));
            bindAction(back, () -> PacketDistributor.sendToServer(appeng.core.network.serverbound.SwitchGuisPacket.returnToParentMenu()));
            LdlibScreens.tooltip(back, () -> List.of(Component.translatable("ae2lt.gui.button.return_to_terminal")));
            place(root, back, "return_to_terminal");
        }
    }
    private void buildScrollbar(UIElement root) {
        var widget = style.getWidget("scrollbar");
        var position = widget.resolve(screenBounds());
        int width = Scrollbar.SMALL.handleWidth(), height = widget.getHeight();
        var track = new UIElement().setAllowHitTest(false).setOverflowVisible(true).style(s -> s.background((g, mx, my, x, y, w, h, ticks) ->
                com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack.draw(g,
                        new net.minecraft.client.renderer.Rect2i(0, 0, width, height), Math.round(x), Math.round(y))));
        root.addChild(LdlibScreens.at(track, position.getX(), position.getY(), width, height));
        var enabledThumb = VanillaSpriteTexture.of(Scrollbar.SMALL.enabledSprite());
        var disabledThumb = VanillaSpriteTexture.of(Scrollbar.SMALL.disabledSprite());
        IGuiTexture thumb = IGuiTexture.dynamic(() -> maxScroll > 0 ? enabledThumb : disabledThumb);
        scrollbar = LdlibScreens.thumbScroller(thumb, thumb, Scrollbar.SMALL.handleHeight(), height);
        scrollbar.setOnValueChanged(value -> scrollOffset = Math.round(value * maxScroll));
        root.addChild(LdlibScreens.at(scrollbar.setId("scrollbar"), position.getX(), position.getY(), width, height));
        syncScrollbar();
    }
    private void setScrollOffset(int offset) {
        scrollOffset = net.minecraft.util.Mth.clamp(offset, 0, maxScroll);
        syncScrollbar();
    }
    private void syncScrollbar() {
        LdlibScreens.syncRowThumb(scrollbar, scrollOffset, maxScroll);
        int height = style.getWidget("scrollbar").getHeight();
        LdlibScreens.positionThumbPixels(scrollbar, maxScroll == 0 ? 0 : scrollOffset * (height - Scrollbar.SMALL.handleHeight()) / maxScroll,
                Scrollbar.SMALL.handleHeight());
    }
    private void setSearchText(String value) {
        searchText = value;
        search.setText(value, false);
    }
    private boolean energy() { return mode == ManagementMode.ENERGY; }
    private void switchMode(ManagementMode next) {
        if (mode == next) return;
        rememberView();
        var saved = ManagementViewCache.get(menu.viewCachePos(), menu.frequency(), next);
        var view = saved.query();
        mode = next; grouped = view.grouped(); expandedTypes.clear(); expandedTypes.addAll(view.expandedTypes());
        setSearchText(view.search()); sort = view.sort(); descending = view.descending(); window = view.window();
        requestedOffset = view.offset(); scrollOffset = requestedOffset; selected = saved.selection();
        changed(0, false);
    }
    private void rememberView() {
        var terms = tokens();
        if (!searchTooBroad) ManagementViewCache.remember(menu.viewCachePos(), menu.frequency(),
                new ManagementQuery(serial, mode, grouped, List.copyOf(expandedTypes), searchText, terms,
                        sort, descending, window, requestedOffset), selected);
    }
    @Override public void removed() { rememberView(); super.removed(); }
    private void changed(int delay) {
        changed(delay, true);
    }
    private void changed(int delay, boolean resetScroll) {
        serial++; error = "";
        if (resetScroll) {
            selected = null; requestedOffset = 0;
            scrollOffset = 0;
        }
        var key = viewKey();
        var cached = pages.get(key);
        if (cached != null) showSnapshot(cached, key);
        else if (displayedView != null && displayedView.mode() != mode) { snapshot = null; displayedView = null; maxScroll = 0; }
        // Keep the last visible page during edits within this view until a complete response replaces it.
        awaitingResponse = true; debounce = delay; refresh = 0;
    }
    private ViewKey viewKey() {
        return new ViewKey(mode, grouped, List.copyOf(expandedTypes), searchText, sort, descending, window, requestedOffset);
    }
    private void showSnapshot(ManagementSnapshot next, ViewKey key) {
        snapshot = next; displayedView = key;
        maxScroll = Math.max(0, next.total() - rowButtons.length);
        scrollOffset = net.minecraft.util.Mth.clamp(next.offset(), 0, maxScroll);
    }
    private List<ManagementQuery.Token> tokens() {
        String value = searchText.strip().toLowerCase(Locale.ROOT);
        if (value.equals(parsedSearch)) return parsedTokens;
        parsedSearch = value; parsedTokens = List.of();
        var result = new ArrayList<ManagementQuery.Token>();
        searchTooBroad = false;
        int payloadBytes = 0;
        if (value.isEmpty()) return List.of();
        // A complete localized label such as "ME Interface" must not expand "ME" into hundreds of unrelated items.
        if (value.contains(" ") && itemNames.stream().anyMatch(item -> item.name.equals(value))) {
            var ids = new ArrayList<>(itemNames.stream().filter(item -> item.name.contains(value)).map(ItemName::id).toList());
            addSearchAliases(ids, value);
            if (ids.size() <= 240 && ids.stream().mapToInt(id -> id.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 3).sum() <= 16_000) {
                return parsedTokens = List.of(new ManagementQuery.Token(value, ids));
            }
        }
        for (String word : value.split("\\s+", 8)) {
            var ids = new ArrayList<String>();
            for (var item : itemNames) if (item.name.contains(word)) {
                if (ids.size() >= 240) { searchTooBroad = true; return List.of(); }
                ids.add(item.id);
            }
            addSearchAliases(ids, word);
            for (String id : ids) payloadBytes += id.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 3;
            if (payloadBytes > 16_000) { searchTooBroad = true; return List.of(); }
            result.add(new ManagementQuery.Token(word, List.copyOf(ids)));
        }
        return parsedTokens = List.copyOf(result);
    }
    private static void addSearchAliases(List<String> ids, String term) {
        for (var kind : PowerTelemetry.Kind.values()) {
            String key = kind.name().toLowerCase(Locale.ROOT);
            if (tr("kind." + key).getString().toLowerCase(Locale.ROOT).contains(term)) ids.add("kind:" + key);
        }
        for (String dimension : List.of("overworld", "the_nether", "the_end"))
            if (tr("dimension." + dimension).getString().toLowerCase(Locale.ROOT).contains(term)) ids.add("dimension:minecraft:" + dimension);
    }
    @Override public void containerTick() {
        super.containerTick();
        readScrollbarChange();
        if (debounce > 0) { debounce--; return; }
        if (--refresh <= 0) {
            refresh = awaitingResponse ? 3 : 20;
            var terms = tokens();
            if (searchTooBroad) return;
            PacketDistributor.sendToServer(new NetworkManagementRequestPacket(menu.containerId,
                    new ManagementQuery(serial, mode, grouped, List.copyOf(expandedTypes), searchText, terms, sort, descending, window, requestedOffset)));
        }
    }
    public void receive(NetworkManagementSyncPacket packet) {
        if (packet.menuId() != menu.containerId || packet.serial() != serial) return;
        // Mouse input may move the scrollbar before the next container tick. Do not let an
        // in-flight refresh restore the old offset before that input becomes a new query.
        readScrollbarChange();
        if (packet.serial() != serial) return;
        error = packet.error(); requestedOffset = packet.snapshot().offset();
        showSnapshot(packet.snapshot(), viewKey());
        if (error.isEmpty()) pages.put(viewKey(), snapshot); else pages.clear();
        awaitingResponse = false; refresh = 20;
    }
    private void readScrollbarChange() {
        if (scrollOffset != requestedOffset && snapshot != null) {
            requestedOffset = scrollOffset; changed(0, false);
        }
    }
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        var ui = mountedUi();
        ui.refreshHoveredElement((float) mouseX, (float) mouseY);
        if (ui.getLastHoveredElement() == null) ui.clearFocus();
        return super.mouseClicked(mouseX, mouseY, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        var ui = mountedUi();
        ui.refreshHoveredElement((float) x, (float) y);
        return ui.getLastHoveredElement() != null ? ui.getWidget().mouseScrolled(x, y, dx, dy)
                : super.mouseScrolled(x, y, dx, dy);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        var ui = mountedUi();
        return ui.getDragHandler().isDragging() ? ui.getWidget().mouseDragged(x, y, button, dx, dy)
                : super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        var ui = mountedUi();
        if (ui.getDragHandler().isDragging()) {
            setDragging(false);
            return ui.getWidget().mouseReleased(x, y, button);
        }
        return super.mouseReleased(x, y, button);
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        var ui = mountedUi();
        if (search.isFocused() && key != GLFW.GLFW_KEY_ESCAPE && key != GLFW.GLFW_KEY_TAB) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) ui.clearFocus();
            else ui.getWidget().keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
    private void select(ManagementRow row) {
        if (row == null || awaitingResponse) return;
        if (row.group()) {
            String type = row.target().type();
            if (!expandedTypes.remove(type)) {
                expandedTypes.add(type);
                if (!ManagementQuery.validExpandedTypes(List.copyOf(expandedTypes))) {
                    expandedTypes.remove(type);
                    minecraft.player.displayClientMessage(tr("expansion_limit"), true);
                    return;
                }
            }
            changed(0, false);
        }
        else {
            selected = row.id();
            selectedRow = row;
            refreshStatus();
            disconnectButton.setActive(!awaitingResponse && row.canDisconnect());
            configureButton.setActive(!awaitingResponse && !energy() && row.canConfigure());
        }
    }
    @Override protected void updateBeforeRender() {
        super.updateBeforeRender();
        groupButton.setVisible(!energy());
        windowButton.setVisible(energy());
        refreshRows();
        disconnectButton.setVisible(energy());
        disconnectButton.setActive(!awaitingResponse && selectedRow != null && selectedRow.canDisconnect());
        configureButton.setVisible(!energy());
        configureButton.setActive(!awaitingResponse && !energy() && selectedRow != null && !selectedRow.group() && selectedRow.canConfigure());
        scrollbar.setActive(maxScroll > 0);
        syncScrollbar();
    }
    @Override public void drawFG(GuiGraphics graphics, int ox, int oy, int mx, int my) {
        LdlibScreens.renderForeground(mountedUi(), graphics, leftPos, topPos, mx, my);
    }
    private void refreshRows() {
        var visibleRows = snapshot == null ? List.<ManagementRow>of() : snapshot.rows();
        selectedRow = null;
        for (int i = 0; i < rowButtons.length; i++) {
            var row = i < visibleRows.size() ? visibleRows.get(i) : null;
            rowButtons[i].refresh(row);
            if (row != null && row.id().equals(selected)) selectedRow = row;
        }
        refreshStatus();
    }
    private void refreshStatus() {
        notice.setText(searchTooBroad ? tr("search_too_broad") : !error.isEmpty()
                ? Component.translatable("ae2lt.wireless_energy." + error)
                : snapshot != null && rowButtons[0].row == null ? tr("empty") : Component.empty());
        notice.textStyle(s -> s.textColor(!searchTooBroad && !error.isEmpty() ? COL_UNLOADED : textColor()));
        var label = selectedRow == null ? tr(energy() ? "disconnect_help" : "select_device") : displayName(selectedRow.target());
        int width = selectedRow == null ? 134 : 124;
        selectionLabel.setText(fit(label, width));
        selectionLabel.layout(layout -> layout.left(selectedRow == null ? 9 : 18).width(width));
        selectionLabel.style(s -> s.tooltips(selectedRow == null ? new Component[0] : new Component[]{tooltip(selectedRow)}));
        selectionMarker.setVisible(selectedRow != null);
        summaryLabel.setVisible(snapshot != null);
        if (snapshot != null) {
            Component summary = energy() ? tr("summary_power", snapshot.total(), rate(snapshot.totals()[window]))
                    : tr(mode == ManagementMode.CONNECTIONS ? "summary_connections" : "summary_devices", snapshot.devices(), snapshot.total());
            if (snapshot.limited()) summary = tr("incomplete").append(summary);
            summaryLabel.setText(fit(summary, imageWidth - 18));
            summaryLabel.style(s -> s.tooltips(snapshot.limited() ? new Component[]{tr("history_limit")} : new Component[0]));
        }
    }
    private Component tooltip(ManagementRow row) {
        var text = displayName(row.target()).copy().append("\n").append(row.target().type());
        if (row.group()) return text.append("\n").append(tr(row.state().equals("expanded") ? "collapse" : "expand", row.count()));
        text.append("\n").append(address(row.target()));
        if (row.target().face() >= 0) text.append("\n").append(tr("face", net.minecraft.core.Direction.values()[row.target().face()].getName()));
        text.append("\n").append(tr("state." + row.state()));
        if (energy()) {
            text.append("\n").append(tr("kind." + row.kind()));
            if (row.source() != null) text.append("\n").append(tr("source", displayName(row.source()), address(row.source())));
            for (int i = 0; i < 5; i++) text.append("\n" + WINDOWS[i] + ": " + rate(row.rates()[i]) + " FE/t");
        }
        return text;
    }
    private static UIElement tint(UIElement element, IntSupplier color) {
        var texture = new ColorRectTexture();
        return element.style(s -> s.background(IGuiTexture.dynamic(() -> texture.setColor(color.getAsInt()))));
    }
    private static UIElement rect(UIElement parent, int x, int y, int width, int height, IntSupplier color) {
        var element = tint(new UIElement().setAllowHitTest(false), color);
        parent.addChild(LdlibScreens.at(element, x, y, width, height));
        return element;
    }
    private final class RowView extends UIElement {
        private ManagementRow row;
        private final Label name = LdlibScreens.label(Component.empty(), textColor());
        private final Label secondary = LdlibScreens.label(Component.empty(), textColor());
        private final Label right = LdlibScreens.label(Component.empty(), textColor());
        private final UIElement icon = new UIElement().setAllowHitTest(false);
        private final UIElement arrow = new UIElement().setAllowHitTest(false);
        private final UIElement branch = new UIElement().setAllowHitTest(false);
        private final UIElement locate = new UIElement();

        private RowView(UIElement root, int index) {
            place(root, this, "row" + index);
            int height = NetworkManagementScreen.this.style.getWidget("row" + index).getHeight();
            tint(this, () -> rowSelected() ? hovered() ? 0xFF88C0F4 : 0xFF78B0E4 : hovered() ? 0xFF96C2EC : 0xFF878FA5);
            rect(this, 0, 0, 1, 1, () -> rowSelected() || hovered() ? 0xFFDAFFFF : 0xFFADB4C8)
                    .layout(l -> l.widthPercent(100));
            rect(this, 0, height - 1, 1, 1, () -> rowSelected() || hovered() ? 0xFF5282B8 : 0xFF565B70)
                    .layout(l -> l.widthPercent(100));
            rect(this, 0, 0, 2, height, () -> rowSelected() ? 0xFF1864AB : 0);
            addChild(LdlibScreens.at(arrow, 1, 2, Icon.ARROW_RIGHT.width, Icon.ARROW_RIGHT.height));
            addChild(LdlibScreens.at(branch, 15, 2, 6, height - 4));
            rect(branch, 0, 0, 1, height - 4, () -> COL_MUTED);
            rect(branch, 0, 9, 6, 1, () -> COL_MUTED);
            addChild(LdlibScreens.at(icon, 4, 2, 16, 16));
            name.setAllowHitTest(true);
            addChild(LdlibScreens.at(name, 23, 2, 1, height - 2));
            addChild(LdlibScreens.at(secondary.setAllowHitTest(false), 23, 11, 1, 9));
            right.textStyle(s -> s.textAlignHorizontal(Horizontal.RIGHT));
            addChild(LdlibScreens.at(right.setAllowHitTest(false), 0, (height - 8) / 2, 1, 9));
            bindAction(this, () -> NetworkManagementScreen.this.select(row));

            place(root, locate, "locate" + index);
            int locateWidth = NetworkManagementScreen.this.style.getWidget("locate" + index).getWidth();
            int locateHeight = NetworkManagementScreen.this.style.getWidget("locate" + index).getHeight();
            tint(locate, () -> rowSelected() ? 0xFF78B0E4 : 0xFF878FA5);
            rect(locate, 0, 0, locateWidth, 1, () -> rowSelected() ? 0xFFDAFFFF : 0xFFADB4C8);
            rect(locate, 0, locateHeight - 1, locateWidth, 1, () -> rowSelected() ? 0xFF5282B8 : 0xFF565B70);
            rect(locate, 0, 2, 1, locateHeight - 4, () -> rowSelected() ? 0xFF5282B8 : 0xFF696D88);
            rect(locate, 2, 3, 15, 15, () -> locating() ? 0xFF3E5C82 : 0);
            rect(locate, 3, 4, 13, 13, () -> locating() ? 0xFFB8E2FF : 0);
            rect(locate, 3, 4, 13, 1, () -> locating() ? 0xFFE8F8FF : 0);
            for (int[] bounds : new int[][]{{6, 7, 7, 1}, {6, 13, 7, 1}, {6, 8, 1, 5}, {12, 8, 1, 5},
                    {9, 5, 1, 3}, {9, 13, 1, 3}, {4, 10, 3, 1}, {12, 10, 3, 1}, {9, 10, 1, 1}}) {
                rect(locate, bounds[0], bounds[1], bounds[2], bounds[3], () -> locating() ? 0xFF0A2E52 : 0xFF242838);
            }
            bindAction(locate, () -> {
                if (row != null && !row.group() && !awaitingResponse) NetworkDeviceHighlight.locate(row.target());
            });
        }
        private boolean rowSelected() { return row != null && row.id().equals(NetworkManagementScreen.this.selected); }
        private boolean hovered() { return isActive() && (isHover() || isFocused() || name.isHover()); }
        private boolean locating() { return locate.isActive() && (locate.isHover() || locate.isFocused()); }

        private void refresh(ManagementRow next) {
            row = next;
            setVisible(row != null);
            setActive(row != null && !awaitingResponse);
            locate.setVisible(row != null && !row.group());
            locate.setActive(row != null && !row.group() && !awaitingResponse);
            if (row == null) return;
            int width = row.group() ? imageWidth - 34 : imageWidth - 52;
            layout(l -> l.width(width));
            boolean tree = displayedView != null && displayedView.mode() != ManagementMode.ENERGY && displayedView.grouped();
            int iconX = tree ? row.group() ? 16 : 24 : 4;
            icon.layout(l -> l.left(iconX));
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(row.target().type()));
            icon.style(s -> s.background(item != net.minecraft.world.item.Items.AIR
                    ? new ItemStackTexture(new ItemStack(item)) : LdlibAe2Icons.texture(Icon.LEVEL_ENERGY)));
            arrow.setVisible(row.group());
            if (row.group()) {
                var glyph = row.state().equals("expanded") ? Icon.ARROW_DOWN : Icon.ARROW_RIGHT;
                arrow.style(s -> s.background(LdlibAe2Icons.texture(glyph)));
                arrow.layout(l -> l.width(glyph.width).height(glyph.height));
            }
            branch.setVisible(tree && !row.group());
            boolean power = displayedView != null && displayedView.mode() == ManagementMode.ENERGY;
            String value = row.group() ? "×" + row.count() : power ? compactRate(row.rates()[window]) + " FE/t"
                    : row.kind().equals("connection") ? tr("state." + row.state()).getString() : "";
            int color = row.group() ? textColor() : power ? row.rates()[window] > 0 ? COL_RATE : textColor()
                    : row.state().equals("loaded") ? COL_LOADED : COL_UNLOADED;
            int textX = iconX + 19;
            int textWidth = value.isEmpty() ? width - textX - 4 : Math.max(24, width - 5 - font.width(value) - textX - 6);
            name.setText(fit(displayName(row.target()), textWidth));
            name.layout(l -> l.left(textX).width(textWidth));
            name.style(s -> s.tooltips(tooltip(row)));
            secondary.setText(fit(row.group() ? tr(row.state().equals("expanded") ? "collapse" : "expand", row.count())
                    : Component.literal(shortAddress(row.target())), textWidth));
            secondary.layout(l -> l.left(textX).width(textWidth));
            right.setText(Component.literal(value));
            right.layout(l -> l.width(width - 5));
            right.textStyle(s -> s.textColor(color));
            locate.style(s -> s.tooltips(tr("locate_help").append("\n").append(address(row.target()))));
        }
    }
    private int textColor() {
        return style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
    }

    private Component fit(Component value, int max) {
        return Component.literal(FittingText.withEllipsis(font, value.getString(), max));
    }
    private static String compactRate(double amount) {
        if (amount >= 1e18) return String.format(Locale.ROOT, "%.3g", amount);
        String[] units = {"", "k", "M", "G", "T", "P"};
        int unit = 0;
        while (amount >= 1000 && unit < units.length - 1) { amount /= 1000; unit++; }
        return RATE.format(amount) + units[unit];
    }

    public static String rate(double amount) {
        if (amount >= 1e15) return String.format(Locale.ROOT, "%.3g", amount);
        return RATE.format(amount);
    }
    private static Component displayName(DeviceLocation location) {
        if (!location.name().isEmpty()) return Component.literal(location.name());
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(location.type()));
        return item == net.minecraft.world.item.Items.AIR ? tr("external_target") : item.getName(new ItemStack(item));
    }
    private static String shortAddress(DeviceLocation d) {
        String dimension = d.dimension();
        if (dimension.startsWith("minecraft:")) dimension = tr("dimension." + dimension.substring(10)).getString();
        return dimension + " · " + d.pos().getX() + ", " + d.pos().getY() + ", " + d.pos().getZ();
    }
    public static String address(DeviceLocation d) { return d.dimension() + " " + d.pos().getX() + " " + d.pos().getY() + " " + d.pos().getZ(); }
    private static net.minecraft.network.chat.MutableComponent tr(String key, Object... args) { return Component.translatable("ae2lt.management." + key, args); }
}
