package com.moakiee.ae2lt.menu;

import appeng.api.implementations.menuobjects.ItemMenuHost;
import appeng.menu.AEBaseMenu;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import com.moakiee.ae2lt.item.SmartFilterItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/** The hand editor has no transferable slots. Samples are resolved against the live inventory. */
public final class SmartFilterMenu extends AEBaseMenu implements SmartFilterEditor.View {
    public static final MenuType<SmartFilterMenu> TYPE = Ae2ltMenuBuilder.buildUnregistered(
            MenuTypeBuilder.create(SmartFilterMenu::new, Host.class), new ResourceLocation("ae2lt", "smart_filter"));

    public static final class Host extends ItemMenuHost {
        private final ItemStack anchor;
        public Host(Player player, int slot, ItemStack stack) {
            super(player, slot, stack);
            anchor = getItemStack();
        }
        public boolean isValid() {
            return getPlayer().getInventory().getItem(getSlot()) == anchor && anchor.getItem() instanceof SmartFilterItem;
        }
    }

    private final Host host;
    @GuiSync(201) public int revision;
    @GuiSync(202) public String page = "";
    @GuiSync(203) public boolean error;

    public SmartFilterMenu(int id, Inventory inventory, Host host) {
        super(TYPE, id, inventory, host);
        this.host = host;
        registerClientAction("smart", SmartFilterEditor.Edit.class, this::smart);
    }

    private final SmartFilterEditor smartEditor = new SmartFilterEditor();
    @Override public int revision() { return revision; }
    @Override public String page() { return page; }
    @Override public boolean invalid() { return error; }

    @Override public void smart(SmartFilterEditor.Edit edit) {
        if (isClientSide()) { sendClientAction("smart",edit); return; }
        if (!SmartFilterEditor.valid(edit, revision) || !isValidMenu() || !host.isValid()
                || getPlayer().containerMenu != this || !stillValid(getPlayer())) return;
        var stack = host.getItemStack();
        var sample = SmartFilterEditor.sample(this,edit);
        if ("page".equals(edit.action())) {
            page = smartEditor.page(edit, stack, sample, getPlayer().level().registryAccess());
        } else {
            error = !smartEditor.change(edit,stack,sample,getPlayer().level().registryAccess());
            if (!error) {
                revision++;
                getPlayerInventory().setChanged();
            }
        }
        broadcastChanges();
    }
}
