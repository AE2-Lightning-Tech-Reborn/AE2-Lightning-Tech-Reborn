package com.moakiee.ae2lt.ui.machine;

import static com.moakiee.ae2lt.client.ldlib.LdlibScreens.at;

import appeng.client.gui.style.PaletteColor;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.FillDirection;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ProgressBar;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.blockentity.workbench.DeviceWorkbenchAdapters;
import com.moakiee.ae2lt.blockentity.workbench.StructuralSlotSpec;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.FittingText;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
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
import net.neoforged.neoforge.items.SlotItemHandler;

/** Native LDLib GUI for the Overload Device Workbench (replaces AE2 menu + container screen). */
public final class OverloadDeviceWorkbenchUi {
    public static final int GUI_WIDTH = 176;
    public static final int GUI_HEIGHT = 245;
    public static final int DEVICE_X = 13;
    public static final int DEVICE_Y = 20;
    public static final int STRUCTURAL_X = 13;
    public static final int STRUCTURAL_Y = 48;
    public static final int INPUT_X = 13;
    public static final int INPUT_Y = 74;
    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 161;
    public static final int HOTBAR_Y = 219;
    public static final int INSTALL_TICKS = 20;

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/overload_workplace_gui.png");
    private static final WeakHashMap<ModularUI, Client> CLIENT_VIEWS = new WeakHashMap<>();

    private OverloadDeviceWorkbenchUi() {
    }

    public static ModularUI create(OverloadDeviceWorkbenchBlockEntity host, Player player) {
        var registries = player.level().registryAccess();
        var ui = new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT)
                .background(TEXTURE, 320, 256, 0, 0);

        var inputContainer = new SimpleContainer(1);
        int[] installProgress = {0};

