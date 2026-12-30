package com.moakiee.ae2lt.integration.ae2wtlib.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.upgrades.Upgrades;
import appeng.client.Point;
import appeng.client.gui.Rects;
import appeng.client.gui.WidgetContainer;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.localization.GuiText;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import appeng.menu.slot.AppEngSlot;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.HoverTooltips;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import de.mari_023.ae2wtlib.api.AE2wtlibAPI;
import de.mari_023.ae2wtlib.api.gui.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.api.gui.Icon;
import de.mari_023.ae2wtlib.api.gui.UpgradeBackground;
import de.mari_023.ae2wtlib.api.terminal.WTMenuHost;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;

/** Native LDLib chrome and scrolling around WT's real upgrade and singularity slots. */
public final class WirelessUpgradesPanel {
    private static final int SLOT_SIZE = 18;
    private static final int PADDING = 5;
    private static final int PANEL_WIDTH = SLOT_SIZE + 2 * PADDING;
    private final List<Slot> slots;
    private final Supplier<IUpgradeInventory> upgrades;
    private final UIElement root = new UIElement();
    private final LdlibIntegerRows scrollbar = new LdlibIntegerRows(Scrollbar.SMALL, 0, 1);
    private final Map<Icon, SpriteTexture> sprites = new HashMap<>();
    private Point scrollPosition = Point.ZERO;
    private int x;
    private int y;
    private int maxRows = 2;
    private int visibleRows;
    private boolean singularityHidden;
    private boolean scrolling;

    private WirelessUpgradesPanel(List<Slot> slots, WTMenuHost host) {
        this.slots = slots;
        upgrades = host::getUpgrades;
        scrollbar.setOnScrollChanged(this::updateSlotPositions);
        var tooltips = new ArrayList<>(Upgrades.getTooltipLinesForMachine(host.getUpgrades().getUpgradableItem()));
        tooltips.addFirst(GuiText.CompatibleUpgrades.text());
        root.setOverflowVisible(true);
        root.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (scrolling) scrollbar.onScrollWheel(event);
        });
        root.style(style -> style.background((graphics, mouseX, mouseY, left, top, width, height, ticks) -> {
            var background = UpgradeBackground.get(scrolling);
            sprites.computeIfAbsent(background.top(), WirelessNativeControls::sprite).draw(graphics, mouseX, mouseY,
                    left, top, background.top().width(), background.top().height(), ticks);
            for (int row = 0; row < visibleRows - 2; row++) {
                var middle = background.middle();
                sprites.computeIfAbsent(middle, WirelessNativeControls::sprite).draw(graphics, mouseX, mouseY,
                        left, top + PADDING + SLOT_SIZE + row * SLOT_SIZE, middle.width(), middle.height(), ticks);
            }
            var bottom = background.bottom();
            sprites.computeIfAbsent(bottom, WirelessNativeControls::sprite).draw(graphics, mouseX, mouseY,
                    left, top + PADDING + (visibleRows - 1) * SLOT_SIZE, bottom.width(), bottom.height(), ticks);
        }));
        root.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> {
            float mouseX = event.x - root.getPositionX() + x;
            float mouseY = event.y - root.getPositionY() + y;
            for (var slot : slots) {
                if (slot.isActive() && slot.hasItem()
                        && mouseX >= slot.x - 1 && mouseX < slot.x + 17
                        && mouseY >= slot.y - 1 && mouseY < slot.y + 17) return;
            }
            var hover = event.hoverTooltips == null ? HoverTooltips.empty() : event.hoverTooltips;
            event.hoverTooltips = hover.append(tooltips.toArray(Component[]::new));
        });
        scrollbar.setId("upgradeScrollbar");
        root.addChild(scrollbar);
        updateBeforeRender();
    }

    public static WirelessUpgradesPanel attach(WidgetContainer widgets, AEBaseMenu menu, WTMenuHost host) {
        var slots = new ArrayList<>(menu.getSlots(AE2wtlibSlotSemantics.SINGULARITY));
        slots.addAll(menu.getSlots(SlotSemantics.UPGRADE));
        return new WirelessUpgradesPanel(slots, host);
    }

    public void mount(UIElement parent, ScreenStyle style, Rect2i screen) {
        mount(parent, style, screen, maxRows);
    }

    public void mount(UIElement parent, ScreenStyle style, Rect2i screen, int maxRows) {
        this.maxRows = maxRows;
        setPosition(style.getWidget("scrollingUpgrades").resolve(screen));
        scrollPosition = style.getWidget("upgradeScrollbar").resolve(screen);
        root.setId("scrollingUpgrades");
        parent.addChild(root);
        updateBeforeRender();
    }

    public void onRemoved() {
        root.removeSelf();
    }

    public void setMaxRows(int maxRows) {
        this.maxRows = maxRows;
        updateBeforeRender();
    }

    public void setPosition(Point position) {
        x = position.getX();
        y = position.getY();
    }

    public void setSize(int width, int height) {}

    public Rect2i getBounds() {
        return new Rect2i(x, y, PANEL_WIDTH + (scrolling ? 5 : 0), 2 * PADDING + visibleRows * SLOT_SIZE);
    }

    public void addExclusionZones(List<Rect2i> zones, Rect2i screen) {
        zones.add(Rects.expand(Rects.move(getBounds(), screen.getX(), screen.getY()), 2));
    }

    public void updateBeforeRender() {
        var singularity = (AppEngSlot) slots.getFirst();
        boolean enabled = singularity.isSlotEnabled();
        singularity.setSlotEnabled(true);
        boolean empty = singularity.getItem().isEmpty();
        singularity.setSlotEnabled(enabled);
        singularityHidden = empty && !AE2wtlibAPI.hasQuantumBridgeCard(upgrades);
        int count = 0;
        for (var slot : slots) if (slot instanceof AppEngSlot) count++;
        if (singularityHidden) count--;
        visibleRows = Math.min(maxRows, count);
        scrolling = count > maxRows;
        scrollbar.setRange(0, count - visibleRows, 1);
        updateSlotPositions();
        var bounds = getBounds();
        LdlibScreens.at(root, x, y, bounds.getWidth(), bounds.getHeight());
        root.setVisible(visibleRows > 0);
        scrollbar.setVisible(scrolling);
        scrollbar.setGeometry(scrollPosition.getX() - x, scrollPosition.getY() - y,
                Math.max(0, visibleRows * SLOT_SIZE - 2));
    }

    private void updateSlotPositions() {
        int index = 0;
        int slotY = y + PADDING;
        int firstRow = scrollbar.getCurrentScroll();
        for (var entry : slots) {
            if (!(entry instanceof AppEngSlot slot)) continue;
            if (entry == slots.getFirst() && singularityHidden) {
                slot.setSlotEnabled(false);
                continue;
            }
            slot.setSlotEnabled(firstRow <= index && index < firstRow + maxRows);
            index++;
            if (slot.isActive()) {
                slot.x = x + 1;
                slot.y = slotY + 1;
                slotY += SLOT_SIZE;
            }
        }
    }

}
