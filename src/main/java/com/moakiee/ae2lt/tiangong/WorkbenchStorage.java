package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu.*;

import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.registry.ModDataComponents;

public final class WorkbenchStorage {
    private final OverloadDeviceWorkbenchMenu menu;
    private final OverloadDeviceWorkbenchBlockEntity station;
    private final ServerPlayer player;
    private final SimpleContainer visible = new SimpleContainer(PAGE_SIZE) {
        @Override public int getMaxStackSize(ItemStack stack) { return 64; }
    };
    private PhaseSession library;
    private PhaseSession local;
    private PhaseStorage.Bank bank;
    private long bankRevision;
    private int shown = -1;
    private int libraryPage;
    private ItemStack opened = ItemStack.EMPTY;

    public WorkbenchStorage(OverloadDeviceWorkbenchMenu menu, OverloadDeviceWorkbenchBlockEntity station, Player player) {
        this.menu = menu;
        this.station = station;
        this.player = player instanceof ServerPlayer serverPlayer ? serverPlayer : null;
    }

    public Slot slot(int cell) {
        return new Slot(visible, cell, GRID_X + cell % 9 * 18, GRID_Y + cell / 9 * 18) {
            @Override public boolean isActive() { return menu.gridVisible() && menu.page * PAGE_SIZE + cell < menu.capacity; }
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public int getMaxStackSize() { return 64; }
        };
    }

    public void close() {
        PhaseSession.close(local);
        PhaseSession.close(library);
    }

    public boolean hint(String key) {
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.phase.station." + key), true);
        return false;
    }

    public boolean current(int revision) {
        if (revision != shown || menu.revision != shown || !menu.deviceUnchanged()
                || local == null && bank != null && (!library.valid() || bank.revision != bankRevision)
                || local != null && !local.valid()) return hint("changed");
        return true;
    }

    public boolean acceptsAction(PhaseSession session, int action) {
        if (session != (local == null ? library : local) || !session.valid() || !current(menu.revision)) return false;
        if (menu.confirming()) return action == PhasePackets.CONFIRM || action == PhasePackets.CANCEL;
        if (action < 0 || menu.stationView == null) return false;
        var page = menu.recovering != 0 ? PhasePackets.Page.EQUIPMENT : menu.forging != 0 ? PhasePackets.Page.FORGE
                : menu.tab == ORDERS ? PhasePackets.Page.ORDERS : null;
        for (var row : menu.stationView.rows()) {
            if (row.page() != page || menu.recovering != 0 && !row.section().equals("bank")) continue;
            if (row.action() == action || row.buttons().stream().anyMatch(button -> button.action() == action)) return true;
        }
        return false;
    }

    private int originalIndex(int position) {
        if (bank != null) for (int index = 0; index < bank.originals.size(); index++) {
            if (bank.position(index) == position) return index;
        }
        return -1;
    }

    private ItemStack module() {
        if (menu.parent < 0) return menu.tab == ASSEMBLY ? menu.managedModule() : ItemStack.EMPTY;
        int index = originalIndex(menu.parent);
        return index < 0 ? ItemStack.EMPTY : bank.originals.get(index);
    }

    private ItemStack mythicTarget() {
        if (menu.recovering != 0 || menu.tab == ORDERS) return ItemStack.EMPTY;
        if (menu.parent >= 0 || menu.tab == ASSEMBLY && !menu.assemblyRoot()) {
            var current = module();
            return ModuleInventory.mythic(current) && current.getCount() == 1 ? current : ItemStack.EMPTY;
        }
        if (menu.tab == LIBRARY || menu.linkedHere != 0) {
            if (bank == null) return ItemStack.EMPTY;
            var target = ItemStack.EMPTY;
            for (var candidate : bank.originals) {
                if (!ModuleInventory.mythic(candidate)) continue;
                if (!target.isEmpty() || candidate.getCount() != 1) return ItemStack.EMPTY;
                target = candidate;
            }
            return target;
        }
        return ModuleInventory.installed(station.getInstalledDevice()).stream()
                .filter(ModuleInventory::mythic).filter(menu::canManage).findFirst().orElse(ItemStack.EMPTY);
    }

    private void root(int tab) {
        menu.tab = tab;
        menu.parent = -1;
        menu.managedId = "";
        menu.forging = 0;
        menu.recovering = 0;
        menu.page = tab == LIBRARY ? libraryPage : 0;
        opened = ItemStack.EMPTY;
    }

