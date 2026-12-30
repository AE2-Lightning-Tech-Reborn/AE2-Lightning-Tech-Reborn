package com.moakiee.ae2lt.ui.machine;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.inventories.InternalInventory;
import appeng.client.gui.style.PaletteColor;
import appeng.core.localization.GuiText;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.slot.ItemHandlerSlot;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.MatrixPatternStorageBlockEntity;
import com.moakiee.ae2lt.blockentity.MatrixPortBlockEntity;
import com.moakiee.ae2lt.client.compat.JecSearchCompat;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibText;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.Nullable;

/**
 * Native LDLib UI for the Matter Warping Matrix Port.
 *
 * <p>Synchronizes one physical warehouse at a time (288 slots max). On the server all 288 slots stay active so
 * Shift-click targets any free slot in the selected warehouse; on the client only the visible 6-row window
 * (at most 54 {@link ItemSlot}s) is displayed and active at once.</p>
 */
public final class MatrixPortUi {
    public static final int COLUMNS = 9;
    public static final int VISIBLE_ROWS = 6;
    public static final int WAREHOUSE_SLOTS = 288;

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/matrix_pattern_manager.png");
    private static final int GUI_WIDTH = 190;
    private static final int GUI_HEIGHT = 223;
    private static final int PATTERN_X = 13;
    private static final int PATTERN_Y = 21;
    private static final int PLAYER_INVENTORY_X = 13;
    private static final int PLAYER_INVENTORY_Y = 140;
    private static final int PLAYER_HOTBAR_Y = 198;
    private static final int SLOT_SPACING = 18;
    private static final int SLOT_SIZE = 16;
    private static final int OFFSCREEN_SLOT = -10_000;

    private static final int SEARCH_X = 78;
    private static final int SEARCH_Y = 7;
    private static final int SEARCH_WIDTH = 94;
    private static final int SEARCH_HEIGHT = 11;

    private static final int SCROLLBAR_X = 175;
    private static final int SCROLLBAR_Y = 22;
    private static final int SCROLLBAR_WIDTH = 12;
    private static final int SCROLLBAR_HEIGHT = 103;
    private static final int HANDLE_HEIGHT = 15;
    private static final int HANDLE_U_NORMAL = 192;
    private static final int HANDLE_U_HOVERED = 206;
    private static final int HANDLE_V = 4;

    private static final int PATTERN_AREA_X = 12;
    private static final int PATTERN_AREA_Y = 20;
    private static final int PATTERN_AREA_WIDTH = 175;
    private static final int PATTERN_AREA_HEIGHT = 108;

    private static final WeakHashMap<ModularUI, IntSupplier> SELECTED_WAREHOUSE = new WeakHashMap<>();

    private MatrixPortUi() {
    }

    public static ModularUI create(MatrixPortBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT);
        ui.background(TEXTURE, 0, 0);

        boolean client = ui.isClient();
        var openingStorages = client ? List.<MatrixPatternStorageBlockEntity>of()
                : List.copyOf(host.getPatternStorages());
        var selectedWarehouse = new AtomicInteger(0);
        int[] clientCapacities = new int[0];
        var capacitiesHolder = new int[][] {
                client ? clientCapacities
                        : openingStorages.stream().mapToInt(MatrixPatternStorageBlockEntity::capacity).toArray()
        };
        IntSupplier selectedCapacity = () -> {
            int idx = selectedWarehouse.get();
            int[] caps = capacitiesHolder[0];
            return idx >= 0 && idx < caps.length ? caps[idx] : 0;
        };

        if (!client) {
            ui.onServerLifecycle(() -> {
                if (player instanceof ServerPlayer serverPlayer
                        && (!host.isFormed() || !host.getPatternStorages().equals(openingStorages))) {
                    serverPlayer.closeContainer();
                }
            }, null);
        }

        var contentRevision = new AtomicLong();
        IItemHandlerModifiable patternHandler = client
                ? new ClientPatternHandler(contentRevision)
                : new WarehousePageHandler(openingStorages, selectedWarehouse);

