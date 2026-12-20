package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;

import com.moakiee.ae2lt.network.NetworkInit;

public final class PhaseStorageMenu extends AbstractContainerMenu {
    public static final MenuType<PhaseStorageMenu> TYPE = IForgeMenuType.create(PhaseStorageMenu::new);
    public static final int BACK = 0, CONFIRM = 1, CANCEL = 2, MANAGE = 3;
    public static final int COLUMNS = 9, PAGE_SIZE = 36;
    public static final int GRID_X = 87, GRID_Y = 42, INVENTORY_Y = 129;
    private final PhaseSession session;
    private final SimpleContainer grid;
    private final ItemStack module;
    private final int parent;
    private final int usable;
    private final boolean manager;
    private int page;
    private boolean changed;
    private record Withdrawal(int index, int button, ClickType type) {}
    private Withdrawal pending;
    private Component warning = Component.empty();

    static void open(PhaseSession session, int parent, int page) {
        var bank = session.context.bank;
        var module = parent < 0 ? ItemStack.EMPTY : bank.originals.get(parent);
        var title = session.bankName(bank);
        var size = module.isEmpty() ? bank.slotCount() : PhaseStorage.CAPACITY;
        var usable = module.isEmpty() ? size - bank.unavailable.size() : size;
        boolean manager = session.manages();
        NetworkHooks.openScreen(session.player, new SimpleMenuProvider((id, inventory, player) ->
                new PhaseStorageMenu(id, inventory, session, module, parent, page, size, usable, manager), title), buffer -> {
            buffer.writeItem(module.isEmpty() ? ItemStack.EMPTY : module.getItem().getDefaultInstance());
            buffer.writeVarInt(page).writeVarInt(size).writeVarInt(usable).writeBoolean(manager);
        });
    }

    private PhaseStorageMenu(int id, Inventory inventory, FriendlyByteBuf buffer) {
        this(id, inventory, null, buffer.readItem(), -1, buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean());
    }