        var deviceHandler = InternalInventoryHandler.withSlotLimit(
                InternalInventoryHandler.of(host.getDeviceInventory()), 1);
        ui.placeSlot(DEVICE_X, DEVICE_Y, new SlotItemHandler(deviceHandler, 0, 0, 0) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return DeviceWorkbenchAdapters.get(stack).isPresent();
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        }, false).slotStyle(s -> s.quickMovePriority(3));

        var structuralContainer = new StructuralSlotContainer(host, registries);
        ui.placeSlot(STRUCTURAL_X, STRUCTURAL_Y, new Slot(structuralContainer, 0, 0, 0) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                var spec = firstStructural(host);
                return spec != null && host.canPlaceStructural(registries, spec, stack);
            }

            @Override
            public boolean mayPickup(Player p) {
                var spec = firstStructural(host);
                return spec != null
                        && host.mayPickupStructural(registries, spec, p, p.containerMenu.getCarried())
                        && super.mayPickup(p);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        }, false).slotStyle(s -> s.quickMovePriority(2));

        ui.placeSlot(INPUT_X, INPUT_Y, new Slot(inputContainer, 0, 0, 0) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return host.hasInstalledDevice()
                        && !stack.isEmpty()
                        && host.canInstallOneModule(registries, stack);
            }

            @Override
            public int getMaxStackSize() {
                return 64;
            }
        }, false).slotStyle(s -> s.quickMovePriority(1));

        ui.playerInventory(INVENTORY_X, INVENTORY_Y, HOTBAR_Y);

        ui.onServerLifecycle(() -> {
            if (!host.hasInstalledDevice()) {
                installProgress[0] = 0;
                return;
            }
            var stack = inputContainer.getItem(0);
            if (stack.isEmpty() || !host.canInstallOneModule(registries, stack)) {
                installProgress[0] = 0;
                return;
            }
            installProgress[0]++;
            if (installProgress[0] >= INSTALL_TICKS) {
                installProgress[0] = 0;
                if (host.installOneModule(registries, stack.copyWithCount(1))) {
                    stack.shrink(1);
                    inputContainer.setItem(0, stack.isEmpty() ? ItemStack.EMPTY : stack);
                }
            }
        }, () -> {
            var residual = inputContainer.removeItemNoUpdate(0);
            if (!residual.isEmpty()) {
                giveToPlayer(player, residual);
            }
        });

        var gridConnected = ui.syncBoolean(host::isActive);
        var syncedProgress = ui.syncInt(() -> installProgress[0]);
        var syncedState = ui.syncTag(() -> writeState(host, registries));

        ui.root().onMessage("uninstall", data -> {
            if (ui.isClient()) return;
            handleUninstall(host, player, registries, data.getInt("index"), data.getBoolean("all"));
        });

        Client clientView = null;
        if (ui.isClient()) {
            clientView = new Client(ui, registries, gridConnected, syncedProgress, syncedState);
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

    public static List<ItemStack> clientModules(ModularUI ui) {
        synchronized (CLIENT_VIEWS) {
            var view = CLIENT_VIEWS.get(ui);
            return view == null ? List.of() : view.modules.stream().map(InstalledModule::stack).toList();
        }
    }

    private static StructuralSlotSpec firstStructural(OverloadDeviceWorkbenchBlockEntity host) {
        var specs = host.getStructuralSlots();
        return specs.isEmpty() ? null : specs.getFirst();
    }

    private static void handleUninstall(OverloadDeviceWorkbenchBlockEntity host, Player player,
            HolderLookup.Provider registries, int index, boolean all) {
        var list = host.getModuleList(registries);
        if (index < 0 || index >= list.size()) return;
        var stack = list.get(index);
        if (stack.isEmpty()) return;
        String id = host.moduleTypeId(stack);
        if (id.isBlank()) return;
        var detached = all
                ? host.uninstallAllOfModule(registries, id)
                : host.uninstallOneModule(registries, id);
        if (detached.isEmpty()) return;
        int max = Math.max(1, detached.getMaxStackSize());
        while (!detached.isEmpty()) {
            giveToPlayer(player, detached.split(Math.min(max, detached.getCount())));
        }
    }

    private static void giveToPlayer(Player player, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static CompoundTag writeState(OverloadDeviceWorkbenchBlockEntity host, HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        boolean hasDevice = host.hasInstalledDevice();
        tag.putBoolean("device", hasDevice);
        if (!hasDevice) return tag;
        boolean hasCore = false;
        for (var spec : host.getStructuralSlots()) {
            if (spec.slotType() == DeviceSlotType.CORE && !host.getStructuralSlot(registries, spec).isEmpty()) {
                hasCore = true;
                break;
            }
        }
        tag.putBoolean("core", hasCore);
        var list = new ListTag();
        for (var stack : host.getModuleList(registries)) {
            if (stack.isEmpty()) continue;
            var entry = new CompoundTag();
            entry.put("s", stack.save(registries));
            entry.putInt("c", host.moduleMaxInstallAmount(stack));
            list.add(entry);
        }
        tag.put("modules", list);
        return tag;
    }

    private static final class StructuralSlotContainer extends SimpleContainer {
        private final OverloadDeviceWorkbenchBlockEntity host;
        private final HolderLookup.Provider registries;

        private StructuralSlotContainer(OverloadDeviceWorkbenchBlockEntity host, HolderLookup.Provider registries) {
            super(1);
            this.host = host;
            this.registries = registries;
        }

        @Override
        public ItemStack getItem(int slot) {
            var spec = firstStructural(host);
            return spec == null ? ItemStack.EMPTY : host.getStructuralSlot(registries, spec);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            var spec = firstStructural(host);
            return spec == null ? ItemStack.EMPTY : host.removeStructuralSlot(registries, spec, amount);
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            var spec = firstStructural(host);
            return spec == null ? ItemStack.EMPTY : host.removeStructuralSlot(registries, spec, Integer.MAX_VALUE);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            var spec = firstStructural(host);
            if (spec != null) {
                host.setStructuralSlot(registries, spec, stack);
            }
        }

        @Override
        public boolean stillValid(Player player) {
            return !host.isRemoved() && host.getLevel() != null
                    && host.getLevel().getBlockEntity(host.getBlockPos()) == host
                    && player.level() == host.getLevel()
                    && player.distanceToSqr(host.getBlockPos().getX() + 0.5D,
                            host.getBlockPos().getY() + 0.5D, host.getBlockPos().getZ() + 0.5D) <= 64.0D;
        }
    }

    private record InstalledModule(ItemStack stack, int cap) {
        private boolean matches(ItemStack other, int otherCap) {
            return cap == otherCap && ItemStack.matches(stack, other);
        }

        private String amount() {
            String count = "x" + stack.getCount();
            return cap > 0 ? count + "/" + cap : count;
        }
    }

    /** Client-only LDLib presentation, never loaded on a dedicated server. */
    private static final class Client {
        private static final LdlibStyleSprite ATLAS = new LdlibStyleSprite(TEXTURE, 320, 256);
        private static final int TEXT_ON_DARK_BG = 0xFFFFFFFF;
        private static final int STATUS_X = 44;
        private static final int STATUS_Y = 22;
        private static final int STATUS_SECOND_LINE_Y = 14;
        private static final int MODULE_HEADER_X = 42;
        private static final int MODULE_HEADER_Y = 49;
        private static final int MODULE_ROW_X = 42;
        private static final int MODULE_ROW_Y = 60;
        private static final int MODULE_ROW_WIDTH = 118;
        private static final int MODULE_ROW_HEIGHT = 17;
        private static final int MODULE_ICON_X = 44;
        private static final int MODULE_NAME_X = 67;
        private static final int MODULE_TEXT_Y_OFFSET = 5;
        private static final int VISIBLE_ROWS = 5;
        private static final int MODULE_ROW_SRC_X = 180;
        private static final int MODULE_ROW_SRC_Y = 90;
        private static final int MODULE_ROW_SELECTED_SRC_Y = 111;
        private static final int REMOVE_BUTTON_SIZE = 10;
        private static final int REMOVE_BUTTON_X = 148;
        private static final int REMOVE_BUTTON_Y_OFFSET = 3;
        private static final int REMOVE_BUTTON_SRC_X = 191;
        private static final int REMOVE_BUTTON_SRC_Y = 5;
        private static final int REMOVE_BUTTON_HOVER_SRC_X = 202;
        private static final int REMOVE_BUTTON_HOVER_SRC_Y = 6;
        private static final int REMOVE_BUTTON_WIDTH = 9;
        private static final int REMOVE_BUTTON_HEIGHT = 10;
        private static final int REMOVE_BUTTON_HOVER_HEIGHT = 9;
        private static final int SCROLLBAR_X = 164;
        private static final int SCROLLBAR_Y = 61;
        private static final int SCROLLBAR_WIDTH = 7;
        private static final int SCROLLBAR_HEIGHT = 82;
        private static final int SCROLLBAR_THUMB_SRC_X = 180;
        private static final int SCROLLBAR_THUMB_SRC_Y = 0;
        private static final int SCROLLBAR_THUMB_HOVER_SRC_Y = 17;
        private static final int SCROLLBAR_THUMB_HEIGHT = 15;
        private static final int SCROLLBAR_THUMB_HOVER_HEIGHT = 14;
        private static final int ARROW_PROGRESS_X = 8;
        private static final int ARROW_PROGRESS_Y = 97;
        private static final int ARROW_PROGRESS_WIDTH = 28;
        private static final int ARROW_PROGRESS_HEIGHT = 38;
        private static final int ARROW_PROGRESS_SRC_X = 180;
        private static final int ARROW_PROGRESS_SRC_Y = 48;
        private static final int ARROW_PROGRESS_VISIBLE_OFFSET_X = 9;
        private static final int ARROW_PROGRESS_VISIBLE_WIDTH = 16;

        private static final IGuiTexture[] INSTALL_PROGRESS = installProgressSlices();
        private static final IGuiTexture ROW = tex(MODULE_ROW_SRC_X, MODULE_ROW_SRC_Y, MODULE_ROW_WIDTH, MODULE_ROW_HEIGHT);
        private static final IGuiTexture ROW_SELECTED = tex(
                MODULE_ROW_SRC_X, MODULE_ROW_SELECTED_SRC_Y, MODULE_ROW_WIDTH, MODULE_ROW_HEIGHT);
        private static final IGuiTexture REMOVE = tex(
                REMOVE_BUTTON_SRC_X, REMOVE_BUTTON_SRC_Y, REMOVE_BUTTON_WIDTH, REMOVE_BUTTON_HEIGHT);
        private static final IGuiTexture REMOVE_HOVER = tex(
                REMOVE_BUTTON_HOVER_SRC_X, REMOVE_BUTTON_HOVER_SRC_Y, REMOVE_BUTTON_WIDTH, REMOVE_BUTTON_HOVER_HEIGHT);
        private static final IGuiTexture THUMB = tex(
                SCROLLBAR_THUMB_SRC_X, SCROLLBAR_THUMB_SRC_Y, SCROLLBAR_WIDTH, SCROLLBAR_THUMB_HEIGHT);
        private static final IGuiTexture THUMB_HOVER = tex(
                SCROLLBAR_THUMB_SRC_X, SCROLLBAR_THUMB_HOVER_SRC_Y, SCROLLBAR_WIDTH, SCROLLBAR_THUMB_HOVER_HEIGHT);

        private final MachineUiBuilder ui;
        private final HolderLookup.Provider registries;
        private final com.moakiee.ae2lt.ui.SyncedValue<Boolean> gridConnected;
        private final com.moakiee.ae2lt.ui.SyncedValue<Integer> syncedProgress;
        private final com.moakiee.ae2lt.ui.SyncedValue<Tag> syncedState;
        private final Label titleLabel;
        private final Label inventoryLabel;
        private final Label noDeviceLine;
        private final Label statusLine;
        private final Label networkLine;
        private final Label header;
        private final ProgressBar installProgress;
        private final VirtualScrollerView<InstalledModule> moduleList;
        private final Scroller scroller;
        private List<InstalledModule> modules = List.of();
        private Tag lastState;

        private Client(MachineUiBuilder ui, HolderLookup.Provider registries,
                com.moakiee.ae2lt.ui.SyncedValue<Boolean> gridConnected,
                com.moakiee.ae2lt.ui.SyncedValue<Integer> syncedProgress,
                com.moakiee.ae2lt.ui.SyncedValue<Tag> syncedState) {
            this.ui = ui;
            this.registries = registries;
            this.gridConnected = gridConnected;
            this.syncedProgress = syncedProgress;
            this.syncedState = syncedState;

            int paletteColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            titleLabel = label(Component.translatable("block.ae2lt.overload_device_workbench"), paletteColor);
            inventoryLabel = label(Component.translatable("container.inventory"), paletteColor);
            noDeviceLine = label(Component.translatable("ae2lt.overload_device_workbench.status.no_device"),
                    TEXT_ON_DARK_BG);
            statusLine = label(Component.empty(), TEXT_ON_DARK_BG);
            networkLine = label(Component.empty(), TEXT_ON_DARK_BG);
            header = label(Component.empty(), paletteColor);

            ui.place(titleLabel, 42, 6, GUI_WIDTH - 46, 9);
            ui.place(inventoryLabel, INVENTORY_X, INVENTORY_Y - 10, GUI_WIDTH - INVENTORY_X - 8, 9);
            ui.place(noDeviceLine, STATUS_X, STATUS_Y + 7, GUI_WIDTH - STATUS_X - 8, 9);
            ui.place(statusLine, STATUS_X, STATUS_Y, GUI_WIDTH - STATUS_X - 8, 9);
            ui.place(networkLine, STATUS_X, STATUS_Y + STATUS_SECOND_LINE_Y, GUI_WIDTH - STATUS_X - 8, 9);
            ui.place(header, MODULE_HEADER_X, MODULE_HEADER_Y, MODULE_ROW_WIDTH, 9);

            installProgress = LdlibScreens.spriteProgress(FillDirection.LEFT_TO_RIGHT, INSTALL_PROGRESS);
            ui.place(installProgress, ARROW_PROGRESS_X, ARROW_PROGRESS_Y, ARROW_PROGRESS_WIDTH, ARROW_PROGRESS_HEIGHT);

            moduleList = LdlibScreens.virtualRows(MODULE_ROW_HEIGHT, ModuleRow::new);
            moduleList.style(style -> style.overflowVisible(true));
            moduleList.verticalContainer.style(style -> style.overflowVisible(true));
            moduleList.viewPort(view -> view.style(style -> style.overflowVisible(true)));
            moduleList.viewContainer.style(style -> style.overflowVisible(true));

            var listRegion = new UIElement().setOverflowVisible(false);
            listRegion.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
                refresh();
                setScroll(currentScroll() - (int) Math.signum(event.deltaY));
                event.stopPropagation();
            }, true);
            listRegion.addChild(at(moduleList, 0, 0, MODULE_ROW_WIDTH, MODULE_ROW_HEIGHT * VISIBLE_ROWS));

            scroller = LdlibScreens.thumbScroller(THUMB, THUMB_HOVER, SCROLLBAR_THUMB_HEIGHT, SCROLLBAR_HEIGHT);
            scroller.setId("workbenchScrollbar");
            scroller.setOnValueChanged(value -> setScroll(Math.round(value * maxScroll())));
            listRegion.addChild(at(scroller, SCROLLBAR_X - MODULE_ROW_X, SCROLLBAR_Y - MODULE_ROW_Y,
                    SCROLLBAR_WIDTH, SCROLLBAR_HEIGHT));
            ui.place(listRegion, MODULE_ROW_X, MODULE_ROW_Y,
                    SCROLLBAR_X + SCROLLBAR_WIDTH - MODULE_ROW_X, MODULE_ROW_HEIGHT * VISIBLE_ROWS);

            ui.onFrame(this::refresh);
        }

        private void refresh() {
            int progress = syncedProgress.get();
            if (progress <= 0) {
                installProgress.setProgress(0);
            } else {
                double ratio = (double) progress / INSTALL_TICKS;
                int visible = Math.max(1, (int) Math.ceil(ARROW_PROGRESS_VISIBLE_WIDTH * ratio));
                installProgress.setProgress(Math.min(ARROW_PROGRESS_WIDTH, ARROW_PROGRESS_VISIBLE_OFFSET_X + visible));
            }

            Tag raw = syncedState.get();
            var tag = raw instanceof CompoundTag c ? c : new CompoundTag();
            boolean device = tag.getBoolean("device");
            noDeviceLine.setDisplay(!device);
            statusLine.setDisplay(device);
            networkLine.setDisplay(device);
            if (device) {
                statusLine.setText(Component.translatable(tag.getBoolean("core")
                        ? "ae2lt.overload_device_workbench.status.ready"
                        : "ae2lt.celestweave.status.missing_core"));
                networkLine.setText(gridConnected.get()
                        ? Component.translatable("ae2lt.overload_device_workbench.screen.network.online")
                        : Component.translatable("ae2lt.overload_device_workbench.screen.network.offline"));
            }

            if (raw != null && !raw.equals(lastState)) {
                lastState = raw.copy();
                int row = currentScroll();
                var list = tag.getList("modules", Tag.TAG_COMPOUND);
                var updated = new ArrayList<InstalledModule>(list.size());
                boolean changed = list.size() != modules.size();
                for (int i = 0; i < list.size(); i++) {
                    var entry = list.getCompound(i);
                    var stack = ItemStack.parseOptional(registries, entry.getCompound("s"));
                    int cap = entry.getInt("c");
                    if (i < modules.size() && modules.get(i).matches(stack, cap)) {
                        updated.add(modules.get(i));
                    } else {
                        updated.add(new InstalledModule(stack, cap));
                        changed = true;
                    }
                }
                if (changed) {
                    modules = List.copyOf(updated);
                    moduleList.setItems(modules);
                }
                setScroll(row);
            }

            int paletteColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            titleLabel.textStyle(style -> style.textColor(paletteColor));
            inventoryLabel.textStyle(style -> style.textColor(paletteColor));
            header.setText(Component.translatable("ae2lt.overload_device_workbench.screen.module_types", modules.size()));
            header.textStyle(style -> style.textColor(paletteColor));
            scroller.setDisplay(modules.size() > VISIBLE_ROWS);
        }

        private int currentScroll() {
            return Math.round(scroller.getNormalizedValue() * maxScroll());
        }

        private void setScroll(int offset) {
            int max = maxScroll();
            int row = Mth.clamp(offset, 0, max);
            LdlibScreens.syncRowThumb(scroller, row, max);
            LdlibScreens.positionThumbPixels(scroller,
                    (SCROLLBAR_HEIGHT - SCROLLBAR_THUMB_HEIGHT) * row / Math.max(1, max),
                    SCROLLBAR_THUMB_HEIGHT);
            LdlibScreens.scrollVirtualRows(moduleList, row, max);
        }

        private int maxScroll() {
            return Math.max(0, modules.size() - VISIBLE_ROWS);
        }

        private static Label label(Component text, int color) {
            var label = LdlibScreens.label(text, color);
            label.setAllowHitTest(false);
            label.textStyle(s -> s.textWrap(TextWrap.NONE));
            return label;
        }

        private static IGuiTexture tex(int u, int v, int width, int height) {
            return (graphics, mouseX, mouseY, x, y, boxWidth, boxHeight, ticks) ->
                    ATLAS.draw(graphics, (int) x, (int) y, u, v, width, height);
        }

        private static IGuiTexture[] installProgressSlices() {
            var slices = new IGuiTexture[ARROW_PROGRESS_WIDTH + 1];
            slices[0] = IGuiTexture.EMPTY;
            for (int pixels = 1; pixels <= ARROW_PROGRESS_WIDTH; pixels++) {
                slices[pixels] = tex(ARROW_PROGRESS_SRC_X, ARROW_PROGRESS_SRC_Y, pixels, ARROW_PROGRESS_HEIGHT);
            }
            return slices;
        }

        private static boolean within(float mouseX, float mouseY, float x, float y, int width, int height) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }

        private final class ModuleRow extends UIElement {
            private ModuleRow(InstalledModule module) {
                layout(l -> l.widthPercent(100).height(MODULE_ROW_HEIGHT));
                LdlibScreens.itemTooltip(this, module::stack);
                style(s -> s.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                    var frame = within(mouseX, mouseY, x, y, MODULE_ROW_WIDTH, MODULE_ROW_HEIGHT) ? ROW_SELECTED : ROW;
                    frame.draw(graphics, mouseX, mouseY, x, y, width, height, ticks);
                }));

                addChild(at(LdlibScreens.unadornedItemIcon(module.stack()), MODULE_ICON_X - MODULE_ROW_X, 1, 16, 16));
                var text = new UIElement().setAllowHitTest(false).style(s -> s.background(
                        (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                            var font = Minecraft.getInstance().font;
                            String amount = module.amount();
                            int amountX = REMOVE_BUTTON_X - MODULE_ROW_X - font.width(amount) - 4;
                            int color = within(mouseX, mouseY, x, y, MODULE_ROW_WIDTH, MODULE_ROW_HEIGHT)
                                    ? AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR) : TEXT_ON_DARK_BG;
                            LDLibFonts.drawText(graphics, font, Component.literal(amount).getVisualOrderText(),
                                    x + amountX, y + MODULE_TEXT_Y_OFFSET, color, false);
                            int nameX = MODULE_NAME_X - MODULE_ROW_X;
                            String fitted = FittingText.withEllipsis(font, module.stack().getHoverName().getString(),
                                    amountX - nameX - 3);
                            LDLibFonts.drawText(graphics, font, Component.literal(fitted).getVisualOrderText(),
                                    x + nameX, y + MODULE_TEXT_Y_OFFSET, color, false);
                        }));
                addChild(at(text, 0, 0, MODULE_ROW_WIDTH, MODULE_ROW_HEIGHT));

                var remove = LdlibScreens.tooltip(new UIElement(), () -> List.of(
                        Component.translatable("ae2lt.overload_device_workbench.screen.uninstall_one"),
                        Component.translatable("ae2lt.overload_device_workbench.screen.uninstall_all")));
                remove.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> event.stopPropagation());
                remove.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                    if (event.button == 0) {
                        int index = modules.indexOf(module);
                        if (index >= 0) {
                            var data = new CompoundTag();
                            data.putInt("index", index);
                            data.putBoolean("all", Screen.hasShiftDown());
                            ui.root().sendMessage("uninstall", data);
                        }
                        event.stopPropagation();
                    }
                });
                remove.style(s -> s.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                    var texture = within(mouseX, mouseY, x, y, REMOVE_BUTTON_SIZE, REMOVE_BUTTON_SIZE)
                            ? REMOVE_HOVER : REMOVE;
                    texture.draw(graphics, mouseX, mouseY, x, y, width, height, ticks);
                }));
                addChild(at(remove, REMOVE_BUTTON_X - MODULE_ROW_X, REMOVE_BUTTON_Y_OFFSET,
                        REMOVE_BUTTON_SIZE, REMOVE_BUTTON_SIZE));
            }
        }
    }
}
