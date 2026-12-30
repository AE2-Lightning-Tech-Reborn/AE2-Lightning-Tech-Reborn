package com.moakiee.ae2lt.logic.management;

import appeng.api.networking.IGridNode;
import appeng.api.storage.ISubMenuHost;
import appeng.blockentity.AEBaseBlockEntity;
import appeng.menu.AEBaseMenu;
import appeng.menu.ISubMenu;
import appeng.parts.AEBasePart;
import com.moakiee.ae2lt.blockentity.WirelessReceiverBlockEntity;
import com.moakiee.ae2lt.blockentity.WirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.NetworkManagementMenu;
import com.moakiee.ae2lt.ui.MachineUiHost;
import com.moakiee.ae2lt.ui.RemoteMachineUi;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** A server-created capability tied to one live device and the controller that authorized access. */
public final class RemoteDeviceSession {
    private final NetworkManagementMenu parent;
    private final IGridNode node;
    private final UUID deviceId;
    private final ManagementQuery returnQuery;

    public RemoteDeviceSession(NetworkManagementMenu parent, IGridNode node, UUID deviceId, ManagementQuery returnQuery) {
        this.parent = parent; this.node = node; this.deviceId = deviceId; this.returnQuery = returnQuery;
    }
    public static boolean supports(Object owner) {
        return blockEntity(owner) instanceof AEBaseBlockEntity
                && (owner instanceof MachineUiHost || owner instanceof ISubMenuHost
                    || owner instanceof WirelessOverloadedControllerBlockEntity
                    || owner instanceof WirelessReceiverBlockEntity || RemoteDeviceMenus.supports(owner));
    }
    public static BlockEntity blockEntity(Object owner) {
        return owner instanceof BlockEntity be ? be : owner instanceof AEBasePart part ? part.getBlockEntity() : null;
    }
    public Object owner() { return node.getOwner(); }
    public boolean valid(Player player) {
        if (!(player instanceof ServerPlayer sp) || !parent.canAccessFromSubMenu(sp)
                || player.isSpectator() || !player.mayBuild() || !parent.containsDevice(node)) return false;
        var owner = owner();
        var be = blockEntity(owner);
        if (be == null || be.isRemoved() || be.getLevel() == null) return false;
        var level = node.getLevel();
        var pos = be.getBlockPos();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) != be
                || !level.mayInteract(player, pos)) return false;
        return !(owner instanceof AEBasePart part)
                || part.getHost() != null && part.getHost().getPart(part.getSide()) == part;
    }
    public boolean open(ServerPlayer player) {
        var owner = owner();
        if (!(blockEntity(owner) instanceof AEBaseBlockEntity)) return false;
        var locator = new RemoteDeviceLocator(this);
        if (owner instanceof MachineUiHost) return new RemoteMachineUi(locator).open(player);
        if (!valid(player) || !locator.canSerialize()) return false;
        if (owner instanceof ISubMenuHost host) {
            locator.whileBuilding(() -> {
                host.returnToMainMenu(player, new ISubMenu() {
                    public appeng.menu.locator.MenuHostLocator getLocator() { return locator; }
                    public ISubMenuHost getHost() { return host; }
                });
                return null;
            });
        } else if (RemoteDeviceMenus.supports(owner)) {
            if (!locator.whileBuilding(() -> RemoteDeviceMenus.open(owner, player, locator))) return false;
        } else if (owner instanceof WirelessOverloadedControllerBlockEntity || owner instanceof WirelessReceiverBlockEntity) {
            FrequencyMenu.openRemote(player, blockEntity(owner), locator);
        } else {
            return false;
        }
        return player.containerMenu instanceof AEBaseMenu menu && menu.getLocator() == locator;
    }
    public static RemoteDeviceLocator opening() { return RemoteDeviceLocator.building(); }
    public static RemoteDeviceLocator locator(Player player) { return locator(player.containerMenu); }
    private static RemoteDeviceLocator locator(AbstractContainerMenu container) {
        if (container instanceof ModularUIContainerMenu menu && menu.uiHolder instanceof RemoteMachineUi remote) {
            return remote.locator;
        }
        return container instanceof AEBaseMenu menu && menu.getLocator() instanceof RemoteDeviceLocator remote ? remote : null;
    }
    /** AE2 actions re-check the session on the server thread before touching the native menu. */
    public static boolean acceptPacket(ServerPlayer player) {
        if (acceptPacket(player, player.containerMenu)) return true;
        player.closeContainer();
        return false;
    }
    /** Reject stale UI packets without closing a different, newly opened menu. */
    public static boolean acceptPacket(ServerPlayer player, AbstractContainerMenu expectedMenu) {
        var remote = locator(expectedMenu);
        return remote == null || player.containerMenu == expectedMenu && remote.valid(player);
    }
    public void returnToDevices(ServerPlayer player) {
        if (parent.canAccessFromSubMenu(player)) parent.reopen(player, returnQuery, deviceId);
        else player.closeContainer();
    }
}
