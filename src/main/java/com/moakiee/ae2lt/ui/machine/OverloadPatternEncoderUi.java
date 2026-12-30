package com.moakiee.ae2lt.ui.machine;

import static com.moakiee.ae2lt.client.ldlib.LdlibScreens.at;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern;
import appeng.client.gui.style.PaletteColor;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.item.OverloadPatternItem;
import com.moakiee.ae2lt.overload.pattern.PatternConversionService;
import com.moakiee.ae2lt.overload.runtime.model.MatchMode;
import com.moakiee.ae2lt.overload.runtime.pattern.Ae2PlainPatternResolver;
import com.moakiee.ae2lt.overload.runtime.pattern.EditableOverloadPatternState;
import com.moakiee.ae2lt.overload.runtime.pattern.OverloadPatternEditState;
import com.moakiee.ae2lt.overload.runtime.pattern.ParsedPatternDefinition;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.SyncedValue;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Native LDLib held-item GUI for editing per-slot overload pattern match modes. */
public final class OverloadPatternEncoderUi {
    public static final int GUI_WIDTH = 176;
    public static final int GUI_HEIGHT = 191;
    public static final int SOURCE_X = 17;
    public static final int SOURCE_Y = 21;
    public static final int RESULT_X = 17;
    public static final int RESULT_Y = 69;
    public static final int PLAYER_INV_X = 8;
    public static final int PLAYER_INV_Y = 107;
    public static final int HOTBAR_Y = 165;
    public static final int MAX_INPUT_SLOTS = 18;
    public static final int MAX_OUTPUT_SLOTS = 18;

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/ae2lt_pattern_encoder.png");
    private static final ResourceLocation CHECKBOX_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "ae2", "textures/guis/checkbox.png");
    private static final WeakHashMap<ModularUI, Client> CLIENT_VIEWS = new WeakHashMap<>();

    public record Entry(boolean input, int slotIndex, MatchMode mode, ItemStack stack) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Entry that
                    && input == that.input
                    && slotIndex == that.slotIndex
                    && mode == that.mode
                    && ItemStack.matches(stack, that.stack);
        }

        @Override
        public int hashCode() {
            return Boolean.hashCode(input) * 31 * 31 + slotIndex * 31 + mode.hashCode();
        }
    }

    private OverloadPatternEncoderUi() {
    }

    public static ModularUI create(Player player) {
        var registries = player.level().registryAccess();
        var ui = new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT)
                .background(TEXTURE, 256, 256, 0, 0);
        var session = new Session(player, registries, ui.isClient());

        ui.placeSlot(SOURCE_X, SOURCE_Y, new Slot(new InventoryContainerAdapter(session.sourceInventory), 0, 0, 0) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !stack.isEmpty() && PatternDetailsHelper.isEncodedPattern(stack)
                        && session.tryResolveEditableSource(stack) != null;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        }, false).slotStyle(s -> s.quickMovePriority(1));

        ui.placeSlot(RESULT_X, RESULT_Y, new Slot(new InventoryContainerAdapter(session.resultInventory), 0, 0, 0) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public void onTake(Player p, ItemStack stack) {
                super.onTake(p, stack);
                session.consumeSourcePattern();
            }

            @Override
            public void setByPlayer(ItemStack stack) {
                boolean hadItem = !getItem().isEmpty();
                super.setByPlayer(stack);
                if (hadItem && stack.isEmpty()) {
                    session.consumeSourcePattern();
                }
            }
        }, false).slotStyle(s -> s.acceptQuickMove(false));

        ui.playerInventory(PLAYER_INV_X, PLAYER_INV_Y, HOTBAR_Y);

        ui.onServerLifecycle(session::serverTick, () -> returnInventory(player, session.sourceInventory));

        var syncedEntries = ui.syncTag(session::writeEntries);

        ui.root().onMessage("toggle", data -> {
            if (ui.isClient()) return;
            if (data.getBoolean("input")) {
                session.toggleInputMode(data.getInt("slot"));
            } else {
                session.toggleOutputMode(data.getInt("slot"));
            }
        });

        Client clientView = null;
        if (ui.isClient()) {
            clientView = new Client(ui, registries, syncedEntries);
        }
        var modular = ui.build();
        if (clientView != null) {
            synchronized (CLIENT_VIEWS) {
                CLIENT_VIEWS.put(modular, clientView);
            }
        }
        return modular;
    }

    public static int clientScrollOffset(ModularUI ui) {
        synchronized (CLIENT_VIEWS) {
            var view = CLIENT_VIEWS.get(ui);
            return view == null ? 0 : view.currentScroll();
        }
    }

    public static List<Entry> clientEntries(ModularUI ui) {
        synchronized (CLIENT_VIEWS) {
            var view = CLIENT_VIEWS.get(ui);
            return view == null ? List.of() : view.entries;
        }
    }

    private static void returnInventory(Player player, AppEngInternalInventory inventory) {
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.extractItem(slot, Integer.MAX_VALUE, false);
            if (stack.isEmpty()) continue;
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
    }

    private static final class Session {
        private final Player player;
        private final HolderLookup.Provider registries;
        private final boolean clientSide;
        private final PatternConversionService conversionService = new PatternConversionService();
        private final AppEngInternalInventory sourceInventory;
        private final AppEngInternalInventory resultInventory = new AppEngInternalInventory(null, 1, 1);
        private OverloadPatternEditState editState = OverloadPatternEditState.empty();
        private @Nullable ParsedPatternDefinition parsedSource;
        private boolean sourceDirty = true;

        private Session(Player player, HolderLookup.Provider registries, boolean clientSide) {
            this.player = player;
            this.registries = registries;
            this.clientSide = clientSide;
            sourceInventory = new AppEngInternalInventory(new InternalInventoryHost() {
                @Override
                public void saveChangedInventory(AppEngInternalInventory inv) {
                    sourceDirty = true;
                    clearEncodedResult();
                }

                @Override
                public boolean isClientSide() {
                    return clientSide;
                }
            }, 1, 1);
        }

        private void serverTick() {
            if (sourceDirty) {
                reloadFromSource();
            }
            if (parsedSource != null && editState.canEncode() && resultInventory.getStackInSlot(0).isEmpty()) {
                encodeResult();
            }
        }

        private void toggleInputMode(int slotIndex) {
            if (clientSide || parsedSource == null) return;
            editState = editState.toggleInputMode(slotIndex);
            clearEncodedResult();
        }

        private void toggleOutputMode(int slotIndex) {
            if (clientSide || parsedSource == null) return;
            editState = editState.toggleOutputMode(slotIndex);
            clearEncodedResult();
        }

        private void encodeResult() {
            if (clientSide || parsedSource == null || !editState.canEncode()) return;
            var overloadItem = (OverloadPatternItem) ModItems.OVERLOAD_PATTERN.get();
            var stack = conversionService.createOverloadPatternStack(overloadItem, parsedSource, editState);
            resultInventory.setItemDirect(0, stack);
        }

        private void reloadFromSource() {
            sourceDirty = false;
            parsedSource = null;
            clearEncodedResult();
            var sourceStack = sourceInventory.getStackInSlot(0);
            if (sourceStack.isEmpty()) {
                editState = OverloadPatternEditState.empty();
                return;
            }
            var editable = tryResolveEditableSource(sourceStack);
            if (editable == null) {
                editState = OverloadPatternEditState.empty();
                return;
            }
            parsedSource = editable.parsedPattern();
            editState = conversionService.createEditState(
                    editable.parsedPattern(),
                    editable.encodedPattern(),
                    sourceStack.getItem() instanceof OverloadPatternItem);
        }

        private @Nullable EditableOverloadPatternState tryResolveEditableSource(ItemStack sourceStack) {
            if (sourceStack.isEmpty()) return null;
            try {
                var plainSource = tryResolvePlainSourceStack(sourceStack);
                if (plainSource == null) return null;
                var plainDetails = PatternDetailsHelper.decodePattern(plainSource, player.level());
                if (plainDetails == null || plainDetails instanceof IMolecularAssemblerSupportedPattern) {
                    return null;
                }
                var resolver = new Ae2PlainPatternResolver(player.level());
                return conversionService.resolveEditableSource(sourceStack, resolver, registries).orElse(null);
            } catch (RuntimeException ignored) {
                return null;
            }
        }

        private @Nullable ItemStack tryResolvePlainSourceStack(ItemStack sourceStack) {
            if (sourceStack.getItem() instanceof OverloadPatternItem overloadPatternItem) {
                try {
                    var payload = overloadPatternItem.readPayload(sourceStack).orElse(null);
                    return payload != null ? payload.sourcePattern().toItemStack(registries) : null;
                } catch (RuntimeException ignored) {
                    return null;
                }
            }
            return sourceStack;
        }

        private void clearEncodedResult() {
            resultInventory.setItemDirect(0, ItemStack.EMPTY);
        }

        private void consumeSourcePattern() {
            if (clientSide || sourceInventory.getStackInSlot(0).isEmpty()) return;
            sourceInventory.extractItem(0, 1, false);
            sourceDirty = true;
            clearEncodedResult();
        }

        private CompoundTag writeEntries() {
            var tag = new CompoundTag();
            var list = new ListTag();
            if (parsedSource != null) {
                var inputs = editState.inputSlots();
                for (int i = 0; i < Math.min(inputs.size(), MAX_INPUT_SLOTS); i++) {
                    var configured = inputs.get(i);
                    var preview = i < parsedSource.inputs().size()
                            ? parsedSource.inputs().get(i).stack().copyWithCount(1) : ItemStack.EMPTY;
                    list.add(entryTag(true, configured.slotIndex(), configured.matchMode(), preview));
                }
                var outputs = editState.outputSlots();
                for (int i = 0; i < Math.min(outputs.size(), MAX_OUTPUT_SLOTS); i++) {
                    var configured = outputs.get(i);
                    var preview = i < parsedSource.outputs().size()
                            ? parsedSource.outputs().get(i).stack().copyWithCount(1) : ItemStack.EMPTY;
                    list.add(entryTag(false, configured.slotIndex(), configured.matchMode(), preview));
                }
            }
            tag.put("entries", list);
            return tag;
        }

        private CompoundTag entryTag(boolean input, int slotIndex, MatchMode mode, ItemStack preview) {
            var entry = new CompoundTag();
            entry.putBoolean("in", input);
            entry.putInt("idx", slotIndex);
            entry.putInt("mode", mode.ordinal());
            if (!preview.isEmpty()) {
                entry.put("s", preview.save(registries));
            }
            return entry;
        }
    }

    private static final class InventoryContainerAdapter extends SimpleContainer {
        private final AppEngInternalInventory inventory;

        private InventoryContainerAdapter(AppEngInternalInventory inventory) {
            super(inventory.size());
            this.inventory = inventory;
        }

        @Override public int getContainerSize() { return inventory.size(); }
        @Override public boolean isEmpty() {
            for (int i = 0; i < inventory.size(); i++) {
                if (!inventory.getStackInSlot(i).isEmpty()) return false;
            }
            return true;
        }
        @Override public ItemStack getItem(int slot) { return inventory.getStackInSlot(slot); }
        @Override public ItemStack removeItem(int slot, int amount) { return inventory.extractItem(slot, amount, false); }
        @Override public ItemStack removeItemNoUpdate(int slot) { return inventory.extractItem(slot, Integer.MAX_VALUE, false); }
        @Override public void setItem(int slot, ItemStack stack) { inventory.setItemDirect(slot, stack); }
        @Override public void clearContent() {
            for (int i = 0; i < inventory.size(); i++) inventory.setItemDirect(i, ItemStack.EMPTY);
        }
        @Override public boolean stillValid(Player player) { return true; }
    }

    /** Client-only LDLib presentation, never loaded on a dedicated server. */
    private static final class Client {
        private static final Component SCREEN_TITLE = Component.translatable("item.ae2lt.overload_pattern_encoder");
        private static final LdlibStyleSprite ATLAS = new LdlibStyleSprite(TEXTURE, 256, 256);
        private static final LdlibStyleSprite CHECKBOX_ATLAS = new LdlibStyleSprite(CHECKBOX_TEXTURE, 64, 64);

        private static final int PANEL_X = 43;
        private static final int PANEL_Y = 17;
        private static final int PANEL_WIDTH = 125;
        private static final int PANEL_HEIGHT = 75;
        private static final int TRACK_X = 45;
        private static final int TRACK_Y = 21;
        private static final int TRACK_HEIGHT = 69;
        private static final int SLIDER_WIDTH = 7;
        private static final int SLIDER_HEIGHT = 15;
        private static final int SLOT_SIZE = 18;
        private static final int ENTRY_TOP = PANEL_Y + 6;
        private static final int ENTRY_SLOT_X = 60;
        private static final int ENTRY_TEXT_X = 90;
        private static final int ENTRY_SWITCH_X = 138;
        private static final int ENTRY_ROW_HEIGHT = 22;
        private static final int ENTRY_SWITCH_WIDTH = 22;
        private static final int ENTRY_SWITCH_HEIGHT = 12;
        private static final int ENTRY_SWITCH_Y = 3;
        private static final int VISIBLE_ROWS = 3;

        private static final IGuiTexture SLOT_BACKGROUND = nativeSprite(ATLAS, 177, 0, SLOT_SIZE, SLOT_SIZE);
        private static final IGuiTexture SLIDER = nativeSprite(ATLAS, 177, 29, SLIDER_WIDTH, SLIDER_HEIGHT);
        private static final IGuiTexture SWITCH_STRICT = nativeSprite(
                CHECKBOX_ATLAS, 0, 28, ENTRY_SWITCH_WIDTH, ENTRY_SWITCH_HEIGHT);
        private static final IGuiTexture SWITCH_ID_ONLY = nativeSprite(
                CHECKBOX_ATLAS, 0, 40, ENTRY_SWITCH_WIDTH, ENTRY_SWITCH_HEIGHT);

        private final MachineUiBuilder ui;
        private final HolderLookup.Provider registries;
        private final SyncedValue<Tag> syncedEntries;
        private final Label titleLabel;
        private final Label inventoryLabel;
        private final VirtualScrollerView<Entry> entryList;
        private final Scroller scroller;
        private List<Entry> entries = List.of();
        private Tag lastTag;

        private Client(MachineUiBuilder ui, HolderLookup.Provider registries, SyncedValue<Tag> syncedEntries) {
            this.ui = ui;
            this.registries = registries;
            this.syncedEntries = syncedEntries;

            int paletteColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            titleLabel = LdlibScreens.label(SCREEN_TITLE, paletteColor);
            titleLabel.setAllowHitTest(false);
            titleLabel.textStyle(s -> s.textWrap(TextWrap.NONE));
            inventoryLabel = LdlibScreens.label(Component.translatable("container.inventory"), paletteColor);
            inventoryLabel.setAllowHitTest(false);
            inventoryLabel.textStyle(s -> s.textWrap(TextWrap.NONE));
            ui.place(titleLabel, 8, 6, GUI_WIDTH - 16, 9);
            ui.place(inventoryLabel, 8, 96, GUI_WIDTH - 16, 9);

            var panel = new UIElement();
            panel.style(s -> s.overflowVisible(false));
            ui.place(panel, PANEL_X, PANEL_Y, PANEL_WIDTH, PANEL_HEIGHT);

            entryList = LdlibScreens.virtualRows(ENTRY_ROW_HEIGHT, EntryRow::new);
            entryList.style(s -> s.overflowVisible(true));
            entryList.verticalContainer.style(s -> s.overflowVisible(true));
            entryList.viewPort(view -> view.style(s -> s.overflowVisible(true)));
            entryList.viewContainer.style(s -> s.overflowVisible(true));
            panel.addChild(at(entryList, 0, ENTRY_TOP - PANEL_Y, PANEL_WIDTH, VISIBLE_ROWS * ENTRY_ROW_HEIGHT));

            panel.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
                if (maxScrollOffset() > 0) {
                    setScroll(currentScroll() - (int) Math.signum(event.deltaY));
                    event.stopPropagation();
                }
            });

            scroller = LdlibScreens.thumbScroller(SLIDER, SLIDER, SLIDER_HEIGHT, TRACK_HEIGHT);
            scroller.setId("encoderScrollbar");
            scroller.setOnValueChanged(value -> setScroll(Math.round(value * maxScrollOffset())));
            panel.addChild(at(scroller, TRACK_X - 1 - PANEL_X, TRACK_Y - PANEL_Y, SLIDER_WIDTH, TRACK_HEIGHT));

            ui.onFrame(this::refresh);
        }

        private void refresh() {
            int paletteColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            titleLabel.textStyle(s -> s.textColor(paletteColor));
            inventoryLabel.textStyle(s -> s.textColor(paletteColor));
            Tag raw = syncedEntries.get();
            if (raw != null && !raw.equals(lastTag)) {
                lastTag = raw.copy();
                int row = currentScroll();
                var updated = readEntries(raw);
                if (!updated.equals(entries)) {
                    entries = List.copyOf(updated);
                    entryList.setItems(entries);
                }
                setScroll(row);
            }
        }

        private List<Entry> readEntries(Tag raw) {
            if (!(raw instanceof CompoundTag tag)) return List.of();
            var list = tag.getList("entries", Tag.TAG_COMPOUND);
            var modes = MatchMode.values();
            var result = new ArrayList<Entry>(list.size());
            for (int i = 0; i < list.size(); i++) {
                var e = list.getCompound(i);
                int modeIndex = Math.clamp(e.getInt("mode"), 0, modes.length - 1);
                var stack = e.contains("s") ? ItemStack.parseOptional(registries, e.getCompound("s")) : ItemStack.EMPTY;
                result.add(new Entry(e.getBoolean("in"), e.getInt("idx"), modes[modeIndex], stack));
            }
            return result;
        }

        private int currentScroll() {
            return Math.round(scroller.getNormalizedValue() * maxScrollOffset());
        }

        private void setScroll(int offset) {
            int max = maxScrollOffset();
            int row = Mth.clamp(offset, 0, max);
            LdlibScreens.syncRowThumb(scroller, row, max);
            LdlibScreens.positionThumbPixels(scroller,
                    max <= 0 ? 0 : Math.round(row / (float) max * (TRACK_HEIGHT - SLIDER_HEIGHT)),
                    SLIDER_HEIGHT);
            LdlibScreens.scrollVirtualRows(entryList, row, max);
        }

        private int maxScrollOffset() {
            return Math.max(0, entries.size() - VISIBLE_ROWS);
        }

        private static IGuiTexture nativeSprite(LdlibStyleSprite atlas, int u, int v, int width, int height) {
            return (graphics, mouseX, mouseY, x, y, boxWidth, boxHeight, ticks) ->
                    atlas.draw(graphics, (int) x, (int) y, u, v, width, height);
        }

        private final class EntryRow extends UIElement {
            private EntryRow(Entry entry) {
                layout(l -> l.widthPercent(100).height(ENTRY_ROW_HEIGHT));

                var preview = LdlibScreens.itemTooltip(new UIElement().style(s -> s.background(SLOT_BACKGROUND)),
                        entry::stack);
                var icon = new UIElement().setAllowHitTest(false)
                        .style(s -> s.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                            graphics.renderItem(entry.stack(), (int) x, (int) y);
                            graphics.renderItemDecorations(Minecraft.getInstance().font, entry.stack(), (int) x, (int) y);
                        }));
                preview.addChild(at(icon, 1, 1, 16, 16));

                var text = new UIElement().setAllowHitTest(false).style(s -> s.background(
                        (graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                                LDLibFonts.drawText(graphics, Minecraft.getInstance().font,
                                        Component.translatable(entry.input()
                                                ? "ae2lt.gui.overload_pattern_encoder.entry.input"
                                                : "ae2lt.gui.overload_pattern_encoder.entry.output")
                                                .getVisualOrderText(),
                                        x, y, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR), false)));

                var modeSwitch = LdlibScreens.tooltip(new UIElement().style(s -> s.background(
                        entry.mode().ignoresComponents() ? SWITCH_ID_ONLY : SWITCH_STRICT)),
                        () -> List.of(Component.translatable(entry.mode() == MatchMode.ID_ONLY
                                ? "ae2lt.gui.overload_pattern_encoder.mode.id_only"
                                : "ae2lt.gui.overload_pattern_encoder.mode.strict")));
                modeSwitch.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                    if (event.button == 0) {
                        var data = new CompoundTag();
                        data.putBoolean("input", entry.input());
                        data.putInt("slot", entry.slotIndex());
                        ui.root().sendMessage("toggle", data);
                        event.stopPropagation();
                    }
                });

                addChildren(at(preview, ENTRY_SLOT_X - PANEL_X, 0, SLOT_SIZE, SLOT_SIZE),
                        at(text, ENTRY_TEXT_X - PANEL_X, 5, ENTRY_SWITCH_X - ENTRY_TEXT_X, 9),
                        at(modeSwitch, ENTRY_SWITCH_X - PANEL_X, ENTRY_SWITCH_Y,
                                ENTRY_SWITCH_WIDTH, ENTRY_SWITCH_HEIGHT));
            }
        }
    }
}
