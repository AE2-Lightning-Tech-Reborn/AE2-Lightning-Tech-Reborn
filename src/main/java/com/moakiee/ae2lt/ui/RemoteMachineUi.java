package com.moakiee.ae2lt.ui;

import appeng.menu.locator.MenuLocators;
import com.lowdragmc.lowdraglib2.gui.factory.IContainerUIHolder;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.logic.management.RemoteDeviceLocator;
import java.util.Objects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;

/** LDLib menu backed by the management session and its detached client host. */
public final class RemoteMachineUi implements IContainerUIHolder {
    public static final MenuType<ModularUIContainerMenu> TYPE = IMenuTypeExtension.create((id, inventory, buffer) ->
            new RemoteMachineUi((RemoteDeviceLocator) MenuLocators.readFromPacket(buffer)).createMenu(id, inventory));

    public final RemoteDeviceLocator locator;

    public RemoteMachineUi(RemoteDeviceLocator locator) {
        this.locator = locator;
    }

    public boolean open(ServerPlayer player) {
        if (!locator.valid(player) || !locator.canSerialize()) return false;
        var block = Objects.requireNonNull(locator.locate(player, BlockEntity.class)).getBlockState().getBlock();
        return player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> createMenu(id, inventory), block.getName()),
                buffer -> MenuLocators.writeToPacket(buffer, locator)).isPresent();
    }

    private ModularUIContainerMenu createMenu(int id, Inventory inventory) {
        return new ModularUIContainerMenu(TYPE, id, inventory, this) {
            @Override
            public void clicked(int slot, int button, ClickType type, Player player) {
                if (player.level().isClientSide() || stillValid(player)) {
                    super.clicked(slot, button, type, player);
                }
            }
        };
    }

    @Override
    public ModularUI createUI(Player player) {
        var host = Objects.requireNonNull(locator.locate(player, MachineUiHost.class), "Missing remote machine");
        return locator.whileBuilding(() -> host.createUi(player));
    }

    @Override
    public boolean isStillValid(Player player) {
        return locator.valid(player);
    }
}
