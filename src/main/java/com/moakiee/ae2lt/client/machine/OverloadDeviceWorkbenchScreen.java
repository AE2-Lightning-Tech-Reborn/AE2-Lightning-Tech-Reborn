package com.moakiee.ae2lt.client.machine;

import static com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu.*;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.glfw.GLFW;

import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.Scrollbar;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.phase.PhaseUi;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;

public final class OverloadDeviceWorkbenchScreen extends AbstractContainerScreen<OverloadDeviceWorkbenchMenu> {
    private static final int GUI_WIDTH = 256, GUI_HEIGHT = 219;
    private static final int LIGHT = 0xffffffff, INK = 0xff102840;
    private final Scrollbar assembly = new Scrollbar(Scrollbar.SMALL);
    private final Scrollbar forge = new Scrollbar(Scrollbar.SMALL);
    private final Scrollbar recovery = new Scrollbar(Scrollbar.SMALL);
    private final Scrollbar confirmation = new Scrollbar(Scrollbar.SMALL);
    private final WorkbenchOrders orders = new WorkbenchOrders();
    private ModularUI workbenchUi;
    private UIElement workbenchBackground;
    private PhaseUi ui;
    private PhasePackets.View drawnView;
    private int selected = -1, lastParent = -1, highlight = -1, drawnRevision, missing;
    private long selectedAt, highlightUntil;
    private boolean consumed, scrolling;
    private ItemStack selectedStack = ItemStack.EMPTY;

    public OverloadDeviceWorkbenchScreen(OverloadDeviceWorkbenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = GUI_WIDTH;
        imageHeight = GUI_HEIGHT;
    }

    @Override protected void init() {
        if (workbenchUi != null) {
            workbenchUi.onRemoved();
            workbenchUi = null;
        }
        super.init();
        topPos = Math.max(0, Math.min(topPos, height - imageHeight - 21));
        var style = StyleManager.loadStyleDoc("/screens/common/common.json");
        ui = new PhaseUi(font, style);
        ui.setOrigin(leftPos, topPos);
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(l -> l.width(imageWidth).height(imageHeight));
        workbenchBackground = LdlibScreens.background(root,
                (graphics, mouseX, mouseY, x, y, w, h, partial) -> drawWorkbench(graphics, partial, (int) mouseX, (int) mouseY),
                imageWidth, imageHeight);
        orders.init(root, style, font);
        workbenchUi = LdlibScreens.embed(this, root, this::addRenderableWidget);
    }

    @Override public void removed() {
        if (workbenchUi != null) {
            workbenchUi.onRemoved();
            workbenchUi = null;
        }
        super.removed();
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase." + key, args);
    }

    private static Component label(String key) {
        return tr("station." + key);
    }

    private static Component deviceText(String key, Object... args) {
        return Component.translatable("ae2lt.overload_device_workbench.screen." + key, args);
    }

    private List<Row> rows(String section) {
        return menu.stationView == null ? List.of() : menu.stationView.rows().stream()
                .filter(row -> row.section().equals(section)).toList();
    }

    private void send(PhasePackets.Button action) {
        if (action != null) send(action.action(), action.position());
    }

    private void send(int action, int position) {
        if (drawnView == null || drawnView != menu.stationView) return;
        PacketDistributor.sendToServer(new PhasePackets.Request(drawnView.session(), action, hasShiftDown(), "", position));
    }

    private void go(String action) { menu.navigate(action, 0); }