    public boolean navigate(String action, int index) {
        switch (action) {
            case "page" -> {
                if (!menu.gridVisible() || index < 0 || index >= Math.ceilDiv(menu.capacity, PAGE_SIZE)) return false;
                menu.page = index;
                if (menu.tab == LIBRARY && menu.parent < 0) libraryPage = index;
            }
            case "assembly" -> root(ASSEMBLY);
            case "orders", "library", "recover" -> {
                if (bank == null) return hint("denied");
                if (action.equals("recover")) {
                    if (!library.manages() || menu.forging != 0) return false;
                    menu.recovering = 1;
                } else root(action.equals("orders") ? ORDERS : LIBRARY);
            }
            case "back" -> {
                if (menu.recovering != 0) menu.recovering = 0;
                else if (menu.forging != 0) menu.forging = 0;
                else root(menu.tab);
            }
            case "enter", "projected" -> {
                if (bank == null || menu.parent >= 0 || menu.recovering != 0) return false;
                int target = -1;
                if (action.equals("enter")) {
                    if (menu.tab != LIBRARY || index < 0 || index >= PAGE_SIZE) return false;
                    target = originalIndex(menu.page * PAGE_SIZE + index);
                } else {
                    if (!menu.assemblyRoot() || menu.linkedHere != 1) return false;
                    var rows = menu.stationView.rows().stream().filter(row -> row.section().equals("projected")).toList();
                    if (index < 0 || index >= rows.size() || rows.get(index).state() != 1) return false;
                    for (int original = 0; original < bank.originals.size(); original++) {
                        if (bank.originals.get(original).is(rows.get(index).icon())) { target = original; break; }
                    }
                }
                if (target < 0) return false;
                var item = bank.originals.get(target);
                if (!ModuleInventory.managed(item) || item.getCount() != 1) return false;
                opened = item;
                menu.parent = bank.position(target);
                menu.page = 0;
            }
            case "forge" -> {
                if (menu.forging != 0) return false;
                var target = mythicTarget();
                if (target.isEmpty()) return false;
                if (menu.parent < 0 && (menu.tab == LIBRARY || menu.linkedHere != 0)) {
                    int original = bank.originals.indexOf(target);
                    if (original < 0) return false;
                    opened = target;
                    menu.parent = bank.position(original);
                    menu.page = 0;
                } else if (menu.assemblyRoot()) {
                    menu.managedId = station.moduleTypeId(target);
                    menu.page = 0;
                }
                menu.forging = 1;
            }
            case "gems" -> menu.forging = 0;
            default -> { return false; }
        }
        return true;
    }

