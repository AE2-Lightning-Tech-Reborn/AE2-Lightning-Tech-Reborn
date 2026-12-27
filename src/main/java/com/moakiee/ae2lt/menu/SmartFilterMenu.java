package com.moakiee.ae2lt.menu;

import appeng.api.implementations.menuobjects.ItemMenuHost;
import appeng.menu.AEBaseMenu;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.locator.ItemMenuHostLocator;
import com.moakiee.ae2lt.item.SmartFilterItem;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/** The hand editor has no transferable slots. */
public final class SmartFilterMenu extends AEBaseMenu implements SmartFilterEditor.View {
    public static final MenuType<SmartFilterMenu> TYPE = MenuTypeBuilder.create(SmartFilterMenu::new, Host.class)
            .buildUnregistered(Identifier.fromNamespaceAndPath("ae2lt", "smart_filter"));

    public static final class Host extends ItemMenuHost<SmartFilterItem> {
        private final ItemStack anchor;
        public Host(SmartFilterItem item, Player player, ItemMenuHostLocator locator) {
            super(item, player, locator);
            anchor = getItemStack();
        }
        @Override public boolean isValid() {
            return super.isValid() && (isClientSide() || getItemStack() == anchor);
        }
    }

    private final Host host;
    @GuiSync(201) public int revision;
    @GuiSync(202) public String page = "";
    @GuiSync(203) public boolean error;

    public SmartFilterMenu(int id, Inventory inventory, Host host) {
        super(TYPE, id, inventory, host);
        this.host = host;
        registerClientAction(new appeng.menu.guisync.ClientActionKey<SmartFilterEditor.Edit>("smart"), SmartFilterEditor.Edit.STREAM_CODEC, this::smart);
    }

    private final SmartFilterEditor smartEditor = new SmartFilterEditor();
    @Override public int revision() { return revision; }
    @Override public String page() { return page; }
    @Override public boolean invalid() { return error; }

    @Override public void smart(SmartFilterEditor.Edit edit) {
        if (isClientSide()) { sendClientAction(new appeng.menu.guisync.ClientActionKey<SmartFilterEditor.Edit>("smart"),edit); return; }
        if (!isValidMenu() || host.getPlayer() != getPlayer() || !host.isValid()
                || getPlayer().containerMenu != this || !stillValid(getPlayer())) return;
        var stack = host.getItemStack();
        if (!SmartFilterEditor.valid(edit, revision, stack)) return;
        if ("page".equals(edit.action())) {
            page = smartEditor.page(edit, stack, registryAccess());
        } else {
            error = !smartEditor.change(edit, stack, registryAccess());
            if (!error) {
                revision++;
                getPlayerInventory().setChanged();
            }
        }
        broadcastChanges();
    }
}
