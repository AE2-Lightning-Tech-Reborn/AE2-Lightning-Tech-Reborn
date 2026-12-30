package com.moakiee.ae2lt.ui.machine;

import appeng.api.behaviors.ContainerItemStrategies;
import appeng.api.config.FuzzyMode;
import appeng.api.config.Settings;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.upgrades.Upgrades;
import appeng.core.definitions.AEItems;
import appeng.core.localization.ButtonToolTips;
import appeng.menu.slot.FakeSlot;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibMachineButtons;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.item.ImportFilter;
import com.moakiee.ae2lt.logic.interfaces.OverloadedInterfaceLogic;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.ui.NativeInterfaceSettings;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.moakiee.ae2lt.ui.NativeProxiedStorageSlot;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeInterfaceClient;
import com.moakiee.ae2lt.ui.NativeMachineButtons;
import com.moakiee.ae2lt.ui.NativeSettings;
import com.moakiee.ae2lt.ui.SyncedValue;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The Overloaded Interface GUI on LDLib's native menu; layout comes from
 * {@code /screens/overloaded_interface.json}. Each of the 36 configuration cells is a ghost slot driven by AE2's
 * own {@link FakeSlot} (so clicks set, grow and clear the filter exactly as before), and each of the 36 storage
 * cells below is the ME-terminal-style proxy view bound to {@link NativeProxiedStorageSlot}. Eighteen
 * cells of each kind are shown per page. Amount and priority editors share this same native menu.
 */
