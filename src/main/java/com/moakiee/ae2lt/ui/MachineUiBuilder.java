package com.moakiee.ae2lt.ui;

import appeng.items.tools.NetworkToolItem;
import com.lowdragmc.lowdraglib2.gui.slot.ItemHandlerSlot;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton.Press;
import com.moakiee.ae2lt.client.ldlib.LeftToolbar;
import com.moakiee.ae2lt.client.ldlib.MachineGauges.Gauge;
import com.moakiee.ae2lt.logic.management.RemoteDeviceLocator;
import com.moakiee.ae2lt.logic.management.RemoteDeviceSession;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.Nullable;

/**
 * Builds the element tree of one native machine GUI. The server and the client run the same code, so every
 * element that carries a slot, a synchronised value or a server click is created on both sides; only
 * positions, textures and tooltips are applied on the client, where they are read from the same AE2 style
 * JSON the AE2 screens use, so the layout stays pixel-identical.
 *
 * <p>The GUI has a main page and, optionally, a second page (the output configuration) that replaces it in
 * the same window, as AE2's separate sub-screen did; both pages are centred on the same point.</p>
 */
public final class MachineUiBuilder {
    private final Player player;
    private final boolean client;
    private final int width;
    private final int height;
    private final UIElement root = new UIElement();
    private final UIElement mainPage = new UIElement();
    private final LeftToolbar toolbar = new LeftToolbar();
    private final Map<String, Supplier<Component>> textOverrides = new HashMap<>();
    private final List<Runnable> frameUpdates = new ArrayList<>();
    private @Nullable Object style;
    private boolean outlinedSlotHover;
    private @Nullable NativeOutputPage outputPage;