    @Override protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        LdlibScreens.renderBackground(workbenchBackground, graphics, leftPos, topPos,
                imageWidth, imageHeight, mouseX, mouseY, partial);
    }

    private void drawWorkbench(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        drawnRevision = menu.revision;
        drawnView = menu.stationView;
        ui.setOrigin(leftPos, topPos);
        ui.begin(menu.confirming() ? -1 : mouseX, menu.confirming() ? -1 : mouseY, partial);
        ui.frame(graphics, leftPos, topPos, imageWidth, imageHeight);
        int left = leftPos + 7, top = topPos + 34;
        if (menu.isPhaseWorkbench()) {
            int titleLimit = Math.min(font.width(title), 124);
            ui.text(graphics, title, left, topPos + 5, titleLimit, ui.dark);
            var view = menu.stationView;
            boolean recover = !rows("bank").isEmpty() && menu.forging == 0;
            var bank = menu.bankAccess == 0 ? label("denied") : view == null ? tr("storage") : view.bank();
            String suffix = recover ? " ▾" : "";
            int bankMax = Math.max(48, 242 - titleLimit - 8);
            var display = Component.literal(ui.fit(bank, Math.max(24, bankMax - font.width(suffix))) + suffix);
            int displayWidth = font.width(display);
            ui.text(graphics, display, left + 242 - displayWidth, topPos + 5, bankMax, ui.dark);
            int hitWidth = Math.min(bankMax, Math.max(displayWidth + 4, 48));
            ui.area("recover", left + 242 - hitWidth, topPos + 4, hitWidth, 13, recover ? () -> go("recover") : null,
                    bank.copy().append("\n").append(label(menu.bankAccess == 2 ? "manager" : menu.bankAccess == 1 ? "readonly" : "denied")));
            if (view != null) missing = orders.count(view);
            tab(graphics, "assembly", ASSEMBLY, 0, 53, label("assembly"));
            tab(graphics, "library", LIBRARY, 55, 54, tr("storage"));
            tab(graphics, "orders", ORDERS, 111, 61,
                    tr("ui.incomplete").copy().append(missing > 0 ? " " + missing : ""));
            var network = label(menu.gridConnected == 0 ? "offline" : "online");
            ui.text(graphics, network, left + 176, topPos + 19, 66, ui.dark);
            ui.area("network", left + 176, topPos + 15, 66, 16, null, network);
        } else {
            ui.text(graphics, title, left, topPos + 5, 240, ui.dark);
            ui.text(graphics, label("assembly"), left, topPos + 23, 220, ui.dark);
        }
        ui.rule(graphics, left, top - 3, 242);
        if (lastParent >= 0 && menu.parent < 0 && menu.tab == LIBRARY) {
            highlight = lastParent;
            highlightUntil = Util.getMillis() + 800;
        }
        lastParent = menu.parent;
        if (menu.recovering != 0 || menu.forging != 0) {
            orders.hideSearch();
            actionPanel(graphics, left, top);
        } else if (menu.tab == ORDERS) {
            if (menu.stationView != null) orders.render(ui, graphics, left, top, menu.stationView, this::send);
            else orders.hideSearch();
        } else if (menu.gridVisible()) {
            orders.hideSearch();
            grid(graphics, left, top);
        } else {
            orders.hideSearch();
            assembly(graphics, left, top);
        }
        for (var slot : menu.slots) {
            if (!slot.isActive()) continue;
            GuiSprite.COMMON_SLOT.draw(graphics, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18);
        }
        ui.text(graphics, playerInventoryTitle, left + 1, topPos + 143, 73, ui.dark);
        if (menu.stationView != null && !menu.stationView.status().getString().isBlank()) {
            var message = menu.stationView.status();
            ui.text(graphics, message, left + 1, topPos + 158, 72, menu.stationView.failed() ? 0xff932f25 : ui.dark);
            ui.area("status", left, topPos + 154, 73, 16, null, message);
        } else if (menu.hasDeviceInserted() && menu.tab == ASSEMBLY && menu.energyCapacity > 0) {
            var energy = deviceText("energy_summary", menu.energyStored, menu.energyCapacity);
            ui.text(graphics, energy, left + 1, topPos + 158, 72, ui.dark);
            ui.area("energy", left, topPos + 154, 73, 16, null, energy);
        }
    }

    private void tab(GuiGraphics graphics, String id, int tab, int offset, int width, Component title) {
        ui.tabButton(graphics, id, leftPos + 7 + offset, topPos + 15, width, title,
                tab == menu.tab && menu.recovering == 0, () -> go(id), null);
    }

    private void moduleActions(GuiGraphics graphics, int right, int top, int width, int index, boolean projected, boolean mythic) {
        int start = right - (mythic ? width * 2 + 2 : width);
        ui.button(graphics, "inventory:" + index, start, top, width, tr("b.inventory"), false,
                () -> menu.navigate(projected ? "projected" : "manage", index),
                projected ? tr("equipment_phase_modules_hint") : tr("workbench.manage_hint"));
        if (mythic) ui.button(graphics, "manage:" + index, right - width, top, width, tr("b.manage"), false,
                () -> menu.navigate(projected ? "projected_forge" : "forge", index), tr("workbench.forge_hint"));
    }

    private void mythicTabs(GuiGraphics graphics, int left, int top) {
        boolean managing = menu.forging != 0;
        ui.tabButton(graphics, "gems", left, top, 46, tr("b.inventory"), !managing,
                () -> { if (managing) go("gems"); }, tr("section.gems"));
        ui.tabButton(graphics, "forge", left + 48, top, 46, tr("b.manage"), managing,
                () -> { if (!managing) go("forge"); }, tr("workbench.forge_hint"));
    }

    private void assembly(GuiGraphics graphics, int left, int top) {
        ui.panel(graphics, left, top, 72, 100);
        ui.text(graphics, deviceText("slot.device"), left + 26, top + 15, 44, LIGHT);
        if (menu.getSlot(1).isActive()) ui.text(graphics, deviceText("slot.core"), left + 26, top + 43, 44, LIGHT);
        ui.text(graphics, deviceText("slot.module"), left + 26, top + 71, 44, LIGHT);
        if (menu.installProgress > 0) {
            GuiSprite.COMMON_SLIDER_TRACK.draw(graphics, left + 6, top + 90, 60, 3);
            GuiSprite.COMMON_ACCENT_EMERALD.draw(graphics, left + 6, top + 90, 60 * menu.installProgress / INSTALL_TICKS, 3);
        }
        var modules = menu.getInstalledModuleList();
        if (selected >= modules.size() || selected >= 0 && !ItemStack.isSameItemSameComponents(modules.get(selected), selectedStack)) selected = -1;
        var projected = rows("projected");
        int list = left + 79;
        boolean bound = menu.getSlot(0).getItem().has(ModDataComponents.PHASE_OWNER);
        var status = !menu.hasDeviceInserted() ? label("empty") : !menu.hasCoreInstalled() && menu.getSlot(1).isActive() ? tr("core_first")
                : !bound ? deviceText("modules", modules.size()) : !menu.isPhaseWorkbench() ? tr("bound")
                : menu.bankAccess == 0 ? label("denied") : label(menu.linkedHere != 0 ? "bound" : "other");
        boolean inventory = selected >= 0 && menu.canManage(modules.get(selected));
        boolean mythic = inventory && ModuleInventory.mythic(modules.get(selected));
        int statusWidth = mythic ? 65 : inventory ? 107 : 162;
        ui.text(graphics, mythic ? selectedStack.getHoverName() : status, list, top + 5, statusWidth, ui.dark);
        ui.area("status", list, top, statusWidth, 16, null, status);
        if (inventory) moduleActions(graphics, list + 162, top, mythic ? 46 : 52, selected, false, mythic);
        int count = modules.size() + projected.size() + (projected.isEmpty() ? 0 : 1);
        int first = ui.scroll(graphics, assembly, list, top + 18, 163, 83, count - 4);
        int width = count > 4 ? 153 : 162;
        for (int index = first; index < Math.min(first + 4, count); index++) {
            int row = top + 19 + (index - first) * 20;
            if (index == modules.size()) {
                ui.text(graphics, label("projection"), list + 3, row + 6, width - 6, ui.dark);
                continue;
            }
            int projection = index - modules.size() - 1;
            var preview = projection < 0 ? null : projected.get(projection);
            var item = preview == null ? modules.get(index) : preview.icon().getDefaultInstance();
            boolean light = ui.row(graphics, list, row, width, 19, selected == index, 0);
            graphics.renderItem(item, list + 3, row + 1);
            boolean open = preview != null && preview.state() == 1 && ModuleInventory.managed(item);
            boolean projectedMythic = open && ModuleInventory.mythic(item);
            int space = preview == null ? 38 : !open ? 0 : projectedMythic ? 84 : 42;
            var name = preview == null ? item.getHoverName().copy().append(" " + (ModuleInventory.managed(item)
                    ? ModuleInventory.contents(item).size() + "/128" : item.getCount() + "/" + menu.getModuleMaxInstallAmount(item))) : preview.title();
            ui.text(graphics, name, list + 21, row + 6, width - space - 24, light ? INK : LIGHT);
            int target = index;
            ui.area("module:" + index, list, row, width - space, 19, preview == null ? () -> select(target, item, false) : null,
                    preview == null ? name : name.copy().append("\n").append(preview.hint()));
            if (preview == null) ui.button(graphics, "remove:" + index, list + width - 37, row + 1, 36,
                    label("remove"), false, () -> menu.requestUninstall(target, hasShiftDown()),
                    deviceText("uninstall_one").copy().append("\n").append(deviceText("uninstall_all")));
            else if (open) moduleActions(graphics, list + width - 1, row + 1, 40, projection, true, projectedMythic);
        }
    }

    private void select(int index, ItemStack item, boolean direct) {
        long now = Util.getMillis();
        if (menu.canManage(item) && (direct || selected == index && now - selectedAt < 300)) menu.navigate("manage", index);
        selected = index;
        selectedStack = item.copy();
        selectedAt = now;
    }

    private void grid(GuiGraphics graphics, int left, int top) {
        var module = Item.byId(menu.moduleItem).getDefaultInstance();
        int right = left + 79;
        boolean standalone = menu.tab == ASSEMBLY && menu.parent < 0 && menu.standalone();
        ui.panel(graphics, left, top, 72, 100);
        if (menu.parent >= 0 || !menu.managedId.isEmpty()) back(graphics, left + 3, top + 3);
        else if (!standalone) ui.centered(graphics, tr("section.stored"), left, top + 9, 72, LIGHT);
        if (!standalone && !module.isEmpty()) graphics.renderItem(module, left + 28, top + 24);
        if (standalone) ui.text(graphics, deviceText("slot.module"), left + 27, top + 15, 43, LIGHT);
        ui.centered(graphics, Component.literal(menu.used + " / " + menu.capacity), left, top + 45, 72, LIGHT);
        GuiSprite.COMMON_SLIDER_TRACK.draw(graphics, left + 6, top + 59, 60, 3);
        if (menu.used > 0) GuiSprite.COMMON_ACCENT_EMERALD.draw(graphics, left + 6, top + 59,
                Math.max(1, 60 * menu.used / menu.capacity), 3);
        var mode = menu.editable == 0 ? label("readonly") : label(module.isEmpty() ? "originals" : ModuleInventory.mythic(module) ? "gems" : "books");
        ui.centered(graphics, mode, left, top + 74, 72, LIGHT);
        ui.area("mode", left, top + 65, 72, 30, null, menu.editable == 0 ? tr("storage_member") : mode);
        if (!menu.managedId.isEmpty() || menu.parent >= 0 && menu.linkedHere != 0) {
            sealedUpgrades(graphics, module, left, top + 86);
        }
        if (menu.mythicAvailable != 0) mythicTabs(graphics, right, top + 1);
        else {
            var name = module.isEmpty() ? tr("storage") : module.getHoverName();
            ui.text(graphics, name, right, top + 5, 94, ui.dark);
            ui.area("name", right, top, 94, 18, null, name);
        }
        int pages = Math.ceilDiv(menu.capacity, PAGE_SIZE);
        int page = menu.page;
        ui.button(graphics, "previous", right + 97, top + 1, 16, Component.literal("<"), false,
                page > 0 ? () -> menu.navigate("page", page - 1) : null, null);
        ui.centered(graphics, Component.literal((page + 1) + "/" + pages), right + 113, top + 5, 33, ui.dark);
        ui.button(graphics, "next", right + 146, top + 1, 16, Component.literal(">"), false,
                page + 1 < pages ? () -> menu.navigate("page", page + 1) : null, null);
        for (int cell = 0; cell < PAGE_SIZE; cell++) {
            var slot = menu.getSlot(GRID_START + cell);
            if (!slot.isActive()) GuiSprite.COMMON_DIMMER.overlay(graphics, leftPos + slot.x, topPos + slot.y, 16, 16);
        }
    }

    private void sealedUpgrades(GuiGraphics graphics, ItemStack module, int left, int top) {
        var device = menu.getSlot(0).getItem();
        boolean mythic = ModuleInventory.mythic(module);
        var book = PhaseEnchantments.equipmentBook(device);
        if (!ModuleInventory.managed(module) || (mythic ? !device.has(ModDataComponents.SEALED_MYTHIC) : book.isEmpty())) return;
        String key = mythic ? "sealed_mythic" : "sealed_book";
        var hint = tr(key + "_hint").copy();
        if (!mythic) {
            for (var entry : book.entrySet()) hint.append("\n").append(Enchantment.getFullname(entry.getKey(), entry.getIntValue()));
        }
        ui.centered(graphics, tr(key), left, top, 72, 0xffffd779);
        ui.area("sealed", left, top - 2, 72, 13, null, hint);
    }

    private void back(GuiGraphics graphics, int left, int top) {
        ui.button(graphics, "back", left, top, 66, tr("b.back"), false, () -> go("back"), null);
    }

    private void actionPanel(GuiGraphics graphics, int left, int top) {
        boolean processing = menu.forging != 0;
        if (menu.stationView == null) return;
        var rows = processing ? menu.stationView.rows().stream().filter(row -> row.page() == PhasePackets.Page.FORGE).toList() : rows("bank");
        if (processing) {
            if (menu.parent >= 0 || !menu.managedId.isEmpty()) back(graphics, left + 3, top + 1);
            else ui.text(graphics, tr("mythic"), left + 3, top + 5, 69, ui.dark);
            mythicTabs(graphics, left + 79, top + 1);
            if (!rows.isEmpty() && rows.size() <= 3) {
                var cost = rows.getFirst().hint();
                ui.text(graphics, cost, left + 3, top + 88, 236, ui.dark);
                ui.area("cost", left, top + 82, 242, 18, null, cost);
            }
        } else {
            back(graphics, left, top);
            ui.text(graphics, label("recover"), left + 72, top + 4, 165, ui.dark);
        }
        int visible = processing && rows.size() <= 3 ? 3 : 4;
        int height = visible * PhaseUi.ROW + 2;
        int rowWidth = rows.size() > visible ? 232 : 242;
        ui.panel(graphics, left, top + 18, rowWidth, height);
        int first = ui.scroll(graphics, processing ? forge : recovery, left, top + 18, 242, height, rows.size() - visible);
        if (rows.isEmpty()) ui.centered(graphics, label("changed"), left + 4, top + 14 + height / 2, rowWidth - 8, PhaseUi.MUTED);
        for (int index = first; index < Math.min(rows.size(), first + visible); index++) {
            var row = rows.get(index);
            int rowTop = top + 19 + (index - first) * 20;
            boolean light = ui.row(graphics, left, rowTop, rowWidth, 19, row.check() == 1, 0);
            graphics.renderItem(row.icon().getDefaultInstance(), left + 3, rowTop + 1);
            var hint = row.title().copy().append("\n").append(row.hint());
            int end = left + rowWidth;
            for (var button : row.buttons()) {
                end -= 54;
                ui.button(graphics, button.label() + index, end, rowTop + 1, 52, tr("b." + button.label()), false, () -> send(button), hint);
            }
            ui.text(graphics, row.title(), left + 22, rowTop + 6, end - left - 25, light ? INK : LIGHT);
            ui.area("action:" + index, left, rowTop, end - left, 19, row.click() == null ? null : () -> send(row.click()), hint);
        }
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!menu.gridVisible()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 180);
        for (int cell = 0; cell < PAGE_SIZE; cell++) {
            var slot = menu.getSlot(GRID_START + cell);
            int position = menu.page * PAGE_SIZE + cell;
            if (!slot.isActive()) continue;
            if (menu.editable == 0 || position >= menu.usable) GuiSprite.COMMON_DIMMER.overlay(graphics, slot.x, slot.y, 16, 16);
            if (menu.tab != LIBRARY || menu.parent >= 0) continue;
            if (ModuleInventory.managed(slot.getItem())) GuiSprite.COMMON_ACCENT_SKY.draw(graphics, slot.x, slot.y + 14, 16, 2);
            if (position == highlight && Util.getMillis() < highlightUntil)
                GuiSprite.COMMON_SLOT_SELECTED.draw(graphics, slot.x - 2, slot.y - 2, 20, 20);
        }
        graphics.pose().popPose();
    }

    @Override protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        if (menu.isCoreSlot(hoveredSlot) && !hoveredSlot.mayPickup(minecraft.player)) lines.add(tr("core_locked").copy().withStyle(ChatFormatting.YELLOW));
        if (hoveredSlot != null && isGridSlot(hoveredSlot.index)) {
            if (hoveredSlot.index - GRID_START + menu.page * PAGE_SIZE >= menu.usable) lines.add(tr("unavailable"));
            else if (menu.tab == LIBRARY && menu.parent < 0 && ModuleInventory.managed(stack)) lines.add(label("inside").copy().withStyle(ChatFormatting.AQUA));
        }
        return lines;
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        if (!menu.confirming()) {
            renderTooltip(graphics, mouseX, mouseY);
            ui.tooltip(graphics);
            return;
        }
        ui.begin(mouseX, mouseY, partial);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        GuiSprite.COMMON_DIMMER.overlay(graphics, leftPos + 2, topPos + 2, imageWidth - 4, imageHeight - 4);
        ui.frame(graphics, leftPos + 8, topPos + 35, 240, 156);
        ui.text(graphics, tr("ui.confirm_title"), leftPos + 16, topPos + 44, 210, ui.dark);
        ui.paragraph(graphics, confirmation, menu.stationView.prompt(), leftPos + 16, topPos + 58, 224, 100);
        ui.button(graphics, "cancel", leftPos + 83, topPos + 165, 75, tr("b.cancel"), false, () -> send(PhasePackets.CANCEL, 0), null);
        ui.button(graphics, "confirm", leftPos + 162, topPos + 165, 75, tr("b.confirm"), false, () -> send(PhasePackets.CONFIRM, 0), null);
        graphics.pose().popPose();
    }

    private boolean orderPanel() { return menu.tab == ORDERS && menu.recovering == 0 && menu.stationView != null; }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (isQuickCrafting) return super.mouseClicked(mouseX, mouseY, button);
        consumed = true;
        if (drawnRevision != menu.revision || drawnView != menu.stationView) return true;
        if (!menu.confirming() && orderPanel() && orders.mouseClicked(mouseX, mouseY, button)) {
            if (workbenchUi != null) {
                setFocused(workbenchUi.getWidget());
                workbenchUi.getWidget().mouseClicked(mouseX, mouseY, button);
            }
            return true;
        }
        if (ui.startDrag(mouseX, mouseY, button)) { scrolling = true; return true; }
        var hit = ui.under(mouseX, mouseY);
        if (hit != null) {
            if (button == 0 && hit.run() != null) hit.run().run();
            if (button == 1 && menu.getCarried().isEmpty() && hit.id().startsWith("module:") && hit.run() != null) {
                int index = Integer.parseInt(hit.id().substring(7));
                var modules = menu.getInstalledModuleList();
                if (index < modules.size()) select(index, modules.get(index), true);
            }
            return true;
        }
        if (menu.confirming()) return true;
        if (menu.gridVisible()) {
            for (int cell = 0; cell < PAGE_SIZE; cell++) {
                var slot = menu.getSlot(GRID_START + cell);
                if (!slot.isActive() || !isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY)) continue;
                if (button == 1 && menu.getCarried().isEmpty() && menu.tab == LIBRARY && menu.parent < 0
                        && ModuleInventory.managed(slot.getItem())) menu.navigate("enter", cell);
                else if (button <= 1) menu.transfer(slot.index, button, hasShiftDown());
                return true;
            }
        }
        consumed = false;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override protected void slotClicked(Slot slot, int index, int button, ClickType type) {
        if (menu.confirming() || isGridSlot(index)) return;
        if (menu.gridVisible() && type == ClickType.QUICK_MOVE && index >= 3 && index < GRID_START) menu.transfer(index, button, true);
        else super.slotClicked(slot, index, button, type);
    }

    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (scrolling) ui.drag(mouseX, mouseY, button, true);
        scrolling = false;
        if (consumed) { consumed = false; return true; }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (scrolling) ui.drag(mouseX, mouseY, button, false);
        return consumed || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (menu.gridVisible() && !menu.confirming() && !isQuickCrafting && vertical != 0
                && isHovering(GRID_X, GRID_Y, 162, 72, mouseX, mouseY)) {
            int page = menu.page + (vertical < 0 ? 1 : -1);
            if (page >= 0 && page < Math.ceilDiv(menu.capacity, PAGE_SIZE)) menu.navigate("page", page);
            return true;
        }
        ui.wheel(mouseX, mouseY, vertical);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (menu.confirming()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) send(PhasePackets.CANCEL, 0);
            if (key == GLFW.GLFW_KEY_ENTER) send(PhasePackets.CONFIRM, 0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (orderPanel() && orders.back()) return true;
            if (menu.parent >= 0 || !menu.managedId.isEmpty() || menu.forging != 0 || menu.recovering != 0) {
                go("back");
                return true;
            }
        }
        if (orderPanel() && orders.isSearchFocused()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) return orders.back();
            if (workbenchUi != null) workbenchUi.getWidget().keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean charTyped(char character, int modifiers) {
        if (!menu.confirming() && orderPanel() && orders.isSearchFocused()) {
            if (workbenchUi != null) workbenchUi.getWidget().charTyped(character, modifiers);
            return true;
        }
        return super.charTyped(character, modifiers);
    }
}