public final class OverloadedInterfaceUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath("ae2",
            "textures/guis/ex_interface.png");
    /** The style's slot rows: two rows of nine per page, configuration above storage. */
    private static final String[] CONFIG_ROWS = {"OL_1", "OL_3", "OL_5", "OL_7"};
    private static final String[] STORAGE_ROWS = {"OL_2", "OL_4", "OL_6", "OL_8"};
    /** Element ids of the cells, followed by the cell index; the client probe clicks them by id. */
    public static final String CONFIG_CELL_ID = "ae2lt_interface_config_";
    public static final String STORAGE_CELL_ID = "ae2lt_interface_storage_";
    public static final String AMOUNT_BUTTON_ID = "ae2lt_interface_amount_";
    private static final int SLOTS_PER_PAGE = 18;
    private static final int COLUMNS = 9;
    private static final int CELL_SPACING = 18;
    /** The style's cell origin and the two row tops (see overloaded_interface.json). */
    private static final int CELLS_LEFT = 8;
    private static final int[] CONFIG_ROW_TOPS = {53, 113};
    private static final int[] AMOUNT_ROW_TOPS = {35, 95};
    private static final int PAGE_INDICATOR_Y = 18;

    private OverloadedInterfaceUi() {
    }

    public static ModularUI create(OverloadedInterfaceBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 253)
                .outlinedSlotHover()
                .style("/screens/overloaded_interface.json")
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var logic = (OverloadedInterfaceLogic) host.getInterfaceLogic();
        var config = logic.getConfig();
        var proxy = logic.getProxiedStorage();
        int cellCount = Math.min(config.size(), OverloadedInterfaceBlockEntity.SLOT_COUNT);
        int totalPages = Math.max(1, (config.size() + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE);
        var registries = player.level().registryAccess();

        var page = ui.syncInt(() -> Math.max(0, Math.min(host.getLastViewedPage(), totalPages - 1)));
        var interfaceMode = ui.syncInt(() -> host.getInterfaceMode().ordinal());
        var exportMode = ui.syncInt(() -> host.getExportMode().ordinal());
        var importMode = ui.syncInt(() -> host.getImportMode().ordinal());
        var ioSpeed = ui.syncInt(() -> host.getIOSpeedMode().ordinal());
        var unlimited = ui.syncLong(() -> {
            long bits = 0;
            for (int i = 0; i < OverloadedInterfaceBlockEntity.SLOT_COUNT; i++) {
                if (host.isSlotUnlimited(i)) {
                    bits |= 1L << i;
                }
            }
            return bits;
        });
        var fuzzy = ui.syncInt(() -> host.getConfigManager().getSetting(Settings.FUZZY_MODE).ordinal());
        var fuzzyCard = ui.syncBoolean(() -> host.getUpgrades().isInstalled(AEItems.FUZZY_CARD));
        var vacuumState = ui.syncLong(() -> host.vacuum.status(host.hasVacuum(),
                host.vacuumAllows(com.moakiee.ae2lt.registry.LiquidExperience.key())));
        var cells = ui.syncTag(() -> cellsTag(config, proxy, cellCount, registries));
        var parsed = new ParsedCells(cellCount, registries);
        var settings = new NativeInterfaceSettings(ui, host);
        if (!ui.isClient()) {
            ui.root().onMessage("vacuum", data -> {
                if (!player.isSpectator() && host.vacuum.action(data.getInt("action"))) {
                    host.saveChanges();
                    host.markForUpdate();
                }
            });
        }

        // Left column, in the order the AE2 screen had it.
        var vacuumButton = ui.toolbarButton(() -> new ItemStackTexture(new ItemStack(ModItems.VACUUM_CARD.get())),
                () -> false, backwards -> { },
                () -> List.of(Component.translatable("item.ae2lt.vacuum_card")),
                () -> true);
        if (ui.isClient()) {
            NativeInterfaceClient.attachVacuumPanel(vacuumButton, player, ui.root(), vacuumState::get);
        }
        NativeMachineButtons.frequency(ui, player, host);
        ui.toolbarButton(() -> LdlibAe2Icons.texture(LdlibMachineButtons.fuzzyIcon(fuzzyMode(fuzzy.get()))),
                () -> false, backwards -> NativeSettings.cycle(host.getConfigManager(), Settings.FUZZY_MODE, backwards),
                () -> List.of(ButtonToolTips.FuzzyMode.text(),
                        LdlibMachineButtons.fuzzyDescription(fuzzyMode(fuzzy.get())).text()), fuzzyCard::get);
        ui.toolbarButton(() -> LdlibToolbarButton.glyph("page_navigation"), () -> false,
                backwards -> {
                    if (!settings.isOpen()) turnPage(host, totalPages, backwards);
                },
                () -> List.of(Component.translatable("ae2lt.gui.page.next_left_click"),
                Component.translatable("ae2lt.gui.page.previous_right_click")), () -> totalPages > 1)
                .setId("interfacePage");
        ui.toolbarButton(() -> LdlibToolbarButton.glyph(interfaceMode.get() == 1 ? "wireless_mode" : "wired_mode"),
                () -> false, backwards -> host.setInterfaceMode(next(
                        OverloadedInterfaceBlockEntity.InterfaceMode.values(), host.getInterfaceMode().ordinal())),
                () -> interfaceMode.get() == 1
                        ? List.of(Component.translatable("ae2lt.gui.interface_mode.wireless"))
                        : List.of(Component.translatable("ae2lt.gui.interface_mode.normal"),
                                Component.translatable("ae2lt.gui.interface_mode.normal_hint"),
                                Component.translatable("ae2lt.gui.interface_mode.normal_wrench")),
                () -> true).setId("interfaceMode");
        ui.toolbarButton(() -> LdlibToolbarButton.glyph(
                        exportMode.get() == OverloadedInterfaceBlockEntity.ExportMode.AUTO.ordinal()
                                ? "auto_export_on" : "auto_export_off"),
                () -> false, backwards -> host.setExportMode(next(
                        OverloadedInterfaceBlockEntity.ExportMode.values(), host.getExportMode().ordinal())),
                () -> List.of(Component.translatable(
                        exportMode.get() == OverloadedInterfaceBlockEntity.ExportMode.AUTO.ordinal()
                                ? "ae2lt.gui.export_mode.auto" : "ae2lt.gui.export_mode.off")),
                () -> true);
        var importGlyphs = new String[] {"auto_input_off", "auto_input_on", "auto_input_ejection"};
        var importLines = new String[] {"ae2lt.gui.import_mode.off", "ae2lt.gui.import_mode.auto",
                "ae2lt.gui.import_mode.eject"};
        ui.toolbarButton(() -> LdlibToolbarButton.glyph(importGlyphs[clamp(importMode.get(), importGlyphs.length)]),
                () -> false, backwards -> host.setImportMode(next(
                        OverloadedInterfaceBlockEntity.ImportMode.values(), host.getImportMode().ordinal())),
                () -> List.of(Component.translatable(importLines[clamp(importMode.get(), importLines.length)])),
                () -> true);
        ui.toolbarButton(() -> LdlibToolbarButton.glyph(ioSpeed.get() == 1 ? "speed_fast" : "speed_normal"),
                () -> false, backwards -> host.setIOSpeedMode(next(
                        OverloadedInterfaceBlockEntity.IOSpeedMode.values(), host.getIOSpeedMode().ordinal())),
                () -> List.of(Component.translatable(ioSpeed.get() == 1
                        ? "ae2lt.gui.io_speed.fast" : "ae2lt.gui.io_speed.normal")),
                () -> true);

        // Cells: a ghost configuration cell, its stock amount cog and unlimited mark, and the proxy cell below.
        var fakeSlots = new FakeSlot[cellCount];
        var wrapper = config.createMenuWrapper();
        for (int i = 0; i < cellCount; i++) {
            fakeSlots[i] = new FakeSlot(wrapper, i);
        }
        for (int index = 0; index < cellCount; index++) {
            addCells(ui, host, player, proxy, fakeSlots, page, unlimited, parsed, cells, settings, index);
        }

        // Upgrades and the filter component, as framed slot panels beside the GUI.
        var upgrades = host.getUpgrades();
        ui.upgrades(InternalInventoryHandler.of(upgrades), upgrades.size(), () -> {
            var lines = new java.util.ArrayList<Component>();
            lines.add(appeng.core.localization.GuiText.CompatibleUpgrades.text());
            lines.addAll(Upgrades.getTooltipLinesForMachine(upgrades.getUpgradableItem()));
            return lines;
        });
        ui.slotPanel("overloadedFilter",
                InternalInventoryHandler.withSlotLimit(InternalInventoryHandler.of(host.getFilterInv()), 1), 1,
                slot -> slot.setCanPlace(stack -> !stack.isEmpty()
                        && stack.getItem() instanceof ImportFilter),
                Ae2ltSlotBackgrounds.FILTER_COMPONENT, null, List::of);
        ui.toolbox(false);
        ui.playerInventory();

        // The priority tab opens a native page within this same menu.
        UIElement priority = ui.isClient() ? NativeInterfaceClient.priorityTab() : new UIElement();
        priority.setId("interfacePriority");
        settings.priorityButton(priority);
        ui.widget("openPriority", priority, 20, 20);

        if (ui.isClient()) {
            var indicator = NativeInterfaceClient.pageIndicator(0xFF404040);
            ui.place(indicator, 0, PAGE_INDICATOR_Y, 176, 9);
            ui.onFrame(() -> {
                NativeInterfaceClient.setVisible(indicator, () -> totalPages > 1);
                if (totalPages > 1) {
                    indicator.setText(Component.literal((page.get() + 1) + "/" + totalPages));
                }
            });
        }
        // The mouse wheel turns the main page, as in the AE2 screen.
        if (totalPages > 1) {
            ui.onServerRootEvent(UIEvents.MOUSE_WHEEL, event -> {
                if (!settings.isOpen() && event.deltaY != 0) {
                    turnPage(host, totalPages, event.deltaY > 0);
                }
            });
        }
        return settings.build();
    }

    private static void addCells(MachineUiBuilder ui, OverloadedInterfaceBlockEntity host, Player player,
            OverloadedInterfaceLogic.ProxiedStorageInv proxy, FakeSlot[] fakeSlots, SyncedValue<Integer> page,
            SyncedValue<Long> unlimited, ParsedCells parsed, SyncedValue<Tag> cells, NativeInterfaceSettings settings,
            int index) {
        int cellPage = index / SLOTS_PER_PAGE;
        int row = (index % SLOTS_PER_PAGE) / COLUMNS;
        int column = index % COLUMNS;
        int group = 2 * cellPage + row;

        // The ghost configuration cell.
        var configCell = new UIElement();
        configCell.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if ((event.button == 0 || event.button == 1) && host.getLastViewedPage() == cellPage) {
                configClick(fakeSlots[index], player, event.button);
            }
        });
        configCell.setId(CONFIG_CELL_ID + index);
        ui.placeAtSlot(CONFIG_ROWS[group], column, configCell, 16, 16);

        // One native slot path for mouse clicks, Shift transfer and hotbar keys; stock is still drawn below.
        var storageCell = new ItemSlot().bind(new NativeProxiedStorageSlot(proxy, index,
                () -> page.get() == cellPage));
        storageCell.slotStyle(style -> style.showItemTooltips(false).acceptQuickMove(false)
                .hoverOverlay(IGuiTexture.EMPTY));
        storageCell.setId(STORAGE_CELL_ID + index);
        ui.placeAtSlot(STORAGE_ROWS[group], column, storageCell, 16, 16);

        // The cog opens the native amount page; Shift toggles unlimited instead.
        int cogX = CELLS_LEFT + column * CELL_SPACING;
        var cog = new UIElement();
        settings.amountButton(cog, index, cellPage);
        cog.setId(AMOUNT_BUTTON_ID + index);
        ui.place(cog, cogX, AMOUNT_ROW_TOPS[row], 16, 16);

        if (!ui.isClient()) {
            return;
        }
        NativeInterfaceClient.decorateCell(configCell, () -> parsed.config(cells.get(), index),
                () -> List.of());
        NativeInterfaceClient.decorateCell(storageCell, () -> parsed.storage(cells.get(), index),
                () -> List.of());
        NativeInterfaceClient.decorateAmountButton(cog,
                () -> List.of(Component.translatable("ae2lt.gui.set_amount.tooltip")));
        var mark = NativeInterfaceClient.unlimitedMark();
        ui.place(mark, cogX + 10, CONFIG_ROW_TOPS[row] - 10, NativeInterfaceClient.textWidth("∞") + 1, 9);
        ui.onFrame(() -> {
            boolean onPage = page.get() == cellPage;
            boolean configured = parsed.config(cells.get(), index).key() != null;
            NativeInterfaceClient.setVisible(configCell, () -> onPage);
            NativeInterfaceClient.setVisible(storageCell, () -> onPage);
            NativeInterfaceClient.setVisible(cog, () -> onPage && configured);
            NativeInterfaceClient.setVisible(mark,
                    () -> onPage && configured && (unlimited.get() & (1L << index)) != 0);
        });
    }

    /** AE2's fake slot click rules: left sets or grows the filter, right shrinks it or empties a container. */
    private static void configClick(FakeSlot slot, Player player, int button) {
        ItemStack hand = player.containerMenu.getCarried();
        if (button == 1) {
            var emptying = ContainerItemStrategies.getEmptyingAction(hand);
            if (emptying != null) {
                slot.set(GenericStack.wrapInItemStack(emptying.what(), emptying.maxAmount()));
                return;
            }
            var current = slot.getItem();
            if (!current.isEmpty()) {
                slot.decrease(hand);
            } else if (!hand.isEmpty()) {
                var single = hand.copy();
                single.setCount(1);
                slot.set(single);
            }
        } else {
            slot.increase(hand);
        }
    }

    /** Every cell's key and amount in one tag: {@code config} and {@code storage} lists of {@code k}/{@code a}. */
    private static Tag cellsTag(appeng.util.ConfigInventory config,
            OverloadedInterfaceLogic.ProxiedStorageInv proxy, int count,
            net.minecraft.core.HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        var configured = new ListTag();
        var stored = new ListTag();
        for (int i = 0; i < count; i++) {
            configured.add(entry(config.getKey(i), config.getAmount(i), registries));
            var stack = proxy.getStack(i);
            stored.add(stack == null ? new CompoundTag() : entry(stack.what(), stack.amount(), registries));
        }
        tag.put("config", configured);
        tag.put("storage", stored);
        return tag;
    }

    private static CompoundTag entry(AEKey key, long amount, net.minecraft.core.HolderLookup.Provider registries) {
        var entry = new CompoundTag();
        if (key != null) {
            entry.put("k", key.toTagGeneric(registries));
            entry.putLong("a", amount);
        }
        return entry;
    }

    /** The client's decoded view of the synchronised cells tag, rebuilt only when the tag changes. */
    private static final class ParsedCells {
        private final NativeInterfaceClient.Cell[] config;
        private final NativeInterfaceClient.Cell[] storage;
        private final net.minecraft.core.HolderLookup.Provider registries;
        private Tag last;

        private ParsedCells(int count, net.minecraft.core.HolderLookup.Provider registries) {
            this.config = new NativeInterfaceClient.Cell[count];
            this.storage = new NativeInterfaceClient.Cell[count];
            this.registries = registries;
            java.util.Arrays.fill(config, NativeInterfaceClient.Cell.EMPTY);
            java.util.Arrays.fill(storage, NativeInterfaceClient.Cell.EMPTY);
        }

        NativeInterfaceClient.Cell config(Tag tag, int index) {
            refresh(tag);
            return config[index];
        }

        NativeInterfaceClient.Cell storage(Tag tag, int index) {
            refresh(tag);
            return storage[index];
        }

        private void refresh(Tag tag) {
            if (tag == null || tag.equals(last) || !(tag instanceof CompoundTag compound)) {
                return;
            }
            last = tag.copy();
            decode(compound.getList("config", Tag.TAG_COMPOUND), config);
            decode(compound.getList("storage", Tag.TAG_COMPOUND), storage);
        }

        private void decode(ListTag list, NativeInterfaceClient.Cell[] into) {
            for (int i = 0; i < into.length; i++) {
                var entry = i < list.size() ? list.getCompound(i) : new CompoundTag();
                AEKey key = entry.contains("k") ? AEKey.fromTagGeneric(registries, entry.getCompound("k")) : null;
                into[i] = key == null ? NativeInterfaceClient.Cell.EMPTY
                        : new NativeInterfaceClient.Cell(key, entry.getLong("a"));
            }
        }
    }

    private static FuzzyMode fuzzyMode(int ordinal) {
        var values = FuzzyMode.values();
        return values[clamp(ordinal, values.length)];
    }

    private static void turnPage(OverloadedInterfaceBlockEntity host, int totalPages, boolean backwards) {
        int current = host.getLastViewedPage();
        int next = Math.max(0, Math.min(current + (backwards ? -1 : 1), totalPages - 1));
        if (next != current) {
            host.setLastViewedPage(next);
        }
    }

    private static int clamp(int ordinal, int length) {
        return Math.max(0, Math.min(ordinal, length - 1));
    }

    private static <T> T next(T[] values, int ordinal) {
        return values[(ordinal + 1) % values.length];
    }
}