    public MachineUiBuilder(Player player, int width, int height) {
        this.player = player;
        this.client = player.level().isClientSide();
        this.width = width;
        this.height = height;
        root.layout(l -> l.width(width).height(height));
        root.setOverflowVisible(true);
        mainPage.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).left(0).top(0).width(width).height(height));
        mainPage.setOverflowVisible(true);
        root.addChild(mainPage);
    }

    public Player player() {
        return player;
    }

    public boolean isClient() {
        return client;
    }

    public MachineUiBuilder outlinedSlotHover() {
        outlinedSlotHover = true;
        return this;
    }

    /** Runs {@code listener} on the server for {@code event} anywhere in the UI (for example the mouse wheel). */
    public void onServerRootEvent(String event, com.lowdragmc.lowdraglib2.gui.ui.event.UIEventListener listener) {
        root.addServerEventListener(event, listener);
    }

    public UIElement root() {
        return root;
    }

    /** Runs server-only tick and close hooks tied to LDLib's container lifecycle. */
    public void onServerLifecycle(@Nullable Runnable onTick, @Nullable Runnable onRemoved) {
        if (client) return;
        var lifecycle = new UIElement() {
            @Override
            public void serverTick() {
                super.serverTick();
                if (onTick != null) onTick.run();
            }

            @Override
            public void onRemoved() {
                if (onRemoved != null) onRemoved.run();
                super.onRemoved();
            }
        };
        lifecycle.setAllowHitTest(false).setVisible(false);
        root.addChild(lifecycle);
    }

    UIElement mainPage() {
        return mainPage;
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    void frameUpdate(Runnable update) {
        frameUpdates.add(update);
    }

    /** Runs {@code update} every client tick; ignored on the server. */
    public void onFrame(Runnable update) {
        if (client) {
            frameUpdates.add(update);
        }
    }

    /**
     * Places {@code element} on the main page at the style's position for {@code widgetId}. The element exists
     * on both sides, so it can carry a server click handler.
     */
    public <E extends UIElement> E widget(String widgetId, E element, int elementWidth, int elementHeight) {
        return widget(mainPage, style, width, height, widgetId, element, elementWidth, elementHeight);
    }

    /** Resolves and mounts a widget within the supplied page's own coordinate system. */
    <E extends UIElement> E widget(UIElement parent, @Nullable Object pageStyle, int pageWidth, int pageHeight,
            String widgetId, E element, int elementWidth, int elementHeight) {
        int x = 0;
        int y = 0;
        if (client && pageStyle != null) {
            var position = NativeUiClient.widgetPosition(pageStyle, widgetId, pageWidth, pageHeight);
            x = position[0];
            y = position[1];
        }
        return place(parent, element, x, y, elementWidth, elementHeight);
    }

    /**
     * Loads the AE2 style (for example {@code "/screens/tesla_coil.json"}) on the client. Positions requested
     * later are resolved against it.
     */
    public MachineUiBuilder style(String path) {
        if (client) {
            style = NativeUiClient.loadStyle(path);
        }
        return this;
    }

    /** The GUI background: {@code width} x {@code height} pixels from a 256x256 texture at (u, v). */
    public MachineUiBuilder background(ResourceLocation texture, int u, int v) {
        return background(texture, 256, 256, u, v);
    }

    /** The GUI background from an atlas of explicit dimensions. */
    public MachineUiBuilder background(ResourceLocation texture, int atlasWidth, int atlasHeight, int u, int v) {
        if (client) {
            NativeUiClient.background(mainPage,
                    NativeUiClient.sprite(texture, atlasWidth, atlasHeight, u, v, width, height));
        }
        return this;
    }

    /** Replaces the content of one of the style's text entries, for example the dialog title. */
    public MachineUiBuilder textOverride(String textId, Supplier<Component> content) {
        textOverrides.put(textId, content);
        return this;
    }

    /** A non-interactive single-line label at GUI-local coordinates; client only. */
    public void label(Component text, int color, int x, int y, int width) {
        if (client) {
            NativeUiClient.label(mainPage, text, color, x, y, width);
        }
    }

    /** A non-interactive texture slice from a 256x256 atlas, drawn at GUI-local coordinates; client only visually. */
    public UIElement decoration(ResourceLocation texture, int u, int v, int sliceWidth, int sliceHeight, int x,
            int y) {
        var element = new UIElement().setAllowHitTest(false);
        if (client) {
            NativeUiClient.background(element, NativeUiClient.sprite(texture, 256, 256, u, v, sliceWidth,
                    sliceHeight));
        }
        return place(element, x, y, sliceWidth, sliceHeight);
    }

    /** A non-interactive copy of one of the style's named images at GUI-local coordinates. */
    public UIElement decorateImage(String imageId, int x, int y) {
        var element = new UIElement().setAllowHitTest(false);
        int imageWidth = 16;
        int imageHeight = 16;
        if (client && style != null) {
            var image = NativeUiClient.imageSprite(style, imageId);
            NativeUiClient.background(element, (IGuiTexture) image[0]);
            imageWidth = (Integer) image[1];
            imageHeight = (Integer) image[2];
        }
        return place(element, x, y, imageWidth, imageHeight);
    }

    /** A non-interactive 16x16 item icon at GUI-local coordinates. */
    public UIElement decorateItem(Supplier<net.minecraft.world.item.ItemStack> stack, int x, int y) {
        var element = new UIElement().setAllowHitTest(false);
        if (client) {
            NativeUiClient.background(element, NativeUiClient.itemTexture(stack.get()));
        }
        return place(element, x, y, 16, 16);
    }

    /**
     * A 16x16 button placed at the style's position for {@code widgetId} rather than in the left column;
     * {@code press} runs on the server, the rest on the client.
     */
    public UIElement widgetButton(String widgetId, Supplier<IGuiTexture> glyph, BooleanSupplier selected,
            Press press, Supplier<List<Component>> tooltip) {
        var button = new UIElement();
        button.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0 || event.button == 1) {
                press.press(event.button == 1);
            }
        });
        if (client) {
            NativeUiClient.decorateSideButton(button, glyph, selected, tooltip);
        }
        return widget(widgetId, button, 16, 16);
    }

    /** Positions {@code element} at GUI-local coordinates on the main page. */
    public <E extends UIElement> E place(E element, int x, int y, int elementWidth, int elementHeight) {
        return place(mainPage, element, x, y, elementWidth, elementHeight);
    }

    private static <E extends UIElement> E place(UIElement parent, E element, int x, int y,
            int elementWidth, int elementHeight) {
        element.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).left(x).top(y).width(elementWidth)
                .height(elementHeight));
        parent.addChild(element);
        return element;
    }

    public <T> SyncedValue<T> sync(SyncedValue<T> value) {
        root.addChild(value.element());
        return value;
    }

    public SyncedValue<Long> syncLong(Supplier<Long> source) {
        return sync(SyncedValue.ofLong(!client, source));
    }

    public SyncedValue<Integer> syncInt(Supplier<Integer> source) {
        return sync(SyncedValue.ofInt(!client, source));
    }

    public SyncedValue<Boolean> syncBoolean(Supplier<Boolean> source) {
        return sync(SyncedValue.ofBoolean(!client, source));
    }

    public SyncedValue<net.minecraft.nbt.Tag> syncTag(Supplier<net.minecraft.nbt.Tag> source) {
        return sync(SyncedValue.ofTag(!client, source));
    }

    /**
     * A slot bound to {@code handler}'s {@code handlerIndex}, placed where the style puts the
     * {@code index}-th slot of {@code semanticId}. The frame is part of the background texture.
     */
    public ItemSlot slotAt(String semanticId, int index, IItemHandlerModifiable handler, int handlerIndex,
            @Nullable ResourceLocation emptyIcon) {
        return slotAt(semanticId, index, handler, handlerIndex, emptyIcon, null);
    }

    /** As above, with {@code configure} adjusting the slot (for example its placement rule). */
    public ItemSlot slotAt(String semanticId, int index, IItemHandlerModifiable handler, int handlerIndex,
            @Nullable ResourceLocation emptyIcon, @Nullable java.util.function.Consumer<ItemHandlerSlot> configure) {
        var slot = new ItemHandlerSlot(handler, handlerIndex);
        if (configure != null) {
            configure.accept(slot);
        }
        return placeAtSlot(semanticId, index, itemSlot(slot, false, emptyIcon, null), 16, 16);
    }

    /** A pattern slot whose client icon previews the encoded pattern's primary output unless Shift is held. */
    public ItemSlot patternSlotAt(String semanticId, int index, IItemHandlerModifiable handler, int handlerIndex,
            @Nullable java.util.function.Consumer<ItemHandlerSlot> configure) {
        var slot = new ItemHandlerSlot(handler, handlerIndex);
        if (configure != null) {
            configure.accept(slot);
        }
        var element = (client ? NativeUiClient.patternSlotElement() : new ItemSlot()).bind(slot);
        return placeAtSlot(semanticId, index, configureSlotElement(element, false, null, null), 16, 16);
    }

    /** Places a bound slot at explicit GUI-local coordinates (for screens without an AE2 style JSON). */
    public ItemSlot placeSlot(int x, int y, Slot slot, boolean playerSlot) {
        return place(itemSlot(slot, playerSlot, null, null), x, y, 16, 16);
    }

    /** Creates an unplaced pattern slot whose client icon previews the encoded pattern's primary output. */
    public ItemSlot patternSlot(Slot slot) {
        var element = (client ? NativeUiClient.patternSlotElement() : new ItemSlot()).bind(slot);
        return configureSlotElement(element, false, null, null);
    }

    public ItemSlot machineStackSlot(String semanticId,
            com.moakiee.ae2lt.machine.lightningchamber.LargeStackItemHandler inventory, int index,
            @Nullable ResourceLocation emptyIcon) {
        return machineStackSlot(semanticId, 0, inventory, index, emptyIcon);
    }

    public ItemSlot machineStackSlot(String semanticId, int gridIndex,
            com.moakiee.ae2lt.machine.lightningchamber.LargeStackItemHandler inventory, int index,
            @Nullable ResourceLocation emptyIcon) {
        return placeAtSlot(semanticId, gridIndex,
                itemSlot(new NativeMachineStackSlot(inventory, index), false, emptyIcon, null), 16, 16);
    }

    /**
     * As {@link #slotAt}, with one of AE2's own slot icons ({@code appeng.client.gui.Icon} constant name, such as
     * {@code BACKGROUND_STORAGE_CELL}) shown while the slot is empty.
     */
    public ItemSlot slotAtIcon(String semanticId, int index, IItemHandlerModifiable handler, int handlerIndex,
            String ae2Icon) {
        return slotAtIcon(semanticId, index, handler, handlerIndex, ae2Icon, null);
    }

    /** As above, with {@code configure} adjusting the slot (for example making it output-only). */
    public ItemSlot slotAtIcon(String semanticId, int index, IItemHandlerModifiable handler, int handlerIndex,
            String ae2Icon, @Nullable java.util.function.Consumer<ItemHandlerSlot> configure) {
        var slot = new ItemHandlerSlot(handler, handlerIndex);
        if (configure != null) {
            configure.accept(slot);
        }
        return placeAtSlot(semanticId, index, itemSlot(slot, false, null, ae2Icon), 16, 16);
    }

    /** The player's 27 inventory slots and hotbar at the style's PLAYER_INVENTORY / PLAYER_HOTBAR positions. */
    public void playerInventory() {
        var inventory = player.getInventory();
        for (int i = 0; i < 27; i++) {
            placeAtSlot("PLAYER_INVENTORY", i,
                    itemSlot(new Slot(inventory, 9 + i, 0, 0), true, null, null), 16, 16);
        }
        for (int i = 0; i < 9; i++) {
            placeAtSlot("PLAYER_HOTBAR", i,
                    itemSlot(new Slot(inventory, i, 0, 0), true, null, null), 16, 16);
        }
    }

    /** The player's 27 inventory slots and hotbar at explicit GUI-local coordinates. */
    public void playerInventory(int x, int inventoryY, int hotbarY) {
        var inventory = player.getInventory();
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                placeSlot(x + col * 18, inventoryY + row * 18,
                        new Slot(inventory, col + row * 9 + 9, 0, 0), true);
            }
        }
        for (int col = 0; col < 9; col++) {
            placeSlot(x + col * 18, hotbarY, new Slot(inventory, col, 0, 0), true);
        }
    }

    /**
     * Places any element where the style puts the {@code index}-th slot of {@code semanticId}; for widgets that
     * stand in for a slot, such as the Overloaded Interface's ghost and proxy cells.
     */
    public <E extends UIElement> E placeAtSlot(String semanticId, int index, E element, int elementWidth,
            int elementHeight) {
        int x = 0;
        int y = 0;
        if (client && style != null) {
            var position = NativeUiClient.slotPosition(style, semanticId, index, width, height);
            x = position[0];
            y = position[1];
        }
        return place(element, x, y, elementWidth, elementHeight);
    }

    private ItemSlot itemSlot(Slot slot, boolean playerSlot,
            @Nullable ResourceLocation sprite, @Nullable String ae2Icon) {
        var element = (client && slot instanceof NativeMachineStackSlot
                ? NativeUiClient.machineStackElement() : new ItemSlot()).bind(slot);
        return configureSlotElement(element, playerSlot, sprite, ae2Icon);
    }

    private ItemSlot configureSlotElement(ItemSlot element, boolean playerSlot,
            @Nullable ResourceLocation sprite, @Nullable String ae2Icon) {
        element.style(s -> s.background(IGuiTexture.EMPTY));
        if (client && outlinedSlotHover) {
            element.slotStyle(s -> s.hoverOverlay(NativeUiClient.SLOT_HOVER));
        }
        if (client && (sprite != null || ae2Icon != null)) {
            element.slotStyle(s -> s.slotOverlay(NativeUiClient.emptySlotIcon(sprite, ae2Icon))
                    .showSlotOverlayOnlyEmpty(true));
        }
        if (playerSlot) {
            element.slotStyle(s -> s.isPlayerSlot(true));
        }
        return element;
    }

    /**
     * The upgrade slots of a machine as AE2 shows them: a framed panel at the style's {@code upgrades}
     * position with one slot per row, eight rows per column. {@code tooltip} is read on the client only.
     */
    public void upgrades(IItemHandlerModifiable handler, int count, Supplier<List<Component>> tooltip) {
        slotPanel("upgrades", handler, count, null, null, "BACKGROUND_UPGRADE", tooltip);
    }

    /** As {@link #upgrades}, for any framed slot column at the style's {@code widgetId} position. */
    public void slotPanel(String widgetId, IItemHandlerModifiable handler, int count,
            @Nullable java.util.function.Consumer<ItemHandlerSlot> configure, @Nullable ResourceLocation sprite,
            @Nullable String ae2Icon, Supplier<List<Component>> tooltip) {
        if (count <= 0) {
            return;
        }
        int panelX = 0;
        int panelY = 0;
        if (client && style != null) {
            var position = NativeUiClient.widgetPosition(style, widgetId, width, height);
            panelX = position[0];
            panelY = position[1];
            var panel = new UIElement().setAllowHitTest(true);
            int columns = (count + 7) / 8;
            place(panel, panelX, panelY, 10 + columns * 18, 10 + Math.min(8, count) * 18);
            NativeUiClient.upgradePanelFrame(panel, count);
            NativeUiClient.tooltip(panel, tooltip);
        }
        for (int i = 0; i < count; i++) {
            var slot = new ItemHandlerSlot(handler, i);
            if (configure != null) {
                configure.accept(slot);
            }
            var element = itemSlot(slot, false, sprite, ae2Icon);
            if (widgetId.equals("upgrades")) {
                element.slotStyle(s -> s.quickMovePriority(1));
            }
            // AE2 lays upgrade slots out top to bottom, eight per column.
            place(element, panelX + 1 + (i / 8) * 18, panelY + 5 + 1 + (i % 8) * 18, 16, 16);
        }
    }

    /**
     * The network tool's 3x3 toolbox, shown when the player carries a network tool, as AE2 does for machines
     * that support it. The panel art and the slots come from the style's {@code toolbox} entries.
     */
    public void toolbox() {
        toolbox(true);
    }

    public void toolbox(boolean acceptQuickMove) {
        var toolHost = NetworkToolItem.findNetworkToolInv(player);
        if (toolHost == null) {
            return;
        }
        var handler = InternalInventoryHandler.of(toolHost.getInventory());
        if (client && style != null) {
            var position = NativeUiClient.widgetPosition(style, "toolbox", width, height);
            var size = NativeUiClient.widgetSize(style, "toolbox");
            var panel = place(new UIElement().setAllowHitTest(true), position[0], position[1], size[0], size[1]);
            NativeUiClient.toolboxPanel(panel, style);
            NativeUiClient.tooltip(panel, () -> List.of(toolHost.getItemStack().getHoverName(),
                    appeng.core.localization.GuiText.UpgradeToolbelt.text().plainCopy()
                            .withStyle(net.minecraft.ChatFormatting.GRAY)));
        }
        for (int i = 0; i < handler.getSlots(); i++) {
            placeAtSlot("TOOLBOX", i, itemSlot(new ItemHandlerSlot(handler, i), false, null, null), 16, 16)
                    .slotStyle(style -> style.acceptQuickMove(acceptQuickMove));
        }
    }

    /**
     * Adds a gauge at the style's position for {@code widgetId}. The factory runs on the client only; the
     * gauge's per-frame update is driven by LDLib's tick event.
     */
    public void gauge(String widgetId, GaugeFactory factory) {
        if (!client || style == null) {
            return;
        }
        var gauge = factory.create(imageId -> NativeUiClient.image(style, imageId));
        var position = NativeUiClient.widgetPosition(style, widgetId, width, height);
        place(gauge.element(), position[0], position[1], gauge.width(), gauge.height());
        frameUpdates.add(() -> {
            gauge.update().run();
            gauge.element().setVisible(gauge.visible().getAsBoolean());
        });
    }

    /** Builds a gauge from the style's named images; only ever called on the client. */
    @FunctionalInterface
    public interface GaugeFactory {
        Gauge create(java.util.function.Function<String, appeng.client.gui.style.Blitter> images);
    }

    /**
     * Adds a left-column button. {@code press} runs on the server for a left (false) or right (true) click;
     * {@code glyph}, {@code selected} and {@code tooltip} are only read on the client.
     */
    public UIElement toolbarButton(Supplier<IGuiTexture> glyph, BooleanSupplier selected, Press press,
            Supplier<List<Component>> tooltip, BooleanSupplier visible) {
        return toolbarButton(glyph, selected, press, null, tooltip, visible);
    }

    /** As above, with {@code clientPress} also run on the client at click time (for purely visual reactions). */
    public UIElement toolbarButton(Supplier<IGuiTexture> glyph, BooleanSupplier selected, Press press,
            @Nullable Runnable clientPress, Supplier<List<Component>> tooltip, BooleanSupplier visible) {
        var button = new UIElement();
        button.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).width(16).height(16));
        button.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0 || event.button == 1) {
                press.press(event.button == 1);
            }
        });
        if (client) {
            NativeUiClient.decorateSideButton(button, glyph, selected, tooltip);
            if (clientPress != null) {
                button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                    if (event.button == 0 || event.button == 1) {
                        clientPress.run();
                    }
                });
            }
        }
        return toolbar.add(button, visible);
    }

    /**
     * AE2's guide button, first in the left column while the machine has a guide page, as on the AE2 screens.
     * Call before any other toolbar button.
     */
    public void guide(net.minecraft.world.level.block.entity.BlockEntity host) {
        // Looked up once, on the client, after the style has loaded.
        var topic = new Object[] {null};
        var resolved = new boolean[] {false};
        java.util.function.Supplier<Object> lookup = () -> {
            if (!resolved[0]) {
                resolved[0] = true;
                topic[0] = NativeUiClient.helpTopic(host, style);
            }
            return topic[0];
        };
        toolbarButton(() -> NativeUiClient.helpIcon(), () -> false, backwards -> { },
                () -> NativeUiClient.openHelp(player, lookup.get()), () -> NativeUiClient.helpTooltip(),
                () -> lookup.get() != null);
    }

    /** Adds a hover tooltip to an element; ignored on the server. */
    public void tooltip(UIElement element, Supplier<List<Component>> lines) {
        if (client) {
            NativeUiClient.tooltip(element, lines);
        }
    }

    /** Adds the output-side configuration as a second page that replaces the main page while open. */
    public NativeOutputPage outputPage(NativeOutputPage.Config config, int pageWidth, int pageHeight) {
        outputPage = NativeOutputPage.create(this, config, pageWidth, pageHeight);
        return outputPage;
    }

    /** Client-only: switches between the main page and the output page. */
    void showOutputPage(boolean output) {
        mainPage.setVisible(!output);
        if (outputPage != null) {
            outputPage.container().setVisible(output);
        }
    }

    boolean outputPageShown() {
        return outputPage != null && outputPage.container().isVisible();
    }

    /** Draws the style's texts, installs the left column and returns the finished UI. */
    public ModularUI build() {
        if (RemoteDeviceLocator.isBuildingRemoteUi()) {
            var back = new UIElement().setId("returnDevices");
            back.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 && player instanceof ServerPlayer serverPlayer) {
                    var remote = RemoteDeviceSession.locator(player);
                    if (remote != null && remote.valid(player)) remote.session().returnToDevices(serverPlayer);
                }
            });
            if (client) NativeUiClient.decorateRemoteReturn(back);
            place(back, -18, -24, 22, 22);
        }
        if (client && style != null) {
            NativeUiClient.styleTexts(mainPage, style, width, height, textOverrides);
            var anchor = NativeUiClient.widgetPosition(style, "verticalToolbar", width, height);
            toolbar.setAnchor(anchor[0], anchor[1]);
        }
        toolbar.installInto(mainPage, client);
        if (client) {
            var tick = new UIElement().setAllowHitTest(false);
            tick.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).width(0).height(0));
            tick.addEventListener(UIEvents.TICK, event -> {
                NativeUiClient.alignToVanilla(root, width, height, mainPage);
                if (outputPage != null) {
                    outputPage.alignToVanilla(root);
                }
                toolbar.update();
                frameUpdates.forEach(Runnable::run);
            });
            root.addChild(tick);
            toolbar.update();
        }
        var modularUi = new ModularUI(UI.of(root), player);
        if (outputPage != null) {
            // Escape and the inventory key step back from the output page first, then close, like AE2's sub-screen.
            modularUi.shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false);
            if (client) {
                root.addEventListener(UIEvents.KEY_DOWN, event -> NativeUiClient.handleCloseKeys(this, event));
            }
        }
        return modularUi;
    }
}
