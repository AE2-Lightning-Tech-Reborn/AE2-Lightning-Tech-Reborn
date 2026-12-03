package com.moakiee.ae2lt.menu;

import appeng.api.storage.ISubMenuHost;
import appeng.helpers.InventoryAction;
import appeng.menu.AEBaseMenu;
import appeng.menu.ISubMenu;
import appeng.menu.SlotSemantic;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.locator.MenuLocator;
import appeng.menu.slot.FakeSlot;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuMagnetConfigContext;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWTMenuHost;
import de.mari_023.ae2wtlib.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHost;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/** Native magnet configuration with a Tianshu host and the menu's own item locator. */
public final class TianshuMagnetConfigMenu extends AEBaseMenu implements ISubMenu {
    public static final MenuType<TianshuMagnetConfigMenu> TYPE = Ae2ltMenuBuilder.buildUnregistered(
            MenuTypeBuilder.create(TianshuMagnetConfigMenu::new, TianshuWTMenuHost.class),
            new ResourceLocation(AE2LightningTech.MODID, "tianshu_magnet_config"));

    private final TianshuWTMenuHost host;
    private final TianshuMagnetConfigContext context;

    public TianshuMagnetConfigMenu(int id, Inventory inventory, TianshuWTMenuHost host) {
        super(TYPE, id, inventory, host);
        this.host = host;
        context = new TianshuMagnetConfigContext(host, true);
        addConfigSlots(true, AE2wtlibSlotSemantics.PICKUP_CONFIG);
        addConfigSlots(false, AE2wtlibSlotSemantics.INSERT_CONFIG);
        createPlayerInventorySlots(inventory);
        registerClientAction("togglepickupmode", this::togglePickupMode);
        registerClientAction("toggleinsertmode", this::toggleInsertMode);
        registerClientAction("copy_up", this::copyUp);
        registerClientAction("copy_down", this::copyDown);
        registerClientAction("switch", this::switchInsertPickup);
    }

    private void addConfigSlots(boolean pickup, SlotSemantic semantic) {
        var inventory = context.inventory(pickup);
        for (int i = 0; i < inventory.size(); i++) addSlot(new FakeSlot(inventory, i), semantic);
    }

    @Override public void setLocator(MenuLocator locator) {
        super.setLocator(locator);
        if (context != null) context.setLocator(locator);
    }
    @Override public ISubMenuHost getHost() { return host; }
    public MagnetHost getMagnetHost() { return context.magnet(); }

    private void action(String name, Runnable operation) {
        if (!context.isValid()) { setValidMenu(false); return; }
        if (isClientSide()) sendClientAction(name);
        // The local mirror has its own stack. Mutating it once also keeps the filter widgets
        // responsive without ever editing the integrated server's handler or inventory.
        if (!context.change(operation)) setValidMenu(false);
    }

    public void togglePickupMode() { action("togglepickupmode", () -> context.magnet().togglePickupMode()); }
    public void toggleInsertMode() { action("toggleinsertmode", () -> context.magnet().toggleInsertMode()); }
    public void copyUp() { action("copy_up", () -> context.magnet().copyUp()); }
    public void copyDown() { action("copy_down", () -> context.magnet().copyDown()); }
    public void switchInsertPickup() { action("switch", () -> context.magnet().switchInsertPickup()); }

    @Override public boolean stillValid(Player player) {
        return isValidMenu() && player == getPlayer() && context.isValid();
    }
    @Override public void broadcastChanges() {
        if (!context.isValid()) { setValidMenu(false); return; }
        super.broadcastChanges();
    }
    @Override public void setFilter(int slot, ItemStack stack) {
        if (context.isValid()) super.setFilter(slot, stack);
        else setValidMenu(false);
    }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (stillValid(player)) super.clicked(slot, button, type, player);
    }
    @Override public void doAction(ServerPlayer player, InventoryAction action, int slot, long id) {
        if (stillValid(player)) super.doAction(player, action, slot, id);
    }
    @Override public void removed(Player player) {
        context.close();
        super.removed(player);
    }
}