    public void refresh(boolean force) {
        if (player == null) return;
        if (!force && shown == menu.revision && (local != null || bank == null || library.valid() && bank.revision == bankRevision)
                && (local == null || local.valid()) && (!station.isPhaseWorkbench() || bank != null || player.tickCount % 20 != 0)) return;
        if (!menu.canEdit()) {
            close();
            library = null;
            bank = null;
            local = null;
            root(ASSEMBLY);
            menu.bankAccess = 0;
            menu.mythicAvailable = 0;
            menu.capacity = 0;
            visible.clearContent();
            shown = -1;
            return;
        }
        var previous = bank;
        if (station.isPhaseWorkbench() && !(menu.forging != 0 && menu.parent < 0)) {
            if (library == null || library.bank() == null) {
                PhaseSession.close(library);
                library = new PhaseSession(player, station, false);
            }
            bank = library.bank();
        }
        if (previous != bank) {
            libraryPage = 0;
            if (previous != null) {
                root(ASSEMBLY);
                hint("changed");
            }
        }
        if (menu.parent >= 0 && module() != opened || menu.forging != 0 && !ModuleInventory.mythic(module())) {
            root(menu.tab);
            hint("changed");
        }
        menu.linkedHere = bank != null && library.owner.equals(station.getInstalledDevice().get(ModDataComponents.PHASE_OWNER)) ? 1 : 0;
        boolean localForge = menu.forging != 0 && menu.parent < 0;
        if (local != null && (!localForge || !local.valid())) {
            PhaseSession.close(local);
            local = null;
            if (localForge) menu.forging = 0;
        }
        if (menu.forging != 0 && menu.parent < 0) {
            if (local == null) {
                var temporary = new PhaseStorage.Bank("", 0);
                temporary.originals.add(module().copy());
                local = new PhaseSession(player, station, false, temporary);
            }
            local.attach(menu, 0);
        } else if (bank != null) {
            library.attach(menu, menu.forging != 0 ? originalIndex(menu.parent) : -1);
        } else if (menu.stationView != null) {
            menu.stationView = null;
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new PhasePackets.StationView(menu.containerId, PhasePackets.View.closed(Component.empty())));
        }
        menu.bankAccess = bank == null ? 0 : library.context != null && library.manages() ? 2 : 1;
        menu.mythicAvailable = mythicTarget().isEmpty() ? 0 : 1;
        bankRevision = bank == null ? 0 : bank.revision;
        visible.clearContent();
        menu.capacity = menu.used = menu.moduleItem = menu.usable = 0;
        if (menu.gridVisible()) showPage();
        shown = ++menu.revision;
    }

    private boolean inBank() {
        return menu.tab == LIBRARY || menu.parent >= 0;
    }

    private List<ItemStack> cells(ItemStack module) {
        return module.isEmpty() ? bank.slots() : ModuleInventory.slots(module);
    }

    private void showPage() {
        var module = module();
        if (module.isEmpty() && (bank == null || menu.tab != LIBRARY)) return;
        menu.moduleItem = Item.getId(module.getItem());
        menu.editable = !inBank() && menu.canManage(module) || inBank() && library.manages() ? 1 : 0;
        var cells = cells(module);
        int missing = module.isEmpty() ? bank.unavailable.size() : 0;
        menu.capacity = cells.size();
        menu.usable = cells.size() - missing;
        menu.used = missing + (int) cells.stream().filter(item -> !item.isEmpty()).count();
        menu.page = Math.clamp(menu.page, 0, (menu.capacity - 1) / PAGE_SIZE);
        for (int cell = 0; cell < PAGE_SIZE; cell++) {
            int position = menu.page * PAGE_SIZE + cell;
            if (position >= cells.size()) break;
            if (position < menu.usable) visible.setItem(cell, cells.get(position).copy());
            else {
                var barrier = new ItemStack(Items.BARRIER);
                barrier.set(DataComponents.CUSTOM_NAME, Component.literal(bank.unavailable.get(position - menu.usable).getStringOr("id", "")));
                visible.setItem(cell, barrier);
            }
        }
    }

    public boolean transfer(Transfer request) {
        if (menu.editable == 0 || inBank() && !library.manages()) return hint("readonly");
        int slot = request.slot();
        if (slot < 3 || slot >= GRID_START + PAGE_SIZE || request.button() < 0 || request.button() > 1) return false;
        boolean fromPlayer = slot < GRID_START;
        var cursor = menu.getCarried();
        if (fromPlayer && !request.shift() || request.shift() && !cursor.isEmpty()) return false;
        int position = fromPlayer ? -1 : menu.page * PAGE_SIZE + slot - GRID_START;
        if (position >= menu.usable) return false;
        var module = module();
        if (module.isEmpty() ? menu.tab != LIBRARY : module.getCount() != 1) return false;
        var cells = cells(module);
        var source = menu.getSlot(slot);
        boolean taking = !fromPlayer && cursor.isEmpty();
        if (taking) {
            var original = cells.get(position);
            if (original.isEmpty() || !ItemStack.matches(original, source.getItem())) return false;
            if (request.shift() && !menu.hasRoom(original)) return hint("full");
            int amount = request.shift() ? original.getCount() : Math.min(original.getMaxStackSize(),
                    request.button() == 1 ? Math.ceilDiv(original.getCount(), 2) : original.getCount());
            var taken = original.copyWithCount(amount);
            cells.set(position, original.copyWithCount(original.getCount() - amount));
            if (request.shift()) menu.giveToPlayer(taken);
            else menu.setCarried(taken);
        } else {
            var incoming = fromPlayer ? source.getItem() : cursor;
            if (incoming.isEmpty() || fromPlayer && !source.mayPickup(player)) return false;
            if (menu.capacity > PhaseStorage.CAPACITY || menu.usable <= 0) return hint("limit");
            int amount = !fromPlayer && request.button() == 1 ? 1 : incoming.getCount();
            int limit;
            if (module.isEmpty()) {
                amount = Math.min(amount, bank.allowance(incoming));
                if (amount <= 0) return hint("invalid");
                limit = incoming.getMaxStackSize();
            } else {
                if (!ModuleInventory.accepts(module, incoming)) {
                    if (ModuleInventory.mythic(module) && MythicIntegration.isGem(incoming)) {
                        return hint(MythicIntegration.uniqueGem(incoming) ? "unique_gem" : "gem_limit");
                    }
                    return hint("invalid");
                }
                limit = ModuleInventory.stackLimit(incoming);
                amount = Math.min(amount, ModuleInventory.remaining(module, incoming));
            }
            int moved = ModuleInventory.store(cells, incoming, fromPlayer ? menu.page * PAGE_SIZE : position,
                    menu.usable, fromPlayer, amount, limit);
            if (moved == 0) return hint(menu.used >= menu.capacity ? "limit" : "invalid");
            incoming.shrink(moved);
            if (fromPlayer) source.setChanged();
            else menu.setCarried(incoming.isEmpty() ? ItemStack.EMPTY : incoming);
        }
        if (module.isEmpty()) bank.replaceSlots(cells);
        else {
            ModuleInventory.setContents(module, cells);
            if (!inBank()) {
                if (!menu.standalone()) ModuleInventory.write(station.getInstalledDevice(), module);
                station.saveChangedInventory(station.getDeviceInventory());
                return true;
            }
        }
        bank.revision++;
        PhaseStorage.get(player).setDirty();
        if (taking) PhaseRuntime.recordDegradedAfterChange(player.level().getServer(), library.owner, bank);
        for (var member : player.level().getServer().getPlayerList().getPlayers()) {
            PhaseRuntime.refresh(member);
            PhaseSession.refreshEquipment(member);
        }
        if (!taking) PhaseRuntime.notifyRestored(player.level().getServer(), library.owner, bank);
        return true;
    }
}