        var scrollRegion = new UIElement().setId("patternWindow").setOverflowVisible(true);
        ui.place(scrollRegion, PATTERN_AREA_X, PATTERN_AREA_Y, PATTERN_AREA_WIDTH, PATTERN_AREA_HEIGHT);

        var patternSlots = new ArrayList<PortPatternSlot>(WAREHOUSE_SLOTS);
        var patternElements = new ArrayList<ItemSlot>(WAREHOUSE_SLOTS);
        for (int i = 0; i < WAREHOUSE_SLOTS; i++) {
            var slot = new PortPatternSlot(patternHandler, i, selectedCapacity, !client);
            var element = ui.patternSlot(slot);
            if (client) {
                slot.setClientActive(false);
                slot.x = OFFSCREEN_SLOT;
                slot.y = OFFSCREEN_SLOT;
                element.setDisplay(false);
            }
            element.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).left(0).top(0)
                    .width(SLOT_SIZE).height(SLOT_SIZE));
            scrollRegion.addChild(element);
            patternSlots.add(slot);
            patternElements.add(element);
        }

        ui.playerInventory(PLAYER_INVENTORY_X, PLAYER_INVENTORY_Y, PLAYER_HOTBAR_Y);

        var warehouseSync = ui.syncTag(() -> writeWarehouseState(selectedWarehouse.get(), capacitiesHolder[0]));

        var prevArrow = new UIElement().setId("previousWarehouse");
        var nextArrow = new UIElement().setId("nextWarehouse");
        ui.place(prevArrow, 5, 5, 13, 13);
        ui.place(nextArrow, 63, 5, 14, 13);

        Runnable selectPrev = () -> switchServerWarehouse(selectedWarehouse, capacitiesHolder[0].length, -1);
        Runnable selectNext = () -> switchServerWarehouse(selectedWarehouse, capacitiesHolder[0].length, 1);
        prevArrow.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) selectPrev.run();
        });
        nextArrow.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) selectNext.run();
        });

        var migrationSnapshot = MatrixMigrationUi.install(ui, host::getController, -18, 0, 13, 129, 162);

        ClientView clientView = client
                ? new ClientView(ui, scrollRegion, prevArrow, nextArrow, patternSlots, patternElements,
                        (ClientPatternHandler) patternHandler, contentRevision, selectedWarehouse,
                        capacitiesHolder, warehouseSync)
                : null;

        var modular = ui.build();
        if (clientView != null) {
            MatrixMigrationUi.registerClientSnapshot(modular, migrationSnapshot);
            synchronized (SELECTED_WAREHOUSE) {
                SELECTED_WAREHOUSE.put(modular, selectedWarehouse::get);
            }
        }
        return modular;
    }

    /** Currently selected warehouse index on the client for an open {@link MatrixPortUi}. */
    public static int clientSelectedWarehouse(@Nullable ModularUI ui) {
        if (ui == null) return 0;
        synchronized (SELECTED_WAREHOUSE) {
            var supplier = SELECTED_WAREHOUSE.get(ui);
            return supplier == null ? 0 : supplier.getAsInt();
        }
    }

    private static void switchServerWarehouse(AtomicInteger selected, int count, int delta) {
        int next = selected.get() + delta;
        if (next >= 0 && next < count) {
            selected.set(next);
        }
    }

    private static CompoundTag writeWarehouseState(int selected, int[] capacities) {
        var tag = new CompoundTag();
        tag.putInt("selected", selected);
        tag.putIntArray("capacities", capacities);
        return tag;
    }

    private static final class WarehousePageHandler implements IItemHandlerModifiable {
        private final List<MatrixPatternStorageBlockEntity> storages;
        private final AtomicInteger selectedWarehouse;

        private WarehousePageHandler(List<MatrixPatternStorageBlockEntity> storages, AtomicInteger selectedWarehouse) {
            this.storages = storages;
            this.selectedWarehouse = selectedWarehouse;
        }

        private @Nullable InternalInventory inventoryFor(int slot) {
            int idx = selectedWarehouse.get();
            if (idx < 0 || idx >= storages.size()) return null;
            var storage = storages.get(idx);
            if (storage.isRemoved() || slot < 0 || slot >= storage.capacity()) return null;
            return storage.getTerminalPatternInventory();
        }

        @Override
        public int getSlots() {
            return WAREHOUSE_SLOTS;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            var inv = inventoryFor(slot);
            return inv == null ? ItemStack.EMPTY : inv.getStackInSlot(slot);
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            var inv = inventoryFor(slot);
            if (inv != null) inv.setItemDirect(slot, stack);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            var inv = inventoryFor(slot);
            return inv == null ? stack : inv.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            var inv = inventoryFor(slot);
            return inv == null ? ItemStack.EMPTY : inv.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            var inv = inventoryFor(slot);
            return inv == null ? 0 : inv.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            var inv = inventoryFor(slot);
            return inv != null && inv.isItemValid(slot, stack);
        }
    }

    private static final class ClientPatternHandler implements IItemHandlerModifiable {
        private final ItemStack[] stacks = new ItemStack[WAREHOUSE_SLOTS];
        private final AtomicLong contentRevision;

        private ClientPatternHandler(AtomicLong contentRevision) {
            this.contentRevision = contentRevision;
            Arrays.fill(stacks, ItemStack.EMPTY);
        }

        void clear() {
            Arrays.fill(stacks, ItemStack.EMPTY);
            contentRevision.incrementAndGet();
        }

        @Override
        public int getSlots() {
            return WAREHOUSE_SLOTS;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return slot >= 0 && slot < stacks.length ? stacks[slot] : ItemStack.EMPTY;
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            if (slot >= 0 && slot < stacks.length) {
                stacks[slot] = stack;
                contentRevision.incrementAndGet();
            }
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return PatternDetailsHelper.isEncodedPattern(stack);
        }
    }

    private static final class PortPatternSlot extends ItemHandlerSlot {
        private final int patternIndex;
        private final IntSupplier capacity;
        private boolean clientActive;

        private PortPatternSlot(IItemHandlerModifiable handler, int patternIndex,
                IntSupplier capacity, boolean active) {
            super(handler, patternIndex);
            this.patternIndex = patternIndex;
            this.capacity = capacity;
            this.clientActive = active;
        }

        void setClientActive(boolean active) {
            this.clientActive = active;
        }

        @Override
        public boolean isActive() {
            return clientActive;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return patternIndex < capacity.getAsInt()
                    && PatternDetailsHelper.isEncodedPattern(stack)
                    && super.mayPlace(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return 1;
        }
    }

    /** Client-only search, scrolling, and visible-window layout, never loaded on a dedicated server. */
    private static final class ClientView {
        private static final int MATCH_HIGHLIGHT = 0x8A00FF00;
        private static final int NON_MATCH_HIGHLIGHT = 0x6A000000;
        private static final LdlibStyleSprite ATLAS = new LdlibStyleSprite(TEXTURE, 256, 256);

        private final List<PortPatternSlot> patternSlots;
        private final List<ItemSlot> patternElements;
        private final ClientPatternHandler clientHandler;
        private final AtomicLong contentRevision;
        private final AtomicInteger selectedWarehouse;
        private final int[][] capacitiesHolder;
        private final com.moakiee.ae2lt.ui.SyncedValue<Tag> warehouseSync;
        private final TextField searchField;
        private final Scroller scroller;

        private final List<Integer> filteredRows = new ArrayList<>();
        private final Set<Integer> matchingPatternSlots = new HashSet<>();
        private final Map<String, Boolean> nameMatchCache = new HashMap<>();
        private final List<Integer> visiblePatternIndices = new ArrayList<>(COLUMNS * VISIBLE_ROWS);
        private long lastPatternContentRevision = -1L;
        private int lastSyncedSelected = -1;
        private int[] lastSyncedCapacities = new int[0];
        private boolean initialFocusApplied;

        private ClientView(MachineUiBuilder ui, UIElement scrollRegion, UIElement prevArrow, UIElement nextArrow,
                List<PortPatternSlot> patternSlots, List<ItemSlot> patternElements,
                ClientPatternHandler clientHandler, AtomicLong contentRevision,
                AtomicInteger selectedWarehouse, int[][] capacitiesHolder,
                com.moakiee.ae2lt.ui.SyncedValue<Tag> warehouseSync) {
            this.patternSlots = patternSlots;
            this.patternElements = patternElements;
            this.clientHandler = clientHandler;
            this.contentRevision = contentRevision;
            this.selectedWarehouse = selectedWarehouse;
            this.capacitiesHolder = capacitiesHolder;
            this.warehouseSync = warehouseSync;

            searchField = createSearchField();
            for (int i = 0; i < patternElements.size(); i++) {
                int slotIndex = i;
                patternElements.get(i).style(s -> s.background(
                        (graphics, mx, my, x, y, w, h, ticks) -> {
                            if (searchField.getValue().isBlank()) return;
                            int color = matchingPatternSlots.contains(slotIndex)
                                    ? MATCH_HIGHLIGHT : NON_MATCH_HIGHLIGHT;
                            int left = Math.round(x);
                            int top = Math.round(y);
                            graphics.fill(left, top, left + SLOT_SIZE, top + SLOT_SIZE, color);
                        }));
            }

            scroller = LdlibScreens.thumbScroller(
                    ATLAS.slice(HANDLE_U_NORMAL, HANDLE_V, SCROLLBAR_WIDTH, HANDLE_HEIGHT),
                    ATLAS.slice(HANDLE_U_HOVERED, HANDLE_V, SCROLLBAR_WIDTH, HANDLE_HEIGHT),
                    HANDLE_HEIGHT, SCROLLBAR_HEIGHT);
            scroller.setClampNormalizedValue(value -> {
                int max = maxScrollRow();
                return max == 0 ? 0.0F : Mth.clamp(Math.round(value * max), 0, max) / (float) max;
            });
            scroller.setOnValueChanged(value -> syncVisibleWindow());
            scrollRegion.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
                if (event.deltaY != 0) {
                    setScrollRow(scrollRow() - (int) Math.signum(event.deltaY));
                    event.stopPropagation();
                }
            }, true);
            scrollRegion.addChild(LdlibScreens.at(scroller.setId("scrollbar"),
                    SCROLLBAR_X - PATTERN_AREA_X, SCROLLBAR_Y - PATTERN_AREA_Y, SCROLLBAR_WIDTH, SCROLLBAR_HEIGHT));

            ui.place(searchField.setId("search"), SEARCH_X, SEARCH_Y, SEARCH_WIDTH, SEARCH_HEIGHT);

            decorateArrow(prevArrow, -1);
            decorateArrow(nextArrow, 1);

            var warehouseLabel = new UIElement().setAllowHitTest(false).style(s -> s.background(
                    (graphics, mx, my, x, y, w, h, ticks) -> {
                        var font = Minecraft.getInstance().font;
                        var text = Component.translatable("ae2lt.gui.matrix_port.warehouse",
                                selectedWarehouse.get() + 1, capacitiesHolder[0].length);
                        LDLibFonts.drawText(graphics, font, text.getVisualOrderText(),
                                (int) x, (int) y, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR), false);
                    }));
            ui.place(warehouseLabel, 19, 7, 44, 9);

            ui.onFrame(this::onFrame);
        }

        private void decorateArrow(UIElement arrow, int direction) {
            arrow.setAllowHitTest(true);
            arrow.style(s -> s.background((graphics, mx, my, x, y, w, h, ticks) ->
                    LdlibText.drawString(graphics, Minecraft.getInstance().font, direction < 0 ? "<" : ">",
                            (int) x + (direction < 0 ? 2 : 4), (int) y + 2,
                            AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR), false)));
            arrow.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0) {
                    int next = selectedWarehouse.get() + direction;
                    if (next >= 0 && next < capacitiesHolder[0].length) {
                        selectedWarehouse.set(next);
                        lastSyncedSelected = next;
                        clientHandler.clear();
                        searchField.setText("", false);
                        refreshList(true);
                    }
                }
            });
        }

        private TextField createSearchField() {
            var field = new TextField() {
                @Override
                public Font getFont() {
                    return Minecraft.getInstance().font;
                }
            }.setAnyString();
            var hint = GuiText.SearchPlaceholder.text().copy()
                    .withColor(AE2GuiPalette.color(PaletteColor.TEXTFIELD_PLACEHOLDER) & 0xFFFFFF);
            field.layout(l -> l.paddingAll(0).paddingBottom(SEARCH_HEIGHT - 9));
            field.style(s -> s.background(IGuiTexture.EMPTY));
            field.textFieldStyle(s -> s.textColor(AE2GuiPalette.color(PaletteColor.TEXTFIELD_TEXT))
                    .textShadow(true).focusOverlay(IGuiTexture.EMPTY).placeholder(hint));
            field.addEventListener(UIEvents.FOCUS_IN,
                    event -> field.textFieldStyle(s -> s.placeholder(Component.empty())));
            field.addEventListener(UIEvents.FOCUS_OUT,
                    event -> field.textFieldStyle(s -> s.placeholder(hint)));
            field.setTextValidator(value -> value.length() <= 64);
            field.setTextResponder(ignored -> refreshList(true));
            field.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 1) field.setText("");
            });
            return field;
        }

        private void onFrame() {
            if (!initialFocusApplied) {
                initialFocusApplied = true;
                searchField.focus();
            }
            boolean stateChanged = false;
            Tag raw = warehouseSync.get();
            if (raw instanceof CompoundTag tag && !tag.isEmpty()) {
                int syncedSelected = tag.getInt("selected");
                int[] syncedCaps = tag.getIntArray("capacities");
                if (!Arrays.equals(syncedCaps, lastSyncedCapacities)) {
                    lastSyncedCapacities = syncedCaps;
                    capacitiesHolder[0] = syncedCaps;
                    stateChanged = true;
                }
                if (syncedSelected != lastSyncedSelected) {
                    lastSyncedSelected = syncedSelected;
                    selectedWarehouse.set(syncedSelected);
                    stateChanged = true;
                }
            }
            if (stateChanged) {
                refreshList(true);
            } else if (!searchField.getValue().isBlank()) {
                long revision = contentRevision.get();
                if (revision != lastPatternContentRevision) {
                    refreshList(false);
                }
            }
        }

        private int selectedCapacity() {
            int idx = selectedWarehouse.get();
            int[] caps = capacitiesHolder[0];
            return idx >= 0 && idx < caps.length ? caps[idx] : 0;
        }

        private void refreshList(boolean resetScroll) {
            int firstVisibleRow = resetScroll ? 0 : scrollRow();
            filteredRows.clear();
            matchingPatternSlots.clear();
            nameMatchCache.clear();

            List<String> searchTokens = tokenize(searchField.getValue());
            int rowCount = (selectedCapacity() + COLUMNS - 1) / COLUMNS;
            for (int row = 0; row < rowCount; row++) {
                if (searchTokens.isEmpty() || rowMatches(row, searchTokens)) {
                    filteredRows.add(row);
                }
            }

            LdlibScreens.syncRowThumb(scroller, firstVisibleRow, maxScrollRow());
            syncVisibleWindow();
            lastPatternContentRevision = contentRevision.get();
        }

        private boolean rowMatches(int row, List<String> searchTokens) {
            boolean matches = false;
            int firstSlot = row * COLUMNS;
            int lastSlot = Math.min(firstSlot + COLUMNS, selectedCapacity());
            for (int slotIndex = firstSlot; slotIndex < lastSlot; slotIndex++) {
                ItemStack stack = clientHandler.getStackInSlot(slotIndex);
                if (patternMatches(stack, searchTokens)) {
                    matchingPatternSlots.add(slotIndex);
                    matches = true;
                }
            }
            return matches;
        }

        private boolean patternMatches(ItemStack patternStack, List<String> searchTokens) {
            var level = Minecraft.getInstance().level;
            if (patternStack.isEmpty() || level == null) return false;
            final IPatternDetails details;
            try {
                details = PatternDetailsHelper.decodePattern(patternStack, level);
            } catch (RuntimeException ignored) {
                return false;
            }
            if (details == null) return false;
            for (var output : details.getOutputs()) {
                if (output != null && nameMatches(output.what().getDisplayName().getString(), searchTokens)) {
                    return true;
                }
            }
            for (var input : details.getInputs()) {
                if (input == null) continue;
                var possibleInputs = input.getPossibleInputs();
                if (possibleInputs.length > 0 && possibleInputs[0] != null
                        && nameMatches(possibleInputs[0].what().getDisplayName().getString(), searchTokens)) {
                    return true;
                }
            }
            return false;
        }

        private boolean nameMatches(String displayName, List<String> searchTokens) {
            return nameMatchCache.computeIfAbsent(displayName, name -> {
                if (compareTokens(searchTokens, tokenize(name))) return true;
                String compactQuery = String.join("", searchTokens);
                return JecSearchCompat.contains(name.toLowerCase(Locale.ROOT), compactQuery);
            });
        }

        private static List<String> tokenize(String text) {
            if (text == null || text.isBlank()) return List.of();
            var tokens = new ArrayList<String>();
            for (String token : text.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
                if (!token.isBlank()) tokens.add(token);
            }
            return tokens;
        }

        private static boolean compareTokens(List<String> filter, List<String> target) {
            int start = 0;
            while (start <= target.size() - filter.size()) {
                int targetIndex = start;
                int filterIndex = 0;
                while (targetIndex < target.size() && filterIndex < filter.size()) {
                    if (target.get(targetIndex).contains(filter.get(filterIndex))) filterIndex++;
                    targetIndex++;
                }
                if (filterIndex >= filter.size()) return true;
                start++;
            }
            return false;
        }

        private void updateVisibleSlots(int scrollRow) {
            for (int index : visiblePatternIndices) {
                var slot = patternSlots.get(index);
                slot.setClientActive(false);
                slot.x = OFFSCREEN_SLOT;
                slot.y = OFFSCREEN_SLOT;
                patternElements.get(index).setDisplay(false);
            }
            visiblePatternIndices.clear();

            int visibleRows = Math.min(VISIBLE_ROWS, Math.max(0, filteredRows.size() - scrollRow));
            for (int visibleRow = 0; visibleRow < visibleRows; visibleRow++) {
                int patternRow = filteredRows.get(scrollRow + visibleRow);
                int firstSlot = patternRow * COLUMNS;
                int lastSlot = Math.min(firstSlot + COLUMNS, selectedCapacity());
                for (int slotIndex = firstSlot; slotIndex < lastSlot; slotIndex++) {
                    int column = slotIndex - firstSlot;
                    int guiX = PATTERN_X + column * SLOT_SPACING;
                    int guiY = PATTERN_Y + visibleRow * SLOT_SPACING;
                    var slot = patternSlots.get(slotIndex);
                    slot.x = guiX;
                    slot.y = guiY;
                    slot.setClientActive(true);
                    var element = patternElements.get(slotIndex);
                    element.layout(l -> l.left(guiX - PATTERN_AREA_X).top(guiY - PATTERN_AREA_Y));
                    element.setDisplay(true);
                    visiblePatternIndices.add(slotIndex);
                }
            }
        }

        private int scrollRow() {
            return Math.round(scroller.getNormalizedValue() * maxScrollRow());
        }

        private void syncVisibleWindow() {
            int row = scrollRow();
            int max = maxScrollRow();
            int thumbY = max == 0 ? 0 : Math.round((float) row / max * (SCROLLBAR_HEIGHT - HANDLE_HEIGHT));
            LdlibScreens.positionThumbPixels(scroller, thumbY, HANDLE_HEIGHT);
            updateVisibleSlots(row);
        }

        private void setScrollRow(int value) {
            int max = maxScrollRow();
            scroller.setNormalizedValue(max == 0 ? 0.0F : value / (float) max, true);
        }

        private int maxScrollRow() {
            return Math.max(0, filteredRows.size() - VISIBLE_ROWS);
        }
    }
}
