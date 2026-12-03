package com.moakiee.ae2lt.integration.ae2wtlib;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

import appeng.api.inventories.InternalInventory;
import appeng.menu.locator.MenuLocator;
import appeng.util.inv.AppEngInternalInventory;
import com.moakiee.ae2lt.mixin.ae2wtlib.CraftingTerminalHandlerConstructor;
import de.mari_023.ae2wtlib.Platform;
import de.mari_023.ae2wtlib.curio.CurioHelper;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHost;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;
import de.mari_023.ae2wtlib.wut.ItemWUT;
import de.mari_023.ae2wtlib.wut.WUTHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Menu-local access to WTLib's magnet state, independent of its background terminal choice. */
public final class TianshuMagnetConfigContext implements AutoCloseable {
    // A value must never refer to its handler key: late callbacks retain a closed binding,
    // but the map must not keep the handler (or its player) alive after the menu is gone.
    private static final Map<CraftingTerminalHandler, Binding> BINDINGS = new WeakHashMap<>();

    private final Binding binding;
    private final CraftingTerminalHandler handler;
    private final MagnetHost magnet;

    public TianshuMagnetConfigContext(WTMenuHost host, boolean requireCard) {
        binding = new Binding(host, requireCard);
        handler = CraftingTerminalHandlerConstructor.ae2lt$create(host.getPlayer());
        synchronized (BINDINGS) {
            BINDINGS.put(handler, binding);
        }
        MagnetHost initialized = null;
        try {
            // Publish before construction: native config-loading callbacks use this handler.
            initialized = new MagnetHost(handler);
        } catch (InvalidBinding invalid) {
            binding.close();
        } finally {
            binding.constructing = false;
        }
        magnet = initialized;
        if (magnet == null) close();
    }

    public static Binding binding(CraftingTerminalHandler handler) {
        synchronized (BINDINGS) {
            return BINDINGS.get(handler);
        }
    }

    public void setLocator(MenuLocator locator) {
        binding.setLocator(locator);
    }

    public boolean isValid() {
        return magnet != null && binding.valid();
    }

    /** Reads use the fixed mirror on the client; only server checks authorize persisted writes. */
    public ItemStack stack() {
        return isValid() ? binding.stack : ItemStack.EMPTY;
    }

    public MagnetHost magnet() {
        return magnet;
    }

    public boolean change(Runnable operation) {
        if (!isValid()) return false;
        try {
            operation.run();
            changed();
            return true;
        } catch (InvalidBinding invalid) {
            close();
            return false;
        }
    }

    private void changed() {
        if (binding.player instanceof ServerPlayer player) {
            player.getInventory().setChanged();
            CraftingTerminalHandler.getCraftingTerminalHandler(player).invalidateCache();
        }
    }

    /** Guards the actual ghost-inventory write, including writes not sent via menu.setFilter. */
    public InternalInventory inventory(boolean pickup) {
        InternalInventory delegate = magnet == null ? new AppEngInternalInventory(27)
                : (pickup ? magnet.pickupConfig : magnet.insertConfig).createMenuWrapper();
        return new InternalInventory() {
            @Override public int size() { return delegate.size(); }
            @Override public int getSlotLimit(int slot) { return delegate.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return isValid() && delegate.isItemValid(slot, stack);
            }
            @Override public ItemStack getStackInSlot(int slot) { return delegate.getStackInSlot(slot); }
            @Override public void setItemDirect(int slot, ItemStack stack) {
                change(() -> delegate.setItemDirect(slot, stack));
            }
        };
    }

    @Override
    public void close() {
        binding.close();
        handler.invalidateCache();
        ((CraftingTerminalHandlerConstructor) (Object) handler).ae2lt$releasePlayer(null);
    }

    /** Internal to LT; the mixin needs no Core implementation type or shared API. */
    public static final class Binding {
        private Player player;
        private WTMenuHost host;
        private ItemStack stack;
        private MenuLocator locator;
        private final String module;
        private final boolean requireCard;
        private boolean constructing = true;
        private boolean closed;

        private Binding(WTMenuHost host, boolean requireCard) {
            this.player = host.getPlayer();
            this.host = host;
            this.stack = host.getItemStack();
            this.module = WUTHandler.getCurrentTerminal(stack);
            this.requireCard = requireCard;
        }

        private void setLocator(MenuLocator locator) {
            if (closed) return;
            if (this.locator != null && !this.locator.equals(locator)) {
                close();
            } else {
                this.locator = locator;
            }
        }

        private boolean presentByIdentity() {
            // Check BEFORE WTMenuHost.stillValid: ItemMenuHost may put its old stack back
            // into a slot holding a different stack of the same item type.
            if (host.getSlot() != null) {
                int slot = host.getSlot();
                return slot >= 0 && slot < player.getInventory().getContainerSize()
                        && player.getInventory().getItem(slot) == stack;
            }
            if (!Platform.trinketsPresent()) return false;
            var accessories = new ArrayList<ItemStack>();
            CurioHelper.addAllCurios(accessories, player);
            return accessories.stream().anyMatch(item -> item == stack);
        }

        private boolean valid() {
            if (closed) return false;
            boolean valid = player != null && host != null && stack != null && !stack.isEmpty()
                    && WUTHandler.hasTerminal(stack, Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME)
                    && (!(stack.getItem() instanceof ItemWUT)
                        || module.equals(WUTHandler.getCurrentTerminal(stack)));
            if (valid && !player.level().isClientSide()) {
                valid = presentByIdentity() && host.stillValid();
                if (valid && !constructing) {
                    valid = locator != null
                            && WUTHandler.getItemStackFromLocator(player, locator) == stack;
                }
            }
            if (valid && requireCard && !constructing) {
                var mode = MagnetHandler.getMagnetMode(stack);
                valid = mode != MagnetMode.INVALID && mode != MagnetMode.NO_CARD;
            }
            if (!valid) close();
            return valid;
        }

        public ItemStack requireStack() {
            if (!valid()) throw new InvalidBinding();
            return stack;
        }

        private void close() {
            closed = true;
            constructing = false;
            player = null;
            host = null;
            stack = null;
            locator = null;
        }
    }

    private static final class InvalidBinding extends IllegalStateException {
        private InvalidBinding() { super("Tianshu magnet configuration target is no longer valid"); }
    }
}