    PhaseStorageMenu(int id, Inventory inventory, PhaseSession session, ItemStack module, int parent, int page,
                     int size, int usable, boolean manager) {
        super(TYPE, id);
        this.session = session;
        this.module = module;
        this.parent = parent;
        this.manager = manager;
        this.usable = usable;
        grid = new SimpleContainer(size);
        if (session != null) {
            if (module.isEmpty()) {
                var bank = session.context.bank;
                for (int index = 0; index < bank.originals.size(); index++)
                    grid.setItem(bank.position(index), bank.originals.get(index).copy());
                for (int index = 0; index < bank.unavailable.size(); index++) {
                    var missing = new ItemStack(Items.BARRIER);
                    missing.setHoverName(Component.literal(bank.unavailable.get(index).getString("id")));
                    grid.setItem(usable + index, missing);
                }
            } else {
                var contents = ModuleInventory.contents(module);
                for (int i = 0; i < Math.min(contents.size(), size); i++) {
                    grid.setItem(i, contents.get(i));
                }
            }
            grid.addListener(ignored -> changed = true);
        }
        for (int index = 0; index < size; index++) addSlot(new OriginalSlot(index));
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                addSlot(new Slot(inventory, row == 3 ? column : (row + 1) * COLUMNS + column,
                        GRID_X + column * 18, INVENTORY_Y + row * 18 + (row == 3 ? 4 : 0)));
            }
        }
        setPage(page);
    }

    public int size() { return grid.getContainerSize(); }
    public int page() { return page; }
    public int pages() { return Math.max(1, (size() + PAGE_SIZE - 1) / PAGE_SIZE); }
    public ItemStack module() { return module; }
    public boolean manager() { return manager; }
    public boolean unavailable(int index) { return index >= usable && index < size(); }
    public int used() {
        int count = 0;
        for (int i = 0; i < grid.getContainerSize(); i++) {
            if (!grid.getItem(i).isEmpty()) count++;
        }
        return count;
    }
    public Component warning() { return warning; }
    public void showWarning(Component message) { warning = message; }

    public void setPage(int next) {
        page = Mth.clamp(next, 0, pages() - 1);
        for (int index = 0; index < size(); index++) {
            var slot = getSlot(index);
            int cell = index - page * PAGE_SIZE;
            slot.x = slot.isActive() ? GRID_X + cell % COLUMNS * 18 : -10000;
            slot.y = slot.isActive() ? GRID_Y + cell / COLUMNS * 18 : -10000;
        }
    }

    public boolean accepts(ItemStack stack) {
        if (!manager || stack.isEmpty() || used() >= PhaseStorage.CAPACITY) return false;
        if (!module.isEmpty()) return ModuleInventory.accepts(module, stack);
        return PhaseStorage.accepts(stack) && grid.countItem(stack.getItem()) < PhaseProjection.limit(stack);
    }

    private final class OriginalSlot extends Slot {
        OriginalSlot(int index) { super(grid, index, 0, 0); }
        @Override public boolean isActive() { return getContainerSlot() / PAGE_SIZE == page; }
        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean mayPlace(ItemStack stack) {
            return getContainerSlot() < usable && !hasItem() && accepts(stack);
        }
        @Override public boolean mayPickup(Player player) {
            return manager && getContainerSlot() < usable && getCarried().isEmpty();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return session == null || session.player == player && session.valid();
    }

    private boolean current(Player player) {
        return player.containerMenu == this && stillValid(player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != grid && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (!current(player) || pending != null || index >= slots.size()) return;
        if (type == ClickType.QUICK_MOVE) {
            quickMoveStack(player, index);
            return;
        }
        if (index >= 0 && index < size()) {
            if (!manager || index >= usable || type != ClickType.PICKUP && type != ClickType.QUICK_CRAFT) return;
            if (type == ClickType.PICKUP && getSlot(index).hasItem()) {
                if (!getSlot(index).mayPickup(player) || session == null || ask(index, button, type)) return;
            }
        }
        super.clicked(index, button, type, player);
        publish();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!current(player) || !manager || pending != null || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        if (index < size() && (session == null || ask(index, 0, ClickType.QUICK_MOVE))) return ItemStack.EMPTY;
        return transfer(player, index);
    }

    private ItemStack transfer(Player player, int index) {
        var source = getSlot(index);
        var stack = source.getItem();
        var original = stack.copy();
        if (index < size()) {
            if (!moveItemStackTo(stack, size(), slots.size(), false)) return ItemStack.EMPTY;
        } else {
            if (!accepts(stack)) return ItemStack.EMPTY;
            for (int cell = 0; cell < usable && !stack.isEmpty(); cell++) {
                var destination = getSlot(cell);
                if (destination.mayPlace(stack)) destination.setByPlayer(stack.split(1));
            }
        }
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY);
        else source.setChanged();
        source.onTake(player, stack);
        publish();
        return original;
    }

    private java.util.List<ItemStack> gridItems() {
        var list = new ArrayList<ItemStack>(grid.getContainerSize());
        for (int i = 0; i < grid.getContainerSize(); i++) list.add(grid.getItem(i));
        return list;
    }

    private boolean ask(int index, int button, ClickType type) {
        var bank = session.context.bank;
        var next = new ArrayList<>(bank.originals);
        if (module.isEmpty()) {
            for (int original = 0; original < next.size(); original++) {
                if (bank.position(original) == index) {
                    next.remove(original);
                    break;
                }
            }
        } else {
            var copy = module.copy();
            var remaining = gridItems();
            remaining.set(index, ItemStack.EMPTY);
            ModuleInventory.setContents(copy, remaining);
            next.set(parent, copy);
        }
        var affected = PhaseImpact.preview(session, next, true);
        if (affected.equals(Component.empty())) return false;
        pending = new Withdrawal(index, button, type);
        NetworkInit.sendToPlayer(session.player, new PhasePackets.StorageWarning(containerId,
                tr("withdraw", grid.getItem(index).getHoverName(), affected)));
        return true;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (session == null || !current(player) || !getCarried().isEmpty()) return false;
        if (pending != null) {
            if (button != CONFIRM && button != CANCEL) return false;
            var request = pending;
            pending = null;
            if (button == CONFIRM) {
                if (request.type() == ClickType.QUICK_MOVE) transfer(player, request.index());
                else {
                    super.clicked(request.index(), request.button(), request.type(), player);
                    publish();
                }
            }
            return true;
        }
        var bank = session.context.bank;
        if (button == BACK) {
            if (module.isEmpty()) {
                session.player.closeContainer();
                PhaseSession.open(session.player, session.station, false);
            } else open(session, -1, bank.position(parent) / PAGE_SIZE);
            return true;
        }
        int cell = button - MANAGE;
        if (!module.isEmpty() || cell < 0 || cell >= usable || !ModuleInventory.managed(grid.getItem(cell))) return false;
        for (int index = 0; index < bank.originals.size(); index++) {
            if (bank.position(index) != cell || bank.originals.get(index).getCount() != 1) continue;
            open(session, index, 0);
            return true;
        }
        return false;
    }

    private void publish() {
        if (session == null || !changed) return;
        changed = false;
        var bank = session.context.bank;
        int before = module.isEmpty() ? bank.originals.size() + bank.unavailable.size() : ModuleInventory.contents(module).size();
        var items = gridItems();
        if (module.isEmpty()) bank.replaceSlots(items);
        else ModuleInventory.setContents(module, items);
        session.revision = ++bank.revision;
        PhaseStorage.get(session.player).setDirty();
        var server = session.player.server;
        if (before > used()) PhaseRuntime.recordDegradedAfterChange(server, session.owner, bank);
        for (var member : server.getPlayerList().getPlayers()) PhaseRuntime.refresh(member);
        if (before < used()) PhaseRuntime.notifyRestored(server, session.owner, bank);
    }
}
